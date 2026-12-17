package xyz.pearos.memos

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Records AAC 44.1 kHz in a microphone foreground service; pauses itself on a call or when another app takes audio. */
class RecService : Service() {
    companion object {
        const val START = "start"; const val PAUSE = "pause"; const val RESUME = "resume"; const val STOP = "stop"
        @Volatile var inst: RecService? = null
        /** 0 idle, 1 recording, 2 paused */
        val state get() = inst?.st ?: 0
        val elapsed get() = inst?.ms() ?: 0L
        fun amp(): Int = try { if (inst?.st == 1) inst?.rec?.maxAmplitude ?: 0 else 0 } catch (_: Exception) { 0 }
        fun send(c: Context, a: String) { val i = Intent(c, RecService::class.java).setAction(a); if (a == START) c.startForegroundService(i) else c.startService(i) }
    }
    private var st = 0; private var rec: MediaRecorder? = null; private var acc = 0L; private var since = 0L
    private lateinit var out: File; private var startedAt = 0L; private var wl: PowerManager.WakeLock? = null
    private lateinit var am: AudioManager; private var focus: AudioFocusRequest? = null
    private val phone = object : PhoneStateListener() { override fun onCallStateChanged(s: Int, n: String?) { if (s != TelephonyManager.CALL_STATE_IDLE) pause() } }
    private val fl = AudioManager.OnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause() }

    private fun ms() = acc + if (st == 1) SystemClock.elapsedRealtime() - since else 0

    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        when (i?.action) { START -> begin(); PAUSE -> pause(); RESUME -> resume(); STOP -> finish() }
        if (st == 0) stopSelf(); return START_NOT_STICKY
    }

    private fun notif(): Notification {
        val nm = getSystemService(NotificationManager::class.java); nm.createNotificationChannel(NotificationChannel("rec", "Recording", NotificationManager.IMPORTANCE_LOW))
        fun act(t: String, a: String) = Notification.Action.Builder(null, t, PendingIntent.getService(this, a.hashCode(), Intent(this, RecService::class.java).setAction(a), PendingIntent.FLAG_UPDATE_CURRENT)).build()
        return Notification.Builder(this, "rec").setSmallIcon(R.drawable.i_mic).setContentTitle("Voice Memos").setContentText(if (st == 1) "Recording" else "Paused")
            .setOngoing(true).setCategory(Notification.CATEGORY_SERVICE).setUsesChronometer(st == 1).setShowWhen(st == 1).setWhen(System.currentTimeMillis() - ms())
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MemosActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), 0))
            .addAction(if (st == 1) act("Pause", PAUSE) else act("Resume", RESUME)).addAction(act("Stop", STOP)).build()
    }
    private fun refresh() = getSystemService(NotificationManager::class.java).notify(1, notif())

    private fun begin() {
        if (st != 0) return
        out = File(Memos.dir(this), ".rec.part"); out.delete(); st = 2
        startForeground(1, notif(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        try {
            am = getSystemService(AudioManager::class.java)
            focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setOnAudioFocusChangeListener(fl).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()).build(); am.requestAudioFocus(focus!!)
            rec = MediaRecorder().apply { setAudioSource(MediaRecorder.AudioSource.MIC); setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(1); setAudioSamplingRate(44100); setAudioEncodingBitRate(128000); setOutputFile(out.path); prepare(); start() }
        } catch (e: Exception) { android.util.Log.e("Memos", "start", e); cleanup(); return }
        wl = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "memos:rec").apply { acquire(6 * 3600_000L) }
        getSystemService(TelephonyManager::class.java).listen(phone, PhoneStateListener.LISTEN_CALL_STATE)
        inst = this; acc = 0; since = SystemClock.elapsedRealtime(); startedAt = System.currentTimeMillis(); st = 1; refresh()
    }
    fun pause() { if (st != 1) return; acc = ms(); st = 2; try { rec?.pause() } catch (_: Exception) {}; refresh() }
    fun resume() { if (st != 2) return; since = SystemClock.elapsedRealtime(); st = 1; try { rec?.resume() } catch (_: Exception) {}; refresh() }

    /** Stops and saves; returns the saved memo's file or null if there was nothing. */
    fun finish(): File? {
        if (st == 0) return null; val d = ms(); var saved: File? = null
        try { rec?.stop(); val f = File(Memos.dir(this), SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(startedAt)) + ".m4a")
            if (out.renameTo(f)) { Memos.add(this, f, Memos.nextTitle(this), d, startedAt); saved = f } } catch (e: Exception) { android.util.Log.e("Memos", "stop", e) }
        cleanup(); return saved
    }
    private fun cleanup() {
        try { rec?.release() } catch (_: Exception) {}; rec = null; out.delete(); st = 0; inst = null
        try { getSystemService(TelephonyManager::class.java).listen(phone, PhoneStateListener.LISTEN_NONE) } catch (_: Exception) {}
        focus?.let { am.abandonAudioFocusRequest(it) }; focus = null; wl?.let { if (it.isHeld) it.release() }; wl = null
        stopForeground(true); stopSelf()
    }
    override fun onDestroy() { if (st != 0) finish(); super.onDestroy() }
}
