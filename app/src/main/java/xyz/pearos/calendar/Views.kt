package xyz.pearos.calendar

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import java.util.Calendar

val TODAY_RED = 0xFFFF3B30.toInt()

private fun firstDow() = Calendar.getInstance().firstDayOfWeek
/** Column (0..6) of the 1st of the month. */
private fun lead(first: Long) = (Dt.cal(first)[Calendar.DAY_OF_WEEK] - firstDow() + 7) % 7
private fun dim(first: Long) = Dt.cal(first).getActualMaximum(Calendar.DAY_OF_MONTH)
private fun weekdayLetters(): List<String> = (0..6).map { Dt.fmt("EEEEE", Dt.of(2024, 0, 7 + (firstDow() - 1) + it)) }

/** Full month grid with event dots; the selected day gets a dark disc, today a red one. */
class MonthGrid(c: Context, private val th: Th, private val pick: (Long) -> Unit) : View(c) {
    var first = Dt.day(System.currentTimeMillis()); var sel = first; var dots: Map<Long, List<Int>> = emptyMap()
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rowH get() = 50 * d
    private fun rows() = (lead(first) + dim(first) + 6) / 7
    fun set(month: Long, selected: Long) { first = Dt.cal(month).apply { set(Calendar.DAY_OF_MONTH, 1) }.let { Dt.day(it.timeInMillis) }; sel = selected; requestLayout(); invalidate() }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (24 * d + rows() * rowH).toInt())
    override fun onDraw(c: Canvas) {
        val cw = width / 7f; val now = Dt.day(System.currentTimeMillis())
        p.textSize = 12 * d; p.color = th.sec; p.typeface = Typeface.DEFAULT
        weekdayLetters().forEachIndexed { i, s -> c.drawText(s, cw * (i + .5f), 16 * d, p) }
        val ld = lead(first)
        for (day in 1..dim(first)) {
            val idx = ld + day - 1; val cx = cw * (idx % 7 + .5f); val cy = 24 * d + rowH * (idx / 7) + 21 * d
            val t = Dt.of(Dt.cal(first)[Calendar.YEAR], Dt.cal(first)[Calendar.MONTH], day)
            val today = t == now; val s = t == sel
            if (today || s) { p.color = if (today) TODAY_RED else th.label; c.drawCircle(cx, cy, 18 * d, p) }
            p.textSize = 19 * d; p.typeface = if (today || s) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            p.color = if (today || s) (if (today) Color.WHITE else th.bg) else if (Dt.cal(t)[Calendar.DAY_OF_WEEK].let { it == Calendar.SUNDAY || it == Calendar.SATURDAY }) th.sec else th.label
            c.drawText("$day", cx, cy + 7 * d, p)
            dots[t]?.take(3)?.let { l -> l.forEachIndexed { i, col -> p.color = col; c.drawCircle(cx + (i - (l.size - 1) / 2f) * 8 * d, cy + 25 * d, 2.6f * d, p) } }
        }
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) return true
        if (e.actionMasked != MotionEvent.ACTION_UP) return false
        val row = ((e.y - 24 * d) / rowH).toInt(); val col = (e.x / (width / 7f)).toInt().coerceIn(0, 6)
        val day = row * 7 + col - lead(first) + 1
        if (row >= 0 && day in 1..dim(first)) { performClick(); pick(Dt.of(Dt.cal(first)[Calendar.YEAR], Dt.cal(first)[Calendar.MONTH], day)) }
        return true
    }
    override fun performClick() = super.performClick()
}

/** Small month for the year page. */
class MiniMonth(c: Context, private val th: Th, val first: Long, private val open: (Long) -> Unit) : View(c) {
    private val d = resources.displayMetrics.density; private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    init { setOnClickListener { open(first) } }
    override fun onMeasure(w: Int, h: Int) { val ww = MeasureSpec.getSize(w); setMeasuredDimension(ww, (22 * d + ww / 7f * 6).toInt()) }
    override fun onDraw(c: Canvas) {
        val cw = width / 7f; val now = Dt.day(System.currentTimeMillis()); val cal = Dt.cal(first)
        val cur = Dt.cal(now).let { it[Calendar.YEAR] == cal[Calendar.YEAR] && it[Calendar.MONTH] == cal[Calendar.MONTH] }
        p.textAlign = Paint.Align.LEFT; p.textSize = 16 * d; p.typeface = Typeface.DEFAULT_BOLD; p.color = if (cur) TODAY_RED else th.label
        c.drawText(Dt.fmt("MMMM", first), 2 * d, 16 * d, p); p.textAlign = Paint.Align.CENTER
        val ld = lead(first); p.textSize = 9 * d
        for (day in 1..dim(first)) {
            val idx = ld + day - 1; val cx = cw * (idx % 7 + .5f); val cy = 22 * d + cw * (idx / 7) + cw * .5f
            val t = Dt.of(cal[Calendar.YEAR], cal[Calendar.MONTH], day)
            if (t == now) { p.color = TODAY_RED; c.drawCircle(cx, cy, cw * .45f, p); p.color = Color.WHITE; p.typeface = Typeface.DEFAULT_BOLD }
            else { p.color = th.label; p.typeface = Typeface.DEFAULT }
            c.drawText("$day", cx, cy + 3.2f * d, p)
        }
    }
}

/** 24 h column for one day: blocks side by side where events overlap, red line at the current time. */
class Timeline(c: Context, private val th: Th, private val tap: (Ev) -> Unit) : View(c) {
    var day = Dt.day(System.currentTimeMillis()); var events: List<Ev> = emptyList(); set(v) { field = v; layout(); requestLayout(); invalidate() }
    private val d = resources.displayMetrics.density; val hour = 56 * d; private val left = 52 * d
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private class Blk(val e: Ev, val col: Int, val cols: Int, val s: Long, val en: Long) { val r = RectF() }
    private var blocks = listOf<Blk>()
    private val is24 = android.text.format.DateFormat.is24HourFormat(c)
    private fun layout() {
        val end = Dt.add(day, 1); val l = events.filter { !it.allDay }.map { Triple(it, maxOf(it.begin, day), minOf(maxOf(it.end, it.begin + 20 * 60000L), end)) }.sortedBy { it.second }
        val out = ArrayList<Blk>(); var i = 0
        while (i < l.size) {
            var j = i; var mx = l[i].third; while (j + 1 < l.size && l[j + 1].second < mx) { j++; mx = maxOf(mx, l[j].third) }
            val ends = ArrayList<Long>(); val cols = IntArray(j - i + 1)
            for (k in i..j) { var c = ends.indexOfFirst { it <= l[k].second }; if (c < 0) { c = ends.size; ends += 0 }; ends[c] = l[k].third; cols[k - i] = c }
            for (k in i..j) out += Blk(l[k].first, cols[k - i], ends.size, l[k].second, l[k].third)
            i = j + 1
        }
        blocks = out
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (hour * 24 + 8 * d).toInt())
    private fun y(ms: Long) = 8 * d + (ms - day) / 3600000f * hour
    override fun onDraw(c: Canvas) {
        p.strokeWidth = 1f
        for (h in 0..24) {
            val yy = 8 * d + h * hour; p.color = th.sep; c.drawLine(left, yy, width.toFloat(), yy, p)
            if (h in 1..23) { tp.color = th.sec; tp.textSize = 11 * d; tp.textAlign = Paint.Align.RIGHT; c.drawText(if (is24) "%02d:00".format(h) else "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "AM" else "PM"}", left - 8 * d, yy + 4 * d, tp) }
        }
        val avail = width - left - 6 * d
        for (b in blocks) {
            val w = avail / b.cols; val x = left + 2 * d + b.col * w
            b.r.set(x, y(b.s) + 1, x + w - 2 * d, maxOf(y(b.en) - 1, y(b.s) + 20 * d))
            p.color = (b.e.color and 0xFFFFFF) or 0x33000000; c.drawRoundRect(b.r, 6 * d, 6 * d, p)
            p.color = b.e.color; c.drawRoundRect(b.r.left, b.r.top, b.r.left + 4 * d, b.r.bottom, 2 * d, 2 * d, p)
            c.save(); c.clipRect(b.r)
            tp.textAlign = Paint.Align.LEFT; tp.textSize = 13 * d; tp.typeface = Typeface.DEFAULT_BOLD; tp.color = th.label
            val tw = (b.r.width() - 12 * d).toInt().coerceAtLeast(1)
            c.drawText(TextUtils.ellipsize(b.e.title, tp, tw.toFloat(), TextUtils.TruncateAt.END).toString(), b.r.left + 9 * d, b.r.top + 16 * d, tp)
            if (b.r.height() > 38 * d) { tp.textSize = 11 * d; tp.typeface = Typeface.DEFAULT; tp.color = th.sec
                c.drawText(TextUtils.ellipsize(Dt.time(context, b.e.begin) + if (b.e.loc.isNotBlank()) " · ${b.e.loc}" else "", tp, tw.toFloat(), TextUtils.TruncateAt.END).toString(), b.r.left + 9 * d, b.r.top + 31 * d, tp) }
            c.restore()
        }
        val now = System.currentTimeMillis()
        if (Dt.same(now, day)) { val yy = y(now); p.color = TODAY_RED; c.drawRect(left, yy - 1 * d, width.toFloat(), yy + 1 * d, p); c.drawCircle(left, yy, 4.5f * d, p)
            tp.color = TODAY_RED; tp.textSize = 11 * d; tp.typeface = Typeface.DEFAULT_BOLD; tp.textAlign = Paint.Align.RIGHT; p.color = th.bg; c.drawRect(0f, yy - 8 * d, left - 4 * d, yy + 8 * d, p); c.drawText(Dt.time(context, now), left - 8 * d, yy + 4 * d, tp) }
    }
    fun scrollTarget(): Int = y(if (Dt.same(System.currentTimeMillis(), day)) System.currentTimeMillis() - 90 * 60000L else day + 8 * 3600000L).toInt()
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) return blocks.any { it.r.contains(e.x, e.y) }
        if (e.actionMasked == MotionEvent.ACTION_UP) blocks.lastOrNull { it.r.contains(e.x, e.y) }?.let { performClick(); tap(it.e) }
        return true
    }
    override fun performClick() = super.performClick()
}
