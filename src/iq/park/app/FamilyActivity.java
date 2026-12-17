package iq.park.app;

import android.app.Activity;
import android.content.*;
import android.location.*;
import android.os.Bundle;
import android.view.View;
import android.widget.*;

/** شاشة طمّن أهلي */
public class FamilyActivity extends Activity {
    private SharedPreferences prefs;
    private LocationManager locations;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("طمّن أهلي");
        prefs = getSharedPreferences("park", MODE_PRIVATE);
        locations = (LocationManager) getSystemService(LOCATION_SERVICE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(48, 48, 48, 48);
        ScrollView s = new ScrollView(this);
        s.addView(root);
        setContentView(s);
        button(root, "طلعت (أرسل موقعي)", new View.OnClickListener() {
            public void onClick(View v) { tellFamily(Family.LEFT); }
        });
        button(root, "وصلت (أرسل موقعي)", new View.OnClickListener() {
            public void onClick(View v) { tellFamily(Family.ARRIVED); }
        });
        button(root, "راح أتأخر (أرسل موقعي)", new View.OnClickListener() {
            public void onClick(View v) { tellFamily(Family.LATE); }
        });
        button(root, "مشاويري (البيت والعمل)", new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(FamilyActivity.this, PlacesActivity.class)); }
        });
        button(root, "إعدادات طمّن أهلك", new View.OnClickListener() {
            public void onClick(View v) { familySettings(); }
        });
    }

    private void button(LinearLayout root, String text, View.OnClickListener l) {
        Button x = new Button(this);
        x.setText(text);
        x.setOnClickListener(l);
        root.addView(x);
    }

    private boolean locating;

    private void tellFamily(final String word) {
        if (locating) return;
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION}, 9);
            return;
        }
        final android.os.Handler h = new android.os.Handler();
        final Location[] best = new Location[1];
        final Runnable[] done = new Runnable[1];
        final android.location.LocationListener l = new android.location.LocationListener() {
            public void onLocationChanged(Location x) {
                if (best[0] == null || x.getAccuracy() < best[0].getAccuracy()) best[0] = x;
                if (locating && x.getAccuracy() <= 40) done[0].run();
            }
            public void onStatusChanged(String s, int a, Bundle e) {}
            public void onProviderEnabled(String s) {}
            public void onProviderDisabled(String s) {}
        };
        done[0] = new Runnable() {
            public void run() {
                if (!locating) return;
                locating = false;
                h.removeCallbacks(this);
                locations.removeUpdates(l);
                if (best[0] == null) {
                    Toast.makeText(FamilyActivity.this, "ما گدرت أحدد موقعك، تأكد الـ GPS شغال", Toast.LENGTH_LONG).show();
                    return;
                }
                try {
                    startActivity(Family.intent(FamilyActivity.this, word, best[0].getLatitude(), best[0].getLongitude()));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(FamilyActivity.this, "ماكو تطبيق يفتح الرابط", Toast.LENGTH_SHORT).show();
                }
            }
        };
        locating = true;
        Toast.makeText(this, "دا أحدد موقعك...", Toast.LENGTH_SHORT).show();
        for (String provider : new String[]{"gps", "network"}) {
            try { locations.requestLocationUpdates(provider, 500, 0, l); }
            catch (Exception e) { android.util.Log.e("park", "family loc failed", e); }
        }
        h.postDelayed(done[0], 20000);
    }

    private void familySettings() {
        final EditText num = new EditText(this);
        num.setHint("كل رقم بسطر، مثال  أمي: 07701234567");
        num.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        num.setMinLines(3);
        num.setText(prefs.getString("famNum", ""));
        final android.widget.CheckBox car = new android.widget.CheckBox(this);
        car.setText("زر \"طمّن أهلك\" بإشعارات السيارة");
        car.setChecked(Family.on(this));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(num);
        box.addView(car);
        new android.app.AlertDialog.Builder(this).setTitle("طمّن أهلك").setView(box)
                .setPositiveButton("حفظ", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        prefs.edit().putString("famNum", num.getText().toString().trim())
                                .putBoolean("famOn", car.isChecked()).apply();
                    }
                }).setNegativeButton("إلغاء", null).show();
    }
}
