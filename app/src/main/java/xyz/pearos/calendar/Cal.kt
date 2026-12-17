package xyz.pearos.calendar

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.*
import java.text.SimpleDateFormat
import java.util.*

object Dt {
    fun cal(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }
    fun day(ms: Long): Long = cal(ms).apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    fun add(ms: Long, d: Int): Long = cal(ms).apply { add(Calendar.DAY_OF_MONTH, d) }.timeInMillis
    fun addMonths(ms: Long, m: Int): Long = cal(ms).apply { set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, m) }.timeInMillis
    fun of(y: Int, m: Int, d: Int): Long = Calendar.getInstance().apply { clear(); set(y, m, d) }.timeInMillis
    fun same(a: Long, b: Long) = day(a) == day(b)
    fun days(a: Long, b: Long) = Math.round((day(b) - day(a)) / 86400000.0).toInt()
    fun fmt(p: String, ms: Long): String = SimpleDateFormat(p, Locale.getDefault()).format(ms)
    fun time(c: Context, ms: Long): String = android.text.format.DateFormat.getTimeFormat(c).format(ms)
    fun utcToLocalDay(ms: Long): Long { val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = ms }; return of(u[Calendar.YEAR], u[Calendar.MONTH], u[Calendar.DAY_OF_MONTH]) }
    fun localToUtcDay(ms: Long): Long { val l = cal(ms); return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(l[Calendar.YEAR], l[Calendar.MONTH], l[Calendar.DAY_OF_MONTH]) }.timeInMillis }
}

class Cl(val id: Long, val name: String, val account: String, val color: Int, var visible: Boolean, val writable: Boolean)

/** One occurrence. begin/end are local; for all-day events end is the (exclusive) local midnight after the last day. */
class Ev(val id: Long, val cal: Long, val title: String, val begin: Long, val end: Long, val allDay: Boolean, val color: Int, val loc: String, val repeats: Boolean)

/** kind: 0 never, 1 day, 2 weekdays, 3 week, 4 two weeks, 5 month, 6 year, 99 other rule (kept as it is). */
class Rep(var kind: Int = 0, var count: Int = 0, var until: Long = 0, var raw: String? = null)

class Full(var id: Long = 0, var cal: Long = 0, var title: String = "", var loc: String = "", var notes: String = "", var start: Long = 0, var end: Long = 0,
           var allDay: Boolean = false, var rep: Rep = Rep(), var alert: Int = -1, var alert0: Int = -1, var rule0: String? = null, var tz: String? = null)

object Cal {
    const val LOCAL_NAME = "On My Phone"
    val repLabels = mapOf(0 to "Never", 1 to "Every Day", 2 to "Every Weekday", 3 to "Every Week", 4 to "Every 2 Weeks", 5 to "Every Month", 6 to "Every Year", 99 to "Custom")

    fun calendars(c: Context): List<Cl> {
        val out = ArrayList<Cl>()
        c.contentResolver.query(Calendars.CONTENT_URI, arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_COLOR, Calendars.VISIBLE, Calendars.CALENDAR_ACCESS_LEVEL), null, null, "${Calendars.ACCOUNT_NAME},${Calendars._ID}")?.use {
            while (it.moveToNext()) out += Cl(it.getLong(0), it.getString(1) ?: "Calendar", it.getString(2) ?: "", it.getInt(3), it.getInt(4) == 1, it.getInt(5) >= Calendars.CAL_ACCESS_CONTRIBUTOR)
        }
        return out
    }

    /** Makes sure a writable calendar exists (the local one when the phone has no account calendar). Returns the calendars. */
    fun ensure(c: Context): List<Cl> {
        var l = calendars(c)
        if (l.none { it.writable }) {
            val u = Calendars.CONTENT_URI.buildUpon().appendQueryParameter(CALLER_IS_SYNCADAPTER, "true").appendQueryParameter(Calendars.ACCOUNT_NAME, LOCAL_NAME).appendQueryParameter(Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE_LOCAL).build()
            c.contentResolver.insert(u, ContentValues().apply {
                put(Calendars.ACCOUNT_NAME, LOCAL_NAME); put(Calendars.ACCOUNT_TYPE, ACCOUNT_TYPE_LOCAL); put(Calendars.NAME, LOCAL_NAME); put(Calendars.CALENDAR_DISPLAY_NAME, LOCAL_NAME)
                put(Calendars.CALENDAR_COLOR, 0xFFFF9500.toInt()); put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER); put(Calendars.OWNER_ACCOUNT, LOCAL_NAME)
                put(Calendars.VISIBLE, 1); put(Calendars.SYNC_EVENTS, 1); put(Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id) })
            l = calendars(c)
        }
        return l
    }

    fun setVisible(c: Context, id: Long, v: Boolean) { c.contentResolver.update(ContentUris.withAppendedId(Calendars.CONTENT_URI, id), ContentValues().apply { put(Calendars.VISIBLE, if (v) 1 else 0) }, null, null) }

    private val P = arrayOf(Instances.EVENT_ID, Instances.CALENDAR_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.EVENT_COLOR, Instances.CALENDAR_COLOR, Instances.EVENT_LOCATION, Instances.RRULE)

    /** Occurrences touching [from, to) in local time, repeats already expanded by the provider. */
    fun instances(c: Context, from: Long, to: Long, query: String? = null): List<Ev> {
        val f = from - 36 * 3600000L; val t = to + 36 * 3600000L
        val u = if (query == null) Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, f); ContentUris.appendId(it, t) }.build()
        else Uri.parse("content://${CalendarContract.AUTHORITY}/instances/search/$f/$t/${Uri.encode(query)}")
        val out = ArrayList<Ev>()
        c.contentResolver.query(u, P, "${Instances.VISIBLE}=1", null, "${Instances.BEGIN},${Instances.END}")?.use {
            while (it.moveToNext()) {
                val ad = it.getInt(5) == 1
                val bg = if (ad) Dt.utcToLocalDay(it.getLong(3)) else it.getLong(3)
                var en = if (ad) Dt.utcToLocalDay(it.getLong(4)) else it.getLong(4)
                if (ad && en <= bg) en = Dt.add(bg, 1)
                if (bg >= to || en <= from && !(en == bg && bg >= from)) continue
                val col = it.getInt(6).takeIf { x -> x != 0 } ?: it.getInt(7)
                out += Ev(it.getLong(0), it.getLong(1), it.getString(2)?.takeIf { s -> s.isNotBlank() } ?: "New Event", bg, en, ad, col or 0xFF000000.toInt(), it.getString(8) ?: "", !it.getString(9).isNullOrEmpty())
            }
        }
        return out
    }

    private fun duration(s: String?): Long {
        val m = Regex("""P(?:(\d+)W)?(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?""").matchEntire(s ?: return 0) ?: return 0
        fun g(i: Int) = m.groupValues[i].toLongOrNull() ?: 0
        return ((g(1) * 7 + g(2)) * 86400 + g(3) * 3600 + g(4) * 60 + g(5)) * 1000
    }

    fun event(c: Context, id: Long): Full? {
        val f = c.contentResolver.query(ContentUris.withAppendedId(Events.CONTENT_URI, id), arrayOf(Events.CALENDAR_ID, Events.TITLE, Events.EVENT_LOCATION, Events.DESCRIPTION, Events.DTSTART, Events.DTEND, Events.DURATION, Events.ALL_DAY, Events.RRULE, Events.EVENT_TIMEZONE), null, null, null)?.use {
            if (!it.moveToFirst()) return null
            val ad = it.getInt(7) == 1; val st = it.getLong(4)
            val en = if (!it.isNull(5) && it.getLong(5) > 0) it.getLong(5) else st + duration(it.getString(6))
            Full(id, it.getLong(0), it.getString(1) ?: "", it.getString(2) ?: "", it.getString(3) ?: "", if (ad) Dt.utcToLocalDay(st) else st,
                if (ad) Dt.utcToLocalDay(en).let { e -> if (e <= Dt.utcToLocalDay(st)) Dt.add(e, 1) else e } else en, ad, parseRule(it.getString(8)), tz = it.getString(9)).also { x -> x.rule0 = it.getString(8) }
        } ?: return null
        c.contentResolver.query(Reminders.CONTENT_URI, arrayOf(Reminders.MINUTES, Reminders.METHOD), "${Reminders.EVENT_ID}=?", arrayOf("$id"), Reminders.MINUTES)?.use { if (it.moveToFirst()) { f.alert = it.getInt(0).let { m -> if (m < 0) 0 else m }; f.alert0 = f.alert } }
        return f
    }

    fun parseRule(r: String?): Rep {
        if (r.isNullOrBlank()) return Rep()
        val m = r.removePrefix("RRULE:").split(';').mapNotNull { it.split('=', limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0] to p[1] } }.toMap()
        val iv = m["INTERVAL"]?.toIntOrNull() ?: 1
        val kind = when (m["FREQ"]) {
            "DAILY" -> if (iv == 1) 1 else 99
            "WEEKLY" -> if (m["BYDAY"] == "MO,TU,WE,TH,FR" && iv == 1) 2 else if (m["BYDAY"]?.contains(',') == true) 99 else if (iv == 1) 3 else if (iv == 2) 4 else 99
            "MONTHLY" -> if (iv == 1 && m["BYDAY"] == null) 5 else 99
            "YEARLY" -> if (iv == 1) 6 else 99
            else -> 99 }
        val until = m["UNTIL"]?.let { u -> try { SimpleDateFormat(if (u.length > 8) "yyyyMMdd'T'HHmmss'Z'" else "yyyyMMdd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(u)!!.time } catch (_: Exception) { 0L } } ?: 0L
        return Rep(kind, m["COUNT"]?.toIntOrNull() ?: 0, until, r)
    }

    fun rule(r: Rep, start: Long, allDay: Boolean): String? {
        if (r.kind == 0) return null
        val wd = arrayOf("SU", "MO", "TU", "WE", "TH", "FR", "SA")[Dt.cal(start)[Calendar.DAY_OF_WEEK] - 1]
        var s = when (r.kind) { 1 -> "FREQ=DAILY"; 2 -> "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"; 3 -> "FREQ=WEEKLY;BYDAY=$wd"; 4 -> "FREQ=WEEKLY;INTERVAL=2;BYDAY=$wd"; 5 -> "FREQ=MONTHLY"; 6 -> "FREQ=YEARLY"; else -> return r.raw }
        if (r.count > 0) s += ";COUNT=${r.count}"
        else if (r.until > 0) s += ";UNTIL=" + if (allDay) Dt.fmt("yyyyMMdd", r.until) else SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Dt.add(Dt.day(r.until), 1) - 1000)
        return s
    }

    /** Insert or update; reminders replaced. Returns the event id. */
    fun save(c: Context, f: Full): Long {
        val rr = if (f.rep.kind == 99 && f.rep.raw == f.rule0) f.rule0 else rule(f.rep, f.start, f.allDay)
        val v = ContentValues().apply {
            put(Events.CALENDAR_ID, f.cal); put(Events.TITLE, f.title.trim()); put(Events.EVENT_LOCATION, f.loc.trim()); put(Events.DESCRIPTION, f.notes); put(Events.ALL_DAY, if (f.allDay) 1 else 0)
            val st = if (f.allDay) Dt.localToUtcDay(f.start) else f.start; val en = if (f.allDay) Dt.localToUtcDay(maxOf(f.end, Dt.add(f.start, 1))) else maxOf(f.end, f.start)
            put(Events.DTSTART, st); put(Events.EVENT_TIMEZONE, if (f.allDay) "UTC" else f.tz?.takeIf { f.id != 0L && it != "UTC" } ?: TimeZone.getDefault().id)
            if (rr == null) { put(Events.DTEND, en); putNull(Events.DURATION); putNull(Events.RRULE) }
            else { putNull(Events.DTEND); put(Events.RRULE, rr); put(Events.DURATION, if (f.allDay) "P${maxOf(1, (en - st) / 86400000L)}D" else "P${maxOf(0, (en - st) / 1000)}S") }
        }
        val id = if (f.id == 0L) ContentUris.parseId(c.contentResolver.insert(Events.CONTENT_URI, v)!!) else { c.contentResolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, f.id), v, null, null); f.id }
        if (f.alert != f.alert0 || f.id == 0L) {
            c.contentResolver.delete(Reminders.CONTENT_URI, "${Reminders.EVENT_ID}=?", arrayOf("$id"))
            if (f.alert >= 0) c.contentResolver.insert(Reminders.CONTENT_URI, ContentValues().apply { put(Reminders.EVENT_ID, id); put(Reminders.MINUTES, f.alert); put(Reminders.METHOD, Reminders.METHOD_ALERT) })
        }
        Alerts.reschedule(c)
        return id
    }

    fun deleteAll(c: Context, id: Long) { c.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, id), null, null); Alerts.reschedule(c) }

    /** Hides one occurrence of a repeating event (exception row, as the system Calendar does). */
    fun deleteOne(c: Context, id: Long, begin: Long, allDay: Boolean) {
        c.contentResolver.insert(ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, id), ContentValues().apply {
            put(Events.ORIGINAL_INSTANCE_TIME, if (allDay) Dt.localToUtcDay(begin) else begin); put(Events.STATUS, Events.STATUS_CANCELED) })
        Alerts.reschedule(c)
    }

    /** Ends the series just before this occurrence. */
    fun deleteFuture(c: Context, f: Full, begin: Long) {
        if (begin <= f.start) return deleteAll(c, f.id)
        val r = f.rule0!!.removePrefix("RRULE:").split(';').filter { !it.startsWith("UNTIL=") && !it.startsWith("COUNT=") }.toMutableList()
        r += "UNTIL=" + if (f.allDay) Dt.fmt("yyyyMMdd", Dt.add(begin, -1)) else SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(begin - 1000)
        c.contentResolver.update(ContentUris.withAppendedId(Events.CONTENT_URI, f.id), ContentValues().apply { put(Events.RRULE, r.joinToString(";")) }, null, null)
        Alerts.reschedule(c)
    }
}
