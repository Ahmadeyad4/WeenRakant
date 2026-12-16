package iq.park.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import java.util.ArrayList;
import java.util.List;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.hardware.*;
import android.location.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;

public class MainActivity extends Activity implements LocationListener, SensorEventListener {
    private SharedPreferences prefs;
    private LocationManager locations;
    private SensorManager sensors;
    private Location current;
    private float heading = Float.NaN;
    private TextView status, distance;
    private ArrowView arrow;
    private EditText note;
    private Button save, clear, maps, share, auto;
    private TextView autoStatus;
    private Button upd;
    private Updater updater;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("park", MODE_PRIVATE);
        locations = (LocationManager) getSystemService(LOCATION_SERVICE);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = dp(24);
        root.setPadding(p, p, p, p);
        root.setBackgroundColor(Color.WHITE);

        status = text(root, 16, Color.DKGRAY);
        status.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { fixAccess(); }
        });
        arrow = new ArrowView(this);
        root.addView(arrow, new LinearLayout.LayoutParams(dp(220), dp(220)));
        distance = text(root, 30, Color.BLACK);

        note = new EditText(this);
        note.setHint("ملاحظة: مثلاً الطابق الثاني، يم الباب");
        note.setTextColor(Color.BLACK);
        note.setHintTextColor(Color.GRAY);
        note.setText(prefs.getString("note", ""));
        note.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable s) { prefs.edit().putString("note", s.toString()).apply(); }
        });
        root.addView(note, new LinearLayout.LayoutParams(-1, -2));

        save = button(root, "احفظ مكان السيارة", new View.OnClickListener() {
            public void onClick(View v) {
                if (hasSpot()) confirm("تبدّل المكان المحفوظ بمكانك الحالي؟", new Runnable() {
                    public void run() { saveSpot(); }
                });
                else saveSpot();
            }
        });
        maps = button(root, "افتح بتطبيق الخرائط", new View.OnClickListener() {
            public void onClick(View v) { openMaps(); }
        });
        share = button(root, "شارك مكان السيارة", new View.OnClickListener() {
            public void onClick(View v) {
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, SaveService.shareText(prefs));
                startActivity(Intent.createChooser(send, "شارك مكان السيارة"));
            }
        });
        clear = button(root, "امسح المكان", new View.OnClickListener() {
            public void onClick(View v) {
                confirm("تمسح المكان المحفوظ والملاحظة؟", new Runnable() {
                    public void run() {
                        prefs.edit().remove("lat").remove("lon").remove("acc").remove("time").remove("note").remove("floor").apply();
                        note.setText("");
                        refresh();
                    }
                });
            }
        });

        auto = button(root, "", new View.OnClickListener() {
            public void onClick(View v) { setupAuto(); }
        });
        autoStatus = text(root, 14, Color.DKGRAY);

        updater = new Updater(this, new Updater.Progress() {
            public void on(String t) {
                upd.setText(t == null ? "التحقق من التحديث" : t);
                upd.setEnabled(t == null);
            }
        });
        upd = button(root, "التحقق من التحديث", new View.OnClickListener() {
            public void onClick(View v) { updater.check(true); }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.WHITE);
        scroll.addView(root);
        setContentView(scroll);

        autoStatus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (!"off".equals(mode())) askBackground(); }
        });

        List<String> ask = new ArrayList<String>();
        if (!allowed()) {
            ask.add(Manifest.permission.ACCESS_FINE_LOCATION);
            ask.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 31 && !has("android.permission.BLUETOOTH_CONNECT"))
            ask.add("android.permission.BLUETOOTH_CONNECT");
        if (!ask.isEmpty()) requestPermissions(ask.toArray(new String[0]), 1);
        updater.check(false);
    }

    @Override protected void onResume() {
        super.onResume();
        startGps();
        detectBonded();
        Sensor s = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (s != null) sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_UI);
        refresh();
    }

    @Override protected void onPause() {
        super.onPause();
        locations.removeUpdates(this);
        sensors.unregisterListener(this);
        current = null;
        heading = Float.NaN;
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        startGps();
        refresh();
        if (code == 2 && has("android.permission.BLUETOOTH_CONNECT")) chooseCar();
        if (code == 1 && !"off".equals(mode())) askBackground();
    }

    private String mode() {
        String m = prefs.getString("mode", null);
        if (m != null) return m;
        return prefs.getString("car", null) == null ? "auto" : "manual";
    }

    private boolean has(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void setupAuto() {
        if (Build.VERSION.SDK_INT >= 31 && !has("android.permission.BLUETOOTH_CONNECT"))
            requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 2);
        else chooseCar();
    }

    private void chooseCar() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        final List<BluetoothDevice> devices = new ArrayList<BluetoothDevice>();
        if (adapter != null && adapter.isEnabled()) devices.addAll(adapter.getBondedDevices());
        final int n = devices.size();
        String[] names = new String[n + 2];
        names[0] = "تعرّف تلقائي على آخر سيارة اتصلت بيها";
        for (int i = 0; i < n; i++) names[i + 1] = String.valueOf(devices.get(i).getName());
        names[n + 1] = "إيقاف الحفظ التلقائي";
        new AlertDialog.Builder(this).setTitle("الحفظ التلقائي")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) {
                        if (i == 0) {
                            prefs.edit().putString("mode", "auto").remove("car").remove("carName").apply();
                            detectBonded();
                            askBackground();
                        } else if (i == n + 1) {
                            prefs.edit().putString("mode", "off").remove("car").remove("carName").apply();
                        } else {
                            BluetoothDevice dev = devices.get(i - 1);
                            prefs.edit().putString("mode", "manual")
                                    .putString("car", dev.getAddress())
                                    .putString("carName", String.valueOf(dev.getName())).apply();
                            askBackground();
                        }
                        refresh();
                    }
                }).show();
    }

    // يدوّر بين الأجهزة المقترنة: إذا لقى جهاز واحد واضح انه سيارة يعتمده مباشرة
    private void detectBonded() {
        if (!"auto".equals(mode()) || prefs.getString("car", null) != null) return;
        if (Build.VERSION.SDK_INT >= 31 && !has("android.permission.BLUETOOTH_CONNECT")) return;
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null || !adapter.isEnabled()) return;
            BluetoothDevice found = null;
            int count = 0;
            for (BluetoothDevice d : adapter.getBondedDevices()) {
                if (CarReceiver.carScore(d) == 2) { found = d; count++; }
            }
            if (count == 1) prefs.edit().putString("car", found.getAddress())
                    .putString("carName", CarReceiver.nameOf(found)).apply();
        } catch (SecurityException e) {
        }
    }

    private void askBackground() {
        final List<String> need = new ArrayList<String>();
        if (Build.VERSION.SDK_INT >= 33 && !has("android.permission.POST_NOTIFICATIONS"))
            need.add("android.permission.POST_NOTIFICATIONS");
        boolean background = Build.VERSION.SDK_INT < 29 || has("android.permission.ACCESS_BACKGROUND_LOCATION");
        if (background) {
            if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), 3);
            return;
        }
        new AlertDialog.Builder(this)
                .setMessage("حتى يحفظ المكان والتطبيق مسدود، افتح: الأذونات ← الموقع ← السماح طوال الوقت. وبعدين من إعدادات البطارية خلي التطبيق بدون قيود.")
                .setPositiveButton("افتح الإعدادات", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { openSettings(); }
                }).setNegativeButton("بعدين", null).show();
    }

    private void openSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    private boolean allowed() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void startGps() {
        if (allowed() && locations.getAllProviders().contains(LocationManager.GPS_PROVIDER))
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this);
    }

    private void fixAccess() {
        if (!allowed())
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
        else if (!locations.isProviderEnabled(LocationManager.GPS_PROVIDER))
            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
    }

    private boolean hasSpot() { return prefs.contains("lat"); }

    private Location spot() {
        Location l = new Location("saved");
        l.setLatitude(Double.parseDouble(prefs.getString("lat", "0")));
        l.setLongitude(Double.parseDouble(prefs.getString("lon", "0")));
        l.setAccuracy(prefs.getFloat("acc", 0));
        return l;
    }

    private String savedAt() {
        long t = prefs.getLong("time", 0);
        return t == 0 ? "" : android.text.format.DateUtils.getRelativeTimeSpanString(t).toString();
    }

    private void saveSpot() {
        if (current == null) return;
        prefs.edit().putString("lat", String.valueOf(current.getLatitude()))
                .putString("lon", String.valueOf(current.getLongitude()))
                .putFloat("acc", current.getAccuracy())
                .putLong("time", System.currentTimeMillis()).remove("floor").apply();
        Toast.makeText(this, "انحفظ المكان", Toast.LENGTH_SHORT).show();
        refresh();
    }

    private void openMaps() {
        Location s = spot();
        String at = s.getLatitude() + "," + s.getLongitude();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "ماكو تطبيق خرائط", Toast.LENGTH_SHORT).show();
        }
    }

    private void refresh() {
        boolean has = hasSpot();
        String car = prefs.getString("carName", null);
        String mode = mode();
        if ("off".equals(mode)) auto.setText("الحفظ التلقائي: متوقف");
        else if ("auto".equals(mode))
            auto.setText(car == null ? "الحفظ التلقائي: تعرّف تلقائي" : "الحفظ التلقائي: " + car + " (آخر سيارة)");
        else auto.setText("الحفظ التلقائي: " + car);
        if ("off".equals(mode)) autoStatus.setText("");
        else if (Build.VERSION.SDK_INT >= 29 && !has("android.permission.ACCESS_BACKGROUND_LOCATION"))
            autoStatus.setText("ما راح يشتغل: لازم إذن الموقع \"طوال الوقت\" من إعدادات التطبيق (اضغط هنا)");
        else if ("auto".equals(mode) && car == null)
            autoStatus.setText("اتصل ببلوتوث سيارتك مرة وحدة، وبعدها يتعرف عليها لوحده");
        else autoStatus.setText("يحفظ المكان من ينفصل بلوتوث السيارة");
        save.setEnabled(current != null);
        maps.setVisibility(has ? View.VISIBLE : View.GONE);
        share.setVisibility(has ? View.VISIBLE : View.GONE);
        clear.setVisibility(has ? View.VISIBLE : View.GONE);

        if (!allowed()) status.setText("التطبيق يحتاج إذن الموقع الدقيق. اضغط هنا");
        else if (!locations.isProviderEnabled(LocationManager.GPS_PROVIDER)) status.setText("الموقع (GPS) مطفي. اضغط هنا");
        else if (current == null) status.setText("دا أدوّر على إشارة GPS... الأفضل تكون بمكان مفتوح");
        else {
            int a = Math.round(current.getAccuracy());
            status.setText("دقة الموقع: حوالي " + a + " متر" + (a > 25 ? " (انتظر شوية حتى تتحسن)" : ""));
        }

        arrow.angle = Float.NaN;
        if (!has) distance.setText("ماكو مكان محفوظ");
        else if (current == null) distance.setText("المكان محفوظ\n" + savedAt());
        else {
            Location s = spot();
            float d = current.distanceTo(s);
            if (d <= Math.max(8, current.getAccuracy())) distance.setText("إنت قريب من السيارة");
            else {
                distance.setText(d < 1000 ? Math.round(d) + " متر" : String.format("%.1f كم", d / 1000));
                if (!Float.isNaN(heading)) {
                    GeomagneticField f = new GeomagneticField((float) current.getLatitude(),
                            (float) current.getLongitude(), (float) current.getAltitude(), System.currentTimeMillis());
                    arrow.angle = (current.bearingTo(s) - heading - f.getDeclination() + 720) % 360;
                }
            }
        }
        String fl = prefs.getString("floor", null);
        if (has && fl != null) distance.setText(distance.getText() + "\n" + fl);
        arrow.invalidate();
    }

    public void onLocationChanged(Location l) { current = l; refresh(); }
    public void onProviderEnabled(String p) { refresh(); }
    public void onProviderDisabled(String p) { current = null; refresh(); }
    public void onStatusChanged(String p, int s, Bundle e) {}

    public void onSensorChanged(SensorEvent e) {
        float[] m = new float[9], o = new float[3];
        SensorManager.getRotationMatrixFromVector(m, e.values);
        SensorManager.getOrientation(m, o);
        heading = (float) Math.toDegrees(o[0]);
        refresh();
    }
    public void onAccuracyChanged(Sensor s, int a) {}

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private TextView text(LinearLayout parent, int size, int color) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(8), 0, dp(8));
        parent.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }

    private Button button(LinearLayout parent, String label, View.OnClickListener click) {
        Button x = new Button(this);
        x.setText(label);
        x.setTextSize(18);
        x.setOnClickListener(click);
        parent.addView(x, new LinearLayout.LayoutParams(-1, -2));
        return x;
    }

    private void confirm(String message, final Runnable yes) {
        new AlertDialog.Builder(this).setMessage(message)
                .setPositiveButton("إي", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { yes.run(); }
                }).setNegativeButton("لا", null).show();
    }

    static class ArrowView extends View {
        float angle = Float.NaN;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ArrowView(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2;
            paint.setColor(0xFFE3F2FD);
            c.drawCircle(w / 2, h / 2, r, paint);
            paint.setColor(0xFF1565C0);
            if (Float.isNaN(angle)) { c.drawCircle(w / 2, h / 2, r * 0.12f, paint); return; }
            c.rotate(angle, w / 2, h / 2);
            Path path = new Path();
            path.moveTo(w / 2, h / 2 - r * 0.8f);
            path.lineTo(w / 2 + r * 0.45f, h / 2 + r * 0.55f);
            path.lineTo(w / 2, h / 2 + r * 0.25f);
            path.lineTo(w / 2 - r * 0.45f, h / 2 + r * 0.55f);
            path.close();
            c.drawPath(path, paint);
        }
    }
}
