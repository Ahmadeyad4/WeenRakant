package iq.park.app;

import android.app.PendingIntent;
import android.content.*;
import android.net.Uri;

/** طمّن أهلك: يجهز رسالة واتساب بيها الموقع، والإرسال بيد المستخدم */
final class Family {
    static final String LEFT = "طلعت", ARRIVED = "وصلت";

    // خيار أزرار الإشعارات (وضع السيارة)، مطفي افتراضياً
    static boolean on(Context c) {
        return c.getSharedPreferences("park", Context.MODE_PRIVATE).getBoolean("famOn", false);
    }

    static String normalize(String n) {
        StringBuilder d = new StringBuilder();
        for (char ch : n.toCharArray()) {
            int v = Character.digit(ch, 10); // يقبل الأرقام العربية هم
            if (v >= 0) d.append(v);
        }
        String s = d.toString();
        if (s.startsWith("00")) return s.substring(2);
        if (s.startsWith("07")) return "964" + s.substring(1);
        return s;
    }

    // بدون رقم: واتساب يخليك تختار المحادثة أو الگروب
    static Intent intent(Context c, String word, double lat, double lon) {
        String num = c.getSharedPreferences("park", Context.MODE_PRIVATE).getString("famNum", "");
        String msg = word + "، هذا موقعي: https://maps.google.com/?q=" + lat + "," + lon;
        return new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(msg)));
    }

    static PendingIntent pending(Context c, String word, double lat, double lon, int req) {
        return PendingIntent.getActivity(c, req, intent(c, word, lat, lon), 0x04000000 | 0x08000000);
    }
}
