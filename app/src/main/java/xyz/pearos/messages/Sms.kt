package xyz.pearos.messages

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.app.RemoteInput
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Telephony.Mms
import android.provider.Telephony.Sms
import android.telephony.SmsManager
import android.telephony.SmsMessage
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Base64
import android.util.Log
import com.google.android.mms.pdu_alt.*
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

class App : Application() {
    override fun onCreate() { super.onCreate(); Notif.channel(this); thread { Unsaved.retry(this) } }
}

const val MUTABLE = PendingIntent.FLAG_UPDATE_CURRENT or 0x02000000 // FLAG_MUTABLE
fun mutable() = if (Build.VERSION.SDK_INT >= 31) MUTABLE else PendingIntent.FLAG_UPDATE_CURRENT
fun statusPi(c: Context, action: String, data: Uri, f: Intent.() -> Unit = {}): PendingIntent =
    PendingIntent.getBroadcast(c, 0, Intent(action, data, c, StatusReceiver::class.java).apply(f), mutable())

/** Runs off the main thread while keeping the broadcast alive. */
private fun BroadcastReceiver.async(f: () -> Unit) {
    val r = goAsync()
    thread { try { f() } catch (e: Throwable) { Log.e(TAG, "receiver", e) } finally { r.finish() } }
}
private fun subOf(i: Intent) = i.getIntExtra("subscription", i.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, SubscriptionManager.getDefaultSmsSubscriptionId()))

/** Incoming messages the provider refused (e.g. storage full) are kept here and retried. */
object Unsaved {
    private fun dir(c: Context) = File(c.filesDir, "unsaved").apply { mkdirs() }
    fun add(c: Context, o: JSONObject) { File(dir(c), "${System.nanoTime()}.json").writeText(o.toString()) }
    @Synchronized fun retry(c: Context) {
        if (!c.isDefault()) return
        for (f in dir(c).listFiles().orEmpty()) try {
            val o = JSONObject(f.readText())
            if (o.has("pdu")) MmsIn.push(c, Base64.decode(o.getString("pdu"), 0), o.getInt("sub"))
            else SmsIn.save(c, o)
            f.delete()
        } catch (e: Exception) { Log.e(TAG, "retry $f", e) }
    }
}

object SmsIn {
    /** Returns the thread id; throws if the provider did not store it. */
    fun save(c: Context, o: JSONObject): Long {
        val from = o.getString("from"); val t = Store.threadId(c, listOf(from))
        val v = ContentValues().apply {
            put(Sms.ADDRESS, from); put(Sms.BODY, o.getString("body")); put(Sms.DATE, o.getLong("date")); put(Sms.DATE_SENT, o.getLong("sent"))
            put(Sms.READ, 0); put(Sms.SEEN, 0); put(Sms.THREAD_ID, t); put(Sms.SUBSCRIPTION_ID, o.getInt("sub"))
            put(Sms.PROTOCOL, o.optInt("proto")); put(Sms.SERVICE_CENTER, o.optString("sc"))
        }
        c.contentResolver.insert(Sms.Inbox.CONTENT_URI, v) ?: error("insert returned null")
        return t
    }
}

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Sms.Intents.SMS_DELIVER_ACTION) return
        async {
            val p = Sms.Intents.getMessagesFromIntent(i)?.filterNotNull().orEmpty()
            if (p.isEmpty()) { Notif.alert(c, "Message could not be read", "An incoming message was damaged."); return@async }
            val m = p[0]; val from = m.displayOriginatingAddress?.ifBlank { null } ?: "Unknown"
            val body = p.joinToString("") { it.displayMessageBody.orEmpty() } // multipart
            val o = JSONObject().put("from", from).put("body", body).put("date", System.currentTimeMillis()).put("sent", m.timestampMillis)
                .put("sub", subOf(i)).put("proto", m.protocolIdentifier).put("sc", m.serviceCenterAddress.orEmpty())
            val t = try { SmsIn.save(c, o) } catch (e: Exception) {
                Log.e(TAG, "save sms", e); val kept = runCatching { Unsaved.add(c, o) }.isSuccess
                Notif.alert(c, "$from (not saved)", body + if (kept) "\n\nWill be saved when storage allows." else "\n\nStorage error: copy this text now.")
                return@async
            }
            Notif.update(c, t, true)
        }
    }
}

class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val d = i.getByteArrayExtra("data"); val sub = subOf(i)
        async {
            if (d == null) { Notif.alert(c, "Multimedia message", "It arrived empty and could not be read."); return@async }
            try { MmsIn.push(c, d, sub) } catch (e: Throwable) {
                Log.e(TAG, "mms push", e); runCatching { Unsaved.add(c, JSONObject().put("pdu", Base64.encodeToString(d, 0)).put("sub", sub)) }
                Notif.alert(c, "Multimedia message", "It could not be saved. Messages will try again.")
            }
        }
    }
}

/** MMS download through the system MmsService; parsing and storing by the android-smsmms library. */
object MmsIn {
    private val active = ConcurrentHashMap<Long, Long>()
    fun loading(id: Long) = active[id]?.let { System.currentTimeMillis() - it < 180_000 } == true
    private fun str(b: ByteArray?) = b?.let { String(it, Charsets.ISO_8859_1) }.orEmpty()
    private fun cfg(c: Context, sub: Int) = sm(c, sub).carrierConfigValues
    private fun changed(c: Context) = c.contentResolver.notifyChange(Uri.parse("content://mms-sms/"), null)
    private fun parse(c: Context, d: ByteArray, sub: Int) = PduParser(d, cfg(c, sub)?.getBoolean(SmsManager.MMS_CONFIG_SUPPORT_MMS_CONTENT_DISPOSITION, true) ?: true).parse()

    private fun stamp(c: Context, uri: Uri, date: Long, sub: Int) = c.contentResolver.update(ContentUris.withAppendedId(Mms.CONTENT_URI, ContentUris.parseId(uri)),
        ContentValues().apply { put(Mms.DATE, date); put(Mms.READ, 0); put(Mms.SEEN, 0); put(Mms.SUBSCRIPTION_ID, sub) }, null, null)

    fun push(c: Context, d: ByteArray, sub: Int) {
        val n = parse(c, d, sub) ?: error("bad pdu")
        if (n !is NotificationInd) { Log.i(TAG, "mms report type ${n.messageType}"); return } // reports for MMS we never send
        val known = c.contentResolver.query(Mms.CONTENT_URI, arrayOf("_id", "thread_id"), "m_type=130 AND ct_l=?", arrayOf(str(n.contentLocation)), null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
        val id = known ?: run {
            if (n.from == null) n.from = EncodedStringValue("Unknown")
            val u = PduPersister.getPduPersister(c).persist(n, Mms.Inbox.CONTENT_URI, true, true, null, sub)
            stamp(c, u, System.currentTimeMillis() / 1000, sub); ContentUris.parseId(u)
        }
        thread(c, id)?.let { Notif.update(c, it, known == null) }
        if (!c.getSystemService(TelephonyManager::class.java).createForSubscriptionId(sub).isNetworkRoaming) download(c, id)
    }
    private fun thread(c: Context, id: Long) = row(c, id)?.getAsLong("thread_id")
    private fun row(c: Context, id: Long): ContentValues? = c.contentResolver.query(ContentUris.withAppendedId(Mms.CONTENT_URI, id), arrayOf("thread_id", "ct_l", "tr_id", "sub_id", "date"), null, null, null)?.use {
        if (it.moveToFirst()) ContentValues().apply { android.database.DatabaseUtils.cursorRowToContentValues(it, this) } else null }
    private fun file(c: Context, n: String) = File(c.cacheDir, n) to Uri.parse("content://${c.packageName}.MmsFileProvider/$n")
    private fun name(id: Long) = "mms-$id.pdu"

    fun download(c: Context, id: Long) {
        val r = row(c, id) ?: return; val sub = r.getAsInteger("sub_id") ?: -1
        if (active.put(id, System.currentTimeMillis())?.let { System.currentTimeMillis() - it < 180_000 } == true) return
        try {
            var loc = r.getAsString("ct_l") ?: error("no location")
            if (cfg(c, sub)?.getBoolean(SmsManager.MMS_CONFIG_APPEND_TRANSACTION_ID) == true && loc.endsWith("=")) loc += r.getAsString("tr_id").orEmpty()
            sm(c, sub).downloadMultimediaMessage(c, loc, file(c, name(id)).second, null, statusPi(c, "MMS", ContentUris.withAppendedId(Mms.CONTENT_URI, id)))
        } catch (e: Exception) { failed(c, id, e) }
        changed(c)
    }
    private fun failed(c: Context, id: Long, e: Exception) {
        Log.e(TAG, "mms $id", e); active.remove(id); changed(c)
        val t = thread(c, id) ?: return
        if (Vis.thread == t) ui { android.widget.Toast.makeText(c, "Multimedia message not downloaded. Tap it to try again.", android.widget.Toast.LENGTH_LONG).show() }
        else Notif.update(c, t, false)
    }
    /** The notification row is removed only after the full message is stored. */
    fun done(c: Context, id: Long, code: Int) {
        val f = file(c, name(id)).first
        try {
            val r = row(c, id) ?: return; val sub = r.getAsInteger("sub_id") ?: -1
            if (code != Activity.RESULT_OK) error("download result $code")
            val m = parse(c, f.readBytes(), sub) as? RetrieveConf ?: error("bad retrieve.conf")
            if (m.retrieveStatus != 0 && m.retrieveStatus != 0x80) error("MMSC status ${m.retrieveStatus} ${m.retrieveText?.string}")
            if (m.from == null) m.from = EncodedStringValue("Unknown")
            val u = PduPersister.getPduPersister(c).persist(m, Mms.Inbox.CONTENT_URI, true, true, null, sub)
            stamp(c, u, r.getAsLong("date"), sub)
            c.contentResolver.delete(ContentUris.withAppendedId(Mms.CONTENT_URI, id), null, null)
            active.remove(id); changed(c)
            m.transactionId?.let { tr -> runCatching { // tells the MMSC not to deliver it again
                val (af, au) = file(c, "ack-$id.pdu"); af.writeBytes(PduComposer(c, AcknowledgeInd(PduHeaders.CURRENT_MMS_VERSION, tr)).make())
                sm(c, sub).sendMultimediaMessage(c, au, null, null, statusPi(c, "ACK", Uri.parse("pear:$id")))
            }.onFailure { Log.w(TAG, "ack", it) } }
            val old = r.getAsLong("thread_id"); val t = thread(c, ContentUris.parseId(u))
            if (old != t) Notif.update(c, old, false) // group message moved to its own thread
            if (t != null) Notif.update(c, t, old != t)
        } catch (e: Exception) { failed(c, id, e) } finally { f.delete() }
    }
}

@Suppress("DEPRECATION")
fun sm(c: Context, sub: Int): SmsManager = if (sub >= 0) SmsManager.getSmsManagerForSubscriptionId(sub) else SmsManager.getDefault()

object Out {
    /** Stores the message in the outbox, then sends. Returns an error text or null. */
    fun send(c: Context, addr: String, body: String, sub: Int, thread: Long = Store.threadId(c, listOf(addr))): String? {
        if (!c.isDefault()) return "Messages is not the default SMS app."
        val uri = try {
            c.contentResolver.insert(Sms.CONTENT_URI, ContentValues().apply {
                put(Sms.ADDRESS, addr); put(Sms.BODY, body); put(Sms.DATE, System.currentTimeMillis()); put(Sms.READ, 1); put(Sms.SEEN, 1)
                put(Sms.TYPE, Sms.MESSAGE_TYPE_OUTBOX); put(Sms.STATUS, Sms.STATUS_PENDING); put(Sms.THREAD_ID, thread); put(Sms.SUBSCRIPTION_ID, sub)
            })
        } catch (e: Exception) { Log.e(TAG, "outbox", e); null } ?: return "The message could not be saved, so it was not sent."
        try {
            val s = sm(c, sub); val parts = s.divideMessage(body); val n = parts.size
            s.sendMultipartTextMessage(addr, null, parts,
                ArrayList(List(n) { statusPi(c, "SENT", uri.buildUpon().fragment("$it").build()) { putExtra("last", it == n - 1) } }),
                ArrayList(List(n) { if (it == n - 1) statusPi(c, "DELIVERED", uri) else null }))
        } catch (e: Exception) { Log.e(TAG, "send", e); fail(c, uri, -1) }
        return null
    }
    private fun set(c: Context, u: Uri, where: String?, vararg v: Pair<String, Int>) =
        c.contentResolver.update(u, ContentValues().apply { v.forEach { put(it.first, it.second) } }, where, null)
    private fun fail(c: Context, uri: Uri, code: Int) {
        set(c, uri, null, Sms.TYPE to Sms.MESSAGE_TYPE_FAILED, Sms.ERROR_CODE to code)
        c.contentResolver.query(uri, arrayOf(Sms.THREAD_ID, Sms.ADDRESS), null, null, null)?.use {
            if (it.moveToFirst() && Vis.thread != it.getLong(0)) Notif.alert(c, "Message Not Delivered", "To ${Store.contact(c, it.getString(1)).name}. Open to try again.", it.getLong(0))
        }
    }
    fun sent(c: Context, i: Intent, code: Int) {
        val uri = i.data!!.buildUpon().fragment(null).build()
        if (code != Activity.RESULT_OK) fail(c, uri, code)
        else if (i.getBooleanExtra("last", true)) set(c, uri, "type!=${Sms.MESSAGE_TYPE_FAILED}", Sms.TYPE to Sms.MESSAGE_TYPE_SENT) // a failed part wins
    }
    fun delivered(c: Context, i: Intent) {
        val st = SmsMessage.createFromPdu(i.getByteArrayExtra("pdu") ?: return, i.getStringExtra("format"))?.status ?: return
        val s = if (i.getStringExtra("format") == "3gpp2") when ((st shr 24) and 3) { 0 -> 0; 2 -> 32; else -> 64 } else st
        set(c, i.data!!, null, Sms.STATUS to if (s < 32) Sms.STATUS_COMPLETE else if (s < 64) Sms.STATUS_PENDING else Sms.STATUS_FAILED)
    }
}

class StatusReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val code = resultCode
        async {
            val id = i.getLongExtra("thread", -1)
            when (i.action) {
                "SENT" -> Out.sent(c, i, code)
                "DELIVERED" -> Out.delivered(c, i)
                "MMS" -> MmsIn.done(c, ContentUris.parseId(i.data!!), code)
                "ACK" -> File(c.cacheDir, "ack-${i.data!!.schemeSpecificPart}.pdu").delete()
                "READ" -> { Store.markRead(c, id); Notif.cancel(c, id) }
                "REPLY" -> {
                    val t = RemoteInput.getResultsFromIntent(i)?.getCharSequence("text")?.toString()?.trim()
                    if (t.isNullOrEmpty()) { Notif.update(c, id, false); return@async }
                    val err = Out.send(c, Store.threadAddrs(c, id).first(), t, i.getIntExtra("sub", -1), id)
                    if (err != null) { Store.setDraft(c, id, t); Notif.alert(c, "Reply not sent", "$err It was kept as a draft.", id) }
                    else { Notif.update(c, id, false, t); Store.markRead(c, id) }
                }
            }
        }
    }
}

/** "Reply with message" from the phone app when declining a call. */
class RespondService : Service() {
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val to = i?.data?.let(::recipients).orEmpty(); val text = i?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        thread {
            try {
                if (text.isNotBlank()) for (a in to) Out.send(this, a, text, Store.pickSim(this, i?.let(::subOf)))?.let { Notif.alert(this, "Message not sent", it) }
            } catch (e: Exception) { Log.e(TAG, "respond", e); Notif.alert(this, "Message not sent", text) }
            stopSelf(id)
        }
        return START_REDELIVER_INTENT
    }
}

/** smsto:123,456?body=x -> [123, 456] */
fun recipients(u: Uri) = Uri.decode(u.encodedSchemeSpecificPart.orEmpty().substringBefore('?')).split(',', ';').map { it.trim().trimStart('/') }.filter { it.isNotEmpty() }
