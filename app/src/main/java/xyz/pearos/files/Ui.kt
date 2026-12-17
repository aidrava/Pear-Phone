package xyz.pearos.files

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import kotlin.math.abs

const val RED = 0xFFFF3B30.toInt(); const val GREEN = 0xFF34C759.toInt(); const val ORANGE = 0xFFFF9500.toInt(); const val BLUE = 0xFF007AFF.toInt(); const val GREY = 0xFF8E8E93.toInt()

class Th(val night: Boolean, val accent: Int) {
    private fun c(l: Long, d: Long) = (if (night) d else l).toInt()
    val bg = c(0xFFF2F2F7, 0xFF000000); val card = c(0xFFFFFFFF, 0xFF1C1C1E)
    val label = c(0xFF000000, 0xFFFFFFFF); val sec = GREY
    val sep = c(0xFFD1D1D6, 0xFF38383A); val field = c(0xFFE3E3E8, 0xFF1C1C1E)
    val press = c(0xFFD1D1D6, 0xFF2C2C2E); val chev = c(0xFFC4C4C7, 0xFF5A5A5E)
    val off = c(0xFFE9E9EA, 0xFF39393D); val pop = c(0xFFF9F9F9, 0xFF2C2C2E); val bar = c(0xF7F9F9F9, 0xF7161618)
}

/** One screen of an app. build() is called again after a rotation or a light/dark change, so state lives in fields. */
abstract class Screen(val a: Base) {
    lateinit var view: View
    abstract fun build(): View
    open fun shown() {}
    open fun hidden() {}
    /** true = handled */
    open fun back() = false
    var modal = false
}

abstract class Base : Activity() {
    lateinit var th: Th; private set
    val stack = ArrayList<Screen>()
    private lateinit var root: FrameLayout
    private var front = false
    open val forceDark = false
    abstract fun accent(night: Boolean): Int
    abstract fun home(): Screen
    fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()
    fun dp(x: Float) = x * resources.displayMetrics.density

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        style(); root = FrameLayout(this); setContentView(root); push(home(), false)
    }

    private fun style() {
        val sys = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val n = sys || forceDark
        setTheme(if (forceDark) R.style.App_Dark else R.style.App)
        th = Th(n, accent(n))
        window.statusBarColor = 0; window.navigationBarColor = 0
        window.isNavigationBarContrastEnforced = false
        var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (!n) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        window.decorView.systemUiVisibility = f
        window.decorView.setBackgroundColor(th.bg)
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if (front) stack.lastOrNull()?.hidden()
        style(); root.removeAllViews()
        stack.forEachIndexed { i, s -> s.view = s.build(); s.view.visibility = if (i == stack.lastIndex) View.VISIBLE else View.GONE; root.addView(s.view, -1, -1) }
        if (front) stack.lastOrNull()?.shown()
    }

    override fun onResume() { super.onResume(); front = true; stack.lastOrNull()?.shown() }
    override fun onPause() { super.onPause(); front = false; stack.lastOrNull()?.hidden() }
    override fun onBackPressed() { val t = stack.last(); if (!t.back()) { if (stack.size > 1) pop(t) else super.onBackPressed() } }

    fun push(s: Screen, anim: Boolean = true, modal: Boolean = false) {
        val old = stack.lastOrNull(); if (old != null && front) old.hidden()
        hideKeyboard(); s.modal = modal; s.view = s.build(); stack += s; root.addView(s.view, -1, -1)
        if (anim && old != null) {
            s.view.elevation = dp(12f)
            if (modal) s.view.translationY = root.height.toFloat() else s.view.translationX = root.width.toFloat()
            s.view.animate().translationX(0f).translationY(0f).setDuration(420).setInterpolator(Motion.SMOOTH).withEndAction { if (stack.lastOrNull() === s) old.view.visibility = View.GONE }.start()
            if (!modal) old.view.animate().translationX(-root.width * 0.25f).setDuration(420).setInterpolator(Motion.SMOOTH).start()
        } else old?.view?.visibility = View.GONE
        if (front) s.shown()
    }

    fun pop(s: Screen = stack.last(), anim: Boolean = true) {
        if (stack.size < 2 || stack.last() !== s) return
        if (front) s.hidden(); hideKeyboard()
        stack.removeAt(stack.lastIndex); val below = stack.last(); below.view.visibility = View.VISIBLE
        below.view.animate().translationX(0f).setDuration(if (anim) 380 else 0).setInterpolator(Motion.SMOOTH).start()
        val v = s.view
        if (anim) v.animate().apply { if (s.modal) translationY(root.height.toFloat()) else translationX(root.width.toFloat()) }.setDuration(380).setInterpolator(Motion.SMOOTH).withEndAction { root.removeView(v) }.start()
        else root.removeView(v)
        if (front) below.shown()
    }
    /** Builds a screen again in place (mode changes) without moving the others. */
    fun rebuild(s: Screen) {
        val old = s.view; val par = old.parent as? ViewGroup ?: return; val i = par.indexOfChild(old)
        s.view = s.build(); s.view.visibility = old.visibility; s.view.translationX = old.translationX; s.view.translationY = old.translationY
        par.addView(s.view, i, ViewGroup.LayoutParams(-1, -1)); par.removeView(old)
    }
    fun popToRoot() { while (stack.size > 1) pop(stack.last(), false) }

    fun hideKeyboard() { currentFocus?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0); it.clearFocus() } }
    fun showKeyboard(v: View) { v.requestFocus(); v.postDelayed({ getSystemService(InputMethodManager::class.java).showSoftInput(v, 0) }, 150) }

    // ---- views ----
    fun text(s: CharSequence, size: Float = 17f, color: Int = th.label, bold: Boolean = false, lines: Int = 0) = TextView(this).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD)
        if (lines > 0) { maxLines = lines; ellipsize = TextUtils.TruncateAt.END } }
    fun icon(id: Int, color: Int = th.accent) = ImageView(this).apply { setImageResource(id); imageTintList = ColorStateList.valueOf(color) }
    fun round(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r) }
    fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun line() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    fun circle(id: Int, bg: Int, size: Int, fg: Int = Color.WHITE) = icon(id, fg).apply {
        background = round(bg, 99f); val p = dp((size * 0.22f).toInt()); setPadding(p, p, p, p); layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)) }

    fun pressable(v: View, fn: () -> Unit) {
        v.background = StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(th.press)); addState(intArrayOf(), ColorDrawable(th.card)) }
        v.setOnClickListener { fn() }
    }

    /** iOS table row. Opaque, so it can sit in a SwipeRow. */
    fun row(title: CharSequence, sub: CharSequence? = null, value: String? = null, lead: View? = null, chev: Boolean = false, sw: Boolean? = null, color: Int = th.label, onSw: (Boolean) -> Unit = {}, click: (() -> Unit)? = null): LinearLayout = line().apply {
        minimumHeight = dp(48); setPadding(dp(16), dp(8), dp(14), dp(8)); setBackgroundColor(th.card)
        lead?.let { addView(it, (it.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(dp(24), dp(24))).apply { rightMargin = dp(14) }) }
        addView(col().apply { addView(text(title, color = color, lines = 1)); if (!sub.isNullOrEmpty()) addView(text(sub, 14f, th.sec, lines = 2)) }, LinearLayout.LayoutParams(0, -2, 1f))
        value?.let { addView(text(it, 17f, th.sec, lines = 1).apply { maxWidth = dp(190) }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }) }
        if (sw != null) { val s = IosSwitch(this@Base, th); s.set(sw, false); addView(s); pressable(this) { s.set(!s.on, true); onSw(s.on) } }
        if (chev) addView(Chevron(this@Base, th.chev), LinearLayout.LayoutParams(dp(8), dp(14)).apply { leftMargin = dp(8) })
        click?.let { pressable(this, it) }
    }

    fun clip(v: View, r: Int = 10) { v.clipToOutline = true; v.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, dp(r).toFloat()) } }

    fun card(rows: List<View>, inset: Int = 16): LinearLayout = col().apply {
        setBackgroundColor(th.card); clip(this)
        rows.forEachIndexed { i, r ->
            if (i > 0) addView(FrameLayout(this@Base).apply { setBackgroundColor(th.card); addView(View(this@Base).apply { setBackgroundColor(th.sep) }, FrameLayout.LayoutParams(-1, 1).apply { leftMargin = dp(inset) }) }, LinearLayout.LayoutParams(-1, 1))
            addView(r) }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(8), dp(16), dp(12)) }
    }
    fun header(s: String) = text(s, 20f, bold = true).apply { setPadding(dp(20), dp(14), dp(20), dp(2)) }
    fun note(s: String) = text(s, 13f, th.sec).apply { setPadding(dp(32), dp(2), dp(32), dp(10)) }
    fun empty(s: String) = text(s, 20f, th.sec).apply { gravity = Gravity.CENTER; setPadding(dp(30), dp(120), dp(30), 0) }

    fun field(hint: String, value: String = "", multi: Boolean = false, fn: (String) -> Unit) = EditText(this).apply {
        this.hint = hint; setText(value); setHintTextColor(th.sec); setTextColor(th.label); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f); background = null
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or if (multi) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
        setPadding(dp(16), dp(12), dp(16), dp(12)); minimumHeight = dp(48)
        onText { fn(it) }
    }
    fun search(hint: String, value: String, fn: (String) -> Unit): LinearLayout = line().apply {
        background = round(th.field, 10f); setPadding(dp(10), 0, 0, 0)
        addView(icon(R.drawable.i_search, th.sec), LinearLayout.LayoutParams(dp(20), dp(20)))
        val f = field(hint, value, fn = fn).apply { setPadding(dp(6), 0, dp(6), 0); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH }
        val x = icon(R.drawable.i_close, th.sec).apply { setPadding(dp(10), dp(10), dp(10), dp(10)); visibility = if (value.isEmpty()) View.GONE else View.VISIBLE; setOnClickListener { f.setText(""); hideKeyboard() } }
        f.onText { x.visibility = if (it.isEmpty()) View.GONE else View.VISIBLE }
        addView(f, LinearLayout.LayoutParams(0, dp(40), 1f)); addView(x, LinearLayout.LayoutParams(dp(40), dp(40)))
        layoutParams = LinearLayout.LayoutParams(-1, dp(40)).apply { setMargins(dp(16), 0, dp(16), dp(8)) }
    }
    fun wheel(min: Int, max: Int, value: Int, labels: List<String>? = null, fn: (Int) -> Unit) = NumberPicker(this).apply {
        minValue = min; maxValue = max; labels?.let { displayedValues = it.toTypedArray() }; this.value = value; wrapSelectorWheel = max - min > 6
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS; setTextColor(th.label); textSize = 23 * resources.displayMetrics.scaledDensity; selectionDividerHeight = 1
        setOnValueChangedListener { _, _, n -> fn(n) } }

    /** Hour/minute wheels, following the 12/24 h system setting. */
    fun timeWheels(h: Int, m: Int, fn: (Int, Int) -> Unit): LinearLayout = LinearLayout(this).apply {
        gravity = Gravity.CENTER; var hh = h; var mm = m; val lp = { LinearLayout.LayoutParams(dp(76), dp(190)) }
        val mins = (0..59).map { "%02d".format(it) }
        if (android.text.format.DateFormat.is24HourFormat(this@Base)) {
            addView(wheel(0, 23, hh, (0..23).map { "%02d".format(it) }) { hh = it; fn(hh, mm) }, lp()); addView(wheel(0, 59, mm, mins) { mm = it; fn(hh, mm) }, lp())
        } else {
            addView(wheel(0, 11, hh % 12, listOf("12") + (1..11).map { "$it" }) { hh = hh / 12 * 12 + it; fn(hh, mm) }, lp()); addView(wheel(0, 59, mm, mins) { mm = it; fn(hh, mm) }, lp())
            addView(wheel(0, 1, hh / 12, listOf("AM", "PM")) { hh = hh % 12 + 12 * it; fn(hh, mm) }, lp())
        } }

    // ---- dialogs ----
    class Act(val label: String, val red: Boolean = false, val on: Boolean = false, val fn: () -> Unit)

    private fun dialog(v: View, bottom: Boolean, input: View? = null): Dialog = Dialog(this, R.style.Dlg).apply {
        val f = FrameLayout(this@Base); f.setOnClickListener { dismiss() }; v.isClickable = true
        f.addView(v, FrameLayout.LayoutParams(if (bottom) -1 else dp(280), -2, if (bottom) Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL else Gravity.CENTER).apply { if (bottom) setMargins(dp(10), dp(40), dp(10), dp(10)) })
        f.setOnApplyWindowInsetsListener { _, i -> f.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom); i }
        setContentView(f)
        window!!.setLayout(-1, -1); window!!.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or if (input != null) WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE else 0)
        if (!isFinishing) show()
        if (bottom) { v.translationY = dp(300f); v.animate().translationY(0f).setDuration(380).setInterpolator(Motion.SMOOTH).start() }
        else { v.scaleX = 1.12f; v.scaleY = 1.12f; v.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(Motion.SMOOTH).start() }
        input?.requestFocus()
    }

    fun alert(title: String, msg: String = "", ok: String = "OK", red: Boolean = false, cancel: Boolean = true, input: String? = null, hint: String = "", fn: (String) -> Unit = {}) {
        lateinit var d: Dialog; var t = input ?: ""
        val c = col().apply { background = round(th.pop, 14f) }
        c.addView(text(title, 17f, bold = true).apply { gravity = Gravity.CENTER; setPadding(dp(20), dp(20), dp(20), dp(4)) })
        if (msg.isNotEmpty()) c.addView(text(msg, 14f, th.sec).apply { gravity = Gravity.CENTER; setPadding(dp(20), 0, dp(20), dp(4)) })
        val f = input?.let { field(hint, it) { s -> t = s }.apply { background = round(th.off, 10f); setSelection(length()) } }
        f?.let { c.addView(it, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(10), dp(16), 0) }) }
        c.addView(View(this).apply { setBackgroundColor(th.sep) }, LinearLayout.LayoutParams(-1, 1).apply { topMargin = dp(16) })
        val h = LinearLayout(this)
        fun btn(s: String, fg: Int, bold: Boolean, go: () -> Unit) = h.addView(text(s, 17f, fg, bold).apply { gravity = Gravity.CENTER; setOnClickListener { d.dismiss(); go() } }, LinearLayout.LayoutParams(0, dp(46), 1f))
        if (cancel) { btn("Cancel", BLUE, false) {}; h.addView(View(this).apply { setBackgroundColor(th.sep) }, LinearLayout.LayoutParams(1, dp(46))) }
        btn(ok, if (red) RED else BLUE, true) { fn(t.trim()) }
        c.addView(h); d = dialog(c, false, f)
    }
    fun err(msg: String) { if (!isFinishing) alert("Something Went Wrong", msg, cancel = false) }
    /** Runs a write; failures are always shown. */
    fun <T> safe(fn: () -> T): T? = try { fn() } catch (e: Exception) { android.util.Log.e("PearApps", "save", e); err(e.message ?: e.javaClass.simpleName); null }

    fun sheet(title: String?, acts: List<Act>) {
        lateinit var d: Dialog
        val list = col().apply { background = round(th.pop, 14f); clip(this, 14) }
        title?.let { list.addView(text(it, 13f, th.sec).apply { gravity = Gravity.CENTER; setPadding(dp(16), dp(14), dp(16), dp(10)) }) }
        for (x in acts) list.addView(line().apply {
            setPadding(dp(20), 0, dp(20), 0); background = StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(th.press)) }
            addView(text(x.label, 18f, if (x.red) RED else th.label, lines = 1), LinearLayout.LayoutParams(0, -2, 1f))
            if (x.on) addView(icon(R.drawable.i_check), LinearLayout.LayoutParams(dp(22), dp(22)))
            setOnClickListener { d.dismiss(); x.fn() } }, LinearLayout.LayoutParams(-1, dp(52)))
        val c = col(); c.addView(ScrollView(this).apply { addView(list); clip(this, 14) }, LinearLayout.LayoutParams(-1, 0, 1f).apply { height = -2 })
        c.addView(text("Cancel", 18f, bold = true).apply { gravity = Gravity.CENTER; background = round(th.pop, 14f); tap { d.dismiss() } }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        d = dialog(c, true)
    }
}

fun View.tap(fn: () -> Unit) {
    setOnTouchListener { v, e -> when (e.actionMasked) { MotionEvent.ACTION_DOWN -> Motion.press(v); MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Motion.release(v) }; false }
    setOnClickListener { fn() }
}
fun EditText.onText(fn: (String) -> Unit) = addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable) { fn(s.toString()) }; override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, n: Int) {}; override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {} })

class Chevron(c: Context, color: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.STROKE; strokeWidth = 2.2f * resources.displayMetrics.density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val path = Path()
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { val s = p.strokeWidth; path.rewind(); path.moveTo(s, s); path.lineTo(w - s, h / 2f); path.lineTo(s, h - s) }
    override fun onDraw(c: Canvas) = c.drawPath(path, p)
}

class IosSwitch(c: Context, private val th: Th) : View(c) {
    var on = false; private set
    private var t = 0f; private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private val d = resources.displayMetrics.density; private val mix = ArgbEvaluator()
    fun set(v: Boolean, animate: Boolean) {
        on = v; anim?.cancel(); val to = if (v) 1f else 0f
        if (!animate) { t = to; invalidate(); return }
        anim = ValueAnimator.ofFloat(t, to).apply { duration = 450; interpolator = Motion.BOUNCY; addUpdateListener { t = it.animatedValue as Float; invalidate() }; start() }
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((51 * d).toInt(), (31 * d).toInt())
    override fun onDraw(c: Canvas) {
        val h = height.toFloat(); paint.color = mix.evaluate(t.coerceIn(0f, 1f), th.off, GREEN) as Int
        c.drawRoundRect(0f, 0f, width.toFloat(), h, h / 2, h / 2, paint)
        val x = h / 2 + t.coerceIn(-0.05f, 1.05f) * (width - h)
        paint.color = 0x33000000; c.drawCircle(x, h / 2 + d, h / 2 - 2 * d, paint); paint.color = Color.WHITE; c.drawCircle(x, h / 2, h / 2 - 2 * d, paint)
    }
}

/** Large-title page: header that collapses into a bar, scrolling body, optional docked bottom view. */
class Page(val a: Base, title: String, private val scr: Screen?, back: String? = null, private val large: Boolean = true, private val bg: Int = a.th.bg) : FrameLayout(a) {
    private val th = a.th
    val body = a.col(); val head = a.col()
    private val spacer = View(a); private val content = a.col()
    val scroll = object : ScrollView(a) {
        // A field taller than the space above the keyboard must not jump to its end; the cursor is brought into view separately.
        override fun computeScrollDeltaToGetChildRectOnScreen(r: android.graphics.Rect): Int = if (r.height() > height) 0 else super.computeScrollDeltaToGetChildRectOnScreen(r)
    }.apply { isVerticalScrollBarEnabled = false; clipToPadding = false }
    private val barBg = FrameLayout(a).apply { setBackgroundColor(bg); alpha = if (large) 0f else 1f; if (large) addView(View(a).apply { setBackgroundColor(th.sep) }, LayoutParams(-1, 1, Gravity.BOTTOM)) }
    private val bar = FrameLayout(a)
    private val small = a.text(title, 17f, bold = true, lines = 1).apply { gravity = Gravity.CENTER; alpha = if (large) 0f else 1f }
    private val big = a.text(title, 34f, bold = true).apply { setPadding(a.dp(20), a.dp(2), a.dp(20), a.dp(8)) }
    private val rights = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
    private var dock: View? = null; private var dockH = 0; private var bot = 0
    private var more: Iterator<View>? = null
    var title: String = title; set(v) { field = v; small.text = v; big.text = v }

    init {
        setBackgroundColor(bg); isClickable = true
        content.addView(spacer); if (large) content.addView(big); content.addView(head); content.addView(body); scroll.addView(content)
        addView(scroll, LayoutParams(-1, -1)); addView(barBg, LayoutParams(-1, 0)); addView(bar, LayoutParams(-1, a.dp(44)))
        bar.addView(small, LayoutParams(-1, -1).apply { leftMargin = a.dp(96); rightMargin = a.dp(96) })
        bar.addView(rights, LayoutParams(-2, -1, Gravity.END).apply { rightMargin = a.dp(6) })
        if (back != null) bar.addView(a.line().apply {
            setPadding(a.dp(8), 0, a.dp(16), 0); addView(a.icon(R.drawable.i_arrow_back_ios), LinearLayout.LayoutParams(a.dp(20), a.dp(20)))
            addView(a.text(back, color = th.accent, lines = 1)); setOnClickListener { scr?.let { if (!it.back()) a.pop(it) } } }, LayoutParams(-2, -1))
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            if (large) { val p = ((y - a.dp(30)) / a.dp(20f)).coerceIn(0f, 1f); barBg.alpha = p; small.alpha = p }
            if (y + scroll.height * 2 > content.height) fill() }
    }
    fun right(id: Int, fn: () -> Unit): View = a.icon(id).apply { setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10)); tap(fn) }.also { rights.addView(it, LinearLayout.LayoutParams(a.dp(44), a.dp(44))) }
    fun right(s: String, bold: Boolean = true, fn: () -> Unit): TextView = a.text(s, color = th.accent, bold = bold).apply { gravity = Gravity.CENTER; setPadding(a.dp(10), 0, a.dp(10), 0); tap(fn) }.also { rights.addView(it, LinearLayout.LayoutParams(-2, -1)) }
    fun left(s: String, fn: () -> Unit): TextView = a.text(s, color = th.accent).apply { gravity = Gravity.CENTER; setPadding(a.dp(16), 0, a.dp(16), 0); tap(fn) }.also { bar.addView(it, LayoutParams(-2, -1)) }
    /** Flat bar at the bottom; its background runs under the gesture area. */
    fun dock(v: View, h: Int) { dockH = h; dock = FrameLayout(a).apply { setBackgroundColor(th.bar); isClickable = true; addView(v, LayoutParams(-1, h)); addView(View(a).apply { setBackgroundColor(th.sep) }, LayoutParams(-1, 1)) }.also { addView(it, LayoutParams(-1, h, Gravity.BOTTOM)) } }

    /** Adds views in chunks while scrolling, so long lists open fast. */
    fun lazy(views: Sequence<View>) { more = views.iterator(); fill() }
    private fun fill() { val m = more ?: return; var n = 0; while (n++ < 30 && m.hasNext()) body.addView(m.next()); if (!m.hasNext()) more = null }
    /** Re-renders the body and keeps the scroll position. */
    fun render(fn: () -> Unit) { val y = scroll.scrollY; more = null; body.removeAllViews(); fn(); scroll.post { while (more != null && content.height + body.childCount * a.dp(48) < y) fill(); scroll.scrollTo(0, y) } }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); requestApplyInsets() }
    override fun onApplyWindowInsets(i: WindowInsets): WindowInsets {
        val t = i.systemWindowInsetTop; bot = i.systemWindowInsetBottom; setPadding(i.systemWindowInsetLeft, 0, i.systemWindowInsetRight, 0)
        spacer.layoutParams = LinearLayout.LayoutParams(-1, t + a.dp(44)); barBg.layoutParams = LayoutParams(-1, t + a.dp(44)); (bar.layoutParams as LayoutParams).topMargin = t; bar.requestLayout()
        val ime = bot > a.dp(120)
        (scroll.layoutParams as LayoutParams).bottomMargin = if (ime) bot + dockH else 0
        scroll.setPadding(0, 0, 0, if (ime) 0 else bot + dockH + a.dp(24))
        dock?.let { (it.layoutParams as LayoutParams).apply { bottomMargin = if (ime) bot else 0; height = dockH + if (ime) 0 else bot }; it.requestLayout() }
        if (ime) (findFocus() as? EditText)?.let { f -> f.post { f.bringPointIntoView(f.selectionStart) } }
        return i
    }
}

class Swipe(val label: String, val color: Int, val fn: () -> Unit)

/** Swipe left for actions; a long swipe runs the last one. [front] must be opaque. */
class SwipeRow(private val a: Base, private val front: View, private val acts: List<Swipe>) : FrameLayout(a) {
    private val slop = ViewConfiguration.get(a).scaledTouchSlop; private val bw = a.dp(78)
    private var x0 = 0f; private var y0 = 0f; private var base = 0f; private var drag = false
    private val back = LinearLayout(a).apply { gravity = Gravity.END; visibility = View.INVISIBLE }
    init {
        setBackgroundColor(acts.last().color)
        for (s in acts) back.addView(a.text(s.label, 15f, Color.WHITE, lines = 1).apply { gravity = Gravity.CENTER; setBackgroundColor(s.color); setOnClickListener { slide(0f); s.fn() } }, LinearLayout.LayoutParams(bw, -1))
        addView(back, LayoutParams(-1, -1)); addView(front, LayoutParams(-1, -2))
    }
    override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, h); back.measure(MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(front.measuredHeight, MeasureSpec.EXACTLY)); setMeasuredDimension(measuredWidth, front.measuredHeight) }
    private fun slide(to: Float) { front.animate().translationX(to).setDuration(350).setInterpolator(Motion.SMOOTH).withEndAction { if (to == 0f) back.visibility = INVISIBLE }.start() }
    private fun check(e: MotionEvent): Boolean {
        if (!drag && abs(e.x - x0) > slop && abs(e.x - x0) > 1.5f * abs(e.y - y0) && (e.x < x0 || base < 0)) { drag = true; x0 = e.x; back.visibility = VISIBLE; parent.requestDisallowInterceptTouchEvent(true) }
        return drag }
    private fun down(e: MotionEvent) { x0 = e.x; y0 = e.y; front.animate().cancel(); base = front.translationX; drag = false }
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = when (e.actionMasked) {
        MotionEvent.ACTION_DOWN -> { down(e); base < 0 && e.x < width + base }
        MotionEvent.ACTION_MOVE -> check(e)
        else -> false }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {}
            MotionEvent.ACTION_MOVE -> if (check(e)) front.translationX = (base + e.x - x0).coerceIn(-width.toFloat(), 0f)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { val t = front.translationX
                if (drag && e.actionMasked == MotionEvent.ACTION_UP && t < -width * 0.6f) { slide(0f); acts.last().fn() } else slide(if (drag && t < -bw / 2f && t <= base) -bw * acts.size.toFloat() else 0f); drag = false } }
        return true
    }
}

/** iOS 18 tab bar: sits in Page.dock, which draws the flat background and hairline. */
class TabBar(private val a: Base, tabs: List<Pair<Int, String>>, private var sel: Int, private val fn: (Int) -> Unit) : LinearLayout(a) {
    private val items = tabs.map { (i, s) -> a.col().apply { gravity = Gravity.CENTER; addView(a.icon(i), LayoutParams(a.dp(25), a.dp(25))); addView(a.text(s, 10f).apply { gravity = Gravity.CENTER }) } }
    init { items.forEachIndexed { i, v -> v.setOnClickListener { if (i != sel) { sel = i; paint(); fn(i) } }; addView(v, LayoutParams(0, -1, 1f)) }; paint() }
    private fun paint() = items.forEachIndexed { i, v -> val c = if (i == sel) a.th.accent else a.th.sec; (v.getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(c); (v.getChildAt(1) as TextView).setTextColor(c) }
}
