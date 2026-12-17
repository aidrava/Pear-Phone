package xyz.pearos.phone

import android.content.Context
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.geocoding.PhoneNumberOfflineGeocoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

enum class Kind(val text: String) { SPAM("Suspected Spam"), SALES("Telemarketer"), SERVICE("Bank or Service Call") }

/**
 * Caller ID and spam protection, all on the phone. Sources: the user's reports, the network's own spam label
 * (arrives as the caller's name), and India's number series: 140 = telemarketing, 160 = banks, insurers and government.
 */
object Spam {
    private val bad = Regex("\\b(spam|scam|fraud|telemarket\\w*)\\b", RegexOption.IGNORE_CASE)
    private val places = ConcurrentHashMap<String, String>()
    /** The silenced call: rings without sound and without the full-screen page. */
    @Volatile var quiet: String? = null

    private fun set(c: Context, k: String) = Prefs.sp(c).getStringSet(k, emptySet())!!
    private fun put(c: Context, k: String, v: Set<String>) = Prefs.sp(c).edit().putStringSet(k, v).apply()
    private fun key(n: String) = n.filter(Char::isDigit).let { if (it.length > 10) it.takeLast(10) else it }
    private fun region(c: Context) = c.getSystemService(TelephonyManager::class.java).simCountryIso.ifEmpty { "in" }.uppercase()

    /** The ten national digits of an Indian number, or null. */
    private fun indian(c: Context, n: String): String? {
        val d = n.filter(Char::isDigit)
        return when {
            n.startsWith("+") -> if (d.startsWith("91")) d.drop(2) else null
            region(c) != "IN" -> null
            d.length == 12 && d.startsWith("91") -> d.drop(2)
            else -> d.trimStart('0')
        }?.takeIf { it.length == 10 }
    }

    /** [label]: the name sent by the network, if any. */
    fun kind(c: Context, n: String, label: String? = null): Kind? {
        val k = key(n); if (k.length < 3 || k in set(c, "spamNo")) return null
        if (k in set(c, "spamYes") || k in set(c, "spamNet") || label != null && bad.containsMatchIn(label)) return Kind.SPAM
        val i = indian(c, n) ?: return null
        return if (i.startsWith("140")) Kind.SALES else if (i.startsWith("160")) Kind.SERVICE else null
    }
    fun learn(c: Context, n: String, label: String?) {
        val k = key(n)
        if (label != null && k.length >= 3 && k !in set(c, "spamNet") && bad.containsMatchIn(label)) { put(c, "spamNet", set(c, "spamNet") + k); Log.i("PearSpam", "network label remembered") }
    }
    fun report(c: Context, n: String, spam: Boolean) {
        val k = key(n)
        put(c, "spamYes", if (spam) set(c, "spamYes") + k else set(c, "spamYes") - k)
        put(c, "spamNo", if (spam) set(c, "spamNo") - k else set(c, "spamNo") + k)
    }

    /** Country, or the area of a landline; empty when there is nothing useful to say. First use loads tables: not on the main thread. */
    fun place(c: Context, n: String): String = places.getOrPut(n) {
        try {
            val r = region(c); val p = PhoneNumberUtil.getInstance().parse(n, r)
            PhoneNumberOfflineGeocoder.getInstance().getDescriptionForNumber(p, Locale.ENGLISH, r)
        } catch (_: Throwable) { "" }
    }
    fun placeNow(n: String) = places[n].orEmpty()

    private val names = ConcurrentHashMap<String, String>()
    /** Names from the phone's contact directories. Samsung's caller ID service (Hiya) is one once its owner switches it on; it looks numbers up online. */
    fun look(c: Context, n: String) {
        if (n.length < 7 || names.containsKey(n)) return
        var name = ""
        try {
            val ids = c.contentResolver.query(ContactsContract.Directory.CONTENT_URI, arrayOf("_id"), null, null, null)?.use { q -> List(q.count) { q.moveToPosition(it); q.getLong(0) } }.orEmpty().filter { it > 1 }
            if (ids.isEmpty()) return
            for (id in ids) {
                name = c.contentResolver.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(n)).buildUpon().appendQueryParameter(ContactsContract.DIRECTORY_PARAM_KEY, "$id").build(),
                    arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }.orEmpty()
                if (name.isNotEmpty()) break
            }
            Log.i("PearSpam", "directories=${ids.size} found=${name.isNotEmpty()}")
        } catch (t: Throwable) { Log.w("PearSpam", "directory", t); return }
        names[n] = name; learn(c, n, name)
    }
    fun nameNow(n: String) = names[n]?.takeIf { it.isNotEmpty() }

    const val WARN = 0; const val SILENCE = 1; const val BLOCK = 2
    val actions = listOf("Show Warning", "Silence", "Block")
    fun action(c: Context, k: Kind?) = when (k) { Kind.SPAM -> Prefs.sp(c).getInt("onSpam", WARN); Kind.SALES -> Prefs.sp(c).getInt("onSales", WARN); else -> WARN }
    fun strangers(c: Context) = Prefs.sp(c).getBoolean("onlyKnown", false)

    private fun dialled(c: Context, where: String, args: Array<String>): List<String> =
        c.contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER), "type=${CallLog.Calls.OUTGOING_TYPE} AND $where", args, null)
            ?.use { q -> List(q.count) { q.moveToPosition(it); q.getString(0).orEmpty() } }.orEmpty()

    /** What to do with an incoming call. Contacts always ring, and so does everyone for a day after an emergency call. */
    fun decide(c: Context, n: String): Int {
        val k = kind(c, n); val a = action(c, k); val quietUnknown = strangers(c) && k != Kind.SERVICE
        if (a == WARN && !quietUnknown) return WARN
        if (n.isNotEmpty() && nameFor(c, n) != null) return WARN
        if (dialled(c, "date>?", arrayOf("${System.currentTimeMillis() - 86_400_000}")).any { PhoneNumberUtils.isEmergencyNumber(it) || c.isEmergency(it) }) return WARN
        if (a != WARN) return a
        val d = key(n)
        return if (d.length > 6 && dialled(c, "number LIKE ?", arrayOf("%$d")).isNotEmpty()) WARN else SILENCE
    }
}

/** Android asks the default phone app before an incoming call rings. Any trouble: the call rings as usual. */
class Screening : CallScreeningService() {
    override fun onScreenCall(d: Call.Details) {
        if (d.callDirection != Call.Details.DIRECTION_INCOMING) return respondToCall(d, CallResponse.Builder().build())
        io.execute {
            val n = d.handle?.schemeSpecificPart.orEmpty()
            val a = try { Spam.learn(this, n, d.callerDisplayName); Spam.decide(this, n) } catch (t: Throwable) { Log.e("PearSpam", "screening", t); Spam.WARN }
            Spam.quiet = if (a == Spam.SILENCE) n else null
            Log.i("PearSpam", "screened: ${Spam.actions[a]}")
            try {
                respondToCall(d, CallResponse.Builder().apply {
                    if (a == Spam.BLOCK) { setDisallowCall(true); setRejectCall(true); setSkipNotification(true) }
                    if (a == Spam.SILENCE) setSilenceCall(true)
                }.build())
            } catch (t: Throwable) { Log.e("PearSpam", "answer", t) }
            if (n.isNotEmpty()) { Spam.place(this, n); Calls.h.post { Calls.changed() } }
        }
    }
}

class SpamPage(a: MainActivity) : ListPage(a, "Caller ID & Spam", "Recents", true) {
    private val body = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
    init { head.addView(body); lv.adapter = ArrayAdapter<String>(a, 0) }
    private fun note(s: String) = a.label(s, 13f, t.sec).apply { setPadding(a.dp(32), a.dp(8), a.dp(32), 0) }
    private fun choose(title: String, key: String): View = cell(title, Spam.actions[Prefs.sp(a).getInt(key, 0)], t.label) {
        a.sheet(title, Spam.actions.mapIndexed { i, s -> Opt(s, i == Spam.BLOCK) { Prefs.sp(a).edit().putInt(key, i).apply(); data() } })
    }
    override fun data() {
        body.removeAllViews()
        body.addView(card(choose("Suspected Spam", "onSpam"), choose("Telemarketers", "onSales")))
        body.addView(note("Spam: numbers you report, and calls your network marks as spam. Telemarketers: numbers that start with 140. Silenced calls don't ring but stay in Recents and can go to voicemail. Contacts always ring."))
        val sw = IosSwitch(a, t).apply { set(Spam.strangers(a), false); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        body.addView(card(cell("Silence Unknown Callers", null, t.label) { val v = !sw.on; sw.set(v, true); Prefs.sp(a).edit().putBoolean("onlyKnown", v).apply() }.apply { gravity = Gravity.CENTER_VERTICAL; addView(sw) }))
        body.addView(note("Only contacts, numbers you have called, and bank or government numbers that start with 160 will ring. Be careful with deliveries and other calls you expect."))
        if (!a.isDialer()) body.addView(card(cell("Set as default phone app") { a.askRole() }))
    }
}
