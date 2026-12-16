package xyz.pearos.phone

import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.ContactsContract
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

const val BLUE = 0xFF0A84FF.toInt()
const val GREEN = 0xFF30D158.toInt()
const val RED = 0xFFFF453A.toInt()
const val GRAY = 0xFF8E8E93.toInt()

fun Context.dp(x: Int) = (x * resources.displayMetrics.density).toInt()

/** Colours; same palette as PearSettings/Ui.kt. */
class Th(val night: Boolean) {
    private fun c(l: Long, d: Long) = (if (night) d else l).toInt()
    val plain = c(0xFFFFFFFF, 0xFF000000); val bg = c(0xFFF2F2F7, 0xFF000000); val card = c(0xFFFFFFFF, 0xFF1C1C1E)
    val label = c(0xFF000000, 0xFFFFFFFF); val sec = GRAY; val sep = c(0xFFD1D1D6, 0xFF38383A)
    val field = c(0xFFE9E9EB, 0xFF1C1C1E); val press = c(0xFFD1D1D6, 0xFF2C2C2E); val accent = c(0xFF007AFF, 0xFF0A84FF)
    val off = c(0xFFE9E9EA, 0xFF39393D); val key = c(0xFFE5E5EA, 0xFF333335); val bar = c(0xF5F9F9F9, 0xF5161618)
    val red = c(0xFFFF3B30, 0xFFFF453A); val green = c(0xFF34C759, 0xFF30D158)
}
private val LIGHT = Th(false); val DARK = Th(true)
val Context.th get() = if (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) DARK else LIGHT

fun bgGradient() = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF2C2C2E.toInt(), 0xFF000000.toInt()))

fun Context.label(text: String, sp: Float, color: Int = th.label, bold: Boolean = false) = TextView(this).apply {
    this.text = text; textSize = sp; setTextColor(color)
    typeface = if (bold) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.create("sans-serif", Typeface.NORMAL)
}

fun nameFor(c: Context, number: String): String? = try {
    c.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
        arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
} catch (_: Throwable) { null }

object Prefs {
    fun sp(c: Context) = c.getSharedPreferences("pp", 0)
    fun vmOn(c: Context) = sp(c).getBoolean("vm", false)
    fun secs(c: Context) = sp(c).getInt("secs", 20).coerceIn(5, 30)
}

data class Vm(val id: String, val number: String, val time: Long, val dur: Int, var unread: Boolean, val file: String, val src: String)

object Store {
    private fun idx(c: Context) = File(c.filesDir, "vm").apply { mkdirs() }.let { File(it, "index.json") }
    @Synchronized fun list(c: Context): MutableList<Vm> {
        val f = idx(c); if (!f.exists()) return mutableListOf()
        return try {
            val a = JSONArray(f.readText())
            MutableList(a.length()) { a.getJSONObject(it).let { o -> Vm(o.getString("id"), o.getString("n"), o.getLong("t"), o.getInt("d"), o.getBoolean("u"), o.getString("f"), o.optString("s")) } }
                .sortedByDescending { it.time }.toMutableList()
        } catch (_: Throwable) { f.renameTo(File(f.parentFile, "index.bad.${System.currentTimeMillis()}")); mutableListOf() }
    }
    @Synchronized fun save(c: Context, l: List<Vm>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("id", it.id).put("n", it.number).put("t", it.time).put("d", it.dur).put("u", it.unread).put("f", it.file).put("s", it.src)) }
        val f = idx(c); val tmp = File(f.parentFile, "index.tmp"); tmp.writeText(a.toString())
        if (!tmp.renameTo(f)) f.writeText(a.toString())
    }
    fun dir(c: Context) = File(c.filesDir, "vm").apply { mkdirs() }
    fun add(c: Context, v: Vm) = save(c, list(c).also { it.add(v) })
    fun markRead(c: Context, id: String) = save(c, list(c).onEach { if (it.id == id) it.unread = false })
    fun delete(c: Context, v: Vm) { File(dir(c), v.file).delete(); save(c, list(c).filter { it.id != v.id }) }
}
