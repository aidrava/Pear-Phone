package xyz.pearos.camera

import android.content.Context
import android.graphics.*
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.View
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class GuideView(c: Context) : View(c), SensorEventListener {
    companion object {
        val NAMES = listOf("Off", "Thirds", "Golden Ratio", "Golden Spiral", "Golden Triangles", "Diagonals", "Centre Cross", "Square")
        const val PHI = 1.618034f
        private val spiral: List<FloatArray> by lazy { spiralPoints() }
        fun pen(d: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * d; setShadowLayer(2f, 0f, 0f, 0x66000000) }
        /** Golden spiral in the canonical phi x 1 rectangle: quarter arcs inside successively smaller squares. */
        private fun spiralPoints(): List<FloatArray> {
            val pts = ArrayList<FloatArray>()
            var w = PHI; var h = 1f
            var a = 1f; var b = 0f; var c = 0f; var dd = 1f; var tx = 0f; var ty = 0f
            repeat(10) {
                for (i in 0..8) {
                    val th = Math.toRadians(180.0 - 10.0 * i)
                    val x = h + h * Math.cos(th).toFloat(); val y = h * Math.sin(th).toFloat()
                    pts.add(floatArrayOf(a * x + b * y + tx, c * x + dd * y + ty))
                }
                val na = -b; val nb = a; val nc = -dd; val nd = c
                tx += (a + b) * h; ty += (c + dd) * h
                a = na; b = nb; c = nc; dd = nd
                val nw = h; h = w - h; w = nw
            }
            return pts
        }

        fun lines(cv: Canvas, W: Float, H: Float, g: Int, rot: Int, line: Paint) {
            fun l(x1: Float, y1: Float, x2: Float, y2: Float) = cv.drawLine(x1, y1, x2, y2, line)
            when (g) {
                1, 2 -> { val (p, q) = if (g == 1) 1 / 3f to 2 / 3f else 0.382f to 0.618f
                    l(W * p, 0f, W * p, H); l(W * q, 0f, W * q, H); l(0f, H * p, W, H * p); l(0f, H * q, W, H * q) }
                3 -> {
                    val path = Path(); val fx = rot and 1 != 0; val fy = rot and 2 != 0
                    spiral.forEachIndexed { i, p ->
                        var x = p[1] * W; var y = p[0] / PHI * H  // transposed: portrait frame
                        if (fx) x = W - x; if (fy) y = H - y
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    cv.drawPath(path, line)
                }
                4 -> { l(0f, 0f, W, H)
                    // Perpendiculars from the two other corners onto the diagonal.
                    for ((cx, cy) in listOf(W to 0f, 0f to H)) {
                        val dx = W; val dy = H; val t = (cx * dx + cy * dy) / (dx * dx + dy * dy)
                        l(cx, cy, t * dx, t * dy)
                    } }
                5 -> { l(0f, 0f, W, H); l(W, 0f, 0f, H) }
                6 -> { l(W / 2, 0f, W / 2, H); l(0f, H / 2, W, H / 2) }
                7 -> { val s = minOf(W, H) * 0.8f; cv.drawRect(W / 2 - s / 2, H / 2 - s / 2, W / 2 + s / 2, H / 2 + s / 2, line) }
            }
        }

        fun level(cv: Canvas, W: Float, H: Float, a: Float, d: Float) {
            val ok = abs(a) < 1f; val line = pen(d); val half = 40 * d
            line.color = if (ok) YEL else 0xCCFFFFFF.toInt()
            cv.save(); cv.rotate(a, W / 2, H / 2)
            cv.drawLine(W / 2 - half, H / 2, W / 2 - 14 * d, H / 2, line); cv.drawLine(W / 2 + 14 * d, H / 2, W / 2 + half, H / 2, line); cv.restore()
            line.color = if (ok) YEL else 0x66FFFFFF; cv.drawLine(W / 2 - 14 * d, H / 2, W / 2 + 14 * d, H / 2, line)
        }
    }
    private val d = c.resources.displayMetrics.density
    private val line = pen(d)
    private val sm = c.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private var roll = 0f; private var flat = false

    override fun onAttachedToWindow() { super.onAttachedToWindow(); sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_UI) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); sm.unregisterListener(this) }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    override fun onSensorChanged(e: SensorEvent) {
        val r = Math.toDegrees(atan2(e.values[0], e.values[1]).toDouble()).toFloat()
        val f = abs(e.values[2]) > 8f
        if (abs(r - roll) > 0.3f || f != flat) { roll = r; flat = f; invalidate() }
    }

    override fun onDraw(cv: Canvas) {
        if (Params.guide > 0) { line.color = Color.argb(Params.opacity * 255 / 100, 255, 255, 255); lines(cv, width.toFloat(), height.toFloat(), Params.guide, Params.guideRot, line) }
        if (Params.level && !flat) level(cv, width.toFloat(), height.toFloat(), if (roll > 90) roll - 180 else if (roll < -90) roll + 180 else roll, d)
    }
}
