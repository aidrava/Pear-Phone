package foundation.e.blisslauncher.control

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.view.View
import foundation.e.blisslauncher.R
import foundation.e.blisslauncher.core.Style
import java.io.OutputStream
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.sin

/** iOS-style signal, Wi-Fi and battery, drawn only while BarHelper keeps the system's own icons hidden. */
@SuppressLint("ViewConstructor", "MissingPermission")
class StatusIcons(c: Context) : View(c) {
    private val d = resources.displayMetrics.density
    private val ui = Handler(Looper.getMainLooper())
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val r = RectF()
    private val box = android.graphics.Rect()
    private val wifi = c.applicationContext.getSystemService(WifiManager::class.java)
    private val net = c.getSystemService(ConnectivityManager::class.java)
    private val power = c.getSystemService(PowerManager::class.java)
    private val plane = c.getDrawable(R.drawable.cc_airplanemode_active)!!.mutate()
    private var helper: Process? = null
    private var out: OutputStream? = null
    @Volatile private var stopped = false
    private var held = false
    private var dark = false
    private var full = false
    private var bars = 0
    private var service = false
    private var label = ""
    private var onWifi = false
    private var level = 100
    private var charging = false
    private var tel: TelephonyManager? = null
    private var sub = -2
    private var percent = true
    private var network = true
    private val style = Style.prefs(c)
    private val styled = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k == null || k.startsWith("bar:")) look() }
    private fun look() { percent = Style.bar(context, "percent"); network = Style.bar(context, "network"); postInvalidate() }

    private val phone = object : PhoneStateListener() {
        override fun onSignalStrengthsChanged(s: SignalStrength) { bars = s.level; invalidate() }
        override fun onServiceStateChanged(s: ServiceState) { service = s.state == ServiceState.STATE_IN_SERVICE; invalidate() }
        override fun onDataConnectionStateChanged(state: Int, type: Int) {
            label = if (state != TelephonyManager.DATA_CONNECTED) "" else when (type) {
                TelephonyManager.NETWORK_TYPE_NR -> "5G"
                TelephonyManager.NETWORK_TYPE_LTE, 19 -> "4G"
                TelephonyManager.NETWORK_TYPE_EDGE, TelephonyManager.NETWORK_TYPE_GPRS -> "E"
                TelephonyManager.NETWORK_TYPE_IWLAN, TelephonyManager.NETWORK_TYPE_UNKNOWN -> ""
                else -> "3G"
            }
            invalidate()
        }
    }
    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_BATTERY_CHANGED) {
                level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            }
            listen()
            ask()
            invalidate()
        }
    }
    private val networks = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: Network, k: NetworkCapabilities) {
            val w = k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            if (w != onWifi) { onWifi = w; postInvalidate() }
        }
        override fun onLost(n: Network) { onWifi = false; postInvalidate() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.registerReceiver(rx, IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED); addAction(WifiManager.RSSI_CHANGED_ACTION); addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED); addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            addAction(SubscriptionManager.ACTION_DEFAULT_SUBSCRIPTION_CHANGED)
        })
        net.registerDefaultNetworkCallback(networks)
        style.registerOnSharedPreferenceChangeListener(styled); look()
        listen()
        start()
    }

    override fun onDetachedFromWindow() {
        stopped = true
        context.unregisterReceiver(rx)
        net.unregisterNetworkCallback(networks)
        style.unregisterOnSharedPreferenceChangeListener(styled)
        tel?.listen(phone, PhoneStateListener.LISTEN_NONE)
        runCatching { out?.close() }
        helper?.destroy()
        super.onDetachedFromWindow()
    }

    private fun listen() {
        val s = SubscriptionManager.getDefaultDataSubscriptionId()
        if (s == sub) return
        sub = s
        tel?.listen(phone, PhoneStateListener.LISTEN_NONE)
        tel = context.getSystemService(TelephonyManager::class.java).createForSubscriptionId(s)
        tel?.listen(phone, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or PhoneStateListener.LISTEN_SERVICE_STATE or PhoneStateListener.LISTEN_DATA_CONNECTION_STATE)
    }

    private fun start() = thread(name = "bar-helper") {
        var wait = 5000L
        while (!stopped) {
            runCatching {
                val h = ProcessBuilder("su", "-c", "CLASSPATH=${context.packageCodePath} exec app_process /system/bin ${BarHelper::class.java.name}").start()
                helper = h
                out = h.outputStream
                thread { runCatching { h.errorStream.bufferedReader().forEachLine { } } }
                h.inputStream.bufferedReader().forEachLine { l ->
                    if (l == "held") { wait = 5000L; ui.post { held = true; invalidate(); ask() } }
                    else l.split(' ').takeIf { it.size == 2 }?.let { (f, t) ->
                        val v = f.toLongOrNull(16) ?: 0L
                        ui.post {
                            dark = v and 0x2000L != 0L
                            full = t == "true" || v and 4L != 0L
                            invalidate()
                        }
                    }
                }
            }
            // Helper gone: the system shows its own icons again, so stop drawing ours.
            out = null
            ui.post { held = false; invalidate() }
            if (!stopped) Thread.sleep(wait)
            wait = (wait * 2).coerceAtMost(600000L)
        }
    }

    /** Ask for the current colour now and again after the window animation. */
    fun ask() {
        for (t in longArrayOf(0, 350, 1000)) ui.postDelayed({ out?.let { o -> thread { runCatching { synchronized(o) { o.write(10); o.flush() } } } } }, t)
    }

    private fun paint(on: Boolean) = p.apply { color = if (dark) Color.BLACK else Color.WHITE; alpha = if (on) 255 else 80 }

    override fun onDraw(c: Canvas) {
        if (!held || full) return
        val mid = height / 2f
        var x = width - 13 * d
        x = battery(c, x, mid) - 5 * d
        if (onWifi) x = wifi(c, x, mid) - 5 * d
        else if (network && label.isNotEmpty()) {
            text.textSize = 12 * d; text.color = paint(true).color
            val w = text.measureText(label)
            c.drawText(label, x - w / 2, mid + 4.3f * d, text)
            x -= w + 4 * d
        }
        if (Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1) {
            val s = (15 * d).toInt()
            plane.setTint(paint(true).color)
            plane.setBounds((x - s).toInt(), (mid - s / 2).toInt(), x.toInt(), (mid + s / 2).toInt())
            plane.draw(c)
        } else signal(c, x, mid)
    }

    private fun signal(c: Canvas, right: Float, mid: Float) {
        val w = 3 * d
        val base = mid + 5.5f * d
        for (i in 0..3) {
            val h = floatArrayOf(4f, 6.2f, 8.6f, 11f)[i] * d
            val l = right - (4 - i) * w - (3 - i) * 1.7f * d
            r.set(l, base - h, l + w, base)
            c.drawRoundRect(r, d, d, paint(service && i < bars))
        }
    }

    private fun wifi(c: Canvas, right: Float, mid: Float): Float {
        val lit = WifiManager.calculateSignalLevel(wifi.connectionInfo?.rssi ?: -100, 3)
        val size = 11.6f * d
        val half = size * sin(Math.PI / 4).toFloat()
        val cx = right - half
        val cy = mid + 5.6f * d
        fun ring(a: Float, b: Float, on: Boolean) {
            path.reset()
            r.set(cx - b, cy - b, cx + b, cy + b)
            path.arcTo(r, 225f, 90f, true)
            if (a == 0f) path.lineTo(cx, cy)
            else { r.set(cx - a, cy - a, cx + a, cy + a); path.lineTo(cx + a * cos(-Math.PI / 4).toFloat(), cy + a * sin(-Math.PI / 4).toFloat()); path.arcTo(r, 315f, -90f) }
            path.close()
            c.drawPath(path, paint(on))
        }
        ring(0f, size * 0.34f, true)
        ring(size * 0.46f, size * 0.68f, lit >= 1)
        ring(size * 0.8f, size, lit >= 2)
        return cx - half
    }

    private fun battery(c: Canvas, right: Float, mid: Float): Float {
        val w = 23.5f * d
        val h = 12 * d
        val l = right - w - 2 * d
        r.set(right - 1.4f * d, mid - 2 * d, right, mid + 2 * d)
        c.drawRoundRect(r, d, d, paint(false))
        r.set(l, mid - h / 2, l + w, mid + h / 2)
        path.reset(); path.addRoundRect(r, 3.8f * d, 3.8f * d, Path.Direction.CW)
        c.drawPath(path, paint(false))
        val fill = when { charging -> 0xFF34C759.toInt(); power.isPowerSaveMode -> 0xFFFFCC00.toInt(); level <= 20 -> 0xFFFF3B30.toInt(); else -> paint(true).color }
        val s = c.save()
        c.clipPath(path)
        p.color = fill
        c.drawRect(l, r.top, l + w * level / 100f, r.bottom, p)
        c.restoreToCount(s)
        if (!percent) {
            if (charging) { // bolt
                val x = l + w / 2
                path.reset()
                floatArrayOf(1.2f, -5f, -3.6f, .8f, -.6f, .8f, -1.2f, 5f, 3.6f, -.8f, .6f, -.8f).let { b ->
                    path.moveTo(x + b[0] * d, mid + b[1] * d)
                    for (i in 2 until b.size step 2) path.lineTo(x + b[i] * d, mid + b[i + 1] * d)
                }
                path.close()
                c.drawPath(path, p.apply { color = Color.WHITE })
            }
            return l
        }
        text.textSize = (if (level > 99) 8f else 8.8f) * d
        text.color = if (fill == Color.WHITE || fill == 0xFFFFCC00.toInt()) Color.BLACK else Color.WHITE
        val s2 = level.toString(); text.getTextBounds(s2, 0, s2.length, box)
        c.drawText(s2, l + w / 2, mid - box.exactCenterY(), text) // centre of the digits, not of the line
        return l
    }
}
