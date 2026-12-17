package xyz.pearos.phone

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.database.ContentObserver
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.TextView
import xyz.pearos.phone.glass.Motion

const val FAV = 0; const val REC = 1; const val CON = 2; const val KEY = 3; const val VM = 4

class MainActivity : Activity() {
    private lateinit var root: FrameLayout; private lateinit var content: FrameLayout; private lateinit var bar: TabBar; private lateinit var pill: TextView
    private val pages = arrayOfNulls<Page>(5)
    private val stack = ArrayList<Page>()
    private var cur = -1
    private var top = 0; private var bottom = 0; private var ime = false
    private var roleAsked = 0L
    var history = listOf<Rec>(); private set
    var historyErr: String? = null; private set
    private val perms get() = listOfNotNull(Manifest.permission.READ_CALL_LOG, Manifest.permission.WRITE_CALL_LOG, Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_PHONE_STATE, Manifest.permission.RECORD_AUDIO, if (Build.VERSION.SDK_INT >= 33) "android.permission.POST_NOTIFICATIONS" else null)
    private val missing get() = perms.filter { !has(it) }
    private val debug get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val people = Runnable { io.execute { val e = People.load(applicationContext); runOnUiThread { peopleErr = e; eachPage { it.data() } } } }
    private val calls = Runnable { io.execute {
        var e: String? = null
        val l = if (!has(Manifest.permission.READ_CALL_LOG)) { e = "perm"; null } else try { History.load(applicationContext).also { l -> l.take(300).forEach { r -> if (r.number.length > 6) Spam.place(applicationContext, r.number) } } } catch (t: Throwable) { e = "Could not load recents: ${t.message}"; null }
        runOnUiThread { historyErr = e; if (l != null) history = l; eachPage { it.data() } }
    } }
    var peopleErr: String? = null; private set
    private fun obs(r: Runnable) = object : ContentObserver(Calls.h) { override fun onChange(s: Boolean) { Calls.h.removeCallbacks(r); Calls.h.postDelayed(r, 400) } }
    private val obsP = obs(people); private val obsC = obs(calls)
    private val onCalls = { pill() }
    private val tick = object : Runnable { override fun run() { pill(); Calls.h.postDelayed(this, 1000) } }

    @Suppress("DEPRECATION")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            if (th.night) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        root = FrameLayout(this).apply { setBackgroundColor(th.plain) }; content = FrameLayout(this); root.addView(content)
        bar = TabBar(this, listOf(R.drawable.ic_star, R.drawable.ic_history, R.drawable.ic_person, R.drawable.ic_dialpad, R.drawable.ic_voicemail), listOf("Favourites", "Recents", "Contacts", "Keypad", "Voicemail")) { select(it) }
        root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        pill = label("", 15f, Color.WHITE, true).apply { gravity = Gravity.CENTER; setPadding(dp(18), 0, dp(18), 0); visibility = View.GONE; springy(this) }
        root.addView(pill, FrameLayout.LayoutParams(-2, dp(38), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        root.setOnApplyWindowInsetsListener { _, i -> top = i.systemWindowInsetTop; ime = i.systemWindowInsetBottom > dp(150); bottom = i.systemWindowInsetBottom; layout(); i }
        setContentView(root)
        if (b != null) cur = b.getInt("tab", REC)
        missing.takeIf { it.isNotEmpty() }?.let { requestPermissions(it.toTypedArray(), 1) }
        try { Reminders.rearm(this) } catch (t: Throwable) { toast("Call reminders could not be set: ${t.message}") }
        if (b == null) handle(intent) else select(cur, true)
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putInt("tab", cur) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); handle(i) }

    private fun handle(i: Intent) {
        if (i.hasExtra("dumpcalls") && debug && has(Manifest.permission.READ_CALL_LOG))
            contentResolver.query(CallLog.Calls.CONTENT_URI, arrayOf("number", "name", "date", "duration", "type"), null, null, "date")?.use { c ->
                java.io.File(filesDir, "calls.csv").printWriter().use { w -> w.println("number,name,date_ms,seconds,type")
                    while (c.moveToNext()) w.println((0..4).joinToString(",") { k -> "\"" + (c.getString(k) ?: "").replace("\"", "'") + "\"" }) } }
        if (i.hasExtra("vm") && debug) { Prefs.sp(this).edit().putBoolean("vm", i.getBooleanExtra("vm", false)).apply() }
        if (i.hasExtra("secs")) Prefs.sp(this).edit().putInt("secs", i.getIntExtra("secs", 20).coerceIn(5, 30)).apply()
        val vm = i.hasExtra("vm") || i.hasExtra("secs"); if (vm) { pages[VM]?.hidden(); pages[VM] = null }
        val tel = i.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart
        when {
            tel != null -> { select(KEY, true); (pages[KEY] as KeypadPage).set(tel) }
            vm -> select(VM, true)
            i.getStringExtra("tab") == "spam" -> { select(REC, true); push(SpamPage(this)) }
            i.getStringExtra("tab") == "contacts" -> select(CON, true)
            i.getStringExtra("tab") == "keypad" || i.action == Intent.ACTION_DIAL -> select(KEY, true)
            i.action == Intent.ACTION_VIEW || i.action == Intent.ACTION_CALL_BUTTON -> select(REC, true)
            else -> select(if (cur < 0) REC else cur, true)
        }
    }

    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) {
        if (r == REQ_CALL) resumePendingCall()
        if (r == 2 && missing.any { it in p && !shouldShowRequestPermissionRationale(it) }) open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)), "Open Settings to allow access")
        watch(); Calls.h.post(people); Calls.h.post(calls)
    }
    fun askPerms() = requestPermissions(missing.toTypedArray(), 2)

    /** The existing default-phone-app prompt. */
    fun askRole() {
        val rm = getSystemService(RoleManager::class.java); roleAsked = SystemClock.elapsedRealtime()
        try { @Suppress("DEPRECATION") startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_DIALER), 7) } catch (_: Throwable) { open(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS), "Open Settings to choose the phone app") }
    }
    @Deprecated("") override fun onActivityResult(r: Int, c: Int, d: Intent?) {
        // "Don't ask again" makes Android cancel at once, so send the user to Settings instead.
        if (r == 7 && c != RESULT_OK && SystemClock.elapsedRealtime() - roleAsked < 700) open(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS), "Open Settings to choose the phone app")
        eachPage { it.data() }; pill()
    }

    private fun eachPage(f: (Page) -> Unit) { pages.forEach { p -> p?.let(f) }; stack.forEach(f) }
    private fun shownPage() = stack.lastOrNull() ?: pages.getOrNull(cur)

    fun select(i: Int, force: Boolean = false) {
        if (i == cur && !force) { if (stack.isNotEmpty()) { while (stack.size > 1) content.removeView(stack.removeAt(0).view); pop() } else pages[i]?.toTop(); return }
        shownPage()?.hidden(); stack.clear(); cur = i; hideIme()
        val p = pages[i] ?: when (i) { FAV -> FavouritesPage(this); REC -> RecentsPage(this); CON -> ContactsPage(this); KEY -> KeypadPage(this); else -> VoicemailPage(this) }.also { pages[i] = it; it.data() }
        content.removeAllViews(); content.addView(p.view); bar.select(i); layout(); p.shown()
    }
    fun push(p: Page) {
        hideIme(); shownPage()?.hidden(); stack.add(p); p.data(); content.addView(p.view); layout(); p.shown()
        p.view.translationX = content.width.toFloat(); p.view.animate().translationX(0f).setDuration(380).setInterpolator(Motion.SMOOTH).start()
    }
    fun pop() {
        val p = stack.removeLastOrNull2() ?: return; hideIme(); p.hidden()
        p.view.animate().translationX(content.width.toFloat()).setDuration(260).withEndAction { content.removeView(p.view) }.start(); shownPage()?.shown()
    }
    private fun <T> ArrayList<T>.removeLastOrNull2(): T? = if (isEmpty()) null else removeAt(size - 1)
    @Deprecated("") override fun onBackPressed() { if (stack.isNotEmpty()) pop() else if (shownPage()?.back() != true) @Suppress("DEPRECATION") super.onBackPressed() }
    fun hideIme() { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0); currentFocus?.clearFocus() }

    private fun layout() {
        val h = bottom + dp(TabBar.BAR_DP)
        if (!ime && bar.paddingBottom != bottom) bar.setPadding(0, 0, 0, bottom)
        (pill.layoutParams as FrameLayout.LayoutParams).let { if (!ime && it.bottomMargin != h + dp(8)) { it.bottomMargin = h + dp(8); pill.layoutParams = it } }
        bar.visibility = if (ime) View.GONE else View.VISIBLE
        val b = if (ime) bottom else h + if (pill.visibility == View.VISIBLE) dp(50) else dp(4)
        eachPage { it.insets(top, b) }
    }

    /** One floating pill: back to the call, or the default-phone-app prompt. */
    private fun pill() {
        val c = Calls.primary(); val was = pill.visibility
        if (c != null) {
            val t = c.details?.connectTimeMillis ?: 0
            pill.text = "Return to call" + if (t > 0) "  " + mmss((System.currentTimeMillis() - t).coerceAtLeast(0) / 1000) else ""
            if (pill.tag != "call") { pill.tag = "call"; pill.background = round(GREEN, dp(19).toFloat()); pill.setOnClickListener { startActivity(Intent(this, InCallActivity::class.java)) } }
        } else if (pill.tag != "role") { pill.tag = "role"; pill.text = "Set as default phone app"; pill.background = round(BLUE, dp(19).toFloat()); pill.setOnClickListener { askRole() } }
        pill.visibility = if (!ime && (c != null || !isDialer())) View.VISIBLE else View.GONE
        if (pill.visibility != was) layout()
        bar.badge = unread
    }
    private var unread = 0
    fun countVm() = io.execute { val n = Store.list(applicationContext).count { it.unread }; runOnUiThread { unread = n; bar.badge = n } }

    private fun watch() {
        val cr = contentResolver; cr.unregisterContentObserver(obsP); cr.unregisterContentObserver(obsC)
        try { if (has(Manifest.permission.READ_CONTACTS)) cr.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, obsP) } catch (_: Throwable) {}
        try { if (has(Manifest.permission.READ_CALL_LOG)) cr.registerContentObserver(CallLog.Calls.CONTENT_URI, true, obsC) } catch (_: Throwable) {}
    }
    override fun onStart() { super.onStart(); watch(); people.run(); calls.run(); countVm(); Calls.listen(onCalls); Calls.h.post(tick) }
    override fun onResume() { super.onResume(); shownPage()?.shown() }
    override fun onPause() { shownPage()?.hidden(); Tone.stop(); super.onPause() }
    override fun onStop() {
        contentResolver.unregisterContentObserver(obsP); contentResolver.unregisterContentObserver(obsC); Calls.unlisten(onCalls); Calls.h.removeCallbacks(tick); Tone.release(); super.onStop()
    }
    override fun onDestroy() { pages.forEach { it?.destroy() }; super.onDestroy() }
}
