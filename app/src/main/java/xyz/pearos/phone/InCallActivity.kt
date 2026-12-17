package xyz.pearos.phone

import android.app.Activity
import android.app.Dialog
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.PhoneAccountHandle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*

/** Full-screen call UI: incoming, active, two calls, and voicemail "take over". Always dark. */
class InCallActivity : Activity() {
    private class Act(val box: LinearLayout, val btn: RoundButton, val txt: TextView)
    private val h = Calls.h
    private lateinit var root: LinearLayout
    private lateinit var name: TextView; private lateinit var status: TextView; private lateinit var other: LinearLayout; private lateinit var otherName: TextView
    private lateinit var avatar: Avatar; private lateinit var pad: LinearLayout; private lateinit var typed: TextView
    private lateinit var grid: LinearLayout; private lateinit var endRow: View; private lateinit var hide: View
    private lateinit var quick: View; private lateinit var slide: SlideToAnswer; private lateinit var two: View; private lateinit var second: View; private lateinit var holdAccept: Act; private lateinit var decl: Act; private lateinit var take: View
    private lateinit var mute: Act; private lateinit var spk: Act; private lateinit var add: Act; private lateinit var hold: Act; private lateinit var keys: Act; private lateinit var person: Act
    private var padOpen = false; private var ending = false; private var dlg: Dialog? = null; private var dlgCall: Call? = null
    private val km by lazy { getSystemService(KeyguardManager::class.java) }
    private val listener = { refresh() }
    private val tick = object : Runnable { override fun run() { refresh(); h.postDelayed(this, 1000) } }
    private val close = Runnable { finishAndRemoveTask() }

    private fun act(icon: Int, text: String, fill: Int = 0, size: Int = 74, f: () -> Unit): Act {
        val b = RoundButton(this, icon, fill, t = DARK).apply { contentDescription = text; setOnClickListener { f() } }
        val l = label(text, 13f, Color.WHITE).apply { gravity = Gravity.CENTER; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        return Act(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; addView(b, LinearLayout.LayoutParams(dp(size), dp(size))); addView(l, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(5) }) }, b, l)
    }
    private fun row(vararg a: Act, spread: Boolean = true) = LinearLayout(this).apply { gravity = Gravity.CENTER_HORIZONTAL; a.forEach { addView(it.box, LinearLayout.LayoutParams(if (spread) 0 else -2, -2, if (spread) 1f else 0f)) } }
    private fun vis(v: View, on: Boolean) { val x = if (on) View.VISIBLE else View.GONE; if (v.visibility != x) v.visibility = x }

    @Suppress("DEPRECATION")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF3C4654.toInt(), 0xFF1E242D.toInt(), 0xFF0B0D10.toInt()))
            setOnApplyWindowInsetsListener { v, i -> v.setPadding(dp(24), i.systemWindowInsetTop + dp(16), dp(24), i.systemWindowInsetBottom + dp(26)); i } }

        otherName = label("", 15f, Color.WHITE).oneLine()
        other = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = round(0x24FFFFFF, dp(18).toFloat()); setPadding(dp(16), dp(9), dp(16), dp(9)); addView(otherName, LinearLayout.LayoutParams(0, -2, 1f)); addView(label("HOLD", 12f, 0xB3FFFFFF.toInt(), true)) }
        root.addView(other, LinearLayout.LayoutParams(-1, -2))
        status = label("", 17f, 0xB3FFFFFF.toInt()).apply { gravity = Gravity.CENTER }.oneLine()
        name = label("", 33f, Color.WHITE, true).apply { gravity = Gravity.CENTER; maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
        root.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) }); root.addView(name, LinearLayout.LayoutParams(-1, -2))

        val mid = FrameLayout(this)
        avatar = Avatar(this); mid.addView(avatar, FrameLayout.LayoutParams(dp(132), dp(132), Gravity.CENTER))
        typed = label("", 28f, Color.WHITE).apply { gravity = Gravity.CENTER; setSingleLine(); ellipsize = TextUtils.TruncateAt.START }
        pad = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; addView(typed, LinearLayout.LayoutParams(-1, dp(42)))
            addView(phonePad(DARK, { k -> typed.append(k.toString()); Calls.current()?.playDtmfTone(k); Tone.start(this@InCallActivity, k) }, { Calls.current()?.stopDtmfTone(); Tone.stop() }, null), LinearLayout.LayoutParams(-1, 0, 1f)) }
        mid.addView(pad, FrameLayout.LayoutParams(-1, -1))
        root.addView(mid, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8); bottomMargin = dp(8) })

        spk = act(R.drawable.ic_volume_up, "Speaker") { route() }
        mute = act(R.drawable.ic_mic_off, "Mute") { Calls.svc?.let { it.setMuted(it.callAudioState?.isMuted != true) } }
        keys = act(R.drawable.ic_dialpad, "Keypad") { typed.text = ""; padOpen = true; refresh() }
        add = act(R.drawable.ic_add, "Add Call") { if (Calls.held() != null && Calls.held() !== Calls.current()) Calls.merge() else unlocked { startActivity(Intent(this, MainActivity::class.java).putExtra("tab", "keypad")) } }
        hold = act(R.drawable.ic_pause, "Hold") { toggleHold() }
        person = act(R.drawable.ic_person, "Contacts") { unlocked { startActivity(Intent(this, MainActivity::class.java).putExtra("tab", "contacts")) } }
        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(row(mute, keys, spk)); addView(row(add, hold, person), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }) }
        root.addView(grid, LinearLayout.LayoutParams(-1, -2))

        val tk = act(R.drawable.ic_call, "Take over", GREEN, 64) { Calls.primary()?.let { Calls.answer(it) } }
        take = tk.box; root.addView(take, LinearLayout.LayoutParams(-2, -2))

        decl = act(R.drawable.ic_call_end, "Decline", RED, 52) { decline() }
        quick = row(act(R.drawable.ic_alarm, "Remind Me", 0, 52) { remind() }, decl, act(R.drawable.ic_chat_bubble, "Message", 0, 52) { replies() })
        root.addView(quick, LinearLayout.LayoutParams(-1, -2))
        slide = SlideToAnswer(this) { Calls.ringing()?.let { Calls.answer(it) } }
        root.addView(slide, LinearLayout.LayoutParams(-1, dp(74)).apply { topMargin = dp(26) })
        two = row(act(R.drawable.ic_call_end, "Decline", RED, 78) { decline() }, act(R.drawable.ic_call, "Accept", GREEN, 78) { Calls.ringing()?.let { Calls.answer(it) } })
        root.addView(two, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(26) })
        holdAccept = act(R.drawable.ic_call, "Hold & Accept", GREEN) { Calls.ringing()?.let { Calls.answer(it) } }
        second = row(act(R.drawable.ic_call_end, "End & Accept", 0xFFFF9F0A.toInt()) { Calls.ringing()?.let { Calls.endAndAnswer(it) } }, act(R.drawable.ic_call_end, "Decline", RED) { decline() }, holdAccept)
        root.addView(second, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(26) })

        endRow = FrameLayout(this).apply {
            addView(RoundButton(this@InCallActivity, R.drawable.ic_call_end, RED, t = DARK).apply { contentDescription = "End call"; setOnClickListener { Calls.current()?.let { Calls.end(it) } } }, FrameLayout.LayoutParams(dp(74), dp(74), Gravity.CENTER))
            hide = label("Hide", 17f, Color.WHITE).apply { gravity = Gravity.CENTER; setOnClickListener { padOpen = false; refresh() } }
            addView(hide, FrameLayout.LayoutParams(dp(90), dp(74), Gravity.CENTER_VERTICAL or Gravity.END))
        }
        root.addView(endRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        setContentView(root)
    }

    override fun onStart() { super.onStart(); Calls.listen(listener); h.post(tick) }
    override fun onStop() { Calls.unlisten(listener); h.removeCallbacks(tick); Calls.current()?.stopDtmfTone(); Tone.release(); super.onStop() }
    override fun onDestroy() { h.removeCallbacks(close); dlg?.setOnDismissListener(null); dlg?.dismiss(); super.onDestroy() }
    @Deprecated("") override fun onBackPressed() { if (padOpen) { padOpen = false; refresh() } else if (Calls.ringing() == null) @Suppress("DEPRECATION") super.onBackPressed() }

    private fun unlocked(f: () -> Unit) {
        if (!km.isKeyguardLocked) return f()
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() { override fun onDismissSucceeded() = f() })
    }
    private fun decline() { Calls.ringing()?.let { Calls.end(it) } }
    private fun toggleHold() {
        val c = Calls.current() ?: return
        if (Calls.held() != null && Calls.held() !== c) Calls.swap() else if (c.state == Call.STATE_HOLDING) c.unhold() else c.hold()
    }
    private fun remind() {
        val c = Calls.ringing() ?: return; val n = c.number(); val w = c.who(this)
        dlg = sheet("Remind me about this call", listOf("In 15 minutes" to 15L, "In 1 hour" to 60L, "In 3 hours" to 180L).map { (s, m) -> Opt(s) { try { Reminders.add(this, n, w, m * 60_000); toast("Reminder set") } catch (t: Throwable) { toast("Reminder not set: ${t.message}") }; if (c.state == Call.STATE_RINGING) Calls.end(c) } }, DARK)
    }
    private fun replies() {
        val c = Calls.ringing() ?: return; val n = c.number()
        fun send(s: String) { if (c.state == Call.STATE_RINGING && c.can(Call.Details.CAPABILITY_RESPOND_VIA_TEXT)) c.reject(true, s) else { if (c.state == Call.STATE_RINGING) Calls.end(c); unlocked { message(n, s) } } }
        dlg = sheet("Respond with", listOf("Sorry, I can’t talk right now.", "I’m on my way.", "Can I call you later?").map { s -> Opt(s) { send(s) } } +
            Opt("Custom…") { if (c.state == Call.STATE_RINGING) Calls.end(c); val app = applicationContext; if (km.isKeyguardLocked) unlocked { app.message(n) } else message(n) }, DARK)
    }
    private fun route() {
        val s = Calls.svc ?: return; val a = s.callAudioState ?: return; val m = a.supportedRouteMask
        if (m and CallAudioState.ROUTE_BLUETOOTH == 0) return s.setAudioRoute(if (a.route == CallAudioState.ROUTE_SPEAKER) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER)
        fun mark(on: Boolean, t: String) = if (on) "✓ $t" else t
        val o = ArrayList<Opt>()
        if (m and CallAudioState.ROUTE_EARPIECE != 0) o += Opt(mark(a.route == CallAudioState.ROUTE_EARPIECE, "Phone")) { s.setAudioRoute(CallAudioState.ROUTE_EARPIECE) }
        if (m and CallAudioState.ROUTE_WIRED_HEADSET != 0) o += Opt(mark(a.route == CallAudioState.ROUTE_WIRED_HEADSET, "Headphones")) { s.setAudioRoute(CallAudioState.ROUTE_WIRED_HEADSET) }
        o += Opt(mark(a.route == CallAudioState.ROUTE_SPEAKER, "Speaker")) { s.setAudioRoute(CallAudioState.ROUTE_SPEAKER) }
        val bt = try { a.supportedBluetoothDevices.toList() } catch (_: Throwable) { emptyList() }
        if (bt.isEmpty()) o += Opt(mark(a.route == CallAudioState.ROUTE_BLUETOOTH, "Bluetooth")) { s.setAudioRoute(CallAudioState.ROUTE_BLUETOOTH) }
        for (d in bt) o += Opt(mark(a.route == CallAudioState.ROUTE_BLUETOOTH && (bt.size == 1 || d == a.activeBluetoothDevice), try { d.name } catch (_: Throwable) { null } ?: "Bluetooth")) { s.requestBluetoothAudio(d) }
        dlg = sheet("Audio", o, DARK)
    }

    /** Telecom could not decide which SIM to use (a call started by another app). */
    @Suppress("DEPRECATION")
    private fun askSim(c: Call) {
        if (dlgCall === c) return
        val x = listOfNotNull(c.details?.intentExtras, c.details?.extras)
        val l = x.firstNotNullOfOrNull { it.getParcelableArrayList<PhoneAccountHandle>(Call.AVAILABLE_PHONE_ACCOUNTS) } ?: try { telecom.callCapablePhoneAccounts } catch (_: Throwable) { emptyList() }
        if (l.isEmpty()) { dlgCall = c; toast("No SIM available for this call"); c.disconnect(); return }
        dlgCall = c; dlg = sheet("Call ${c.who(this)} with", l.map { a -> Opt(simName(a)) { c.phoneAccountSelected(a, false) } }, DARK) { if (c.state == Call.STATE_SELECT_PHONE_ACCOUNT) c.disconnect() }
    }

    private fun refresh() {
        val c = Calls.primary()
        if (c == null) {
            if (!ending) { ending = true; status.text = "Call Ended"; dlg?.dismiss(); padOpen = false; for (v in listOf(grid, quick, slide, two, second, take, endRow, pad, other)) vis(v, false); vis(avatar, true); h.postDelayed(close, 900) }
            return
        }
        if (ending) { ending = false; h.removeCallbacks(close) }
        if (c.state == Call.STATE_SELECT_PHONE_ACCOUNT) askSim(c)
        Calls.postDial?.let { (pc, rest) -> Calls.postDial = null; dlg = sheet("Send these tones?\n$rest", listOf(Opt("Send") { pc.postDialContinue(true) }), DARK) { pc.postDialContinue(false) } }

        val ring = c.state == Call.STATE_RINGING; val vm = Voicemail.active && Voicemail.call === c
        val cur = Calls.current(); val held = Calls.held()?.takeIf { it !== cur }; val busy = ring && cur != null && !(Voicemail.active && Voicemail.call === cur)
        if (ring) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val num = c.number(); val i = if (c.isConf) null else Who.get(this, num); val who = c.who(this)
        if (name.text.toString() != who) name.text = who
        avatar.set(i?.name, i?.photo, 400)
        val risk = c.kind(this)
        name.setTextColor(if (risk == Kind.SPAM) RED else android.graphics.Color.WHITE)
        val kind = i?.label?.takeIf { i.name != null } ?: listOfNotNull(risk?.text, Spam.placeNow(num).takeIf { it.isNotEmpty() && i?.name == null }).joinToString("  ·  ").ifEmpty { null }
        status.text = when {
            vm -> "Voicemail recording"
            ring -> (if (busy) "Incoming call" else kind ?: "Incoming call") + sim(c)
            c.state == Call.STATE_SELECT_PHONE_ACCOUNT -> "Choose a SIM"
            c.state == Call.STATE_DIALING || c.state == Call.STATE_CONNECTING || c.state == Call.STATE_NEW -> "calling ${kind ?: ""}…".replace(" …", "…") + sim(c)
            c.state == Call.STATE_HOLDING -> "On hold"
            c.state == Call.STATE_ACTIVE -> { val t = c.details.connectTimeMillis; mmss(if (t > 0) ((System.currentTimeMillis() - t) / 1000).coerceAtLeast(0) else 0) }
            c.state == Call.STATE_DISCONNECTING -> "Ending…"
            else -> "Call Ended"
        }
        val o = if (ring) cur else held
        vis(other, o != null); if (o != null) { otherName.text = o.who(this); (other.getChildAt(1) as TextView).text = if (o.state == Call.STATE_HOLDING) "HOLD" else "ACTIVE" }
        if (ring || vm) padOpen = false
        vis(pad, padOpen); vis(avatar, !padOpen); vis(grid, !ring && !vm && !padOpen); vis(hide, padOpen)
        vis(take, vm); vis(endRow, !ring)
        val locked = km.isKeyguardLocked
        vis(quick, ring && !busy && (num.isNotEmpty() || locked)); (quick as LinearLayout).let { q -> q.getChildAt(0).visibility = if (num.isEmpty()) View.INVISIBLE else View.VISIBLE; q.getChildAt(2).visibility = q.getChildAt(0).visibility }
        decl.box.visibility = if (locked) View.VISIBLE else View.INVISIBLE
        vis(slide, ring && !busy && locked); vis(two, ring && !busy && !locked); vis(second, ring && busy); if (!ring) slide.reset()
        if (busy) holdAccept.box.visibility = if (cur!!.state == Call.STATE_HOLDING || (held == null && cur.can(Call.Details.CAPABILITY_HOLD))) View.VISIBLE else View.GONE

        val a = Calls.svc?.callAudioState; val active = c.state == Call.STATE_ACTIVE; val m = a?.supportedRouteMask ?: 0
        mute.btn.on = a?.isMuted == true
        val bt = m and CallAudioState.ROUTE_BLUETOOTH != 0
        spk.btn.on = a?.route == CallAudioState.ROUTE_SPEAKER || a?.route == CallAudioState.ROUTE_BLUETOOTH
        spk.btn.drawableRes = if (a?.route == CallAudioState.ROUTE_BLUETOOTH) R.drawable.ic_bluetooth else R.drawable.ic_volume_up
        txt(spk, if (bt) "Audio" else "Speaker")
        keys.btn.isEnabled = active
        val pair = held != null
        txt(add, if (pair) "Merge" else "Add Call"); add.btn.drawableRes = if (pair) R.drawable.ic_call_merge else R.drawable.ic_add
        add.btn.isEnabled = if (pair) Calls.canMerge() else active || c.state == Call.STATE_HOLDING
        txt(hold, if (pair) "Swap" else "Hold"); hold.btn.drawableRes = if (pair) R.drawable.ic_swap_calls else R.drawable.ic_pause
        hold.btn.on = !pair && c.state == Call.STATE_HOLDING
        hold.btn.isEnabled = pair || c.state == Call.STATE_HOLDING || (active && c.can(Call.Details.CAPABILITY_HOLD))
    }
    private fun txt(a: Act, s: String) { if (a.txt.text.toString() != s) { a.txt.text = s; a.btn.contentDescription = s } }
    private var sims = -1
    private fun sim(c: Call): String {
        if (sims < 0) sims = try { telecom.callCapablePhoneAccounts.size } catch (_: Throwable) { 0 }
        return if (sims > 1) c.details?.accountHandle?.let { h -> try { "  ·  " + telecom.getPhoneAccount(h).label } catch (_: Throwable) { "" } } ?: "" else ""
    }
}
