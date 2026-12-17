package xyz.pearos.phone

import android.content.Context
import android.content.Intent
import android.media.*
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile
import android.util.Log
import java.io.File

/** Auto-answer + greeting + record. Every entry point is wrapped by the caller: failure leaves a normal call. */
object Voicemail {
    const val T = "PearVM"
    private val h = Handler(Looper.getMainLooper())
    private val timers = HashMap<Call, Runnable>()
    @Volatile var call: Call? = null
    private var phase = ""
    private var mp: MediaPlayer? = null
    val active get() = call != null

    fun greetingFile(c: Context) = File(c.filesDir, "greeting.m4a")
    private fun ttsFile(c: Context) = File(c.cacheDir, "greeting_tts.wav")

    fun onAdded(c: Context, call: Call) {
        if (!active) link(c, false)
        if (call.state != Call.STATE_RINGING || !Prefs.vmOn(c)) return
        val ms = Prefs.secs(c) * 1000L
        val r = Runnable { timers.remove(call); try { fire(c, call) } catch (t: Throwable) { fail(t) } }
        timers[call] = r; h.postDelayed(r, ms); Log.i(T, "ringing; auto-answer in ${ms / 1000}s")
    }

    private fun fire(c: Context, call: Call) {
        val other = Calls.list.any { it !== call && it.state != Call.STATE_RINGING && it.state != Call.STATE_DISCONNECTED }
        if (call.state != Call.STATE_RINGING || !Prefs.vmOn(c) || other || active) { Log.i(T, "skip auto-answer other=$other"); return }
        this.call = call; phase = "answering"
        Log.i(T, "answering"); call.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun onState(c: Context, call: Call) {
        if (call.state != Call.STATE_RINGING) timers.remove(call)?.let { h.removeCallbacks(it) }
        if (call !== this.call) return
        when (call.state) {
            Call.STATE_ACTIVE -> if (phase == "answering") { phase = "greet"; greet(c) }
            Call.STATE_DISCONNECTED -> stop(c, true)
        }
    }

    fun onRemoved(call: Call) { timers.remove(call)?.let { h.removeCallbacks(it) } }

    /** Samsung driver switch: our playback goes to the caller and the caller to our recorder; speaker and mic are out of it.
     *  It outlives the app, and a normal call is silent with it on, so it is cleared around every call. */
    private const val LINK = "g_call_forwarding_enable"
    private fun link(c: Context, on: Boolean): Boolean {
        val a = c.getSystemService(AudioManager::class.java)
        a.setParameters("$LINK=$on"); val now = a.getParameters(LINK); Log.i(T, "direct audio want=$on now=$now")
        return now.endsWith("=$on")
    }

    private fun greet(c: Context) {
        val am = c.getSystemService(AudioManager::class.java)
        Calls.svc?.setAudioRoute(CallAudioState.ROUTE_WIRED_OR_EARPIECE) // never the loudspeaker
        c.startActivity(Intent(c, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        Log.i(T, "active; mode=${am.mode} a11y=${RecordAccess.on}")
        h.postDelayed({
            try {
                if (phase != "greet") return@postDelayed
                if (link(c, true)) loud(am) else Log.w(T, "direct audio refused; caller will not hear the greeting")
                val g = greetingFile(c)
                val own = g.length() > 0 && try { play(c, g); true } catch (t: Throwable) {
                    Log.w(T, "own greeting set aside: ${t.message}"); mp?.release(); mp = null
                    g.renameTo(File(c.filesDir, "greeting_old.m4a")); false
                }
                Log.i(T, if (own) "greeting=user" else "greeting=default")
                if (!own) play(c, null)
            } catch (t: Throwable) { fail(t) }
        }, 300)
    }

    private fun play(c: Context, f: File?) {
        val p = MediaPlayer(); mp = p
        p.apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            if (f != null) setDataSource(f.path) else c.resources.openRawResourceFd(R.raw.greeting).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            setOnCompletionListener { Log.i(T, "greeting done"); beepThenRecord(c) }
            setOnErrorListener { _, w, x -> Log.e(T, "player err $w/$x"); beepThenRecord(c); true }
            prepare(); setVolume(.7f, .7f); check(duration <= 31_000) { "too long: ${duration / 1000}s" }; start()
        }
    }

    private var am: AudioManager? = null
    private val vols = HashMap<Int, Int>()
    private fun loud(a: AudioManager) {
        am = a
        for (st in intArrayOf(AudioManager.STREAM_MUSIC)) {
            vols.putIfAbsent(st, a.getStreamVolume(st)); a.setStreamVolume(st, a.getStreamMaxVolume(st), 0)
        }
    }
    /** Also hands the sound back to the normal call path. */
    private fun restoreVolume() { Calls.svc?.let { link(it, false) }; vols.forEach { (st, v) -> am?.setStreamVolume(st, v, 0) }; vols.clear() }

    private fun beepThenRecord(c: Context) {
        if (phase != "greet") return
        phase = "beep"; mp?.release(); mp = null
        try { ToneGenerator(AudioManager.STREAM_MUSIC, 60).startTone(ToneGenerator.TONE_PROP_BEEP, 400) } catch (t: Throwable) { Log.e(T, "beep", t) }
        h.postDelayed({
            try {
                if (phase != "beep") return@postDelayed
                phase = "rec"
                c.startForegroundService(Intent(c, RecorderService::class.java).putExtra("n", call?.number() ?: ""))
            } catch (t: Throwable) { fail(t) }
        }, 600)
    }

    /** Recorder finished (time limit, hang-up or stop). */
    fun recDone() { h.post { try { val c = call; if (c != null && phase == "rec") { phase = ""; call = null; restoreVolume(); c.disconnect() } } catch (t: Throwable) { fail(t) } } }

    /** User answered / took over: drop greeting and recording, keep the call. */
    fun takeOver(c: Call) {
        if (c !== call) { timers.remove(c)?.let { h.removeCallbacks(it) }; return }
        Log.i(T, "take over in phase=$phase")
        RecorderService.discard = true; RecorderService.stop = true
        stop(null, false); call = null
        Calls.svc?.setAudioRoute(CallAudioState.ROUTE_WIRED_OR_EARPIECE)
    }

    private fun stop(c: Context?, hangup: Boolean) {
        h.removeCallbacksAndMessages(null)
        mp?.release(); mp = null
        if (phase == "rec") RecorderService.stop = true
        restoreVolume()
        if (hangup) { call = null; phase = "" } else phase = ""
    }

    fun fail(t: Throwable) {
        Log.e(T, "voicemail failed; leaving a normal call", t)
        try { stop(null, false); call = null; RecorderService.discard = true; RecorderService.stop = true } catch (_: Throwable) {}
    }
}
