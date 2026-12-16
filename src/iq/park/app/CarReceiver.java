package iq.park.app;

import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.*;
import android.hardware.*;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

public class CarReceiver extends BroadcastReceiver {

    private static final String[] CAR_WORDS = {
        "car", "carplay", "auto", "android auto", "carkit", "car kit", "head unit", "headunit",
        "bmw", "mercedes", "benz", "mbux", "audi", "toyota", "lexus", "honda", "nissan", "infiniti",
        "hyundai", "kia", "genesis", "mazda", "suzuki", "mitsubishi", "subaru", "ford", "sync",
        "chevrolet", "chevy", "mylink", "gmc", "cadillac", "buick", "jeep", "dodge", "chrysler",
        "uconnect", "tesla", "volkswagen", "vw", "skoda", "opel", "peugeot", "citroen",
        "renault", "fiat", "volvo", "jaguar", "land rover", "range rover", "porsche", 
        "changan", "chery", "geely", "mg", "haval", "gac", "byd", "jetour", "idrive", "mirrorlink",
        "kenwood", "pioneer", "jvc", "carplay", 
        "\u0633\u064a\u0627\u0631\u0629", "\u0633\u064a\u0627\u0631\u062a\u064a"
    };

    static boolean nameLooksLikeCar(String name) {
        if (name == null) return false;
        String n = name.toLowerCase();
        String[] tokens = n.split("[^a-z0-9\\u0600-\\u06ff]+");
        for (String w : CAR_WORDS) {
            if (w.length() <= 3 || w.indexOf(' ') < 0 && w.length() <= 4) {
                for (String t : tokens) if (t.equals(w)) return true;
            } else if (n.contains(w)) return true;
        }
        return false;
    }

    // 2 = أكيد سيارة، 1 = يمكن سيارة (سماعة handsfree)، 0 = مو سيارة
    static int carScore(BluetoothDevice d) {
        int score = 0;
        try {
            BluetoothClass c = d.getBluetoothClass();
            if (c != null) {
                int k = c.getDeviceClass();
                if (k == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO) return 2;
                if (k == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE) score = 1;
            }
            if (nameLooksLikeCar(d.getName())) return 2;
        } catch (SecurityException e) {
            return score;
        }
        return score;
    }

    // يسجل ضغط الهواء من تبدأ الرحلة، حتى يعرف الطابق وقت الركن
    private static void grabPressure(Context c, SharedPreferences p, PendingResult pr) {
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        Sensor s = sm == null ? null : sm.getDefaultSensor(Sensor.TYPE_PRESSURE);
        if (s == null) { pr.finish(); return; }
        Grab g = new Grab(sm, p, pr);
        sm.registerListener(g, s, SensorManager.SENSOR_DELAY_NORMAL, g.h);
        g.h.postDelayed(g, 3000);
    }

    private static class Grab implements SensorEventListener, Runnable {
        final SensorManager sm; final SharedPreferences p; final PendingResult pr;
        final Handler h = new Handler(Looper.getMainLooper());
        boolean done;
        Grab(SensorManager sm, SharedPreferences p, PendingResult pr) { this.sm = sm; this.p = p; this.pr = pr; }
        public void onSensorChanged(SensorEvent e) {
            if (done) return;
            p.edit().putFloat("pRef", e.values[0]).putLong("pRefTime", System.currentTimeMillis()).apply();
            end();
        }
        public void onAccuracyChanged(Sensor s, int a) {}
        public void run() { end(); }
        void end() {
            if (done) return;
            done = true;
            sm.unregisterListener(this);
            h.removeCallbacks(this);
            pr.finish();
        }
    }

    static String nameOf(BluetoothDevice d) {
        try {
            String n = d.getName();
            return n == null ? d.getAddress() : n;
        } catch (SecurityException e) {
            return d.getAddress();
        }
    }

    @Override public void onReceive(Context c, Intent i) {
        BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (d == null) return;
        SharedPreferences p = c.getSharedPreferences("park", Context.MODE_PRIVATE);
        String mode = p.getString("mode", null);
        if (mode == null) mode = p.getString("car", null) == null ? "auto" : "manual";
        if ("off".equals(mode)) return;

        boolean connected = BluetoothDevice.ACTION_ACL_CONNECTED.equals(i.getAction());
        boolean disconnected = BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(i.getAction());

        // الوضع التلقائي: يتعرف على السيارة من نوع الجهاز أو اسمه.
        // الجهاز المؤكد (2) يبدل السيارة، والمحتمل (1) يُعتمد فقط إذا ماكو سيارة محفوظة
        if (connected && "auto".equals(mode)) {
            int score = carScore(d);
            boolean none = p.getString("car", null) == null;
            if (score == 2 || (score == 1 && none)) {
                p.edit().putString("car", d.getAddress()).putString("carName", nameOf(d)).apply();
            }
        }

        String car = p.getString("car", null);
        if (car == null || !car.equals(d.getAddress())) return;

        Intent service = new Intent(c, SaveService.class);
        if (connected) {
            c.stopService(service);
            p.edit().putLong("connTime", System.currentTimeMillis()).apply();
            grabPressure(c, p, goAsync());
            TripService.start(c, false);
        } else if (disconnected) {
            c.stopService(new Intent(c, TripService.class));
            // انفصال سريع بعد الاتصال (أقل من دقيقة) = تذبذب بلوتوث، ما يحفظ
            if (System.currentTimeMillis() - p.getLong("connTime", 0) < 60000) return;
            try {
                if (Build.VERSION.SDK_INT >= 26)
                    Context.class.getMethod("startForegroundService", Intent.class).invoke(c, service);
                else c.startService(service);
            } catch (Exception e) {
                android.util.Log.e("park", "start failed", e);
            }
        }
    }
}
