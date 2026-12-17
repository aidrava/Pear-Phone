package xyz.pearos.calendar

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.util.Calendar

fun Page.tools(act: MainActivity, day: () -> Long, withList: Boolean = true) {
    right(R.drawable.i_search) { act.push(SearchScreen(act)) }
    if (withList) right(R.drawable.i_list) { act.push(ListScreen(act, day())) }
    right(R.drawable.i_add) { act.newEvent(day()) }
}

fun Page.bottom(act: MainActivity, today: () -> Unit) {
    val a = act
    dock(LinearLayout(a).apply {
        addView(a.text("Today", color = a.th.accent).apply { gravity = Gravity.CENTER; tap { today() } }, LinearLayout.LayoutParams(0, -1, 1f))
        addView(a.text("Calendars", color = a.th.accent).apply { gravity = Gravity.CENTER; tap { a.push(CalendarsScreen(a)) } }, LinearLayout.LayoutParams(0, -1, 1f))
    }, a.dp(49))
}

private fun Base.timeCol(e: Ev, day: Long?): View = col().apply {
    gravity = Gravity.CENTER_VERTICAL or Gravity.END
    if (e.allDay) addView(text("all-day", 13f, th.sec))
    else { addView(text(Dt.time(context, e.begin), 15f, bold = true)); addView(text(Dt.time(context, e.end), 13f, th.sec)) }
}

fun Base.evRow(act: MainActivity, e: Ev, sub: String? = null): View = line().apply {
    setPadding(dp(14), dp(8), dp(14), dp(8)); minimumHeight = dp(58); setBackgroundColor(th.card)
    addView(timeCol(e, null), LinearLayout.LayoutParams(dp(62), -2).apply { rightMargin = dp(10) })
    addView(View(this@evRow).apply { background = round(e.color, 3f) }, LinearLayout.LayoutParams(dp(4), dp(38)).apply { rightMargin = dp(10) })
    addView(col().apply { addView(text(e.title, 17f, lines = 1)); (sub ?: e.loc).takeIf { it.isNotBlank() }?.let { addView(text(it, 14f, th.sec, lines = 1)) } }, LinearLayout.LayoutParams(0, -2, 1f))
    if (e.repeats) addView(icon(R.drawable.i_repeat, th.sec), LinearLayout.LayoutParams(dp(16), dp(16)))
    pressable(this) { act.openEvent(e) }
}

fun dayTitle(d: Long): String { val now = Dt.day(System.currentTimeMillis()); val s = Dt.fmt("EEEE d MMMM", d)
    return when (Dt.days(now, d)) { 0 -> "Today · $s"; 1 -> "Tomorrow · $s"; -1 -> "Yesterday · $s"; else -> s + if (Dt.cal(d)[Calendar.YEAR] != Dt.cal(now)[Calendar.YEAR]) Dt.fmt(" yyyy", d) else "" } }

/** One header + card per day that has events. */
fun Base.sections(act: MainActivity, evs: List<Ev>): Sequence<View> {
    val by = sortedMapOf<Long, MutableList<Ev>>()
    for (e in evs) { var d = Dt.day(e.begin); var n = 0; val last = if (e.end > e.begin) Dt.day(e.end - 1) else d; while (d <= last && n++ < 60) { by.getOrPut(d) { ArrayList() } += e; d = Dt.add(d, 1) } }
    return by.entries.asSequence().map { (d, l) -> col().apply {
        val today = Dt.same(d, System.currentTimeMillis())
        addView(text(dayTitle(d), 15f, if (today) th.accent else th.label, true).apply { setPadding(dp(20), dp(14), dp(20), dp(2)) })
        addView(card(l.sortedWith(compareBy({ !it.allDay }, { it.begin })).map { evRow(act, it) }))
    } }
}

class YearScreen(private val act: MainActivity, private var year: Int) : Screen(act) {
    private lateinit var page: Page
    override fun build(): View {
        page = Page(a, "$year", this, large = true); page.tools(act, { act.focus }, false)
        page.bottom(act) { act.focus = System.currentTimeMillis(); year = Dt.cal(act.focus)[Calendar.YEAR]; fill() }
        fill(); return Swiper(a) { year += it; fill() }.apply { addView(page, -1, -1) }
    }
    override fun shown() { val y = Dt.cal(act.focus)[Calendar.YEAR]; if (y != year) { year = y; fill() } }
    private fun fill() { page.title = "$year"; page.render {
        for (r in 0 until 4) page.body.addView(LinearLayout(a).apply { setPadding(a.dp(12), 0, a.dp(12), a.dp(10))
            for (c in 0 until 3) addView(MiniMonth(a, a.th, Dt.of(year, r * 3 + c, 1)) { m -> act.focus = m; act.push(MonthScreen(act, m, "$year")) }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(a.dp(6), a.dp(4), a.dp(6), 0) }) }) } }
}

class MonthScreen(private val act: MainActivity, start: Long, private val backLabel: String) : Screen(act) {
    private lateinit var page: Page; private lateinit var grid: MonthGrid; private lateinit var list: LinearLayout
    private var first = Dt.cal(start).apply { set(Calendar.DAY_OF_MONTH, 1) }.let { Dt.day(it.timeInMillis) }; private var sel = Dt.day(start)
    private var by: Map<Long, List<Ev>> = emptyMap()
    private fun title(): String = Dt.fmt(if (Dt.cal(first)[Calendar.YEAR] == Calendar.getInstance()[Calendar.YEAR]) "MMMM" else "MMMM yyyy", first)

    override fun build(): View {
        page = Page(a, title(), this, back = backLabel, large = true); page.tools(act, { sel })
        page.bottom(act) { val n = System.currentTimeMillis(); first = Dt.of(Dt.cal(n)[Calendar.YEAR], Dt.cal(n)[Calendar.MONTH], 1); sel = Dt.day(n); move() }
        grid = MonthGrid(a, a.th) { t -> if (t == sel) act.push(DayScreen(act, t, title())) else { sel = t; act.focus = t; grid.sel = t; grid.invalidate(); day() } }
        list = a.col(); page.body.addView(grid); page.body.addView(list)
        grid.set(first, sel); day()
        return Swiper(a) { d -> first = Dt.addMonths(first, d); sel = if (Dt.cal(sel).let { Dt.cal(first)[Calendar.MONTH] == it[Calendar.MONTH] && Dt.cal(first)[Calendar.YEAR] == it[Calendar.YEAR] }) sel else Dt.day(first).let { f -> val n = Dt.day(System.currentTimeMillis()); if (Dt.cal(n)[Calendar.MONTH] == Dt.cal(f)[Calendar.MONTH] && Dt.cal(n)[Calendar.YEAR] == Dt.cal(f)[Calendar.YEAR]) n else f }; move() }.apply { addView(page, -1, -1) }
    }
    override fun shown() = load()
    private fun move() { act.focus = sel; page.title = title(); grid.set(first, sel); by = emptyMap(); grid.dots = emptyMap(); day(); load() }
    private fun load() { val f = first; act.io.execute {
        val evs = try { if (act.has()) Cal.instances(act, f, Dt.addMonths(f, 1)) else emptyList() } catch (e: Exception) { emptyList() }
        val m = HashMap<Long, MutableList<Ev>>()
        for (e in evs) { var d = Dt.day(e.begin); val last = if (e.end > e.begin) Dt.day(e.end - 1) else d; var n = 0; while (d <= last && n++ < 40) { m.getOrPut(d) { ArrayList() } += e; d = Dt.add(d, 1) } }
        a.runOnUiThread { if (f == first) { by = m; grid.dots = m.mapValues { (_, l) -> l.map { it.color }.distinct() }; grid.invalidate(); day() } } } }
    private fun day() {
        list.removeAllViews()
        list.addView(a.line().apply { setPadding(a.dp(20), a.dp(12), a.dp(14), a.dp(4))
            addView(a.text(Dt.fmt("EEEE d MMMM", sel), 13f, a.th.sec, true), LinearLayout.LayoutParams(0, -2, 1f))
            addView(a.text("Day View", 14f, a.th.accent).apply { setPadding(a.dp(8), a.dp(4), a.dp(6), a.dp(4)); tap { act.push(DayScreen(act, sel, title())) } }) })
        val l = by[sel].orEmpty().sortedWith(compareBy({ !it.allDay }, { it.begin }))
        if (l.isEmpty()) list.addView(a.text("No Events", 17f, a.th.sec).apply { setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(20)) }) else list.addView(a.card(l.map { a.evRow(act, it) }))
    }
}

class DayScreen(private val act: MainActivity, start: Long, private val backLabel: String) : Screen(act) {
    private lateinit var page: Page; private lateinit var tl: Timeline; private lateinit var strip: LinearLayout; private lateinit var allDay: LinearLayout; private lateinit var label: android.widget.TextView
    private var day = Dt.day(start); private var scrolled = false
    override fun build(): View {
        page = Page(a, Dt.fmt("MMMM yyyy", day), this, back = backLabel, large = false); page.tools(act, { day }, false)
        page.bottom(act) { go(Dt.day(System.currentTimeMillis())) }
        strip = a.line().apply { setPadding(a.dp(6), a.dp(2), a.dp(6), a.dp(6)) }
        label = a.text("", 15f, bold = true).apply { setPadding(a.dp(20), a.dp(4), a.dp(20), a.dp(8)) }
        allDay = a.col(); tl = Timeline(a, a.th) { act.openEvent(it) }
        page.head.addView(strip); page.head.addView(label); page.body.addView(allDay); page.body.addView(tl)
        draw(); return Swiper(a) { go(Dt.add(day, it)) }.apply { addView(page, -1, -1) }
    }
    override fun shown() = load()
    private fun go(d: Long) { day = d; act.focus = d; draw() }
    private fun draw() {
        page.title = Dt.fmt("MMMM yyyy", day); label.text = Dt.fmt("EEEE d MMMM yyyy", day); strip.removeAllViews()
        val dow = (Dt.cal(day)[Calendar.DAY_OF_WEEK] - Calendar.getInstance().firstDayOfWeek + 7) % 7; val now = Dt.day(System.currentTimeMillis())
        for (i in 0..6) { val d = Dt.add(day, i - dow); val today = d == now; val s = d == day
            strip.addView(a.col().apply { gravity = Gravity.CENTER
                addView(a.text(Dt.fmt("EEEEE", d), 12f, a.th.sec).apply { gravity = Gravity.CENTER })
                addView(a.text("${Dt.cal(d)[Calendar.DAY_OF_MONTH]}", 18f, if (today || s) (if (today) android.graphics.Color.WHITE else a.th.bg) else a.th.label, today || s).apply { gravity = Gravity.CENTER
                    background = if (today) a.round(TODAY_RED, 99f) else if (s) a.round(a.th.label, 99f) else null }, LinearLayout.LayoutParams(a.dp(34), a.dp(34)).apply { topMargin = a.dp(2) })
                tap { go(d) } }, LinearLayout.LayoutParams(0, -2, 1f)) }
        tl.day = day; tl.events = emptyList(); allDay.removeAllViews(); load()
    }
    private fun load() { val d = day; act.io.execute {
        val evs = try { if (act.has()) Cal.instances(act, d, Dt.add(d, 1)) else emptyList() } catch (e: Exception) { emptyList() }
        a.runOnUiThread { if (d == day) {
            allDay.removeAllViews(); val ad = evs.filter { it.allDay }
            if (ad.isNotEmpty()) allDay.addView(a.card(ad.map { a.evRow(act, it) }))
            tl.events = evs.filter { !it.allDay }
            if (!scrolled) { scrolled = true; page.scroll.post { page.scroll.scrollTo(0, page.body.top + tl.top + tl.scrollTarget() - a.dp(20)) } } } } } }
}

class ListScreen(private val act: MainActivity, private val from: Long) : Screen(act) {
    private lateinit var page: Page
    override fun build(): View { page = Page(a, "List", this, back = "Back", large = true); page.right(R.drawable.i_add) { act.newEvent(from) }; return page }
    override fun shown() { val f = Dt.day(from); act.io.execute {
        val evs = try { if (act.has()) Cal.instances(act, f, Dt.add(f, 366)) else emptyList() } catch (e: Exception) { emptyList() }
        a.runOnUiThread { page.render { if (evs.isEmpty()) page.body.addView(a.empty("No Events")) else page.lazy(a.sections(act, evs)) } } } }
}

class SearchScreen(private val act: MainActivity) : Screen(act) {
    private lateinit var page: Page; private var q = ""; private var token = 0
    override fun build(): View {
        page = Page(a, "Search", this, back = "Cancel", large = false)
        page.head.addView(a.search("Title, place or notes", q) { q = it; run() }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = a.dp(6) })
        return page
    }
    override fun shown() { if (q.isEmpty()) page.head.post { page.head.getChildAt(0)?.let { v -> (((v as LinearLayout).getChildAt(1)) as? android.widget.EditText)?.let { a.showKeyboard(it) } } } }
    private fun run() { val t = ++token; val s = q.trim()
        if (s.isEmpty()) { page.render { }; return }
        page.body.postDelayed({ if (t == token) act.io.execute {
            val n = System.currentTimeMillis()
            val evs = try { Cal.instances(act, n - 730 * 86400000L, n + 730 * 86400000L, s) } catch (e: Exception) { emptyList() }
            a.runOnUiThread { if (t == token) page.render { if (evs.isEmpty()) page.body.addView(a.empty("No Results")) else page.lazy(a.sections(act, evs)) } } } }, 250) }
}

class CalendarsScreen(private val act: MainActivity) : Screen(act) {
    private lateinit var page: Page
    override fun build(): View { page = Page(a, "Calendars", this, large = true); page.right("Done") { a.pop(this) }; draw(); return page }
    override fun shown() { act.io.execute { val l = try { Cal.calendars(act) } catch (e: Exception) { act.cals }; a.runOnUiThread { act.cals = l; draw() } } }
    private fun draw(): Unit = page.render {
        if (act.cals.isEmpty()) { page.body.addView(a.empty(if (act.has()) "No Calendars" else "Calendar access is off")); return@render }
        for ((acc, l) in act.cals.groupBy { it.account }) {
            page.body.addView(a.text(acc.uppercase(), 13f, a.th.sec).apply { setPadding(a.dp(32), a.dp(14), a.dp(20), a.dp(4)) })
            page.body.addView(a.card(l.map { c ->
                val lead = if (c.visible) a.circle(R.drawable.i_check, c.color or 0xFF000000.toInt(), 26) else View(a).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(a.dp(2), c.color or 0xFF000000.toInt()) }; layoutParams = LinearLayout.LayoutParams(a.dp(26), a.dp(26)) }
                a.row(c.name, lead = lead) { c.visible = !c.visible; act.io.execute { a.safe { Cal.setVisible(act, c.id, c.visible) } }; draw() } }))
        }
    }
}

class EventScreen(private val act: MainActivity, private val id: Long, private val begin: Long) : Screen(act) {
    private lateinit var page: Page; private var f: Full? = null
    override fun build(): View { page = Page(a, "Event Details", this, back = "Back", large = false); page.right("Edit") { f?.let { act.push(EditScreen(act, it), true, true) } }; f?.let { render(it) }; return page }
    override fun back(): Boolean { if (act.external && act.stack.size <= 2) { act.finish(); return true }; return false }
    override fun shown() { act.io.execute { val x = try { Cal.event(act, id) } catch (e: Exception) { null }; a.runOnUiThread { if (x == null) { if (a.stack.last() === this) { if (act.external) act.finish() else a.pop(this) } } else { f = x; render(x) } } } }

    private fun alertText(m: Int) = alertLabel(m)
    private fun render(x: Full): Unit = page.render {
        val b = page.body; val th = a.th; val shift = if (x.rep.kind != 0 && begin > 0) begin - x.start else 0L
        val s = x.start + shift; val e = x.end + shift; val c = act.cals.firstOrNull { it.id == x.cal }
        b.addView(a.col().apply { setPadding(a.dp(20), a.dp(8), a.dp(20), a.dp(4)); addView(a.text(x.title.ifBlank { "New Event" }, 26f, bold = true)); if (x.loc.isNotBlank()) addView(a.text(x.loc, 17f, th.sec)) })
        val last = if (x.allDay) Dt.add(e, -1) else e
        val d1 = Dt.fmt("EEEE d MMMM yyyy", s)
        val l1 = if (Dt.same(s, last)) d1 else if (x.allDay) "$d1 –\n${Dt.fmt("EEEE d MMMM yyyy", last)}" else d1
        val l2 = if (x.allDay) "all-day" else if (Dt.same(s, e)) "${Dt.time(a, s)} – ${Dt.time(a, e)}" else "${Dt.time(a, s)} – ${Dt.fmt("d MMM", e)}, ${Dt.time(a, e)}"
        val rows = arrayListOf<View>(a.row(l1, l2))
        if (x.rep.kind != 0) rows += a.row("Repeat", value = Cal.repLabels[x.rep.kind])
        if (x.alert >= 0) rows += a.row("Alert", value = alertText(x.alert))
        b.addView(a.card(rows))
        c?.let { b.addView(a.card(listOf(a.row(it.name, sub = it.account, lead = View(a).apply { background = a.round(it.color or 0xFF000000.toInt(), 99f); layoutParams = LinearLayout.LayoutParams(a.dp(14), a.dp(14)) })))) }
        if (x.notes.isNotBlank()) b.addView(a.card(listOf(a.row("Notes", sub = x.notes))))
        b.addView(a.card(listOf(a.row("Delete Event", color = RED) { ask(x) })))
    }

    private fun ask(x: Full) {
        if (x.rep.kind == 0) a.alert("Delete Event", "“${x.title.ifBlank { "New Event" }}” will be deleted.", "Delete", red = true) { del { Cal.deleteAll(act, x.id) } }
        else a.sheet("This is a repeating event.", listOf(Base.Act("Delete This Event", true) { del { Cal.deleteOne(act, x.id, if (begin > 0) begin else x.start, x.allDay) } },
            Base.Act("Delete This and Future Events", true) { del { Cal.deleteFuture(act, x, if (begin > 0) begin else x.start) } }, Base.Act("Delete All Events", true) { del { Cal.deleteAll(act, x.id) } }))
    }
    private fun del(fn: () -> Unit): Unit = act.io.execute { val ok = a.safe { fn() }; a.runOnUiThread { if (ok != null) { if (act.external && act.stack.size <= 2) act.finish() else a.pop(this) } } }
}

fun alertLabel(m: Int): String = when {
    m < 0 -> "None"; m == 0 -> "At time of event"; m == 900 -> "1 day before (9 AM)"
    m % 10080 == 0 -> "${m / 10080} week${if (m >= 20160) "s" else ""} before"; m % 1440 == 0 -> "${m / 1440} day${if (m >= 2880) "s" else ""} before"
    m % 60 == 0 -> "${m / 60} hour${if (m >= 120) "s" else ""} before"; else -> "$m minutes before" }
