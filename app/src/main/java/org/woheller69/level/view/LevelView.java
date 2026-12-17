package org.woheller69.level.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.View;

import org.woheller69.level.orientation.Orientation;
import org.woheller69.level.util.PreferenceHelper;

/**
 * Flat level: a horizon when the phone stands on an edge, two circles when it lies flat.
 * Horizon, circles and the number are XOR-ed in one layer, so each is cut out of the others.
 */
public class LevelView extends View {

    public interface LockListener {
        void onLock(boolean locked);
    }

    private static final int GREEN = 0xFF34C759;
    private static final int RED = 0xFFFF3B30;
    /** Level is entered below IN degrees and left above OUT, so it does not flicker at the limit. */
    private static final float IN = 0.8f, OUT = 1f;

    private final Paint shape = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    private Orientation orientation;
    /** Targets from the sensor, and the smoothed values that are drawn (degrees). x = edge tilt or roll, y = pitch */
    private float targetX, targetY, x, y;
    /** Zero point set by a tap */
    private float refX, refY;
    private boolean hasRef, locked, level;
    private long lastFrame;

    private boolean showAngle, percent, lockEnabled;
    private int offset;
    private float tau;
    private LockListener lockListener;

    public LevelView(Context context, AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        shape.setColor(Color.WHITE);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        setOnClickListener(v -> tap());
        loadPrefs();
    }

    public void setLockListener(LockListener l) {
        lockListener = l;
    }

    public void loadPrefs() {
        showAngle = PreferenceHelper.getShowAngle();
        percent = PreferenceHelper.isDisplayTypeInclination();
        lockEnabled = PreferenceHelper.getOrientationLocked();
        offset = PreferenceHelper.getOffsetAngle();
        // upstream coefficients 0.6 / 0.4 / 0.2 become time constants of 80 / 120 / 240 ms
        tau = (float) (48 / PreferenceHelper.getViscosityCoefficient());
        if (!lockEnabled) locked = false;
        invalidate();
    }

    public boolean isLevel() {
        return level;
    }

    /** Back to the calibrated zero */
    public void clearReference() {
        hasRef = false;
        refX = refY = 0;
        invalidate();
    }

    private void tap() {
        if (orientation == null) return;
        if (lockEnabled) {
            locked = !locked;
            if (lockListener != null) lockListener.onLock(locked);
        } else {
            hasRef = !hasRef;
            refX = hasRef ? x : 0;
            refY = hasRef ? y : 0;
        }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        invalidate();
    }

    public void onOrientationChanged(Orientation o, float pitch, float roll, float balance) {
        float nx, ny = 0;
        switch (o) {
            case TOP:
                nx = balance - offset;
                break;
            case BOTTOM:
                nx = -balance - offset;
                break;
            case RIGHT:
                nx = pitch - offset;
                break;
            case LEFT:
                nx = -pitch - offset;
                break;
            default:
                nx = roll;
                ny = pitch + offset;
        }
        if (o != orientation) {
            orientation = o;
            x = nx;
            y = ny;
            hasRef = false;
            refX = refY = 0;
        }
        targetX = nx;
        targetY = ny;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (orientation == null) return;
        long now = SystemClock.uptimeMillis();
        float k = 1 - (float) Math.exp(-Math.min(now - lastFrame, 100) / tau);
        lastFrame = now;
        x += (targetX - x) * k;
        y += (targetY - y) * k;

        boolean flat = orientation == Orientation.LANDING;
        float dx = x - refX, dy = y - refY;
        double tilt = flat ? Math.toDegrees(Math.acos(Math.cos(Math.toRadians(dx)) * Math.cos(Math.toRadians(dy))))
                : Math.abs(dx);
        boolean wasLevel = level;
        level = tilt < (level ? OUT : IN);
        if (level && !wasLevel) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);

        int w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        c.drawColor(hasRef && !level ? RED : Color.BLACK);

        // level: plain white number over green. Otherwise everything is cut out of everything else.
        int layer = level ? 0 : c.saveLayer(0, 0, w, h, null);
        shape.setColor(level ? GREEN : Color.WHITE);
        PorterDuffXfermode xor = level ? null : new PorterDuffXfermode(PorterDuff.Mode.XOR);
        shape.setXfermode(xor);
        text.setXfermode(xor);

        if (flat) {
            float r = w * 0.29f;
            float mx = 0, my = 0;
            if (!level) {
                // towards the raised side, 3dp for each degree, never fully off the screen
                mx = dx * 3 * dp;
                my = dy * 3 * dp;
                float d = (float) Math.hypot(mx, my), max = r * 1.2f;
                if (d > max) {
                    mx *= max / d;
                    my *= max / d;
                }
            }
            c.drawCircle(cx + mx, cy + my, r, shape);
            if (!level) c.drawCircle(cx - mx, cy - my, r, shape);
        } else {
            float far = w + h;
            c.save();
            c.rotate(nominal() + (level ? 0 : dx), cx, cy);
            c.drawRect(cx - far, cy, cx + far, cy + far, shape);
            c.restore();
        }

        if (showAngle) {
            text.setTextSize(w * 0.28f);
            String s = label(level ? 0 : tilt);
            c.save();
            c.rotate(flat ? 0 : nominal(), cx, cy);
            // the degree sign hangs outside so that the digits stay centred
            String unit = s.substring(s.length() - 1), digits = s.substring(0, s.length() - 1);
            float base = cy - (text.ascent() + text.descent()) / 2;
            c.drawText(digits, cx, base, text);
            float half = text.measureText(digits) / 2;
            if (percent) text.setTextSize(w * 0.12f);
            c.drawText(unit, cx + half + text.measureText(unit) / 2, base, text);
            c.restore();
            setContentDescription(s);
        }
        if (!level) c.restoreToCount(layer);

        if (locked) {
            text.setXfermode(null);
            text.setTextSize(13 * dp);
            c.drawText("Orientation Locked", cx, h - 16 * dp, text);
        }
        if (Math.abs(targetX - x) + Math.abs(targetY - y) > 0.02f) postInvalidateOnAnimation();
    }

    /** Screen rotation (clockwise) that puts the number upright for the edge the phone stands on. */
    private int nominal() {
        switch (orientation) {
            case RIGHT:
                return 90;
            case BOTTOM:
                return 180;
            case LEFT:
                return -90;
            default:
                return 0;
        }
    }

    private String label(double tilt) {
        if (!percent) return Math.round(tilt) + "°";
        return Math.min(999, Math.round(100 * Math.tan(Math.toRadians(Math.min(tilt, 89))))) + "%";
    }
}
