package xyz.pearos.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import java.util.concurrent.Executors
import kotlin.math.abs

open class MainActivity : Base() {
    val io = Executors.newSingleThreadExecutor()
    var external = false
    var cals: List<Cl> = emptyList()
    var focus = System.currentTimeMillis()
    private var asked = 0
    override fun accent(night: Boolean) = if (night) 0xFFFF453A.toInt() else 0xFFFF3B30.toInt()

    fun has() = checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED && checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
    fun ask() {
        if (asked++ > 0) { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))); return }
        requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR), 1)
    }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { if (has()) prepare { stack.lastOrNull()?.shown() } }

    /** Reads calendars (creates the local one if the phone has none), then runs [then] on the main thread. */
    fun prepare(then: () -> Unit) = io.execute {
        if (has()) try { cals = Cal.ensure(this); Alerts.reschedule(this) } catch (e: Exception) { android.util.Log.e("PearCalendar", "prepare", e) }
        runOnUiThread(then)
    }

    override fun home(): Screen = YearScreen(this, Dt.cal(focus)[java.util.Calendar.YEAR])

    override fun onCreate(s: Bundle?) {
        if (!has()) ask()
        super.onCreate(s)
        if (s == null) prepare { route(intent) }
    }

    private fun route(i: Intent) {
        val u = i.data; val seg = u?.pathSegments.orEmpty()
        when (i.action) {
            Intent.ACTION_VIEW -> when {
                seg.firstOrNull() == "time" -> { focus = seg.getOrNull(1)?.toLongOrNull() ?: focus; external = true; push(DayScreen(this, focus, "Back"), false) }
                u != null && seg.firstOrNull() == "events" -> { external = true; push(EventScreen(this, ContentUris.parseId(u), i.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0)), false) }
                else -> pushMonth(false)
            }
            Intent.ACTION_EDIT -> if (u != null && seg.firstOrNull() == "events") { external = true; val id = ContentUris.parseId(u)
                io.execute { val f = Cal.event(this, id); runOnUiThread { if (f != null) push(EditScreen(this, f), false) else finish() } } }
            Intent.ACTION_INSERT -> { external = true; push(EditScreen(this, fromExtras(i)), false) }
            else -> pushMonth(false)
        }
    }

    fun pushMonth(anim: Boolean) { push(MonthScreen(this, focus, "${Dt.cal(focus)[java.util.Calendar.YEAR]}"), anim) }

    fun fromExtras(i: Intent): Full {
        val x = i.extras ?: Bundle(); val now = System.currentTimeMillis()
        val ad = x.getBoolean(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
        val st = x.getLong(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0L).takeIf { it > 0 } ?: (Dt.day(now) + (java.util.Calendar.getInstance()[java.util.Calendar.HOUR_OF_DAY] + 1) * 3600000L)
        val en = x.getLong(CalendarContract.EXTRA_EVENT_END_TIME, 0L).takeIf { it > st } ?: (st + 3600000L)
        val f = Full(0, defaultCal(), x.getString(Events.TITLE).orEmpty(), x.getString(Events.EVENT_LOCATION).orEmpty(), x.getString(Events.DESCRIPTION).orEmpty(), if (ad) Dt.day(st) else st, if (ad) Dt.add(Dt.day(en), 1).let { e -> if (e <= Dt.day(st)) Dt.add(Dt.day(st), 1) else e } else en, ad)
        x.getString(Events.RRULE)?.let { f.rep = Cal.parseRule(it) }
        return f
    }

    fun defaultCal(): Long { val last = getSharedPreferences("ui", MODE_PRIVATE).getLong("cal", 0); return cals.firstOrNull { it.id == last && it.writable }?.id ?: cals.firstOrNull { it.writable && it.visible }?.id ?: cals.firstOrNull { it.writable }?.id ?: 0 }
    fun rememberCal(id: Long) = getSharedPreferences("ui", MODE_PRIVATE).edit().putLong("cal", id).apply()

    fun openEvent(e: Ev) = push(EventScreen(this, e.id, e.begin))
    fun newEvent(day: Long) {
        val h = java.util.Calendar.getInstance()[java.util.Calendar.HOUR_OF_DAY]
        val st = if (Dt.same(day, System.currentTimeMillis())) Dt.day(day) + (h + 1) * 3600000L else Dt.day(day) + 9 * 3600000L
        push(EditScreen(this, Full(0, defaultCal(), start = st, end = st + 3600000L)), true, true)
    }
}

/** For other apps: VIEW, EDIT and INSERT of events. Stays in the caller's task. */
class ApiActivity : MainActivity()

/** Horizontal swipe changes the page (month, year, day). */
class Swiper(private val a: Base, private val fn: (Int) -> Unit) : FrameLayout(a) {
    private val slop = ViewConfiguration.get(a).scaledTouchSlop; private var x0 = 0f; private var y0 = 0f
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y }
            MotionEvent.ACTION_MOVE -> if (abs(e.x - x0) > slop * 2 && abs(e.x - x0) > 1.8f * abs(e.y - y0)) return true }
        return false
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) { val dx = e.x - x0; if (abs(dx) > a.dp(70)) fn(if (dx < 0) 1 else -1) }
        return true
    }
}
