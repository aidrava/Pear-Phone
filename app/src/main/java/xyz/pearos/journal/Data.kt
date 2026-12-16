package xyz.pearos.journal

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.*
import android.media.ExifInterface
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class Entry(
    val id: String = UUID.randomUUID().toString(),
    var title: String = "",
    var body: String = "",
    var date: Long = System.currentTimeMillis(),
    var bookmark: Boolean = false,
    var mood: Int = -1,
    var place: String = "",
    var photos: MutableList<String> = mutableListOf(),
    var audio: String = "",
) {
    val empty get() = title.isBlank() && body.isBlank() && place.isBlank() && photos.isEmpty() && audio.isEmpty()
}

class Db private constructor(private val ctx: Context) : SQLiteOpenHelper(ctx, "journal.db", null, 1) {
    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL("CREATE TABLE e(id TEXT PRIMARY KEY,title TEXT,body TEXT,date INTEGER,bm INTEGER,mood INTEGER,place TEXT,photos TEXT,audio TEXT)")
        d.execSQL("CREATE INDEX i_date ON e(date)")
    }
    override fun onUpgrade(d: SQLiteDatabase, o: Int, n: Int) {}

    fun save(e: Entry) {
        val v = ContentValues().apply {
            put("id", e.id); put("title", e.title); put("body", e.body); put("date", e.date)
            put("bm", if (e.bookmark) 1 else 0); put("mood", e.mood); put("place", e.place)
            put("photos", e.photos.joinToString("\n")); put("audio", e.audio)
        }
        writableDatabase.insertWithOnConflict("e", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun delete(id: String) {
        get(id)?.let { e -> (e.photos + e.audio).filter { it.isNotEmpty() }.forEach { Files.file(ctx, it).delete() } }
        writableDatabase.delete("e", "id=?", arrayOf(id))
    }

    fun get(id: String) = query("id=?", arrayOf(id)).firstOrNull()

    fun all(q: String = "", bm: Boolean = false, ph: Boolean = false, au: Boolean = false): List<Entry> {
        val w = mutableListOf("1"); val a = mutableListOf<String>()
        if (q.isNotBlank()) { w += "(title LIKE ? OR body LIKE ? OR place LIKE ?)"; repeat(3) { a += "%${q.trim()}%" } }
        if (bm) w += "bm=1"
        if (ph) w += "photos<>''"
        if (au) w += "audio<>''"
        return query(w.joinToString(" AND "), a.toTypedArray())
    }

    private fun query(where: String, args: Array<String>): List<Entry> {
        val out = mutableListOf<Entry>()
        readableDatabase.query("e", null, where, args, null, null, "date DESC").use { c ->
            while (c.moveToNext()) out += Entry(
                c.getString(0), c.getString(1), c.getString(2), c.getLong(3), c.getInt(4) == 1, c.getInt(5), c.getString(6),
                c.getString(7).split("\n").filter { it.isNotEmpty() }.toMutableList(), c.getString(8)
            )
        }
        return out
    }

    fun days(): List<Long> {
        val out = mutableListOf<Long>()
        readableDatabase.rawQuery("SELECT date FROM e", null).use { while (it.moveToNext()) out += Stats.day(it.getLong(0)) }
        return out
    }

    companion object {
        private var inst: Db? = null
        fun get(c: Context) = inst ?: Db(c.applicationContext).also { inst = it }
    }
}

object Stats {
    fun day(t: Long) = (t + TimeZone.getDefault().getOffset(t)) / 86400000L
    fun streak(days: Collection<Long>): Int {
        val s = days.toSet(); var d = day(System.currentTimeMillis())
        if (d !in s) d--
        var n = 0
        while (d in s) { n++; d-- }
        return n
    }
}

class Prefs(c: Context) {
    private val p = c.getSharedPreferences("p", 0)
    var reminder get() = p.getBoolean("rem", false); set(v) = p.edit().putBoolean("rem", v).apply()
    var hour get() = p.getInt("h", 20); set(v) = p.edit().putInt("h", v).apply()
    var min get() = p.getInt("m", 0); set(v) = p.edit().putInt("m", v).apply()
    var lock get() = p.getBoolean("lock", false); set(v) = p.edit().putBoolean("lock", v).apply()
}

object Files {
    fun dir(c: Context, sub: String) = File(c.filesDir, sub).apply { mkdirs() }
    /** Entry file names carry their type: .jpg photos, .m4a audio. */
    fun file(c: Context, name: String) = File(dir(c, if (name.endsWith(".m4a")) "audio" else "photos"), name)

    /** Copies an image into app storage, downscaled to 1600 px and EXIF-rotated. Returns the stored name. */
    fun importPhoto(c: Context, open: () -> InputStream?): String? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) return null
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 1600) s *= 2
        var bm = open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) } ?: return null
        val rot = open()?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
            }
        } ?: 0f
        val m = Matrix().apply { if (rot != 0f) postRotate(rot) }
        val big = maxOf(bm.width, bm.height)
        if (big > 1600) m.postScale(1600f / big, 1600f / big)
        if (!m.isIdentity) bm = Bitmap.createBitmap(bm, 0, 0, bm.width, bm.height, m, true)
        val name = UUID.randomUUID().toString() + ".jpg"
        file(c, name).outputStream().use { bm.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bm.recycle()
        return name
    }

    fun export(c: Context, out: OutputStream) {
        val list = Db.get(c).all()
        ZipOutputStream(out).use { z ->
            val arr = JSONArray(); val txt = StringBuilder()
            val f = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            for (e in list) {
                arr.put(JSONObject().put("id", e.id).put("title", e.title).put("body", e.body).put("date", e.date)
                    .put("bookmark", e.bookmark).put("mood", e.mood).put("place", e.place)
                    .put("photos", JSONArray(e.photos)).put("audio", e.audio))
                txt.append("${f.format(Date(e.date))}  ${e.title}\n${e.body}\n\n")
            }
            z.putNextEntry(ZipEntry("entries.json")); z.write(arr.toString(1).toByteArray())
            z.putNextEntry(ZipEntry("journal.txt")); z.write(txt.toString().toByteArray())
            for (n in list.flatMap { it.photos + it.audio }.filter { it.isNotEmpty() }) {
                val fl = file(c, n); if (!fl.exists()) continue
                z.putNextEntry(ZipEntry((if (n.endsWith(".m4a")) "audio/" else "photos/") + n)); fl.inputStream().use { it.copyTo(z) }
            }
        }
    }
}

object Thumbs {
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
        override fun sizeOf(k: String, v: Bitmap) = v.byteCount
    }
    private val pool = Executors.newFixedThreadPool(2)
    private val h = Handler(Looper.getMainLooper())
    private val pending = HashSet<String>()

    fun peek(f: File, px: Int): Bitmap? = cache.get("${f.name}@$px")

    fun load(f: File, px: Int, done: () -> Unit) {
        val key = "${f.name}@$px"
        if (cache.get(key) != null || !pending.add(key)) return
        pool.execute {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            var s = 1
            while (minOf(o.outWidth, o.outHeight) / (s * 2) >= px) s *= 2
            val bm = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.RGB_565 })
            h.post { pending.remove(key); if (bm != null) { cache.put(key, bm); done() } }
        }
    }
}
