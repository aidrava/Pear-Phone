package xyz.pearos.apps

import android.app.*
import android.content.*
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class RList(val id: Long, val name: String, val color: Int, val open: Int)
/** due = epoch ms, 0 = none; all-day reminders are due at 9:00. repeat: index in Reminders.REPEAT. */
class Todo(var id: Long = 0, var list: Long = 1, var title: String = "", var notes: String = "", var due: Long = 0, var allDay: Boolean = false, var flag: Boolean = false, var done: Long = 0, var repeat: Int = 0)

object Reminders {
    val REPEAT = listOf("Never", "Daily", "Weekly", "Monthly", "Yearly")
    private const val CH = "reminders"
    private class Db(c: Context) : SQLiteOpenHelper(c, "reminders.db", null, 1) {
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL("CREATE TABLE lists(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, color INTEGER NOT NULL)")
            d.execSQL("CREATE TABLE todos(id INTEGER PRIMARY KEY AUTOINCREMENT, list INTEGER NOT NULL, title TEXT NOT NULL, notes TEXT NOT NULL, due INTEGER NOT NULL, allday INTEGER NOT NULL, flag INTEGER NOT NULL, done INTEGER NOT NULL, repeat INTEGER NOT NULL, told INTEGER NOT NULL DEFAULT 0)")
            d.execSQL("INSERT INTO lists(id,name,color) VALUES(1,'Reminders',?)", arrayOf(BLUE))
        }
        override fun onUpgrade(d: SQLiteDatabase, o: Int, n: Int) {}
    }
    private var db: Db? = null
    private fun w(c: Context): SQLiteDatabase = (db ?: Db(c.applicationContext).also { db = it }).writableDatabase
    private fun <T> q(c: Context, sql: String, vararg a: Any, f: (Cursor) -> T): List<T> = w(c).rawQuery(sql, a.map { "$it" }.toTypedArray()).use { r -> ArrayList<T>().apply { while (r.moveToNext()) add(f(r)) } }

    fun lists(c: Context) = q(c, "SELECT l.id,name,color,(SELECT count(*) FROM todos t WHERE t.list=l.id AND done=0) FROM lists l ORDER BY l.id") { RList(it.getLong(0), it.getString(1), it.getInt(2), it.getInt(3)) }
    fun saveList(c: Context, id: Long, name: String, color: Int) { val v = ContentValues().apply { put("name", name); put("color", color) }; if (id == 0L) w(c).insertOrThrow("lists", null, v) else w(c).update("lists", v, "id=?", arrayOf("$id")) }
    fun deleteList(c: Context, id: Long) { val ids = q(c, "SELECT id FROM todos WHERE list=?", id) { it.getLong(0) }; val d = w(c); d.beginTransaction(); try { d.delete("todos", "list=?", arrayOf("$id")); d.delete("lists", "id=?", arrayOf("$id")); d.setTransactionSuccessful() } finally { d.endTransaction() }; ids.forEach { cancel(c, it) } }

    private const val COLS = "SELECT id,list,title,notes,due,allday,flag,done,repeat FROM todos WHERE "
    private fun todo(r: Cursor) = Todo(r.getLong(0), r.getLong(1), r.getString(2), r.getString(3), r.getLong(4), r.getInt(5) == 1, r.getInt(6) == 1, r.getLong(7), r.getInt(8))
    private fun endOfToday() = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    /** key: today, scheduled, all, flagged, done, find:<text> or a list id */
    private fun where(key: String): Pair<String, Array<Any>> = when {
        key == "today" -> "done=0 AND due>0 AND due<?" to arrayOf(endOfToday()); key == "scheduled" -> "done=0 AND due>0" to arrayOf(); key == "all" -> "done=0" to arrayOf(); key == "flagged" -> "done=0 AND flag=1" to arrayOf(); key == "done" -> "done>0" to arrayOf()
        key.startsWith("find:") -> ("%" + key.drop(5).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%").let { "(title LIKE ? ESCAPE '\\' OR notes LIKE ? ESCAPE '\\')" to arrayOf(it, it) }
        else -> "done=0 AND list=?" to arrayOf(key) }
    fun count(c: Context, key: String) = where(key).let { (s, a) -> q(c, "SELECT count(*) FROM todos WHERE $s", *a) { it.getInt(0) }[0] }
    fun todos(c: Context, key: String) = where(key).let { (s, a) -> q(c, COLS + s + if (key == "done") " ORDER BY done DESC" else if (key == "today" || key == "scheduled") " ORDER BY due,id" else " ORDER BY done>0,id", *a, f = ::todo) }
    fun get(c: Context, id: Long) = q(c, COLS + "id=?", id, f = ::todo).firstOrNull()

    fun save(c: Context, t: Todo) {
        val v = ContentValues().apply { put("list", t.list); put("title", t.title); put("notes", t.notes); put("due", t.due); put("allday", if (t.allDay) 1 else 0); put("flag", if (t.flag) 1 else 0); put("done", t.done); put("repeat", t.repeat); put("told", if (t.due in 1..System.currentTimeMillis()) 1 else 0) }
        if (t.id == 0L) t.id = w(c).insertOrThrow("todos", null, v) else w(c).update("todos", v, "id=?", arrayOf("${t.id}"))
        cancel(c, t.id); if (t.done == 0L && t.due > System.currentTimeMillis()) schedule(c, t.id, t.due)
    }
    fun delete(c: Context, id: Long) { w(c).delete("todos", "id=?", arrayOf("$id")); cancel(c, id) }
    /** Completing a repeating reminder moves it to its next date. */
    fun complete(c: Context, t: Todo, on: Boolean) { if (on && t.repeat > 0 && t.due > 0) t.due = nextDue(t.due, t.repeat, System.currentTimeMillis()) else t.done = if (on) System.currentTimeMillis() else 0; save(c, t) }
    fun nextDue(due: Long, repeat: Int, now: Long, z: ZoneId = ZoneId.systemDefault()): Long {
        val d = Instant.ofEpochMilli(due).atZone(z); var n = 1L
        while (true) { val x = when (repeat) { 1 -> d.plusDays(n); 2 -> d.plusWeeks(n); 3 -> d.plusMonths(n); else -> d.plusYears(n) }.toInstant().toEpochMilli(); if (x > now) return x; n++ }
    }
    fun dueText(c: Context, t: Todo): String { if (t.due == 0L) return ""; val z = Instant.ofEpochMilli(t.due).atZone(ZoneId.systemDefault()); val d = z.toLocalDate().toEpochDay() - LocalDate.now().toEpochDay()
        val day = when (d) { 0L -> "Today"; 1L -> "Tomorrow"; -1L -> "Yesterday"; else -> android.text.format.DateUtils.formatDateTime(c, t.due, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_ALL or android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY) }
        return day + (if (t.allDay) "" else ", " + Clock.time(c, t.due)) + if (t.repeat > 0) ", ${REPEAT[t.repeat]}" else "" }
    fun late(t: Todo) = t.done == 0L && t.due > 0 && if (t.allDay) t.due < LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() else t.due < System.currentTimeMillis()
    fun at(d: LocalDate, t: LocalTime): Long = d.atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    // ---- notifications ----
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)
    private fun pi(c: Context, act: String, id: Long) = PendingIntent.getBroadcast(c, 0, Intent(c, ReminderReceiver::class.java).setAction(act).setData(Uri.parse("pear:todo/$id")), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun schedule(c: Context, id: Long, at: Long) = c.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, "due", id))
    private fun cancel(c: Context, id: Long) { c.getSystemService(AlarmManager::class.java).cancel(pi(c, "due", id)); nm(c).cancel("todo", id.toInt()); snoozes(c).edit().remove("$id").apply() }
    fun snooze(c: Context, id: Long) { nm(c).cancel("todo", id.toInt()); w(c).execSQL("UPDATE todos SET told=0 WHERE id=$id"); snoozes(c).edit().putLong("$id", System.currentTimeMillis() + 3_600_000).commit(); schedule(c, id, System.currentTimeMillis() + 3_600_000) }
    private fun snoozes(c: Context) = c.getSharedPreferences("snooze", Context.MODE_PRIVATE)
    fun tell(c: Context, id: Long) {
        val t = get(c, id) ?: return; if (t.done > 0 || t.due == 0L) return
        nm(c).createNotificationChannel(NotificationChannel(CH, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 0, Intent(c, RemindersActivity::class.java).setData(Uri.parse("pear:todo/$id")).putExtra("id", id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        nm(c).notify("todo", id.toInt(), Notification.Builder(c, CH).setSmallIcon(R.drawable.i_list).setColor(BLUE).setContentTitle(t.title).setContentText(t.notes.ifEmpty { dueText(c, t) }).setCategory(Notification.CATEGORY_REMINDER).setAutoCancel(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Mark as Completed", pi(c, "done", id)).build()).addAction(Notification.Action.Builder(null, "Remind in 1 Hour", pi(c, "later", id)).build()).build())
        w(c).execSQL("UPDATE todos SET told=1 WHERE id=$id"); snoozes(c).edit().remove("$id").commit()
    }
    /** After a reboot or update: schedule what is ahead, show what came due while the phone was off. */
    fun resync(c: Context) { val now = System.currentTimeMillis()
        q(c, "SELECT id,due FROM todos WHERE done=0 AND due>0 AND told=0") { it.getLong(0) to it.getLong(1) }.forEach { (id, due) -> val at = maxOf(due, snoozes(c).getLong("$id", 0)); if (at > now) schedule(c, id, at) else tell(c, id) } }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { val id = i.data?.schemeSpecificPart?.substringAfter('/')?.toLongOrNull() ?: return
        when (i.action) { "due" -> Reminders.tell(c, id); "later" -> Reminders.snooze(c, id); "done" -> Reminders.get(c, id)?.let { if (it.done == 0L) Reminders.complete(c, it, true) } } }
}
