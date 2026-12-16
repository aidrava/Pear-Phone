package xyz.pearos.apps

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.icu.text.TimeZoneNames
import android.icu.util.TimeZone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.AlarmClock
import android.text.SpannableString
import android.text.format.DateFormat
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class ClockActivity : Base() {
    override fun accent(night: Boolean) = if (night) 0xFFFF9F0A.toInt() else ORANGE
    override fun home(): Screen = ClockHome(this)
    private var onTone: ((String?) -> Unit)? = null
    override fun onCreate(s: Bundle?) { super.onCreate(s); if (s == null) route(intent)
        safe { Clock.resync(this, false) } }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); route(i) }
    private fun route(i: Intent) { val t = i.getIntExtra("tab", -1); if (t < 0) return; popToRoot(); (stack[0] as ClockHome).go(t); if (i.getBooleanExtra("new", false)) push(AlarmEdit(this, null), modal = true) }

    /** tone: null = default, "" = none */
    fun pickTone(cur: String?, fn: (String?) -> Unit) {
        onTone = fn; val def = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE).putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, def)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true).putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, if (cur == null) def else if (cur == "") null else Uri.parse(cur))
        safe { startActivityForResult(i, 1) }
    }
    override fun onActivityResult(q: Int, r: Int, d: Intent?) { super.onActivityResult(q, r, d); if (q != 1 || r != Activity.RESULT_OK || d == null) return
        val u = d.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI); onTone?.invoke(if (u == null) "" else if (u == RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)) null else u.toString()) }
    fun toneName(t: String?) = if (t == null) "Default" else if (t == "") "None" else runCatching { RingtoneManager.getRingtone(this, Uri.parse(t)).getTitle(this) }.getOrNull() ?: "Default"
    fun bigTime(t: ZonedDateTime): CharSequence = if (DateFormat.is24HourFormat(this)) "%02d:%02d".format(t.hour, t.minute) else { val s = "%d:%02d".format((t.hour + 11) % 12 + 1, t.minute); SpannableString("$s ${if (t.hour < 12) "AM" else "PM"}").apply { setSpan(RelativeSizeSpan(0.5f), s.length, length, 0) } }
    fun digits(s: CharSequence, size: Float) = text(s, size, lines = 1).apply { typeface = Typeface.create("sans-serif-light", Typeface.NORMAL); fontFeatureSettings = "tnum" }
    fun inText(at: Long): String { val m = (at - System.currentTimeMillis() + 59_999) / 60_000; return "Alarm in " + listOfNotNull((m / 1440).takeIf { it > 0 }?.let { "$it d" }, (m / 60 % 24).takeIf { it > 0 }?.let { "$it h" }, (m % 60).takeIf { it > 0 }?.let { "$it min" }).joinToString(" ") }
}

/** SET_ALARM, SET_TIMER, SHOW_ALARMS and SHOW_TIMERS from other apps and assistants. */
class ClockApiActivity : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s); val i = intent; val skip = i.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false)
        var tab = 1; var new = false; var msg: String? = null; var ui = true
        runCatching { when (i.action) {
            AlarmClock.ACTION_SET_ALARM -> {
                val h = i.getIntExtra(AlarmClock.EXTRA_HOUR, -1); val m = i.getIntExtra(AlarmClock.EXTRA_MINUTES, 0)
                if (h !in 0..23 || m !in 0..59) new = true else {
                    // Calendar: Sunday = 1 … Saturday = 7
                    val days = i.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS).orEmpty().filter { it in 1..7 }.fold(0) { d, v -> d or (1 shl ((v + 5) % 7)) }
                    val label = i.getStringExtra(AlarmClock.EXTRA_MESSAGE)?.take(200)?.ifBlank { null } ?: "Alarm"
                    val tone = i.getStringExtra(AlarmClock.EXTRA_RINGTONE)?.let { if (it == AlarmClock.VALUE_RINGTONE_SILENT) "" else it.takeIf { u -> u.startsWith("content:") } }
                    val x = Clock.alarms(this).find { it.h == h && it.m == m && it.days == days && it.label == label } ?: Alarm(Clock.newId(this), h, m, days, label, tone)
                    x.vibrate = i.getBooleanExtra(AlarmClock.EXTRA_VIBRATE, x.vibrate); x.on = true; Clock.save(this, x); msg = "Alarm set for ${Clock.time(this, x.at)}"; ui = !skip } }
            AlarmClock.ACTION_SET_TIMER -> { tab = 3; val len = i.getIntExtra(AlarmClock.EXTRA_LENGTH, 0)
                if (len in 1..86400) { Clock.startTimer(this, len * 1000L, i.getStringExtra(AlarmClock.EXTRA_MESSAGE)?.take(200)?.ifBlank { null } ?: "Timer", null); msg = "Timer started"; ui = !skip } }
            AlarmClock.ACTION_SHOW_TIMERS -> tab = 3
        } }.onFailure { msg = "Could not save: ${it.message}" }
        msg?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
        if (ui) startActivity(Intent(this, ClockActivity::class.java).putExtra("tab", tab).putExtra("new", new).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

class ClockHome(val c: ClockActivity) : Screen(c) {
    private var tab = Clock.prefs(c).getInt("tab", 1); private lateinit var box: FrameLayout; private var page: Page? = null
    private val h = Handler(Looper.getMainLooper()); private var tick: () -> Long = { 1000 }; private var live = false
    private val run = object : Runnable { override fun run() { if (live) h.postDelayed(this, tick()) } }
    private var pickH = 0; private var pickM = 5; private var pickS = 0; private var tLabel = "Timer"; private var tTone: String? = null

    override fun build(): View { box = FrameLayout(a).apply { setBackgroundColor(a.th.bg) }; return box }
    fun go(t: Int) { tab = t; show() }
    private fun show() {
        Clock.prefs(a).edit().putInt("tab", tab).apply()
        val p = Page(a, listOf("World Clock", "Alarms", "Stopwatch", "Timers")[tab], this); page = p
        p.dock(TabBar(a, listOf(R.drawable.i_language to "World Clock", R.drawable.i_alarm to "Alarms", R.drawable.i_timer to "Stopwatch", R.drawable.i_hourglass_empty to "Timers"), tab) { go(it) }, a.dp(50))
        box.removeAllViews(); box.addView(p, -1, -1)
        when (tab) { 0 -> world(p); 1 -> alarms(p); 2 -> watch(p); else -> timers(p) }
        restart()
    }
    private fun restart() { h.removeCallbacks(run); if (live) run.run() }
    override fun shown() { live = true; show() }
    override fun hidden() { live = false; h.removeCallbacks(run) }

    // ---- World Clock ----
    private fun cities(): List<Pair<String, String>> = Clock.prefs(a).getString("cities", null)?.let { s -> JSONArray(s).let { j -> (0 until j.length()).map { j.getJSONObject(it).run { getString("n") to getString("z") } } } } ?: listOf("London" to "Europe/London", "New York" to "America/New_York")
    private fun saveCities(l: List<Pair<String, String>>) { a.safe { Clock.put(a, "cities", JSONArray(l.map { JSONObject().put("n", it.first).put("z", it.second) }).toString()) }; show() }
    private fun world(p: Page) {
        p.right(R.drawable.i_add) { a.push(CityScreen(a) { n, z -> saveCities(cities().filter { it.first != n } + (n to z)) }, modal = true) }
        val l = cities(); if (l.isEmpty()) p.body.addView(a.empty("No World Clocks"))
        val ups = ArrayList<(Instant) -> Unit>()
        val rows = l.map { (n, z) ->
            val zone = runCatching { ZoneId.of(z) }.getOrDefault(ZoneId.of("UTC")); val sub = a.text("", 14f, a.th.sec); val time = c.digits("", 46f)
            val r = a.line().apply { setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8)); minimumHeight = a.dp(84); setBackgroundColor(a.th.card); isClickable = true
                addView(a.col().apply { addView(sub); addView(a.text(n, 22f, lines = 1)) }, LinearLayout.LayoutParams(0, -2, 1f)); addView(time)
                setOnLongClickListener { a.sheet(n, listOf(Pair("Move to Top", 0), Pair("Move to Bottom", 1)).map { (s, w) -> Base.Act(s) { val o = cities() - (n to z); saveCities(if (w == 0) listOf(n to z) + o else o + (n to z)) } }); true } }
            ups += { i -> val t = i.atZone(zone); val here = i.atZone(ZoneId.systemDefault()); val d = (t.offset.totalSeconds - here.offset.totalSeconds) / 60; val dd = t.toLocalDate().toEpochDay() - here.toLocalDate().toEpochDay()
                sub.text = (if (dd == 0L) "Today" else if (dd > 0) "Tomorrow" else "Yesterday") + ", " + (if (d < 0) "−" else "+") + kotlin.math.abs(d) / 60 + (if (d % 60 != 0) ":%02d".format(kotlin.math.abs(d) % 60) else "") + if (kotlin.math.abs(d) == 60) " HR" else " HRS"
                time.text = c.bigTime(t) }
            SwipeRow(a, r, listOf(Swipe("Delete", RED) { saveCities(cities() - (n to z)) })) }
        if (rows.isNotEmpty()) p.body.addView(a.card(rows))
        tick = { val now = Instant.now(); ups.forEach { it(now) }; 60_000 - System.currentTimeMillis() % 60_000 }; tick()
    }

    // ---- Alarms ----
    private fun alarms(p: Page) {
        p.right(R.drawable.i_add) { a.push(AlarmEdit(c, null), modal = true) }
        val l = Clock.alarms(a); if (l.isEmpty()) p.body.addView(a.empty("No Alarms"))
        val rows = l.map { x ->
            val col = if (x.on) a.th.label else a.th.sec; val r = a.line().apply { setPadding(a.dp(16), a.dp(6), a.dp(16), a.dp(8)); minimumHeight = a.dp(88) }
            val days = Clock.daysText(x.days)
            r.addView(a.col().apply { addView(c.digits(c.bigTime(ZonedDateTime.now().withHour(x.h).withMinute(x.m)), 50f).apply { setTextColor(col) }); addView(a.text(if (x.snoozed && x.on) "${x.label}, snoozed until ${Clock.time(a, x.at)}" else if (days.isEmpty()) x.label else "${x.label}, $days", 15f, col, lines = 1)) }, LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(IosSwitch(a, a.th).apply { set(x.on, false); setOnClickListener { set(!on, true); x.on = on; a.safe { Clock.save(a, x) }; if (on) Toast.makeText(a, c.inText(x.at), Toast.LENGTH_SHORT).show(); postDelayed({ if (live && tab == 1) show() }, 480) } })
            a.pressable(r) { a.push(AlarmEdit(c, x), modal = true) }
            SwipeRow(a, r, listOf(Swipe("Delete", RED) { a.safe { Clock.delete(a, x) }; show() })) }
        if (rows.isNotEmpty()) p.body.addView(a.card(rows))
        // one-time alarms switch off after ringing; refresh while visible
        var seen = Clock.prefs(a).getString("alarms", ""); tick = { if (Clock.prefs(a).getString("alarms", "") != seen) { seen = Clock.prefs(a).getString("alarms", ""); h.post { if (live && tab == 1) show() } }; 2000 }
    }

    // ---- Stopwatch ----
    /** run, acc = time before the last start, startEl/startWall/boot = last start, laps = lap end times */
    private class Sw(var run: Boolean, var acc: Long, var el: Long, var wall: Long, var boot: Int, val laps: ArrayList<Long>)
    private fun loadSw(): Sw = JSONObject(Clock.prefs(a).getString("sw", "{}")!!).let { j -> Sw(j.optBoolean("run"), j.optLong("acc"), j.optLong("el"), j.optLong("wall"), j.optInt("boot"), ArrayList(j.optJSONArray("laps")?.let { l -> (0 until l.length()).map { l.getLong(it) } }.orEmpty())) }
    private fun saveSw(s: Sw) { a.safe { Clock.put(a, "sw", JSONObject().put("run", s.run).put("acc", s.acc).put("el", s.el).put("wall", s.wall).put("boot", s.boot).put("laps", JSONArray(s.laps)).toString()) }; show() }
    private fun fmt(ms: Long) = (if (ms >= 3_600_000) "${ms / 3_600_000}:" else "") + "%02d:%02d.%02d".format(ms / 60_000 % 60, ms / 1000 % 60, ms / 10 % 100)
    private fun watch(p: Page) {
        val s = loadSw(); val boot = Clock.boot(a); val cur = { s.acc + if (!s.run) 0 else if (boot == s.boot) SystemClock.elapsedRealtime() - s.el else (System.currentTimeMillis() - s.wall).coerceAtLeast(0) }
        val t = c.digits(fmt(cur()), if (cur() >= 3_500_000) 56f else 76f).apply { gravity = Gravity.CENTER }; p.body.addView(t, LinearLayout.LayoutParams(-1, a.dp(190)))
        val btns = a.line().apply { setPadding(a.dp(20), 0, a.dp(20), a.dp(10)) }
        btns.addView(round(if (s.run || cur() == 0L) "Lap" else "Reset", a.th.label, a.th.off) { if (s.run) { s.laps += cur(); saveSw(s) } else if (cur() > 0) saveSw(Sw(false, 0, 0, 0, 0, ArrayList())) })
        btns.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        btns.addView(round(if (s.run) "Stop" else "Start", if (s.run) RED else GREEN, if (s.run) 0x33FF3B30 else 0x3334C759) { if (s.run) { s.acc = cur(); s.run = false } else { s.run = true; s.el = SystemClock.elapsedRealtime(); s.wall = System.currentTimeMillis(); s.boot = boot }; saveSw(s) })
        p.body.addView(btns)
        val lens = s.laps.mapIndexed { i, e -> e - (s.laps.getOrNull(i - 1) ?: 0) }; val best = lens.minOrNull(); val worst = lens.maxOrNull(); var first: TextView? = null
        fun lap(n: Int, len: Long, col: Int): View = a.line().apply { setPadding(a.dp(16), 0, a.dp(16), 0); minimumHeight = a.dp(46); addView(a.text("Lap $n", color = col), LinearLayout.LayoutParams(0, -2, 1f)); val v = a.text(fmt(len), color = col).apply { fontFeatureSettings = "tnum" }; addView(v); if (first == null) first = v }
        if (cur() > 0 || s.run) p.body.addView(a.card(listOf(lap(lens.size + 1, cur() - (s.laps.lastOrNull() ?: 0), a.th.label)) + lens.indices.reversed().map { lap(it + 1, lens[it], if (lens.size > 1 && lens[it] == best) GREEN else if (lens.size > 1 && lens[it] == worst) RED else a.th.label) }))
        tick = { if (s.run) { val v = cur(); t.text = fmt(v); first?.text = fmt(v - (s.laps.lastOrNull() ?: 0)); 33 } else 60_000 }
    }
    private fun round(s: String, fg: Int, bg: Int, fn: () -> Unit) = a.text(s, 17f, fg).apply { gravity = Gravity.CENTER; background = a.round(bg, 99f); layoutParams = LinearLayout.LayoutParams(a.dp(84), a.dp(84)); tap(fn) }

    // ---- Timers ----
    private fun hms(ms: Long): String { val s = (ms + 999) / 1000; return (if (s >= 3600) "${s / 3600}:%02d".format(s / 60 % 60) else "${s / 60}") + ":%02d".format(s % 60) }
    private fun timers(p: Page) {
        val boot = Clock.boot(a); val l = Clock.timers(a); val ups = l.map { t ->
            val d = c.digits("", 50f); val r = a.line().apply { setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8)); setBackgroundColor(a.th.card); isClickable = true
                addView(a.col().apply { addView(d); addView(a.text(t.label, 15f, a.th.sec, lines = 1)) }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(a.text(if (t.running) "Pause" else "Resume", 15f, if (t.running) a.th.accent else GREEN).apply { gravity = Gravity.CENTER; background = a.round(if (t.running) 0x33FF9500 else 0x3334C759, 99f); layoutParams = LinearLayout.LayoutParams(a.dp(68), a.dp(68)); tap { a.safe { Clock.toggle(a, t.id) }; show() } }) }
            p.body.addView(a.card(listOf(SwipeRow(a, r, listOf(Swipe("Delete", RED) { a.safe { Clock.deleteTimer(a, t.id) }; show() })))))
            val up = { d.text = hms(t.remaining(boot).coerceAtLeast(0)) }; up }
        ups.forEach { it() }
        val start = { ms: Long, label: String, tone: String? -> a.safe { Clock.startTimer(a, ms, label, tone); val k = "$ms"; Clock.put(a, "recent", (listOf(k) + recents().map { "$it" }.filter { it != k }).take(6).joinToString(",")) }; show(); page?.scroll?.smoothScrollTo(0, 0); Unit }
        if (l.isNotEmpty()) p.body.addView(a.header("New Timer"))
        fun unit(max: Int, v: Int, s: String, fn: (Int) -> Unit) = a.line().apply { addView(a.wheel(0, max, v, fn = fn), LinearLayout.LayoutParams(a.dp(56), a.dp(170))); addView(a.text(s, 16f, bold = true)) }
        p.body.addView(a.card(listOf(LinearLayout(a).apply { gravity = Gravity.CENTER; addView(unit(23, pickH, "hr") { pickH = it }); addView(unit(59, pickM, "min") { pickM = it }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = a.dp(12); rightMargin = a.dp(12) }); addView(unit(59, pickS, "sec") { pickS = it }) },
            a.row("Label", value = tLabel, chev = true) { a.alert("Timer Label", input = tLabel, ok = "Save") { tLabel = it.ifEmpty { "Timer" }; show() } },
            a.row("When Timer Ends", value = c.toneName(tTone), chev = true) { c.pickTone(tTone) { tTone = it; show() } })))
        p.body.addView(a.text("Start", 18f, android.graphics.Color.WHITE, true).apply { gravity = Gravity.CENTER; background = a.round(GREEN, 99f); tap { val ms = (pickH * 3600L + pickM * 60 + pickS) * 1000; if (ms > 0) start(ms, tLabel, tTone) } }, LinearLayout.LayoutParams(-1, a.dp(52)).apply { setMargins(a.dp(16), a.dp(4), a.dp(16), a.dp(8)) })
        val rec = recents(); if (rec.isNotEmpty()) { p.body.addView(a.header("Recents")); p.body.addView(a.card(rec.map { ms -> a.row(hms(ms), value = "Start") { start(ms, "Timer", null) } })) }
        val n = l.size; tick = { ups.forEach { it() }; if (Clock.timers(a).size != n) h.post { if (live && tab == 3) show() }; if (n > 0) 250 else 5000 }
    }
    private fun recents(): List<Long> = Clock.prefs(a).getString("recent", "")!!.split(',').mapNotNull { it.toLongOrNull() }
}

class AlarmEdit(val c: ClockActivity, private val old: Alarm?) : Screen(c) {
    private val x = old?.let { Alarm(it.json()) } ?: java.time.LocalTime.now().let { Alarm(0, it.hour, it.minute) }
    private lateinit var page: Page
    override fun build(): View {
        page = Page(a, if (old == null) "Add Alarm" else "Edit Alarm", this, large = false); page.left("Cancel") { a.pop(this) }
        page.right("Save") { a.safe { val y = if (old == null) Alarm(Clock.newId(a), x.h, x.m, x.days, x.label, x.tone, x.snooze, x.vibrate) else x; y.on = true; Clock.save(a, y); Toast.makeText(a, c.inText(y.at), Toast.LENGTH_SHORT).show(); a.pop(this) } }
        page.body.addView(a.timeWheels(x.h, x.m) { h, m -> x.h = h; x.m = m }, LinearLayout.LayoutParams(-1, a.dp(210)))
        val rows = a.col(); page.body.addView(rows); fill(rows); return page
    }
    private fun fill(b: LinearLayout) { b.removeAllViews(); val again = { fill(b) }
        b.addView(a.card(listOf(
            a.row("Repeat", value = Clock.daysText(x.days).ifEmpty { "Never" }.replaceFirstChar { it.uppercase() }, chev = true) { a.push(DaysScreen(a, x, again)) },
            a.row("Label", value = x.label, chev = true) { a.alert("Alarm Label", input = x.label, ok = "Save") { x.label = it.ifEmpty { "Alarm" }; again() } },
            a.row("Sound", value = c.toneName(x.tone), chev = true) { c.pickTone(x.tone) { x.tone = it; again() } },
            a.row("Vibrate", sw = x.vibrate, onSw = { x.vibrate = it }), a.row("Snooze", sw = x.snooze, onSw = { x.snooze = it }))))
        if (old != null) b.addView(a.card(listOf(a.row("Delete Alarm", color = RED) { a.safe { Clock.delete(a, old) }; a.pop(this) })))
    }
}

class DaysScreen(a: Base, private val x: Alarm, private val done: () -> Unit) : Screen(a) {
    override fun build(): View { val p = Page(a, "Repeat", this, "Back", false); fill(p); return p }
    private fun fill(p: Page) { p.body.removeAllViews(); p.body.addView(a.card(Clock.DAYS.mapIndexed { i, d -> a.row("Every $d") { x.days = x.days xor (1 shl i); fill(p); done() }.apply { if (this@DaysScreen.x.days shr i and 1 == 1) addView(a.icon(R.drawable.i_check), LinearLayout.LayoutParams(a.dp(22), a.dp(22))) } })) }
}

/** City names come from Android's own time zone data. */
class CityScreen(a: Base, private val pick: (String, String) -> Unit) : Screen(a) {
    private var q = ""
    private val all: List<Triple<String, String, String>> by lazy {
        val names = TimeZoneNames.getInstance(Locale.getDefault())
        val extra = mapOf("Asia/Kolkata" to "Mumbai,New Delhi,Bengaluru,Chennai,Kochi,Hyderabad", "America/Los_Angeles" to "San Francisco,Seattle,San Diego,Las Vegas", "America/New_York" to "Boston,Washington,Miami,Atlanta", "America/Chicago" to "Houston,Dallas", "Asia/Shanghai" to "Beijing,Shenzhen", "Europe/Zurich" to "Geneva", "Australia/Sydney" to "Canberra", "Asia/Dubai" to "Abu Dhabi", "America/Toronto" to "Ottawa,Montreal", "Asia/Karachi" to "Islamabad", "Europe/London" to "Edinburgh", "America/Sao_Paulo" to "Rio de Janeiro,Brasília", "Asia/Tokyo" to "Osaka")
        TimeZone.getAvailableIDs(TimeZone.SystemTimeZoneType.CANONICAL_LOCATION, null, null).flatMap { id ->
            val country = runCatching { Locale("", TimeZone.getRegion(id)).displayCountry }.getOrDefault(""); val n = names.getExemplarLocationName(id) ?: id.substringAfterLast('/').replace('_', ' ')
            (listOf(n) + extra[id]?.split(',').orEmpty() + if (id == "Asia/Calcutta") extra["Asia/Kolkata"]!!.split(',') else emptyList()).map { Triple(it, country, id) } }.distinctBy { it.first to it.second }.sortedBy { it.first }
    }
    override fun build(): View {
        val p = Page(a, "Choose a City", this, large = false); p.left("Cancel") { a.pop(this) }
        p.head.addView(a.search("Search", q) { q = it; fill(p) }); fill(p); return p
    }
    private fun fill(p: Page) { val k = q.trim().lowercase(); p.body.removeAllViews(); p.scroll.scrollTo(0, 0)
        val l = all.filter { k in it.first.lowercase() || k in it.second.lowercase() }; if (l.isEmpty()) p.body.addView(a.empty("No Results"))
        p.lazy(l.asSequence().map { (n, r, z) -> a.row(n, r) { a.pop(this); pick(n, z) } }) }
}
