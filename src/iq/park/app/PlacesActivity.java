package iq.park.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import android.view.View;
import android.widget.*;

/** شاشة مشاويري: تحديد البيت والعمل ومكان ثاني */
public class PlacesActivity extends Activity {
    private LinearLayout root;
    private LocationListener waiting;
    private final Handler handler = new Handler();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("مشاويري");
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(48, 48, 48, 48);
        ScrollView s = new ScrollView(this);
        s.addView(root);
        setContentView(s);
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)
                || (Build.VERSION.SDK_INT >= 33 && !granted("android.permission.POST_NOTIFICATIONS")))
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION, "android.permission.POST_NOTIFICATIONS"}, 1);
        PlaceReceiver.register(this);
        draw();
    }

    private boolean granted(String perm) {
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private void toast(String t) { Toast.makeText(this, t, Toast.LENGTH_LONG).show(); }

    private Button button(String t, View.OnClickListener l) {
        Button x = new Button(this);
        x.setText(t);
        x.setOnClickListener(l);
        root.addView(x);
        return x;
    }

    private void draw() {
        root.removeAllViews();
        TextView info = new TextView(this);
        info.setText("اوگف بالمكان واضغط عليه حتى ينحفظ. لازم إذن الموقع \"السماح طوال الوقت\".");
        root.addView(info);
        if (Build.VERSION.SDK_INT >= 29 && !granted("android.permission.ACCESS_BACKGROUND_LOCATION"))
            button("فعّل الموقع طوال الوقت", new View.OnClickListener() {
                public void onClick(View v) {
                    requestPermissions(new String[]{"android.permission.ACCESS_BACKGROUND_LOCATION"}, 2);
                }
            });
        for (int n = 0; n < PlaceReceiver.KEYS.length; n++) {
            final int i = n;
            final String k = PlaceReceiver.KEYS[i];
            boolean set = PlaceReceiver.prefs(this).contains(k + "Lat");
            button(PlaceReceiver.name(this, i) + (set ? " ✓ (حدّث المكان)" : " (احفظ مكانه)"),
                    new View.OnClickListener() {
                        public void onClick(View v) { locate(i); }
                    });
            if (i == 2) button("غيّر اسم المكان الثاني", new View.OnClickListener() {
                public void onClick(View v) { rename(i); }
            });
            if (set) button("امسح " + PlaceReceiver.name(this, i), new View.OnClickListener() {
                public void onClick(View v) {
                    PlaceReceiver.prefs(PlacesActivity.this).edit()
                            .remove(k + "Lat").remove(k + "Lon").remove(k + "In").apply();
                    PlaceReceiver.register(PlacesActivity.this);
                    draw();
                }
            });
        }
    }

    private void rename(final int i) {
        final EditText e = new EditText(this);
        e.setText(PlaceReceiver.name(this, i));
        new AlertDialog.Builder(this).setTitle("اسم المكان").setView(e)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String t = e.getText().toString().trim();
                        if (t.length() > 0) PlaceReceiver.prefs(PlacesActivity.this).edit()
                                .putString(PlaceReceiver.KEYS[i] + "Name", t).apply();
                        draw();
                    }
                }).show();
    }

    private void stopWaiting() {
        if (waiting == null) return;
        ((LocationManager) getSystemService(LOCATION_SERVICE)).removeUpdates(waiting);
        waiting = null;
        handler.removeCallbacksAndMessages(null);
    }

    private void locate(final int i) {
        stopWaiting();
        LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        waiting = new LocationListener() {
            public void onLocationChanged(Location l) {
                if (l.getAccuracy() > 50) return;
                stopWaiting();
                String k = PlaceReceiver.KEYS[i];
                PlaceReceiver.prefs(PlacesActivity.this).edit()
                        .putString(k + "Lat", String.valueOf(l.getLatitude()))
                        .putString(k + "Lon", String.valueOf(l.getLongitude()))
                        .putBoolean(k + "In", true).apply();
                PlaceReceiver.register(PlacesActivity.this);
                toast("انحفظ " + PlaceReceiver.name(PlacesActivity.this, i));
                draw();
            }
            public void onStatusChanged(String s, int a, Bundle e) {}
            public void onProviderEnabled(String s) {}
            public void onProviderDisabled(String s) {}
        };
        try {
            for (String pr : lm.getProviders(true)) lm.requestLocationUpdates(pr, 1000, 0, waiting);
        } catch (SecurityException e) {
            waiting = null;
            toast("انطي إذن الموقع أول");
            return;
        }
        toast("دا أحدد المكان...");
        handler.postDelayed(new Runnable() {
            public void run() { stopWaiting(); toast("ما گدرت أحدد المكان بدقة، جرّب مرة ثانية"); }
        }, 30000);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) { draw(); }

    @Override protected void onDestroy() {
        stopWaiting();
        super.onDestroy();
    }
}
