package iq.park.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;

/** يعطي تطبيق الكاميرا رابط يكتب بيه صورة مكان السيارة داخل مجلد التطبيق */
public class PhotoProvider extends ContentProvider {
    static final String AUTH = "iq.park.app.photo";

    static Uri uri(String name) { return Uri.parse("content://" + AUTH + "/" + name); }

    private File file(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        if (!"photo.jpg".equals(n) && !"photo_tmp.jpg".equals(n)) throw new FileNotFoundException();
        return new File(getContext().getFilesDir(), n);
    }

    @Override public boolean onCreate() { return true; }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        File f = file(u);
        int m = mode.contains("w")
                ? ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE
                : ParcelFileDescriptor.MODE_READ_ONLY;
        return ParcelFileDescriptor.open(f, m);
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        MatrixCursor c = new MatrixCursor(new String[]{"_display_name", "_size"});
        try {
            File f = file(u);
            c.addRow(new Object[]{f.getName(), f.length()});
        } catch (Exception e) {
        }
        return c;
    }

    @Override public String getType(Uri u) { return "image/jpeg"; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
