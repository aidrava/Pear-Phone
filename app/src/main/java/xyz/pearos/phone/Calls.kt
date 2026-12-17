package xyz.pearos.phone

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.InCallService
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

fun Call.number(): String = details?.handle?.schemeSpecificPart ?: ""
fun Call.can(cap: Int) = details?.can(cap) == true
val Call.isConf get() = details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true || children.isNotEmpty()
/** Contact name, network name, number, or why there is none. */
fun Call.who(c: Context): String {
    if (isConf) return "Conference"
    val n = number(); val d = details
    if (n.isEmpty() || (d.handlePresentation != TelecomManager.PRESENTATION_ALLOWED && d.handlePresentation != 0))
        return if (d.handlePresentation == TelecomManager.PRESENTATION_RESTRICTED) "No Caller ID" else if (d.handlePresentation == TelecomManager.PRESENTATION_PAYPHONE) "Payphone" else n.ifEmpty { "Unknown" }
    if (n.length <= 6 && c.isEmergency(n)) return "Emergency Call"
    return Who.get(c, n)?.name ?: Spam.nameNow(n) ?: d.callerDisplayName?.takeIf { it.isNotEmpty() } ?: c.fmt(n)
}

fun Call.kind(c: Context): Kind? = if (isConf || number().isEmpty() || Who.get(c, number())?.name != null) null else Spam.kind(c, number(), details?.callerDisplayName)
val Call.hushed get() = state == Call.STATE_RINGING && Spam.quiet == number()

object Calls {
    val h = Handler(Looper.getMainLooper())
    val list = mutableListOf<Call>()
    var svc: InCallService? = null
    private val listeners = LinkedHashSet<() -> Unit>()
    /** Text waiting after a ';' in a dialled number. */
    var postDial: Pair<Call, String>? = null
    private var answerNext: Call? = null

    private fun live() = list.filter { it.parent == null && it.state != Call.STATE_DISCONNECTED }
    fun ringing() = list.firstOrNull { it.state == Call.STATE_RINGING }
    fun held() = live().firstOrNull { it.state == Call.STATE_HOLDING }
    /** The call in the foreground, not counting a ringing one. */
    fun current() = live().firstOrNull { it.state != Call.STATE_RINGING && it.state != Call.STATE_HOLDING } ?: held()
    fun primary(): Call? = ringing() ?: current() ?: list.firstOrNull()

    fun listen(f: () -> Unit) { listeners.add(f) }
    fun unlisten(f: () -> Unit) { listeners.remove(f) }
    fun changed() { (svc as? PearInCallService)?.render(); listeners.toList().forEach { it() } }

    fun answer(c: Call) {
        val vm = Voicemail.call
        // Never let the voicemail recorder run on into another conversation.
        if (vm != null && vm !== c) return endAndAnswer(c)
        doAnswer(c)
    }
    private fun doAnswer(c: Call) {
        try { Voicemail.takeOver(c) } catch (t: Throwable) { Log.e("PearVM", "takeOver", t) }
        c.answer(VideoProfile.STATE_AUDIO_ONLY); changed()
    }
    /** Hang up the foreground call, then answer [c]. */
    fun endAndAnswer(c: Call) {
        val cur = current()
        try { Voicemail.takeOver(c) } catch (t: Throwable) { Log.e("PearVM", "takeOver", t) } // stops its auto-answer timer
        if (cur == null || cur === c) return doAnswer(c)
        if (Voicemail.active) svc?.setAudioRoute(CallAudioState.ROUTE_WIRED_OR_EARPIECE)
        answerNext = c; cur.disconnect(); h.postDelayed({ next() }, 2500)
    }
    fun next() { val c = answerNext ?: return; answerNext = null; if (c.state == Call.STATE_RINGING) doAnswer(c) }
    fun end(c: Call) { if (c.state == Call.STATE_RINGING) c.reject(false, null) else c.disconnect() }
    fun onGone(c: Call) { if (answerNext === c) answerNext = null; if (postDial?.first === c) postDial = null
        if (answerNext != null && live().none { it.state == Call.STATE_ACTIVE || it.state == Call.STATE_DISCONNECTING }) next() }

    fun swap() {
        val a = current() ?: return
        if (a.can(Call.Details.CAPABILITY_SWAP_CONFERENCE)) a.swapConference() else held()?.takeIf { it !== a }?.unhold()
    }
    fun canMerge(): Boolean { val a = current() ?: return false; return a.conferenceableCalls.isNotEmpty() || a.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) }
    fun merge() { val a = current() ?: return; val o = a.conferenceableCalls.firstOrNull(); if (o != null) a.conference(o) else if (a.can(Call.Details.CAPABILITY_MERGE_CONFERENCE)) a.mergeConference() }
}

class PearInCallService : InCallService() {
    private val nm by lazy { getSystemService(NotificationManager::class.java) }
    private var prox: PowerManager.WakeLock? = null
    private var shown = ""
    private val cb = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            Calls.changed()
            try { Voicemail.onState(this@PearInCallService, call) } catch (t: Throwable) { Voicemail.fail(t) }
            if (state == Call.STATE_DISCONNECTED) { why(call); Calls.onGone(call); Calls.changed() }
        }
        override fun onDetailsChanged(call: Call, d: Call.Details) { Spam.learn(this@PearInCallService, call.number(), d.callerDisplayName); Calls.changed() }
        override fun onParentChanged(call: Call, p: Call?) = Calls.changed()
        override fun onChildrenChanged(call: Call, l: MutableList<Call>?) = Calls.changed()
        override fun onConferenceableCallsChanged(call: Call, l: MutableList<Call>?) = Calls.changed()
        override fun onPostDialWait(call: Call, rest: String) { Calls.postDial = call to rest; ui(); Calls.changed() }
    }
    private fun ui() { try { startActivity(Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (t: Throwable) { Log.e("PearPhone", "in-call screen", t) } }
    /** Says why a call failed (busy, no network, barred…). */
    private fun why(c: Call) {
        val d = c.details?.disconnectCause ?: return
        if (d.code !in setOf(DisconnectCause.ERROR, DisconnectCause.BUSY, DisconnectCause.RESTRICTED, DisconnectCause.CONNECTION_MANAGER_NOT_SUPPORTED)) return
        toast((d.description ?: d.label)?.toString()?.takeIf { it.isNotBlank() } ?: if (d.code == DisconnectCause.BUSY) "Line busy" else "Call failed")
    }

    override fun onCreate() {
        super.onCreate(); Calls.svc = this
        nm.createNotificationChannel(NotificationChannel("in", "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })
        nm.createNotificationChannel(NotificationChannel("on", "Ongoing calls", NotificationManager.IMPORTANCE_LOW))
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) prox = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "PearPhone:prox").apply { setReferenceCounted(false) }
    }
    override fun onDestroy() { Calls.list.clear(); Calls.postDial = null; Calls.changed(); Calls.svc = null; super.onDestroy() }

    override fun onCallAdded(call: Call) {
        Calls.list.add(call); call.registerCallback(cb); Calls.changed()
        // Ringing too: with the screen on, Android shows only a banner instead of the full-screen intent.
        Spam.learn(this, call.number(), call.details?.callerDisplayName)
        if (!call.hushed && call.state in setOf(Call.STATE_RINGING, Call.STATE_NEW, Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_SELECT_PHONE_ACCOUNT)) ui()
        try { Voicemail.onAdded(this, call) } catch (t: Throwable) { Voicemail.fail(t) }
    }
    override fun onCallRemoved(call: Call) {
        call.unregisterCallback(cb); Calls.list.remove(call)
        try { Voicemail.onRemoved(call) } catch (t: Throwable) { Voicemail.fail(t) }
        Calls.onGone(call); if (Calls.list.isEmpty()) { Who.clear(); Spam.quiet = null }
        Calls.changed()
    }
    override fun onCallAudioStateChanged(s: CallAudioState?) = Calls.changed()
    override fun onBringToForeground(showDialpad: Boolean) = ui()

    fun render() { try { proximity() } catch (t: Throwable) { Log.e("PearPhone", "proximity", t) }; try { notifyCall() } catch (t: Throwable) { Log.e("PearPhone", "notification", t) } }

    /** Screen off at the ear. Not while voicemail answers: it needs its screen on top. */
    private fun proximity() {
        val p = prox ?: return; val s = Calls.current()?.state
        val on = Calls.ringing() == null && !Voicemail.active && callAudioState?.route == CallAudioState.ROUTE_EARPIECE && (s == Call.STATE_ACTIVE || s == Call.STATE_DIALING)
        if (on && !p.isHeld) p.acquire() else if (!on && p.isHeld) p.release(if (Calls.list.isEmpty()) 0 else PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }

    private fun notifyCall() {
        val c = Calls.primary()?.takeIf { it.state != Call.STATE_DISCONNECTED }
        if (c == null) { nm.cancel(1); shown = ""; return }
        val ring = c.state == Call.STATE_RINGING; val who = c.who(this); val act = c.state == Call.STATE_ACTIVE
        val loud = ring && !c.hushed
        val text = when { ring -> (c.kind(this)?.text ?: "Incoming call") + if (loud) "" else "  ·  silenced"; Voicemail.active && Voicemail.call === c -> "Voicemail recording"; c.state == Call.STATE_HOLDING -> "On hold"; act -> "Call in progress"; else -> "Calling…" }
        val since = c.details?.connectTimeMillis ?: 0
        val key = "${System.identityHashCode(c)}|$who|$text|$since"; if (key == shown) return
        shown = key
        val ui = PendingIntent.getActivity(this, 0, Intent(this, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun act(a: String) = PendingIntent.getBroadcast(this, a.hashCode(), Intent(this, ActionReceiver::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, if (loud) "in" else "on").setSmallIcon(R.drawable.ic_phone).setColor(GREEN).setContentTitle(who)
            .setContentText(text).setCategory(Notification.CATEGORY_CALL).setOngoing(true).setContentIntent(ui).setVisibility(Notification.VISIBILITY_PUBLIC)
        if (loud) b.setFullScreenIntent(ui, true)
        if (act && since > 0) b.setUsesChronometer(true).setWhen(since).setShowWhen(true)
        if (ring) b.addAction(Notification.Action.Builder(null, "Answer", act("answer")).build())
        b.addAction(Notification.Action.Builder(null, if (ring) "Decline" else "Hang Up", act(if (ring) "decline" else "end")).build())
        nm.notify(1, b.build())
    }
}

/** Notification buttons, "Remind Me" alarms and their re-arming after a reboot. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            "answer" -> Calls.ringing()?.let { Calls.answer(it); c.open(Intent(c, InCallActivity::class.java), "Cannot open the call screen") }
            "decline" -> Calls.ringing()?.let { Calls.end(it) }
            "end" -> Calls.current()?.let { Calls.end(it) }
            "remind" -> Reminders.fire(c, i.dataString ?: return)
            "callback" -> { c.getSystemService(NotificationManager::class.java).cancel(i.dataString, 3)
                val n = i.getStringExtra("n") ?: return
                try { c.place(n, null) } catch (_: Throwable) { c.open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null)), "Cannot call") } }
            Intent.ACTION_BOOT_COMPLETED -> Reminders.rearm(c)
        }
    }
}

object Reminders {
    private fun all(c: Context) = try { JSONArray(Prefs.sp(c).getString("rem", "[]")) } catch (_: Throwable) { JSONArray() }
    private fun items(c: Context) = all(c).let { a -> List(a.length()) { a.getJSONObject(it) } }
    private fun save(c: Context, l: List<JSONObject>) = Prefs.sp(c).edit().putString("rem", JSONArray(l).toString()).commit()
    private fun pi(c: Context, key: String) = PendingIntent.getBroadcast(c, 0, Intent("remind", Uri.parse(key), c, ActionReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
    private fun arm(c: Context, key: String, at: Long) {
        val am = c.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, key)) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, key))
    }
    fun add(c: Context, number: String, name: String, ms: Long) {
        val at = System.currentTimeMillis() + ms; val key = "rem:$at"
        save(c, items(c) + JSONObject().put("k", key).put("t", at).put("n", number).put("w", name)); arm(c, key, at)
    }
    fun rearm(c: Context) = items(c).forEach { arm(c, it.getString("k"), it.getLong("t")) }
    fun fire(c: Context, key: String) {
        val l = items(c); val o = l.firstOrNull { it.getString("k") == key } ?: return
        val n = o.getString("n"); val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("rem", "Call reminders", NotificationManager.IMPORTANCE_HIGH))
        val call = PendingIntent.getBroadcast(c, 0, Intent("callback", Uri.parse(key), c, ActionReceiver::class.java).putExtra("n", n), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(c, 0, Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null), c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(key, 3, Notification.Builder(c, "rem").setSmallIcon(R.drawable.ic_phone).setColor(GREEN).setContentTitle("Call back ${o.getString("w")}").setContentText("You asked to be reminded about this call")
            .setCategory(Notification.CATEGORY_REMINDER).setAutoCancel(true).setContentIntent(open).addAction(Notification.Action.Builder(null, "Call Back", call).build()).build())
        save(c, l.filter { it !== o })
    }
}
