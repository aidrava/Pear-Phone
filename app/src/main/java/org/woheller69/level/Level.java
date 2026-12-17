package org.woheller69.level;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.preference.PreferenceManager;

import org.woheller69.level.orientation.Orientation;
import org.woheller69.level.orientation.OrientationListener;
import org.woheller69.level.orientation.OrientationProvider;
import org.woheller69.level.util.PreferenceHelper;
import org.woheller69.level.view.LevelView;
import org.woheller69.level.view.RulerView;

/** The two tabs: Measure (on-screen ruler) and Level. */
public class Level extends AppCompatActivity implements OrientationListener {

    static final String EXTRA_CALIBRATE = "calibrate";
    static final String CALIBRATE_LEVEL = "level";
    static final String CALIBRATE_RULER = "ruler";

    private static final String PREF_TAB = "pref_level_tab";
    private static final String PREF_INCH = "pref_inch";
    private static final String PREF_LINE = "pref_line_mm";
    private static final String PREF_FINE = "pref_rulercal";
    private static final String PREF_COARSE = "pref_rulercoarsecal";

    private OrientationProvider provider;
    private SharedPreferences sp;
    private LevelView levelView;
    private RulerView rulerView;
    private View calib;
    private SeekBar fine, coarse;
    private boolean levelTab, resumed;

    private SoundPool soundPool;
    private boolean soundEnabled;
    private int bipSoundID;
    private int bipRate;
    private long lastBip;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.main);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sp = PreferenceManager.getDefaultSharedPreferences(this);
        provider = OrientationProvider.getInstance(this);
        levelView = findViewById(R.id.main_levelView);
        rulerView = findViewById(R.id.ruler);
        calib = findViewById(R.id.calib);
        fine = findViewById(R.id.fine);
        coarse = findViewById(R.id.coarse);
        View top = findViewById(R.id.top), tabs = findViewById(R.id.tabs);
        float dp = getResources().getDisplayMetrics().density;

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.mandatorySystemGestures());
            top.setPadding(0, bars.top + (int) (10 * dp), (int) (16 * dp), 0);
            tabs.setPadding(0, 0, 0, bars.bottom);
            rulerView.setZero(bars.top + 16 * dp);
            return WindowInsetsCompat.CONSUMED;
        });

        levelView.setLockListener(locked -> provider.setLocked(locked));
        findViewById(R.id.more).setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.tab_measure).setOnClickListener(v -> showTab(false));
        findViewById(R.id.tab_level).setOnClickListener(v -> showTab(true));
        findViewById(R.id.cm).setOnClickListener(v -> setInch(false));
        findViewById(R.id.inch).setOnClickListener(v -> setInch(true));

        SeekBar.OnSeekBarChangeListener calibListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                rulerView.setCalib(getDpmmCal(fine.getProgress(), coarse.getProgress()));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                saveRulerCalibration();
            }
        };
        fine.setProgress(sp.getInt(PREF_FINE, 100));
        coarse.setProgress(sp.getInt(PREF_COARSE, 2000));
        rulerView.setCalib(getDpmmCal(fine.getProgress(), coarse.getProgress()));
        fine.setOnSeekBarChangeListener(calibListener);
        coarse.setOnSeekBarChangeListener(calibListener);
        findViewById(R.id.calib_reset).setOnClickListener(v -> {
            fine.setProgress(100);
            coarse.setProgress(2000);
            saveRulerCalibration();
        });
        findViewById(R.id.calib_done).setOnClickListener(v -> calib.setVisibility(View.GONE));

        rulerView.setLineMm(sp.getFloat(PREF_LINE, 50));
        setInch(sp.getBoolean(PREF_INCH, false));
        showTab(sp.getBoolean(PREF_TAB, false));

        soundPool = new SoundPool.Builder()
                .setMaxStreams(1)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .build())
                .build();
        bipSoundID = soundPool.load(this, R.raw.bip, 1);
        bipRate = getResources().getInteger(R.integer.bip_rate);
    }

    /** Settings sends the calibration requests here, because the sensor runs only in this activity. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        String what = intent.getStringExtra(EXTRA_CALIBRATE);
        if (CALIBRATE_RULER.equals(what)) {
            showTab(false);
            calib.setVisibility(View.VISIBLE);
        } else if (CALIBRATE_LEVEL.equals(what)) {
            showTab(true);
            Alert.show(this, R.string.calibrate_title, R.string.calibrate_message,
                    R.string.calibrate, () -> provider.saveCalibration(),
                    R.string.reset, () -> provider.resetCalibration());
        }
    }

    private void showTab(boolean level) {
        levelTab = level;
        levelView.setVisibility(level ? View.VISIBLE : View.GONE);
        rulerView.setVisibility(level ? View.GONE : View.VISIBLE);
        findViewById(R.id.units).setVisibility(level ? View.GONE : View.VISIBLE);
        if (level) calib.setVisibility(View.GONE);
        findViewById(R.id.tab_level).setSelected(level);
        findViewById(R.id.tab_measure).setSelected(!level);
        updateSensor();
    }

    private void setInch(boolean inch) {
        rulerView.setInch(inch);
        findViewById(R.id.inch).setSelected(inch);
        findViewById(R.id.cm).setSelected(!inch);
        sp.edit().putBoolean(PREF_INCH, inch).apply();
    }

    private void saveRulerCalibration() {
        sp.edit().putInt(PREF_FINE, fine.getProgress()).putInt(PREF_COARSE, coarse.getProgress()).apply();
    }

    /** The sensor runs only while the Level tab is on screen. */
    private void updateSensor() {
        boolean want = resumed && levelTab;
        if (want == provider.isListening()) return;
        if (!want) {
            provider.stopListening();
        } else if (provider.isSupported()) {
            provider.startListening(this);
        } else {
            Toast.makeText(this, R.string.not_supported, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        soundEnabled = PreferenceHelper.getSoundEnabled();
        levelView.loadPrefs();
        if (!PreferenceHelper.getOrientationLocked()) provider.setLocked(false);
        updateSensor();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        updateSensor();
        sp.edit().putBoolean(PREF_TAB, levelTab).putFloat(PREF_LINE, (float) rulerView.getLineMm()).apply();
    }

    @Override
    public void onDestroy() {
        soundPool.release();
        provider.setLocked(false);
        super.onDestroy();
    }

    @Override
    public void onOrientationChanged(Orientation orientation, float pitch, float roll, float balance) {
        levelView.onOrientationChanged(orientation, pitch, roll, balance);
        if (soundEnabled && levelView.isLevel() && System.currentTimeMillis() - lastBip > bipRate) {
            AudioManager mgr = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            float volume = (float) mgr.getStreamVolume(AudioManager.STREAM_RING)
                    / mgr.getStreamMaxVolume(AudioManager.STREAM_RING);
            lastBip = System.currentTimeMillis();
            soundPool.play(bipSoundID, volume, volume, 1, 0, 1);
        }
    }

    @Override
    public void onCalibrationReset(boolean success) {
        levelView.clearReference();
        Toast.makeText(this, success ? R.string.calibrate_restored : R.string.calibrate_failed, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onCalibrationSaved(boolean success) {
        levelView.clearReference();
        Toast.makeText(this, success ? R.string.calibrate_saved : R.string.calibrate_failed, Toast.LENGTH_SHORT).show();
    }

    public float getDpmmCal(int progress, int coarseProgress) {
        float dpmm = (float) (getResources().getDisplayMetrics().ydpi / 25.4);
        return dpmm * (1 + (progress + coarseProgress - 100f - 2000f) / 5000f);
    }
}
