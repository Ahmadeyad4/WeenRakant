package iq.park.app;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import java.util.*;

/** قائمة الإرسال: واتساب لشخص أو گروب، أو SMS للكل */
public class SendActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final String msg = getIntent().getStringExtra("msg");
        if (msg == null) { finish(); return; }
        final List<String> labels = new ArrayList<String>();
        final List<Intent> targets = new ArrayList<Intent>();
        StringBuilder all = new StringBuilder();
        String saved = getSharedPreferences("park", MODE_PRIVATE).getString("famNum", "");
        for (String line : saved.split("[\\n,،;]")) {
            int colon = line.indexOf(':');
            String num = Family.normalize(line.substring(colon + 1));
            if (num.length() == 0) continue;
            String name = colon > 0 ? line.substring(0, colon).trim() : num;
            labels.add("واتساب: " + name);
            targets.add(whatsapp(num, msg));
            if (all.length() > 0) all.append(';');
            all.append(num.startsWith("0") ? num : "+" + num);
        }
        labels.add("واتساب: اختار محادثة أو گروب");
        targets.add(whatsapp("", msg));
        labels.add(all.indexOf(";") > 0 ? "SMS للكل" : "رسالة SMS");
        targets.add(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + all)).putExtra("sms_body", msg));

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle("نبّه أهلك")
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try { startActivity(targets.get(w)); }
                        catch (ActivityNotFoundException e) {
                            Toast.makeText(SendActivity.this, "ماكو تطبيق يفتحها", Toast.LENGTH_SHORT).show();
                        }
                        finish();
                    }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    public void onCancel(DialogInterface d) { finish(); }
                }).show();
    }

    private Intent whatsapp(String num, String msg) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + num + "?text=" + Uri.encode(msg)));
    }
}
