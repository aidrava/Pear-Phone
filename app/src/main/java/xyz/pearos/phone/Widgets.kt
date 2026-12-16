package xyz.pearos.phone

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.util.LruCache
import android.view.*
import android.widget.*
import xyz.pearos.phone.glass.Motion
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.min

fun Context.toast(s: String) = Toast.makeText(applicationContext, s, Toast.LENGTH_LONG).show()
fun round(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r }
fun pressable(v: View, t: Th, base: Int = 0) {
    v.background = StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(t.press)); addState(intArrayOf(), ColorDrawable(base)) }
}
fun springy(v: View) = v.setOnTouchListener { x, e ->
    when (e.actionMasked) { MotionEvent.ACTION_DOWN -> Motion.press(x); MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Motion.release(x) }; false
}
fun TextView.oneLine() = apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
fun Context.iconBtn(icon: Int, desc: String, color: Int = th.accent, pad: Int = 11, f: () -> Unit) = ImageView(this).apply {
    setImageResource(icon); setColorFilter(color); setPadding(dp(pad), dp(pad), dp(pad), dp(pad)); contentDescription = desc; springy(this); setOnClickListener { f() }
}
fun Context.textBtn(s: String, f: () -> Unit) = label(s, 17f, th.accent).apply { gravity = Gravity.CENTER; setPadding(dp(8), 0, dp(8), 0); springy(this); setOnClickListener { f() } }

/** Flat round button; fill 0 = neutral key colour, on = inverted fill. */
class RoundButton(c: Context, private val icon: Int = 0, private val fill: Int = 0, private val text: String? = null, private val sub: String? = null,
                  private val t: Th = c.th, private val maxSize: Int = 0) : View(c) {
    var on = false; set(v) { if (field != v) { field = v; invalidate() } }
    var drawableRes = icon; set(v) { if (field != v) { field = v; d = context.getDrawable(v)!!.mutate(); invalidate() } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var d = if (icon != 0) c.getDrawable(icon)!!.mutate() else null
    init { isClickable = true; contentDescription = text; springy(this) }
    override fun onMeasure(w: Int, h: Int) {
        if (maxSize == 0) return super.onMeasure(w, h)
        val s = min(maxSize, min(MeasureSpec.getSize(w), MeasureSpec.getSize(h))); setMeasuredDimension(s, s)
    }
    override fun setEnabled(e: Boolean) { super.setEnabled(e); alpha = if (e) 1f else 0.35f }
    override fun onDraw(cv: Canvas) {
        val rad = width / 2f
        p.color = if (on) (if (t.night) Color.WHITE else t.accent) else if (fill != 0) fill else t.key
        cv.drawCircle(rad, height / 2f, rad, p)
        val ink = if (on) (if (t.night) Color.BLACK else Color.WHITE) else if (fill != 0) Color.WHITE else t.label
        d?.let { val s = (width * 0.46f).toInt(); val x = (width - s) / 2; val y = (height - s) / 2; it.setBounds(x, y, x + s, y + s); it.setTint(ink); it.draw(cv) }
        if (text != null) {
            p.color = ink; p.textAlign = Paint.Align.CENTER
            p.textSize = width * (if (sub == null) 0.4f else 0.42f)
            cv.drawText(text, width / 2f, height / 2f + (if (sub == null) p.textSize * 0.35f else p.textSize * 0.2f), p)
            if (sub != null) { p.textSize = width * 0.13f; p.letterSpacing = 0.12f; cv.drawText(sub, width / 2f, height * 0.78f, p); p.letterSpacing = 0f }
        }
    }
}

/** 3x4 phone pad; keys shrink to fit the height. */
fun Context.phonePad(t: Th, down: (Char) -> Unit, up: () -> Unit, longZero: (() -> Unit)?): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    val sub = mapOf('1' to " ", '2' to "ABC", '3' to "DEF", '4' to "GHI", '5' to "JKL", '6' to "MNO", '7' to "PQRS", '8' to "TUV", '9' to "WXYZ", '0' to "+")
    for (row in listOf("123", "456", "789", "*0#")) addView(LinearLayout(context).apply {
        for (k in row) addView(FrameLayout(context).apply {
            setPadding(0, dp(6), 0, dp(6))
            addView(RoundButton(context, text = k.toString(), sub = sub[k], t = t, maxSize = dp(78)).apply {
                contentDescription = k.toString()
                // Digits go in on touch-down, like iOS; accessibility services click instead.
                setOnTouchListener { v, e ->
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> { Motion.press(v); v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); down(k) }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { Motion.release(v); up() }
                    }; false
                }
                accessibilityDelegate = object : View.AccessibilityDelegate() {
                    override fun performAccessibilityAction(v: View, act: Int, b: Bundle?): Boolean {
                        if (act != android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) return super.performAccessibilityAction(v, act, b)
                        down(k); v.postDelayed({ up() }, 150); return true
                    }
                }
                if (k == '0' && longZero != null) setOnLongClickListener { longZero(); true }
            }, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        }, LinearLayout.LayoutParams(0, -1, 1f))
    }, LinearLayout.LayoutParams(-1, 0, 1f))
}

object Photos {
    private val ex = Executors.newFixedThreadPool(2)
    private val cache = LruCache<String, Bitmap>(150)
    fun load(v: View, uri: String, max: Int, done: (Bitmap) -> Unit) {
        val key = "$uri@$max"
        cache.get(key)?.let { return done(it) }
        val cr = v.context.applicationContext.contentResolver
        ex.execute {
            val b = try {
                val u = Uri.parse(uri); val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                cr.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
                var s = 1; while (o.outWidth / (s * 2) >= max) s *= 2
                cr.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
            } catch (_: Throwable) { null }
            if (b != null) { cache.put(key, b); Calls.h.post { done(b) } }
        }
    }
}

/** Contact photo or iOS monogram. */
class Avatar(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val pp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var ini = ""; private var bmp: Bitmap? = null; private var key: String? = null
    private val person = c.getDrawable(R.drawable.ic_person)!!.mutate().apply { setTint(Color.WHITE) }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun set(name: String?, uri: String?, max: Int = 128) {
        val w = name.orEmpty().split(' ').filter { it.isNotEmpty() && it[0].isLetter() }
        ini = if (w.isEmpty()) "" else (w.first().take(1) + if (w.size > 1) w.last().take(1) else "").uppercase()
        if (uri != key) { key = uri; bmp = null; if (uri != null) Photos.load(this, uri, max) { if (key == uri) { bmp = it; shade(); invalidate() } } }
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
        if (bmp != null) { c.drawCircle(r, r, r, pp); return }
        c.drawCircle(r, r, r, p)
        if (ini.isEmpty()) { val i = (width * 0.2f).toInt(); person.setBounds(i, i, width - i, height - i); person.draw(c); return }
        pp.shader = null; pp.color = Color.WHITE; pp.textAlign = Paint.Align.CENTER; pp.textSize = width * 0.4f; pp.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        c.drawText(ini, r, r + pp.textSize * 0.36f, pp)
    }
}

/** Row whose front slides left to reveal Delete; a full swipe deletes. */
open class SwipeRow(c: Context, private val t: Th) : FrameLayout(c) {
    var onDelete: (() -> Unit)? = null
    val front = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }
    private val del = c.label("Delete", 16f, Color.WHITE).apply { gravity = Gravity.CENTER; setPadding(0, 0, c.dp(20), 0); gravity = Gravity.CENTER_VERTICAL or Gravity.END; setBackgroundColor(t.red); visibility = View.INVISIBLE }
    private val slop = ViewConfiguration.get(c).scaledTouchSlop; private val openW = c.dp(90).toFloat()
    private var x0 = 0f; private var y0 = 0f; private var tx0 = 0f
    init { addView(del, LayoutParams(-1, -1)); addView(front, LayoutParams(-1, -2)); del.setOnClickListener { fire() } }
    fun reset() { front.animate().cancel(); front.translationX = 0f; del.visibility = View.INVISIBLE }
    private fun slide(to: Float, end: () -> Unit = {}) = front.animate().translationX(to).setDuration(280).setInterpolator(Motion.SMOOTH).withEndAction { if (to == 0f) del.visibility = View.INVISIBLE; end() }.start()
    private fun fire() { val f = onDelete; slide(-width.toFloat()) { f?.invoke() } }
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; tx0 = front.translationX; if (tx0 < 0 && e.x < width + tx0) return true }
            MotionEvent.ACTION_MOVE -> { val dx = e.x - x0; if (onDelete != null && (dx < -slop || tx0 < 0) && abs(dx) > abs(e.y - y0) * 1.5f) { parent.requestDisallowInterceptTouchEvent(true); return true } }
        }
        return false
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (onDelete == null) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (abs(e.x - x0) > slop || front.translationX != tx0) { parent.requestDisallowInterceptTouchEvent(true); del.visibility = View.VISIBLE; front.translationX = min(0f, tx0 + e.x - x0) }
            MotionEvent.ACTION_UP -> { val x = front.translationX
                if (x == tx0) slide(0f) else if (-x > width * 0.6f) fire() else if (-x > openW / 2 && x < tx0 + 1) slide(-openW) else slide(0f) }
            MotionEvent.ACTION_CANCEL -> slide(0f)
        }
        return true
    }
}

/** Avatar · title/subtitle · right text · info button. */
class PersonRow(c: Context, private val t: Th, info: Boolean) : SwipeRow(c, t) {
    val av = Avatar(c); val title = c.label("", 17f, t.label, true).oneLine(); val sub = c.label("", 14f, t.sec).oneLine()
    val subIcon = ImageView(c).apply { setColorFilter(t.sec); visibility = View.GONE }
    val right = c.label("", 14f, t.sec); val info = c.iconBtn(R.drawable.ic_info, "Info", t.accent, 12) {}
    init {
        pressable(front, t, t.plain)
        front.minimumHeight = c.dp(62); front.setPadding(c.dp(16), c.dp(7), c.dp(if (info) 4 else 16), c.dp(7))
        front.addView(av, LinearLayout.LayoutParams(c.dp(44), c.dp(44)).apply { marginEnd = c.dp(12) })
        front.addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(title)
            addView(LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; addView(subIcon, LinearLayout.LayoutParams(c.dp(14), c.dp(14)).apply { marginEnd = c.dp(4) }); addView(sub) }) }, LinearLayout.LayoutParams(0, -2, 1f))
        front.addView(right, LinearLayout.LayoutParams(-2, -2).apply { marginStart = c.dp(8) })
        if (info) front.addView(this.info, LinearLayout.LayoutParams(c.dp(46), c.dp(46)))
    }
    private val line = Paint().apply { color = t.sep }
    override fun dispatchDraw(cv: Canvas) { super.dispatchDraw(cv); cv.drawRect(context.dp(72).toFloat(), height - 1f, width.toFloat(), height.toFloat(), line) }
}

class IosSwitch(c: Context, private val th: Th) : View(c) {
    var on = false; private set
    private var t = 0f; private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private val d = resources.displayMetrics.density
    fun set(v: Boolean, animate: Boolean) {
        on = v; anim?.cancel(); val to = if (v) 1f else 0f
        if (!animate) { t = to; invalidate(); return }
        anim = ValueAnimator.ofFloat(t, to).apply { duration = 450; interpolator = Motion.BOUNCY; addUpdateListener { t = it.animatedValue as Float; invalidate() }; start() }
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((51 * d).toInt(), (31 * d).toInt())
    override fun onDraw(c: Canvas) {
        paint.color = ArgbEvaluator().evaluate(t.coerceIn(0f, 1f), th.off, th.green) as Int
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, paint)
        val r = height / 2f - 2 * d; val cx = height / 2f + t * (width - height)
        paint.color = 0x33000000; c.drawCircle(cx, height / 2f + d, r, paint)
        paint.color = Color.WHITE; c.drawCircle(cx, height / 2f, r, paint)
    }
}

/** iOS action sheet. */
class Opt(val text: String, val red: Boolean = false, val act: () -> Unit)
fun Activity.sheet(title: String?, opts: List<Opt>, t: Th = th, onCancel: () -> Unit = {}): Dialog? {
    if (isFinishing || isDestroyed) return null
    val dlg = Dialog(this, R.style.Sheet); var picked = false
    fun card() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(if (t.night) 0xFF2C2C2E.toInt() else Color.WHITE, dp(14).toFloat()); clipToOutline = true }
    fun item(s: String, color: Int, bold: Boolean, f: () -> Unit) = label(s, 18f, color, bold).apply { gravity = Gravity.CENTER; minHeight = dp(54); setPadding(dp(16), dp(8), dp(16), dp(8)); pressable(this, t); setOnClickListener { f() } }
    val c = card()
    if (title != null) c.addView(label(title, 13f, t.sec).apply { gravity = Gravity.CENTER; setPadding(dp(16), dp(14), dp(16), dp(12)) })
    opts.forEachIndexed { i, o ->
        if (i > 0 || title != null) c.addView(View(this).apply { setBackgroundColor(t.sep) }, LinearLayout.LayoutParams(-1, 1))
        c.addView(item(o.text, if (o.red) t.red else t.accent, false) { picked = true; dlg.dismiss(); o.act() })
    }
    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(30), dp(10), dp(10)) }
    root.addView(ScrollView(this).apply { addView(c); isVerticalScrollBarEnabled = false }, LinearLayout.LayoutParams(-1, -2, 1f))
    root.addView(card().apply { addView(item("Cancel", t.accent, true) { dlg.dismiss() }) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    dlg.setContentView(root)
    dlg.setOnDismissListener { if (!picked) onCancel() }
    dlg.window!!.apply { setGravity(Gravity.BOTTOM); setLayout(-1, -2); setDimAmount(0.4f) }
    dlg.show(); return dlg
}

/** Standard edge-to-edge tab bar: near-solid fill, hairline on top. Bottom padding covers the gesture area. */
class TabBar(c: Context, icons: List<Int>, titles: List<String>, private val pick: (Int) -> Unit) : LinearLayout(c) {
    private val t = c.th; private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var badge = 0; set(v) { if (field != v) { field = v; getChildAt(childCount - 1).contentDescription = if (v > 0) "Voicemail, $v new" else "Voicemail"; invalidate() } }
    init {
        setBackgroundColor(t.bar)
        for (i in icons.indices) addView(LinearLayout(c).apply {
            orientation = VERTICAL; gravity = Gravity.CENTER; contentDescription = titles[i]; setOnClickListener { pick(i) }
            addView(ImageView(c).apply { setImageResource(icons[i]) }, LayoutParams(c.dp(27), c.dp(27)))
            addView(c.label(titles[i], 10f, t.sec, true).oneLine().apply { gravity = Gravity.CENTER })
        }, LayoutParams(0, c.dp(BAR_DP), 1f))
    }
    fun select(i: Int) {
        for (k in 0 until childCount) { val v = getChildAt(k) as ViewGroup; val col = if (k == i) t.accent else t.sec; v.isSelected = k == i
            (v.getChildAt(0) as ImageView).setColorFilter(col); (v.getChildAt(1) as TextView).setTextColor(col) }
    }
    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c); p.color = t.sep; c.drawRect(0f, 0f, width.toFloat(), 1f, p); if (badge == 0) return
        val v = getChildAt(childCount - 1); val d = resources.displayMetrics.density; val cx = v.x + v.width / 2f + 13 * d; val cy = 11 * d
        p.color = t.red; c.drawCircle(cx, cy, 8.5f * d, p); p.color = Color.WHITE; p.textSize = 11 * d; p.textAlign = Paint.Align.CENTER
        c.drawText(if (badge > 9) "9+" else "$badge", cx, cy + 4 * d, p)
    }
    companion object { const val BAR_DP = 52 }
}

/** A-Z strip. */
class IndexBar(c: Context, private val t: Th, private val go: (String) -> Unit) : View(c) {
    var letters = listOf<String>(); set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = t.accent; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    private var last = ""
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    private fun step() = min(height / letters.size.toFloat(), context.dp(16).toFloat())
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

/** iOS slide-to-answer. */
class SlideToAnswer(c: Context, private val done: () -> Unit) : View(c) {
    private val d = resources.displayMetrics.density; private val rect = RectF()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20 * d; textAlign = Paint.Align.CENTER }
    private val ic = c.getDrawable(R.drawable.ic_call)!!.mutate().apply { setTint(DARK.green) }
    private var x = 0f; private var x0 = 0f; private var drag = false; private var sh = 0f; private var fired = false
    private val shimmer = ValueAnimator.ofFloat(0f, 1f).apply { duration = 2200; repeatCount = ValueAnimator.INFINITE; addUpdateListener { sh = it.animatedValue as Float; if (isShown) invalidate() } }
    init { contentDescription = "Answer"; setOnClickListener { fire() } } // click is only reached by accessibility services
    override fun onAttachedToWindow() { super.onAttachedToWindow(); shimmer.start() }
    override fun onDetachedFromWindow() { shimmer.cancel(); super.onDetachedFromWindow() }
    fun reset() { if (fired || (!drag && x != 0f)) { fired = false; x = 0f; invalidate() } }
    private fun fire() { if (!fired) { fired = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); done() } }
    private fun max() = (width - height).toFloat()
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { if (e.x > height * 1.3f || fired) return false; drag = true; x0 = e.x - x }
            MotionEvent.ACTION_MOVE -> { x = (e.x - x0).coerceIn(0f, max()); invalidate() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { drag = false
                if (e.actionMasked == MotionEvent.ACTION_UP && x > max() * 0.8f) { x = max(); invalidate(); fire() }
                else ValueAnimator.ofFloat(x, 0f).apply { duration = 400; interpolator = Motion.SMOOTH; addUpdateListener { if (!drag) { x = it.animatedValue as Float; invalidate() } }; start() } }
        }
        return true
    }
    override fun onDraw(c: Canvas) {
        rect.set(0f, 0f, width.toFloat(), height.toFloat()); p.color = 0x33FFFFFF; c.drawRoundRect(rect, height / 2f, height / 2f, p)
        val cx = (width + height) / 2f; val w = 90 * d; val sx = cx - 2 * w + sh * 4 * w
        tp.shader = LinearGradient(sx - w, 0f, sx + w, 0f, intArrayOf(0x80FFFFFF.toInt(), Color.WHITE, 0x80FFFFFF.toInt()), null, Shader.TileMode.CLAMP)
        tp.alpha = (255 * (1 - x / max() * 2).coerceIn(0f, 1f)).toInt()
        c.drawText("slide to answer", cx, height / 2f + 7 * d, tp)
        val r = height / 2f; p.color = Color.WHITE; c.drawCircle(x + r, r, r - 5 * d, p)
        val i = (r * 0.48f).toInt(); ic.setBounds((x + r).toInt() - i, r.toInt() - i, (x + r).toInt() + i, r.toInt() + i); ic.draw(c)
    }
}
