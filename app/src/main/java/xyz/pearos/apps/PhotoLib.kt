package xyz.pearos.apps

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.text.format.DateUtils
import android.view.*
import android.widget.*
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Calendar

private const val SPAN = 90

sealed class Ent {
    class Cell(val i: Int) : Ent()
    class Tile(val title: String, val cover: Shot, val start: Int, val span: Int) : Ent()
    class Head(val title: String, val go: () -> Unit) : Ent()
    class Strip(val cards: List<Card>) : Ent()
    class Rows(val rows: () -> List<View>) : Ent()
    object Pad : Ent()
}
class Card(val title: String, val sub: String, val cover: Shot?, val tall: Boolean, val go: () -> Unit)

/** Pinch changes the column step; the scale detector sees every touch. */
class PinchRecycler(c: Context, private val step: (Boolean) -> Unit) : RecyclerView(c) {
    private var acc = 1f
    private val sd = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean { acc = 1f; return true }
        override fun onScale(d: ScaleGestureDetector): Boolean { acc *= d.scaleFactor; if (acc > 1.3f) { acc = 1f; step(true) } else if (acc < .77f) { acc = 1f; step(false) }; return true }
    })
    override fun dispatchTouchEvent(e: MotionEvent): Boolean { sd.onTouchEvent(e); return super.dispatchTouchEvent(e) }
    override fun onInterceptTouchEvent(e: MotionEvent) = sd.isInProgress || super.onInterceptTouchEvent(e)
    override fun onTouchEvent(e: MotionEvent) = if (sd.isInProgress) true else super.onTouchEvent(e)
}

fun isShot(s: Shot) = s.album.contains("screenshot", true) || s.path.contains("screenshot", true) || s.name.startsWith("Screenshot", true)
private fun dayKey(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }.let { it.get(Calendar.YEAR) * 400 + it.get(Calendar.DAY_OF_YEAR) }
private fun dayName(c: Context, ms: Long): String { val now = System.currentTimeMillis()
    return if (dayKey(ms) == dayKey(now)) "Today" else if (dayKey(ms) == dayKey(now - 86_400_000L)) "Yesterday" else DateUtils.formatDateTime(c, ms, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL) }
private fun monthName(c: Context, ms: Long) = DateUtils.formatDateTime(c, ms, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_SHOW_YEAR)
private fun duplicates(l: List<Shot>): List<Shot> = l.groupBy { Triple(it.size, it.w, it.h) }.filter { it.value.size > 1 && it.key.first > 0 }.values.flatten().sortedWith(compareBy({ it.date }, { it.id }))

/** iOS 18 Photos library: one scrolling page, grid first, collections below. */
class LibraryScreen(private val m: MediaBase) : Screen(m) {
    private val sizes = intArrayOf(3, 5, 9); private var ci = 0; private var mode = 2
    private var items = listOf<Shot>(); private var ents = listOf<Ent>(); private var gridEnd = 0; private var firstHead = 0
    private val sel = LinkedHashSet<Long>(); private var selecting = false; private var opened = false; private var saved: Pair<Int, Int>? = null; private var width = 0
    private lateinit var rv: PinchRecycler; private lateinit var lm: GridLayoutManager; private lateinit var ad: Ad
    private lateinit var hdr: FrameLayout; private lateinit var title: TextView; private lateinit var sub: TextView; private lateinit var selBtn: TextView; private lateinit var search: View
    private lateinit var cap: LinearLayout; private lateinit var bar: FrameLayout; private lateinit var empty: LinearLayout
    private val cols get() = sizes[ci]
    private val revert = Runnable { label() }

    override fun build(): View {
        val f = object : FrameLayout(m) {
            override fun onAttachedToWindow() { super.onAttachedToWindow(); requestApplyInsets() }
            override fun onApplyWindowInsets(i: WindowInsets): WindowInsets {
                val t = i.systemWindowInsetTop; val b = i.systemWindowInsetBottom
                hdr.layoutParams.height = t + m.dp(118); hdr.setPadding(m.dp(16), t + m.dp(6), m.dp(14), 0); hdr.requestLayout()
                rv.setPadding(0, 0, 0, b + m.dp(70)); (cap.layoutParams as LayoutParams).bottomMargin = b + m.dp(18); (bar.layoutParams as LayoutParams).height = b + m.dp(52); bar.setPadding(0, 0, 0, b); cap.requestLayout(); bar.requestLayout(); return i
            }
        }
        f.setBackgroundColor(m.th.bg)
        ad = Ad(); lm = GridLayoutManager(m, SPAN).apply { spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() { override fun getSpanSize(p: Int) = when (val e = ents.getOrNull(p)) { is Ent.Cell -> SPAN / cols; is Ent.Tile -> e.span; else -> SPAN } } }
        rv = PinchRecycler(m) { zoomIn -> val n = (ci + if (zoomIn) -1 else 1).coerceIn(0, 2); if (n != ci && mode == 2 && !selecting) { val p = lm.findFirstVisibleItemPosition().coerceAtLeast(0); ci = n; ad.notifyDataSetChanged(); lm.scrollToPositionWithOffset(p, 0) } }.apply {
            layoutManager = lm; adapter = ad; clipToPadding = false; overScrollMode = View.OVER_SCROLL_NEVER; setItemViewCacheSize(8); itemAnimator = null
            addItemDecoration(object : RecyclerView.ItemDecoration() { override fun getItemOffsets(o: Rect, v: View, p: RecyclerView, s: RecyclerView.State) {
                val e = ents.getOrNull(p.getChildAdapterPosition(v)); val span = when (e) { is Ent.Cell -> SPAN / cols; is Ent.Tile -> e.span; else -> return }
                val n = SPAN / span; val c = (v.layoutParams as GridLayoutManager.LayoutParams).spanIndex / span; val g = m.dp(2)
                o.left = c * g / n; o.right = g - (c + 1) * g / n; o.bottom = g } })
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(r: RecyclerView, dx: Int, dy: Int) { sync(); if (r.scrollState != RecyclerView.SCROLL_STATE_IDLE) dateLabel() }
                override fun onScrollStateChanged(r: RecyclerView, s: Int) { Photos.ui.removeCallbacks(revert); if (s == RecyclerView.SCROLL_STATE_IDLE) Photos.ui.postDelayed(revert, 1200) else dateLabel() } })
        }
        f.addView(rv, FrameLayout.LayoutParams(-1, -1))
        empty = m.col().apply { gravity = Gravity.CENTER; setPadding(m.dp(40), 0, m.dp(40), m.dp(40)) }; f.addView(empty, FrameLayout.LayoutParams(-1, -1))

        hdr = FrameLayout(m).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xB3000000.toInt(), 0x59000000, 0)); isClickable = false }
        title = m.text("Library", 34f, Color.WHITE, true, 1).apply { setShadowLayer(6f, 0f, 1f, 0x66000000) }; sub = m.text("", 14f, 0xE6FFFFFF.toInt(), lines = 1).apply { setShadowLayer(6f, 0f, 1f, 0x66000000) }
        hdr.addView(m.col().apply { addView(title); addView(sub) }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { topMargin = m.dp(2); rightMargin = m.dp(130) })
        val right = m.line()
        search = m.icon(R.drawable.f7_search, Color.WHITE).apply { background = m.round(0x66000000, 99f); val p = m.dp(10); setPadding(p, p, p, p); tap { m.push(SearchScreen(m)) } }
        selBtn = m.text("Select", 16f, Color.WHITE, true).apply { gravity = Gravity.CENTER; background = m.round(0x66000000, 99f); setPadding(m.dp(16), 0, m.dp(16), 0); tap { selecting = !selecting; sel.clear(); selUi(); ad.notifyDataSetChanged() } }
        right.addView(search, LinearLayout.LayoutParams(m.dp(38), m.dp(38))); right.addView(selBtn, LinearLayout.LayoutParams(-2, m.dp(38)).apply { leftMargin = m.dp(8) })
        hdr.addView(right, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { topMargin = m.dp(6) })
        f.addView(hdr, FrameLayout.LayoutParams(-1, m.dp(118)))

        cap = m.line().apply { background = m.round(m.th.bar, 99f); elevation = m.dp(6f); setPadding(m.dp(4), m.dp(4), m.dp(4), m.dp(4)) }
        for ((i, n) in listOf("Years", "Months", "All").withIndex()) cap.addView(m.text(n, 14f, bold = true).apply { gravity = Gravity.CENTER; setPadding(m.dp(14), 0, m.dp(14), 0); tap { setMode(i) } }, LinearLayout.LayoutParams(-2, m.dp(34)))
        f.addView(cap, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        bar = FrameLayout(m).apply { setBackgroundColor(m.th.bar); isClickable = true; visibility = View.GONE }; f.addView(bar, FrameLayout.LayoutParams(-1, m.dp(52), Gravity.BOTTOM))
        modeUi(); rebuild(); selUi(); return f
    }

    private fun setMode(i: Int) { if (i == mode) return; mode = i; modeUi(); rebuild(); lm.scrollToPositionWithOffset((gridEnd - 1).coerceAtLeast(0), (rv.height * .45f).toInt()); Photos.ui.post { sync() } }
    private fun modeUi() { for (i in 0..2) (cap.getChildAt(i) as TextView).apply { background = if (i == mode) m.round(m.th.press, 99f) else null; setTextColor(if (i == mode) m.th.label else m.th.sec) } }
    private fun chosen() = items.filter { it.id in sel }
    private fun label() { val t = if (selecting) (if (sel.isEmpty()) "Select Items" else "${sel.size} Selected") else "Library"; title.text = t; title.textSize = if (selecting) 26f else 34f; sub.visibility = if (selecting || items.isEmpty()) View.GONE else View.VISIBLE }
    private fun dateLabel() { if (selecting) return; val p = lm.findFirstVisibleItemPosition(); val e = ents.getOrNull(p); val s = when (e) { is Ent.Cell -> items.getOrNull(e.i); else -> null } ?: return; title.text = monthName(m, s.date); title.textSize = 26f; sub.visibility = View.GONE }
    private fun selUi() {
        selBtn.text = if (selecting) "Done" else "Select"; label(); bar.removeAllViews(); bar.visibility = if (selecting) View.VISIBLE else View.GONE
        if (selecting) {
            bar.addView(View(m).apply { setBackgroundColor(m.th.sep) }, FrameLayout.LayoutParams(-1, 1))
            bar.addView(m.line().apply {
                fun b(i: Int, fn: () -> Unit) = addView(FrameLayout(m).apply { addView(m.icon(i, if (sel.isEmpty()) m.th.sec else m.th.accent), FrameLayout.LayoutParams(m.dp(24), m.dp(24), Gravity.CENTER)); if (sel.isNotEmpty()) tap(fn) }, LinearLayout.LayoutParams(0, -1, 1f))
                b(R.drawable.f7_square_arrow_up) { m.share(chosen()) }; b(R.drawable.f7_heart) { Photos.fav(m, chosen(), true); done() }
                b(R.drawable.f7_eye_slash) { Photos.hide(m, chosen(), true); done(); m.reload() }; b(R.drawable.f7_trash) { m.bin(chosen()) { done() } }
            }, FrameLayout.LayoutParams(-1, m.dp(52)))
        }
        sync()
    }
    private fun done() { selecting = false; sel.clear(); selUi(); shown() }
    override fun back(): Boolean { if (!selecting) return false; done(); return true }

    private fun fade(v: View, show: Boolean) { if (v.tag == show) return; v.tag = show; if (show) v.visibility = View.VISIBLE; v.animate().alpha(if (show) 1f else 0f).setDuration(180).withEndAction { if (!show) v.visibility = View.INVISIBLE }.start() }
    private fun sync() {
        val first = lm.findFirstVisibleItemPosition(); val last = lm.findLastVisibleItemPosition()
        fade(hdr, items.isNotEmpty() && first in 0 until gridEnd); fade(cap, items.isNotEmpty() && !selecting && last in 0 until gridEnd)
    }

    private fun cover(l: List<Shot>) = l.lastOrNull()
    private fun rebuild() {
        items = m.all; val e = ArrayList<Ent>(); val dm = m.resources.displayMetrics; width = dm.widthPixels
        when (mode) {
            2 -> items.indices.forEach { e += Ent.Cell(it) }
            else -> { val g = items.withIndex().groupBy { val c = Calendar.getInstance().apply { timeInMillis = it.value.date }; if (mode == 0) c.get(Calendar.YEAR) else c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH) }
                for ((_, l) in g.entries.sortedBy { it.key }) { val s = l.last().value; e += Ent.Tile(if (mode == 0) Calendar.getInstance().apply { timeInMillis = s.date }.get(Calendar.YEAR).toString() else monthName(m, s.date), s, l.first().index, if (mode == 0) SPAN / 2 else SPAN / 3) } }
        }
        gridEnd = e.size; firstHead = e.size
        if (items.isNotEmpty()) {
            val all = items
            val days = all.asReversed().groupBy { dayKey(it.date) }.values.take(8).map { l -> Card(dayName(m, l[0].date), "${l.size}", l[0], true) { m.push(GridScreen(m, dayName(m, l[0].date), "Library", { x -> x.filter { dayKey(it.date) == dayKey(l[0].date) } })) } }
            e += Ent.Head("Recent Days") { m.push(GridScreen(m, "Recent Days", "Library", { x -> x.filter { it.date > System.currentTimeMillis() - 30 * 86_400_000L } })) }; e += Ent.Strip(days)
            val fav = Photos.favs(m); val favs = all.filter { "${it.id}" in fav }
            val albums = ArrayList<Card>(); if (favs.isNotEmpty()) albums += Card("Favourites", "${favs.size}", cover(favs), false) { m.push(GridScreen(m, "Favourites", "Library", { x -> val k = Photos.favs(m); x.filter { "${it.id}" in k } })) }
            for ((b, l) in all.groupBy { it.bucket }.entries.sortedByDescending { it.value.size }) albums += Card(l[0].album, "${l.size}", cover(l), false) { m.push(GridScreen(m, l[0].album, "Library", { x -> x.filter { it.bucket == b } })) }
            e += Ent.Head("Albums") { m.push(AlbumsScreen(m)) }; e += Ent.Strip(albums)
            val types = { listOf<View>(
                m.row("Videos", value = "${all.count { it.video }}", lead = m.icon(R.drawable.f7_play_fill), chev = true) { m.push(GridScreen(m, "Videos", "Library", { x -> x.filter { it.video } })) },
                m.row("Screenshots", value = "${all.count { isShot(it) }}", lead = m.icon(R.drawable.f7_photo), chev = true) { m.push(GridScreen(m, "Screenshots", "Library", { x -> x.filter { isShot(it) } })) },
                m.row("Favourites", value = "${favs.size}", lead = m.icon(R.drawable.f7_heart), chev = true) { m.push(GridScreen(m, "Favourites", "Library", { x -> val k = Photos.favs(m); x.filter { "${it.id}" in k } })) }) }
            val utils = { listOf<View>(
                m.row("Hidden", lead = m.icon(R.drawable.f7_lock), chev = true) { m.locked("Show Hidden photos") { m.push(GridScreen(m, "Hidden", "Library", { _ -> m.hiddenShots })) } },
                m.row("Recently Deleted", value = "${Photos.trash(m).size}", lead = m.icon(R.drawable.f7_trash), chev = true) { m.locked("Show Recently Deleted") { m.push(BinScreen(m)) } },
                m.row("Duplicates", value = "${duplicates(all).size}", lead = m.icon(R.drawable.f7_doc_on_doc), chev = true) { m.push(GridScreen(m, "Duplicates", "Library", { x -> duplicates(x) })) }) }
            e += Ent.Head("Media Types") { m.push(RowsScreen(m, "Media Types", types)) }; e += Ent.Rows(types)
            e += Ent.Head("Utilities") { m.push(RowsScreen(m, "Utilities", utils)) }; e += Ent.Rows(utils); e += Ent.Pad
            firstHead = gridEnd
        }
        ents = e; ad.notifyDataSetChanged()
        val p = items.count { !it.video }; val v = items.size - p
        sub.text = listOfNotNull(if (p > 0) "%,d Photo%s".format(p, if (p == 1) "" else "s") else null, if (v > 0) "%,d Video%s".format(v, if (v == 1) "" else "s") else null).joinToString(", "); label()
        emptyUi()
    }
    private fun emptyUi() {
        empty.removeAllViews(); val none = !m.allowed() || (items.isEmpty() && m.ready)
        empty.visibility = if (none) View.VISIBLE else View.GONE; rv.visibility = if (none) View.GONE else View.VISIBLE
        if (none) { hdr.visibility = View.INVISIBLE; cap.visibility = View.INVISIBLE; hdr.tag = null; cap.tag = null
            val allowed = m.allowed()
            empty.addView(m.icon(R.drawable.f7_photo, m.th.chev), LinearLayout.LayoutParams(m.dp(84), m.dp(84)))
            empty.addView(m.text(if (allowed) "No Photos or Videos" else "Photos Access Needed", 22f, bold = true).apply { gravity = Gravity.CENTER; setPadding(0, m.dp(18), 0, m.dp(6)) })
            empty.addView(m.text(if (allowed) "You can take photos and videos with Camera, and they will appear here." else "Allow access to see your pictures and videos.", 15f, m.th.sec).apply { gravity = Gravity.CENTER })
            val open = if (allowed) m.packageManager.getLaunchIntentForPackage("xyz.pearos.camera") else null
            if (!allowed || open != null) empty.addView(m.text(if (allowed) "Open Camera" else "Allow Access", 17f, Color.WHITE, true).apply { gravity = Gravity.CENTER; background = m.round(m.th.accent, 99f); setPadding(m.dp(26), 0, m.dp(26), 0); tap { if (allowed) m.startActivity(open) else m.ask() } }, LinearLayout.LayoutParams(-2, m.dp(46)).apply { topMargin = m.dp(24) })
        } else { hdr.tag = null; cap.tag = null; hdr.visibility = View.VISIBLE; cap.visibility = View.VISIBLE }
    }

    override fun shown() {
        val n = m.all; val same = n.size == items.size && n.indices.all { n[it].id == items[it].id }
        if (!same || !opened) rebuild() else { ad.notifyDataSetChanged(); label() }
        val s = saved
        if (s != null) { saved = null; opened = true; rv.post { lm.scrollToPositionWithOffset(s.first, s.second); sync() } }
        else if (!opened && items.isNotEmpty()) { opened = true; rv.post { lm.scrollToPositionWithOffset(firstHead, (rv.height * .62f).toInt()); sync() } }
        else rv.post { sync() }
    }
    override fun hidden() { val p = lm.findFirstVisibleItemPosition(); if (p >= 0) saved = p to (rv.getChildAt(0)?.top ?: 0) }

    private fun px() = maxOf(64, (width / cols + 47) / 48 * 48)
    private fun originOf(s: Shot): Origin? {
        val i = items.indexOfFirst { it.id == s.id }; if (mode != 2 || i < 0) return null
        val v = rv.findViewHolderForAdapterPosition(i)?.itemView as? CellV ?: return null
        val l = IntArray(2); v.getLocationOnScreen(l); return Origin(Rect(l[0], l[1], l[0] + v.width, l[1] + v.height), v.img.drawable)
    }

    private inner class CellV : FrameLayout(m) {
        val img = Square(m).apply { setBackgroundColor(m.th.field) }; val len = m.text("", 12f, Color.WHITE, true).apply { setShadowLayer(4f, 0f, 1f, 0x99000000.toInt()) }
        val heart = m.icon(R.drawable.f7_heart_fill, Color.WHITE); val tick = m.icon(R.drawable.i_check, Color.WHITE).apply { background = m.round(BLUE, 99f); val p = m.dp(5); setPadding(p, p, p, p) }; var at = -1
        init {
            addView(img, LayoutParams(-1, -2)); addView(len, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, m.dp(5), m.dp(3)) })
            addView(heart, LayoutParams(m.dp(13), m.dp(13), Gravity.BOTTOM or Gravity.START).apply { setMargins(m.dp(5), 0, 0, m.dp(5)) }); addView(tick, LayoutParams(m.dp(22), m.dp(22), Gravity.TOP or Gravity.END).apply { setMargins(0, m.dp(4), m.dp(4), 0) })
            setOnClickListener { val s = items.getOrNull(at) ?: return@setOnClickListener
                if (selecting) { if (!sel.remove(s.id)) sel.add(s.id); label(); ad.notifyItemChanged(at) } else m.push(Viewer(m, items, at, ::originOf), false) }
            setOnLongClickListener { val s = items.getOrNull(at); if (s != null) { if (!selecting) { selecting = true; sel.clear(); selUi() }; sel.add(s.id); label(); ad.notifyDataSetChanged() }; true }
        }
        fun set(i: Int) {
            at = i; val s = items.getOrNull(i) ?: return; val big = cols < 9
            Thumbs.into(img, s, px()); len.text = if (s.video && cols < 9) length(s.dur) else ""; len.textSize = if (cols == 3) 12f else 10f
            heart.visibility = if (big && "${s.id}" in Photos.favs(m)) VISIBLE else GONE; tick.visibility = if (s.id in sel) VISIBLE else GONE; img.alpha = if (s.id in sel) .7f else 1f
        }
    }
    private inner class TileV : FrameLayout(m) {
        val img = Square(m).apply { setBackgroundColor(m.th.field) }; val t = m.text("", 24f, Color.WHITE, true).apply { setShadowLayer(8f, 0f, 1f, 0x99000000.toInt()) }; var to = -1
        init { addView(img, LayoutParams(-1, -2)); addView(View(m).apply { background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0x99000000.toInt(), 0)) }, LayoutParams(-1, m.dp(70), Gravity.BOTTOM)); addView(t, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(m.dp(10), 0, 0, m.dp(8)) })
            setOnClickListener { if (to >= 0) { mode = 2; modeUi(); rebuild(); lm.scrollToPositionWithOffset(to, (rv.height / 3)); rv.post { sync() } } } }
    }
    private inner class HeadV : LinearLayout(m) {
        val t = m.text("", 22f, bold = true, lines = 1); var go: (() -> Unit)? = null
        init { gravity = Gravity.CENTER_VERTICAL; setPadding(m.dp(20), m.dp(22), m.dp(20), m.dp(10)); addView(t); addView(Chevron(m, m.th.sec), LayoutParams(m.dp(8), m.dp(14)).apply { leftMargin = m.dp(8); topMargin = m.dp(3) }); tap { go?.invoke() } }
    }
    private class VH(v: View) : RecyclerView.ViewHolder(v)

    private inner class Ad : RecyclerView.Adapter<VH>() {
        override fun getItemCount() = ents.size
        override fun getItemViewType(p: Int) = when (ents[p]) { is Ent.Cell -> 0; is Ent.Tile -> 1; is Ent.Head -> 2; is Ent.Strip -> 3; is Ent.Rows -> 4; Ent.Pad -> 5 }
        override fun onCreateViewHolder(g: ViewGroup, t: Int) = VH(when (t) { 0 -> CellV(); 1 -> TileV(); 2 -> HeadV(); 3 -> HorizontalScrollView(m).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; clipToPadding = false; addView(LinearLayout(m).apply { setPadding(m.dp(16), 0, m.dp(8), 0) }) }
            4 -> FrameLayout(m); else -> View(m).apply { layoutParams = RecyclerView.LayoutParams(-1, m.dp(8)) } })
        override fun onBindViewHolder(h: VH, p: Int) {
            when (val e = ents[p]) {
                is Ent.Cell -> (h.itemView as CellV).set(e.i)
                is Ent.Tile -> (h.itemView as TileV).apply { to = e.start; t.text = e.title; Thumbs.into(img, e.cover, 320) }
                is Ent.Head -> (h.itemView as HeadV).apply { t.text = e.title; go = e.go }
                is Ent.Strip -> ((h.itemView as HorizontalScrollView).getChildAt(0) as LinearLayout).apply { removeAllViews(); for (c in e.cards) addView(card(c), LinearLayout.LayoutParams(m.dp(if (c.tall) 150 else 144), -2).apply { rightMargin = m.dp(10) }) }
                is Ent.Rows -> (h.itemView as FrameLayout).apply { removeAllViews(); addView(m.card(e.rows(), 54)) }
                Ent.Pad -> {}
            }
        }
        override fun onViewRecycled(h: VH) { (h.itemView as? CellV)?.img?.tag = null; (h.itemView as? TileV)?.img?.tag = null }
    }

    private fun card(c: Card): View = m.col().apply {
        val box = FrameLayout(m).apply { m.clip(this, 12) }
        val img = ImageView(m).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(m.th.field); c.cover?.let { Thumbs.into(this, it, 320) } }
        box.addView(img, FrameLayout.LayoutParams(-1, -1))
        if (c.tall) { box.addView(View(m).apply { background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0xA6000000.toInt(), 0)) }, FrameLayout.LayoutParams(-1, m.dp(80), Gravity.BOTTOM))
            box.addView(m.text(c.title, 16f, Color.WHITE, true, 1).apply { setShadowLayer(6f, 0f, 1f, 0x99000000.toInt()) }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(m.dp(10), 0, m.dp(10), m.dp(9)) }) }
        addView(box, LinearLayout.LayoutParams(-1, m.dp(if (c.tall) 196 else 144)))
        if (!c.tall) { addView(m.text(c.title, 15f, lines = 1).apply { setPadding(m.dp(2), m.dp(6), 0, 0) }); addView(m.text(c.sub, 13f, m.th.sec).apply { setPadding(m.dp(2), 0, 0, 0) }) }
        tap(c.go)
    }
}

/** All albums as a two-column grid. */
class AlbumsScreen(private val m: MediaBase) : Screen(m) {
    private lateinit var p: Page
    override fun build(): View { p = Page(m, "Albums", this, "Library"); return p }
    override fun shown() = p.render {
        val cells = ArrayList<View>()
        fun add(t: String, f: (List<Shot>) -> List<Shot>) { val l = f(m.all); if (l.isNotEmpty() || t == "Recents") cells += album(t, l) { m.push(GridScreen(m, t, "Albums", f)) } }
        add("Recents") { it }; add("Favourites") { l -> val k = Photos.favs(m); l.filter { "${it.id}" in k } }
        for ((b, l) in m.all.groupBy { it.bucket }.entries.sortedByDescending { it.value.size }) add(l[0].album) { x -> x.filter { it.bucket == b } }
        cells.chunked(2).forEach { two -> p.body.addView(LinearLayout(m).apply { setPadding(m.dp(12), 0, m.dp(12), 0); for (i in 0..1) addView(two.getOrNull(i) ?: View(m), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(m.dp(6), m.dp(4), m.dp(6), m.dp(12)) }) }) }
    }
    private fun album(t: String, l: List<Shot>, go: () -> Unit) = m.col().apply {
        addView(Square(m).apply { setBackgroundColor(m.th.field); m.clip(this, 10); l.lastOrNull()?.let { Thumbs.into(this, it, 320) } }, LinearLayout.LayoutParams(-1, -2))
        addView(m.text(t, 15f, lines = 1).apply { setPadding(0, m.dp(5), 0, 0) }); addView(m.text("${l.size}", 13f, m.th.sec)); tap(go)
    }
}

class RowsScreen(private val m: MediaBase, private val name: String, private val rows: () -> List<View>) : Screen(m) {
    private lateinit var p: Page
    override fun build(): View { p = Page(m, name, this, "Library"); return p }
    override fun shown() = p.render { p.body.addView(m.card(rows(), 54)) }
}

/** Suggestions by album, month, type; a tap opens the matching pictures. */
class SearchScreen(private val m: MediaBase) : Screen(m) {
    private lateinit var p: Page; private var q = ""; private var first = true
    override fun build(): View {
        p = Page(m, "Search", this, "Library", false)
        val s = m.search("Photos, Albums, Months", q) { q = it; draw() }; p.head.addView(s)
        if (first) { first = false; (s.getChildAt(1) as? EditText)?.let { m.showKeyboard(it) } }
        return p
    }
    override fun shown() = draw()
    private class Hit(val title: String, val sub: String, val icon: Int, val filter: (List<Shot>) -> List<Shot>)
    private fun draw() = p.render {
        val k = q.trim().lowercase(); val all = m.all; val hits = ArrayList<Hit>()
        fun go(h: Hit) = m.row(h.title, value = h.sub, lead = m.icon(h.icon), chev = true) { m.hideKeyboard(); m.push(GridScreen(m, h.title, "Search", h.filter)) }
        if (k.isNotEmpty()) hits += Hit("All results for “${q.trim()}”", "", R.drawable.f7_search) { l -> l.filter { match(it, k) } }
        val vid = all.count { it.video }; if (vid > 0 && ("videos".startsWith(k) || "video".startsWith(k) || k.startsWith("video"))) hits += Hit("Videos", "$vid", R.drawable.f7_play_fill) { l -> l.filter { it.video } }
        val shots = all.count { isShot(it) }; if (shots > 0 && (k.isEmpty() || "screenshots".startsWith(k) || k.startsWith("screenshot"))) hits += Hit("Screenshots", "$shots", R.drawable.f7_photo) { l -> l.filter { isShot(it) } }
        for ((b, l) in all.groupBy { it.bucket }.entries.sortedByDescending { it.value.size }) if (k.isEmpty() || l[0].album.lowercase().contains(k)) hits += Hit(l[0].album, "${l.size}", R.drawable.f7_photo) { x -> x.filter { it.bucket == b } }
        val months = all.asReversed().groupBy { monthName(m, it.date) }
        for ((n, l) in months) if (k.isEmpty() && hits.size < 60 || n.lowercase().contains(k) && k.isNotEmpty()) hits += Hit(n, "${l.size}", R.drawable.f7_photo) { x -> x.filter { monthName(m, it.date) == n } }
        if (hits.isEmpty()) p.body.addView(m.empty("No Results")) else p.body.addView(m.card(hits.map { go(it) }, 54))
    }
    private fun match(s: Shot, k: String) = s.album.lowercase().contains(k) || s.name.lowercase().contains(k) || monthName(m, s.date).lowercase().contains(k) || (s.video && k.startsWith("video")) || (isShot(s) && k.startsWith("screenshot"))
}
