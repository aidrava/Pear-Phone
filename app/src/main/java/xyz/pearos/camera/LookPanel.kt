package xyz.pearos.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.*
import android.widget.*
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

const val YEL = 0xFFFFD60A.toInt(); const val DIM = 0x99EBEBF5.toInt(); const val FILL = 0xFF2C2C2E.toInt()

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()
fun Context.txt(s: String, sp: Float = 13f, col: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
    text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); setTextColor(col); typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.create("sans-serif-medium", Typeface.NORMAL); includeFontPadding = false; maxLines = 1
}
fun round(col: Int, r: Float, stroke: Int = 0, sc: Int = 0) = GradientDrawable().apply { setColor(col); cornerRadius = r; if (stroke > 0) setStroke(stroke, sc) }
fun signed(v: Int) = if (v > 0) "+$v" else if (v < 0) "−${-v}" else "0"

/** Scale that slides under a fixed yellow mark. Double-tap goes back to [rest]. */
@SuppressLint("ClickableViewAccessibility")
class Ruler(c: Context, private val lo: Int, private val hi: Int, private val rest: Int, private var value: Int, private val onValue: (Int) -> Unit) : View(c) {
    private val d = resources.displayMetrics.density; private val step = (1100f / (hi - lo)).coerceIn(4f, 14f) * d / 2
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var x0 = 0f; private var v0 = 0f; private var pos = value.toFloat()
    private val taps = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() { override fun onDown(e: MotionEvent) = true; override fun onDoubleTap(e: MotionEvent): Boolean { pos = rest.toFloat(); v0 = pos; x0 = e.x; put(); return true } })
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (40 * d).toInt())
    private fun put() { val n = pos.roundToInt(); if (n != value) { value = n; if (n == rest) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); onValue(n) }; contentDescription = "$n"; invalidate() }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        taps.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); x0 = e.x; v0 = pos }
            MotionEvent.ACTION_MOVE -> { pos = (v0 - (e.x - x0) / step).coerceIn(lo.toFloat(), hi.toFloat()); if (abs(pos - rest) < 1.2f && hi - lo > 60) pos = rest.toFloat(); put() }
        }
        return true
    }
    override fun onDraw(c: Canvas) {
        val m = width / 2f; val base = height - 8 * d
        val every = if (hi - lo > 60) 2 else 1
        for (i in lo..hi) { if ((i - rest) % every != 0) continue
            val x = m + (i - pos) * step; if (x < 0 || x > width) continue
            val big = (i - rest) % (every * 5) == 0; val edge = 1 - abs(x - m) / m
            p.color = Color.argb(((if (big) 230 else 110) * edge.coerceIn(0f, 1f)).toInt(), 255, 255, 255); p.strokeWidth = 1.3f * d
            c.drawLine(x, base - (if (big) 12 else 8) * d, x, base, p)
            if (i == rest) c.drawCircle(x, base - 19 * d, 2.2f * d, p) }
        p.color = YEL; p.strokeWidth = 2.4f * d; c.drawLine(m, base - 20 * d, m, base + 2 * d, p)
    }
}

/** Round gauge with the value inside, as in the iPhone's photo editor. */
class Dial(c: Context, private val a: Params.Adj, private val get: () -> Int) : View(c) {
    private val d = resources.displayMetrics.density; private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val r = RectF()
    init { contentDescription = a.name }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((46 * d).toInt(), (46 * d).toInt())
    override fun onDraw(c: Canvas) {
        val v = get(); r.set(3 * d, 3 * d, width - 3 * d, height - 3 * d)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d; p.strokeCap = Paint.Cap.ROUND; p.color = 0xFF48484A.toInt(); c.drawOval(r, p)
        if (v != 0) { p.color = YEL; c.drawArc(r, -90f, v * 3.6f, false, p) }
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.color = if (isSelected || v != 0) Color.WHITE else DIM
        p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); p.textSize = 14 * d
        c.drawText(signed(v), width / 2f, height / 2f + 5 * d, p)
    }
}

class Histogram(c: Context) : View(c) {
    private val n = FloatArray(64); private val path = Path(); private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD9FFFFFF.toInt() }; private var px = IntArray(0); var clipped = false
    init { background = round(0x80000000.toInt(), 8 * d) }
    fun feed(b: Bitmap) {
        if (px.size != b.width * b.height) px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height); n.fill(0f)
        for (x in px) n[(Color.red(x) * 77 + Color.green(x) * 150 + Color.blue(x) * 29 shr 8) / 4]++
        clipped = n[63] > px.size * .03f || n[0] > px.size * .10f; val m = n.sorted()[60].coerceAtLeast(1f); for (i in n.indices) n[i] = (n[i] / m).coerceAtMost(1f); invalidate()
    }
    override fun onDraw(c: Canvas) {
        val g = 6 * d; val w = width - 2 * g; val h = height - 2 * g; path.rewind(); path.moveTo(g, g + h)
        for (i in n.indices) path.lineTo(g + w * i / 63, g + h - h * n[i]); path.lineTo(g + w, g + h); path.close(); p.color = if (clipped) YEL else 0xD9FFFFFF.toInt(); c.drawPath(path, p)
    }
}

/** One page of the sheet. [off] is null when there is nothing to switch off. */
class Tab(val title: String, val on: () -> Boolean, val off: (() -> Unit)?, val build: (LookPanel) -> View)

/** Bottom sheet: title with "Turn Off", the page, then the page switcher. Used by the camera and the editor. */
class LookPanel(c: Context, private val tabs: List<Tab>, private val closable: Boolean, private val changed: () -> Unit) : LinearLayout(c) {
    var tab = 0; private set
    private val title = c.txt("", 22f, bold = true); private val off = c.txt("Turn Off", 14f).apply { setPadding(c.dp(14), c.dp(7), c.dp(14), c.dp(7)) }
    private val body = FrameLayout(c); private val segs = tabs.mapIndexed { i, t -> c.txt(t.title, 13f).apply { gravity = Gravity.CENTER; setOnClickListener { open(i) } } }
    var onClose: () -> Unit = {}
    init {
        orientation = VERTICAL; isClickable = true
        val r = c.dp(18).toFloat(); background = GradientDrawable().apply { setColor(0xF21C1C1E.toInt()); cornerRadii = if (closable) FloatArray(8) { r } else floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
        addView(LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(c.dp(20), c.dp(14), c.dp(12), c.dp(10)); addView(title, LayoutParams(0, -2, 1f)); addView(off)
            if (closable) addView(c.txt("Done", 16f, YEL, true).apply { setPadding(c.dp(14), c.dp(8), c.dp(8), c.dp(8)); setOnClickListener { onClose() } }) })
        addView(body, LayoutParams(-1, c.dp(156)))
        addView(LinearLayout(c).apply { background = round(0xFF3A3A3C.toInt(), c.dp(9).toFloat()); setPadding(c.dp(2), c.dp(2), c.dp(2), c.dp(2)); segs.forEach { addView(it, LayoutParams(0, -1, 1f)) } }, LayoutParams(-1, c.dp(34)).apply { setMargins(c.dp(16), c.dp(10), c.dp(16), c.dp(14)) })
        off.setOnClickListener { tabs[tab].off?.invoke(); Params.save(); changed(); open(tab) }
    }
    fun open(i: Int) {
        tab = i; title.text = tabs[i].title; body.removeAllViews(); body.addView(tabs[i].build(this), FrameLayout.LayoutParams(-1, -1))
        segs.forEachIndexed { k, s -> s.background = if (k == i) round(0xFF636366.toInt(), context.dp(7).toFloat()) else null; s.setTextColor(if (k == i) Color.WHITE else DIM) }; mark()
    }
    private fun mark() { val t = tabs[tab]; val on = t.on(); off.visibility = if (t.off == null) GONE else VISIBLE; off.isEnabled = on; off.text = if (on) "Turn Off" else "Off"; off.setTextColor(if (on) Color.BLACK else DIM); off.background = round(if (on) YEL else FILL, 99f * resources.displayMetrics.density) }
    /** A control moved: save, redraw the picture, keep "Turn Off" honest. */
    fun touch() { Params.save(); changed(); mark() }

    /** Name left, value right, ruler below. */
    fun dialRow(name: String, lo: Int, hi: Int, rest: Int, get: () -> Int, show: (Int) -> String = ::signed, set: (Int) -> Unit) = LinearLayout(context).apply {
        orientation = VERTICAL; val c = context
        val num = c.txt(show(get()), 17f, bold = true).apply { fontFeatureSettings = "tnum" }
        addView(LinearLayout(c).apply { gravity = Gravity.BOTTOM; setPadding(c.dp(20), 0, c.dp(20), 0); addView(c.txt(name, 15f, DIM), LayoutParams(0, -2, 1f)); addView(num) })
        addView(Ruler(c, lo, hi, rest, get()) { set(it); num.text = show(it); touch() }, LayoutParams(-1, -2).apply { topMargin = c.dp(2) })
    }

    companion object {
        private val ex = Executors.newSingleThreadExecutor()
        private fun strip(c: Context, kids: (LinearLayout) -> Unit) = HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; setPadding(c.dp(14), 0, c.dp(14), 0); addView(LinearLayout(c).also(kids)) }
        private fun tile(c: Context, pic: View, name: String, sel: Boolean, go: () -> Unit) = LinearLayout(c).apply {
            orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; contentDescription = name
            addView(FrameLayout(c).apply { setPadding(c.dp(3), c.dp(3), c.dp(3), c.dp(3)); background = if (sel) round(0, c.dp(13).toFloat(), c.dp(2), YEL) else null
                pic.clipToOutline = true; pic.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, c.dp(10).toFloat()) }; addView(pic, FrameLayout.LayoutParams(-1, -1)) }, LayoutParams(c.dp(62), c.dp(62)))
            addView(c.txt(name, 11f, if (sel) YEL else DIM).apply { gravity = Gravity.CENTER }, LayoutParams(c.dp(72), -2).apply { topMargin = c.dp(5) }); setOnClickListener { go() } }

        /** [sample]: an unfiltered square picture for the previews. */
        fun filters(sample: ((Bitmap) -> Unit) -> Unit) = Tab("Filters", { Params.filter != 0 }, { Params.filter = 0; Params.strength = 100 }) { p ->
            val c = p.context; val pics = Params.FILTERS.map { ImageView(c).apply { setBackgroundColor(FILL); scaleType = ImageView.ScaleType.CENTER_CROP } }
            sample { b -> ex.execute { pics.forEachIndexed { i, v -> try { val o = PhotoGl.apply(b.copy(Bitmap.Config.ARGB_8888, false), Params.look(i, 100, false)); v.post { v.setImageBitmap(o) } } catch (t: Throwable) { android.util.Log.w("PearCamera", "filter preview", t) } } } }
            LinearLayout(c).apply { orientation = VERTICAL
                val row = FrameLayout(c)
                fun fill() { val old = (row.getChildAt(0) as? HorizontalScrollView)?.scrollX ?: -1; pics.forEach { (it.parent as? ViewGroup)?.removeView(it) }; row.removeAllViews()
                    val s = strip(c) { l -> Params.FILTERS.forEachIndexed { i, f -> l.addView(tile(c, pics[i], f.name, i == Params.filter) { if (i != Params.filter) Params.strength = 100; Params.filter = i; p.touch(); fill(); amount(this, p) }) } }
                    row.addView(s); s.post { s.scrollTo(if (old >= 0) old else (Params.filter - 2) * c.dp(72), 0) } }
                addView(row, LayoutParams(-1, c.dp(92))); fill(); amount(this, p) }
        }
        private fun amount(l: LinearLayout, p: LookPanel) { while (l.childCount > 1) l.removeViewAt(1)
            if (Params.filter != 0) l.addView(p.dialRow("Intensity", 0, 100, 100, { Params.strength }, { "$it%" }) { Params.strength = it }) else l.addView(l.context.txt("Choose a filter. It is used for photos and videos.", 13f, DIM).apply { setPadding(l.context.dp(20), l.context.dp(18), 0, 0) }) }

        val adjust get() = Tab("Adjust", { Params.adjusted }, { Params.adj.fill(0) }) { p ->
            val c = p.context; var cur = Params.ADJ.indexOfFirst { Params.adj[it.index] != 0 }.coerceAtLeast(0); val dials = ArrayList<Dial>()
            LinearLayout(c).apply { orientation = VERTICAL; val low = FrameLayout(c)
                fun pick(i: Int) { cur = i; val a = Params.ADJ[i]; dials.forEachIndexed { k, d -> d.isSelected = k == i; (d.parent as View).alpha = if (k == i) 1f else .62f; d.invalidate() }
                    low.removeAllViews(); low.addView(p.dialRow(a.name, a.lo, 100, 0, { Params.adj[a.index] }) { Params.adj[a.index] = it; dials[i].invalidate() }) }
                addView(strip(c) { l -> var g = ""; Params.ADJ.forEachIndexed { i, a ->
                    l.addView(LinearLayout(c).apply { orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; val first = a.group != g; g = a.group
                        addView(c.txt(if (first) a.group.uppercase() else "", 10f, DIM, true).apply { letterSpacing = .08f }, LayoutParams(-2, c.dp(16)))
                        addView(Dial(c, a) { Params.adj[a.index] }.also { dials += it }, LayoutParams(c.dp(46), c.dp(46))); addView(c.txt(a.name, 10.5f), LayoutParams(-2, -2).apply { topMargin = c.dp(4) }); setOnClickListener { pick(i) } }, LayoutParams(c.dp(64), -2).apply { if (a.group != Params.ADJ.getOrNull(i - 1)?.group && i > 0) leftMargin = c.dp(14) }) } }, LayoutParams(-1, c.dp(90)))
                addView(low); pick(cur) }
        }

        val guides get() = Tab("Guides", { Params.guide != 0 || Params.level }, { Params.guide = 0; Params.level = false }) { p ->
            val c = p.context
            LinearLayout(c).apply { orientation = VERTICAL; val row = FrameLayout(c)
                fun fill() { val old = (row.getChildAt(0) as? HorizontalScrollView)?.scrollX ?: 0; row.removeAllViews(); val s = strip(c) { l ->
                    l.addView(tile(c, object : View(c) { override fun onDraw(cv: Canvas) { cv.drawColor(FILL); GuideView.level(cv, width.toFloat(), height.toFloat(), -8f, resources.displayMetrics.density * .5f) } }, "Level", Params.level) { Params.level = !Params.level; p.touch(); fill() })
                    GuideView.NAMES.forEachIndexed { i, n -> if (i > 0) l.addView(tile(c, object : View(c) { private val q = GuideView.pen(resources.displayMetrics.density); override fun onDraw(cv: Canvas) { cv.drawColor(FILL); q.color = 0xCCFFFFFF.toInt(); GuideView.lines(cv, width.toFloat(), height.toFloat(), i, if (i == Params.guide) Params.guideRot else 0, q) } }, n, i == Params.guide) {
                        if (i == Params.guide && i == 3 && Params.guideRot < 3) Params.guideRot++ else { Params.guideRot = 0; Params.guide = if (i == Params.guide) 0 else i }; p.touch(); fill() }) } }
                    row.addView(s); s.post { s.scrollTo(old, 0) } }
                addView(row, LayoutParams(-1, c.dp(92))); fill(); addView(p.dialRow("Line Strength", 10, 100, 60, { Params.opacity }, { "$it%" }) { Params.opacity = it }) }
        }

        /** Equal choices in a row with a caption. */
        fun choice(c: Context, name: String, items: List<String>, cur: Int, pick: (Int) -> Unit) = LinearLayout(c).apply { orientation = VERTICAL
            addView(c.txt(name, 15f, DIM).apply { setPadding(c.dp(20), 0, 0, c.dp(7)) })
            addView(strip(c) { l -> val v = items.map { s -> c.txt(s, 14f).apply { setPadding(c.dp(14), c.dp(8), c.dp(14), c.dp(8)) } }
                fun set(i: Int) = v.forEachIndexed { k, t -> t.background = round(if (k == i) YEL else FILL, c.dp(99).toFloat()); t.setTextColor(if (k == i) Color.BLACK else Color.WHITE) }
                v.forEachIndexed { i, t -> t.setOnClickListener { set(i); pick(i) }; l.addView(t, LayoutParams(-2, -2).apply { rightMargin = c.dp(8) }) }; set(cur) }) }
    }
}
