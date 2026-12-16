package iq.park.app;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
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
import android.provider.MediaStore;
import android.provider.Settings;
import java.io.File;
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
    private Button save, clear, maps, share, shot, trip, hist, auto;
    private ImageView photoView;
    private long shownPhoto = -1;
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

        photoView = new ImageView(this);
        photoView.setAdjustViewBounds(true);
        photoView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        photoView.setVisibility(View.GONE);
        photoView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent view = new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(PhotoProvider.uri("photo.jpg"), "image/jpeg")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                try { startActivity(view); }
                catch (ActivityNotFoundException e) { Toast.makeText(MainActivity.this, "ماكو تطبيق يعرض الصور", Toast.LENGTH_SHORT).show(); }
            }
        });
        root.addView(photoView, new LinearLayout.LayoutParams(-1, dp(220)));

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
        trip = button(root, "", new View.OnClickListener() {
            public void onClick(View v) { toggleTrip(); }
        });
        button(root, "طلعت (أرسل موقعي)", new View.OnClickListener() {
            public void onClick(View v) { tellFamily(Family.LEFT); }
        });
        button(root, "وصلت (أرسل موقعي)", new View.OnClickListener() {
            public void onClick(View v) { tellFamily(Family.ARRIVED); }
        });
        button(root, "إعدادات طمّن أهلك", new View.OnClickListener() {
            public void onClick(View v) { familySettings(); }
        });
        button(root, "مشاويري (البيت والعمل)", new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(MainActivity.this, PlacesActivity.class)); }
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
        shot = button(root, "صوّر المكان", new View.OnClickListener() {
            public void onClick(View v) { takePhoto(); }
        });
        clear = button(root, "امسح المكان", new View.OnClickListener() {
            public void onClick(View v) {
                confirm("تمسح المكان المحفوظ والملاحظة؟", new Runnable() {
                    public void run() {
                        prefs.edit().remove("lat").remove("lon").remove("acc").remove("time").remove("note").remove("floor").apply();
                        new File(getFilesDir(), "photo.jpg").delete();
                        note.setText("");
                        refresh();
                    }
                });
            }
        });

        hist = button(root, "محطات سابقة", new View.OnClickListener() {
            public void onClick(View v) { showHistory(); }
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
                    Toast.makeText(MainActivity.this, "ما گدرت أحدد موقعك، تأكد الـ GPS شغال", Toast.LENGTH_LONG).show();
                    return;
                }
                try {
                    startActivity(Family.intent(MainActivity.this, word, best[0].getLatitude(), best[0].getLongitude()));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(MainActivity.this, "ماكو تطبيق يفتح الرابط", Toast.LENGTH_SHORT).show();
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
        num.setHint("رقم الأهل (فارغ = تختار بواتساب)");
        num.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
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
                        prefs.edit().putString("famNum", Family.normalize(num.getText().toString()))
                                .putBoolean("famOn", car.isChecked()).apply();
                    }
                }).setNegativeButton("إلغاء", null).show();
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
        new File(getFilesDir(), "photo.jpg").delete();
        Toast.makeText(this, "انحفظ المكان", Toast.LENGTH_SHORT).show();
        refresh();
    }

    private long tripChecked;
    private boolean tripCached;

    private boolean tripRunning() {
        long now = SystemClock.elapsedRealtime();
        if (now - tripChecked < 1500) return tripCached;
        tripChecked = now;
        tripCached = tripRunningNow();
        return tripCached;
    }

    private boolean tripRunningNow() {
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            for (ActivityManager.RunningServiceInfo r : am.getRunningServices(Integer.MAX_VALUE))
                if (TripService.class.getName().equals(r.service.getClassName())) return true;
        } catch (Exception e) {
        }
        return false;
    }

    private void toggleTrip() {
        if (tripRunning()) {
            stopService(new Intent(this, TripService.class));
        } else if (!allowed()) {
            Toast.makeText(this, "التطبيق يحتاج إذن الموقع", Toast.LENGTH_SHORT).show();
            return;
        } else {
            TripService.start(this, true);
            askBackground();
        }
        tripChecked = 0;
        refresh();
        new Handler().postDelayed(new Runnable() {
            public void run() { tripChecked = 0; refresh(); }
        }, 700);
    }

    private void showHistory() {
        String h = prefs.getString("hist", "");
        if (h.length() == 0) return;
        final String[] rows = h.split(";");
        String[] names = new String[rows.length];
        for (int i = 0; i < rows.length; i++) {
            String[] f = rows[i].split(",");
            names[i] = android.text.format.DateUtils.getRelativeTimeSpanString(Long.parseLong(f[3])).toString()
                    + " (دقة " + Math.round(Float.parseFloat(f[2])) + " متر)";
        }
        new AlertDialog.Builder(this).setTitle("محطات سابقة")
                .setItems(names, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int i) { pickStop(rows[i]); }
                }).show();
    }

    private void pickStop(String row) {
        final String[] f = row.split(",");
        new AlertDialog.Builder(this).setMessage("تعتمد هذي المحطة مكان للسيارة؟")
                .setPositiveButton("اعتمده", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        prefs.edit().putString("lat", f[0]).putString("lon", f[1])
                                .putFloat("acc", Float.parseFloat(f[2])).putLong("time", Long.parseLong(f[3]))
                                .remove("note").remove("floor").apply();
                        new File(getFilesDir(), "photo.jpg").delete();
                        refresh();
                    }
                })
                .setNeutralButton("افتح الخرائط", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String at = f[0] + "," + f[1];
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at)));
                        } catch (ActivityNotFoundException e) {
                            Toast.makeText(MainActivity.this, "ماكو تطبيق خرائط", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("لا", null).show();
    }

    private void takePhoto() {
        new File(getFilesDir(), "photo_tmp.jpg").delete();
        Uri u = PhotoProvider.uri("photo_tmp.jpg");
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, u);
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("", u));
        try { startActivityForResult(i, 10); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, "ماكو تطبيق كاميرا", Toast.LENGTH_SHORT).show(); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 10) return;
        File tmp = new File(getFilesDir(), "photo_tmp.jpg");
        File ph = new File(getFilesDir(), "photo.jpg");
        if (res == RESULT_OK && tmp.length() > 0) {
            ph.delete();
            if (!tmp.renameTo(ph)) Toast.makeText(this, "ما گدرت أحفظ الصورة", Toast.LENGTH_SHORT).show();
        } else tmp.delete();
        shownPhoto = -1;
        refresh();
    }

    private Bitmap loadPhoto(File f) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int s = 1;
            while (o.outWidth / (s * 2) >= 900) s *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = s;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b == null) return null;
            int ori = new android.media.ExifInterface(f.getPath())
                    .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
            int deg = ori == 6 ? 90 : ori == 3 ? 180 : ori == 8 ? 270 : 0;
            if (deg != 0) {
                Matrix m = new Matrix();
                m.postRotate(deg);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            }
            return b;
        } catch (Exception e) {
            return null;
        }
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
        shot.setVisibility(has ? View.VISIBLE : View.GONE);
        trip.setText(tripRunning() ? "أوقف الرحلة (دا أسألك إذا وقفت)" : "ابدأ رحلة (أسألك إذا وقفت)");
        hist.setVisibility(prefs.getString("hist", "").length() > 0 ? View.VISIBLE : View.GONE);
        File ph = new File(getFilesDir(), "photo.jpg");
        long stamp = has && ph.exists() ? ph.lastModified() : 0;
        if (stamp != shownPhoto) {
            shownPhoto = stamp;
            Bitmap bmp = stamp == 0 ? null : loadPhoto(ph);
            photoView.setImageBitmap(bmp);
            photoView.setVisibility(bmp == null ? View.GONE : View.VISIBLE);
        }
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
