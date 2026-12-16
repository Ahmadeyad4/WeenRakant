package iq.park.app;

import android.app.*;
import android.content.*;
import android.location.*;
import android.os.*;

public class SaveService extends Service implements LocationListener {
    private final Handler handler = new Handler();
    private LocationManager locations;
    private Location best;
    private boolean running;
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
    public void onProviderEnabled(String p) {}
    public void onProviderDisabled(String p) {}
    public void onStatusChanged(String p, int s, Bundle e) {}

    private void finishSave() {
        if (!running) return;
        String message = "ما گدرت أحدد المكان. افتح التطبيق واحفظه يدوياً";
        if (best != null && best.getAccuracy() <= 60) {
            getSharedPreferences("park", MODE_PRIVATE).edit()
                    .putString("lat", String.valueOf(best.getLatitude()))
                    .putString("lon", String.valueOf(best.getLongitude()))
                    .putFloat("acc", best.getAccuracy())
                    .putLong("time", System.currentTimeMillis())
                    .remove("note").apply();
            message = "انحفظ مكان السيارة (دقة " + Math.round(best.getAccuracy()) + " متر)";
        }
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(2, notice(message));
        stopSelf();
    }

    @Override public void onDestroy() {
        running = false;
        handler.removeCallbacks(finish);
        if (locations != null) locations.removeUpdates(this);
    }

    private Notification notice(String message) {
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
        return b.setSmallIcon(R.drawable.icon).setContentTitle("وين ركنت").setContentText(message)
                .setContentIntent(open).setAutoCancel(true).build();
    }
}
