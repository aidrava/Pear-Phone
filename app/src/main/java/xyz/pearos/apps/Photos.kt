package xyz.pearos.apps

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

class Shot(val id: Long, val uri: Uri, val video: Boolean, val date: Long, val dur: Long, val w: Int, val h: Int, val name: String, val size: Long, val bucket: Long, val album: String, val path: String)
class Binned(val file: File, val from: String, val at: Long, val video: Boolean)

/** Pictures and videos come from Android's media store; only favourites and the trash list are ours. */
object Photos {
    private fun prefs(c: Context) = c.getSharedPreferences("photos", 0)
    val io = Executors.newSingleThreadExecutor()
    val ui = Handler(Looper.getMainLooper())

    /** Oldest first. */
    fun load(c: Context): List<Shot> {
        val f = MediaStore.Files.getContentUri("external"); val out = ArrayList<Shot>()
        c.contentResolver.query(f, arrayOf("_id", "media_type", "datetaken", "date_added", "duration", "width", "height", "_display_name", "_size", "bucket_id", "bucket_display_name", "_data"), "media_type IN (1,3)", null, null)?.use { q ->
            while (q.moveToNext()) {
                val v = q.getInt(1) == 3; val id = q.getLong(0)
                out += Shot(id, ContentUris.withAppendedId(if (v) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), v,
                    q.getLong(2).takeIf { it > 0 } ?: (q.getLong(3) * 1000), q.getLong(4), q.getInt(5), q.getInt(6), q.getString(7).orEmpty(), q.getLong(8), q.getLong(9), q.getString(10) ?: "Phone", q.getString(11).orEmpty())
            }
        }
        out.sortWith(compareBy({ it.date }, { it.id })); return out
    }

    fun favs(c: Context): Set<String> = prefs(c).getStringSet("fav", emptySet())!!
    fun fav(c: Context, l: List<Shot>, on: Boolean) { val k = l.map { "${it.id}" }.toSet(); prefs(c).edit().putStringSet("fav", if (on) favs(c) + k else favs(c) - k).apply() }

    fun hidden(c: Context): Set<String> = prefs(c).getStringSet("hid", emptySet())!!
    fun hide(c: Context, l: List<Shot>, on: Boolean) { val k = l.map { "${it.id}" }.toSet(); prefs(c).edit().putStringSet("hid", if (on) hidden(c) + k else hidden(c) - k).apply() }

    /** Label / value pairs from EXIF; empty for videos and files without it. */
    fun exif(c: Context, s: Shot): List<Pair<String, String>> {
        if (s.video) return emptyList()
        return try { c.contentResolver.openInputStream(s.uri)?.use { st ->
            val e = android.media.ExifInterface(st); val o = ArrayList<Pair<String, String>>()
            val cam = listOfNotNull(e.getAttribute("Make"), e.getAttribute("Model")).joinToString(" ").trim(); if (cam.isNotEmpty()) o += "Camera" to cam
            e.getAttribute("LensModel")?.let { o += "Lens" to it }
            val f = e.getAttributeDouble("FNumber", 0.0); val t = e.getAttributeDouble("ExposureTime", 0.0); val l = e.getAttributeDouble("FocalLength", 0.0); val iso = e.getAttribute("ISOSpeedRatings")
            listOfNotNull(if (l > 0) "${l.toInt()} mm" else null, if (f > 0) "ƒ/%.1f".format(f) else null, if (t > 0) (if (t < 1) "1/${Math.round(1 / t)} s" else "%.1f s".format(t)) else null, iso?.let { "ISO $it" }).joinToString("  ").takeIf { it.isNotEmpty() }?.let { o += "Exposure" to it }
            FloatArray(2).takeIf { e.getLatLong(it) }?.let { o += "Location" to "%.4f, %.4f".format(it[0], it[1]) }
            o } ?: emptyList() } catch (_: Throwable) { emptyList() }
    }

    // ---- Recently Deleted: files move to a hidden folder and can come back for 30 days ----
    private val bin get() = File(Environment.getExternalStorageDirectory(), ".PearTrash")
    fun trash(c: Context): List<Binned> = JSONArray(prefs(c).getString("trash", "[]")).let { a -> List(a.length()) { a.getJSONObject(it) } }
        .map { Binned(File(bin, it.getString("f")), it.getString("p"), it.getLong("t"), it.getBoolean("v")) }.filter { it.file.isFile }.sortedByDescending { it.at }
    private fun save(c: Context, l: List<Binned>) { prefs(c).edit().putString("trash", JSONArray(l.map { JSONObject().put("f", it.file.name).put("p", it.from).put("t", it.at).put("v", it.video) }).toString()).commit() }
    @Synchronized fun delete(c: Context, l: List<Shot>) {
        if (!bin.isDirectory && !bin.mkdirs()) throw IOException("Storage is not writable.")
        File(bin, ".nomedia").createNewFile()
        for (s in l) {
            val to = File(bin, "${System.currentTimeMillis()}_${s.id}_${File(s.path).name}")
            if (!File(s.path).renameTo(to)) throw IOException("“${s.name}” could not be moved to Recently Deleted.")
            save(c, trash(c) + Binned(to, s.path, System.currentTimeMillis(), s.video))
            c.contentResolver.delete(s.uri, null, null)
        }
        fav(c, l, false)
    }
    @Synchronized fun restore(c: Context, b: Binned) {
        var to = File(b.from); to.parentFile?.mkdirs(); var i = 1
        while (to.exists()) to = File(b.from).let { File(it.parentFile, "${it.nameWithoutExtension} (${i++}).${it.extension}") }
        if (!b.file.renameTo(to)) throw IOException("The file could not be put back.")
        save(c, trash(c)); MediaScannerConnection.scanFile(c, arrayOf(to.path), null, null)
    }
    @Synchronized fun erase(c: Context, l: List<Binned>) { l.forEach { if (it.file.exists() && !it.file.delete()) throw IOException("A file could not be deleted.") }; save(c, trash(c)) }
    fun clean(c: Context) = erase(c, trash(c).filter { it.at < System.currentTimeMillis() - 30 * 86_400_000L })
}

/** Thumbnails: small cache, newest request first, stale rows skipped. */
object Thumbs {
    private val cache = object : LruCache<String, Bitmap>(minOf(24 shl 20, (Runtime.getRuntime().maxMemory() / 8).toInt())) { override fun sizeOf(k: String, b: Bitmap) = b.allocationByteCount }
    private val pool = java.util.concurrent.ThreadPoolExecutor(3, 3, 1, java.util.concurrent.TimeUnit.SECONDS, object : java.util.concurrent.LinkedBlockingDeque<Runnable>() { override fun offer(r: Runnable) = offerFirst(r) })
    fun into(v: ImageView, key: String, px: Int = 288, make: (Context, Size) -> Bitmap?) {
        val k = "$key#$px"
        if (v.tag == k && v.drawable != null) return
        v.tag = k; val hit = cache.get(k); v.setImageBitmap(hit); if (hit != null) return
        val c = v.context.applicationContext
        pool.execute {
            if (v.tag != k) return@execute
            var b = try { make(c, Size(px, px)) } catch (_: Throwable) { null } ?: return@execute
            if (b.width > px * 3 / 2 && b.height > px * 3 / 2) b = Bitmap.createScaledBitmap(b, maxOf(1, b.width * px / minOf(b.width, b.height)), maxOf(1, b.height * px / minOf(b.width, b.height)), true)
            cache.put(k, b); Photos.ui.post { if (v.tag == k) v.setImageBitmap(b) }
        }
    }
    fun into(v: ImageView, s: Shot, px: Int = 288) = into(v, "${s.uri}", px) { c, z -> c.contentResolver.loadThumbnail(s.uri, z, null) }
    @Suppress("DEPRECATION")
    fun into(v: ImageView, b: Binned) = into(v, b.file.path, 288) { _, z -> if (b.video) android.media.ThumbnailUtils.createVideoThumbnail(b.file, z, null) else android.media.ThumbnailUtils.createImageThumbnail(b.file, z, null) }
}
