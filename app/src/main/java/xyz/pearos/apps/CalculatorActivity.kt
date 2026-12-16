package xyz.pearos.apps

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.view.*
import android.widget.FrameLayout
import android.widget.Toast
import org.json.JSONArray
import java.math.BigDecimal
import kotlin.math.abs
import kotlin.math.min

class CalculatorActivity : Base() {
    val calc = Calc()
    override fun accent(night: Boolean) = if (night) 0xFFFF9F0A.toInt() else ORANGE
    override fun home(): Screen = CalcScreen(this)
}

/** Calculations, newest first: [expression, result]. */
class CalcHistory(c: Context) {
    private val p = c.getSharedPreferences("calc", Context.MODE_PRIVATE)
    fun all(): List<Pair<String, String>> = JSONArray(p.getString("history", "[]")).let { j -> (0 until j.length()).map { j.getJSONArray(it).run { getString(0) to getString(1) } } }
    private fun save(l: List<Pair<String, String>>) = p.edit().putString("history", JSONArray(l.map { JSONArray(listOf(it.first, it.second)) }).toString()).apply()
    fun add(e: String, r: BigDecimal) = save((listOf(e to r.toString()) + all()).take(200))
    fun clear() = save(emptyList())
}

class HistoryScreen(val c: CalculatorActivity) : Screen(c) {
    override fun build(): View {
        val p = Page(a, "History", this, null); val h = CalcHistory(a); val l = h.all()
        p.left("Done") { a.pop(this) }
        if (l.isEmpty()) p.body.addView(a.empty("No History")) else {
            p.right("Clear", false) { a.alert("Clear History?", ok = "Clear", red = true) { h.clear(); a.pop(this) } }
            p.lazy(l.asSequence().map { (e, r) -> a.card(listOf(a.row(Calc.fmt(BigDecimal(r), 15), e) { c.calc.use(BigDecimal(r)); a.pop(this) })) })
        }
        return p
    }
}

class CalcScreen(val c: CalculatorActivity) : Screen(c) {
    private var second = false; private var land = false
    private lateinit var big: FitText; private lateinit var expr: FitText; private lateinit var mode: FitText
    private val keys = ArrayList<Key>()

    override fun build(): View {
        land = a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        keys.clear(); val th = a.th
        val root = object : FrameLayout(a) { override fun onApplyWindowInsets(i: WindowInsets): WindowInsets { setPadding(i.systemWindowInsetLeft + a.dp(10), i.systemWindowInsetTop, i.systemWindowInsetRight + a.dp(10), i.systemWindowInsetBottom + a.dp(8)); return i }
            override fun onAttachedToWindow() { super.onAttachedToWindow(); requestApplyInsets() } }
        root.setBackgroundColor(if (th.night) Color.BLACK else th.bg); root.isClickable = true
        val box = a.col(); root.addView(box, -1, -1)
        big = FitText(a, if (land) 46f else 84f, th.label); expr = FitText(a, if (land) 17f else 26f, GREY); mode = FitText(a, 14f, GREY, false)
        val hist = a.icon(R.drawable.i_history).apply { setPadding(a.dp(9), a.dp(9), a.dp(9), a.dp(9)); tap { a.push(HistoryScreen(c), modal = true) } }
        val disp = a.col().apply { gravity = Gravity.BOTTOM; addView(expr, -1, a.dp(if (land) 24 else 36)); addView(big, -1, a.dp(if (land) 50 else 100)) }
        val top = FrameLayout(a); top.addView(disp, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { if (land) leftMargin = a.dp(60) })
        top.addView(mode, FrameLayout.LayoutParams(a.dp(50), a.dp(20), Gravity.BOTTOM)); top.addView(hist, FrameLayout.LayoutParams(a.dp(44), a.dp(44)))
        // swipe sideways on the display deletes a digit, long press copies
        var x0 = 0f; var y0 = 0f; var swiped = false
        val copy = Runnable { swiped = true; a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", c.calc.display(15).replace(",", ""))); Toast.makeText(a, "Copied", Toast.LENGTH_SHORT).show() }
        disp.setOnTouchListener { v, e -> when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; swiped = false; v.postDelayed(copy, 600) }
            MotionEvent.ACTION_MOVE -> if (!swiped && abs(e.x - x0) > a.dp(24) && abs(e.x - x0) > abs(e.y - y0)) { swiped = true; v.removeCallbacks(copy); c.calc.back(); v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); refresh() }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.removeCallbacks(copy) }; true }
        box.addView(top, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
        val grid = KeyGrid(a, if (land) 10 else 4); box.addView(grid, -1, -2)
        val basic = listOf("AC ± % ÷", "7 8 9 ×", "4 5 6 −", "1 2 3 +", "0 . =")
        val sci = listOf("( ) mc m+ m- mr", "2nd x² x³ xʸ eˣ 10ˣ", "1/x ²√x ³√x ʸ√x ln log₁₀", "x! sin cos tan e EE", "Rad sinh cosh tanh π Rand")
        for (r in 0..4) {
            if (land) sci[r].split(' ').forEachIndexed { i, k -> add(grid, k, r, i, 1, 0) }
            var col = if (land) 6 else 0
            for (k in basic[r].split(' ')) { val w = if (k == "0") 2 else 1; add(grid, k, r, col, w, if (k in "÷×−+=") 2 else if (r == 0) 1 else 3); col += w }
        }
        refresh(); return root
    }

    private fun add(g: KeyGrid, k: String, r: Int, col: Int, span: Int, kind: Int) {
        val n = a.th.night
        val bg = when (kind) { 2 -> a.th.accent; 1 -> if (n) 0xFF5C5C5F.toInt() else 0xFFD1D1D6.toInt(); 3 -> if (n) 0xFF2A2A2C.toInt() else Color.WHITE; else -> if (n) 0xFF1B1B1D.toInt() else 0xFFE4E4E9.toInt() }
        val v = Key(a, k, bg, if (kind == 2) Color.WHITE else a.th.label, if (kind == 0) 0.36f else if (kind == 2) 0.5f else 0.44f)
        v.setOnTouchListener { _, e -> when (e.actionMasked) { MotionEvent.ACTION_DOWN -> v.down(true); MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.down(false) }; false }
        v.setOnClickListener { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); press(v.label); refresh() }
        keys += v; g.add(v, r, col, span)
    }

    private fun press(k: String) { val q = c.calc
        when (k) {
            "AC", "C" -> q.clear(); "±" -> q.neg(); "%" -> q.percent(); "." -> q.dot(); "(" -> q.open(); ")" -> q.close()
            "=" -> q.equals()?.let { CalcHistory(a).add(it.first, it.second) }
            "÷", "×", "−", "+" -> q.op(k); "xʸ" -> q.op("^"); "ʸ√x" -> q.op("√"); "EE" -> q.op("E")
            "mc" -> q.memClear(); "m+" -> q.memAdd(false); "m-" -> q.memAdd(true); "mr" -> q.memRecall()
            "2nd" -> second = !second; "Rad", "Deg" -> q.rad = !q.rad
            else -> if (k.length == 1 && k[0].isDigit()) q.digit(k) else q.fn(k)
        } }

    private fun refresh() { val q = c.calc
        big.set(q.display(if (land) 15 else 10)); expr.set(q.expr()); mode.set(if (!land) "" else (if (q.rad) "Rad" else "Deg") + if (q.mem.signum() != 0) " M" else "")
        for (k in keys) when (k.id0) {
            "AC" -> k.set(if (q.canClearEntry) "C" else "AC"); "Rad" -> k.set(if (q.rad) "Deg" else "Rad")
            "eˣ" -> k.set(if (second) "2ˣ" else "eˣ"); "log₁₀" -> k.set(if (second) "log₂" else "log₁₀"); "2nd" -> k.on(second)
            "sin", "cos", "tan", "sinh", "cosh", "tanh" -> k.set(if (second) k.id0 + "⁻¹" else k.id0)
            "÷", "×", "−", "+" -> k.on(q.active == k.id0); "xʸ" -> k.on(q.active == "^"); "ʸ√x" -> k.on(q.active == "√"); "EE" -> k.on(q.active == "E") } }
    override fun shown() = refresh()
}

/** One line, right aligned, shrinks to fit. */
class FitText(a: Base, private val sp: Float, color: Int, private val right: Boolean = true) : View(a) {
    private val sd = resources.displayMetrics.scaledDensity
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) }; private var s = ""
    fun set(t: String) { s = t; contentDescription = t; invalidate() }
    override fun onDraw(c: Canvas) {
        p.textSize = min(sp * sd, height * 0.92f); val pad = if (right) 12 * sd else 0f; val max = width - 2 * pad; val w = p.measureText(s)
        val min = sp * sd * 0.32f; if (w > max) p.textSize = (p.textSize * max / w).coerceAtLeast(min)
        var t = s; while (t.length > 2 && p.measureText(t) > max) t = "…" + t.drop(2)
        val fm = p.fontMetrics; c.drawText(t, if (right) width - pad - p.measureText(t) else 0f, height / 2f - (fm.ascent + fm.descent) / 2, p) }
}

class Key(a: Base, val id0: String, private val bg: Int, private val fg: Int, private val size: Float) : View(a) {
    var label = id0; private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    private var lit = 0f; private var on = false
    init { contentDescription = id0 }
    fun set(s: String) { if (s != label) { label = s; contentDescription = s; invalidate() } }
    fun on(v: Boolean) { if (v != on) { on = v; invalidate() } }
    private var anim: android.animation.ValueAnimator? = null
    fun down(d: Boolean) { anim?.cancel(); if (d) { lit = 0.35f; invalidate() } else anim = android.animation.ValueAnimator.ofFloat(lit, 0f).apply { duration = 350; addUpdateListener { lit = it.animatedValue as Float; invalidate() }; start() } }
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val r = h / 2
        p.color = if (on) fg else bg; c.drawRoundRect(0f, 0f, w, h, r, r, p)
        if (lit > 0) { p.color = if (fg == Color.WHITE) Color.WHITE else Color.GRAY; p.alpha = (lit * 255).toInt(); c.drawRoundRect(0f, 0f, w, h, r, r, p) }
        t.color = if (on) bg else fg; t.textSize = h * size; val m = t.measureText(label); if (m > w * 0.8f) t.textSize *= w * 0.8f / m
        val fm = t.fontMetrics; c.drawText(label, if (id0 == "0") h / 2 else w / 2, h / 2 - (fm.ascent + fm.descent) / 2, t) }
}

class KeyGrid(private val a: Base, private val cols: Int) : ViewGroup(a) {
    private val at = ArrayList<IntArray>(); private val gap = a.dp(if (cols > 4) 7 else 12)
    fun add(v: View, r: Int, c: Int, span: Int) { at += intArrayOf(r, c, span); addView(v) }
    private fun cw(w: Int) = (w - gap * (cols - 1)) / cols
    private fun ch(w: Int) = min(cw(w), ((a.resources.displayMetrics.heightPixels * if (cols > 4) 0.66f else 0.62f).toInt() - gap * 4) / 5)
    override fun onMeasure(w: Int, h: Int) { val s = MeasureSpec.getSize(w); val k = ch(s); for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw(s) * at[i][2] + gap * (at[i][2] - 1), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(k, MeasureSpec.EXACTLY)); setMeasuredDimension(s, k * 5 + gap * 4) }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) { val w = cw(width); val k = ch(width); for (i in 0 until childCount) { val (y, x) = at[i]; val v = getChildAt(i); val cx = x * (w + gap); val cy = y * (k + gap); v.layout(cx, cy, cx + v.measuredWidth, cy + k) } }
}
