package xyz.pearos.phone

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager

const val REQ_CALL = 21
/** Number waiting for the CALL_PHONE answer. */
var pendingCall: String? = null

val Context.telecom get() = getSystemService(TelecomManager::class.java)!!
fun Context.isDialer() = try { telecom.defaultDialerPackage == packageName } catch (_: Throwable) { false }

@Suppress("DEPRECATION")
fun Context.isEmergency(n: String): Boolean {
    val d = PhoneNumberUtils.stripSeparators(n)
    if (d == "112" || d == "911") return true
    return try { getSystemService(TelephonyManager::class.java).isEmergencyNumber(d) } catch (_: Throwable) { false } ||
        try { PhoneNumberUtils.isEmergencyNumber(d) } catch (_: Throwable) { false }
}

/** Always TelecomManager.placeCall. Throws SecurityException without the role and CALL_PHONE. */
fun Context.place(n: String, sim: PhoneAccountHandle?) =
    telecom.placeCall(Uri.fromParts("tel", n, null), Bundle().apply { if (sim != null) putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, sim) })

fun Context.simName(h: PhoneAccountHandle): String = try {
    val a = telecom.getPhoneAccount(h); val num = a?.address?.schemeSpecificPart.orEmpty()
    (a?.label?.toString() ?: "SIM") + if (num.isEmpty()) "" else "  $num"
} catch (_: Throwable) { "SIM ${h.id.takeLast(4)}" }

fun Activity.callNumber(raw: String) {
    val n = raw.trim(); if (n.isEmpty()) { toast("No number to call"); return }
    if (isEmergency(n)) return placeOrAsk(n, null)
    // The SIM list needs READ_PHONE_STATE; without it Telecom asks for the SIM itself.
    val sims = try { if (telecom.getDefaultOutgoingPhoneAccount("tel") == null) telecom.callCapablePhoneAccounts else emptyList() } catch (_: Throwable) { emptyList() }
    if (sims.size > 1) sheet("Call ${fmt(n)} with", sims.map { h -> Opt(simName(h)) { placeOrAsk(n, h) } }) else placeOrAsk(n, null)
}

private fun Activity.placeOrAsk(n: String, sim: PhoneAccountHandle?) {
    try { place(n, sim) }
    catch (_: SecurityException) { if (isEmergency(n) || has(Manifest.permission.CALL_PHONE)) systemDial(n) else { pendingCall = n; requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), REQ_CALL) } }
    catch (t: Throwable) { toast("Cannot call: ${t.message}"); systemDial(n) }
}

/** CALL_PHONE answered: call, or hand the number to the built-in dialer so the call is never blocked. */
fun Activity.resumePendingCall() {
    val n = pendingCall ?: return; pendingCall = null
    try { place(n, null) } catch (_: Throwable) { systemDial(n) }
}

private fun Activity.systemDial(n: String) {
    val i = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", n, null))
    try { startActivity(Intent(i).setPackage(telecom.systemDialerPackage)) } catch (_: Throwable) { open(i, "No phone app can place this call") }
}

fun Context.open(i: Intent, err: String) {
    try { startActivity(if (this is Activity) i else i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    catch (_: ActivityNotFoundException) { toast(err) } catch (t: Throwable) { toast("$err: ${t.message}") }
}
fun Context.message(n: String, body: String? = null) =
    open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", n, null)).apply { if (body != null) putExtra("sms_body", body) }, "No messaging app found")

object Tone {
    private var tg: ToneGenerator? = null
    private val codes = "0123456789*#"
    fun start(c: Context, k: Char) {
        if (Settings.System.getInt(c.contentResolver, Settings.System.DTMF_TONE_WHEN_DIALING, 1) != 1) return
        if (c.getSystemService(AudioManager::class.java).ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        try { if (tg == null) tg = ToneGenerator(AudioManager.STREAM_DTMF, 80); tg!!.startTone(codes.indexOf(k), 3000) } catch (_: Throwable) { tg = null }
    }
    fun stop() { try { tg?.stopTone() } catch (_: Throwable) {} }
    fun release() { try { tg?.release() } catch (_: Throwable) {}; tg = null }
}
