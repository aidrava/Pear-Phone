package xyz.pearos.phone

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract.CommonDataKinds
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.PhoneLookup
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.text.format.DateFormat
import android.util.Log
import java.text.Normalizer
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class Phone(val number: String, val label: String, val primary: Boolean) { val digits = PhoneNumberUtils.normalizeNumber(number) }
class Person(val id: Long, val lookup: String, val name: String, val thumb: String?, val photo: String?, val starred: Boolean) {
    val phones = ArrayList<Phone>()
    val uri: Uri get() = Contacts.getLookupUri(id, lookup)
    val plain by lazy { Normalizer.normalize(name, Normalizer.Form.NFD).filter { it.isLetterOrDigit() || it == ' ' }.lowercase() }
    /** keypad digits of the name, from each word start */
    val t9 by lazy { PhoneNumberUtils.convertKeypadLettersToDigits(plain).split(' ').filter { it.isNotEmpty() }.let { w -> w.indices.map { w.drop(it).joinToString("") } } }
    val section: String get() = plain.trim().take(1).uppercase().let { if (it.isNotEmpty() && it[0].isLetter()) it else "#" }
}

fun Context.has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
val io = Executors.newSingleThreadExecutor()!!

fun Context.fmt(n: String): String {
    if (n.any { it in "*#,;" }) return n
    val tm = getSystemService(TelephonyManager::class.java)
    val iso = listOf(tm?.networkCountryIso, tm?.simCountryIso, Locale.getDefault().country).firstOrNull { !it.isNullOrEmpty() }.orEmpty().uppercase()
    return PhoneNumberUtils.formatNumber(n, iso) ?: n
}

object People {
    @Volatile var all = listOf<Person>(); private set
    @Volatile var loaded = false; private set
    @Volatile private var idx = mapOf<String, List<Pair<Person, Phone>>>()
    private fun key(n: String) = PhoneNumberUtils.normalizeNumber(n).takeLast(7)

    /** Runs on [io]. Returns an error text, or null. Keeps the old list on failure. */
    fun load(c: Context): String? {
        if (!c.has(Manifest.permission.READ_CONTACTS)) return "perm"
        return try {
            val m = LinkedHashMap<Long, Person>()
            c.contentResolver.query(Contacts.CONTENT_URI, arrayOf(Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY, Contacts.PHOTO_THUMBNAIL_URI, Contacts.PHOTO_URI, Contacts.STARRED), null, null, Contacts.SORT_KEY_PRIMARY)!!.use {
                while (it.moveToNext()) m[it.getLong(0)] = Person(it.getLong(0), it.getString(1) ?: "", it.getString(2) ?: "No Name", it.getString(3), it.getString(4), it.getInt(5) == 1)
            }
            val P = CommonDataKinds.Phone.CONTENT_URI
            c.contentResolver.query(P, arrayOf(CommonDataKinds.Phone.CONTACT_ID, CommonDataKinds.Phone.NUMBER, CommonDataKinds.Phone.TYPE, CommonDataKinds.Phone.LABEL, CommonDataKinds.Phone.IS_SUPER_PRIMARY), null, null, null)!!.use {
                while (it.moveToNext()) { val p = m[it.getLong(0)] ?: continue; val n = it.getString(1) ?: continue
                    val ph = Phone(n, CommonDataKinds.Phone.getTypeLabel(c.resources, it.getInt(2), it.getString(3)).toString().lowercase(), it.getInt(4) == 1)
                    if (p.phones.none { o -> o.digits == ph.digits && ph.digits.isNotEmpty() }) p.phones.add(ph) }
            }
            idx = m.values.flatMap { p -> p.phones.map { p to it } }.filter { it.second.digits.isNotEmpty() }.groupBy { key(it.second.number) }
            all = m.values.toList(); loaded = true; null
        } catch (t: Throwable) { Log.e("PearPhone", "contacts", t); "Could not load contacts: ${t.message}" }
    }
    fun find(n: String): Pair<Person, Phone>? = if (n.isEmpty()) null else idx[key(n)]?.firstOrNull { @Suppress("DEPRECATION") PhoneNumberUtils.compare(it.second.number, n) }
    fun byId(id: Long) = all.firstOrNull { it.id == id }
    /** Keypad matches, best first. */
    fun match(d: String): List<Pair<Person, Phone>> {
        val q = d.filter { it.isDigit() || it == '+' }; if (q.length < 2) return emptyList()
        val t9 = d.all { it.isDigit() }; val a = ArrayList<Pair<Person, Phone>>(); val b = ArrayList<Pair<Person, Phone>>(); val c = ArrayList<Pair<Person, Phone>>()
        for (p in all) { if (p.phones.isEmpty()) continue
            val num = p.phones.firstOrNull { it.digits.startsWith(q) }
            if (num != null) a.add(p to num)
            else if (t9 && p.t9.any { it.startsWith(q) }) b.add(p to (p.phones.firstOrNull { it.primary } ?: p.phones[0]))
            else p.phones.firstOrNull { it.digits.contains(q) }?.let { c.add(p to it) }
            if (a.size > 30) break }
        return listOfNotNull(find(d)) .plus(a).plus(b).plus(c).distinctBy { it.first.id }.take(30)
    }
}

/** Single caller lookup for the call screens; works before [People] is loaded. */
object Who {
    class Info(val name: String?, val label: String?, val photo: String?, val uri: Uri?)
    private val cache = HashMap<String, Info>(); private val busy = HashSet<String>()
    fun get(c: Context, n: String): Info? {
        if (n.isEmpty()) return null
        cache[n]?.let { return it }
        if (busy.add(n)) { val app = c.applicationContext
            Thread {
                var i = Info(null, null, null, null)
                try { app.contentResolver.query(Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(n)), arrayOf(PhoneLookup.DISPLAY_NAME, PhoneLookup.TYPE, PhoneLookup.LABEL, PhoneLookup.PHOTO_URI, PhoneLookup.CONTACT_ID, PhoneLookup.LOOKUP_KEY), null, null, null)?.use {
                    if (it.moveToFirst()) i = Info(it.getString(0), CommonDataKinds.Phone.getTypeLabel(app.resources, it.getInt(1), it.getString(2)).toString().lowercase(), it.getString(3), Contacts.getLookupUri(it.getLong(4), it.getString(5))) } } catch (_: Throwable) {}
                Calls.h.post { busy.remove(n); cache[n] = i; Calls.changed() }
                if (i.name == null) { Spam.look(app, n); Calls.h.post { Calls.changed() } }
            }.start() }
        return null
    }
    fun clear() = cache.clear()
}

class RecItem(val id: Long, val type: Int, val date: Long, val dur: Long)
class Rec(val number: String, val cached: String?, val missed: Boolean) { val items = ArrayList<RecItem>() }

object History {
    fun load(c: Context): List<Rec> {
        val out = ArrayList<Rec>()
        c.contentResolver.query(CallLog.Calls.CONTENT_URI.buildUpon().appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, "1000").build(),
            arrayOf(CallLog.Calls._ID, CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION), null, null, CallLog.Calls.DATE + " DESC")!!.use {
            while (it.moveToNext()) {
                val n = it.getString(1).orEmpty().let { s -> if (s.startsWith("-")) "" else s }; val miss = it.getInt(3) == CallLog.Calls.MISSED_TYPE
                val l = out.lastOrNull()
                @Suppress("DEPRECATION") val same = l != null && l.missed == miss && (l.number == n || (n.length > 6 && l.number.length > 6 && PhoneNumberUtils.compare(l.number, n)))
                val g = if (same) l!! else Rec(n, it.getString(2), miss).also { r -> out.add(r) }
                g.items.add(RecItem(it.getLong(0), it.getInt(3), it.getLong(4), it.getLong(5)))
            }
        }
        return out
    }
    fun kind(t: Int) = when (t) { CallLog.Calls.MISSED_TYPE -> "Missed Call"; CallLog.Calls.OUTGOING_TYPE -> "Outgoing Call"; CallLog.Calls.REJECTED_TYPE -> "Declined Call"; CallLog.Calls.BLOCKED_TYPE -> "Blocked Call"; CallLog.Calls.VOICEMAIL_TYPE -> "Voicemail"; else -> "Incoming Call" }
}

fun Context.whenText(t: Long): String {
    val now = Calendar.getInstance(); val d = Calendar.getInstance().apply { timeInMillis = t }
    fun day(c: Calendar) = (c.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
    val days = Math.round((day(now) - day(d)) / 86_400_000.0)
    return when { days <= 0L -> DateFormat.getTimeFormat(this).format(Date(t)); days == 1L -> "Yesterday"; days < 7 -> DateFormat.format("EEEE", t).toString(); else -> DateFormat.getDateFormat(this).format(Date(t)) }
}
fun mmss(s: Long) = if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
