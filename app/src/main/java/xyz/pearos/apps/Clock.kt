package xyz.pearos.apps

import android.app.*
import android.content.*
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Date

/** days: bit 0 = Monday … bit 6 = Sunday. tone: null = default, "" = silent. at = next ring (epoch ms). */
class Alarm(val id: Int, var h: Int, var m: Int, var days: Int = 0, var label: String = "Alarm", var tone: String? = null, var snooze: Boolean = true, var vibrate: Boolean = true, var on: Boolean = true, var at: Long = 0, var snoozed: Boolean = false) {
    fun json() = JSONObject().put("id", id).put("h", h).put("m", m).put("days", days).put("label", label).putOpt("tone", tone).put("snooze", snooze).put("vib", vibrate).put("on", on).put("at", at).put("snoozed", snoozed)
    constructor(j: JSONObject) : this(j.getInt("id"), j.getInt("h"), j.getInt("m"), j.getInt("days"), j.getString("label"), if (j.has("tone")) j.getString("tone") else null, j.getBoolean("snooze"), j.optBoolean("vib", true), j.getBoolean("on"), j.getLong("at"), j.optBoolean("snoozed"))
}

/** Running timers keep both clocks: elapsed time is exact, wall time survives a reboot. */
class CountDown(val id: Int, val total: Long, var label: String, var tone: String?, var running: Boolean, var left: Long, var endEl: Long = 0, var endWall: Long = 0, var boot: Int = 0) {
    fun json() = JSONObject().put("id", id).put("total", total).put("label", label).putOpt("tone", tone).put("run", running).put("left", left).put("el", endEl).put("wall", endWall).put("boot", boot)
    constructor(j: JSONObject) : this(j.getInt("id"), j.getLong("total"), j.getString("label"), if (j.has("tone")) j.getString("tone") else null, j.getBoolean("run"), j.getLong("left"), j.getLong("el"), j.getLong("wall"), j.getInt("boot"))
    fun remaining(boot: Int) = if (!running) left else if (boot == this.boot) endEl - SystemClock.elapsedRealtime() else endWall - System.currentTimeMillis()
}

/** Clock data (device-protected, so alarms work before the first unlock) and scheduling. Main thread only. */
object Clock {
    const val RING = "xyz.pearos.apps.RING"; const val CH_RING = "ring"; const val CH_INFO = "clock"
    fun prefs(c: Context): SharedPreferences = c.createDeviceProtectedStorageContext().getSharedPreferences("clock", Context.MODE_PRIVATE)
    fun put(c: Context, k: String, v: String) { if (!prefs(c).edit().putString(k, v).commit()) throw java.io.IOException("Could not save to storage.") }
    private fun <T> list(c: Context, k: String, f: (JSONObject) -> T): MutableList<T> = JSONArray(prefs(c).getString(k, "[]")).let { j -> MutableList(j.length()) { f(j.getJSONObject(it)) } }
    fun alarms(c: Context) = list(c, "alarms", ::Alarm).apply { sortBy { it.h * 60 + it.m } }
    fun timers(c: Context) = list(c, "timers", ::CountDown)
    private fun saveAlarms(c: Context, l: List<Alarm>) = put(c, "alarms", JSONArray(l.map { it.json() }).toString())
    private fun saveTimers(c: Context, l: List<CountDown>) = put(c, "timers", JSONArray(l.map { it.json() }).toString())
    fun newId(c: Context): Int { val n = prefs(c).getInt("id", 1); prefs(c).edit().putInt("id", n + 1).commit(); return n }
    fun boot(c: Context) = Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, 0)

    fun next(h: Int, m: Int, days: Int, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        for (i in 0L..8L) { val d = today.plusDays(i); if (days != 0 && days shr (d.dayOfWeek.value - 1) and 1 == 0) continue
            val t = d.atTime(LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli(); if (t > now) return t }
        throw IllegalStateException("no next time")
    }

    private fun am(c: Context) = c.getSystemService(AlarmManager::class.java)
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)
    private fun fire(c: Context, kind: String, id: Int) = PendingIntent.getBroadcast(c, 0, Intent(c, AlarmReceiver::class.java).setAction(RING).setData(Uri.parse("pear:$kind/$id")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun show(c: Context, tab: Int): PendingIntent = PendingIntent.getActivity(c, tab, Intent(c, ClockActivity::class.java).setAction("tab$tab").putExtra("tab", tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun set(c: Context, x: Alarm) { if (x.on) am(c).setAlarmClock(AlarmManager.AlarmClockInfo(x.at, show(c, 1)), fire(c, "alarm", x.id)) else am(c).cancel(fire(c, "alarm", x.id)) }
    /** Saves and (re)schedules one alarm. */
    fun save(c: Context, x: Alarm) {
        x.snoozed = false; if (x.on) x.at = next(x.h, x.m, x.days, System.currentTimeMillis())
        saveAlarms(c, alarms(c).filter { it.id != x.id } + x); set(c, x); info(c, x)
    }
    fun delete(c: Context, x: Alarm) { saveAlarms(c, alarms(c).filter { it.id != x.id }); x.on = false; set(c, x); info(c, x) }
    fun snooze(c: Context, id: Int) { val l = alarms(c); val x = l.find { it.id == id } ?: return; x.on = true; x.snoozed = true; x.at = System.currentTimeMillis() + 9 * 60_000; saveAlarms(c, l); set(c, x); info(c, x) }
    private fun info(c: Context, x: Alarm) { if (x.snoozed) nm(c).notify("snooze", x.id, note(c, "Snoozed until ${time(c, x.at)}", x.label, R.drawable.i_snooze, 1).build()) else nm(c).cancel("snooze", x.id) }

    private fun set(c: Context, t: CountDown) {
        if (t.running) { am(c).setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, t.endEl, fire(c, "timer", t.id))
            nm(c).notify("timer", t.id, note(c, t.label, "Timer", R.drawable.i_timer, 3).setUsesChronometer(true).setChronometerCountDown(true).setShowWhen(true).setWhen(System.currentTimeMillis() + t.endEl - SystemClock.elapsedRealtime()).setOngoing(true).build())
        } else { am(c).cancel(fire(c, "timer", t.id)); nm(c).cancel("timer", t.id) }
    }
    private fun run(c: Context, t: CountDown, left: Long) { t.running = true; t.left = left; t.endEl = SystemClock.elapsedRealtime() + left; t.endWall = System.currentTimeMillis() + left; t.boot = boot(c) }
    fun startTimer(c: Context, ms: Long, label: String, tone: String?) { val t = CountDown(newId(c), ms, label, tone, false, ms); run(c, t, ms); saveTimers(c, timers(c) + t); set(c, t) }
    fun toggle(c: Context, id: Int) { val l = timers(c); val t = l.find { it.id == id } ?: return; val r = t.remaining(boot(c)).coerceAtLeast(1); if (t.running) { t.running = false; t.left = r } else run(c, t, r); saveTimers(c, l); set(c, t) }
    fun deleteTimer(c: Context, id: Int) { val l = timers(c); val t = l.find { it.id == id } ?: return; saveTimers(c, l - t); t.running = false; set(c, t) }

    /** An alarm or timer went off: updates the store and returns what to ring, or null if it is stale. */
    fun fired(c: Context, kind: String, id: Int): Ring? {
        if (kind == "timer") { val t = timers(c).find { it.id == id } ?: return null; if (!t.running) return null; deleteTimer(c, id); return Ring(kind, id, t.label, t.tone, false, true) }
        val l = alarms(c); val x = l.find { it.id == id } ?: return null; val now = System.currentTimeMillis()
        if (!x.on || x.at > now + 1000) return null
        roll(x, now); saveAlarms(c, l); set(c, x); info(c, x)
        return Ring(kind, id, x.label, x.tone, x.snooze, x.vibrate)
    }
    private fun roll(x: Alarm, now: Long) { x.snoozed = false; if (x.days == 0) x.on = false else x.at = next(x.h, x.m, x.days, now) }

    /** After a reboot, update, clock or time zone change. */
    fun resync(c: Context, timeChanged: Boolean) {
        channels(c); val now = System.currentTimeMillis(); val l = alarms(c)
        for (x in l) if (x.on) {
            val late = now - x.at
            if (late in 0..120_000) { /* due right now: keep it, AlarmManager fires at once */ }
            else if (late > 0 && !timeChanged) { missed(c, x.label, x.at); roll(x, now) }
            else if (timeChanged && !x.snoozed) x.at = next(x.h, x.m, x.days, now)
            else if (timeChanged && late > 0) x.at = now
        }
        saveAlarms(c, l); l.forEach { set(c, it) }
        val b = boot(c); val ts = timers(c); for (t in ts) if (t.running) run(c, t, t.remaining(b).coerceAtLeast(0)); saveTimers(c, ts); ts.forEach { if (it.running) set(c, it) }
    }
    fun missed(c: Context, label: String, at: Long) { channels(c); nm(c).notify("missed", at.hashCode(), note(c, "Missed Alarm", "$label, ${time(c, at)}", R.drawable.i_alarm, 1).setAutoCancel(true).build()) }

    fun channels(c: Context) {
        nm(c).createNotificationChannel(NotificationChannel(CH_RING, "Ringing alarms and timers", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false); lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        nm(c).createNotificationChannel(NotificationChannel(CH_INFO, "Timers, snoozed and missed alarms", NotificationManager.IMPORTANCE_LOW))
    }
    private fun note(c: Context, title: String, text: String, icon: Int, tab: Int): Notification.Builder { channels(c); return Notification.Builder(c, CH_INFO).setSmallIcon(icon).setColor(ORANGE).setContentTitle(title).setContentText(text).setContentIntent(show(c, tab)).setShowWhen(false) }
    fun time(c: Context, t: Long): String = DateFormat.getTimeFormat(c).format(Date(t))
    fun daysText(d: Int) = when (d) { 0 -> ""; 127 -> "every day"; 31 -> "every weekday"; 96 -> "every weekend"; else -> DAYS.filterIndexed { i, _ -> d shr i and 1 == 1 }.joinToString(" ") { it.take(3) } }
    val DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
}

class Ring(val kind: String, val id: Int, val label: String, val tone: String?, val snooze: Boolean, val vibrate: Boolean)

/** Alarm fired, or the notification buttons. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val (kind, id) = i.data?.schemeSpecificPart?.split('/') ?: return
        RingService.ring(c.applicationContext, Clock.fired(c, kind, id.toInt()) ?: return)
    }
}

/** Reboot, update, clock or zone change. Runs before the first unlock too (clock only). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val t = i.action == Intent.ACTION_TIME_CHANGED || i.action == Intent.ACTION_TIMEZONE_CHANGED
        if (i.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED) && !t) return
        runCatching { Clock.resync(c, t) }.onFailure { android.util.Log.e("PearApps", "clock resync", it) }
        if (c.getSystemService(android.os.UserManager::class.java).isUserUnlocked) runCatching { Reminders.resync(c) }.onFailure { android.util.Log.e("PearApps", "reminders resync", it) }
    }
}
