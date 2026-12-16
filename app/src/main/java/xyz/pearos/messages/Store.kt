package xyz.pearos.messages

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.PhoneLookup
import android.provider.Telephony.Mms
import android.provider.Telephony.Sms
import android.provider.Telephony.Threads
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

const val TAG = "PMSG"
private val dbPool = Executors.newSingleThreadExecutor()
private val main = Handler(Looper.getMainLooper())
fun ui(f: () -> Unit) { main.post(f) }
fun bg(f: () -> Unit) { dbPool.execute { try { f() } catch (e: Throwable) { Log.e(TAG, "bg", e) } } }

class Contact(val addr: String, val name: String, val photo: Bitmap?, val known: Boolean)
data class Conv(val id: Long, val addrs: List<String>, val snippet: String, val date: Long, val unread: Boolean, val draft: Boolean = false)
enum class S { RECEIVED, SENDING, SENT, DELIVERED, FAILED, MMS_WAITING, MMS_LOADING }
data class Part(val uri: Uri, val type: String, val name: String?)
data class Msg(val id: Long, val mms: Boolean, val body: String, val date: Long, val state: S, val sub: Int,
               val from: String? = null, val parts: List<Part> = emptyList(), val expiry: Long = 0, val size: Long = 0) {
    val out get() = state in S.SENDING..S.FAILED
    val key get() = if (mms) -id else id
    val uri: Uri get() = ContentUris.withAppendedId(if (mms) Mms.CONTENT_URI else Sms.CONTENT_URI, id)
}

fun Context.isDefault() = Sms.getDefaultSmsPackage(this) == packageName
fun Context.granted(p: String) = checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED
fun canReply(addr: String) = addr.contains('@') || addr.any { it.isDigit() } && addr.none { it.isLetter() }

/** Reads and writes the system Telephony provider. Call off the main thread. */
object Store {
    private val CONVS: Uri = Uri.parse("content://mms-sms/conversations")
    private val contacts = ConcurrentHashMap<String, Contact>()
    private val canonical = ConcurrentHashMap<Long, String>()

    private fun <T> Cursor?.rows(f: (Cursor) -> T): List<T> = this?.use { c -> ArrayList<T>(c.count).apply { while (c.moveToNext()) add(f(c)) } } ?: emptyList()

    // ---- contacts ----
    fun clearContacts() = contacts.clear()
    fun cached(addr: String) = contacts[addr] ?: Contact(addr, pretty(addr), null, false)
    private fun pretty(a: String) = if (canReply(a) && !a.contains('@')) PhoneNumberUtils.formatNumber(a, java.util.Locale.getDefault().country) ?: a else a
    fun contact(c: Context, addr: String): Contact = contacts[addr] ?: run {
        if (!c.granted(android.Manifest.permission.READ_CONTACTS)) return cached(addr)
        var r: Contact? = null
        if (canReply(addr)) try {
            c.contentResolver.query(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(addr)), arrayOf(PhoneLookup.DISPLAY_NAME, PhoneLookup.PHOTO_THUMBNAIL_URI), null, null, null)?.use {
                if (it.moveToFirst()) r = Contact(addr, it.getString(0) ?: pretty(addr), it.getString(1)?.let { u -> bitmap(c, Uri.parse(u), 160) }, true)
            }
        } catch (e: Exception) { Log.w(TAG, "lookup", e) }
        (r ?: Contact(addr, pretty(addr), null, false)).also { contacts[addr] = it }
    }
    fun title(addrs: List<String>) = addrs.joinToString(", ") { cached(it).name }.ifEmpty { "Unknown" }

    /** name, number, type label */
    fun findContacts(c: Context, q: String): List<Triple<String, String, String>> = try {
        val u = if (q.isBlank()) Phone.CONTENT_URI else Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(q))
        c.contentResolver.query(u, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL), null, null, Phone.SORT_KEY_PRIMARY)
            .rows { Triple(it.getString(0) ?: it.getString(1).orEmpty(), it.getString(1).orEmpty(), Phone.getTypeLabel(c.resources, it.getInt(2), it.getString(3)).toString()) }
            .filter { it.second.isNotBlank() }.distinctBy { it.first + PhoneNumberUtils.normalizeNumber(it.second) }
    } catch (e: Exception) { Log.w(TAG, "contacts", e); emptyList() }

    fun bitmap(c: Context, u: Uri, max: Int): Bitmap? = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, u)) { d, i, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // the glass backdrop draws on a software canvas
            val m = maxOf(i.size.width, i.size.height); if (m > max) d.setTargetSize((i.size.width * max / m).coerceAtLeast(1), (i.size.height * max / m).coerceAtLeast(1))
        }
    } catch (e: Exception) { Log.w(TAG, "image $u: $e"); null }

    // ---- conversations ----
    private fun addr(c: Context, id: Long): String {
        canonical[id]?.let { return it }
        c.contentResolver.query(Uri.parse("content://mms-sms/canonical-addresses"), null, null, null, null).rows { canonical[it.getLong(it.getColumnIndexOrThrow("_id"))] = it.getString(it.getColumnIndexOrThrow("address")).orEmpty() }
        return canonical[id] ?: "Unknown"
    }
    private fun addrs(c: Context, ids: String?) = ids.orEmpty().split(' ').mapNotNull { it.toLongOrNull() }.map { addr(c, it) }.ifEmpty { listOf("Unknown") }

    fun conversations(c: Context): List<Conv> {
        val drafts = drafts(c).all
        return c.contentResolver.query(CONVS.buildUpon().appendQueryParameter("simple", "true").build(),
            arrayOf("_id", "date", "message_count", "recipient_ids", "snippet", "snippet_cs", "read"), null, null, "date DESC").rows {
            val id = it.getLong(0); val d = drafts[id.toString()] as? String
            val sn = it.getString(4).orEmpty().let { s -> if (it.getInt(5) != 0) utf(s) else s }
            if (it.getInt(2) == 0 && sn.isEmpty() && d == null) null
            else Conv(id, addrs(c, it.getString(3)), if (d != null) "Draft: $d" else sn.ifEmpty { "Multimedia message" }, it.getLong(1), it.getInt(6) == 0, d != null)
        }.filterNotNull()
    }
    /** MMS text columns hold UTF-8 bytes widened to chars. */
    private fun utf(s: String) = if (s.all { it.code < 256 }) String(s.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8) else s
    fun threadAddrs(c: Context, id: Long): List<String> = c.contentResolver.query(CONVS.buildUpon().appendQueryParameter("simple", "true").build(),
        arrayOf("recipient_ids"), "_id=?", arrayOf("$id"), null).rows { addrs(c, it.getString(0)) }.firstOrNull() ?: listOf("Unknown")
    fun threadId(c: Context, addrs: List<String>) = Threads.getOrCreateThreadId(c, addrs.toSet())
    /** thread id -> newest matching text */
    fun search(c: Context, q: String): Map<Long, String> = HashMap<Long, String>().apply {
        val like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        c.contentResolver.query(Sms.CONTENT_URI, arrayOf(Sms.THREAD_ID, Sms.BODY), "body LIKE ? ESCAPE '\\'", arrayOf(like), "date DESC LIMIT 300").rows { putIfAbsent(it.getLong(0), it.getString(1).orEmpty()) }
    }

    // ---- messages ----
    fun messages(c: Context, thread: Long, limit: Int): List<Msg> {
        val now = System.currentTimeMillis()
        val sms = c.contentResolver.query(Sms.CONTENT_URI, arrayOf("_id", "body", "date", "type", "status", "sub_id", "address"), "thread_id=? AND type!=3", arrayOf("$thread"), "date DESC LIMIT $limit").rows {
            val st = it.getInt(4); val date = it.getLong(2)
            Msg(it.getLong(0), false, it.getString(1).orEmpty(), date, when (it.getInt(3)) {
                Sms.MESSAGE_TYPE_INBOX -> S.RECEIVED
                Sms.MESSAGE_TYPE_FAILED -> S.FAILED
                // Still "sending" after 10 min (e.g. rebooted mid-send): offer retry.
                Sms.MESSAGE_TYPE_OUTBOX, Sms.MESSAGE_TYPE_QUEUED -> if (now - date > 600_000) S.FAILED else S.SENDING
                else -> if (st == Sms.STATUS_COMPLETE) S.DELIVERED else if (st >= Sms.STATUS_FAILED) S.FAILED else S.SENT
            }, it.getInt(5), it.getString(6))
        }
        val mms = c.contentResolver.query(Mms.CONTENT_URI, arrayOf("_id", "sub", "date", "msg_box", "m_type", "sub_id", "exp", "m_size"), "thread_id=? AND msg_box!=3 AND m_type IN (128,130,132)", arrayOf("$thread"), "date DESC LIMIT $limit").rows {
            val id = it.getLong(0); val subj = it.getString(1)?.let(::utf).orEmpty(); val date = it.getLong(2) * 1000
            if (it.getInt(4) == 130) Msg(id, true, subj, date, if (MmsIn.loading(id)) S.MMS_LOADING else S.MMS_WAITING, it.getInt(5), mmsFrom(c, id), expiry = it.getLong(6) * 1000, size = it.getLong(7))
            else {
                val txt = StringBuilder(subj); val parts = ArrayList<Part>()
                c.contentResolver.query(Uri.parse("content://mms/$id/part"), arrayOf("_id", "ct", "name", "cl", "text"), null, null, null).rows { p ->
                    val ct = p.getString(1).orEmpty()
                    if (ct == "text/plain") { if (txt.isNotEmpty()) txt.append('\n'); txt.append(p.getString(4).orEmpty()) }
                    else if (ct != "application/smil") parts += Part(Uri.parse("content://mms/part/${p.getLong(0)}"), ct, p.getString(2) ?: p.getString(3))
                }
                Msg(id, true, txt.toString(), date, when (it.getInt(3)) { 1 -> S.RECEIVED; 2 -> S.SENT; 5 -> S.FAILED; else -> S.SENDING }, it.getInt(5), mmsFrom(c, id), parts)
            }
        }
        return (sms + mms).sortedBy { it.date }.takeLast(limit)
    }
    private fun mmsFrom(c: Context, id: Long) = c.contentResolver.query(Uri.parse("content://mms/$id/addr"), arrayOf("address"), "type=137", null, null).rows { it.getString(0) }.firstOrNull()

    fun unread(c: Context, thread: Long) = messages(c, thread, 30).let { l ->
        val ids = (c.contentResolver.query(Sms.Inbox.CONTENT_URI, arrayOf("_id"), "thread_id=? AND read=0", arrayOf("$thread"), null).rows { it.getLong(0) } +
            c.contentResolver.query(Mms.Inbox.CONTENT_URI, arrayOf("_id"), "thread_id=? AND read=0", arrayOf("$thread"), null).rows { -it.getLong(0) }).toSet()
        l.filter { it.key in ids }.takeLast(8)
    }
    fun markRead(c: Context, thread: Long) {
        if (!c.isDefault()) return
        val v = ContentValues().apply { put("read", 1); put("seen", 1) }
        for (u in listOf(Sms.CONTENT_URI, Mms.CONTENT_URI)) c.contentResolver.update(u, v, "thread_id=? AND read=0", arrayOf("$thread"))
    }
    /** Both return false when nothing was deleted. */
    fun delete(c: Context, m: Msg) = c.isDefault() && c.contentResolver.delete(m.uri, null, null) > 0
    fun deleteThread(c: Context, id: Long): Boolean {
        if (!c.isDefault()) return false
        return (c.contentResolver.delete(ContentUris.withAppendedId(CONVS, id), null, null) > 0 || messages(c, id, 1).isEmpty())
            .also { if (it) { setDraft(c, id, ""); Notif.cancel(c, id) } }
    }

    // ---- drafts, SIMs ----
    fun drafts(c: Context) = c.getSharedPreferences("drafts", 0)
    fun setDraft(c: Context, thread: Long, t: String) = drafts(c).edit().apply { if (t.isBlank()) remove("$thread") else putString("$thread", t) }.apply()

    fun sims(c: Context): List<SubscriptionInfo> = try {
        c.getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList.orEmpty()
    } catch (e: SecurityException) { emptyList() }
    /** SIM to send with: the one last used in the thread, else the system SMS default, else the first. */
    fun pickSim(c: Context, last: Int?): Int {
        val ids = sims(c).map { it.subscriptionId }; val def = SubscriptionManager.getDefaultSmsSubscriptionId()
        return last?.takeIf { it in ids } ?: def.takeIf { it in ids } ?: ids.firstOrNull() ?: def
    }
}
