package org.woheller69.level;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Flat alert with a title, a message and stacked buttons (action, destructive action, Cancel). */
final class Alert {

    static void show(Activity a, int title, int message, int action, Runnable onAction, int destructive, Runnable onDestructive) {
        float dp = a.getResources().getDisplayMetrics().density;
        Dialog d = new Dialog(a, R.style.Alert);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.alert);
        int p = (int) (16 * dp);
        TextView t = text(a, title, 17, R.color.white, true);
        t.setPadding(p, (int) (20 * dp), p, (int) (4 * dp));
        box.addView(t);
        TextView m = text(a, message, 13, R.color.white, false);
        m.setPadding(p, 0, p, (int) (20 * dp));
        box.addView(m);
        button(a, d, box, action, R.color.accent, true, onAction);
        button(a, d, box, destructive, R.color.red, false, onDestructive);
        button(a, d, box, android.R.string.cancel, R.color.accent, false, null);
        d.setContentView(box, new ViewGroup.LayoutParams((int) (280 * dp), ViewGroup.LayoutParams.WRAP_CONTENT));
        d.show();
        d.getWindow().setLayout((int) (280 * dp), ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static TextView text(Activity a, int s, int sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(a.getColor(color));
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private static void button(Activity a, Dialog d, LinearLayout box, int s, int color, boolean bold, Runnable run) {
        View line = new View(a);
        line.setBackgroundColor(0xFF48484A);
        box.addView(line, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        TextView b = text(a, s, 17, color, bold);
        b.setOnClickListener(v -> {
            d.dismiss();
            if (run != null) run.run();
        });
        box.addView(b, ViewGroup.LayoutParams.MATCH_PARENT, (int) (44 * a.getResources().getDisplayMetrics().density));
    }
}
