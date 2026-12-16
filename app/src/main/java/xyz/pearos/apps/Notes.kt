package xyz.pearos.apps

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Note text is plain: lines starting with "☐ ", "☑ " or "• " are list items. styles = "start,end,mask;…" */
class NoteHead(val id: Long, val folder: Long, val head: String, val updated: Long, val pinned: Boolean)
class Folder(val id: Long, val name: String, val n: Int)

object Notes {
    const val ALL = -1L; const val TRASH = -2L; const val MAIN = 1L
    private class Db(c: Context) : SQLiteOpenHelper(c, "notes.db", null, 1) {
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL("CREATE TABLE folders(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)")
            d.execSQL("CREATE TABLE notes(id INTEGER PRIMARY KEY AUTOINCREMENT, folder INTEGER NOT NULL, body TEXT NOT NULL, styles TEXT NOT NULL, pinned INTEGER NOT NULL DEFAULT 0, updated INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0)")
            d.execSQL("INSERT INTO folders(id,name) VALUES(1,'Notes')")
        }
        override fun onUpgrade(d: SQLiteDatabase, o: Int, n: Int) {}
    }
    private var db: Db? = null
    private fun w(c: Context): SQLiteDatabase = (db ?: Db(c.applicationContext).also { db = it }).writableDatabase
    private fun <T> q(c: Context, sql: String, vararg a: String, f: (Cursor) -> T): List<T> = w(c).rawQuery(sql, a).use { r -> ArrayList<T>().apply { while (r.moveToNext()) add(f(r)) } }

    fun folders(c: Context) = q(c, "SELECT id,name,(SELECT count(*) FROM notes n WHERE n.folder=f.id AND deleted=0) FROM folders f ORDER BY id") { Folder(it.getLong(0), it.getString(1), it.getInt(2)) }
    fun count(c: Context, trash: Boolean) = DatabaseUtils.longForQuery(w(c), "SELECT count(*) FROM notes WHERE deleted" + if (trash) ">0" else "=0", null)
    fun saveFolder(c: Context, id: Long, name: String) { val v = ContentValues().apply { put("name", name) }; if (id == 0L) w(c).insertOrThrow("folders", null, v) else w(c).update("folders", v, "id=?", arrayOf("$id")) }
    /** Its notes go to Recently Deleted. */
    fun deleteFolder(c: Context, id: Long) { val d = w(c); d.beginTransaction(); try { d.execSQL("UPDATE notes SET deleted=${System.currentTimeMillis()} WHERE folder=$id AND deleted=0"); d.execSQL("UPDATE notes SET folder=$MAIN WHERE folder=$id"); d.delete("folders", "id=?", arrayOf("$id")); d.setTransactionSuccessful() } finally { d.endTransaction() } }

    /** Only the first 300 characters are loaded for the list. */
    fun list(c: Context, folder: Long, find: String): List<NoteHead> {
        val a = ArrayList<String>(); val w = StringBuilder(if (folder == TRASH) "deleted>0" else "deleted=0"); if (folder > 0) w.append(" AND folder=$folder")
        if (find.isNotBlank()) for (x in find.trim().split(' ').filter { it.isNotEmpty() }) { w.append(" AND body LIKE ? ESCAPE '\\'"); a += "%" + x.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%" }
        return q(c, "SELECT id,folder,substr(body,1,300),updated,pinned FROM notes WHERE $w ORDER BY pinned DESC, updated DESC", *a.toTypedArray()) { NoteHead(it.getLong(0), it.getLong(1), it.getString(2), it.getLong(3), it.getInt(4) == 1) }
    }
    /** stringForQuery has no 2 MB CursorWindow limit, so huge notes open. */
    fun body(c: Context, id: Long): String = DatabaseUtils.stringForQuery(w(c), "SELECT body FROM notes WHERE id=$id", null)
    fun styles(c: Context, id: Long): String = DatabaseUtils.stringForQuery(w(c), "SELECT styles FROM notes WHERE id=$id", null)
    fun save(c: Context, id: Long, folder: Long, body: String, styles: String): Long {
        val v = ContentValues().apply { put("body", body); put("styles", styles); put("updated", System.currentTimeMillis()) }
        if (id == 0L) { v.put("folder", folder); return w(c).insertOrThrow("notes", null, v) }
        if (w(c).update("notes", v, "id=?", arrayOf("$id")) == 0) throw IllegalStateException("This note no longer exists."); return id
    }
    private fun set(c: Context, id: Long, k: String, x: Long) { w(c).update("notes", ContentValues().apply { put(k, x) }, "id=?", arrayOf("$id")) }
    fun pin(c: Context, id: Long, on: Boolean) = set(c, id, "pinned", if (on) 1 else 0)
    fun move(c: Context, id: Long, folder: Long) = set(c, id, "folder", folder)
    fun trash(c: Context, id: Long) = set(c, id, "deleted", System.currentTimeMillis())
    fun restore(c: Context, id: Long) = set(c, id, "deleted", 0)
    fun erase(c: Context, id: Long) { w(c).delete("notes", "id=?", arrayOf("$id")) }
    fun emptyTrash(c: Context, before: Long = Long.MAX_VALUE) { w(c).delete("notes", "deleted>0 AND deleted<?", arrayOf("$before")) }
}
