package iq.park.app;

import android.bluetooth.BluetoothDevice;
import android.content.*;
import android.os.Build;

public class CarReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        String car = c.getSharedPreferences("park", Context.MODE_PRIVATE).getString("car", null);
        if (d == null || car == null || !car.equals(d.getAddress())) return;
        Intent service = new Intent(c, SaveService.class);
        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(i.getAction())) {
            c.stopService(service);
        } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(i.getAction())) {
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
