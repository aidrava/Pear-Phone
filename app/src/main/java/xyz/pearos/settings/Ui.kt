package xyz.pearos.settings

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

class Th(val night: Boolean) {
    private fun c(l: Long, d: Long) = (if (night) d else l).toInt()
    val bg = c(0xFFF2F2F7, 0xFF000000); val card = c(0xFFFFFFFF, 0xFF1C1C1E)
    val label = c(0xFF000000, 0xFFFFFFFF); val sec = 0xFF8E8E93.toInt()
    val sep = c(0xFFD1D1D6, 0xFF38383A); val field = c(0xFFE3E3E8, 0xFF1C1C1E)
    val press = c(0xFFD1D1D6, 0xFF2C2C2E); val accent = c(0xFF007AFF, 0xFF0A84FF)
    val chev = c(0xFFC4C4C7, 0xFF5A5A5E); val off = c(0xFFE9E9EA, 0xFF39393D)
}

private fun squircle(p: Path, w: Float, h: Float) {
    p.rewind()
    val n = 5.0; val cx = w / 2; val cy = h / 2
    for (i in 0..63) {
        val t = i / 64.0 * 2 * Math.PI; val ct = cos(t); val st = sin(t)
        val x = cx + (abs(ct).pow(2 / n) * Math.signum(ct)).toFloat() * cx
        val y = cy + (abs(st).pow(2 / n) * Math.signum(st)).toFloat() * cy
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
}

/** Coloured squircle with a white glyph, or a full-bleed app icon clipped to a squircle. */
class Badge(c: Context, private val color: Int, private val glyph: Drawable?, private val full: Boolean) : View(c) {
    private val path = Path(); private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = this@Badge.color }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { squircle(path, w.toFloat(), h.toFloat()) }
    override fun onDraw(c: Canvas) {
        c.save(); c.clipPath(path)
        if (!full) c.drawPath(path, paint)
        glyph?.let { val i = if (full) 0 else (width * 0.2f).toInt(); it.setBounds(i, i, width - i, height - i); it.draw(c) }
        c.restore()
    }
}

class Chevron(c: Context, color: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.STROKE; strokeWidth = 2.2f * resources.displayMetrics.density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    override fun onDraw(c: Canvas) {
        val s = p.strokeWidth; c.drawPath(Path().apply { moveTo(s, s); lineTo(width - s, height / 2f); lineTo(s, height - s) }, p)
    }
}

class IosSwitch(c: Context, private val th: Th) : View(c) {
    var on = false; private set
    private var t = 0f; private var anim: ValueAnimator? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG); private val d = resources.displayMetrics.density
    private val green = 0xFF34C759.toInt()
    fun set(v: Boolean, animate: Boolean) {
        if (v == on && anim == null) return
        on = v; anim?.cancel()
        val to = if (v) 1f else 0f
        if (!animate) { t = to; anim = null; invalidate(); return }
        anim = ValueAnimator.ofFloat(t, to).apply { duration = 450; interpolator = Motion.BOUNCY; addUpdateListener { t = it.animatedValue as Float; invalidate() }; start() }
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((51 * d).toInt(), (31 * d).toInt())
    override fun onDraw(c: Canvas) {
        val tt = t.coerceIn(0f, 1f)
        paint.color = ArgbEvaluator().evaluate(tt, th.off, green) as Int
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, paint)
        val r = height / 2f - 2 * d
        val cx = (height / 2f) + t * (width - height)
        paint.color = 0x33000000; c.drawCircle(cx, height / 2f + d, r, paint)
        paint.color = Color.WHITE; c.drawCircle(cx, height / 2f, r, paint)
    }
}

class IosSlider(c: Context, private val th: Th) : View(c) {
    var progress = 0f; var onStart: () -> Boolean = { true }; var onChange: (Float, Boolean) -> Unit = { _, _ -> }
    var dragging = false; private set
    private var knob = 1f; private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var last = 0L
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (36 * d).toInt())
    private fun pop(to: Float) = ValueAnimator.ofFloat(knob, to).apply { duration = 350; interpolator = Motion.BOUNCY; addUpdateListener { knob = it.animatedValue as Float; invalidate() }; start() }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val pad = 14 * d
        fun p() = ((e.x - pad) / (width - 2 * pad)).coerceIn(0f, 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { if (!onStart()) return false; parent.requestDisallowInterceptTouchEvent(true); dragging = true; pop(1.15f); progress = p(); invalidate(); onChange(progress, false) }
            MotionEvent.ACTION_MOVE -> { progress = p(); invalidate(); val n = System.currentTimeMillis(); if (n - last > 60) { last = n; onChange(progress, false) } }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dragging = false; pop(1f); onChange(progress, true) }
        }
        return true
    }
    override fun onDraw(c: Canvas) {
        val pad = 14 * d; val cy = height / 2f; val th2 = 5 * d
        paint.color = th.off; c.drawRoundRect(pad, cy - th2, width - pad, cy + th2, th2, th2, paint)
        val x = pad + progress * (width - 2 * pad)
        paint.color = th.accent; c.drawRoundRect(pad, cy - th2, x, cy + th2, th2, th2, paint)
        paint.color = 0x33000000; c.drawCircle(x, cy + d, 13 * d * knob, paint)
        paint.color = Color.WHITE; c.drawCircle(x, cy, 13 * d * knob, paint)
    }
}

class Screen(val a: A, val key: String, val arg: String?, private val back: String?) : FrameLayout(a) {
    private val th = a.th
    val pg: Page = PAGES.getValue(key)(a, arg)
    private val content = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(a).apply { isVerticalScrollBarEnabled = false }
    private val binds = ArrayList<() -> Unit>()
    private val barH = a.statusH + a.dp(44)
    private val bar = FrameLayout(a).apply { setBackgroundColor(th.bg); alpha = 0f; addView(View(a).apply { setBackgroundColor(th.sep) }, LayoutParams(-1, 1, Gravity.BOTTOM)) }
    private val smallTitle = TextView(a).apply { text = pg.title; setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f); setTypeface(null, Typeface.BOLD); setTextColor(th.label); alpha = 0f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER }
    private val field: EditText? = if (key == "main") EditText(a).apply {
        hint = "Search"; setHintTextColor(th.sec); setTextColor(th.label); setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f); background = null; maxLines = 1; inputType = android.text.InputType.TYPE_CLASS_TEXT; imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        addTextChangedListener(object : TextWatcher { override fun afterTextChanged(s: Editable?) { render() }; override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}; override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {} })
    } else null
    private val body = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }

    init {
        setBackgroundColor(th.bg)
        content.addView(View(a), LinearLayout.LayoutParams(-1, barH))
        content.addView(TextView(a).apply { text = pg.title; setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f); setTypeface(null, Typeface.BOLD); setTextColor(th.label); setPadding(a.dp(20), a.dp(2), a.dp(20), a.dp(10)) })
        field?.let { f ->
            val box = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(10), 0, a.dp(10), 0)
                background = android.graphics.drawable.GradientDrawable().apply { setColor(th.field); cornerRadius = a.dp(12).toFloat() } }
            box.addView(icon("search", th.sec), LinearLayout.LayoutParams(a.dp(20), a.dp(20)))
            box.addView(f, LinearLayout.LayoutParams(-1, a.dp(40)).apply { leftMargin = a.dp(4) })
            content.addView(box, LinearLayout.LayoutParams(-1, a.dp(40)).apply { setMargins(a.dp(16), 0, a.dp(16), a.dp(8)) })
        }
        content.addView(body)
        content.addView(View(a), LinearLayout.LayoutParams(-1, a.dp(40)))
        scroll.addView(content)
        addView(scroll, LayoutParams(-1, -1))
        addView(bar, LayoutParams(-1, barH))
        addView(smallTitle, LayoutParams(-1, a.dp(44), Gravity.TOP).apply { topMargin = a.statusH; leftMargin = a.dp(110); rightMargin = a.dp(110) })
        if (back != null) addView(LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(8), 0, a.dp(16), 0)
            addView(icon("arrow_back_ios", th.accent), LinearLayout.LayoutParams(a.dp(20), a.dp(20)))
            addView(TextView(a).apply { text = back; setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f); setTextColor(th.accent); maxLines = 1 })
            setOnClickListener { a.pop() }
        }, LayoutParams(-2, a.dp(44), Gravity.TOP).apply { topMargin = a.statusH })
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> val p = ((y - a.dp(40)) / a.dp(24f)).coerceIn(0f, 1f); bar.alpha = p; smallTitle.alpha = p }
        render()
    }

    private fun icon(n: String, color: Int): ImageView = ImageView(a).apply {
        val id = resources.getIdentifier("i_$n", "drawable", a.packageName); if (id != 0) setImageResource(id); setColorFilter(color) }

    fun refresh() { binds.forEach { runCatching(it) } }

    fun render() {
        val y = scroll.scrollY
        body.removeAllViews(); binds.clear()
        val q = field?.text?.toString()?.trim()?.lowercase().orEmpty()
        if (q.isNotEmpty()) {
            val hits = a.index().filter { (r, path) -> q.split(' ').all { w -> w in (r.title + " " + r.kw + " " + path).lowercase() } }.take(40)
            if (hits.isEmpty()) body.addView(TextView(a).apply { text = "No Results"; gravity = Gravity.CENTER; setTextColor(th.sec); setPadding(0, a.dp(60), 0, 0) })
            else addGroup(Group(hits.map { it.first }), hits.map { it.second })
        } else for (g in pg.groups(a)) if (g.view != null) { g.header?.let { body.addView(label(it.uppercase(), a.dp(16), a.dp(6), 13f)) }; body.addView(g.view.invoke(a)) }
            else if (g.rows.isNotEmpty()) addGroup(g, null)
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun label(t: String, top: Int, bottom: Int, size: Float) = TextView(a).apply {
        text = t; setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(th.sec); setPadding(a.dp(32), top, a.dp(32), bottom) }

    private fun addGroup(g: Group, subs: List<String>?) {
        g.header?.let { body.addView(label(it.uppercase(), a.dp(16), a.dp(6), 13f)) }
        val card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(th.card); clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, a.dp(14).toFloat()) }
        }
        g.rows.forEachIndexed { i, r ->
            val hasIcon = r.type != T.PROFILE && (r.icon.isNotEmpty() || r.drawable != null)
            if (i > 0) card.addView(View(a).apply { setBackgroundColor(th.sep) }, LinearLayout.LayoutParams(-1, 1).apply { leftMargin = a.dp(if (hasIcon) 60 else 16) })
            card.addView(rowView(r, subs?.get(i)))
        }
        body.addView(card, LinearLayout.LayoutParams(-1, -2).apply { setMargins(a.dp(16), if (g.header == null) a.dp(16) else 0, a.dp(16), 0) })
        g.footer?.let { body.addView(label(it, a.dp(8), 0, 13f)) }
    }

    private fun pressable(v: View) { v.background = StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(th.press)); addState(intArrayOf(), ColorDrawable(0)) }; v.isClickable = true }

    private fun tv(size: Float, color: Int) = TextView(a).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, size); setTextColor(color); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    private fun rowView(r: Row, sub: String?): View {
        val n0 = binds.size
        val h = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = a.dp(48); setPadding(a.dp(16), a.dp(7), a.dp(14), a.dp(7)) }
        val mid = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        if (r.type == T.PROFILE) {
            h.minimumHeight = a.dp(84)
            val d = r.drawable?.invoke(a)
            val b = if (d != null) Badge(a, 0, d, true) else Badge(a, 0xFF8E8E93.toInt(), a.getDrawable(R.drawable.i_person)?.mutate(), false)
            h.addView(b, LinearLayout.LayoutParams(a.dp(60), a.dp(60)).apply { rightMargin = a.dp(14) })
            mid.addView(tv(20f, th.label).apply { text = r.title.ifEmpty { deviceName(a) } })
            val s = tv(13f, th.sec); mid.addView(s); binds += { s.text = r.get(a) as? String ?: "" }
            h.addView(mid, LinearLayout.LayoutParams(0, -2, 1f))
            if (r.page != null) { h.addView(Chevron(a, th.chev), LinearLayout.LayoutParams(a.dp(8), a.dp(14))); pressable(h); h.setOnClickListener { a.push(r.page, null) } }
            binds.drop(n0).forEach { runCatching(it) }
            return h
        }
        val dr = r.drawable?.invoke(a)
        if (r.icon.isNotEmpty() || dr != null) {
            val glyph = dr ?: resources.getIdentifier("i_" + r.icon, "drawable", a.packageName).let { if (it == 0) null else a.getDrawable(it)?.mutate() }
            h.addView(Badge(a, r.color, glyph, dr != null), LinearLayout.LayoutParams(a.dp(30), a.dp(30)).apply { rightMargin = a.dp(14) })
        }
        mid.addView(tv(17f, th.label).apply { text = r.title })
        sub?.let { mid.addView(tv(12f, th.sec).apply { text = it }) }
        h.addView(mid, LinearLayout.LayoutParams(if (r.type == T.SLIDER) 0 else -2, -2, 1f))
        when (r.type) {
            T.SLIDER -> {
                val s = IosSlider(a, th)
                s.onStart = { r.need == null || a.ensure(r.need) }
                s.onChange = { v, fin -> runCatching { r.set(a, v) }; if (fin) postDelayed({ refresh() }, 300) }
                mid.addView(s, LinearLayout.LayoutParams(-1, -2))
                binds += { if (!s.dragging) { s.progress = (r.get(a) as? Float) ?: 0f; s.invalidate() } }
            }
            T.TOGGLE -> {
                val sw = IosSwitch(a, th); var first = true
                h.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
                h.addView(sw)
                binds += { sw.set(r.get(a) as? Boolean ?: false, !first); first = false }
                pressable(h)
                h.setOnClickListener {
                    if (r.need != null && !a.ensure(r.need)) return@setOnClickListener
                    val nv = !sw.on; sw.set(nv, true)
                    runCatching { r.set(a, nv) }.onFailure { android.util.Log.w("PSET", "${r.title}: $it") }
                    postDelayed({ refresh() }, 900)
                }
            }
            else -> {
                val v = tv(17f, th.sec).apply { maxWidth = a.dp(if (r.type == T.VALUE) 230 else 170); gravity = Gravity.END }
                h.addView(View(a), LinearLayout.LayoutParams(a.dp(8), 1))
                h.addView(v)
                binds += { v.text = when (val g = r.get(a)) { is Int -> r.opts.getOrNull(g) ?: "Custom"; else -> g?.toString() ?: "" } }
                if (r.type != T.VALUE) {
                    h.addView(Chevron(a, th.chev), LinearLayout.LayoutParams(a.dp(8), a.dp(14)).apply { leftMargin = a.dp(8) })
                    pressable(h)
                    h.setOnClickListener {
                        when (r.type) {
                            T.PAGE -> a.push(r.page!!, r.arg)
                            T.LINK -> a.open(r)
                            T.PICK -> a.pick(r)
                            T.CHOICE -> if (r.need == null || a.ensure(r.need)) {
                                val cur = (r.get(a) as? Int) ?: -1
                                AlertDialog.Builder(a, if (th.night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                                    .setTitle(r.title).setSingleChoiceItems(r.opts.toTypedArray(), cur) { d, i -> runCatching { r.set(a, i) }; d.dismiss(); postDelayed({ refresh() }, 300) }.show()
                            }
                            else -> {}
                        }
                    }
                }
            }
        }
        binds.drop(n0).forEach { runCatching(it) }
        return h
    }
}
