package xyz.pearos.phone

import android.app.*
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.IBinder
import android.util.Log
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

class RecorderService : Service() {
    companion object { @Volatile var stop = false; @Volatile var discard = false; const val MAX_MS = 60_000L }
    private val T = "PearVM"
    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("rec", "Voicemail recording", NotificationManager.IMPORTANCE_LOW))
        startForeground(2, Notification.Builder(this, "rec").setSmallIcon(R.drawable.ic_voicemail).setContentTitle("Recording voicemail").build())
        stop = false; discard = false
        val number = i?.getStringExtra("n") ?: ""
        Thread { try { record(number) } catch (t: Throwable) { Log.e(T, "record failed", t) } finally { Voicemail.recDone(); stopSelf() } }.start()
        return START_NOT_STICKY
    }

    private fun record(number: String) {
        val srcs = listOf("VOICE_RECOGNITION" to MediaRecorder.AudioSource.VOICE_RECOGNITION, "MIC" to MediaRecorder.AudioSource.MIC)
        val rate = 16000
        val buf = maxOf(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 8192)
        val id = System.currentTimeMillis().toString()
        val name = "$id.wav"; val file = File(Store.dir(this), name)
        val raf = RandomAccessFile(file, "rw"); raf.setLength(0); raf.write(ByteArray(44))
        var used = "none"; var peakAll = 0; var samples = 0L
        val t0 = System.currentTimeMillis()
        for ((idx, s) in srcs.withIndex()) {
            val last = idx == srcs.lastIndex
            val r = try { AudioRecord(s.second, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, buf) } catch (t: Throwable) { Log.w(T, "${s.first}: ctor ${t.message}"); continue }
            try {
                if (r.state != AudioRecord.STATE_INITIALIZED) { Log.w(T, "${s.first}: not initialised"); continue }
                r.startRecording()
                if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) { Log.w(T, "${s.first}: not recording"); continue }
                Log.i(T, "source ${s.first}: recording")
                raf.setLength(44); raf.seek(44); samples = 0; peakAll = 0
                val sb = ShortArray(buf / 2); val bb = ByteBuffer.allocate(sb.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                val st = System.currentTimeMillis(); var nextLog = st + 5000; var silent = false
                used = s.first
                while (!stop && System.currentTimeMillis() - t0 < MAX_MS) {
                    val n = r.read(sb, 0, sb.size); if (n <= 0) { if (n < 0) break; continue }
                    bb.clear(); for (k in 0 until n) { bb.putShort(sb[k]); val a = abs(sb[k].toInt()); if (a > peakAll) peakAll = a }
                    raf.write(bb.array(), 0, n * 2); samples += n
                    val now = System.currentTimeMillis()
                    if (!last && now - st >= 2000 && peakAll <= 2) { silent = true; break }
                    if (now >= nextLog) { Log.i(T, "${s.first}: peak=$peakAll t=${(now - t0) / 1000}s"); nextLog += 5000 }
                }
                if (silent) { Log.w(T, "${s.first}: silent 2s peak=$peakAll -> next"); continue }
                break
            } catch (t: Throwable) { Log.w(T, "${s.first}: ${t.message}") } finally { try { r.stop() } catch (_: Throwable) {}; r.release() }
        }
        val dur = (samples / rate).toInt()
        val verdict = if (used == "none") "NO_SOURCE" else if (peakAll <= 2) "SILENT" else "AUDIO"
        Log.i(T, "VERDICT $verdict source=$used peak=$peakAll dur=${dur}s file=$name")
        val bytes = samples * 2
        raf.seek(0); raf.write(ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt((36 + bytes).toInt()); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(rate); putInt(rate * 2); putShort(2); putShort(16); put("data".toByteArray()); putInt(bytes.toInt())
        }.array()); raf.close()
        if (discard || samples == 0L) { file.delete(); Log.i(T, "discarded") }
        else Store.add(this, Vm(id, number, t0, dur, true, name, "$used peak=$peakAll"))
    }
}
