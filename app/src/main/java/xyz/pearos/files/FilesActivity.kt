package xyz.pearos.files

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.*
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import java.util.Date

class FilesActivity : Base() {
    override fun accent(night: Boolean) = if (night) 0xFF0A84FF.toInt() else BLUE
    override fun home(): Screen = RootScreen(this)
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 1)
        Fs.io.execute { runCatching { Fs.clean(this) } }
    }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { stack.firstOrNull()?.let { rebuild(it); it.shown() } }
}

class Pick(val label: String, val fn: (File) -> Unit)

/** Glyph for a file: folder or coloured tag with the extension; pictures get a thumbnail. */
class FileIcon(c: android.content.Context, private val f: File, private val kind: Kind) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val d = resources.displayMetrics.density
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); p.color = kind.color; p.style = Paint.Style.FILL
        if (kind == Kind.DIR) {
            c.drawRoundRect(w * .08f, h * .2f, w * .5f, h * .45f, w * .06f, w * .06f, p)
            p.color = kind.color; c.drawRoundRect(w * .08f, h * .28f, w * .92f, h * .8f, w * .1f, w * .1f, p)
        } else {
            c.drawRoundRect(w * .16f, h * .06f, w * .84f, h * .94f, w * .1f, w * .1f, p)
            p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = true
            val e = f.extension.uppercase().take(4); p.textSize = w * (if (e.length > 3) .2f else .25f)
            if (e.isNotEmpty()) c.drawText(e, w / 2, h * .58f, p) else { p.style = Paint.Style.STROKE; p.strokeWidth = 2 * d; for (i in 0..2) c.drawLine(w * .32f, h * (.3f + i * .14f), w * .68f, h * (.3f + i * .14f), p) }
            p.isFakeBoldText = false
        }
    }
}

class Sel(c: android.content.Context, private val accent: Int) : View(c) {
    var on = false; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val d = resources.displayMetrics.density
    override fun onDraw(c: Canvas) {
        val r = width / 2f - 1.5f * d; p.style = if (on) Paint.Style.FILL else Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.color = if (on) accent else 0xFF8E8E93.toInt()
        c.drawCircle(width / 2f, height / 2f, r, p)
        if (on) { p.color = Color.WHITE; p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = 2 * d
            c.drawLines(floatArrayOf(width * .3f, height * .52f, width * .45f, height * .67f, width * .45f, height * .67f, width * .72f, height * .35f), p) }
    }
}

object Thumb {
    private val cache = object : android.util.LruCache<String, Bitmap>(12 * 1024 * 1024) { override fun sizeOf(k: String, b: Bitmap) = b.allocationByteCount }
    private val pool = java.util.concurrent.Executors.newFixedThreadPool(3)
    fun into(v: ImageView, f: File, kind: Kind) {
        val key = f.path + f.lastModified(); v.tag = key; val hit = cache.get(key); v.setImageBitmap(hit); if (hit != null) return
        pool.execute {
            if (v.tag != key) return@execute
            val b = try { if (kind == Kind.VIDEO) android.media.ThumbnailUtils.createVideoThumbnail(f, android.util.Size(240, 240), null) else decode(f, 240) } catch (_: Throwable) { null } ?: return@execute
            cache.put(key, b); Fs.ui.post { if (v.tag == key) v.setImageBitmap(b) }
        }
    }
    fun decode(f: File, max: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); var s = 1
        while (o.outWidth / s > max * 2 || o.outHeight / s > max * 2) s *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    }
}

/** Shared file actions for every screen. */
class Acts(val a: Base) {
    fun toast(s: String) = Toast.makeText(a, s, Toast.LENGTH_SHORT).show()
    fun run(work: () -> Unit, done: () -> Unit = {}) { Fs.io.execute {
        val e = try { work(); null } catch (x: Exception) { x.message ?: x.javaClass.simpleName }
        a.runOnUiThread { if (e != null) a.err(e); done() } } }
    fun date(f: File) = DateFormat.getMediumDateFormat(a).format(Date(f.lastModified()))
    fun sub(f: File) = if (f.isDirectory) "${f.list()?.size ?: 0} items" else "${date(f)} · ${Fs.human(f.length())}"

    fun glyph(f: File, size: Int): View {
        val k = Fs.kind(f)
        val v: View = if (k == Kind.IMAGE || k == Kind.VIDEO) ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(a.th.field); a.clip(this, if (size > 50) 8 else 6); Thumb.into(this, f, k) } else FileIcon(a, f, k)
        v.layoutParams = LinearLayout.LayoutParams(a.dp(size), a.dp(size)); return v
    }

    fun open(f: File, from: String) {
        when (Fs.kind(f)) {
            Kind.DIR -> a.push(FolderScreen(a, f, from))
            Kind.IMAGE -> a.push(ImageScreen(a, f))
            Kind.TEXT -> a.push(TextScreen(a, f, from))
            Kind.PDF -> a.push(PdfScreen(a, f))
            else -> external(f, true)
        }
    }
    fun external(f: File, view: Boolean) = Fs.io.execute {
        try { val i = Fs.intent(a, listOf(f), view); a.runOnUiThread { try { a.startActivity(i) } catch (_: Exception) { a.err("No app can open this file.") } } }
        catch (x: Exception) { a.runOnUiThread { a.err(x.message ?: "The file could not be shared.") } } }
    fun share(l: List<File>) = Fs.io.execute {
        try { val i = Fs.intent(a, l, false); a.runOnUiThread { a.startActivity(i) } } catch (x: Exception) { a.runOnUiThread { a.err(x.message ?: "The file could not be shared.") } } }

    fun info(f: File) = Fs.io.execute {
        val s = Fs.size(f); val n = Fs.count(f)
        a.runOnUiThread { a.alert(f.name, "Kind: ${Fs.kind(f).label}\nSize: ${Fs.human(s)}" + (if (f.isDirectory) "\nItems: $n" else "") + "\nModified: ${date(f)} ${DateFormat.getTimeFormat(a).format(Date(f.lastModified()))}\nWhere: ${f.parent}", cancel = false) } }

    fun rename(f: File, done: () -> Unit) = a.alert("Rename", input = f.name, ok = "Done") { n ->
        if (n.isEmpty() || n == f.name) return@alert
        val to = File(f.parentFile, n)
        if (n.contains('/')) a.err("A name cannot contain “/”.") else if (to.exists()) a.err("“$n” already exists. Choose a different name.")
        else run({ if (!f.renameTo(to)) throw java.io.IOException("It could not be renamed.") }, done) }

    fun newFolder(dir: File, done: () -> Unit) = a.alert("New Folder", input = "untitled folder", ok = "Done") { n ->
        if (n.isEmpty()) return@alert
        if (n.contains('/')) a.err("A name cannot contain “/”.") else if (File(dir, n).exists()) a.err("“$n” already exists. Choose a different name.")
        else run({ if (!File(dir, n).mkdir()) throw java.io.IOException("The folder could not be created.") }, done) }

    fun delete(l: List<File>, done: () -> Unit) = run({ Fs.delete(a, l) }, done)
    fun zip(l: List<File>, done: () -> Unit) = run({ Fs.zip(l, l[0].parentFile!!) }, done)
    fun unzip(f: File, done: () -> Unit) { toast("Uncompressing…"); run({ Fs.unzip(f, f.parentFile!!) }, done) }

    fun transferTo(items: List<File>, move: Boolean, done: () -> Unit) =
        a.push(FolderScreen(a, Fs.phone, "Cancel", "On My Phone", Pick(if (move) "Move Here" else "Copy Here") { dest -> choose(items, dest, move, done) }), modal = false)
    private fun choose(items: List<File>, dest: File, move: Boolean, done: () -> Unit) {
        fun go(c: Clash) = run({ Fs.transfer(items, dest, move, c) }) { endPick(); done() }
        val cl = Fs.clashes(items, dest)
        if (cl.isEmpty()) go(Clash.KEEP) else a.sheet("“${cl[0].name}”" + (if (cl.size > 1) " and ${cl.size - 1} more" else "") + " already exist${if (cl.size > 1) "" else "s"} in this location.",
            listOf(Base.Act("Replace", red = true) { go(Clash.REPLACE) }, Base.Act("Keep Both") { go(Clash.KEEP) }, Base.Act("Skip") { go(Clash.STOP) }))
    }
    fun endPick() { while ((a.stack.lastOrNull() as? FolderScreen)?.pick != null) a.pop(a.stack.last(), false) }

    fun menu(f: File, from: String, done: () -> Unit) {
        val z = Fs.kind(f) == Kind.ZIP
        a.sheet(f.name, listOfNotNull(
            if (!f.isDirectory) Base.Act("Open") { open(f, from) } else null,
            Base.Act("Copy") { transferTo(listOf(f), false, done) }, Base.Act("Move") { transferTo(listOf(f), true, done) },
            Base.Act("Rename") { rename(f, done) },
            if (z) Base.Act("Uncompress") { unzip(f, done) } else Base.Act("Compress") { zip(listOf(f), done) },
            Base.Act("Share") { share(listOf(f)) }, Base.Act("Get Info") { info(f) },
            Base.Act("Delete", red = true) { delete(listOf(f), done) }))
    }

    /** Rows (list) or 3-column cells (grid). [marks] receives each file's selection circle. */
    fun views(l: List<File>, grid: Boolean, sel: Set<File>?, marks: MutableMap<File, Sel>, from: String, tap: (File) -> Unit, long: ((File) -> Unit)?, swipe: ((File) -> Unit)?): Sequence<View> {
        fun mark(f: File) = Sel(a, a.th.accent).also { it.on = sel?.contains(f) == true; marks[f] = it }
        return if (!grid) l.asSequence().map { f ->
            val r = a.row(f.name, sub(f), lead = glyph(f, 40), chev = f.isDirectory && sel == null, click = { tap(f) })
            long?.let { l2 -> r.setOnLongClickListener { l2(f); true } }
            val front: View = if (sel != null) a.line().apply { setBackgroundColor(a.th.card); setPadding(a.dp(14), 0, 0, 0); addView(mark(f), LinearLayout.LayoutParams(a.dp(24), a.dp(24))); addView(r, LinearLayout.LayoutParams(0, -2, 1f)) } else r
            a.col().apply { setBackgroundColor(a.th.card)
                addView(if (swipe != null && sel == null) SwipeRow(a, front, listOf(Swipe("Delete", RED) { swipe(f) })) else front)
                addView(View(a).apply { setBackgroundColor(a.th.sep) }, LinearLayout.LayoutParams(-1, 1).apply { leftMargin = a.dp(70) }) }
        } else l.asSequence().chunked(3).map { ch ->
            LinearLayout(a).apply { setPadding(a.dp(8), a.dp(4), a.dp(8), a.dp(4))
                for (i in 0..2) { val f = ch.getOrNull(i)
                    if (f == null) { addView(View(a), LinearLayout.LayoutParams(0, 1, 1f)); continue }
                    addView(a.col().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(a.dp(4), a.dp(6), a.dp(4), a.dp(6))
                        addView(FrameLayout(a).apply { addView(glyph(f, 84), FrameLayout.LayoutParams(a.dp(84), a.dp(84), Gravity.CENTER)); if (sel != null) addView(mark(f), FrameLayout.LayoutParams(a.dp(24), a.dp(24), Gravity.TOP or Gravity.END).apply { topMargin = a.dp(2) }) }, LinearLayout.LayoutParams(-1, a.dp(88)))
                        addView(a.text(f.name, 12f, lines = 2).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(4) })
                        addView(a.text(if (f.isDirectory) "${f.list()?.size ?: 0} items" else Fs.human(f.length()), 11f, a.th.sec, lines = 1).apply { gravity = Gravity.CENTER })
                        setOnClickListener { tap(f) }; long?.let { l2 -> setOnLongClickListener { l2(f); true } } }, LinearLayout.LayoutParams(0, -2, 1f)) } }
        }
    }
}

class RootScreen(a: Base) : Screen(a) {
    private val x = Acts(a); private var tab = 0; private var query = ""; private var gen = 0
    private lateinit var page: Page
    private val marks = HashMap<File, Sel>()

    override fun build(): View {
        page = Page(a, if (tab == 0) "Recents" else "Browse", this)
        page.dock(TabBar(a, listOf(R.drawable.i_history to "Recents", R.drawable.i_folder to "Browse"), tab) { tab = it; query = ""; a.rebuild(this); shown() }, a.dp(49))
        page.head.addView(a.search("Search", query) { q -> query = q.trim(); refresh() })
        return page
    }
    override fun shown() = refresh()

    private fun refresh() {
        val g = ++gen
        if (query.isNotEmpty()) Fs.io.execute { val r = Fs.find(Fs.phone, query) { g != gen }; if (g == gen) a.runOnUiThread { files(r, "Search", "No Results") } }
        else if (tab == 0) Fs.io.execute { val r = Fs.recents(listOfNotNull(Fs.phone, Fs.sd(a))); if (g == gen) a.runOnUiThread { files(r, "Recents", "No Recent Files") } }
        else browse()
    }
    private fun files(l: List<File>, from: String, none: String) = page.render {
        if (l.isEmpty()) page.body.addView(a.empty(none))
        else page.lazy(x.views(l, false, null, marks, from, { x.open(it, from) }, { x.menu(it, from) { refresh() } }, null))
    }
    private fun browse() = page.render {
        val b = page.body; val n = Fs.trash(a).size
        b.addView(a.header("Locations"))
        val rows = ArrayList<View>()
        fun loc(t: String, f: File) = rows.add(a.row(t, lead = a.icon(R.drawable.i_folder).apply { layoutParams = LinearLayout.LayoutParams(a.dp(26), a.dp(26)) }, chev = true) { a.push(FolderScreen(a, f, "Browse", t)) })
        loc("On My Phone", Fs.phone); loc("Downloads", Fs.downloads); Fs.sd(a)?.let { loc("SD Card", it) }
        rows.add(a.row("Recently Deleted", if (n > 0) "$n item${if (n > 1) "s" else ""}" else null, lead = a.icon(R.drawable.i_restore_from_trash).apply { layoutParams = LinearLayout.LayoutParams(a.dp(26), a.dp(26)) }, chev = true) { a.push(TrashScreen(a)) })
        b.addView(a.card(rows, 56))
        b.addView(a.note("Files are kept in Recently Deleted for 30 days."))
        if (a.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) b.addView(a.note("Allow storage access in Settings to see your files."))
    }
}

class FolderScreen(a: Base, val dir: File, private val back: String, private val title: String = dir.name, val pick: Pick? = null) : Screen(a) {
    private val x = Acts(a); private val prefs = a.getSharedPreferences("files", 0)
    private var sort = Sort.valueOf(prefs.getString("sort", "NAME")!!); private var grid = prefs.getBoolean("grid", false)
    private var selecting = false; private val sel = LinkedHashSet<File>(); private val marks = HashMap<File, Sel>()
    private var query = ""; private var gen = 0; private lateinit var page: Page; private val dockBtns = ArrayList<TextView>()

    override fun build(): View {
        page = Page(a, title, this, back); marks.clear(); dockBtns.clear()
        if (pick != null) {
            page.right(R.drawable.i_add) { x.newFolder(dir) { refresh() } }
            page.dock(a.text(pick.label, 17f, a.th.accent, true).apply { gravity = Gravity.CENTER; setOnClickListener { pick.fn(dir) } }, a.dp(52))
        } else {
            if (selecting) {
                page.right("Done") { selecting = false; sel.clear(); a.rebuild(this); refresh() }
                val bar = a.line(); fun b(t: String, red: Boolean = false, fn: (List<File>) -> Unit) = a.text(t, 16f, if (red) RED else a.th.accent).apply { gravity = Gravity.CENTER; dockBtns += this
                    setOnClickListener { if (sel.isNotEmpty()) fn(sel.toList()) } }.also { bar.addView(it, LinearLayout.LayoutParams(0, -1, 1f)) }
                b("Share") { x.share(it) }; b("Copy") { x.transferTo(it, false) { leave() } }; b("Move") { x.transferTo(it, true) { leave() } }
                b("Zip") { x.zip(it) { leave() } }; b("Delete", true) { x.delete(it) { leave() } }
                page.dock(bar, a.dp(49)); dim()
            } else {
                page.right(R.drawable.i_more_horiz) { menu() }
                page.right("Select", false) { selecting = true; a.rebuild(this); refresh() }
            }
        }
        page.head.addView(a.search("Search", query) { q -> query = q.trim(); refresh() })
        return page
    }
    private fun leave() { selecting = false; sel.clear(); a.rebuild(this); refresh() }
    private fun dim() = dockBtns.forEach { it.alpha = if (sel.isEmpty()) .4f else 1f }
    override fun shown() = refresh()
    override fun back(): Boolean { if (selecting) { leave(); return true }; return false }

    private fun menu() = a.sheet(null, listOf(
        Base.Act("New Folder") { x.newFolder(dir) { refresh() } },
        Base.Act(if (grid) "View as List" else "View as Icons") { grid = !grid; prefs.edit().putBoolean("grid", grid).apply(); refresh() },
        Base.Act("Sort by Name", on = sort == Sort.NAME) { sortBy(Sort.NAME) }, Base.Act("Sort by Kind", on = sort == Sort.KIND) { sortBy(Sort.KIND) },
        Base.Act("Sort by Date", on = sort == Sort.DATE) { sortBy(Sort.DATE) }, Base.Act("Sort by Size", on = sort == Sort.SIZE) { sortBy(Sort.SIZE) }))
    private fun sortBy(s: Sort) { sort = s; prefs.edit().putString("sort", s.name).apply(); refresh() }

    private fun refresh() {
        val g = ++gen
        if (query.isNotEmpty()) Fs.io.execute { val r = Fs.find(dir, query) { g != gen }; if (g == gen) a.runOnUiThread { show(r) } }
        else show(Fs.list(dir, sort).let { if (pick != null) it.filter { f -> f.isDirectory } else it })
    }
    private fun show(l: List<File>) = page.render {
        marks.clear()
        if (l.isEmpty()) page.body.addView(a.empty(if (query.isEmpty()) "Folder Is Empty" else "No Results"))
        else page.lazy(x.views(l, grid, if (selecting) sel else null, marks, title, { f ->
            if (selecting) { if (!sel.remove(f)) sel.add(f); marks[f]?.on = sel.contains(f); dim() } else x.open(f, title) },
            if (pick == null && !selecting) { f -> x.menu(f, title) { refresh() } } else null,
            if (pick == null && !grid) { f -> x.delete(listOf(f)) { refresh() } } else null))
    }
}

class TrashScreen(a: Base) : Screen(a) {
    private val x = Acts(a); private lateinit var page: Page
    override fun build(): View {
        page = Page(a, "Recently Deleted", this, "Browse")
        page.right("Delete All", false) { if (Fs.trash(a).isNotEmpty()) a.alert("Delete All", "These items will be deleted permanently.", "Delete", red = true) { x.run({ Fs.erase(a, Fs.trash(a)) }) { refresh() } } }
        return page
    }
    override fun shown() = refresh()
    private fun refresh() { page.render {
        val l = Fs.trash(a)
        if (l.isEmpty()) { page.body.addView(a.empty("No Recently Deleted Files")); return@render }
        page.body.addView(a.note("Files are deleted after 30 days."))
        page.lazy(l.asSequence().map { b ->
            val left = (30 - (System.currentTimeMillis() - b.at) / 86_400_000L).coerceAtLeast(1)
            val name = File(b.from).name
            val r = a.row(name, "$left day${if (left > 1) "s" else ""} left · ${Fs.human(Fs.size(b.file))}", lead = x.glyph(b.file, 40), click = {
                a.sheet(name, listOf(Base.Act("Recover") { x.run({ Fs.restore(a, b) }) { refresh() } }, Base.Act("Delete Now", red = true) { x.run({ Fs.erase(a, listOf(b)) }) { refresh() } })) })
            a.col().apply { setBackgroundColor(a.th.card)
                addView(SwipeRow(a, r, listOf(Swipe("Recover", BLUE) { this@TrashScreen.x.run({ Fs.restore(a, b) }) { refresh() } }, Swipe("Delete", RED) { this@TrashScreen.x.run({ Fs.erase(a, listOf(b)) }) { refresh() } })))
                addView(View(a).apply { setBackgroundColor(a.th.sep) }, LinearLayout.LayoutParams(-1, 1).apply { leftMargin = a.dp(70) }) }
        }) } }
}
