package org.woheller69.level.view;

// based on https://github.com/SecUSo/privacy-friendly-ruler, published under GPL3.0 license

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/** Ruler along the left screen edge with a yellow line that can be dragged. */
public class RulerView extends View {

    private static final int YELLOW = 0xFFFFD60A;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp, sp;
    private double dpmm = 10;
    private boolean inch;
    private float zero;
    private double lineMm = 50;
    private float lastY;

    public RulerView(Context context, AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        sp = getResources().getDisplayMetrics().scaledDensity;
        zero = 24 * dp;
    }

    /** Distance of the 0 mark from the top of the view, in pixels */
    public void setZero(float px) {
        zero = px;
        invalidate();
    }

    public void setInch(boolean value) {
        inch = value;
        invalidate();
    }

    public void setCalib(double pxPerMm) {
        dpmm = pxPerMm;
        invalidate();
    }

    public double getLineMm() {
        return lineMm;
    }

    public void setLineMm(double mm) {
        lineMm = mm;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(Color.BLACK);
        int h = getHeight(), w = getWidth();
        if (h == 0) return;
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(20 * sp);

        double step = inch ? dpmm * 25.4 / 16 : dpmm;
        int big = inch ? 16 : 10, mid = inch ? 8 : 5;
        for (int i = 0; zero + i * step < h; i++) {
            float y = (float) (zero + i * step);
            float len;
            if (i % big == 0) len = 44 * dp;
            else if (i % mid == 0) len = 30 * dp;
            else if (inch && i % 4 == 0) len = 22 * dp;
            else if (inch && i % 2 == 0) len = 16 * dp;
            else len = inch ? 11 * dp : 18 * dp;
            paint.setColor(i % mid == 0 ? Color.WHITE : 0xFF8D8D93);
            paint.setStrokeWidth(i % big == 0 ? 2 * dp : dp);
            c.drawLine(0, y, len, y, paint);
            if (i % big == 0) c.drawText(String.valueOf(i / big), 52 * dp, y + 7 * sp, paint);
        }

        lineMm = Math.max(0, Math.min(lineMm, (h - zero - 4 * dp) / dpmm));
        float y = (float) (zero + lineMm * dpmm);
        paint.setColor(YELLOW);
        paint.setStrokeWidth(2 * dp);
        c.drawLine(0, y, w, y, paint);

        // reading in a rounded label, centred on the line and kept inside the view
        String s = reading();
        setContentDescription(s);
        paint.setTextSize(22 * sp);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextAlign(Paint.Align.CENTER);
        float hw = paint.measureText(s) / 2 + 18 * dp, hh = 22 * dp, cx = w * 0.56f;
        float cy = Math.max(hh + 2 * dp, Math.min(y, h - hh - 2 * dp));
        c.drawRoundRect(cx - hw, cy - hh, cx + hw, cy + hh, hh, hh, paint);
        paint.setColor(Color.BLACK);
        c.drawText(s, cx, cy - (paint.ascent() + paint.descent()) / 2, paint);
    }

    private String reading() {
        return inch ? String.format(Locale.getDefault(), "%.2f in", lineMm / 25.4)
                : String.format(Locale.getDefault(), "%.1f cm", lineMm / 10);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastY = e.getY();
                // far from the line: bring it under the finger. Near it: drag without a jump.
                if (Math.abs(e.getY() - (zero + lineMm * dpmm)) > 40 * dp) move((e.getY() - zero) / dpmm);
                return true;
            case MotionEvent.ACTION_MOVE:
                move(lineMm + (e.getY() - lastY) / dpmm);
                lastY = e.getY();
                return true;
        }
        return super.onTouchEvent(e);
    }

    private void move(double mm) {
        double unit = inch ? 25.4 : 10;
        mm = Math.max(0, mm);
        if ((int) (mm / unit) != (int) (lineMm / unit)) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        lineMm = mm;
        invalidate();
    }
}
