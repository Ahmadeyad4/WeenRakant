package iq.park.app;

import android.app.NotificationManager;
import android.content.*;

/** أزرار إشعار السؤال: إي احفظه / لا / إيقاف الرحلة */
public class TripReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        SharedPreferences p = c.getSharedPreferences("park", Context.MODE_PRIVATE);
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (TripService.ACT_YES.equals(a)) {
            TripService.commit(c, false);
            if (p.getBoolean("tripManual", false)) c.stopService(new Intent(c, TripService.class));
        } else if (TripService.ACT_NO.equals(a)) {
            p.edit().remove("cLat").remove("cLon").remove("cAcc").remove("cTime").remove("cP").apply();
            nm.cancel(3);
        } else if (TripService.ACT_STOP.equals(a)) {
            c.stopService(new Intent(c, TripService.class));
        }
    }
}
