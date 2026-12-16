package iq.park.app;

import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.*;
import android.os.Build;

public class CarReceiver extends BroadcastReceiver {

    // هل الجهاز يشبه سيارة؟ (نظام صوت السيارة أو سماعة السيارة handsfree)
    static boolean looksLikeCar(BluetoothDevice d) {
        try {
            BluetoothClass c = d.getBluetoothClass();
            if (c == null) return false;
            int k = c.getDeviceClass();
            return k == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO
                    || k == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE;
        } catch (SecurityException e) {
            return false;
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

        // الوضع التلقائي: آخر جهاز سيارة اتصل بالهاتف يصير هو السيارة
        if (connected && "auto".equals(mode) && looksLikeCar(d)) {
            p.edit().putString("car", d.getAddress()).putString("carName", nameOf(d)).apply();
        }

        String car = p.getString("car", null);
        if (car == null || !car.equals(d.getAddress())) return;

        Intent service = new Intent(c, SaveService.class);
        if (connected) {
            c.stopService(service);
        } else if (disconnected) {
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
