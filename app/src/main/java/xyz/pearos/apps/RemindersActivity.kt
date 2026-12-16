package xyz.pearos.apps

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.CalendarView
import android.widget.LinearLayout
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class RemindersActivity : Base() {
    override fun accent(night: Boolean) = if (night) 0xFF0A84FF.toInt() else BLUE
    override fun home(): Screen = RemHome(this)
    override fun onCreate(s: Bundle?) { super.onCreate(s); safe { Reminders.resync(this) }; if (s == null) route(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); route(i) }
    private fun route(i: Intent) { val id = i.getLongExtra("id", 0); if (id > 0) safe { Reminders.get(this, id) }?.let { popToRoot(); push(TodoEdit(this, it), modal = true) } }
}

class Ring2(c: Context, private val color: Int, private val off: Int, checked: Boolean) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val d = resources.displayMetrics.density; private var t = if (checked) 1f else 0f
    fun to(v: Boolean) { android.animation.ValueAnimator.ofFloat(t, if (v) 1f else 0f).apply { duration = 420; interpolator = Motion.BOUNCY; addUpdateListener { t = it.animatedValue as Float; invalidate() }; start() } }
    override fun onDraw(c: Canvas) { val x = width / 2f; val y = height / 2f; val r = 11 * d
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.color = if (t > 0.5f) color else off; c.drawCircle(x, y, r, p); p.style = Paint.Style.FILL; p.color = color; if (t > 0) c.drawCircle(x, y, (r - 3 * d) * t, p) }
}

class RemHome(a: Base) : Screen(a) {
    private var q = ""; private lateinit var p: Page
    override fun build(): View {
        p = Page(a, "Reminders", this); p.head.addView(a.search("Search", q) { q = it; fill() })
        p.right(R.drawable.i_add) { a.push(TodoEdit(a, Todo(list = Reminders.lists(a).firstOrNull()?.id ?: 1)), modal = true) }
        return p
    }
    override fun shown() = fill()
    private fun fill() { a.safe { p.render {
        if (q.isNotBlank()) { todoRows(a, p, "find:" + q.trim()) { fill() }; return@render }
        fun tile(key: String, name: String, icon: Int, color: Int) = a.col().apply {
            background = a.round(a.th.card, 18f); setPadding(a.dp(12), a.dp(10), a.dp(14), a.dp(12))
            addView(a.line().apply { addView(a.circle(icon, color, 34)); addView(View(a), LinearLayout.LayoutParams(0, 1, 1f)); addView(a.text("${Reminders.count(a, key)}", 26f, bold = true)) })
            addView(a.text(name, 16f, a.th.sec, true).apply { setPadding(a.dp(2), a.dp(8), 0, 0) }); tap { a.push(ListScreen(a, key, name, color)) } }
        val t = listOf(tile("today", "Today", R.drawable.i_today, BLUE), tile("scheduled", "Scheduled", R.drawable.i_calendar_today, RED), tile("all", "All", R.drawable.i_inbox, 0xFF5B626A.toInt()), tile("flagged", "Flagged", R.drawable.i_flag, ORANGE), tile("done", "Completed", R.drawable.i_check, GREY))
        for (r in t.chunked(2)) p.body.addView(LinearLayout(a).apply { setPadding(a.dp(10), 0, a.dp(10), 0); r.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(a.dp(6), a.dp(6), a.dp(6), a.dp(6)) }) }; if (r.size == 1) addView(View(a), LinearLayout.LayoutParams(0, 1, 1f).apply { setMargins(a.dp(6), 0, a.dp(6), 0) }) })
        p.body.addView(a.header("My Lists")); val lists = Reminders.lists(a)
        if (lists.isNotEmpty()) p.body.addView(a.card(lists.map { l ->
            val r = a.row(l.name, value = "${l.open}", lead = a.circle(R.drawable.i_list, l.color, 32), chev = true) { a.push(ListScreen(a, "${l.id}", l.name, l.color)) }
            SwipeRow(a, r, listOf(Swipe("Edit", GREY) { editList(a, l) { fill() } }) + if (lists.size > 1) listOf(Swipe("Delete", RED) { a.alert("Delete “${l.name}”?", "Its reminders will be deleted too.", "Delete", true) { a.safe { Reminders.deleteList(a, l.id) }; fill() } }) else emptyList()) }, 62))
        p.body.addView(a.card(listOf(a.row("Add List", color = a.th.accent) { editList(a, null) { fill() } })))
    } } }
}

val LIST_COLORS = listOf("Blue" to BLUE, "Red" to RED, "Orange" to ORANGE, "Yellow" to 0xFFE6B800.toInt(), "Green" to GREEN, "Purple" to 0xFFAF52DE.toInt(), "Pink" to 0xFFFF2D55.toInt(), "Brown" to 0xFFA2845E.toInt(), "Grey" to GREY)
fun editList(a: Base, l: RList?, done: () -> Unit) = a.alert(if (l == null) "New List" else "Rename List", input = l?.name ?: "", hint = "List Name", ok = "Next") { n -> if (n.isNotEmpty()) a.sheet("Colour", LIST_COLORS.map { (s, c) -> Base.Act(s, on = c == l?.color) { a.safe { Reminders.saveList(a, l?.id ?: 0, n, c) }; done() } }) }

fun todoRows(a: Base, p: Page, key: String, again: () -> Unit) {
    val l = Reminders.todos(a, key); val colors = Reminders.lists(a).associate { it.id to it }; if (l.isEmpty()) { p.body.addView(a.empty("No Reminders")); return }
    fun one(t: Todo): View { val col = colors[t.list]?.color ?: BLUE; val ring = Ring2(a, col, a.th.chev, t.done > 0)
        val r = a.line().apply { minimumHeight = a.dp(52); setPadding(a.dp(6), a.dp(6), a.dp(14), a.dp(6)) }; val texts = a.col(); val title = a.text(t.title, color = if (t.done > 0) a.th.sec else a.th.label); texts.addView(title)
        if (t.notes.isNotEmpty()) texts.addView(a.text(t.notes, 14f, a.th.sec, lines = 2))
        val sub = listOfNotNull(if (key.toLongOrNull() == null) colors[t.list]?.name else null, Reminders.dueText(a, t).ifEmpty { null }).joinToString("  ·  "); if (sub.isNotEmpty()) texts.addView(a.text(sub, 14f, if (Reminders.late(t)) RED else a.th.sec, lines = 1))
        r.addView(ring, LinearLayout.LayoutParams(a.dp(44), a.dp(44))); r.addView(texts, LinearLayout.LayoutParams(0, -2, 1f)); if (t.flag) r.addView(a.icon(R.drawable.i_flag, ORANGE), LinearLayout.LayoutParams(a.dp(18), a.dp(18)))
        a.pressable(r) { a.push(TodoEdit(a, t), modal = true) }
        val box = SwipeRow(a, r, listOf(Swipe(if (t.flag) "Unflag" else "Flag", ORANGE) { t.flag = !t.flag; a.safe { Reminders.save(a, t) }; again() }, Swipe("Delete", RED) { a.safe { Reminders.delete(a, t.id) }; again() }))
        // Saved at once; the row stays briefly so a second tap can undo, then collapses.
        var on = t.done > 0; val before = t.due; val gone = Runnable { if (box.isAttachedToWindow) { val h = box.height; android.animation.ValueAnimator.ofInt(h, 0).apply { duration = 260; addUpdateListener { box.layoutParams.height = it.animatedValue as Int; box.alpha = it.animatedFraction.let { f -> 1 - f }; box.requestLayout() }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(x: android.animation.Animator) { if (box.isAttachedToWindow && a.stack.last().view.let { v -> v === p }) again() } }); start() } } }
        ring.setOnClickListener { on = !on; ring.to(on); ring.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); title.animate().alpha(if (on) 0.45f else 1f).setDuration(250).start(); box.removeCallbacks(gone)
            a.safe { if (on) Reminders.complete(a, t, true) else { t.due = before; Reminders.complete(a, t, false) } } ?: run { on = !on; ring.to(on) }
            if (on != (key == "done")) box.postDelayed(gone, 1100) }
        return box }
    if (l.size <= 60) p.body.addView(a.card(l.map(::one), 50)) else p.lazy(l.asSequence().map(::one))
}

class ListScreen(a: Base, private val key: String, private val name: String, private val color: Int) : Screen(a) {
    private lateinit var p: Page; private var draft = ""
    override fun build(): View {
        p = Page(a, name, this, "Lists")
        if (key == "done") p.right("Clear", false) { a.alert("Delete All Completed Reminders?", ok = "Delete", red = true) { a.safe { Reminders.todos(a, "done").forEach { Reminders.delete(a, it.id) } }; fill() } }
        else {
            p.right(R.drawable.i_add) { a.push(TodoEdit(a, blank()), modal = true) }
            // quick entry stays focused, so several reminders can be typed in a row
            val f = a.field("New Reminder", draft) { draft = it }.apply { background = a.round(a.th.card, 14f); imeOptions = EditorInfo.IME_ACTION_DONE; setOnEditorActionListener { v, _, _ -> commit(); (v as android.widget.EditText).setText(""); true } }
            p.head.addView(f, LinearLayout.LayoutParams(-1, -2).apply { setMargins(a.dp(16), a.dp(4), a.dp(16), a.dp(4)) })
        }
        return p
    }
    private fun blank() = Todo(list = key.toLongOrNull() ?: Reminders.lists(a).firstOrNull()?.id ?: 1, flag = key == "flagged").apply { if (key == "today" || key == "scheduled") { due = Reminders.at(LocalDate.now(), LocalTime.of(9, 0)); allDay = true } }
    private fun commit() { val s = draft.trim(); draft = ""; if (s.isNotEmpty()) { a.safe { Reminders.save(a, blank().apply { title = s }) } ?: run { draft = s }; fill() } }
    override fun shown() = fill()
    override fun hidden() { commit() }
    private fun fill() { a.safe { p.render { todoRows(a, p, key) { fill() } } } }
}

class TodoEdit(a: Base, private val t: Todo) : Screen(a) {
    private val item = Todo(t.id, t.list, t.title, t.notes, t.due, t.allDay, t.flag, t.done, t.repeat)
    private fun date(): LocalDate = Instant.ofEpochMilli(item.due).atZone(ZoneId.systemDefault()).toLocalDate()
    private fun time(): LocalTime = Instant.ofEpochMilli(item.due).atZone(ZoneId.systemDefault()).toLocalTime()
    private fun changed() = item.title != t.title || item.notes != t.notes || item.due != t.due || item.flag != t.flag || item.list != t.list || item.repeat != t.repeat || item.allDay != t.allDay
    override fun back(): Boolean { if (!changed()) return false; a.sheet(null, listOf(Base.Act("Discard Changes", true) { a.pop(this) })); return true }
    override fun build(): View {
        val p = Page(a, if (item.id == 0L) "New Reminder" else "Details", this, large = false)
        p.left("Cancel") { if (!back()) a.pop(this) }
        p.right(if (item.id == 0L) "Add" else "Done") { if (item.title.isBlank()) a.alert("Enter a Title", cancel = false) else a.safe { item.title = item.title.trim(); Reminders.save(a, item); a.pop(this) } }
        val title = a.field("Title", item.title) { item.title = it }
        p.body.addView(a.card(listOf(title, a.field("Notes", item.notes, true) { item.notes = it })))
        val rest = a.col(); p.body.addView(rest); fill(rest); if (item.id == 0L && item.title.isEmpty()) a.showKeyboard(title); return p
    }
    private fun fill(b: LinearLayout) { b.removeAllViews(); val again = { a.hideKeyboard(); fill(b) }
        val rows = ArrayList<View>()
        rows += a.row("Date", if (item.due > 0) Reminders.dueText(a, Todo(due = item.due, allDay = true)) else null, lead = badge(R.drawable.i_calendar_today, RED), sw = item.due > 0, onSw = { if (it) { item.due = Reminders.at(LocalDate.now(), LocalTime.of(9, 0)); item.allDay = true } else { item.due = 0; item.repeat = 0 }; b.postDelayed(again, 300) })
        if (item.due > 0) {
            rows += CalendarView(android.view.ContextThemeWrapper(a, R.style.Blue)).apply { setBackgroundColor(a.th.card); firstDayOfWeek = java.util.Calendar.getInstance().firstDayOfWeek; setDate(item.due); setOnDateChangeListener { _, y, m, d -> item.due = Reminders.at(LocalDate.of(y, m + 1, d), time()); again() } }
            rows += a.row("Time", if (!item.allDay) Clock.time(a, item.due) else null, lead = badge(R.drawable.i_alarm, BLUE), sw = !item.allDay, onSw = { item.allDay = !it; item.due = Reminders.at(date(), if (it) LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0) else LocalTime.of(9, 0)); b.postDelayed(again, 300) })
            if (!item.allDay) rows += a.timeWheels(time().hour, time().minute) { h, m -> item.due = Reminders.at(date(), LocalTime.of(h, m)) }
            rows += a.row("Repeat", value = Reminders.REPEAT[item.repeat], lead = badge(R.drawable.i_repeat, GREY), chev = true) { a.sheet("Repeat", Reminders.REPEAT.mapIndexed { i, s -> Base.Act(s, on = i == item.repeat) { item.repeat = i; again() } }) }
        }
        b.addView(a.card(rows, 60))
        b.addView(a.card(listOf(a.row("Flag", lead = badge(R.drawable.i_flag, ORANGE), sw = item.flag, onSw = { item.flag = it }))))
        val ls = Reminders.lists(a); b.addView(a.card(listOf(a.row("List", value = ls.find { it.id == item.list }?.name, chev = true) { a.sheet("List", ls.map { Base.Act(it.name, on = it.id == item.list) { item.list = it.id; again() } }) })))
        if (item.id != 0L) b.addView(a.card(listOf(a.row("Delete Reminder", color = RED) { a.safe { Reminders.delete(a, item.id) }; a.pop(this) })))
    }
    private fun badge(i: Int, c: Int) = a.circle(i, c, 30).apply { background = a.round(c, 8f) }
}
