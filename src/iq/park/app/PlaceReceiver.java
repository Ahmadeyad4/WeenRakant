package iq.park.app;

import android.app.*;
import android.content.*;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;

/** مشاويري: إشعار "نبّه أهلك" من تطلع من مكان محفوظ أو توصله */
public class PlaceReceiver extends BroadcastReceiver {
    static final String[] KEYS = {"home", "work", "other"};
    static final String[] NAMES = {"البيت", "العمل", "مكان ثاني"};
    static final float RADIUS = 150f; // متر
    private static final String ACT = "iq.park.app.PLACE";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("park", Context.MODE_PRIVATE);
    }

    static String name(Context c, int i) {
        return prefs(c).getString(KEYS[i] + "Name", NAMES[i]);
    }

    private static PendingIntent alert(Context c, int i) {
        Intent in = new Intent(c, PlaceReceiver.class).setAction(ACT).putExtra("place", i);
        // لازم mutable حتى النظام يضيف نوع الحدث (دخول أو خروج)
        int flags = 0x08000000 | (Build.VERSION.SDK_INT >= 31 ? 0x02000000 : 0);
        return PendingIntent.getBroadcast(c, 40 + i, in, flags);
    }

    static void register(Context c) {
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        SharedPreferences p = prefs(c);
        for (int i = 0; i < KEYS.length; i++) {
            try {
                lm.removeProximityAlert(alert(c, i));
                if (p.contains(KEYS[i] + "Lat"))
                    lm.addProximityAlert(Double.parseDouble(p.getString(KEYS[i] + "Lat", "0")),
                            Double.parseDouble(p.getString(KEYS[i] + "Lon", "0")), RADIUS, -1, alert(c, i));
            } catch (SecurityException e) {
                android.util.Log.e("park", "place alert failed", e);
            }
        }
    }

    @Override public void onReceive(Context c, Intent in) {
        if (!ACT.equals(in.getAction())) { register(c); return; } // بعد إعادة التشغيل أو التحديث
        int i = in.getIntExtra("place", -1);
        if (i < 0 || !in.hasExtra(LocationManager.KEY_PROXIMITY_ENTERING)) return;
        boolean entering = in.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false);
        SharedPreferences p = prefs(c);
        String k = KEYS[i];
        if (!p.contains(k + "Lat")) return;
        // ننبه فقط إذا الحالة تغيرت فعلاً
        if (p.contains(k + "In") && p.getBoolean(k + "In", false) == entering) return;
        p.edit().putBoolean(k + "In", entering).apply();

        String text = (entering ? "وصلت " : "طلعت من ") + name(c, i);
        String msg = text + "، الموقع: https://maps.google.com/?q="
                + p.getString(k + "Lat", "0") + "," + p.getString(k + "Lon", "0");
        String num = p.getString("famNum", "");
        Intent wa = new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(msg)));
        String sms = num.length() == 0 || num.startsWith("0") ? num : "+" + num;
        Intent sm = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + sms)).putExtra("sms_body", msg);

        TripService.channel(c, "places", "مشاويري", 4, false);
        Notification.Builder b = TripService.builder(c, "places").setSmallIcon(R.drawable.icon)
                .setContentTitle(text).setContentText("نبّه أهلك").setAutoCancel(true)
                .addAction(R.drawable.icon, "واتساب",
                        PendingIntent.getActivity(c, 50 + i, wa, 0x04000000 | 0x08000000))
                .addAction(R.drawable.icon, "رسالة SMS",
                        PendingIntent.getActivity(c, 60 + i, sm, 0x04000000 | 0x08000000));
        if (Build.VERSION.SDK_INT < 26) b.setPriority(Notification.PRIORITY_HIGH);
        ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).notify(10 + i, b.build());
    }
}
