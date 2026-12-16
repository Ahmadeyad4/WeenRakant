package iq.park.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;

/** يفحص آخر إصدار على GitHub Releases وينزّله ويثبّته. رقم الإصدار = 100 + رقم الـ build. */
public class Updater {
    static final String REPO = "Ahmadeyad4/WeenRakant";

    interface Progress { void on(String text); }

    private final Activity act;
    private final Progress progress;
    private boolean busy;

    Updater(Activity a, Progress p) { act = a; progress = p; }

    private void ui(Runnable r) { if (!act.isFinishing()) act.runOnUiThread(r); }
    private void say(final String text) { ui(new Runnable() { public void run() { progress.on(text); } }); }
    private void toast(final String m) {
        ui(new Runnable() { public void run() { Toast.makeText(act, m, Toast.LENGTH_LONG).show(); } });
    }

    private int currentCode() {
        try { return act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionCode; }
        catch (Exception e) { return 0; }
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("User-Agent", "WeenRakant-Updater");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        return c;
    }

    void check(final boolean manual) {
        if (busy) return;
        busy = true;
        if (manual) say("دا أدوّر على تحديث...");
        new Thread(new Runnable() {
            public void run() {
                String apk = null;
                int code = 0;
                boolean failed = false;
                try {
                    HttpURLConnection c = open("https://api.github.com/repos/" + REPO + "/releases/latest");
                    if (c.getResponseCode() == 200) {
                        InputStream in = c.getInputStream();
                        ByteArrayOutputStream buf = new ByteArrayOutputStream();
                        byte[] b = new byte[8192];
                        int n;
                        while ((n = in.read(b)) > 0) buf.write(b, 0, n);
                        in.close();
                        JSONObject j = new JSONObject(buf.toString("UTF-8"));
                        code = 100 + Integer.parseInt(j.getString("tag_name").replaceAll("[^0-9]", ""));
                        JSONArray assets = j.getJSONArray("assets");
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            if (a.getString("name").endsWith(".apk")) apk = a.getString("browser_download_url");
                        }
                    }
                } catch (Exception e) {
                    failed = true;
                    android.util.Log.e("park", "update check failed", e);
                }
                final String fApk = apk;
                final int fCode = code;
                final boolean fFailed = failed;
                ui(new Runnable() {
                    public void run() {
                        busy = false;
                        progress.on(null);
                        if (fApk != null && fCode > currentCode()) offer(fApk);
                        else if (manual) Toast.makeText(act, fFailed ? "ما گدرت أتصل بالإنترنت"
                                : "التطبيق محدّث", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }).start();
    }

    private void offer(final String apk) {
        new AlertDialog.Builder(act).setMessage("اكو تحديث جديد للتطبيق. تنزله وتثبته هسه؟")
                .setPositiveButton("نزّل", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { download(apk); }
                }).setNegativeButton("بعدين", null).show();
    }

    private void download(final String apk) {
        if (busy) return;
        if (Build.VERSION.SDK_INT >= 26 && !act.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(act)
                    .setMessage("لازم تسمح للتطبيق بتثبيت التحديثات: فعّل \"السماح من هذا المصدر\" وارجع للتطبيق.")
                    .setPositiveButton("افتح الإعدادات", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            act.startActivity(new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES",
                                    Uri.parse("package:" + act.getPackageName())));
                        }
                    }).setNegativeButton("بعدين", null).show();
            return;
        }
        busy = true;
        say("دا أنزّل التحديث...");
        new Thread(new Runnable() {
            public void run() {
                PackageInstaller.Session session = null;
                PackageInstaller pi = act.getPackageManager().getPackageInstaller();
                int id = -1;
                try {
                    HttpURLConnection c = open(apk);
                    int total = c.getContentLength();
                    id = pi.createSession(new PackageInstaller.SessionParams(
                            PackageInstaller.SessionParams.MODE_FULL_INSTALL));
                    session = pi.openSession(id);
                    InputStream in = c.getInputStream();
                    OutputStream out = session.openWrite("WeenRakant.apk", 0, total > 0 ? total : -1);
                    byte[] buf = new byte[65536];
                    int n, last = -1;
                    long done = 0;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                        done += n;
                        if (total > 0) {
                            int pct = (int) (done * 100 / total);
                            if (pct != last) { last = pct; say("دا أنزّل التحديث... " + pct + "%"); }
                        }
                    }
                    session.fsync(out);
                    out.close();
                    in.close();
                    // MUTABLE على أندرويد 12+ حتى يضيف النظام نتيجة التثبيت
                    int flags = 0x08000000 | (Build.VERSION.SDK_INT >= 31 ? 0x02000000 : 0);
                    PendingIntent pend = PendingIntent.getBroadcast(act, id,
                            new Intent(act, InstallReceiver.class), flags);
                    session.commit(pend.getIntentSender());
                    session.close();
                    session = null;
                } catch (Exception e) {
                    android.util.Log.e("park", "update failed", e);
                    try { if (session != null) session.abandon(); } catch (Exception ignore) {}
                    toast("فشل تنزيل التحديث، جرّب مرة ثانية");
                }
                ui(new Runnable() {
                    public void run() { busy = false; progress.on(null); }
                });
            }
        }).start();
    }
}
