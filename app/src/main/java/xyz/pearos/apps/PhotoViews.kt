package xyz.pearos.apps

import android.content.Context
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView

class Square(c: Context) : ImageView(c) {
    init { scaleType = ScaleType.CENTER_CROP }
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, w)
}

/** Pinch, double-tap and drag; hands sideways drags to the pager at the picture's edge. */
class ZoomView(c: Context, private val tapped: () -> Unit) : ImageView(c) {
    private val m = Matrix(); private val f = FloatArray(9)
    private var fit = 1f; private var zoom = 1f; private var x = 0f; private var y = 0f
    private val iw get() = (drawable?.intrinsicWidth ?: 0).toFloat(); private val ih get() = (drawable?.intrinsicHeight ?: 0).toFloat()
    val zoomed get() = zoom > 1.01f
    init { scaleType = ScaleType.MATRIX }

    override fun setImageDrawable(d: Drawable?) { super.setImageDrawable(d); reset() }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); reset() }
    fun reset() { if (width == 0 || iw <= 0) return; fit = minOf(width / iw, height / ih); zoom = 1f; x = 0f; y = 0f; place() }

    private fun place() {
        val s = fit * zoom; val w = iw * s; val h = ih * s
        x = if (w <= width) (width - w) / 2 else x.coerceIn(width - w, 0f); y = if (h <= height) (height - h) / 2 else y.coerceIn(height - h, 0f)
        m.setScale(s, s); m.postTranslate(x, y); imageMatrix = m
    }
    private fun zoomTo(z: Float, px: Float, py: Float) { val n = z.coerceIn(1f, 8f); val k = n / zoom; x = px - (px - x) * k; y = py - (py - y) * k; zoom = n; place() }

    private val scale = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { zoomTo(zoom * d.scaleFactor, d.focusX, d.focusY); return true }
    })
    private val taps = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { tapped(); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            val from = zoom; val to = if (zoom > 1.1f) 1f else 2.5f
            android.animation.ValueAnimator.ofFloat(from, to).apply { duration = 260; interpolator = Motion.SMOOTH; addUpdateListener { zoomTo(it.animatedValue as Float, e.x, e.y) }; start() }
            return true
        }
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { if (zoom > 1f) { x -= dx; y -= dy; place() }; return true }
    })
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.pointerCount > 1) parent?.requestDisallowInterceptTouchEvent(true)
        scale.onTouchEvent(e); if (!scale.isInProgress) taps.onTouchEvent(e); return true
    }
    /** The pager asks this before it takes a drag. */
    override fun canScrollHorizontally(dir: Int): Boolean { val w = iw * fit * zoom; return zoom > 1.01f && w > width && if (dir < 0) x < -1f else x > width - w + 1f }
}
