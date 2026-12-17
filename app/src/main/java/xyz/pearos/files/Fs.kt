package xyz.pearos.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class Kind(val label: String, val color: Int) {
    DIR("Folder", 0xFF1E90FF.toInt()), IMAGE("Image", 0xFF34C759.toInt()), VIDEO("Video", 0xFFAF52DE.toInt()), AUDIO("Audio", 0xFFFF2D55.toInt()),
    PDF("PDF Document", 0xFFFF3B30.toInt()), TEXT("Text", 0xFF8E8E93.toInt()), ZIP("ZIP Archive", 0xFFFF9500.toInt()), OTHER("Document", 0xFF5AC8FA.toInt())
}
enum class Sort(val label: String) { NAME("Name"), KIND("Kind"), DATE("Date"), SIZE("Size") }
enum class Clash { ASK, KEEP, REPLACE, STOP }
class Binned(val file: File, val from: String, val at: Long)

object Fs {
    val ui = Handler(Looper.getMainLooper())
    val io = Executors.newFixedThreadPool(2)
    const val AUTH = "xyz.pearos.files.share"
    val phone: File get() = Environment.getExternalStorageDirectory()
    val downloads: File get() = File(phone, "Download")
    private val bin get() = File(phone, ".PearFilesTrash")
    private fun prefs(c: Context) = c.getSharedPreferences("files", 0)

    fun sd(c: Context): File? = c.getExternalFilesDirs(null).drop(1).firstNotNullOfOrNull { f -> f?.path?.substringBefore("/Android/data", "")?.takeIf { it.isNotEmpty() }?.let(::File)?.takeIf { it.isDirectory } }

    fun kind(f: File): Kind = if (f.isDirectory) Kind.DIR else when (f.extension.lowercase()) {
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic" -> Kind.IMAGE
        "mp4", "mkv", "3gp", "webm", "mov", "avi" -> Kind.VIDEO
        "mp3", "m4a", "aac", "wav", "ogg", "flac", "opus", "amr" -> Kind.AUDIO
        "pdf" -> Kind.PDF
        "txt", "md", "log", "json", "xml", "csv", "html", "htm", "js", "kt", "java", "py", "sh", "ini", "conf", "yml", "yaml", "srt", "vcf", "ics", "css" -> Kind.TEXT
        "zip" -> Kind.ZIP
        else -> Kind.OTHER }
    fun mime(f: File) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"

    fun list(dir: File, sort: Sort, hidden: Boolean = false): List<File> {
        val l = dir.listFiles()?.filter { hidden || !it.name.startsWith(".") } ?: emptyList()
        val c: Comparator<File> = when (sort) {
            Sort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            Sort.KIND -> compareBy<File> { kind(it).ordinal }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            Sort.DATE -> compareByDescending { it.lastModified() }
            Sort.SIZE -> compareByDescending { if (it.isDirectory) -1L else it.length() } }
        return l.sortedWith(compareByDescending<File> { it.isDirectory }.then(c))
    }

    /** Newest files under [roots]; bounded walk. */
    fun recents(roots: List<File>, n: Int = 60): List<File> {
        val out = ArrayList<File>(); var seen = 0
        fun walk(d: File, depth: Int) { if (depth > 6 || seen > 30000) return
            for (f in d.listFiles() ?: return) { if (f.name.startsWith(".") || f.name == "Android") continue
                if (f.isDirectory) walk(f, depth + 1) else { seen++; out += f } } }
        roots.forEach { walk(it, 0) }
        return out.sortedByDescending { it.lastModified() }.take(n)
    }
    fun find(root: File, q: String, cap: Int = 300, stop: () -> Boolean): List<File> {
        val out = ArrayList<File>(); val k = q.lowercase()
        fun walk(d: File, depth: Int) { if (depth > 8 || out.size >= cap || stop()) return
            for (f in d.listFiles() ?: return) { if (f.name.startsWith(".") || f.name == "Android") continue
                if (f.name.lowercase().contains(k)) out += f
                if (f.isDirectory) walk(f, depth + 1) } }
        walk(root, 0); return out
    }

    fun size(f: File): Long = if (f.isDirectory) f.listFiles()?.sumOf { size(it) } ?: 0 else f.length()
    fun count(f: File): Int = if (f.isDirectory) f.listFiles()?.sumOf { count(it) } ?: 0 else 1
    fun human(b: Long): String = when { b < 1000 -> "$b bytes"; b < 1_000_000 -> "%.0f KB".format(b / 1000.0); b < 1_000_000_000 -> "%.1f MB".format(b / 1e6); else -> "%.2f GB".format(b / 1e9) }

    fun uniq(dir: File, name: String, isDir: Boolean): File {
        var f = File(dir, name); if (!f.exists()) return f
        val base = if (isDir) name else File(name).nameWithoutExtension; val ext = if (isDir || File(name).extension.isEmpty()) "" else "." + File(name).extension
        var i = 2; while (f.exists()) f = File(dir, "$base $i$ext").also { i++ }; return f
    }
    fun deleteTree(f: File) { if (f.isDirectory) f.listFiles()?.forEach { deleteTree(it) }; if (!f.delete() && f.exists()) throw IOException("“${f.name}” could not be deleted.") }

    /** Copy to a hidden temporary name, compare size, then rename. */
    fun copyFile(src: File, dst: File) {
        val tmp = File(dst.parentFile, ".${dst.name}.part")
        try {
            src.inputStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
            if (tmp.length() != src.length()) throw IOException("“${src.name}” was not copied completely.")
            tmp.setLastModified(src.lastModified())
            if (!tmp.renameTo(dst)) throw IOException("“${dst.name}” could not be saved.")
        } finally { if (tmp.exists()) tmp.delete() }
    }
    fun copyTree(src: File, dst: File) {
        if (src.isDirectory) {
            if (dst.canonicalPath == src.canonicalPath || dst.canonicalPath.startsWith(src.canonicalPath + "/")) throw IOException("A folder cannot be copied into itself.")
            if (!dst.isDirectory && !dst.mkdirs()) throw IOException("“${dst.name}” could not be created.")
            src.listFiles()?.forEach { copyTree(it, File(dst, it.name)) }
        } else copyFile(src, dst)
    }
    fun clashes(items: List<File>, dest: File) = items.filter { File(dest, it.name).exists() && File(dest, it.name).canonicalPath != it.canonicalPath }

    fun transfer(items: List<File>, dest: File, move: Boolean, clash: Clash) {
        for (it in items) {
            var to = File(dest, it.name); val same = to.exists() && to.canonicalPath == it.canonicalPath
            if (same) { if (move) continue; to = uniq(dest, it.name, it.isDirectory) }
            else if (to.exists()) when (clash) { Clash.STOP -> continue; Clash.REPLACE -> {} ; else -> to = uniq(dest, it.name, it.isDirectory) }
            if (move) {
                if (it.isDirectory && (dest.canonicalPath + "/").startsWith(it.canonicalPath + "/")) throw IOException("A folder cannot be moved into itself.")
                if (to.exists()) deleteTree(to)
                if (!it.renameTo(to)) { copyTree(it, to); deleteTree(it) }
            } else {
                if (to.exists() && to.isDirectory != it.isDirectory) deleteTree(to)
                if (to.exists() && it.isDirectory) deleteTree(to)
                copyTree(it, to)
            }
        }
    }

    fun zip(items: List<File>, dir: File): File {
        val target = uniq(dir, (if (items.size == 1) items[0].nameWithoutExtension.ifEmpty { items[0].name } else "Archive") + ".zip", false)
        val tmp = File(dir, ".${target.name}.part")
        try {
            ZipOutputStream(tmp.outputStream().buffered()).use { z ->
                fun add(f: File, path: String) {
                    if (f.isDirectory) { z.putNextEntry(ZipEntry("$path/")); z.closeEntry(); f.listFiles()?.forEach { add(it, "$path/${it.name}") } }
                    else { z.putNextEntry(ZipEntry(path).apply { time = f.lastModified() }); f.inputStream().use { it.copyTo(z, 64 * 1024) }; z.closeEntry() } }
                items.forEach { add(it, it.name) } }
            if (!tmp.renameTo(target)) throw IOException("The archive could not be saved.")
        } finally { if (tmp.exists()) tmp.delete() }
        return target
    }

    /** Refuses any entry that would land outside the target folder. */
    fun unzip(zip: File, dir: File): File {
        val target = uniq(dir, zip.nameWithoutExtension.ifEmpty { "Archive" }, true)
        val tmp = File(dir, ".${target.name}.part"); if (tmp.exists()) deleteTree(tmp)
        if (!tmp.mkdirs()) throw IOException("The folder could not be created.")
        try {
            ZipFile(zip).use { z ->
                val root = tmp.canonicalPath + File.separator
                val total = z.entries().asSequence().sumOf { maxOf(it.size, 0L) }
                if (total > dir.usableSpace) throw IOException("There is not enough space.")
                for (e in z.entries()) {
                    val out = File(tmp, e.name)
                    if (!(out.canonicalPath + (if (e.isDirectory) File.separator else "")).startsWith(root)) throw IOException("The archive contains an unsafe path and was not opened.")
                    if (e.isDirectory) { out.mkdirs(); continue }
                    out.parentFile?.mkdirs()
                    val n = z.getInputStream(e).use { i -> out.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
                    if (e.size >= 0 && n != e.size) throw IOException("“${e.name}” is damaged.")
                    if (e.time > 0) out.setLastModified(e.time)
                }
            }
            if (!tmp.renameTo(target)) throw IOException("The folder could not be saved.")
        } finally { if (tmp.exists()) deleteTree(tmp) }
        return target
    }

    // ---- Recently Deleted (30 days) ----
    fun trash(c: Context): List<Binned> = JSONArray(prefs(c).getString("trash", "[]")).let { a -> List(a.length()) { a.getJSONObject(it) } }
        .map { Binned(File(bin, it.getString("f")), it.getString("p"), it.getLong("t")) }.filter { it.file.exists() }.sortedByDescending { it.at }
    private fun save(c: Context, l: List<Binned>) { prefs(c).edit().putString("trash", JSONArray(l.map { JSONObject().put("f", it.file.name).put("p", it.from).put("t", it.at) }).toString()).commit() }
    @Synchronized fun delete(c: Context, l: List<File>) {
        if (!bin.isDirectory && !bin.mkdirs()) throw IOException("Storage is not writable.")
        File(bin, ".nomedia").createNewFile(); var cur = trash(c)
        for (f in l) {
            val to = File(bin, "${System.currentTimeMillis()}_${f.name}")
            if (!f.renameTo(to)) { copyTree(f, to); deleteTree(f) }
            cur = cur + Binned(to, f.path, System.currentTimeMillis()); save(c, cur)
        }
    }
    @Synchronized fun restore(c: Context, b: Binned): File {
        val from = File(b.from); from.parentFile?.mkdirs()
        val to = uniq(from.parentFile ?: phone, from.name, b.file.isDirectory)
        if (!b.file.renameTo(to)) { copyTree(b.file, to); deleteTree(b.file) }
        save(c, trash(c).filter { it.file != b.file }); return to
    }
    @Synchronized fun erase(c: Context, l: List<Binned>) { l.forEach { deleteTree(it.file) }; save(c, trash(c).filter { t -> l.none { it.file == t.file } }) }
    fun clean(c: Context) = erase(c, trash(c).filter { it.at < System.currentTimeMillis() - 30 * 86_400_000L })

    // ---- hand over to other apps: only a copy made for the purpose is visible through the provider ----
    private fun shared(c: Context) = File(c.cacheDir, "shared")
    fun prepare(c: Context, f: File): File {
        val d = shared(c); d.mkdirs(); d.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 3_600_000 }?.forEach { runCatching { deleteTree(it) } }
        val box = File(d, "${System.nanoTime()}").also { it.mkdirs() }
        return if (f.isDirectory) zip(listOf(f), box) else File(box, f.name).also { copyFile(f, it) }
    }
    fun uri(c: Context, f: File): Uri = FileProvider.getUriForFile(c, AUTH, f)
    fun intent(c: Context, l: List<File>, view: Boolean): Intent {
        val p = l.map { prepare(c, it) }; val u = p.map { uri(c, it) }
        val mime = if (p.size == 1) mime(p[0]) else "*/*"
        val i = if (view) Intent(Intent.ACTION_VIEW).setDataAndType(u[0], mime)
        else if (u.size == 1) Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(u))
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri("", u[0]).also { cd -> u.drop(1).forEach { cd.addItem(android.content.ClipData.Item(it)) } }
        return if (view) i else Intent.createChooser(i, null)
    }
}
