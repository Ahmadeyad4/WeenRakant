package iq.park.app;

import android.app.*;
import android.content.*;
import android.hardware.*;
import android.location.*;
import android.net.Uri;
import android.os.*;
import java.io.File;

/**
 * خدمة الرحلة: تشتغل من يتصل بلوتوث السيارة أو من زر "ابدأ رحلة".
 * إذا كنت تسوق وبعدين وقفت أكثر من 90 ثانية تسألك بإشعار: هذا مكان الركن؟
 */
public class TripService extends Service implements LocationListener, SensorEventListener {
    static final String ACT_YES = "iq.park.app.YES";
    static final String ACT_NO = "iq.park.app.NO";
    static final String ACT_STOP = "iq.park.app.STOP";

    private static final float DRIVE_SPEED = 5f;      // م/ث (حوالي 18 كم/س)
    private static final long STOP_MS = 90 * 1000L;   // مدة التوقف قبل السؤال
    private static final long IDLE_MS = 90 * 60 * 1000L; // يوقف نفسه إذا ماكو حركة

    private SharedPreferences p;
    private LocationManager locations;
    private SensorManager sensors;
    private float pressure;
    private boolean started, needRef, asked, driving, manual;
    private int fast;
    private Location prev, stopLoc, bestStop, startLoc;
    private long stopStart, lastActive;

    static void start(Context c, boolean manual) {
        Intent i = new Intent(c, TripService.class).putExtra("manual", manual);
        try {
            if (Build.VERSION.SDK_INT >= 26)
                Context.class.getMethod("startForegroundService", Intent.class).invoke(c, i);
            else c.startService(i);
        } catch (Exception e) {
            android.util.Log.e("park", "trip start failed", e);
        }
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        p = getSharedPreferences("park", MODE_PRIVATE);
        startForeground(4, tripNotice());
        if (started) return START_NOT_STICKY;
        started = true;
        manual = i != null && i.getBooleanExtra("manual", false);
        needRef = manual;
        p.edit().putBoolean("tripManual", manual).remove("cLat").remove("cLon").remove("cAcc")
                .remove("cTime").remove("cP").apply();
        lastActive = System.currentTimeMillis();
        locations = (LocationManager) getSystemService(LOCATION_SERVICE);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        Sensor ps = sensors.getDefaultSensor(Sensor.TYPE_PRESSURE);
        if (ps != null) sensors.registerListener(this, ps, SensorManager.SENSOR_DELAY_NORMAL);
        try {
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 0, this);
        } catch (Exception e) {
            android.util.Log.e("park", "trip gps failed", e);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    public void onSensorChanged(SensorEvent e) {
        pressure = e.values[0];
        if (needRef) {
            needRef = false;
            p.edit().putFloat("pRef", pressure).putLong("pRefTime", System.currentTimeMillis()).apply();
        }
    }
    public void onAccuracyChanged(Sensor s, int a) {}
    public void onProviderEnabled(String s) {}
    public void onProviderDisabled(String s) {}
    public void onStatusChanged(String s, int a, Bundle b) {}

    private float speedOf(Location l) {
        if (l.hasSpeed()) return l.getSpeed();
        if (prev != null) {
            float dt = (l.getTime() - prev.getTime()) / 1000f;
            if (dt > 0) return l.distanceTo(prev) / dt;
        }
        return 0;
    }

    public void onLocationChanged(Location l) {
        long now = System.currentTimeMillis();
        float v = speedOf(l);
        prev = l;
        if (startLoc == null && l.getAccuracy() <= 50 && Family.on(this)) {
            startLoc = l;
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(4, tripNotice());
        }

        // انجاوب على السؤال (إي أو لا) من الإشعار
        if (asked && !p.contains("cLat")) {
            asked = false; driving = false; fast = 0; stopStart = 0;
        }
        if (v >= 2.5f) lastActive = now;
        if (v >= DRIVE_SPEED) fast++; else fast = 0;
        if (fast >= 2) driving = true;

        if (asked) {
            if (fast >= 2) {
                // رجعت تسوق وما جاوبت: نخلي المحطة بالسجل حتى ترجعلها
                addHistory(p, p.getString("cLat", "0"), p.getString("cLon", "0"),
                        p.getFloat("cAcc", 0), p.getLong("cTime", now));
                clearCandidate();
                cancel(3);
                asked = false; stopStart = 0;
            } else if (v < 3f && l.getAccuracy() <= 30) {
                Location c = new Location("cand");
                c.setLatitude(Double.parseDouble(p.getString("cLat", "0")));
                c.setLongitude(Double.parseDouble(p.getString("cLon", "0")));
                if (l.distanceTo(c) > 30) {
                    // ابتعدت مشي عن المكان وما جاوبت: يحفظه
                    commit(this, true);
                    asked = false; driving = false; fast = 0; stopStart = 0;
                    if (manual) stopSelf();
                }
            }
            return;
        }

        if (!driving) {
            if (now - lastActive > IDLE_MS) stopSelf();
            return;
        }

        if (v < 1f) {
            if (stopStart == 0 || l.distanceTo(stopLoc) > 25) {
                stopStart = now; stopLoc = l; bestStop = l;
            } else if (l.getAccuracy() < bestStop.getAccuracy()) bestStop = l;
            if (now - stopStart >= STOP_MS && bestStop.getAccuracy() <= 60) ask(bestStop, now);
        } else if (v >= 2.5f) {
            stopStart = 0;
        }
        if (now - lastActive > IDLE_MS) stopSelf();
    }

    private void ask(Location l, long now) {
        p.edit().putString("cLat", String.valueOf(l.getLatitude()))
                .putString("cLon", String.valueOf(l.getLongitude()))
                .putFloat("cAcc", l.getAccuracy())
                .putLong("cTime", now)
                .putFloat("cP", pressure).apply();
        asked = true;
        stopStart = 0;
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(3, askNotice());
    }

    @Override public void onDestroy() {
        if (locations != null) locations.removeUpdates(this);
        if (sensors != null) sensors.unregisterListener(this);
        if (p != null) clearCandidate();
        cancel(3);
    }

    private void clearCandidate() {
        p.edit().remove("cLat").remove("cLon").remove("cAcc").remove("cTime").remove("cP").apply();
    }

    private void cancel(int id) {
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(id);
    }

    // ---------- حفظ المحطة المقترحة كمكان للسيارة ----------
    static boolean commit(Context c, boolean auto) {
        SharedPreferences p = c.getSharedPreferences("park", MODE_PRIVATE);
        if (!p.contains("cLat")) return false;
        String floor = SaveService.floorFor(p, p.getFloat("cP", 0));
        SharedPreferences.Editor ed = p.edit()
                .putString("lat", p.getString("cLat", "0"))
                .putString("lon", p.getString("cLon", "0"))
                .putFloat("acc", p.getFloat("cAcc", 0))
                .putLong("time", p.getLong("cTime", System.currentTimeMillis()))
                .remove("note");
        if (floor != null) ed.putString("floor", floor); else ed.remove("floor");
        ed.remove("cLat").remove("cLon").remove("cAcc").remove("cTime").remove("cP").apply();
        new File(c.getFilesDir(), "photo.jpg").delete();
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        nm.cancel(3);
        channel(c, "park", "وين ركنت", 3, false);
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), 0x04000000);
        Notification.Builder b = builder(c, "park");
        nm.notify(2, b.setSmallIcon(R.drawable.icon).setContentTitle("وين ركنت")
                .setContentText(auto ? "انحفظ مكان السيارة تلقائياً بعد ما ابتعدت" : "انحفظ مكان السيارة")
                .setContentIntent(open).setAutoCancel(true).build());
        return true;
    }

    // آخر 3 محطات تجاهلتها
    static void addHistory(SharedPreferences p, String lat, String lon, float acc, long time) {
        String row = lat + "," + lon + "," + acc + "," + time;
        String old = p.getString("hist", "");
        String[] rows = old.length() == 0 ? new String[0] : old.split(";");
        StringBuilder sb = new StringBuilder(row);
        for (int i = 0; i < rows.length && i < 2; i++) sb.append(';').append(rows[i]);
        p.edit().putString("hist", sb.toString()).apply();
    }

    // ---------- الإشعارات ----------
    static void channel(Context c, String id, String name, int importance, boolean silent) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            Class<?> cls = Class.forName("android.app.NotificationChannel");
            Object ch = cls.getConstructor(String.class, CharSequence.class, int.class)
                    .newInstance(id, name, importance);
            if (silent) cls.getMethod("setSound", Uri.class, android.media.AudioAttributes.class)
                    .invoke(ch, null, null);
            NotificationManager.class.getMethod("createNotificationChannel", cls)
                    .invoke(c.getSystemService(NOTIFICATION_SERVICE), ch);
        } catch (Exception e) {
            android.util.Log.e("park", "channel failed", e);
        }
    }

    static Notification.Builder builder(Context c, String channel) {
        Notification.Builder b = new Notification.Builder(c);
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Notification.Builder.class.getMethod("setChannelId", String.class).invoke(b, channel);
            } catch (Exception e) {
                android.util.Log.e("park", "channel id failed", e);
            }
        }
        return b;
    }

    private static PendingIntent action(Context c, String action, int req) {
        Intent i = new Intent(c, TripReceiver.class).setAction(action);
        return PendingIntent.getBroadcast(c, req, i, 0x04000000 | 0x08000000);
    }

    private Notification tripNotice() {
        channel(this, "trip", "الرحلة", 2, true);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), 0x04000000);
        Notification.Builder b = builder(this, "trip").setSmallIcon(R.drawable.icon).setContentTitle("وين ركنت")
                .setContentText("الرحلة شغالة، أسألك إذا وقفت")
                .setContentIntent(open).setOngoing(true)
                .addAction(R.drawable.icon, "إيقاف", action(this, ACT_STOP, 13));
        if (startLoc != null) b.addAction(R.drawable.icon, "طمّن أهلك",
                Family.pending(this, Family.LEFT, startLoc.getLatitude(), startLoc.getLongitude(), 21));
        return b.build();
    }

    private Notification askNotice() {
        channel(this, "ask", "سؤال الركن", 4, true);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), 0x04000000);
        Notification.Builder b = builder(this, "ask").setSmallIcon(R.drawable.icon)
                .setContentTitle("وين ركنت").setContentText("هذا مكان ركن السيارة؟ تحفظه؟")
                .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
                .addAction(R.drawable.icon, "إي، احفظه", action(this, ACT_YES, 11))
                .addAction(R.drawable.icon, "لا", action(this, ACT_NO, 12));
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH);
        return b.build();
    }
}
