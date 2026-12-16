package xyz.pearos.phone

import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File

/** Recorded messages with an inline player, plus the auto-answer settings. */
class VoicemailPage(a: MainActivity) : ListPage(a, "Voicemail", null, true) {
    private val h = Calls.h
    private val list = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    private val settings = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    private var mp: MediaPlayer? = null
    private var sel: Vm? = null; private var items = listOf<Vm>()
    private var speaker = true
    private val seek = seekBar(); private val pos = a.label("00:00", 12f, t.sec); private val left1 = a.label("", 12f, t.sec)
    private val playBtn = RoundButton(a, R.drawable.ic_play_arrow).apply { contentDescription = "Play or pause" }
    private val spk = RoundButton(a, R.drawable.ic_volume_up).apply { contentDescription = "Speaker"; on = true }
    private val player = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(16), 0, a.dp(16), a.dp(12)) }
    private var greetRec: MediaRecorder? = null
    private val ticker = object : Runnable { override fun run() { mp?.let { if (it.isPlaying) { seek.progress = it.currentPosition; times() } }; h.postDelayed(this, 250) } }

    private fun seekBar() = SeekBar(a).apply { progressTintList = android.content.res.ColorStateList.valueOf(t.accent); thumbTintList = android.content.res.ColorStateList.valueOf(if (t.night) -1 else t.accent)
        // keep the list from stealing the drag
        setOnTouchListener { v, _ -> v.parent.requestDisallowInterceptTouchEvent(true); false } }
    private fun onSeek(s: SeekBar, f: (Int) -> Unit) = s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { if (u) f(p) }; override fun onStartTrackingTouch(s: SeekBar) {}; override fun onStopTrackingTouch(s: SeekBar) {} })
    private fun times() { val p = seek.progress / 1000L; pos.text = mmss(p); left1.text = "-" + mmss((seek.max / 1000L - p).coerceAtLeast(0)) }

    init {
        head.addView(list); head.addView(settings); lv.adapter = ArrayAdapter<String>(a, 0)
        player.addView(seek, LinearLayout.LayoutParams(-1, -2)); player.addView(LinearLayout(a).apply { setPadding(a.dp(14), 0, a.dp(14), 0); addView(pos, LinearLayout.LayoutParams(0, -2, 1f)); addView(left1) })
        val pr = LinearLayout(a).apply { gravity = Gravity.CENTER }
        fun small(v: View, f: () -> Unit) { v.setOnClickListener { f() }; pr.addView(v, LinearLayout.LayoutParams(a.dp(48), a.dp(48)).apply { setMargins(a.dp(10), a.dp(8), a.dp(10), 0) }) }
        small(playBtn) { toggle() }
        small(spk) { speaker = !speaker; spk.on = speaker; sel?.let { start(it, mp?.currentPosition ?: 0) } }
        small(RoundButton(a, R.drawable.ic_call, t.green).apply { contentDescription = "Call back" }) { sel?.let { a.callNumber(it.number) } }
        small(RoundButton(a, R.drawable.ic_delete, t.red).apply { contentDescription = "Delete" }) { sel?.let { delete(it) } }
        player.addView(pr)
        onSeek(seek) { mp?.seekTo(it); times() }
    }

    private fun buildSettings() {
        settings.removeAllViews()
        val sw = IosSwitch(a, t).apply { set(Prefs.vmOn(a), false); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        val on = cell("Answer Unanswered Calls", null, t.label) { val v = !sw.on; sw.set(v, true); Prefs.sp(a).edit().putBoolean("vm", v).apply() }.apply { addView(sw) }
        val secs = cell("Answer After", "${Prefs.secs(a)} s", t.label, null)
        val bar = seekBar().apply { max = 25; progress = Prefs.secs(a) - 5; setPadding(a.dp(22), a.dp(12), a.dp(22), a.dp(14)) }
        onSeek(bar) { Prefs.sp(a).edit().putInt("secs", it + 5).apply(); (secs.getChildAt(1) as TextView).text = "${it + 5} s" }
        val own = Voicemail.greetingFile(a).length() > 0
        val g = ArrayList<View>()
        g += cell(if (greetRec != null) "Stop Recording" else if (own) "Re-record Greeting" else "Record Greeting", if (greetRec != null || own) null else "Default", if (greetRec != null) t.red else t.accent) { toggleGreeting() }
        if (own && greetRec == null) g += cell("Use Default Greeting", null, t.red) { a.sheet("Delete your recorded greeting?", listOf(Opt("Delete Greeting", true) { if (!Voicemail.greetingFile(a).delete()) a.toast("Greeting not deleted"); buildSettings() })) }
        settings.addView(section("Answering")); settings.addView(card(on, LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(secs); addView(bar, LinearLayout.LayoutParams(-1, -2)) }).also { (it.layoutParams as LinearLayout.LayoutParams).topMargin = 0 })
        settings.addView(section("Greeting")); settings.addView(card(*g.toTypedArray()).also { (it.layoutParams as LinearLayout.LayoutParams).topMargin = 0 })
        if (!a.isDialer()) settings.addView(card(cell("Set as default phone app") { a.askRole() }))
    }

    private fun toggleGreeting() {
        // Recorded to a temp file: the live greeting is only ever a finished, playable one.
        val f = File(a.cacheDir, "greeting_new.m4a")
        if (greetRec == null && !a.has(android.Manifest.permission.RECORD_AUDIO)) { a.toast("Allow the microphone to record a greeting"); return a.askPerms() }
        try {
            if (greetRec != null) { val r = greetRec!!; greetRec = null; try { r.stop() } finally { r.release() }; if (!f.renameTo(Voicemail.greetingFile(a))) a.toast("Greeting not saved") }
            else { stopPlayer(); val r = MediaRecorder(); try { r.setAudioSource(MediaRecorder.AudioSource.MIC); r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC); r.setOutputFile(f.path); r.setMaxDuration(30_000)
                r.setOnInfoListener { m, w, _ -> if (w == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED && greetRec === m) toggleGreeting() }; r.prepare(); r.start(); greetRec = r } catch (t: Throwable) { r.release(); throw t } }
        } catch (t: Throwable) { greetRec = null; f.delete(); a.toast("Recording failed") }
        buildSettings()
    }

    /** Leaving the page drops a half-made recording; the saved greeting stays. */
    private fun cancelGreeting() {
        val r = greetRec ?: return; greetRec = null
        try { r.stop() } catch (_: Throwable) {}; r.release(); File(a.cacheDir, "greeting_new.m4a").delete(); a.toast("Greeting not saved: recording was interrupted"); buildSettings()
    }

    override fun data() { buildSettings(); reload() }
    override fun shown() { h.removeCallbacks(ticker); h.post(ticker); reload() }
    override fun hidden() { h.removeCallbacks(ticker); stopPlayer(); cancelGreeting() }
    override fun destroy() = hidden()

    private fun reload() {
        (player.parent as? LinearLayout)?.removeView(player); list.removeAllViews(); items = Store.list(a); a.countVm()
        if (items.none { it.id == sel?.id }) { sel = null }
        if (items.isEmpty()) { list.addView(a.label("No Voicemail", 17f, t.sec).apply { gravity = Gravity.CENTER; setPadding(a.dp(20), a.dp(28), a.dp(20), a.dp(20)) }); return }
        list.addView(card(*items.map { row(it) }.toTypedArray()).also { (it.layoutParams as LinearLayout.LayoutParams).topMargin = a.dp(4) })
    }
    private fun row(v: Vm): View {
        val hit = People.find(v.number); val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        val r = SwipeRow(a, t); pressable(r.front, t, t.card); r.front.setPadding(a.dp(8), a.dp(10), a.dp(4), a.dp(10)); r.onDelete = { delete(v) }
        r.front.addView(View(a).apply { background = round(if (v.unread) t.accent else 0, a.dp(5).toFloat()); if (v.unread) contentDescription = "New" }, LinearLayout.LayoutParams(a.dp(10), a.dp(10)).apply { marginEnd = a.dp(8) })
        r.front.addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(a.label(hit?.first?.name ?: nameFor(a, v.number) ?: if (v.number.isEmpty()) "Unknown" else a.fmt(v.number), 17f, t.label, true).oneLine()); addView(a.label(hit?.second?.label ?: "phone", 14f, t.sec)) }, LinearLayout.LayoutParams(0, -2, 1f))
        r.front.addView(LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END; addView(a.label(a.whenText(v.time), 14f, t.sec)); addView(a.label(mmss(v.dur.toLong()), 14f, t.sec)) })
        r.front.addView(a.iconBtn(R.drawable.ic_info, "Info", t.accent, 12) { a.push(CardPage(a, hit?.first, v.number, null)) }, LinearLayout.LayoutParams(a.dp(46), a.dp(46)))
        r.front.setOnClickListener { if (sel?.id == v.id) { stopPlayer(); sel = null; reload() } else select(v) }
        box.addView(r); if (sel?.id == v.id) box.addView(player); return box
    }
    private fun delete(v: Vm) { if (sel?.id == v.id) { stopPlayer(); sel = null }
        try { Store.delete(a, v) } catch (t: Throwable) { a.toast("Not deleted: ${t.message}") }; reload() }
    private fun select(v: Vm) { sel = v; if (v.unread) try { Store.markRead(a, v.id) } catch (_: Throwable) {}; reload(); start(v, 0) }

    private fun start(v: Vm, at: Int) {
        stopPlayer()
        if (Calls.current() != null) { a.toast("Cannot play during a call"); return }
        val p = MediaPlayer()
        try {
            a.getSystemService(AudioManager::class.java).mode = if (speaker) AudioManager.MODE_NORMAL else AudioManager.MODE_IN_COMMUNICATION
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(if (speaker) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            p.setDataSource(File(Store.dir(a), v.file).path); p.prepare(); seek.max = p.duration; seek.progress = at; p.seekTo(at); p.setOnCompletionListener { icon(false); seek.progress = 0; times() }; p.start()
            mp = p; icon(true); times()
        } catch (t: Throwable) { p.release(); resetMode(); a.toast("Cannot play this message") }
    }
    private fun icon(playing: Boolean) { playBtn.drawableRes = if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow }
    private fun toggle() { val m = mp; if (m == null) { sel?.let { start(it, 0) }; return }; if (m.isPlaying) { m.pause(); icon(false) } else { m.start(); icon(true) } }
    private fun resetMode() { if (Calls.list.isEmpty()) a.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_NORMAL }
    /** Leaves the audio mode alone unless we were playing: a call may be using it. */
    private fun stopPlayer() { val m = mp ?: return; mp = null; m.release(); icon(false); resetMode() }
}
