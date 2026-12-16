package xyz.pearos.messages

import android.Manifest.permission.READ_SMS
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.net.Uri
import android.text.InputType
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.text.format.Formatter
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.util.Log
import android.util.LruCache
import android.view.*
import android.widget.*
import androidx.recyclerview.widget.*
import java.util.Calendar
import java.util.concurrent.Executors

private fun days(ms: Long): Int {
    fun mid(t: Long) = Calendar.getInstance().apply { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0) }.timeInMillis
    return Math.round((mid(System.currentTimeMillis()) - mid(ms)) / 864e5).toInt()
}
private fun View.time(ms: Long) = DateFormat.getTimeFormat(context).format(ms)
private fun View.day(ms: Long) = when (days(ms)) { 0 -> "Today"; 1 -> "Yesterday"; in 2..6 -> DateFormat.format("EEEE", ms).toString()
    else -> DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL) }

private class H(v: View) : RecyclerView.ViewHolder(v)
private fun recycler(a: MainActivity) = RecyclerView(a).apply { clipToPadding = false; layoutManager = LinearLayoutManager(a); (itemAnimator as DefaultItemAnimator).supportsChangeAnimations = false; overScrollMode = View.OVER_SCROLL_NEVER }
private fun <T> diff(old: List<T>, new: List<T>, same: (T, T) -> Boolean) = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
    override fun getOldListSize() = old.size; override fun getNewListSize() = new.size
    override fun areItemsTheSame(o: Int, n: Int) = same(old[o], new[n]); override fun areContentsTheSame(o: Int, n: Int) = old[o] == new[n]
})

// ---------------------------------------------------------------- conversation list

private data class Line(val c: Conv, val title: String, val contact: Contact)

class ListScreen(a: MainActivity) : Screen(a) {
    private var lines = emptyList<Line>(); private var q = ""; private var loaded = false
    private val rv = recycler(a); private val head = a.col()
    private val banner = a.col().apply { background = fill(t.accent, a.dpf(14f)); setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12)); springy { a.askDefault() }
        addView(a.tv(16f, Color.WHITE, "Set as Default", true)); addView(a.tv(13f, 0xE6FFFFFF.toInt(), "Make Messages your SMS app to receive, reply and delete.")) }
    private val note = a.tv(15f, t.sec).apply { gravity = Gravity.CENTER; setPadding(a.dp(32), a.dp(60), a.dp(32), a.dp(8)) }
    private val allow = a.tv(17f, t.accent, "Only show my messages").apply { gravity = Gravity.CENTER; setPadding(0, a.dp(12), 0, a.dp(12)); springy { a.askRead() } }
    private val bar = FrameLayout(a); private val small = a.tv(17f, t.label, "Messages", true).apply { gravity = Gravity.CENTER; alpha = 0f }
    private val barBg = FrameLayout(a).apply { setBackgroundColor(t.bg); alpha = 0f; addView(View(a).apply { setBackgroundColor(t.sep) }, fl(-1, 1, Gravity.BOTTOM)) }
    private val ad = object : RecyclerView.Adapter<H>() {
        override fun getItemCount() = lines.size + 1
        override fun getItemViewType(p: Int) = if (p == 0) 0 else 1
        override fun onCreateViewHolder(p: ViewGroup, ty: Int) = if (ty == 0) H(head).apply { setIsRecyclable(false) } else H(Cell())
        override fun onBindViewHolder(h: H, p: Int) { if (p > 0) (h.itemView as Cell).bind(lines[p - 1]) }
    }
    private inner class Cell : FrameLayout(a) {
        lateinit var l: Line
        val dot = View(a).apply { background = fill(t.accent, a.dpf(6f)) }; val av = Avatar(a)
        val name = a.tv(17f, t.label, bold = true, lines = 1); val date = a.tv(15f, t.sec, lines = 1); val sn = a.tv(15f, t.sec, lines = 2)
        init {
            layoutParams = RecyclerView.LayoutParams(-1, a.dp(78)); background = pressBg(t.press)
            addView(dot, fl(a.dp(11), a.dp(11), Gravity.CENTER_VERTICAL) { leftMargin = a.dp(7) })
            addView(av, fl(a.dp(48), a.dp(48), Gravity.CENTER_VERTICAL) { leftMargin = a.dp(24) })
            addView(a.col().apply {
                addView(a.row().apply { addView(name, lp(0, -2, 1f)); addView(date, lp(-2, -2) { leftMargin = a.dp(8) }) })
                addView(sn, lp(-1, -2) { topMargin = a.dp(1) })
            }, fl(-1, -2) { leftMargin = a.dp(84); rightMargin = a.dp(16); topMargin = a.dp(8) })
            addView(View(a).apply { setBackgroundColor(t.sep) }, fl(-1, 1, Gravity.BOTTOM) { leftMargin = a.dp(84) })
            setOnClickListener { a.openThread(l.c.id) }
            setOnLongClickListener { confirm(l); true }
        }
        fun bind(x: Line) {
            l = x; name.text = x.title; sn.text = x.c.snippet; av.set(x.contact); dot.visibility = if (x.c.unread) VISIBLE else INVISIBLE
            date.text = if (days(x.c.date) == 0) time(x.c.date) else day(x.c.date)
        }
    }

    init {
        val f = EditText(a).apply { hint = "Search"; setHintTextColor(t.sec); setTextColor(t.label); textSize = 17f; background = null; setPadding(0, 0, 0, 0); setSingleLine()
            imeOptions = EditorInfoSearch; onText { q = it.trim(); refresh() } }
        head.layoutParams = RecyclerView.LayoutParams(-1, -2)
        head.addView(a.tv(34f, t.label, "Messages", true).apply { setPadding(a.dp(20), a.dp(2), a.dp(20), a.dp(8)) })
        head.addView(a.row().apply { background = fill(t.field, a.dpf(12f)); setPadding(a.dp(10), 0, a.dp(10), 0)
            addView(a.icon(R.drawable.i_search, t.sec), lp(a.dp(22), a.dp(22))); addView(f, lp(-1, -1) { leftMargin = a.dp(6) }) }, lp(-1, a.dp(40)) { setMargins(a.dp(16), 0, a.dp(16), a.dp(8)) })
        head.addView(banner, lp(-1, -2) { setMargins(a.dp(16), a.dp(4), a.dp(16), a.dp(8)) }); head.addView(note, lp(-1, -2)); head.addView(allow, lp(-1, -2))
        rv.adapter = ad; addView(rv, fl(-1, -1))
        addView(barBg); addView(bar)
        bar.addView(small, fl(-1, -1))
        bar.addView(a.icon(R.drawable.i_edit, t.accent).apply { contentDescription = "New message"; springy { a.push(ComposeScreen(a, null)) } }, fl(a.dp(48), -1, Gravity.END) { rightMargin = a.dp(6) })
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() { override fun onScrolled(r: RecyclerView, x: Int, y: Int) {
            val o = if ((r.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition() > 0) 999 else a.dp(0) - head.top + rv.paddingTop
            val p = ((o - a.dp(30)) / a.dpf(20f)).coerceIn(0f, 1f); barBg.alpha = p; small.alpha = p
        } })
        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            val red = Paint().apply { color = RED }; val wt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = a.dpf(17f); textAlign = Paint.Align.CENTER }
            override fun getSwipeDirs(r: RecyclerView, h: RecyclerView.ViewHolder) = if (h.itemView is Cell) super.getSwipeDirs(r, h) else 0
            override fun onMove(r: RecyclerView, x: RecyclerView.ViewHolder, y: RecyclerView.ViewHolder) = false
            override fun onSwiped(h: RecyclerView.ViewHolder, d: Int) { val p = h.adapterPosition; confirm((h.itemView as Cell).l); if (p >= 0) ad.notifyItemChanged(p) }
            override fun onChildDraw(c: Canvas, r: RecyclerView, h: RecyclerView.ViewHolder, dx: Float, dy: Float, s: Int, on: Boolean) {
                val v = h.itemView
                if (dx < 0) { c.save(); c.clipRect(v.right + dx, v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat()); c.drawPaint(red); c.drawText("Delete", v.right - a.dpf(44f), (v.top + v.bottom) / 2f + a.dpf(6f), wt); c.restore() }
                super.onChildDraw(c, r, h, dx, dy, s, on)
            }
        }).attachToRecyclerView(rv)
    }

    private fun confirm(l: Line) {
        if (!a.isDefault()) return a.sheet("Only the default SMS app can delete messages.", Act("Set as Default") { a.askDefault() })
        a.sheet("Delete the conversation with ${l.title}? This can't be undone.", Act("Delete", true) {
            bg { val ok = runCatching { Store.deleteThread(a, l.c.id) }.getOrDefault(false); ui { if (!ok) a.toast("Couldn't delete the conversation."); refresh() } }
        })
    }

    override fun insets(top: Int, bottom: Int) {
        bar.layoutParams = fl(-1, a.dp(44)) { topMargin = top }; barBg.layoutParams = fl(-1, top + a.dp(44))
        rv.setPadding(0, top + a.dp(44), 0, bottom + a.dp(16))
    }

    override fun refresh() {
        val read = a.granted(READ_SMS); val query = q
        banner.visibility = if (a.isDefault()) GONE else VISIBLE
        allow.visibility = if (read) GONE else VISIBLE
        if (!read) { note.visibility = VISIBLE; note.text = "Messages needs access to your SMS."; return show(emptyList()) }
        bg {
            val all = try { Store.conversations(a) } catch (e: Exception) { Log.e(TAG, "list", e); ui { note.visibility = VISIBLE; note.text = "Couldn't read messages: ${e.message}" }; return@bg }
            fun lines(l: List<Conv>) = l.map { Line(it, Store.title(it.addrs), Store.cached(it.addrs[0])) }
            if (!loaded && query.isEmpty()) { val l = lines(all); ui { if (q == query) show(l) } } // names follow
            loaded = true
            all.forEach { c -> c.addrs.forEach { Store.contact(a, it) } }
            var l = lines(all)
            if (query.isNotEmpty()) {
                val hits = Store.search(a, query)
                l = l.mapNotNull { x -> hits[x.c.id]?.let { b -> val i = b.indexOf(query, ignoreCase = true); x.copy(c = x.c.copy(snippet = if (i > 40) "…" + b.substring(i - 30) else b)) }
                    ?: x.takeIf { (x.title + " " + x.c.addrs.joinToString(" ")).contains(query, true) || x.c.snippet.contains(query, true) } }
            }
            ui { if (q == query) { note.visibility = if (l.isEmpty()) VISIBLE else GONE; note.text = if (query.isEmpty()) "No Messages" else "No Results"; show(l) } }
        }
    }
    private fun show(l: List<Line>) {
        val d = diff(lines, l) { x, y -> x.c.id == y.c.id }; lines = l
        val atTop = !rv.canScrollVertically(-1)
        d.dispatchUpdatesTo(object : ListUpdateCallback { // row 0 is the header
            override fun onInserted(p: Int, n: Int) = ad.notifyItemRangeInserted(p + 1, n)
            override fun onRemoved(p: Int, n: Int) = ad.notifyItemRangeRemoved(p + 1, n)
            override fun onMoved(f: Int, to: Int) = ad.notifyItemMoved(f + 1, to + 1)
            override fun onChanged(p: Int, n: Int, o: Any?) = ad.notifyItemRangeChanged(p + 1, n)
        })
        if (atTop) rv.scrollToPosition(0)
    }
}
private const val EditorInfoSearch = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI

// ---------------------------------------------------------------- new message

class ComposeScreen(a: MainActivity, private val body: String?) : Screen(a) {
    private var items = emptyList<Triple<String, String, String>>(); private var n = 0
    private val rv = recycler(a); private val top = a.col()
    private val to = EditText(a).apply { setTextColor(t.label); textSize = 17f; background = null; setSingleLine(); hint = "Name or number"; setHintTextColor(t.sec); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; onText { refresh() } }
    private val ad = object : RecyclerView.Adapter<H>() {
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(p: ViewGroup, ty: Int) = H(a.col().apply {
            layoutParams = RecyclerView.LayoutParams(-1, -2); background = pressBg(t.press); setPadding(a.dp(20), a.dp(9), a.dp(20), a.dp(9))
            addView(a.tv(17f, t.label, bold = true, lines = 1)); addView(a.tv(14f, t.sec, lines = 1)) })
        override fun onBindViewHolder(h: H, p: Int) { val (name, num, type) = items[p]; val v = h.itemView as LinearLayout
            (v.getChildAt(0) as TextView).text = name; (v.getChildAt(1) as TextView).text = "$type  $num"; v.setOnClickListener { a.openAddr(num, body) } }
    }
    init {
        top.setBackgroundColor(t.bg)
        top.addView(FrameLayout(a).apply {
            addView(a.tv(17f, t.label, "New Message", true).apply { gravity = Gravity.CENTER }, fl(-1, -1))
            addView(a.tv(17f, t.accent, "Cancel").apply { gravity = Gravity.CENTER; setPadding(a.dp(16), 0, a.dp(16), 0); setOnClickListener { a.pop() } }, fl(-2, -1, Gravity.END))
        }, lp(-1, a.dp(44)))
        top.addView(a.row().apply { setPadding(a.dp(20), 0, a.dp(16), 0); addView(a.tv(17f, t.sec, "To:")); addView(to, lp(-1, -1) { leftMargin = a.dp(6) }) }, lp(-1, a.dp(48)))
        top.addView(View(a).apply { setBackgroundColor(t.sep) }, lp(-1, 1))
        rv.adapter = ad; addView(rv, fl(-1, -1)); addView(top, fl(-1, -2)); a.showIme(to)
    }
    override fun insets(top: Int, bottom: Int) { this.top.setPadding(0, top, 0, 0); rv.setPadding(0, top + a.dp(96), 0, bottom) }
    override fun refresh() {
        val q = to.text.toString().trim(); val my = ++n
        bg {
            val l = Store.findContacts(a, q)
            val typed = q.filter { it !in " -()." }
            val own = if (typed.length >= 3 && typed.matches(Regex("\\+?[0-9*#]+")) || q.matches(Regex("\\S+@\\S+\\.\\S+"))) listOf(Triple(q, typed, "Send to")) else emptyList()
            ui { if (my == n) { items = own + l; ad.notifyDataSetChanged() } }
        }
    }
}

// ---------------------------------------------------------------- thread

private data class Row(val m: Msg, val header: String?, val name: String?, val tail: Boolean, val gap: Boolean, val status: String?, val color: Int)

class ThreadScreen(a: MainActivity, var id: Long, private var addrs: List<String>, private var pre: String?) : Screen(a) {
    private var rows = emptyList<Row>(); private var limit = 200; private var first = true; private var sub = -1; private var subSet = false; private val pop = HashSet<Long>()
    private var topPad = 0; private var botPad = 0
    private val rv = recycler(a).apply { (layoutManager as LinearLayoutManager).stackFromEnd = true }
    private val bar = FrameLayout(a).apply { setBackgroundColor(t.bg and 0x00FFFFFF or (0xF2 shl 24)); isClickable = true }
    private val av = Avatar(a); private val name = a.tv(13f, t.label, lines = 1)
    private val call = a.icon(R.drawable.i_call, t.accent).apply { contentDescription = "Call"; springy { runCatching { a.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", addrs[0], null))) } } }
    private val glass = Glass(a, t.bg); private val inner = a.row(Gravity.BOTTOM)
    private val edit = EditText(a).apply { setTextColor(t.label); setHintTextColor(t.sec); hint = "Text Message"; textSize = 17f; background = null; maxLines = 5; setPadding(0, a.dp(10), 0, a.dp(10))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT; onText { sendState() } }
    private val send = a.icon(R.drawable.i_arrow_upward, Color.WHITE).apply { contentDescription = "Send"; springy { send() } }
    private val sim = a.tv(13f, t.label, bold = true).apply { gravity = Gravity.CENTER; background = fill(t.press, a.dpf(14f)); setPadding(a.dp(10), 0, a.dp(10), 0); springy { pickSim() } }
    private val blocked = a.tv(15f, t.sec).apply { gravity = Gravity.CENTER; setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12)) }

    private val ad = object : RecyclerView.Adapter<H>() {
        override fun getItemCount() = rows.size
        override fun onCreateViewHolder(p: ViewGroup, ty: Int) = H(Cell())
        override fun onBindViewHolder(h: H, p: Int) = (h.itemView as Cell).bind(rows[p])
    }

    private inner class Cell : LinearLayout(a) {
        lateinit var r: Row
        val header = a.tv(12f, t.sec).apply { gravity = Gravity.CENTER; setPadding(0, a.dp(14), 0, a.dp(8)) }
        val who = a.tv(12f, t.sec, lines = 1).apply { setPadding(a.dp(18), 0, 0, a.dp(2)) }
        val text = a.tv(17f, t.label).apply { maxWidth = (resources.displayMetrics.widthPixels * .72f).toInt() }
        val media = a.col(); val bub = a.col(); val line = a.row()
        val err = a.icon(R.drawable.i_error, RED).apply { setOnClickListener { retry(r.m) } }
        val status = a.tv(11f, t.sec).apply { setPadding(a.dp(8), a.dp(3), a.dp(8), a.dp(2)) }
        init {
            orientation = VERTICAL; layoutParams = RecyclerView.LayoutParams(-1, -2); setPadding(a.dp(10), 0, a.dp(10), 0); clipChildren = false
            addView(header, lp(-1, -2)); addView(who); bub.addView(media); bub.addView(text); line.addView(bub, lp(-2, -2)); line.addView(err, lp(a.dp(30), a.dp(30))); addView(line, lp(-1, -2)); addView(status, lp(-1, -2))
            bub.setOnLongClickListener { menu(); true }; text.setOnLongClickListener { menu(); true }
            val tap = OnClickListener { if (r.m.state == S.MMS_WAITING) getMms(r.m) else if (r.m.state == S.FAILED) retry(r.m) }
            bub.setOnClickListener(tap); status.setOnClickListener(tap)
        }
        private fun menu() {
            val mm = text.movementMethod; if (mm != null) text.movementMethod = null // otherwise lifting the finger also opens a link
            val m = r.m; val l = ArrayList<Act>()
            if (m.body.isNotEmpty()) l += Act("Copy") { a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("message", m.body)) }
            if (m.state == S.FAILED && !m.mms) l += Act("Try Again") { retry(m) }
            l += Act("Delete", true) { confirmDelete(m) }
            val s = Store.sims(a).let { sims -> if (sims.size > 1) sims.find { it.subscriptionId == m.sub }?.let { " · ${it.displayName}" } else null }.orEmpty()
            a.sheet("${day(m.date)} ${time(m.date)}$s", *l.toTypedArray())
            if (mm != null) postDelayed({ if (r.m === m) { text.movementMethod = mm; text.isLongClickable = true } }, 1500)
        }
        fun bind(x: Row) {
            r = x; val m = x.m; val o = m.out; val side = if (o) Gravity.END else Gravity.START
            header.visibility = if (x.header != null) VISIBLE else GONE; header.text = x.header
            who.visibility = if (x.name != null) VISIBLE else GONE; who.text = x.name
            line.gravity = side or Gravity.CENTER_VERTICAL; (line.layoutParams as LayoutParams).topMargin = a.dp(if (x.gap) 8 else 2)
            err.visibility = if (m.state == S.FAILED) VISIBLE else GONE
            status.visibility = if (x.status != null) VISIBLE else GONE; status.text = x.status; status.gravity = side; status.setTextColor(if (m.state == S.FAILED) RED else t.sec)
            val tl = a.dp(Bubble.T); bub.background = Bubble(a, x.color, o, x.tail)
            bub.setPadding(if (o) 0 else tl, 0, if (o) tl else 0, 0)
            val fg = if (o) Color.WHITE else t.label; text.setTextColor(fg); text.setLinkTextColor(if (o) Color.WHITE else t.accent)
            text.setPadding(a.dp(13), a.dp(7), a.dp(13), a.dp(8))
            text.text = when (m.state) {
                S.MMS_LOADING -> "Downloading multimedia message…"
                S.MMS_WAITING -> "Multimedia message" + (if (m.body.isNotEmpty()) "\n${m.body}" else "") + (if (m.size > 0) "\n${Formatter.formatShortFileSize(a, m.size)}" else "") +
                    if (m.expiry in 1 until System.currentTimeMillis()) "\nExpired. Tap to try anyway" else "\nTap to download"
                else -> m.body.ifEmpty { if (m.parts.isEmpty()) "(empty message)" else "" }
            }
            text.visibility = if (text.text.isEmpty()) GONE else VISIBLE
            text.movementMethod = null
            if (m.state != S.MMS_WAITING && Linkify.addLinks(text, Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES or Linkify.PHONE_NUMBERS)) text.movementMethod = LinkMovementMethod.getInstance()
            // A plain text must not swallow taps meant for the bubble.
            if (text.movementMethod == null) text.setOnClickListener { bub.performClick() } else text.setOnClickListener(null)
            media.removeAllViews(); m.parts.forEach { media.addView(partView(it, fg)) }
            bub.animate().cancel(); bub.scaleX = 1f; bub.scaleY = 1f; bub.translationY = 0f; bub.alpha = 1f
            if (pop.remove(m.key)) bub.post {
                bub.pivotX = if (o) bub.width.toFloat() else 0f; bub.pivotY = bub.height.toFloat()
                bub.scaleX = .5f; bub.scaleY = .5f; bub.translationY = a.dpf(36f); bub.alpha = 0f
                bub.animate().scaleX(1f).scaleY(1f).translationY(0f).alpha(1f).setDuration(560).setInterpolator(Motion.BOUNCY).start()
            }
        }
        private fun partView(p: Part, fg: Int): View {
            val v: View = if (p.type.startsWith("image/")) ImageView(a).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP; layoutParams = lp(a.dp(220), a.dp(220)); clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, a.dpf(18f)) }
                setBackgroundColor(t.press); tag = p.uri
                cache[p.uri]?.let { setImageBitmap(it) } ?: imgs.execute { val b = Store.bitmap(a, p.uri, 900); ui { if (b != null) { cache.put(p.uri, b); if (tag == p.uri) setImageBitmap(b) } else { scaleType = ImageView.ScaleType.CENTER; setImageResource(R.drawable.i_error) } } }
            } else a.row().apply {
                setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10)); addView(a.icon(R.drawable.i_attachment, fg))
                addView(a.tv(15f, fg, p.name ?: "Attachment (${p.type})", lines = 2).apply { maxWidth = a.dp(190) }, lp(-2, -2) { leftMargin = a.dp(6) })
            }
            v.setOnLongClickListener { menu(); true }
            v.setOnClickListener { try { a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(p.uri, p.type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (e: Exception) { Log.w(TAG, "open", e); a.toast("No app can open this attachment.") } }
            return v
        }
    }

    init {
        rv.adapter = ad; addView(rv, fl(-1, -1)); addView(bar)
        bar.addView(a.icon(R.drawable.i_arrow_back_ios, t.accent).apply { contentDescription = "Back"; springy { a.pop() } }, fl(a.dp(48), -1))
        bar.addView(a.col().apply { gravity = Gravity.CENTER; addView(av, lp(a.dp(38), a.dp(38))); addView(name.apply { gravity = Gravity.CENTER; maxWidth = a.dp(230) }, lp(-2, -2) { topMargin = a.dp(2) }) }, fl(-2, -1, Gravity.CENTER))
        bar.addView(call, fl(a.dp(48), -1, Gravity.END)); bar.addView(View(a).apply { setBackgroundColor(t.sep) }, fl(-1, 1, Gravity.BOTTOM))
        inner.setPadding(a.dp(14), 0, a.dp(5), 0)
        inner.addView(sim, lp(-2, a.dp(28)) { bottomMargin = a.dp(8); rightMargin = a.dp(8) }); inner.addView(edit, lp(0, -2, 1f)); inner.addView(send, lp(a.dp(34), a.dp(34)) { bottomMargin = a.dp(5) })
        glass.addView(inner, fl(-1, -2)); glass.addView(blocked, fl(-1, -2)); glass.minimumHeight = a.dp(44); addView(glass, fl(-1, -2, Gravity.BOTTOM))
        glass.addOnLayoutChangeListener { _, _, tp, _, b, _, otp, _, ob -> if (b - tp != ob - otp) post { pad() } }
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() { override fun onScrolled(r: RecyclerView, x: Int, y: Int) {
            if (y < 0 && rows.size >= limit && (r.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition() < 20) { limit += 200; refresh() }
        } })
        sim.visibility = GONE; blocked.visibility = GONE; header(); sendState()
        pre?.let { edit.setText(it) }
    }

    override fun insets(top: Int, bottom: Int) {
        topPad = top + a.dp(68); botPad = bottom; bar.layoutParams = fl(-1, topPad); bar.setPadding(0, top, 0, 0)
        glass.setPadding(a.dp(8), a.dp(4), a.dp(8), bottom + a.dp(4))
        pad()
    }
    private fun pad() { val end = !rv.canScrollVertically(1); rv.setPadding(0, topPad + a.dp(4), 0, a.dp(8) + maxOf(glass.height, a.dp(44) + botPad)); if (end) bottom() }
    private fun bottom() { if (rows.isNotEmpty()) rv.scrollToPosition(rows.size - 1) }
    override fun shown() { if (id >= 0) { Vis.thread = id; bg { Store.markRead(a, id); Notif.cancel(a, id) } } }
    override fun hidden() { if (Vis.thread == id) Vis.thread = -1; draft() }
    private fun draft() { if (id >= 0 && !first) Store.setDraft(a, id, edit.text.toString()) }

    private fun header() { if (addrs.isEmpty()) return; name.text = Store.title(addrs); av.set(Store.cached(addrs[0])); call.visibility = if (addrs.size == 1 && canReply(addrs[0]) && '@' !in addrs[0]) VISIBLE else GONE }
    private fun mode() {
        val why: String? = when {
            !a.isDefault() -> "Set Messages as default to reply"
            addrs.size > 1 -> "Replying to group messages (MMS) isn't supported yet"
            addrs.isNotEmpty() && !canReply(addrs[0]) -> "This sender doesn't accept replies"
            else -> null
        }
        inner.visibility = if (why == null) VISIBLE else GONE; blocked.visibility = if (why == null) GONE else VISIBLE; blocked.text = why
        blocked.setTextColor(if (a.isDefault()) t.sec else t.accent); blocked.setOnClickListener(if (a.isDefault()) null else OnClickListener { a.askDefault() })
        val sims = Store.sims(a); sim.visibility = if (sims.size > 1) VISIBLE else GONE
        sim.text = "SIM ${(sims.find { it.subscriptionId == sub }?.simSlotIndex ?: 0) + 1}"; sim.contentDescription = "Send with ${sim.text}"; sendState()
    }
    /** Green like iOS SMS; blue marks the second SIM. */
    private fun color(s: Int) = if (Store.sims(a).let { l -> l.size > 1 && l.find { it.subscriptionId == s }?.simSlotIndex == 1 }) t.accent else GREEN
    private fun sendState() { val on = edit.text.isNotBlank(); send.isEnabled = on; send.background = fill(if (on) color(sub) else 0xFFAEAEB2.toInt(), a.dpf(17f)) }
    private fun pickSim() = a.sheet("Send with", *Store.sims(a).map { s -> Act("SIM ${s.simSlotIndex + 1} · ${s.displayName}") { sub = s.subscriptionId; subSet = true; mode() } }.toTypedArray())

    private fun send() {
        val text = edit.text.toString(); if (text.isBlank()) return
        if (id < 0) return a.toast("Still opening the conversation. Try again.")
        edit.setText(""); val (tid, s, to) = Triple(id, sub, addrs[0])
        bg { val e = Out.send(a, to, text, s, tid); ui { if (e != null) { edit.setText(text + edit.text); a.toast(e) } else { draft(); refresh() } } }
    }
    private fun retry(m: Msg) {
        if (!a.isDefault()) return a.askDefault()
        if (m.mms) return a.toast("Sending multimedia messages isn't supported yet.")
        bg { val e = Out.send(a, m.from ?: addrs[0], m.body, sub, id); if (e == null) Store.delete(a, m); ui { e?.let(a::toast); refresh() } }
    }
    private fun getMms(m: Msg) { if (!a.isDefault()) a.askDefault() else bg { MmsIn.download(a, m.id); ui { refresh() } } }
    private fun confirmDelete(m: Msg) {
        if (!a.isDefault()) return a.sheet("Only the default SMS app can delete messages.", Act("Set as Default") { a.askDefault() })
        a.sheet("Delete this message? This can't be undone.", Act("Delete Message", true) { bg { val ok = runCatching { Store.delete(a, m) }.getOrDefault(false); ui { if (!ok) a.toast("Couldn't delete the message."); refresh() } } })
    }

    override fun refresh() {
        if (!a.granted(READ_SMS)) { header(); mode(); return }
        val lim = limit
        bg {
            try {
                if (id < 0) { val n = Store.threadId(a, addrs); id = n }
                if (addrs.isEmpty()) addrs = Store.threadAddrs(a, id)
                addrs.forEach { Store.contact(a, it) }
                val ms = Store.messages(a, id, lim); if (addrs.size > 1) ms.forEach { m -> m.from?.let { Store.contact(a, it) } }
                val last = ms.indexOfLast { it.out && it.state != S.FAILED }
                val new = ms.mapIndexed { i, m ->
                    val p = ms.getOrNull(i - 1); val n = ms.getOrNull(i + 1)
                    val head = p == null || m.date - p.date > 3_600_000 || days(m.date) != days(p.date)
                    val headNext = n != null && (n.date - m.date > 3_600_000 || days(m.date) != days(n.date))
                    fun same(x: Msg?) = x != null && x.out == m.out && (m.out || addrs.size < 2 || x.from == m.from)
                    Row(m, if (head) "${day(m.date)} ${time(m.date)}" else null, if (addrs.size > 1 && !m.out && (head || !same(p))) m.from?.let { Store.cached(it).name } else null,
                        headNext || !same(n), !head && !same(p), when {
                            m.state == S.FAILED -> if (m.mms) "Not Delivered" else "Not Delivered · Tap to retry"
                            i != last -> null; m.state == S.DELIVERED -> "Delivered"; m.state == S.SENDING -> "Sending…"; else -> "Sent" }, if (m.out) color(m.sub) else t.bubble)
                }
                ui { show(new) }
            } catch (e: Exception) { Log.e(TAG, "thread", e); ui { header(); mode(); a.toast("Couldn't read this conversation: ${e.message}") } }
        }
    }
    private fun show(new: List<Row>) {
        val old = rows; val end = first || !rv.canScrollVertically(1); val lastDate = old.lastOrNull()?.m?.date ?: 0
        val seen = old.mapTo(HashSet()) { it.m.key }
        val fresh = if (first) emptyList() else new.filter { it.m.key !in seen && it.m.date >= lastDate }
        fresh.forEach { pop += it.m.key }
        val d = diff(old, new) { x, y -> x.m.key == y.m.key }; rows = new; d.dispatchUpdatesTo(ad)
        if (end || fresh.any { it.m.out }) bottom()
        if (first) { first = false; if (pre == null) Store.drafts(a).getString("$id", null)?.let { if (edit.text.isEmpty()) { edit.setText(it); edit.setSelection(it.length) } }; pre = null
            if (a.isDefault() && new.isEmpty()) a.showIme(edit) }
        if (!subSet) sub = Store.pickSim(a, new.lastOrNull()?.m?.sub)
        header(); mode()
        if (isAttachedToWindow && a.hasWindowFocus() && visibility == VISIBLE && Vis.thread != id) shown() // id was unknown at onResume
    }
    companion object {
        private val imgs = Executors.newFixedThreadPool(2)
        private val cache = object : LruCache<Uri, Bitmap>(24 shl 20) { override fun sizeOf(k: Uri, v: Bitmap) = v.byteCount }
    }
}
