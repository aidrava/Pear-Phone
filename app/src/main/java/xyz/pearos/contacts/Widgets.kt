package xyz.pearos.contacts

import android.content.Context
import android.graphics.*
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import java.util.concurrent.Executors
import kotlin.math.min

object Photos {
    private val ex = Executors.newFixedThreadPool(2); private val h = Handler(Looper.getMainLooper())
    private val cache = LruCache<String, Bitmap>(80)
    fun load(v: View, uri: String, max: Int, done: (Bitmap) -> Unit) {
        val key = "$uri@$max"; cache.get(key)?.let { return done(it) }
        val cr = v.context.applicationContext.contentResolver
        ex.execute {
            val b = try {
                val u = Uri.parse(uri); val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                cr.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
                var s = 1; while (o.outWidth / (s * 2) >= max) s *= 2
                cr.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
            } catch (_: Throwable) { null }
            if (b != null) { cache.put(key, b); h.post { done(b) } }
        }
    }
}

/** Contact photo or grey monogram. */
class Avatar(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val pp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var ini = ""; private var bmp: Bitmap? = null; private var key: String? = null
    private val person = c.getDrawable(R.drawable.i_person)!!.mutate()
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun set(name: String?, uri: String?, max: Int = 128) {
        val w = name.orEmpty().split(' ').filter { it.isNotEmpty() && it[0].isLetter() }
        ini = if (w.isEmpty()) "" else (w.first().take(1) + if (w.size > 1) w.last().take(1) else "").uppercase()
        if (uri != key) { key = uri; bmp = null; pp.shader = null; if (uri != null) Photos.load(this, uri, max) { if (key == uri) { bmp = it; shade(); invalidate() } } }
        invalidate()
    }
    private fun shade() {
        val b = bmp ?: return; if (width == 0) return
        val s = width.toFloat() / min(b.width, b.height)
        pp.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(s, s); postTranslate((width - b.width * s) / 2, (height - b.height * s) / 2) }) }
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFFA5ABB9.toInt(), 0xFF858A96.toInt(), Shader.TileMode.CLAMP); shade() }
    override fun onDraw(c: Canvas) {
        val r = width / 2f
        if (bmp != null) { pp.color = Color.WHITE; c.drawCircle(r, r, r, pp); return }
        c.drawCircle(r, r, r, p)
        if (ini.isEmpty()) { val i = (width * 0.2f).toInt(); person.setTint(Color.WHITE); person.setBounds(i, i, width - i, height - i); person.draw(c); return }
        pp.shader = null; pp.color = Color.WHITE; pp.textAlign = Paint.Align.CENTER; pp.textSize = width * 0.4f; pp.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        c.drawText(ini, r, r + pp.textSize * 0.36f, pp)
    }
}

class IndexBar(c: Context, accent: Int, private val go: (String) -> Unit) : View(c) {
    var letters = listOf<String>(); set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private var last = ""
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    private fun step() = min(height / letters.size.toFloat(), 16 * resources.displayMetrics.density)
    override fun onDraw(c: Canvas) {
        if (letters.isEmpty()) return
        val s = step(); p.textSize = s * 0.75f; val y0 = (height - s * letters.size) / 2
        letters.forEachIndexed { i, l -> c.drawText(l, width / 2f, y0 + s * (i + 0.8f), p) }
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (letters.isEmpty()) return false
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) { last = ""; return true }
        val s = step(); val l = letters[((e.y - (height - s * letters.size) / 2) / s).toInt().coerceIn(0, letters.size - 1)]
        if (l != last) { last = l; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); go(l) }
        return true
    }
}
