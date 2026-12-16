package xyz.pearos.messages

import android.Manifest.permission.*
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout

abstract class Screen(val a: MainActivity) : FrameLayout(a) {
    val t = a.th
    init { setBackgroundColor(t.bg); isClickable = true }
    /** Database, role or contacts changed, or the screen came back. */
    abstract fun refresh()
    abstract fun insets(top: Int, bottom: Int)
    open fun shown() {}
    open fun hidden() {}
}

class MainActivity : Activity() {
    private val stack = ArrayList<Screen>(); private lateinit var root: FrameLayout
    private var top = 0; private var bottom = 0; private var resumed = false; private var askedAt = 0L
    private val h = Handler(Looper.getMainLooper())
    private val tick = Runnable { stack.lastOrNull()?.refresh() }
    private val obs = object : ContentObserver(h) { override fun onChange(self: Boolean) { h.removeCallbacks(tick); h.postDelayed(tick, 120) } }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val t = th; window.statusBarColor = 0; window.navigationBarColor = 0; window.isNavigationBarContrastEnforced = false
        var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (!t.night) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        window.decorView.systemUiVisibility = f
        root = FrameLayout(this); setContentView(root)
        root.setOnApplyWindowInsetsListener { _, i -> top = i.systemWindowInsetTop; bottom = i.systemWindowInsetBottom; stack.forEach { it.insets(top, bottom) }; i }
        push(ListScreen(this), false)
        if (s == null) route(intent) else s.getLong("thread", -1).let { if (it >= 0) openThread(it, anim = false) }
        for (u in listOf("content://mms-sms/", "content://sms/", "content://mms/")) contentResolver.registerContentObserver(Uri.parse(u), true, obs)
    }
    override fun onDestroy() { super.onDestroy(); contentResolver.unregisterContentObserver(obs); h.removeCallbacks(tick) }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); (stack.last() as? ThreadScreen)?.let { o.putLong("thread", it.id) } }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); route(i) }
    override fun onStart() { super.onStart(); bg { Store.clearContacts(); ui { tick.run() } } }
    override fun onResume() { super.onResume(); resumed = true; stack.last().shown(); bg { Unsaved.retry(this) } }
    override fun onPause() { super.onPause(); resumed = false; stack.last().hidden(); Vis.thread = -1 }

    private fun route(i: Intent) {
        val th = i.getLongExtra("thread", -1)
        if (th >= 0) return openThread(th, anim = false)
        val u = i.data ?: return
        if (i.action != Intent.ACTION_SENDTO) return
        val body = i.getStringExtra("sms_body") ?: i.getStringExtra(Intent.EXTRA_TEXT)
            ?: Regex("[?&]body=([^&]*)").find(u.toString())?.let { Uri.decode(it.groupValues[1]) }
        val to = recipients(u)
        if (to.size > 1) toast("Group messages aren't supported yet. This goes only to ${to[0]}.")
        if (to.isEmpty()) push(ComposeScreen(this, body), false) else openAddr(to[0], body, false)
    }
    fun openThread(id: Long, anim: Boolean = true) {
        (stack.last() as? ThreadScreen)?.let { if (it.id == id) return }
        push(ThreadScreen(this, id, emptyList(), null), anim)
    }
    fun openAddr(addr: String, body: String?, anim: Boolean = true) = push(ThreadScreen(this, -1, listOf(addr), body), anim)

    // ---- navigation ----
    fun push(s: Screen, anim: Boolean = true) {
        hideIme()
        val old = stack.toList(); val prev = old.lastOrNull()
        prev?.hidden()
        // Only the list stays below; compose or another thread is replaced.
        old.drop(1).forEach { stack.remove(it); if (it !== prev || !anim) root.removeView(it) }
        root.addView(s, -1, -1); stack.add(s); s.insets(top, bottom); s.refresh()
        if (resumed) s.shown()
        val w = root.width.toFloat()
        fun done() { if (prev !== null) { prev.translationX = 0f; if (prev === stack[0]) { if (stack.size > 1) prev.visibility = View.GONE } else root.removeView(prev) } }
        if (prev == null || !anim || w == 0f) return done()
        s.translationX = w; s.animate().translationX(0f).setDuration(420).setInterpolator(Motion.SMOOTH).start()
        prev.animate().translationX(-w * .3f).setDuration(420).setInterpolator(Motion.SMOOTH).withEndAction { done() }.start()
    }
    fun pop() {
        if (stack.size < 2) return
        hideIme(); val s = stack.removeAt(stack.size - 1); s.hidden(); Vis.thread = -1; val p = stack.last(); val w = root.width.toFloat()
        p.animate().cancel(); p.visibility = View.VISIBLE; p.translationX = -w * .3f; p.refresh(); p.shown()
        s.animate().translationX(w).setDuration(380).setInterpolator(Motion.SMOOTH).withEndAction { root.removeView(s) }.start()
        p.animate().translationX(0f).setDuration(380).setInterpolator(Motion.SMOOTH).withEndAction(null).start()
    }
    @Deprecated("Deprecated in Java") override fun onBackPressed() { if (stack.size > 1) pop() else super.onBackPressed() }
    private val imm get() = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    fun hideIme() { imm.hideSoftInputFromWindow(root.windowToken, 0); root.findFocus()?.clearFocus() }
    fun showIme(v: View) { v.requestFocus(); v.postDelayed({ imm.showSoftInput(v, 0) }, 250) }

    // ---- role and permissions ----
    fun askDefault() {
        val r = getSystemService(RoleManager::class.java)
        if (!r.isRoleAvailable(RoleManager.ROLE_SMS)) return toast("This device has no SMS role.")
        askedAt = SystemClock.elapsedRealtime()
        startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_SMS), 1)
    }
    fun askRead() = requestPermissions((listOf(READ_SMS, READ_CONTACTS, READ_PHONE_STATE) + if (Build.VERSION.SDK_INT >= 33) listOf(POST_NOTIFICATIONS) else emptyList()).toTypedArray(), 2)
    @Deprecated("Deprecated in Java") override fun onActivityResult(q: Int, res: Int, d: Intent?) {
        super.onActivityResult(q, res, d)
        if (q != 1) return
        if (isDefault()) { bg { Store.clearContacts(); ui { tick.run() } }; if (Build.VERSION.SDK_INT >= 33 && !granted(POST_NOTIFICATIONS)) requestPermissions(arrayOf(POST_NOTIFICATIONS), 3) }
        // "Don't ask again" makes the dialog close at once: open the system page instead.
        else if (SystemClock.elapsedRealtime() - askedAt < 600) runCatching { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }.onFailure { toast("Open Settings > Apps > Default apps > SMS app.") }
    }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, g: IntArray) {
        if (c == 2 && !granted(READ_SMS) && !shouldShowRequestPermissionRationale(READ_SMS))
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        bg { Store.clearContacts(); ui { tick.run() } }
    }
}
