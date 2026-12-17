package xyz.pearos.calendar

import android.provider.CalendarContract
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import java.util.Calendar

class EditScreen(private val act: MainActivity, private val f: Full) : Screen(act) {
    private lateinit var page: Page; private val th get() = a.th
    private var open = 0 // 1 start, 2 end, 3 repeat until
    private var saving = false
    private val key0 = key()
    private fun key() = "${f.title}|${f.loc}|${f.notes}|${f.start}|${f.end}|${f.allDay}|${f.rep.kind}|${f.rep.count}|${f.rep.until}|${f.alert}|${f.cal}"

    override fun build(): View {
        page = Page(a, if (f.id == 0L) "New Event" else "Edit Event", this, large = false)
        page.left("Cancel") { cancel() }; page.right(if (f.id == 0L) "Add" else "Done") { save() }
        if (f.id == 0L && f.alert < 0 && f.alert0 < 0) f.alert = -1
        draw(); return page
    }
    override fun back(): Boolean { cancel(); return true }
    private fun close() { if (act.external && act.stack.size <= 2) act.finish() else a.pop(this) }
    private fun cancel() { if (key() == key0) close() else a.alert("Discard Changes?", "Your changes have not been saved.", "Discard", red = true) { close() } }

    private fun save() {
        if (saving) return
        if (f.cal == 0L) { a.alert("No Calendar", if (act.has()) "There is no calendar that can store events." else "Calendar access is off. Allow it in Settings.", cancel = false); return }
        a.hideKeyboard(); saving = true
        act.io.execute {
            val id = a.safe { Cal.save(act, f) }
            a.runOnUiThread { saving = false
                if (id != null) { act.rememberCal(f.cal)
                    if (act.external && act.stack.size <= 2) { act.setResult(android.app.Activity.RESULT_OK, android.content.Intent().setData(android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id))); act.finish() }
                    else a.pop(this) } }
        }
    }

    private fun stamp(ms: Long) = Dt.fmt("EEE d MMM yyyy", ms) + if (f.allDay) "" else ", " + Dt.time(a, ms)
    private fun lastDay() = if (f.allDay) Dt.add(f.end, -1) else f.end

    private fun draw(): Unit = page.render {
        val b = page.body
        b.addView(a.card(listOf(a.field("Title", f.title) { f.title = it }, a.field("Location", f.loc) { f.loc = it })))
        val rows = ArrayList<View>()
        rows += a.row("All-day", sw = f.allDay, onSw = { on ->
            if (on) { f.start = Dt.day(f.start); f.end = Dt.add(Dt.day(f.end), 1); if (f.end <= f.start) f.end = Dt.add(f.start, 1) }
            else { val h = Calendar.getInstance()[Calendar.HOUR_OF_DAY]; f.start = Dt.day(f.start) + (h + 1) * 3600000L; f.end = f.start + 3600000L }
            open = 0; draw() })
        sRow = a.row("Starts", value = stamp(f.start), color = if (open == 1) th.accent else th.label) { open = if (open == 1) 0 else 1; draw() }; rows += sRow!!.let { it as View }
        if (open == 1) rows += picker(f.start) { v -> val dur = f.end - f.start; f.start = v; f.end = v + dur; draw2() }
        eRow = a.row("Ends", value = endText(), color = if (open == 2) th.accent else th.label) { open = if (open == 2) 0 else 2; draw() }; rows += eRow!!.let { it as View }
        if (open == 2) rows += picker(if (f.allDay) lastDay() else f.end) { v -> f.end = if (f.allDay) Dt.add(Dt.day(v), 1) else v; if (f.end < f.start) f.end = if (f.allDay) Dt.add(f.start, 1) else f.start; draw2() }
        b.addView(a.card(rows))
        val r2 = ArrayList<View>()
        r2 += a.row("Repeat", value = Cal.repLabels[f.rep.kind], chev = true) { repeatSheet() }
        if (f.rep.kind != 0 && f.rep.kind != 99) {
            uRow = a.row("End Repeat", value = untilText(), chev = true, color = if (open == 3) th.accent else th.label) { endSheet() }; r2 += uRow!!.let { it as View }
            if (open == 3) r2 += picker(if (f.rep.until > 0) f.rep.until else Dt.add(f.start, 30), dateOnly = true) { v -> f.rep.until = Dt.day(v); f.rep.count = 0; draw2() }
        }
        r2 += a.row("Alert", value = alertLabel(f.alert), chev = true) { alertSheet() }
        val c = act.cals.firstOrNull { it.id == f.cal }
        r2 += a.row("Calendar", value = c?.name ?: "None", chev = true, lead = View(a).apply { background = a.round((c?.color ?: 0xFF8E8E93.toInt()) or 0xFF000000.toInt(), 99f); layoutParams = LinearLayout.LayoutParams(a.dp(14), a.dp(14)) }) { calSheet() }
        b.addView(a.card(r2))
        b.addView(a.card(listOf(a.field("Notes", f.notes, true) { f.notes = it })))
        if (f.id != 0L) b.addView(a.card(listOf(a.row("Delete Event", color = RED) {
            a.alert("Delete Event", "This deletes the event${if (f.rep.kind != 0) " and all its repeats" else ""}.", "Delete", red = true) {
                act.io.execute { val ok = a.safe { Cal.deleteAll(act, f.id) }; a.runOnUiThread { if (ok != null) { if (act.external) act.finish() else a.popToRoot() } } } } })))
    }

    /** Updates the value texts only, so an open wheel is not rebuilt under the finger. */
    private fun draw2() { for ((r, t) in listOf(sRow to stamp(f.start), eRow to endText(), uRow to untilText())) ((r?.getChildAt(1)) as? android.widget.TextView)?.text = t }
    private var sRow: LinearLayout? = null; private var eRow: LinearLayout? = null; private var uRow: LinearLayout? = null
    private fun endText() = if (f.allDay) Dt.fmt("EEE d MMM yyyy", lastDay()) else stamp(f.end)
    private fun untilText() = if (f.rep.count > 0) "After ${f.rep.count} times" else if (f.rep.until > 0) Dt.fmt("d MMM yyyy", f.rep.until) else "Never"

    private fun picker(v: Long, dateOnly: Boolean = false, fn: (Long) -> Unit): View {
        var cur = v; val base = Dt.add(Dt.day(v), -730); val n = 2200
        val labels = (0 until n).map { Dt.fmt("EEE d MMM yyyy", Dt.add(base, it)) }
        return LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setBackgroundColor(th.card)
            addView(a.wheel(0, n - 1, Dt.days(base, v), labels) { i -> val c = Dt.cal(cur); val d = Dt.cal(Dt.add(base, i)); d.set(Calendar.HOUR_OF_DAY, c[Calendar.HOUR_OF_DAY]); d.set(Calendar.MINUTE, c[Calendar.MINUTE]); cur = d.timeInMillis; fn(cur) }, LinearLayout.LayoutParams(a.dp(250), a.dp(150)))
            if (!f.allDay && !dateOnly) addView(a.timeWheels(Dt.cal(v)[Calendar.HOUR_OF_DAY], Dt.cal(v)[Calendar.MINUTE]) { h, m -> val d = Dt.cal(cur); d.set(Calendar.HOUR_OF_DAY, h); d.set(Calendar.MINUTE, m); cur = d.timeInMillis; fn(cur) }) }
    }

    private fun repeatSheet() { a.sheet("Repeat", (listOf(0, 1, 2, 3, 4, 5, 6) + if (f.rep.kind == 99) listOf(99) else emptyList()).map { k ->
        Base.Act(Cal.repLabels[k]!!, on = f.rep.kind == k) { if (k != f.rep.kind) { if (k == 99) return@Act; f.rep = Rep(k, 0, 0, f.rep.raw); open = 0; draw() } } }) }
    private fun endSheet() { a.sheet("End Repeat", listOf(Base.Act("Never", on = f.rep.count == 0 && f.rep.until == 0L) { f.rep.count = 0; f.rep.until = 0; open = 0; draw() }) +
        listOf(5, 10, 20, 52).map { n -> Base.Act("After $n times", on = f.rep.count == n) { f.rep.count = n; f.rep.until = 0; open = 0; draw() } } +
        Base.Act("On Date…", on = f.rep.until > 0) { f.rep.until = Dt.day(Dt.add(f.start, 30)); f.rep.count = 0; open = 3; draw() }) }
    private fun alertSheet() { val l = (listOf(-1, 0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080) + if (f.allDay) listOf(900) else emptyList()).let { if (f.alert !in it) it + f.alert else it }
        a.sheet("Alert", l.map { m -> Base.Act(alertLabel(m), on = m == f.alert) { f.alert = m; draw() } }) }
    private fun calSheet() { a.sheet("Calendar", act.cals.filter { it.writable }.map { c -> Base.Act(c.name + if (c.account.isNotBlank() && c.account != c.name) "  ·  ${c.account}" else "", on = c.id == f.cal) { f.cal = c.id; draw() } }) }
}
