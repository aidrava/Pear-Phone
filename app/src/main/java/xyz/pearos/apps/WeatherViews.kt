package xyz.pearos.apps

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** Weather glyph in iOS colours, drawn from shapes. */
class WxIcon(c: Context, private val kind: Int, private val day: Boolean) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) / 24f; c.translate((width - 24 * s) / 2, (height - 24 * s) / 2); c.scale(s, s)
        fun sun(x: Float, y: Float, r: Float) { p.color = 0xFFFFD426.toInt(); p.style = Paint.Style.FILL; c.drawCircle(x, y, r, p); p.style = Paint.Style.STROKE; p.strokeWidth = 1.7f; for (i in 0..7) { val a = i * Math.PI / 4; val k = cos(a).toFloat(); val m = sin(a).toFloat(); c.drawLine(x + k * (r + 2.2f), y + m * (r + 2.2f), x + k * (r + 4), y + m * (r + 4), p) }; p.style = Paint.Style.FILL }
        fun moon(x: Float, y: Float, r: Float) { p.color = Color.WHITE; p.style = Paint.Style.FILL; val m = Path().apply { addCircle(x, y, r, Path.Direction.CW); op(Path().apply { addCircle(x + r * 0.55f, y - r * 0.35f, r * 0.85f, Path.Direction.CW) }, Path.Op.DIFFERENCE) }; c.drawPath(m, p) }
        fun cloud(dy: Float) { p.color = 0xFFF2F4F8.toInt(); p.style = Paint.Style.FILL; c.drawCircle(8f, 13f + dy, 4f, p); c.drawCircle(13f, 10.5f + dy, 5f, p); c.drawCircle(17.5f, 13.5f + dy, 3.5f, p); c.drawRoundRect(4.2f, 12.5f + dy, 21f, 17f + dy, 2.2f, 2.2f, p) }
        fun drops(col: Int, dot: Boolean) { p.color = col; p.strokeWidth = 1.7f; p.style = Paint.Style.STROKE; for (x in listOf(8f, 12.5f, 17f)) if (dot) c.drawPoint(x, 18.5f, p.apply { strokeWidth = 2.6f }) else c.drawLine(x, 17f, x - 1.3f, 20.5f, p); if (dot) for (x in listOf(10f, 15f)) c.drawPoint(x, 21.7f, p) }
        when (kind) {
            0 -> if (day) sun(12f, 12f, 5f) else moon(12f, 12f, 7.5f)
            1 -> { if (day) sun(16.5f, 7.5f, 3.6f) else moon(17f, 7f, 4.6f); cloud(2f) }
            3 -> { cloud(-3f); p.color = 0xB3FFFFFF.toInt(); p.strokeWidth = 1.7f; c.drawLine(5f, 17.5f, 19f, 17.5f, p); c.drawLine(7f, 20.8f, 17f, 20.8f, p) }
            4 -> { cloud(-3f); drops(0xFF5AC8FA.toInt(), false) }
            5 -> { cloud(-3f); drops(Color.WHITE, true) }
            6 -> { cloud(-3f); p.color = 0xFFFFD426.toInt(); p.style = Paint.Style.FILL; c.drawPath(Path().apply { moveTo(13.5f, 12.5f); lineTo(9f, 18f); lineTo(12f, 18f); lineTo(10.5f, 22.5f); lineTo(15.5f, 16.3f); lineTo(12.5f, 16.3f); close() }, p) }
            else -> cloud(0f)
        }
    }
}

/** Slowly moving sky, with rain, snow, stars or clouds. About 25 fps and only while visible, for the slow GPU. */
class Sky(c: Context, private val kind: Int, private val day: Boolean) : View(c) {
    private val p = Paint(); private val q = Paint(Paint.ANTI_ALIAS_FLAG); private val m = Matrix(); private var g: LinearGradient? = null; private val d = resources.displayMetrics.density
    private val seed = java.util.Random(7).let { r -> FloatArray(240) { r.nextFloat() } }; private val lines = FloatArray(240); private var puff: RadialGradient? = null
    private val colors = when { !day && kind <= 1 -> intArrayOf(0xFF050B24.toInt(), 0xFF17224F.toInt(), 0xFF3A4378.toInt()); !day -> intArrayOf(0xFF0A0F1C.toInt(), 0xFF1D2638.toInt(), 0xFF364258.toInt())
        kind == 0 -> intArrayOf(0xFF1C62B8.toInt(), 0xFF3F8FDB.toInt(), 0xFF8CC3EE.toInt()); kind == 1 -> intArrayOf(0xFF2B659F.toInt(), 0xFF5490C2.toInt(), 0xFF93B7D2.toInt()); kind == 5 -> intArrayOf(0xFF56708C.toInt(), 0xFF7F98B1.toInt(), 0xFFA9BBCB.toInt()); kind == 6 -> intArrayOf(0xFF1C222E.toInt(), 0xFF38414F.toInt(), 0xFF545E6C.toInt())
        else -> intArrayOf(0xFF3E5063.toInt(), 0xFF5F7285.toInt(), 0xFF8394A3.toInt()) }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { g = LinearGradient(0f, 0f, w * 0.25f, h * 1.35f, colors, null, Shader.TileMode.CLAMP); p.shader = g; puff = RadialGradient(0f, 0f, 1f, 0x2EFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP) }
    override fun onVisibilityAggregated(v: Boolean) { super.onVisibilityAggregated(v); if (v) invalidate() }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val t = SystemClock.uptimeMillis() % 3_600_000 / 1000f
        m.setTranslate(0f, -h * 0.16f * (1 + sin(t / 6))); g?.setLocalMatrix(m); c.drawRect(0f, 0f, w, h, p)
        if (!day && kind <= 1) { q.shader = null; q.color = Color.WHITE; for (i in 0 until 50) { q.alpha = (90 + 110 * sin(t * (0.5f + seed[i + 120]) + i)).toInt().coerceIn(20, 200); c.drawCircle(seed[i * 2] * w, seed[i * 2 + 1] * h * 0.55f, d * (0.5f + seed[i + 60] * 0.7f), q) } }
        if (day && kind == 0) glow(c, w * 0.85f, h * 0.08f, w * (0.75f + 0.05f * sin(t / 2)))
        if (kind in 1..3 || kind >= 4) for (i in 0..2) { val x = ((seed[i] + t * 0.006f * (i + 1)) % 1f) * w * 1.8f - w * 0.4f; glow(c, x, h * (0.08f + 0.09f * i), w * 0.5f) }
        if (kind == 4 || kind == 6) { q.shader = null; q.color = 0x66CFE6FF; q.strokeWidth = 1.2f * d; val len = 16 * d
            for (i in 0 until 60) { val y = ((seed[i] + t * (0.9f + seed[i + 60] * 0.5f)) % 1f) * (h + len) - len; val x = seed[i + 120] * w * 1.1f - y * 0.06f; lines[i * 4] = x; lines[i * 4 + 1] = y; lines[i * 4 + 2] = x - len * 0.12f; lines[i * 4 + 3] = y + len }
            c.drawLines(lines, q)
            if (kind == 6) { val f = t % 7f; if (f < 0.12f || f in 0.2f..0.28f) c.drawColor(0x40FFFFFF) } }
        if (kind == 5) { q.shader = null; q.color = 0xCCFFFFFF.toInt(); for (i in 0 until 50) { val y = ((seed[i] + t * (0.05f + seed[i + 60] * 0.06f)) % 1f) * h; c.drawCircle(seed[i + 120] * w + sin(t + i) * 10 * d, y, d * (1.2f + seed[i + 180] * 1.6f), q) } }
        postInvalidateDelayed(40)
    }
    private fun glow(c: Canvas, x: Float, y: Float, r: Float) { c.save(); c.translate(x, y); c.scale(r, r); q.shader = puff; q.alpha = 255; c.drawCircle(0f, 0f, 1f, q); c.restore() }
}

/** Week range bar: lo..hi inside min..max, with an optional dot for the current temperature. */
class TempBar(c: Context, private val a: Float, private val b: Float, private val dot: Float?, private val colors: IntArray) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) { val h = 5 * resources.displayMetrics.density; val y = height / 2f; val w = width.toFloat(); p.shader = null; p.color = 0x33000000; c.drawRoundRect(0f, y - h / 2, w, y + h / 2, h, h, p)
        p.color = Color.BLACK; val x0 = a * w; val x1 = maxOf(b * w, x0 + h); p.shader = LinearGradient(x0, 0f, x1, 0f, colors, null, Shader.TileMode.CLAMP); c.drawRoundRect(x0, y - h / 2, x1, y + h / 2, h, h, p); p.shader = null
        dot?.let { val x = (it * w).coerceIn(h / 2, w - h / 2); p.color = 0x66000000; c.drawCircle(x, y, h * 0.85f, p); p.color = Color.WHITE; c.drawCircle(x, y, h * 0.55f, p) } }
    companion object { fun color(t: Double) = when { t < 0 -> 0xFF7FB7FF.toInt(); t < 10 -> 0xFF5AC8FA.toInt(); t < 18 -> 0xFF7ED9A8.toInt(); t < 25 -> 0xFFF5D94E.toInt(); t < 31 -> 0xFFFFA62B.toInt(); else -> 0xFFFF5A3C.toInt() } }
}
