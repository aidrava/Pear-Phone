package xyz.pearos.memos

import android.content.Context
import android.content.Intent
import android.media.*
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Executors

class Memo(val f: File, val title: String, val at: Long, val dur: Long)
class Binned(val f: File, val title: String, val at: Long, val dur: Long, val gone: Long)

/** Recordings live in files/memos; titles and lengths in prefs; deleted ones wait 30 days in files/trash. */
object Memos {
    val ui = Handler(Looper.getMainLooper()); val io = Executors.newSingleThreadExecutor()
    const val AUTH = "xyz.pearos.memos.share"
    private fun prefs(c: Context) = c.getSharedPreferences("memos", 0)
    fun dir(c: Context) = File(c.filesDir, "memos").also { it.mkdirs() }
    private fun bin(c: Context) = File(c.filesDir, "trash").also { it.mkdirs() }
    private fun meta(c: Context) = JSONObject(prefs(c).getString("meta", "{}")!!)
    private fun saveMeta(c: Context, m: JSONObject) { prefs(c).edit().putString("meta", m.toString()).commit() }

    fun length(f: File): Long = try { MediaMetadataRetriever().run { try { setDataSource(f.path); extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0 } finally { release() } } } catch (_: Exception) { 0 }

    fun list(c: Context): List<Memo> { val m = meta(c)
        return (dir(c).listFiles { f -> f.extension == "m4a" && !f.name.startsWith(".") } ?: emptyArray()).map { f ->
            val o = m.optJSONObject(f.name); Memo(f, o?.optString("n") ?: f.nameWithoutExtension, o?.optLong("t") ?: f.lastModified(), o?.optLong("d") ?: 0) }.sortedByDescending { it.at } }
    fun add(c: Context, f: File, title: String, dur: Long, at: Long = System.currentTimeMillis()) { val m = meta(c); m.put(f.name, JSONObject().put("n", title).put("t", at).put("d", dur)); saveMeta(c, m) }
    fun nextTitle(c: Context): String { val t = list(c).map { it.title }.toSet(); var i = 1; while (true) { val s = if (i == 1) "New Recording" else "New Recording $i"; if (s !in t) return s; i++ } }
    fun rename(c: Context, m: Memo, title: String) = add(c, m.f, title, m.dur, m.at)

    fun trash(c: Context): List<Binned> = JSONArray(prefs(c).getString("trash", "[]")).let { a -> List(a.length()) { a.getJSONObject(it) } }
        .map { Binned(File(bin(c), it.getString("f")), it.getString("n"), it.getLong("t"), it.getLong("d"), it.getLong("x")) }.filter { it.f.exists() }.sortedByDescending { it.gone }
    private fun saveTrash(c: Context, l: List<Binned>) { prefs(c).edit().putString("trash", JSONArray(l.map { JSONObject().put("f", it.f.name).put("n", it.title).put("t", it.at).put("d", it.dur).put("x", it.gone) }).toString()).commit() }
    @Synchronized fun delete(c: Context, m: Memo) {
        val to = File(bin(c), m.f.name); if (!m.f.renameTo(to)) throw IOException("It could not be deleted.")
        saveTrash(c, trash(c) + Binned(to, m.title, m.at, m.dur, System.currentTimeMillis())); val o = meta(c); o.remove(m.f.name); saveMeta(c, o)
    }
    @Synchronized fun restore(c: Context, b: Binned) {
        var to = File(dir(c), b.f.name); if (to.exists()) to = File(dir(c), "${System.currentTimeMillis()}.m4a")
        if (!b.f.renameTo(to)) throw IOException("It could not be recovered."); add(c, to, b.title, b.dur, b.at); saveTrash(c, trash(c).filter { it.f != b.f })
    }
    @Synchronized fun erase(c: Context, l: List<Binned>) { l.forEach { if (it.f.exists() && !it.f.delete()) throw IOException("It could not be deleted.") }; saveTrash(c, trash(c).filter { t -> l.none { it.f == t.f } }) }
    fun clean(c: Context) = erase(c, trash(c).filter { it.gone < System.currentTimeMillis() - 30 * 86_400_000L })

    fun share(c: Context, m: Memo): Intent {
        val u: Uri = FileProvider.getUriForFile(c, AUTH, m.f)
        return Intent.createChooser(Intent(Intent.ACTION_SEND).setType("audio/mp4").putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_SUBJECT, m.title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)
    }

    /** Cuts [from, to] ms out of an AAC file without re-encoding. Written to a temporary name, then renamed to [dst]. */
    fun trim(src: File, dst: File, from: Long, to: Long) {
        val tmp = File(dst.parentFile, ".trim.part"); val ex = MediaExtractor(); var mux: MediaMuxer? = null; var started = false
        try {
            ex.setDataSource(src.path)
            val t = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: throw IOException("No audio found.")
            ex.selectTrack(t); mux = MediaMuxer(tmp.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val ti = mux.addTrack(ex.getTrackFormat(t)); mux.start(); started = true
            val s = from * 1000; val e = to * 1000; ex.seekTo(s, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val buf = ByteBuffer.allocate(256 * 1024); val info = MediaCodec.BufferInfo(); var n = 0
            while (true) {
                val size = ex.readSampleData(buf, 0); if (size < 0) break
                val ts = ex.sampleTime; if (ts > e) break
                if (ts >= s) { info.set(0, size, ts - s, ex.sampleFlags); mux.writeSampleData(ti, buf, info); n++ }
                ex.advance()
            }
            if (n == 0) throw IOException("Nothing to keep in that range.")
            mux.stop(); started = false
            if (!tmp.renameTo(dst)) throw IOException("The recording could not be saved.")
        } finally { ex.release(); try { if (started) mux?.stop() } catch (_: Exception) {}; try { mux?.release() } catch (_: Exception) {}; if (tmp.exists()) tmp.delete() }
    }
}
