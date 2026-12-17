package xyz.pearos.contacts

import android.content.ContentUris
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.*
import android.text.TextUtils
import android.view.*
import android.widget.*
import java.text.Normalizer

private object NewItem; private object MyCard; private class Count(val n: Int)

class ListScreen(a: MainActivity, private val pick: Pick?, private val merge: Bundle?) : Screen(a) {
    private val act = a; private val th get() = a.th
    private var all = emptyList<Person>(); private var card: Pair<Long, String>? = null; private var denied = false; private var loaded = false
    private var q = ""; private var items = listOf<Any>(); private var sec = listOf<String>()
    private lateinit var lv: ListView; private lateinit var sticky: TextView; private lateinit var empty: TextView; private lateinit var idx: IndexBar
    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(i: Int) = items[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 3
        override fun getItemViewType(i: Int) = if (items[i] is String) 0 else if (items[i] is Count) 2 else 1
        override fun areAllItemsEnabled() = false
        override fun isEnabled(i: Int) = items[i] is Person || items[i] === MyCard || items[i] === NewItem
        override fun getView(i: Int, v: View?, p: ViewGroup): View {
            val x = items[i]
            return when (x) {
                is String -> ((v as? TextView) ?: header()).also { it.text = x }
                is Count -> ((v as? TextView) ?: a.text("", 17f, th.sec).apply { gravity = Gravity.CENTER; setPadding(0, a.dp(20), 0, a.dp(30)); layoutParams = AbsListView.LayoutParams(-1, -2) }).also { it.text = "${x.n} Contact${if (x.n == 1) "" else "s"}" }
                is Person -> ((v as? Row) ?: Row()).also { it.bind(x.name, x.thumb, false) }
                else -> ((v as? Row) ?: Row()).also { if (x === NewItem) it.bind("Create New Contact", null, true) else it.bind("My Card", null, false, card?.second?.takeIf { s -> s.isNotBlank() } ?: "Add your own details") }
            }
        }
    }

    private fun header() = a.text("", 13f, th.sec, true).apply { setBackgroundColor(th.bg); setPadding(a.dp(20), a.dp(4), 0, a.dp(4)); layoutParams = AbsListView.LayoutParams(-1, a.dp(28)); gravity = Gravity.CENTER_VERTICAL }

    private inner class Row : LinearLayout(a) {
        val av = Avatar(a); val nm = a.text("", 17f, lines = 1); val sub = a.text("", 13f, th.sec, lines = 1)
        init {
            gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(16), 0, a.dp(16), 0); layoutParams = AbsListView.LayoutParams(-1, a.dp(56))
            background = android.graphics.drawable.StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(th.press)); addState(intArrayOf(), ColorDrawable(th.card)) }
            addView(av, LayoutParams(a.dp(40), a.dp(40)).apply { rightMargin = a.dp(14) })
            addView(a.col().apply { gravity = Gravity.CENTER_VERTICAL; addView(nm); addView(sub) }, LayoutParams(0, -2, 1f))
            addView(View(a).apply { setBackgroundColor(th.sep) }, LayoutParams(0, 0))
        }
        fun bind(name: String, thumb: String?, plus: Boolean, s: String? = null) {
            nm.text = name; nm.setTextColor(if (plus) th.accent else th.label); sub.text = s ?: ""; sub.visibility = if (s == null) GONE else VISIBLE
            if (plus) av.set("", null) else av.set(name, thumb)
        }
        private val line = android.graphics.Paint().apply { color = th.sep }
        override fun dispatchDraw(c: android.graphics.Canvas) { super.dispatchDraw(c); c.drawRect(a.dp(70).toFloat(), height - 1f, width.toFloat(), height.toFloat(), line) }
    }

    override fun build(): View {
        val root = a.col().apply { setBackgroundColor(th.bg) }
        val spacer = View(a)
        val title = a.text(if (pick != null || merge != null) "Choose Contact" else "Contacts", 34f, bold = true).apply { setPadding(a.dp(20), 0, 0, 0) }
        val bar = a.line().apply { addView(title, LinearLayout.LayoutParams(0, -2, 1f)) }
        if (pick != null || merge != null) bar.addView(a.text("Cancel", color = th.accent).apply { setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10)); tap { act.finish() } })
        else {
            bar.addView(a.icon(R.drawable.i_more_horiz).apply { setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10)); tap { more() } }, LinearLayout.LayoutParams(a.dp(44), a.dp(44)))
            bar.addView(a.icon(R.drawable.i_add).apply { setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10)); tap { newContact() } }, LinearLayout.LayoutParams(a.dp(44), a.dp(44)).apply { rightMargin = a.dp(6) })
        }
        root.addView(spacer); root.addView(bar, LinearLayout.LayoutParams(-1, a.dp(52)))
        root.addView(a.search("Search", q) { q = it; refilter() }.apply { (layoutParams as LinearLayout.LayoutParams).topMargin = a.dp(4) })
        lv = ListView(a).apply { divider = null; dividerHeight = 0; selector = ColorDrawable(0); isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; clipToPadding = false; this.adapter = this@ListScreen.adapter; setBackgroundColor(th.card)
            setOnItemClickListener { _, _, i, _ -> click(items[i]) } }
        sticky = header().apply { layoutParams = FrameLayout.LayoutParams(-1, a.dp(28)); visibility = View.GONE }
        empty = a.text("", 17f, th.sec).apply { gravity = Gravity.CENTER; setPadding(a.dp(30), a.dp(60), a.dp(30), 0); visibility = View.GONE; setOnClickListener { if (denied) act.ask() } }
        idx = IndexBar(a, th.accent) { l -> items.indexOf(l).takeIf { it >= 0 }?.let { lv.setSelectionFromTop(it, 0) } }
        // after sticky exists: setOnScrollListener calls onScroll at once
        lv.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(v: AbsListView, s: Int) { if (s != AbsListView.OnScrollListener.SCROLL_STATE_IDLE) a.hideKeyboard() }
            override fun onScroll(v: AbsListView, first: Int, vis: Int, total: Int) = stick(first) })
        val f = FrameLayout(a); f.addView(lv, -1, -1); f.addView(sticky); f.addView(empty, -1, -1); f.addView(idx, FrameLayout.LayoutParams(a.dp(22), -1, Gravity.END).apply { topMargin = a.dp(8); bottomMargin = a.dp(8) })
        root.addView(f, LinearLayout.LayoutParams(-1, 0, 1f))
        root.setOnApplyWindowInsetsListener { _, i ->
            spacer.layoutParams = LinearLayout.LayoutParams(-1, i.systemWindowInsetTop); lv.setPadding(0, 0, 0, i.systemWindowInsetBottom); idx.setPadding(0, 0, 0, i.systemWindowInsetBottom); i }
        root.post { root.requestApplyInsets() }
        refilter(); return root
    }

    override fun shown() = reload()

    fun reload() = act.io.execute {
        val ok = act.has(android.Manifest.permission.READ_CONTACTS)
        val l = if (ok) try { Store.list(a) } catch (e: Exception) { all } else emptyList()
        val c = if (ok && pick == null) try { Store.myCard(a) } catch (e: Exception) { null } else null
        a.runOnUiThread { all = l; card = c; denied = !ok; loaded = true; refilter() }
    }

    private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).filter { it.isLetterOrDigit() || it == ' ' }.lowercase()

    private fun refilter() {
        if (!::lv.isInitialized) return
        val n = norm(q).trim(); val dg = q.filter { it.isDigit() || it == '+' }
        val src = if (n.isEmpty() && dg.isEmpty()) all else all.filter { it.plain.contains(n) && n.isNotEmpty() || dg.length >= 2 && it.digits.contains(dg) }
        val out = ArrayList<Any>(); val s = ArrayList<String>()
        fun add(x: Any, sc: String) { out += x; s += sc }
        if (merge != null && q.isEmpty()) add(NewItem, "")
        if (pick == null && merge == null && q.isEmpty() && !denied && loaded) add(MyCard, "")
        val g = sortedMapOf<String, MutableList<Person>>(compareBy({ it == "#" }, { it }))
        src.forEach { g.getOrPut(it.section) { ArrayList() } += it }
        for ((k, v) in g) { add(k, k); v.forEach { add(it, k) } }
        if (pick == null && merge == null && src.isNotEmpty() && q.isEmpty()) add(Count(src.size), "")
        items = out; sec = s; adapter.notifyDataSetChanged()
        idx.letters = if (q.isEmpty()) g.keys.toList() else emptyList()
        empty.visibility = if (src.isEmpty() && loaded) View.VISIBLE else View.GONE
        empty.text = if (denied) "Contacts access is off.\nTap to allow it." else if (q.isNotEmpty()) "No Results" else "No Contacts"
        lv.post { stick(lv.firstVisiblePosition) }
    }

    private fun stick(first: Int) {
        val l = sec.getOrNull(first).orEmpty()
        if (l.isEmpty()) { sticky.visibility = View.GONE; return }
        sticky.visibility = View.VISIBLE; sticky.text = l
        val nx = lv.getChildAt(1); sticky.translationY = if (items.getOrNull(first + 1) is String && nx != null) minOf(0, nx.top - sticky.height).toFloat() else 0f
    }

    private fun click(x: Any) {
        when {
            x === NewItem -> newContact()
            x === MyCard -> card?.let { a.push(DetailScreen(act, it.first, true)) } ?: a.push(EditScreen(act, Detail(0, "", true, "", false, null)), true, true)
            x is Person -> when {
                merge != null -> act.io.execute { val d = Store.detail(a, x.id); a.runOnUiThread { if (d != null) a.push(EditScreen(act, act.prefill(d, merge)), true, true) } }
                pick == null -> a.push(DetailScreen(act, x.id, false))
                pick.mime == null -> act.finishWith(x.uri)
                else -> act.io.execute {
                    val r = Store.rows(a, x.id, pick.mime)
                    val base = when (pick.mime) { Phone.CONTENT_ITEM_TYPE -> Phone.CONTENT_URI; Email.CONTENT_ITEM_TYPE -> Email.CONTENT_URI; else -> StructuredPostal.CONTENT_URI }
                    a.runOnUiThread {
                        if (r.isEmpty()) a.alert("No ${if (pick.mime == Phone.CONTENT_ITEM_TYPE) "Phone Number" else if (pick.mime == Email.CONTENT_ITEM_TYPE) "Email Address" else "Address"}", "${x.name} has none saved.", cancel = false)
                        else if (r.size == 1) act.finishWith(ContentUris.withAppendedId(base, r[0].first))
                        else a.sheet(x.name, r.map { Base.Act(it.second) { act.finishWith(ContentUris.withAppendedId(base, it.first)) } }) } }
            }
        }
    }

    private fun newContact() = a.push(EditScreen(act, Detail(0, "", false, "", false, null)), true, true)

    private fun more() = a.sheet(null, listOf(Base.Act("Import vCard…") {
        act.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/x-vcard", "text/vcard", "text/directory", "application/octet-stream")), 7) }))
}
