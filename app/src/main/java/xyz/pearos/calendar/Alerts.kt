package xyz.pearos.calendar

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.provider.CalendarContract.Reminders
import android.net.Uri

/** Own alerts: the next due reminder is set with AlarmManager; the provider's EVENT_REMINDER broadcast is not used, so nothing shows twice. */
object Alerts {
    private const val CH = "events"
    private class Due(val key: String, val at: Long, val ev: Ev)

    private fun prefs(c: Context) = c.getSharedPreferences("alerts", Context.MODE_PRIVATE)

    private fun due(c: Context, from: Long, to: Long): List<Due> {
        if (c.checkSelfPermission(android.Manifest.permission.READ_CALENDAR) != android.content.pm.PackageManager.PERMISSION_GRANTED) return emptyList()
        val mins = HashMap<Long, MutableList<Int>>()
        c.contentResolver.query(Reminders.CONTENT_URI, arrayOf(Reminders.EVENT_ID, Reminders.MINUTES), "${Reminders.METHOD}!=?", arrayOf("${Reminders.METHOD_EMAIL}"), null)?.use {
            while (it.moveToNext()) mins.getOrPut(it.getLong(0)) { ArrayList() } += maxOf(0, it.getInt(1)) }
        if (mins.isEmpty()) return emptyList()
        val out = ArrayList<Due>()
        for (e in Cal.instances(c, from, to + 8 * 86400000L)) for (m in mins[e.id].orEmpty().distinct()) {
            val at = e.begin - m * 60000L; if (at in from..to) out += Due("${e.id}:${e.begin}:$m", at, e) }
        return out.sortedBy { it.at }
    }

    fun reschedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java); val pi = pending(c)
        am.cancel(pi)
        val now = System.currentTimeMillis(); val done = prefs(c).getStringSet("fired", emptySet())!!
        val next = try { due(c, now - 6 * 3600000L, now + 8 * 86400000L).firstOrNull { it.key !in done } } catch (_: Exception) { null } ?: return
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(next.at, now + 1000), pi)
    }

    private fun pending(c: Context) = PendingIntent.getBroadcast(c, 1, Intent(c, AlertReceiver::class.java).setAction("xyz.pearos.calendar.ALERT"), PendingIntent.FLAG_UPDATE_CURRENT)

    fun fire(c: Context) {
        val now = System.currentTimeMillis(); val p = prefs(c); val done = HashSet(p.getStringSet("fired", emptySet())!!)
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "Event alerts", NotificationManager.IMPORTANCE_HIGH))
        for (d in try { due(c, now - 6 * 3600000L, now + 2000) } catch (_: Exception) { emptyList() }) {
            if (!done.add(d.key)) continue
            val e = d.ev
            val whenText = if (e.allDay) "All day" else Dt.time(c, e.begin) + if (e.end > e.begin) " – " + Dt.time(c, e.end) else ""
            val open = PendingIntent.getActivity(c, d.key.hashCode(), Intent(c, ApiActivity::class.java).setAction(Intent.ACTION_VIEW).setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(d.key.hashCode(), android.app.Notification.Builder(c, CH).setSmallIcon(R.drawable.i_event).setContentTitle(e.title).setContentText(whenText + if (e.loc.isNotBlank()) " · ${e.loc}" else "")
                .setCategory(android.app.Notification.CATEGORY_EVENT).setWhen(e.begin).setShowWhen(true).setAutoCancel(true).setContentIntent(open).build())
        }
        p.edit().putStringSet("fired", done.toList().takeLast(300).toSet()).apply()
        reschedule(c)
    }
}

/** Alarm, boot, clock/time-zone change, app update. */
class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == "xyz.pearos.calendar.ALERT") Alerts.fire(c) else Alerts.reschedule(c) }
}
