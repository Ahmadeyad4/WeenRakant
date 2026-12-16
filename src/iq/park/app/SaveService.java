package iq.park.app;

import android.app.*;
import android.content.*;
import android.location.*;
import android.os.*;
import android.net.Uri;
import java.io.File;
import android.hardware.*;

public class SaveService extends Service implements LocationListener, SensorEventListener {
    private final Handler handler = new Handler();
    private LocationManager locations;
    private Location best;
    private boolean running;
    private SensorManager sensors;
    private float pressure;
    private final Runnable finish = new Runnable() {
        public void run() { finishSave(); }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        startForeground(1, notice("دا أحفظ مكان السيارة..."));
        if (running) return START_NOT_STICKY;
        running = true;
        best = null;
        locations = (LocationManager) getSystemService(LOCATION_SERVICE);
        pressure = 0;
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        Sensor ps = sensors.getDefaultSensor(Sensor.TYPE_PRESSURE);
        if (ps != null) sensors.registerListener(this, ps, SensorManager.SENSOR_DELAY_NORMAL);
        try {
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
            handler.postDelayed(finish, 45000);
        } catch (Exception e) {
            finishSave();
        }
        return START_NOT_STICKY;
    }

    public void onLocationChanged(Location l) {
        if (best == null || l.getAccuracy() < best.getAccuracy()) best = l;
        if (best.getAccuracy() <= 20) finishSave();
    }
    public void onSensorChanged(SensorEvent e) { pressure = e.values[0]; }
    public void onAccuracyChanged(Sensor s, int a) {}
    public void onProviderEnabled(String p) {}
    public void onProviderDisabled(String p) {}
    public void onStatusChanged(String p, int s, Bundle e) {}

    private void finishSave() {
        if (!running) return;
        String message = "ما گدرت أحدد المكان. افتح التطبيق واحفظه يدوياً";
        boolean saved = false;
        if (best != null && best.getAccuracy() <= 60) {
            // نفس المكان المحفوظ قبل أقل من 30 دقيقة = تذبذب، نبقي القديم (مع ملاحظته وصورته)
            SharedPreferences old = getSharedPreferences("park", MODE_PRIVATE);
            if (old.contains("lat") && System.currentTimeMillis() - old.getLong("time", 0) < 30 * 60 * 1000L) {
                Location o = new Location("saved");
                o.setLatitude(Double.parseDouble(old.getString("lat", "0")));
                o.setLongitude(Double.parseDouble(old.getString("lon", "0")));
                if (best.distanceTo(o) < Math.max(30f, best.getAccuracy())) { stopSelf(); return; }
            }
            new File(getFilesDir(), "photo.jpg").delete();
            String floor = floorText();
            SharedPreferences.Editor ed = getSharedPreferences("park", MODE_PRIVATE).edit()
                    .putString("lat", String.valueOf(best.getLatitude()))
                    .putString("lon", String.valueOf(best.getLongitude()))
                    .putFloat("acc", best.getAccuracy())
                    .putLong("time", System.currentTimeMillis())
                    .remove("note");
            if (floor != null) ed.putString("floor", floor); else ed.remove("floor");
            ed.apply();
            saved = true;
            message = "انحفظ مكان السيارة (دقة " + Math.round(best.getAccuracy()) + " متر)"
                    + (floor == null ? "" : " - " + floor);
        }
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(2, notice(message, saved));
        stopSelf();
    }

    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacks(finish);
        if (locations != null) locations.removeUpdates(this);
        if (sensors != null) sensors.unregisterListener(this);
    }

    // الطابق بالتقدير من فرق الضغط عن ضغط بداية الرحلة (يتسجل من يتصل بلوتوث السيارة)
    private String floorText() { return floorFor(getSharedPreferences("park", MODE_PRIVATE), pressure); }

    static String floorFor(SharedPreferences p, float pressure) {
        float ref = p.getFloat("pRef", 0);
        long t = p.getLong("pRefTime", 0);
        if (pressure <= 0 || ref <= 0 || System.currentTimeMillis() - t > 6 * 3600 * 1000L) return null;
        float h = SensorManager.getAltitude(ref, pressure);
        if (Math.abs(h) < 2.5f) return null;
        int fl = Math.round(h / 3.5f);
        if (fl == 0) return null;
        return "حوالي الطابق " + (fl > 0 ? "+" : "") + fl;
    }

    // نص المشاركة (رابط الخرائط + الطابق + الملاحظة)
    static String shareText(SharedPreferences p) {
        String at = p.getString("lat", "0") + "," + p.getString("lon", "0");
        StringBuilder sb = new StringBuilder("مكان السيارة: https://maps.google.com/?q=" + at);
        String floor = p.getString("floor", null);
        if (floor != null) sb.append("\n").append(floor);
        String note = p.getString("note", "");
        if (note != null && note.trim().length() > 0) sb.append("\n").append(note.trim());
        return sb.toString();
    }

    private Notification notice(String message) { return notice(message, false); }

    private Notification notice(String message, boolean actions) {
        Notification.Builder b = new Notification.Builder(this);
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Class<?> channel = Class.forName("android.app.NotificationChannel");
                Object ch = channel.getConstructor(String.class, CharSequence.class, int.class)
                        .newInstance("park", "وين ركنت", 3);
                NotificationManager.class.getMethod("createNotificationChannel", channel)
                        .invoke(getSystemService(NOTIFICATION_SERVICE), ch);
                Notification.Builder.class.getMethod("setChannelId", String.class).invoke(b, "park");
            } catch (Exception e) {
                android.util.Log.e("park", "channel failed", e);
            }
        }
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), 0x04000000);
        if (actions) {
            SharedPreferences p = getSharedPreferences("park", MODE_PRIVATE);
            String at = p.getString("lat", "0") + "," + p.getString("lon", "0");
            int fl = 0x04000000 | 0x08000000;
            Intent map = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at));
            b.addAction(R.drawable.icon, "وديني للسيارة", PendingIntent.getActivity(this, 1, map, fl));
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, shareText(p));
            b.addAction(R.drawable.icon, "شارك", PendingIntent.getActivity(this, 2,
                    Intent.createChooser(send, "شارك مكان السيارة"), fl));
            if (Family.on(this)) b.addAction(R.drawable.icon, "طمّن أهلك", Family.pending(this, Family.ARRIVED,
                    Double.parseDouble(p.getString("lat", "0")), Double.parseDouble(p.getString("lon", "0")), 22));
        }
        return b.setSmallIcon(R.drawable.icon).setContentTitle("وين ركنت").setContentText(message)
                .setContentIntent(open).setAutoCancel(true).build();
    }
}
