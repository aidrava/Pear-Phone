package xyz.pearos.apps

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.*
import android.widget.*
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.PagerAdapter
import androidx.viewpager.widget.ViewPager
import java.util.concurrent.Executors
import kotlin.math.abs

/** Where a picture sits in the grid, in screen pixels, and what that cell shows. */
class Origin(val r: Rect, val d: Drawable?)

/** Takes vertical drags that start while the picture is not zoomed. */
open class DragFrame(c: Context, private val can: () -> Boolean, private val move: (Float) -> Unit, private val end: (Float, Float) -> Unit) : FrameLayout(c) {
    private val slop = ViewConfiguration.get(c).scaledTouchSlop
    private var x0 = 0f; private var y0 = 0f; private var on = false; private var vt: VelocityTracker? = null
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; on = false }
            MotionEvent.ACTION_MOVE -> if (!on && e.pointerCount == 1 && abs(e.y - y0) > slop && abs(e.y - y0) > 1.5f * abs(e.x - x0) && can()) { on = true; y0 = e.y; vt = VelocityTracker.obtain() }
        }
        return on
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!on) return false
        vt?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> move(e.y - y0)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { on = false; vt?.computeCurrentVelocity(1000); val v = vt?.yVelocity ?: 0f; vt?.recycle(); vt = null; end(if (e.actionMasked == MotionEvent.ACTION_UP) e.y - y0 else 0f, v) }
        }
        return true
    }
}

class CapScroll(c: Context, private val cap: Int) : ScrollView(c) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST))
}

/** Full screen: swipe, zoom, play, filmstrip, info card; drag down closes into the grid cell. */
class Viewer(private val m: MediaBase, private var items: List<Shot>, private var at: Int, private val origin: ((Shot) -> Origin?)? = null) : Screen(m) {
    private companion object { val decode = Executors.newSingleThreadExecutor() }
    private val mine = items[0].id >= 0; private var bars = true; private var closing = false; private var settled = true; private var loaded = false
    private var insT = 0; private var insB = 0
    private lateinit var f: DragFrame; private lateinit var dim: View; private lateinit var pager: ViewPager; private lateinit var tbar: View; private lateinit var bot: LinearLayout
    private lateinit var day: TextView; private lateinit var time: TextView; private lateinit var heart: ImageView; private lateinit var strip: LinearLayout
    private lateinit var play: ImageView; private lateinit var seek: SeekBar; private lateinit var clock: TextView; private lateinit var film: RecyclerView; private lateinit var cover: ImageView
    private var video: VideoView? = null; private var card: View? = null; private var scrim: View? = null; private var edit: View? = null
    private val tick = object : Runnable { override fun run() { video?.let { v -> if (v.duration > 0) { seek.max = v.duration; if (!seek.isPressed) seek.progress = v.currentPosition; clock.text = length(v.currentPosition.toLong()) }; mark(v.isPlaying) }; Photos.ui.postDelayed(this, 200) } }
    private fun mark(on: Boolean) = play.setImageResource(if (on) R.drawable.f7_pause_fill else R.drawable.f7_play_fill)
    private fun zoomView() = pager.findViewWithTag<FrameLayout>(at)?.getChildAt(0) as? ZoomView

    override fun build(): View {
        stop(); card = null; scrim = null
        f = object : DragFrame(m, { card == null && !closing && zoomView()?.zoomed != true && video == null }, { moveBy(it) }, { dy, v -> release(dy, v) }) {
            override fun onAttachedToWindow() { super.onAttachedToWindow(); requestApplyInsets() }
            override fun onApplyWindowInsets(i: WindowInsets): WindowInsets { insT = i.systemWindowInsetTop; insB = i.systemWindowInsetBottom; tbar.setPadding(0, insT, 0, 0); bot.setPadding(0, 0, 0, insB); return i }
        }
        f.isClickable = true
        dim = View(m).apply { setBackgroundColor(m.th.bg) }; f.addView(dim, FrameLayout.LayoutParams(-1, -1))
        pager = ViewPager(m).apply { pageMargin = m.dp(16); adapter = Pages(); setCurrentItem(at, false); addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() { override fun onPageSelected(p: Int) { val o = at; at = p; stop(); label(); film.adapter?.notifyItemChanged(o); film.adapter?.notifyItemChanged(p); centre() } }) }
        f.addView(pager, FrameLayout.LayoutParams(-1, -1))
        day = m.text("", 15f, bold = true); time = m.text("", 12f, m.th.sec)
        tbar = FrameLayout(m).apply { setBackgroundColor(m.th.bar); isClickable = true
            addView(m.col().apply { gravity = Gravity.CENTER; for (v in listOf(day, time)) { v.gravity = Gravity.CENTER; addView(v) } }, FrameLayout.LayoutParams(-1, m.dp(48), Gravity.BOTTOM))
            addView(m.icon(R.drawable.f7_chevron_right).apply { rotation = 180f; setPadding(m.dp(13), m.dp(13), m.dp(13), m.dp(13)); tap { m.onBackPressed() } }, FrameLayout.LayoutParams(m.dp(48), m.dp(48), Gravity.BOTTOM)) }
        f.addView(tbar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        bot = m.col().apply { setBackgroundColor(m.th.bar); isClickable = true }
        strip = m.line().apply { setPadding(m.dp(8), 0, m.dp(16), 0) }; play = m.icon(R.drawable.f7_play_fill, m.th.label).apply { setPadding(m.dp(12), m.dp(12), m.dp(12), m.dp(12)); tap { toggle() } }
        seek = SeekBar(m).apply { setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { if (u) video?.seekTo(p) }; override fun onStartTrackingTouch(s: SeekBar) {}; override fun onStopTrackingTouch(s: SeekBar) {} }) }
        clock = m.text("0:00", 13f, m.th.sec); strip.addView(play, LinearLayout.LayoutParams(m.dp(44), m.dp(44))); strip.addView(seek, LinearLayout.LayoutParams(0, -2, 1f)); strip.addView(clock); bot.addView(strip)
        film = RecyclerView(m).apply { layoutManager = LinearLayoutManager(m, RecyclerView.HORIZONTAL, false); adapter = Film(); overScrollMode = View.OVER_SCROLL_NEVER; setPadding(m.dp(8), 0, m.dp(8), 0); clipToPadding = false }
        bot.addView(film, LinearLayout.LayoutParams(-1, m.dp(54)))
        val l = m.line(); fun b(i: Int, fn: () -> Unit): ImageView { val v = m.icon(i).apply { setPadding(m.dp(6), m.dp(13), m.dp(6), m.dp(13)); tap(fn) }; l.addView(v, LinearLayout.LayoutParams(0, m.dp(50), 1f)); return v }
        b(R.drawable.f7_square_arrow_up) { m.share(listOf(items[at])) }; heart = b(R.drawable.f7_heart) { val s = items[at]; Photos.fav(m, listOf(s), "${s.id}" !in Photos.favs(m)); label() }
        b(R.drawable.f7_info_circle) { info() }; edit = b(R.drawable.f7_pencil) { edit(items[at]) }; val del = b(R.drawable.f7_trash) { val s = items[at]; m.bin(listOf(s)) { gone(s) } }
        if (!mine) { heart.visibility = View.GONE; del.visibility = View.GONE }
        bot.addView(l, LinearLayout.LayoutParams(-1, m.dp(50))); f.addView(bot, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        cover = ImageView(m).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE }; f.addView(cover, FrameLayout.LayoutParams(0, 0, Gravity.TOP or Gravity.START))
        label(); chrome(false); centre(); f.post { opening() }; return f
    }

    override fun shown() { val i = m.stack.indexOf(this); if (i > 0) m.stack[i - 1].view.visibility = View.VISIBLE }

    private fun fit(s: Shot): RectF { val w = f.width.toFloat(); val h = f.height.toFloat(); if (s.w <= 0 || s.h <= 0) return RectF(0f, 0f, w, h)
        val k = minOf(w / s.w, h / s.h); val rw = s.w * k; val rh = s.h * k; return RectF((w - rw) / 2, (h - rh) / 2, (w + rw) / 2, (h + rh) / 2) }
    private fun lerp(a: RectF, b: RectF, t: Float) = RectF(a.left + (b.left - a.left) * t, a.top + (b.top - a.top) * t, a.right + (b.right - a.right) * t, a.bottom + (b.bottom - a.bottom) * t)
    private fun place(r: RectF) { val lp = cover.layoutParams; lp.width = r.width().toInt().coerceAtLeast(1); lp.height = r.height().toInt().coerceAtLeast(1); cover.layoutParams = lp; cover.translationX = r.left; cover.translationY = r.top }

    private fun opening() {
        val o = origin?.invoke(items[at]) ?: return
        settled = false; cover.setImageDrawable(o.d); cover.visibility = View.VISIBLE; pager.alpha = 0f; dim.alpha = 0f; tbar.alpha = 0f; bot.alpha = 0f
        val a = RectF(o.r); val b = fit(items[at]); place(a)
        ValueAnimator.ofFloat(0f, 1f).apply { duration = 340; interpolator = Motion.SMOOTH
            addUpdateListener { val t = it.animatedValue as Float; place(lerp(a, b, t)); dim.alpha = t.coerceAtMost(1f); tbar.alpha = t.coerceIn(0f, 1f); bot.alpha = t.coerceIn(0f, 1f) }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(x: android.animation.Animator) { pager.alpha = 1f; settled = true; drop() } }); start() }
    }
    private fun drop() { if (settled && loaded && cover.visibility == View.VISIBLE && !closing) cover.animate().alpha(0f).setDuration(160).withEndAction { cover.visibility = View.GONE; cover.alpha = 1f }.start() }

    private fun moveBy(dy: Float) {
        val h = f.height.toFloat()
        if (dy > 0) { val k = 1 - minOf(dy / h, 1f) * .35f; pager.translationY = dy; pager.scaleX = k; pager.scaleY = k; val a = 1 - minOf(dy / (h * .45f), 1f); dim.alpha = a; tbar.alpha = a * (if (bars) 1f else 0f); bot.alpha = tbar.alpha }
        else pager.translationY = dy / 3
    }
    private fun release(dy: Float, v: Float) {
        if (dy > m.dp(110) || (v > 1500 && dy > m.dp(20))) return dismiss(dy)
        pager.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(Motion.SMOOTH).start(); dim.animate().alpha(1f).setDuration(200).start()
        for (x in listOf(tbar, bot)) x.animate().alpha(if (bars) 1f else 0f).setDuration(200).start()
        if (dy < -m.dp(70) || v < -1200) info()
    }
    private fun dismiss(dy: Float) {
        if (closing) return; closing = true; stop()
        val s = items[at]; val o = origin?.invoke(s); val h = f.height.toFloat()
        val d = (zoomView()?.drawable ?: o?.d)
        if (o == null || d == null) { pager.animate().translationY(h).alpha(0f).setDuration(260).start(); dim.animate().alpha(0f).setDuration(260).start(); for (x in listOf(tbar, bot)) x.animate().alpha(0f).setDuration(200).start(); f.postDelayed({ finish() }, 270); return }
        val k = 1 - minOf(dy.coerceAtLeast(0f) / h, 1f) * .35f; val b = fit(s); val cx = f.width / 2f; val cy = f.height / 2f + dy.coerceAtLeast(0f)
        val a = RectF(cx - b.width() * k / 2, cy - b.height() * k / 2, cx + b.width() * k / 2, cy + b.height() * k / 2)
        cover.setImageDrawable(d); cover.alpha = 1f; cover.visibility = View.VISIBLE; place(a); pager.visibility = View.INVISIBLE
        val to = RectF(o.r); val a0 = dim.alpha
        ValueAnimator.ofFloat(0f, 1f).apply { duration = 320; interpolator = Motion.SMOOTH
            addUpdateListener { val t = it.animatedValue as Float; place(lerp(a, to, t)); dim.alpha = a0 * (1 - t); tbar.alpha = minOf(tbar.alpha, 1 - t); bot.alpha = tbar.alpha }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(x: android.animation.Animator) { finish() } }); start() }
    }
    private fun finish() { if (m.stack.size == 1) m.finish() else m.pop(this, false) }

    private fun gone(s: Shot) { stop(); items = items - s; if (items.isEmpty()) return finish(); at = at.coerceAtMost(items.lastIndex); pager.adapter = Pages(); pager.setCurrentItem(at, false); film.adapter?.notifyDataSetChanged(); label() }
    private fun label() { val s = items[at]
        day.text = if (s.date > 0) (if (DateUtils.isToday(s.date)) "Today" else DateUtils.formatDateTime(m, s.date, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR)) else s.name; time.text = if (s.date > 0) Clock.time(m, s.date) else ""
        heart.setImageResource(if ("${s.id}" in Photos.favs(m)) R.drawable.f7_heart_fill else R.drawable.f7_heart); heart.imageTintList = android.content.res.ColorStateList.valueOf(if ("${s.id}" in Photos.favs(m)) RED else m.th.accent)
        strip.visibility = if (s.video) View.VISIBLE else View.GONE; edit?.visibility = if (s.video) View.GONE else View.VISIBLE; seek.progress = 0; clock.text = if (s.dur > 0) length(s.dur) else "0:00"; mark(false) }
    private fun centre() { (film.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(at, (film.width / 2 - m.dp(20)).coerceAtLeast(0)) }

    private fun edit(s: Shot) { try { m.startActivity(Intent(Intent.ACTION_EDIT).setClassName("xyz.pearos.camera", "xyz.pearos.camera.EditorActivity").setDataAndType(s.uri, "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (_: Exception) { m.err("Pear Camera is needed for editing.") } }
    private fun go(i: Intent) { m.safe { m.startActivity(Intent.createChooser(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) } }

    private fun info() {
        if (card != null) return; val s = items[at]; val th = m.th; val rows = m.col()
        fun add(k: String, v: String?) { if (v.isNullOrEmpty()) return
            rows.addView(m.line().apply { setPadding(m.dp(20), m.dp(9), m.dp(20), m.dp(9)); addView(m.text(k, 15f, th.sec), LinearLayout.LayoutParams(m.dp(92), -2)); addView(m.text(v, 15f).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(0, -2, 1f)) })
            rows.addView(View(m).apply { setBackgroundColor(th.sep) }, LinearLayout.LayoutParams(-1, 1).apply { leftMargin = m.dp(20) }) }
        fun fill(x: List<Pair<String, String>>) { rows.removeAllViews()
            add("Date", if (s.date > 0) DateUtils.formatDateTime(m, s.date, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY) else null)
            add("Size", if (s.size > 0) Formatter.formatShortFileSize(m, s.size) else null); add("Dimensions", if (s.w > 0) "${s.w} × ${s.h}" else null); add("Album", s.album.ifEmpty { null }); add("Length", if (s.video) length(s.dur) else null)
            for ((k, v) in x) add(k, v) }
        fill(emptyList())
        val c = m.col().apply { background = GradientDrawable().apply { setColor(th.pop); cornerRadii = floatArrayOf(m.dp(22f), m.dp(22f), m.dp(22f), m.dp(22f), 0f, 0f, 0f, 0f) }; isClickable = true; setPadding(0, 0, 0, insB) }
        c.addView(View(m).apply { background = m.round(th.chev, 3f) }, LinearLayout.LayoutParams(m.dp(36), m.dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = m.dp(8); bottomMargin = m.dp(6) })
        c.addView(m.text(s.name.ifEmpty { "Photo" }, 18f, bold = true, lines = 1).apply { setPadding(m.dp(20), m.dp(4), m.dp(20), m.dp(6)) })
        c.addView(CapScroll(m, (f.height * .42f).toInt()).apply { addView(rows) })
        val acts = m.line().apply { setPadding(m.dp(12), m.dp(6), m.dp(12), m.dp(8)) }
        fun btn(t: String, fn: () -> Unit) = acts.addView(m.text(t, 15f, th.accent, true, 1).apply { gravity = Gravity.CENTER; background = m.round(th.off, 99f); tap { close(); fn() } }, LinearLayout.LayoutParams(0, m.dp(40), 1f).apply { setMargins(m.dp(4), 0, m.dp(4), 0) })
        if (!s.video) btn("Edit") { edit(s) }
        if (!s.video) btn("Wallpaper") { go(Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(s.uri, "image/*").putExtra("mimeType", "image/*")) }
        if (mine) { val h = "${s.id}" in Photos.hidden(m); btn(if (h) "Unhide" else "Hide") { Photos.hide(m, listOf(s), !h); m.reload(); gone(s) } }
        c.addView(acts)
        val sc = View(m).apply { setBackgroundColor(0x59000000); alpha = 0f; setOnClickListener { close() } }
        f.addView(sc, FrameLayout.LayoutParams(-1, -1)); f.addView(c, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)); card = c; scrim = sc
        c.translationY = f.height.toFloat(); c.animate().translationY(0f).setDuration(380).setInterpolator(Motion.SMOOTH).start(); sc.animate().alpha(1f).setDuration(250).start()
        c.setOnTouchListener(object : View.OnTouchListener { var y0 = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean { when (e.actionMasked) { MotionEvent.ACTION_DOWN -> y0 = e.rawY; MotionEvent.ACTION_UP -> if (e.rawY - y0 > m.dp(70)) close() }; return false } })
        Photos.io.execute { val x = Photos.exif(m, s); if (x.isNotEmpty()) m.runOnUiThread { if (card === c) fill(x) } }
    }
    private fun close() { val c = card ?: return; val sc = scrim; card = null; scrim = null
        c.animate().translationY(c.height.toFloat()).setDuration(260).setInterpolator(Motion.SMOOTH).withEndAction { f.removeView(c) }.start(); sc?.animate()?.alpha(0f)?.setDuration(250)?.withEndAction { f.removeView(sc) }?.start() }

    private fun chrome(anim: Boolean) { dim.setBackgroundColor(if (bars) m.th.bg else Color.BLACK)
        for (v in listOf(tbar, bot)) { if (bars) v.visibility = View.VISIBLE; v.animate().alpha(if (bars) 1f else 0f).setDuration(if (anim) 200 else 0).withEndAction { if (!bars) v.visibility = View.INVISIBLE }.start() } }
    private fun flip() { bars = !bars; chrome(true) }

    private fun toggle(): Unit { video?.let { if (it.isPlaying) it.pause() else it.start(); return }
        val page = pager.findViewWithTag<FrameLayout>(at) ?: return
        val v = VideoView(m); video = v; page.addView(v, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)); v.setOnCompletionListener { stop(); label() }; v.setOnErrorListener { _, _, _ -> stop(); label(); m.err("This video can't be played."); true }
        v.setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_UP) flip(); true }; v.setVideoURI(items[at].uri); v.start(); Photos.ui.post(tick) }
    private fun stop(): Unit { Photos.ui.removeCallbacks(tick); video?.let { it.stopPlayback(); (it.parent as? ViewGroup)?.removeView(it) }; video = null }
    override fun hidden() = stop()
    override fun back(): Boolean { if (card != null) { close(); return true }; dismiss(0f); return true }

    private inner class Film : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = items.size
        override fun onCreateViewHolder(g: ViewGroup, t: Int) = object : RecyclerView.ViewHolder(ImageView(m).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(m.th.field)
            layoutParams = RecyclerView.LayoutParams(m.dp(34), m.dp(48)).apply { setMargins(m.dp(1), m.dp(3), m.dp(1), m.dp(3)) } }) {}
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, p: Int) { val v = h.itemView as ImageView; Thumbs.into(v, items[p], 96); val on = p == at; v.alpha = if (on) 1f else .6f; v.scaleY = if (on) 1.08f else .92f
            v.setOnClickListener { val i = h.adapterPosition; if (i >= 0) pager.setCurrentItem(i, false) } }
        override fun onViewRecycled(h: RecyclerView.ViewHolder) { (h.itemView as ImageView).tag = null }
    }

    private inner class Pages : PagerAdapter() {
        override fun getCount() = items.size
        override fun isViewFromObject(v: View, o: Any) = v === o
        override fun destroyItem(g: ViewGroup, p: Int, o: Any) = g.removeView(o as View)
        override fun instantiateItem(g: ViewGroup, p: Int): Any {
            val s = items[p]; val box = FrameLayout(m).apply { tag = p }; val z = ZoomView(m) { flip() }; box.addView(z, FrameLayout.LayoutParams(-1, -1)); g.addView(box)
            if (s.video) box.addView(m.circle(R.drawable.f7_play_fill, 0x99000000.toInt(), 64).apply { tap { toggle() } }, FrameLayout.LayoutParams(m.dp(64), m.dp(64), Gravity.CENTER))
            decode.execute {
                if (box.parent == null) return@execute
                val d = try { if (s.video) android.media.MediaMetadataRetriever().run { try { setDataSource(m, s.uri); getFrameAtTime(0)?.let { android.graphics.drawable.BitmapDrawable(m.resources, it) } } finally { release() } }
                    else ImageDecoder.decodeDrawable(ImageDecoder.createSource(m.contentResolver, s.uri)) { x, i, _ -> val k = maxOf(i.size.width, i.size.height) / 2048f; if (k > 1) x.setTargetSize((i.size.width / k).toInt(), (i.size.height / k).toInt()) } } catch (e: Throwable) { android.util.Log.w("PearApps", "photo", e); null }
                m.runOnUiThread { if (box.parent != null) { if (d != null) { z.setImageDrawable(d); (d as? Animatable)?.start() } else if (!s.video) box.addView(m.text("This picture can't be opened.", 17f, GREY), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)); if (p == at) { loaded = true; drop() } } }
            }
            return box
        }
    }
}
