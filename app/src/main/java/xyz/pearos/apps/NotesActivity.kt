package xyz.pearos.apps

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

class NotesActivity : Base() {
    override fun accent(night: Boolean) = if (night) 0xFFFFD60A.toInt() else 0xFFDFA000.toInt()
    override fun home(): Screen = FolderScreen(this)
    override fun onCreate(s: android.os.Bundle?) { super.onCreate(s); safe { Notes.emptyTrash(this, System.currentTimeMillis() - 30 * 86_400_000L) }; push(NoteList(this, Notes.ALL, "All Notes"), false) }
}

class FolderScreen(a: Base) : Screen(a) {
    private lateinit var p: Page
    override fun build(): View { p = Page(a, "Folders", this); p.right("New Folder", false) { edit(null) }; return p }
    private fun edit(f: Folder?) = a.alert(if (f == null) "New Folder" else "Rename Folder", input = f?.name ?: "", hint = "Name", ok = "Save") { if (it.isNotEmpty()) { a.safe { Notes.saveFolder(a, f?.id ?: 0, it) }; shown() } }
    override fun shown() { a.safe { p.render {
        fun r(i: Int, n: String, c: Long, id: Long) = a.row(n, value = "$c", lead = a.icon(i), chev = true) { a.push(NoteList(a, id, n)) }
        p.body.addView(a.card(listOf(r(R.drawable.i_folder, "All Notes", Notes.count(a, false), Notes.ALL)) + Notes.folders(a).map { f -> val v = r(R.drawable.i_folder, f.name, f.n.toLong(), f.id)
            if (f.id == Notes.MAIN) v else SwipeRow(a, v, listOf(Swipe("Rename", GREY) { edit(f) }, Swipe("Delete", RED) { a.alert("Delete “${f.name}”?", "Its notes move to Recently Deleted.", "Delete", true) { a.safe { Notes.deleteFolder(a, f.id) }; shown() } })) }, 54))
        p.body.addView(a.card(listOf(r(R.drawable.i_delete, "Recently Deleted", Notes.count(a, true), Notes.TRASH))))
    } } }
}

fun moveSheet(a: Base, id: Long, cur: Long, done: (Long) -> Unit) = a.sheet("Move to Folder", Notes.folders(a).map { f -> Base.Act(f.name, on = f.id == cur) { a.safe { Notes.move(a, id, f.id); done(f.id) } } })

class NoteList(a: Base, private val folder: Long, private val name: String) : Screen(a) {
    private lateinit var p: Page; private var q = ""; private val trash = folder == Notes.TRASH
    override fun build(): View {
        p = Page(a, name, this, "Folders"); p.head.addView(a.search("Search", q) { q = it; shown() })
        if (trash) p.right("Empty", false) { a.alert("Delete All?", "These notes will be gone for good.", "Delete", true) { a.safe { Notes.emptyTrash(a) }; shown() } }
        else p.right(R.drawable.i_edit) { a.push(NoteScreen(a, 0, if (folder > 0) folder else Notes.MAIN, false)) }
        return p
    }
    private fun plain(s: String) = s.lineSequence().map { l -> NoteEditor.PRE.find { l.startsWith(it) }?.let { l.drop(2) } ?: l }.filter { it.isNotBlank() }
    override fun shown() { a.safe { p.render {
        val l = Notes.list(a, folder, q)
        if (trash) p.body.addView(a.note("Notes are deleted for good after 30 days."))
        if (l.isEmpty()) p.body.addView(a.empty(if (q.isBlank()) "No Notes" else "No Results"))
        fun one(n: NoteHead): View { val t = plain(n.head).take(2).toList(); val day = if (DateUtils.isToday(n.updated)) Clock.time(a, n.updated) else DateUtils.formatDateTime(a, n.updated, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL)
            val r = a.row(t.getOrElse(0) { "New Note" }, "$day  ${t.getOrElse(1) { "No additional text" }}") { if (trash) a.sheet(t.getOrNull(0), listOf(Base.Act("Recover") { recover(n) }, Base.Act("Delete for Good", true) { erase(n) })) else a.push(NoteScreen(a, n.id, n.folder, n.pinned)) }
            ((r.getChildAt(0) as LinearLayout).getChildAt(0) as android.widget.TextView).setTypeface(null, 1); r.minimumHeight = a.dp(64)
            return SwipeRow(a, r, if (trash) listOf(Swipe("Recover", BLUE) { recover(n) }, Swipe("Delete", RED) { erase(n) }) else listOf(Swipe(if (n.pinned) "Unpin" else "Pin", ORANGE) { a.safe { Notes.pin(a, n.id, !n.pinned) }; shown() }, Swipe("Move", 0xFF5856D6.toInt()) { moveSheet(a, n.id, n.folder) { shown() } }, Swipe("Delete", RED) { a.safe { Notes.trash(a, n.id) }; shown() })) }
        val (pin, rest) = l.partition { it.pinned && !trash }
        if (pin.isNotEmpty()) { p.body.addView(a.header("Pinned")); p.body.addView(a.card(pin.map(::one))); if (rest.isNotEmpty()) p.body.addView(a.header("Notes")) }
        // cards of 20 keep long lists lazy
        p.lazy(rest.chunked(20).asSequence().map { c -> a.card(c.map(::one)) })
    } } }
    private fun recover(n: NoteHead) { a.safe { Notes.restore(a, n.id) }; shown() }
    private fun erase(n: NoteHead) = a.alert("Delete for Good?", ok = "Delete", red = true) { a.safe { Notes.erase(a, n.id) }; shown() }
}

class NoteScreen(a: Base, private var id: Long, private var folder: Long, private var pinned: Boolean) : Screen(a) {
    private var ed: NoteEditor? = null; private var dirty = false; private var gone = false; private var first = true; private var sel = -1
    /** Text that could not be saved yet; survives a rebuild. */
    private var kept: Pair<String, String>? = null
    private val h = Handler(Looper.getMainLooper()); private val auto = Runnable { save() }

    override fun build(): View {
        val p = Page(a, "", this, "Notes", false); val e = NoteEditor(a); ed = null
        val loaded = kept ?: if (id == 0L) "" to "" else a.safe { Notes.body(a, id) to Notes.styles(a, id) }
        if (loaded == null) { gone = true; p.body.addView(a.empty("This note could not be opened.")); return p }
        e.load(loaded.first, loaded.second); e.setPadding(a.dp(20), a.dp(4), a.dp(20), a.dp(60)); e.minHeight = a.resources.displayMetrics.heightPixels * 2 / 3; ed = e
        if (sel in 0..e.length()) e.setSelection(sel)
        e.onEdit = { dirty = true; h.removeCallbacks(auto); h.postDelayed(auto, 800) }
        p.body.addView(e, LinearLayout.LayoutParams(-1, -2))
        p.right(R.drawable.i_more_horiz) { menu() }
        p.right("Done") { a.hideKeyboard(); save() }
        val bar = a.line().apply { setPadding(a.dp(6), 0, a.dp(6), 0) }; val marks = ArrayList<Pair<ImageView, Int>>()
        fun b(i: Int, bit: Int, fn: () -> Unit) { val v = a.icon(i, a.th.label).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE; setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10)); tap(fn) }; if (bit != 0) marks += v to bit; bar.addView(v, LinearLayout.LayoutParams(0, a.dp(44), 1f)) }
        b(R.drawable.i_checklist, 0) { e.list("☐ ") }; b(R.drawable.i_format_list_bulleted, 0) { e.list("• ") }
        b(R.drawable.i_format_bold, NoteEditor.B) { e.toggle(NoteEditor.B) }; b(R.drawable.i_format_italic, NoteEditor.I) { e.toggle(NoteEditor.I) }; b(R.drawable.i_format_underlined, NoteEditor.U) { e.toggle(NoteEditor.U) }; b(R.drawable.i_strikethrough_s, NoteEditor.S) { e.toggle(NoteEditor.S) }
        b(R.drawable.i_keyboard_hide, 0) { a.hideKeyboard() }
        e.onStyle = { m -> marks.forEach { (v, bit) -> v.imageTintList = android.content.res.ColorStateList.valueOf(if (m and bit != 0) a.th.accent else a.th.label) } }
        p.dock(bar, a.dp(48)); if (first && id == 0L) a.showKeyboard(e); first = false
        return p
    }

    /** New notes get a row on the first save with text, and lose it again if left blank. */
    private fun save(): Boolean {
        h.removeCallbacks(auto); val e = ed ?: return true; if (gone || !dirty) return true
        val t = e.text.toString(); if (id == 0L && t.isBlank()) return true
        kept = t to e.styles()
        return a.safe { id = Notes.save(a, id, folder, t, kept!!.second); dirty = false; kept = null; true } ?: false
    }
    override fun hidden() { sel = ed?.selectionStart ?: -1; save() }
    override fun back(): Boolean { if (!save()) return true // stay here, the text is still on screen
        if (!gone && id != 0L && ed?.text?.isBlank() == true) { a.safe { Notes.erase(a, id) }; gone = true }; return false }
    private fun menu() { if (!save()) return; val saved = id != 0L
        a.sheet(null, (if (saved) listOf(Base.Act(if (pinned) "Unpin" else "Pin") { a.safe { Notes.pin(a, id, !pinned); pinned = !pinned } }, Base.Act("Move to Folder") { moveSheet(a, id, folder) { folder = it } },
            Base.Act("Share") { a.safe { a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, ed!!.text.toString()), null)) } }) else emptyList()) +
            Base.Act("Delete", true) { if (saved) a.safe { Notes.trash(a, id) }; gone = true; a.pop(this) }) }
}
