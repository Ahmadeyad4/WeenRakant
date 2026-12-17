package iq.park.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** الشاشة الأولى: أيقونتين جنب بعض */
public class HomeActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout row = new LinearLayout(this);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(32, 32, 32, 32);
        tile(row, "👨‍👩‍👧\nطمّن أهلي", FamilyActivity.class);
        tile(row, "🚗\nبارك السيارة", MainActivity.class);
        setContentView(row);
    }

    private void tile(LinearLayout row, String text, final Class<?> target) {
        Button x = new Button(this);
        x.setText(text);
        x.setTextSize(22);
        x.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(HomeActivity.this, target)); }
        });
        int h = (int) (160 * getResources().getDisplayMetrics().density);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, h, 1);
        p.setMargins(16, 16, 16, 16);
        row.addView(x, p);
    }
}
