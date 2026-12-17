package xyz.pearos.settings

import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.*
import android.content.res.Configuration
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.media.RingtoneManager

/** Hosts the push/pop screen stack with edge-swipe back. */
class Nav(private val a: MainActivity) : FrameLayout(a) {
    private var downX = 0f; private var drag = false; private var vt: VelocityTracker? = null
    private val slop = ViewConfiguration.get(a).scaledTouchSlop
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (a.stack.size < 2 || a.busy) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = if (e.x < a.dp(24)) e.x else -1f; drag = false }
            MotionEvent.ACTION_MOVE -> if (downX >= 0 && e.x - downX > slop) { drag = true; a.dragStart(); vt = VelocityTracker.obtain(); vt!!.addMovement(e); return true }
        }
        return false
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!drag) return false
        vt?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> a.dragTo((e.x - downX).coerceAtLeast(0f))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                vt?.computeCurrentVelocity(1000); val v = vt?.xVelocity ?: 0f; vt?.recycle(); vt = null; drag = false
                val dx = (e.x - downX).coerceAtLeast(0f)
                if (e.actionMasked == MotionEvent.ACTION_UP && (dx > width / 3 || v > 900)) a.finishPop(true) else a.cancelDrag()
            }
        }
        return true
    }
}

class MainActivity : Activity() {
    lateinit var th: Th; private set
    val stack = ArrayList<Screen>()
    private lateinit var root: Nav
    var busy = false; private set
    val statusH by lazy { resources.getIdentifier("status_bar_height", "dimen", "android").let { if (it > 0) resources.getDimensionPixelSize(it) else dp(24) } }
    val topKey get() = stack.lastOrNull()?.key
    private val h = Handler(Looper.getMainLooper())
    private var pending: Row? = null
    private var idx: List<Pair<Row, String>>? = null
    fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()
    fun dp(x: Float) = x * resources.displayMetrics.density
    private fun night() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        styleBars(); root = Nav(this); setContentView(root)
        push("main", null, false)
        intent.getStringExtra("page")?.let { p -> p.split(',').forEach { push(it.substringBefore(':'), it.substringAfter(':', "").ifEmpty { null }, false) } }
        if (intent.getBooleanExtra("selfcheck", false)) root.post { selfCheck() }
        if (intent.getBooleanExtra("wtest", false)) root.post { writeTest() }
    }

    private fun styleBars() {
        th = Th(night())
        window.statusBarColor = 0; window.navigationBarColor = th.bg
        var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        if (!th.night) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or 0x10
        window.decorView.systemUiVisibility = f
        window.decorView.setBackgroundColor(th.bg)
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        styleBars(); idx = null
        val keys = stack.map { it.key to it.arg }
        root.removeAllViews(); stack.clear()
        keys.forEach { push(it.first, it.second, false) }
    }

    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { h.removeCallbacks(tick); h.postDelayed(tick, 400) }
    }
    private val tick = Runnable { stack.lastOrNull()?.let { if (it.key == "wifi" || it.key == "bluetooth") it.render() else it.refresh() } }

    override fun onResume() {
        super.onResume()
        idx = null; stack.lastOrNull()?.render()
        registerReceiver(rx, IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION); addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED); addAction(Intent.ACTION_BATTERY_CHANGED); addAction("android.media.RINGER_MODE_CHANGED")
        })
    }
    override fun onPause() { super.onPause(); unregisterReceiver(rx) }

    // ---- navigation ----
    fun push(key: String, arg: String?, anim: Boolean = true) {
        if (busy) return
        hideIme()
        val prev = stack.lastOrNull(); val s = Screen(this, key, arg, prev?.pg?.title)
        root.addView(s, -1, -1); stack.add(s)
        if (prev == null || !anim) { prev?.visibility = View.GONE; return }
        val w = root.width.toFloat(); busy = true
        s.translationX = w
        s.animate().translationX(0f).setDuration(420).setInterpolator(Motion.SMOOTH).start()
        prev.animate().translationX(-w * 0.3f).setDuration(420).setInterpolator(Motion.SMOOTH).withEndAction { prev.visibility = View.GONE; prev.translationX = 0f; busy = false }.start()
    }

    fun pop() { if (stack.size < 2 || busy) return; hideIme(); dragStart(); finishPop(false) }
    fun dragStart() { busy = true; val p = stack[stack.size - 2]; p.visibility = View.VISIBLE; p.translationX = -root.width * 0.3f; p.render() }
    fun dragTo(x: Float) { val w = root.width.toFloat(); stack.last().translationX = x; stack[stack.size - 2].translationX = -w * 0.3f * (1 - x / w) }
    fun cancelDrag() {
        val p = stack[stack.size - 2]; val w = root.width.toFloat()
        stack.last().animate().translationX(0f).setDuration(350).setInterpolator(Motion.SMOOTH).start()
        p.animate().translationX(-w * 0.3f).setDuration(350).setInterpolator(Motion.SMOOTH).withEndAction { p.visibility = View.GONE; busy = false }.start()
    }
    fun finishPop(@Suppress("UNUSED_PARAMETER") dragged: Boolean) {
        val top = stack.removeAt(stack.size - 1); val p = stack.last(); val w = root.width.toFloat()
        top.animate().translationX(w).setDuration(380).setInterpolator(Motion.SMOOTH).withEndAction { root.removeView(top); busy = false }.start()
        p.animate().translationX(0f).setDuration(380).setInterpolator(Motion.SMOOTH).start()
    }
    override fun onBackPressed() { if (stack.size > 1) pop() else super.onBackPressed() }
    private fun hideIme() { (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(root.windowToken, 0); currentFocus?.clearFocus() }

    // ---- actions ----
    fun index(): List<Pair<Row, String>> = idx ?: buildIndex().also { idx = it }

    private fun buildIndex(): List<Pair<Row, String>> {
        val out = ArrayList<Pair<Row, String>>(); val seen = HashSet<String>(); val titles = HashSet<String>()
        fun walk(key: String, arg: String?, path: String) {
            if (!seen.add(key + arg)) return
            for (g in PAGES.getValue(key)(this, arg).groups(this)) for (r in g.rows) {
                if (r.type == T.PROFILE) continue
                if (r.type != T.PAGE && r.type != T.VALUE || titles.add(r.title + r.page)) out += r to path
                if (r.type == T.PAGE && r.page != "app") walk(r.page!!, r.arg, "$path › ${r.title}")
            }
        }
        walk("main", null, "Settings")
        return out
    }

    fun open(r: Row) {
        r.run?.let { it(this); return }
        for (i in intents(this, r.go)) {
            if (i.resolveActivity(packageManager) == null) continue
            try { startActivity(i); return } catch (e: Exception) { Log.w("PSET", "${r.title}: $e") }
        }
        runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    fun pick(r: Row) {
        if (r.need != null && !ensure(r.need)) return
        pending = r
        runCatching { startActivityForResult(intents(this, r.go).first(), 7) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, res: Int, d: Intent?) {
        super.onActivityResult(req, res, d)
        if (req == 7 && res == RESULT_OK && d != null) pending?.let { r ->
            val u = d.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI) ?: d.data
            runCatching { r.set(this, u ?: Unit) }
            stack.lastOrNull()?.refresh()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, g: IntArray) { stack.lastOrNull()?.render() }

    /** Special access asked only when first needed. */
    fun ensure(need: String?): Boolean {
        fun ask(msg: String, i: Intent): Boolean {
            AlertDialog.Builder(this, if (th.night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setMessage(msg).setNegativeButton("Not Now", null).setPositiveButton("Allow") { _, _ -> runCatching { startActivity(i) } }.show()
            return false
        }
        return when (need) {
            null -> true
            "write" -> Settings.System.canWrite(this) || ask("To change this, allow Settings to modify system settings (brightness, text size, sounds, screen timeout).", Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            "dnd" -> (getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager).isNotificationPolicyAccessGranted || ask("To change Do Not Disturb or silent mode, allow Settings to access Do Not Disturb.", Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            "loc" -> (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED).also { if (!it) requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION), 1) }
            else -> true
        }
    }

    /** Debug: build every page and log link rows whose first Intent does not resolve. */
    private fun selfCheck() {
        val seen = HashSet<String>(); var apps = 0; var rows = 0; var pages = 0
        fun walk(key: String, arg: String?, path: String) {
            if (!seen.add(key + arg)) return
            if (key == "app" && apps++ > 2) return
            pages++
            runCatching { Screen(this, key, arg, null) }.onFailure { Log.e("PSCHK", "PAGE FAIL $path", it) }
            for (g in PAGES.getValue(key)(this, arg).groups(this)) for (r in g.rows) {
                rows++
                if (r.type == T.PAGE) walk(r.page!!, r.arg, "$path/${r.title}")
                if ((r.type == T.LINK || r.type == T.PICK) && r.run == null) {
                    val n = intents(this, r.go).indexOfFirst { it.resolveActivity(packageManager) != null }
                    if (n != 0) Log.w("PSCHK", "LINK ${if (n < 0) "FALLBACK" else "alt#$n"} $path/${r.title} -> ${r.go.firstOrNull()}")
                }
                if (r.icon.isNotEmpty() && resources.getIdentifier("i_" + r.icon, "drawable", packageName) == 0) Log.w("PSCHK", "NOICON ${r.icon}")
            }
        }
        walk("main", null, "Settings")
        Log.i("PSCHK", "done pages=$pages rows=$rows")
    }

    /** Debug: write screen timeout through the row, read it back, restore. */
    private fun writeTest() {
        val r = PAGES.getValue("display")(this, null).groups(this).flatMap { it.rows }.first { it.title == "Auto-Lock" }
        val o = r.get(this) as Int; r.set(this, 2)
        Log.i("PSCHK", "wtest ${Settings.System.getInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, -1)} idx=${r.get(this)}")
        r.set(this, o); Log.i("PSCHK", "restored ${Settings.System.getInt(contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, -1)}")
    }
}
