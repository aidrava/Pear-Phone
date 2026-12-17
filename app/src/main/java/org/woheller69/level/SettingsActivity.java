package org.woheller69.level;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.PreferenceManager;

import org.woheller69.level.util.PrefKeys;
import org.woheller69.level.util.PreferenceHelper;

/** Grouped settings list; the keys and values are the upstream preferences. */
public class SettingsActivity extends AppCompatActivity {

    private SharedPreferences sp;
    private LinearLayout page, card;
    private float dp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = PreferenceManager.getDefaultSharedPreferences(this);
        dp = getResources().getDisplayMetrics().density;
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(page);
        setContentView(scroll);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.mandatorySystemGestures());
            v.setPadding(px(20), b.top + px(8), px(20), b.bottom + px(24));
            return WindowInsetsCompat.CONSUMED;
        });
        build();
    }

    private void build() {
        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.f7_chevron_left);
        back.setBackgroundResource(R.drawable.round);
        back.setPadding(px(8), px(8), px(8), px(8));
        back.setContentDescription("Back");
        back.setOnClickListener(v -> finish());
        page.addView(back, px(36), px(36));
        TextView title = text("Settings", 34, R.color.white);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(0, px(8), 0, 0);
        page.addView(title);

        group("Level");
        toggle("Show Angle", PrefKeys.PREF_SHOW_ANGLE, true);
        toggle("Lock Orientation with a Tap", PrefKeys.PREF_LOCK_ORIENTATION, false);
        toggle("Sound When Level", PrefKeys.PREF_ENABLE_SOUND, false);
        offsetRow();
        footer("Tap the level to use the current angle as zero. Tap again to go back.");

        group("Angle In");
        choice(PrefKeys.PREF_DISPLAY_TYPE, PreferenceHelper.getDisplayType(),
                new String[]{"Degrees", "Percent"},
                new int[]{PrefKeys.PREF_DISPLAY_TYPE_ANGLE, PrefKeys.PREF_DISPLAY_TYPE_INCLINATION});

        group("Movement");
        choice(PrefKeys.PREF_VISCOSITY, sp.getString(getString(PrefKeys.PREF_VISCOSITY), getString(PrefKeys.PREF_VISCOSITY_MEDIUM)),
                new String[]{"Fast", "Normal", "Steady"},
                new int[]{PrefKeys.PREF_VISCOSITY_LOW, PrefKeys.PREF_VISCOSITY_MEDIUM, PrefKeys.PREF_VISCOSITY_HIGH});

        group("Calibration");
        link("Calibrate Level", () -> calibrate(Level.CALIBRATE_LEVEL));
        link("Calibrate Ruler", () -> calibrate(Level.CALIBRATE_RULER));

        group("About");
        link("Based on Bubble by woheller69", () -> open("https://github.com/woheller69/Level"));
        link("Ruler from Privacy Friendly Ruler", () -> open("https://github.com/SecUSo/privacy-friendly-ruler"));
        link("GNU General Public License 3", () -> open("https://www.gnu.org/licenses/gpl-3.0.html"));
        link("Framework7 Icons (MIT)", () -> open("https://github.com/framework7io/framework7-icons"));
        footer("Changed for pearOS: new design, same sensor and calibration code.");
    }

    private void calibrate(String what) {
        startActivity(new Intent(this, Level.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(Level.EXTRA_CALIBRATE, what));
        finish();
    }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException ignored) {
        }
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(getColor(color));
        return t;
    }

    private void group(String name) {
        TextView h = text(name.toUpperCase(), 13, R.color.secondary);
        h.setPadding(px(16), px(24), px(16), px(6));
        page.addView(h);
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.card);
        page.addView(card);
    }

    private void footer(String s) {
        TextView f = text(s, 13, R.color.secondary);
        f.setPadding(px(16), px(6), px(16), 0);
        page.addView(f);
    }

    private LinearLayout row(String label) {
        if (card.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(getColor(R.color.hairline));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMarginStart(px(16));
            card.addView(line, lp);
        }
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(16), 0, px(16), 0);
        r.setMinimumHeight(px(46));
        r.addView(text(label, 17, R.color.white), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(r);
        return r;
    }

    private void toggle(String label, int key, boolean def) {
        LinearLayout r = row(label);
        SwitchCompat s = new SwitchCompat(this);
        s.setThumbResource(R.drawable.switch_thumb);
        s.setTrackResource(R.drawable.switch_track);
        s.setBackground(null);
        s.setSwitchMinWidth(px(51));
        s.setContentDescription(label);
        s.setChecked(sp.getBoolean(getString(key), def));
        s.setOnCheckedChangeListener((b, on) -> sp.edit().putBoolean(getString(key), on).apply());
        r.addView(s);
        r.setOnClickListener(v -> s.toggle());
    }

    private void offsetRow() {
        LinearLayout r = row("Target Angle");
        TextView value = text(PreferenceHelper.getOffsetAngle() + "°", 17, R.color.secondary);
        r.addView(value);
        SeekBar bar = new SeekBar(new ContextThemeWrapper(this, R.style.LevelTheme), null, 0, R.style.Slider);
        bar.setMax(45);
        bar.setProgress(PreferenceHelper.getOffsetAngle());
        bar.setContentDescription("Target Angle");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int progress, boolean fromUser) {
                value.setText(progress + "°");
                sp.edit().putInt("pref_offsetAngle", progress).apply();
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar b) {
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(40));
        lp.setMargins(px(6), 0, px(6), px(4));
        card.addView(bar, lp);
    }

    private void choice(int key, String current, String[] labels, int[] values) {
        ImageView[] marks = new ImageView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            String value = getString(values[i]);
            LinearLayout r = row(labels[i]);
            ImageView m = marks[i] = new ImageView(this);
            m.setImageResource(R.drawable.f7_checkmark);
            m.setColorFilter(getColor(R.color.accent));
            m.setVisibility(value.equals(current) ? View.VISIBLE : View.INVISIBLE);
            r.addView(m, px(18), px(18));
            r.setOnClickListener(v -> {
                for (ImageView o : marks) o.setVisibility(o == m ? View.VISIBLE : View.INVISIBLE);
                sp.edit().putString(getString(key), value).apply();
            });
        }
    }

    private void link(String label, Runnable run) {
        LinearLayout r = row(label);
        ImageView m = new ImageView(this);
        m.setImageResource(R.drawable.f7_chevron_right);
        m.setColorFilter(0xFF5A5A5E);
        r.addView(m, px(14), px(14));
        r.setOnClickListener(v -> run.run());
    }
}
