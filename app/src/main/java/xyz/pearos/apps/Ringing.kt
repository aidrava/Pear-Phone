package xyz.pearos.apps

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.*
import android.net.Uri
import android.os.*
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Plays the sound and shows the full-screen notification until stopped, snoozed or 15 minutes pass. */
class RingService : Service() {
    companion object {
        val items = ArrayList<Ring>(); var ui: (() -> Unit)? = null
        private const val STOP = "stop"; private const val SNOOZE = "snooze"
        private var lock: PowerManager.WakeLock? = null
        fun ring(c: Context, r: Ring) {
            if (lock == null) lock = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pear:ring").apply { setReferenceCounted(false) }
            lock!!.acquire(16 * 60_000L); items += r
            c.startForegroundService(Intent(c, RingService::class.java))
        }
        fun stop(c: Context, snooze: Boolean) { c.startForegroundService(Intent(c, RingService::class.java).setAction(if (snooze) SNOOZE else STOP)) }
    }
    private val h = Handler(Looper.getMainLooper()); private var tone: Ringtone? = null; private var beep: ToneGenerator? = null; private var started = 0L
    private val timeout = Runnable { items.filter { it.kind == "alarm" }.forEach { Clock.missed(this, it.label, started) }; end(false) }
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        startForeground(1, notification())
        when (i?.action) { STOP -> end(false); SNOOZE -> end(true)
            else -> if (items.isEmpty()) end(false) else { started = System.currentTimeMillis(); play(items.last()); h.removeCallbacks(timeout); h.postDelayed(timeout, 15 * 60_000L); ui?.invoke() } }
        return START_NOT_STICKY
    }
    private fun end(snooze: Boolean) {
        if (snooze) items.filter { it.snooze }.forEach { Clock.snooze(this, it.id) }
        items.clear(); silence(); h.removeCallbacksAndMessages(null); ui?.invoke(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); lock?.release()
    }
    private fun notification(): Notification {
        Clock.channels(this); val r = items.lastOrNull()
        val full = PendingIntent.getActivity(this, 0, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun act(s: String, a: String) = Notification.Action.Builder(null, s, PendingIntent.getForegroundService(this, 0, Intent(this, RingService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)).build()
        return Notification.Builder(this, Clock.CH_RING).setSmallIcon(R.drawable.i_alarm).setColor(ORANGE).setContentTitle(items.joinToString { it.label }.ifEmpty { "Clock" }).setContentText(if (r?.kind == "timer") "Timer done" else Clock.time(this, System.currentTimeMillis()))
            .setCategory(Notification.CATEGORY_ALARM).setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(true).setContentIntent(full).setFullScreenIntent(full, true)
            .apply { if (items.any { it.snooze }) addAction(act("Snooze", SNOOZE)); addAction(act("Stop", STOP)) }.build()
    }

    private fun play(r: Ring) {
        silence(); val au = getSystemService(AudioManager::class.java); val call = au.mode != AudioManager.MODE_NORMAL && au.mode != AudioManager.MODE_RINGTONE
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        if (r.vibrate) getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 900), 0), attrs)
        if (r.tone == "") return
        val uri = r.tone?.let(Uri::parse) ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getValidRingtoneUri(this)
        runCatching { tone = uri?.let { RingtoneManager.getRingtone(this, it) }?.apply { audioAttributes = attrs; isLooping = true; volume = if (call) 0.15f else 1f; play() } }
        // never stay silent: fall back to a generated tone if the file could not be played
        h.postDelayed({ if (items.isNotEmpty() && runCatching { tone?.isPlaying }.getOrNull() != true) runCatching { beep = ToneGenerator(AudioManager.STREAM_ALARM, if (call) 20 else 100).apply { startTone(ToneGenerator.TONE_CDMA_ALERT_NETWORK_LITE) }
            h.post(object : Runnable { override fun run() { beep?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1000); if (beep != null) h.postDelayed(this, 1500) } }) } }, 1500)
    }
    private fun silence() { runCatching { tone?.stop() }; tone = null; beep?.release(); beep = null; getSystemService(Vibrator::class.java).cancel() }
    override fun onDestroy() { silence(); super.onDestroy() }
}

/** Full-screen alarm over the lock screen. */
class RingActivity : Base() {
    override val forceDark = true
    override fun accent(night: Boolean) = 0xFFFF9F0A.toInt()
    override fun home(): Screen = object : Screen(this) {
        override fun build(): View {
            val c = a.col().apply { gravity = Gravity.CENTER_HORIZONTAL; setBackgroundColor(Color.BLACK); setPadding(a.dp(30), a.dp(90), a.dp(30), a.dp(70)) }
            c.addView(android.widget.TextClock(a).apply { format12Hour = "h:mm"; format24Hour = "HH:mm"; textSize = 88f; setTextColor(Color.WHITE); typeface = android.graphics.Typeface.create("sans-serif-light", 0) })
            c.addView(a.text(RingService.items.joinToString("\n") { it.label }, 24f, Color.WHITE).apply { gravity = Gravity.CENTER })
            c.addView(View(a), LinearLayout.LayoutParams(1, 0, 1f))
            fun big(s: String, bg: Int, fn: () -> Unit) = c.addView(a.text(s, 24f, Color.WHITE, true).apply { gravity = Gravity.CENTER; background = a.round(bg, 99f); tap(fn) }, LinearLayout.LayoutParams(-1, a.dp(76)).apply { topMargin = a.dp(18) })
            if (RingService.items.any { it.snooze }) big("Snooze", a.th.accent) { RingService.stop(a, true) }
            big("Stop", 0xFF3A3A3C.toInt()) { RingService.stop(a, false) }
            return FrameLayout(a).apply { addView(c, -1, -1) }
        }
        override fun back() = true
    }
    override fun onCreate(s: Bundle?) {
        setShowWhenLocked(true); setTurnScreenOn(true); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); volumeControlStream = AudioManager.STREAM_ALARM
        super.onCreate(s); RingService.ui = cb; refresh()
    }
    private fun refresh() { if (RingService.items.isEmpty()) finishAndRemoveTask() else onConfigurationChanged(resources.configuration) }
    private val cb: () -> Unit = { refresh() }
    override fun onDestroy() { if (RingService.ui === cb) RingService.ui = null; super.onDestroy() }
}
