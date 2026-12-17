package xyz.pearos.memos

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.*
import android.media.MediaPlayer
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.MotionEvent
import android.widget.*
import java.util.Date

fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

class MemosActivity : Base() {
    var onPerm: (() -> Unit)? = null
    override fun accent(night: Boolean) = if (night) 0xFF0A84FF.toInt() else BLUE
    override fun home(): Screen = ListScreen(this)
    override fun onCreate(s: Bundle?) { super.onCreate(s); Memos.io.execute { runCatching { Memos.clean(this) } } }
    fun record() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { onPerm = { record() }; requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1); return }
        if (RecService.state == 0) RecService.send(this, RecService.START)
        if (stack.lastOrNull() !is RecordScreen) push(RecordScreen(this), modal = true)
    }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        if (r.firstOrNull() == PackageManager.PERMISSION_GRANTED) onPerm?.invoke() else err("Allow microphone access in Settings to record.")
        onPerm = null }
}

class ListScreen(a: Base) : Screen(a) {
    private lateinit var page: Page; private var open: String? = null; private var query = ""
    private var mp: MediaPlayer? = null; private var playing: String? = null; private var seek: SeekBar? = null; private var cur: TextView? = null; private var playBtn: ImageView? = null
    private val tick = object : Runnable { override fun run() { mp?.let { p -> try { if (!seekDrag) { seek?.progress = p.currentPosition; cur?.text = clock(p.currentPosition.toLong()) } } catch (_: Exception) {} }; Memos.ui.postDelayed(this, 200) } }
    private var seekDrag = false

    override fun build(): View {
        page = Page(a, "All Recordings", this)
        page.right(R.drawable.i_restore_from_trash) { a.push(TrashScreen(a)) }
        page.head.addView(a.search("Search", query) { q -> query = q.trim(); refresh() })
        val rec = FrameLayout(a).apply { addView(View(a).apply { background = GradientDrawableRing(a) }, FrameLayout.LayoutParams(a.dp(62), a.dp(62), Gravity.CENTER))
            addView(View(a).apply { background = a.round(RED, 99f) }, FrameLayout.LayoutParams(a.dp(50), a.dp(50), Gravity.CENTER)); tap { stop(); (a as MemosActivity).record() } }
        page.dock(rec, a.dp(84)); return page
    }
    override fun shown() { refresh(); Memos.ui.post(tick); if (RecService.state != 0 && a.stack.lastOrNull() === this) (a as MemosActivity).record() }
    override fun hidden() { Memos.ui.removeCallbacks(tick); stop() }
    private fun stop() { mp?.release(); mp = null; playing = null }

    private fun refresh() = page.render {
        val all = Memos.list(a); val l = if (query.isEmpty()) all else all.filter { it.title.contains(query, true) }
        if (l.isEmpty()) { page.body.addView(a.empty(if (all.isEmpty()) "No Recordings" else "No Results")); return@render }
        page.lazy(l.asSequence().map { m -> item(m) })
    }
    private fun item(m: Memo): View {
        val x = open == m.f.name
        val c = a.col().apply { setBackgroundColor(a.th.card); setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10))
            addView(a.text(m.title, 17f, bold = true, lines = 1))
            addView(a.line().apply { addView(a.text(DateFormat.getMediumDateFormat(a).format(Date(m.at)), 14f, a.th.sec), LinearLayout.LayoutParams(0, -2, 1f)); addView(a.text(clock(m.dur), 14f, a.th.sec)) })
            if (x) addView(player(m)) }
        c.setOnClickListener { stop(); open = if (x) null else m.f.name; refresh() }
        val sw = SwipeRow(a, c, listOf(Swipe("Delete", RED) { del(m) }))
        return a.col().apply { addView(sw); addView(View(a).apply { setBackgroundColor(a.th.sep) }, LinearLayout.LayoutParams(-1, 1).apply { leftMargin = a.dp(16) }) }
    }
    private fun del(m: Memo) = Memos.io.execute { val e = try { Memos.delete(a, m); null } catch (x: Exception) { x.message }; a.runOnUiThread { if (e != null) a.err(e); if (open == m.f.name) open = null; refresh() } }

    private fun player(m: Memo): View = a.col().apply {
        val sb = SeekBar(a).apply { max = maxOf(m.dur.toInt(), 1); progressTintList = android.content.res.ColorStateList.valueOf(a.th.accent); thumbTintList = progressTintList
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { if (u) cur?.text = clock(p.toLong()) }
                override fun onStartTrackingTouch(s: SeekBar) { seekDrag = true }
                override fun onStopTrackingTouch(s: SeekBar) { seekDrag = false; mp?.seekTo(s.progress) } }) }
        seek = sb; val t = a.text("0:00", 12f, a.th.sec); cur = t
        addView(sb, LinearLayout.LayoutParams(-1, a.dp(40)).apply { topMargin = a.dp(6) })
        addView(a.line().apply { addView(t, LinearLayout.LayoutParams(0, -2, 1f)); addView(a.text("-" + clock(m.dur), 12f, a.th.sec)) })
        fun skip(id: Int, d: Int) = a.icon(id).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE; contentDescription = "${d / 1000} seconds"; val q = a.dp(13); setPadding(q, q, q, q); tap { mp?.let { p -> val n = (p.currentPosition + d).coerceIn(0, p.duration); p.seekTo(n); sb.progress = n } ?: run { start(m); mp?.seekTo(maxOf(0, d)) } } }
        val pb = a.icon(if (playing == m.f.name && mp?.isPlaying == true) R.drawable.i_pause else R.drawable.i_play, a.th.label).apply { setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10))
            tap { val p = mp; if (p == null || playing != m.f.name) start(m) else if (p.isPlaying) p.pause() else p.start(); setImageResource(if (mp?.isPlaying == true) R.drawable.i_pause else R.drawable.i_play) } }
        playBtn = pb
        addView(a.line().apply { gravity = Gravity.CENTER; addView(skip(R.drawable.f7_gobackward_15, -15000), LinearLayout.LayoutParams(a.dp(64), a.dp(52))); addView(pb, LinearLayout.LayoutParams(a.dp(64), a.dp(52))); addView(skip(R.drawable.f7_goforward_15, 15000), LinearLayout.LayoutParams(a.dp(64), a.dp(52))) })
        addView(a.line().apply { gravity = Gravity.CENTER
            addView(a.icon(R.drawable.i_ios_share).apply { setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10)); tap { a.startActivity(Memos.share(a, m)) } }, LinearLayout.LayoutParams(a.dp(48), a.dp(44)))
            addView(a.icon(R.drawable.i_edit).apply { setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10)); tap { stop(); a.push(TrimScreen(a, m)) } }, LinearLayout.LayoutParams(a.dp(48), a.dp(44)))
            addView(a.icon(R.drawable.i_info).apply { setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10)); tap { a.alert("Rename", input = m.title, ok = "Done") { n -> if (n.isNotEmpty()) Memos.io.execute { Memos.rename(a, m, n); a.runOnUiThread { refresh() } } } } }, LinearLayout.LayoutParams(a.dp(48), a.dp(44)))
            addView(a.icon(R.drawable.i_delete, RED).apply { setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10)); tap { del(m) } }, LinearLayout.LayoutParams(a.dp(48), a.dp(44))) })
    }
    private fun start(m: Memo) {
        stop(); playing = m.f.name
        mp = MediaPlayer().apply { try { setDataSource(m.f.path); prepare(); start(); setOnCompletionListener { playBtn?.setImageResource(R.drawable.i_play); seek?.progress = 0 } } catch (e: Exception) { a.err("This recording could not be played.") } }
        playBtn?.setImageResource(R.drawable.i_pause)
    }
}

/** Red ring around the record button. */
class GradientDrawableRing(a: Base) : android.graphics.drawable.GradientDrawable() { init { shape = OVAL; setColor(0); setStroke(a.dp(3), a.th.sec) } }

class WaveView(c: android.content.Context, private val color: Int) : View(c) {
    private val bars = FloatArray(64); private var n = 0; private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeCap = Paint.Cap.ROUND }
    fun push(a: Float) { System.arraycopy(bars, 1, bars, 0, bars.size - 1); bars[bars.size - 1] = a; n++; invalidate() }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density; val step = width / bars.size.toFloat(); p.strokeWidth = step * .5f
        for (i in bars.indices) { val h = maxOf(2 * d, bars[i] * height); val x = step * (i + .5f); c.drawLine(x, (height - h) / 2, x, (height + h) / 2, p) }
    }
}

class RecordScreen(a: Base) : Screen(a) {
    private lateinit var time: TextView; private lateinit var wave: WaveView; private lateinit var pauseBtn: ImageView; private lateinit var stopBtn: FrameLayout; private var seen = false; private val t0 = System.currentTimeMillis()
    private val tick = object : Runnable { override fun run() {
        val s = RecService.state; if (s != 0) seen = true
        if ((seen || System.currentTimeMillis() - t0 > 4000) && s == 0) { a.pop(this@RecordScreen); return }
        val e = RecService.elapsed; time.text = "%d:%02d.%d".format(e / 60000, e / 1000 % 60, e / 100 % 10)
        wave.push(if (s == 1) Math.sqrt(RecService.amp() / 32767.0).toFloat().coerceIn(0f, 1f) else 0f)
        pauseBtn.setImageResource(if (s == 2) R.drawable.i_mic else R.drawable.i_pause)
        Memos.ui.postDelayed(this, 60) } }

    override fun build(): View {
        val p = Page(a, "New Recording", this, large = false)
        time = a.text("0:00.0", 56f, bold = true).apply { gravity = Gravity.CENTER; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); setPadding(0, a.dp(60), 0, a.dp(20)) }
        wave = WaveView(a, RED)
        pauseBtn = a.circle(R.drawable.i_pause, a.th.off, 64, a.th.label).apply { setOnClickListener { if (RecService.state == 1) RecService.inst?.pause() else RecService.inst?.resume() } }
        stopBtn = FrameLayout(a).apply { addView(View(a).apply { background = GradientDrawableRing(a) }, FrameLayout.LayoutParams(a.dp(72), a.dp(72), Gravity.CENTER))
            addView(View(a).apply { background = a.round(RED, 8f) }, FrameLayout.LayoutParams(a.dp(30), a.dp(30), Gravity.CENTER)); tap { RecService.inst?.finish(); a.pop(this@RecordScreen) } }
        p.body.addView(time, LinearLayout.LayoutParams(-1, -2)); p.body.addView(wave, LinearLayout.LayoutParams(-1, a.dp(140)).apply { setMargins(a.dp(16), a.dp(10), a.dp(16), a.dp(30)) })
        p.body.addView(a.line().apply { gravity = Gravity.CENTER; addView(pauseBtn); addView(View(a), LinearLayout.LayoutParams(a.dp(50), 1)); addView(stopBtn, LinearLayout.LayoutParams(a.dp(72), a.dp(72))) })
        return p
    }
    override fun shown() { Memos.ui.post(tick) }
    override fun hidden() { Memos.ui.removeCallbacks(tick) }
    override fun back(): Boolean { a.pop(this); return true }
}

class TrimScreen(a: Base, private val m: Memo) : Screen(a) {
    private var from = 0L; private var to = m.dur; private var mp: MediaPlayer? = null
    private lateinit var bar: TrimBar; private lateinit var label: TextView
    private val stopper = Runnable { mp?.pause() }
    override fun build(): View {
        val p = Page(a, "Trim", this, "Back", false); to = m.dur.coerceAtLeast(1)
        label = a.text("", 17f).apply { gravity = Gravity.CENTER; setPadding(0, a.dp(40), 0, a.dp(20)) }
        bar = TrimBar(a, a.th.accent, a.th.off, m.dur) { f, t -> from = f; to = t; upd() }
        p.body.addView(label); p.body.addView(bar, LinearLayout.LayoutParams(-1, a.dp(64)).apply { setMargins(a.dp(20), 0, a.dp(20), a.dp(20)) })
        p.body.addView(a.text("Preview", 17f, a.th.accent).apply { gravity = Gravity.CENTER; setPadding(0, a.dp(12), 0, a.dp(12)); tap { preview() } })
        p.body.addView(a.card(listOf(a.row("Trim", color = a.th.accent) { save() })))
        upd(); return p
    }
    private fun upd() { label.text = "${clock(from)} – ${clock(to)}  (${clock(to - from)})" }
    private fun preview() { mp?.release(); Memos.ui.removeCallbacks(stopper)
        mp = MediaPlayer().apply { try { setDataSource(m.f.path); prepare(); seekTo(from.toInt()); start() } catch (_: Exception) {} }; Memos.ui.postDelayed(stopper, to - from) }
    override fun hidden() { Memos.ui.removeCallbacks(stopper); mp?.release(); mp = null }
    private fun save() { if (to - from < 500) { a.err("Choose a longer part to keep."); return }
        a.sheet(null, listOf(Base.Act("Trim Original") { go(true) }, Base.Act("Save as New Recording") { go(false) })) }
    private fun go(replace: Boolean) = Memos.io.execute {
        val dst = if (replace) java.io.File(m.f.parentFile, ".new.m4a") else java.io.File(m.f.parentFile, "${System.currentTimeMillis()}.m4a")
        val e = try { Memos.trim(m.f, dst, from, to)
            if (replace) { if (!dst.renameTo(m.f)) throw java.io.IOException("The recording could not be saved."); Memos.add(a, m.f, m.title, to - from, m.at) } else Memos.add(a, dst, m.title + " (Trimmed)", to - from, System.currentTimeMillis()); null } catch (x: Exception) { dst.delete(); x.message ?: "Trimming failed." }
        a.runOnUiThread { if (e != null) a.err(e) else a.pop(this) } }
}

class TrimBar(c: android.content.Context, private val on: Int, private val off: Int, private val dur: Long, private val ch: (Long, Long) -> Unit) : View(c) {
    private var f = 0f; private var t = 1f; private var drag = 0; private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val d = resources.displayMetrics.density
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); p.color = off; c.drawRoundRect(0f, h * .3f, w, h * .7f, 6 * d, 6 * d, p)
        p.color = on; c.drawRect(f * w, h * .3f, t * w, h * .7f, p); c.drawRoundRect(f * w - 5 * d, 0f, f * w + 5 * d, h, 4 * d, 4 * d, p); c.drawRoundRect(t * w - 5 * d, 0f, t * w + 5 * d, h, 4 * d, 4 * d, p)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = (e.x / width).coerceIn(0f, 1f)
        when (e.actionMasked) { MotionEvent.ACTION_DOWN -> { drag = if (Math.abs(x - f) <= Math.abs(x - t)) 1 else 2; parent.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE -> { val min = 500f / dur.coerceAtLeast(1); if (drag == 1) f = x.coerceAtMost(t - min).coerceAtLeast(0f) else t = x.coerceAtLeast(f + min).coerceAtMost(1f); invalidate(); ch((f * dur).toLong(), (t * dur).toLong()) } }
        return true
    }
}

class TrashScreen(a: Base) : Screen(a) {
    private lateinit var page: Page
    override fun build(): View { page = Page(a, "Recently Deleted", this, "All Recordings")
        page.right("Delete All", false) { if (Memos.trash(a).isNotEmpty()) a.alert("Delete All", "These recordings will be deleted permanently.", "Delete", red = true) { work { Memos.erase(a, Memos.trash(a)) } } }
        return page }
    override fun shown() = refresh()
    private fun work(f: () -> Unit) = Memos.io.execute { val e = try { f(); null } catch (x: Exception) { x.message }; a.runOnUiThread { if (e != null) a.err(e); refresh() } }
    private fun refresh(): Unit = page.render {
        val l = Memos.trash(a); if (l.isEmpty()) { page.body.addView(a.empty("No Recently Deleted Recordings")); return@render }
        page.body.addView(a.note("Recordings are deleted after 30 days."))
        page.lazy(l.asSequence().map { b ->
            val left = (30 - (System.currentTimeMillis() - b.gone) / 86_400_000L).coerceAtLeast(1)
            val r = a.row(b.title, "$left day${if (left > 1) "s" else ""} left · ${clock(b.dur)}", click = { a.sheet(b.title, listOf(Base.Act("Recover") { work { Memos.restore(a, b) } }, Base.Act("Delete Now", red = true) { work { Memos.erase(a, listOf(b)) } })) })
            SwipeRow(a, r, listOf(Swipe("Recover", BLUE) { work { Memos.restore(a, b) } }, Swipe("Delete", RED) { work { Memos.erase(a, listOf(b)) } })) })
    }
}
