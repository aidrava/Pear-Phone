package xyz.pearos.compass

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.hardware.*
import android.location.*
import android.os.Bundle
import android.view.*
import android.widget.*
import kotlin.math.*

class MainActivity : Base() {
    override val forceDark = true
    override fun accent(night: Boolean) = ORANGE
    override fun home(): Screen = CompassScreen(this)
    override fun onCreate(s: Bundle?) { super.onCreate(s); if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1) }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { stack.lastOrNull()?.let { it.hidden(); it.shown() } }
}

fun deg(a: Float) = ((a % 360f) + 360f) % 360f
fun letter(d: Float) = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[((deg(d) + 22.5f) / 45f).toInt() % 8]
fun dms(v: Double, pos: String, neg: String): String { val a = abs(v); val d = a.toInt(); val m = ((a - d) * 60).toInt(); val s = ((a - d) * 60 - m) * 60; return "%d°%02d′%02d″ %s".format(d, m, s.toInt(), if (v >= 0) pos else neg) }

class Dial(val a: Base) : View(a) {
    var az = 0f; var lock: Float? = null; var ok = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val d = a.dp(1f)
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = min(cx, cy) - 14 * d
        p.style = Paint.Style.STROKE; p.strokeWidth = 1 * d; p.color = 0xFF2C2C2E.toInt(); c.drawCircle(cx, cy, r, p)
        c.save(); c.rotate(-az, cx, cy)
        for (i in 0 until 360 step 2) {
            val major = i % 90 == 0; val mid = i % 30 == 0; val ten = i % 10 == 0
            p.color = if (i == 0) RED else if (mid || ten) Color.WHITE else 0xFF636366.toInt(); p.strokeWidth = (if (mid) 2f else 1f) * d
            c.save(); c.rotate(i.toFloat(), cx, cy)
            c.drawLine(cx, cy - r, cx, cy - r + (if (mid) 16 else if (ten) 11 else 6) * d, p)
            if (mid && !major) { p.style = Paint.Style.FILL; p.textSize = 14 * d; p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.strokeWidth = 0f
                c.drawText("$i", cx, cy - r + 38 * d, p); p.style = Paint.Style.STROKE }
            c.restore()
        }
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 30 * d; p.typeface = Typeface.DEFAULT_BOLD
        for ((i, s) in listOf("N", "E", "S", "W").withIndex()) {
            p.color = if (i == 0) RED else Color.WHITE
            c.save(); c.rotate(i * 90f, cx, cy); c.drawText(s, cx, cy - r + 72 * d, p); c.restore()
        }
        lock?.let { l -> p.color = ORANGE; p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; c.save(); c.rotate(l, cx, cy); c.drawLine(cx, cy - r - 6 * d, cx, cy - r + 22 * d, p); c.restore() }
        c.restore()
        p.style = Paint.Style.FILL; p.color = Color.WHITE; p.typeface = Typeface.DEFAULT
        val t = Path().apply { moveTo(cx, cy - r - 12 * d); lineTo(cx - 8 * d, cy - r + 6 * d); lineTo(cx + 8 * d, cy - r + 6 * d); close() }; if (ok) c.drawPath(t, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1 * d; p.color = 0xFF8E8E93.toInt(); c.drawLine(cx - 10 * d, cy, cx + 10 * d, cy, p); c.drawLine(cx, cy - 10 * d, cx, cy + 10 * d, p)
    }
}

class Bubble(val a: Base) : View(a) {
    var bx0 = 0f; var by0 = 0f; var flat = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val d = a.dp(1f)
    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = min(cx, cy) - 14 * d
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = 0xFF48484A.toInt()
        c.drawCircle(cx, cy, r, p); c.drawCircle(cx, cy, r * 0.5f, p); c.drawCircle(cx, cy, 14 * d, p)
        c.drawLine(cx - r, cy, cx + r, cy, p); c.drawLine(cx, cy - r, cx, cy + r, p)
        val k = r / 25f; var bx = bx0 * k; var by = by0 * k; val m = hypot(bx, by); if (m > r - 18 * d) { bx *= (r - 18 * d) / m; by *= (r - 18 * d) / m }
        p.style = Paint.Style.FILL; p.color = if (flat) GREEN else ORANGE; p.alpha = 220; c.drawCircle(cx + bx, cy + by, 18 * d, p)
    }
}

class CompassScreen(a: Base) : Screen(a), SensorEventListener {
    private val sm = a.getSystemService(SensorManager::class.java); private val lm = a.getSystemService(LocationManager::class.java)
    private val hasMag = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) != null && sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
    private var page = if (hasMag) 0 else 1
    private lateinit var dial: Dial; private lateinit var bub: Bubble
    private lateinit var big: TextView; private lateinit var sub: TextView; private lateinit var coord: TextView; private lateinit var lvl: TextView
    private lateinit var c0: View; private lateinit var c1: View; private lateinit var dots: TextView
    private val acc = FloatArray(3); private val mag = FloatArray(3); private var haveA = false; private var haveM = false
    private var az = 0f; private var loc: Location? = null; private var decl = 0f; private var lock: Float? = null; private var lastDraw = 0L
    private val ll = object : LocationListener { override fun onLocationChanged(l: Location) { loc = l; decl = GeomagneticField(l.latitude.toFloat(), l.longitude.toFloat(), l.altitude.toFloat(), System.currentTimeMillis()).declination; info() }
        override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}; override fun onProviderEnabled(p: String) {}; override fun onProviderDisabled(p: String) {} }

    override fun build(): View {
        val FL = FrameLayout(a).apply { setBackgroundColor(Color.BLACK) }
        dial = Dial(a); big = a.text("", 52f, bold = true).apply { gravity = Gravity.CENTER }; sub = a.text("", 15f, a.th.sec).apply { gravity = Gravity.CENTER }
        coord = a.text("", 15f, a.th.sec).apply { gravity = Gravity.CENTER }
        c0 = a.col().apply { gravity = Gravity.CENTER_HORIZONTAL
            addView(big, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(56) }); addView(sub)
            addView(dial, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = a.dp(8) }); addView(coord, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = a.dp(48); leftMargin = a.dp(20); rightMargin = a.dp(20) }) }
        bub = Bubble(a); lvl = a.text("", 52f, bold = true).apply { gravity = Gravity.CENTER }
        c1 = a.col().apply { gravity = Gravity.CENTER_HORIZONTAL
            addView(lvl, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(56) })
            addView(a.text("Level", 15f, a.th.sec).apply { gravity = Gravity.CENTER })
            addView(bub, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = a.dp(8); bottomMargin = a.dp(60) }) }
        dots = a.text("", 14f).apply { gravity = Gravity.CENTER }
        val notice = a.text("This phone has no magnetic sensor, so the compass is not available. The level still works.", 14f, a.th.sec).apply { gravity = Gravity.CENTER; setPadding(a.dp(30), 0, a.dp(30), 0) }
        FL.addView(c0, -1, -1); FL.addView(c1, -1, -1)
        if (!hasMag) (c1 as LinearLayout).addView(notice, 2, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(10) })
        FL.addView(dots, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = a.dp(26) })
        dial.setOnClickListener { lock = if (lock == null) az else null; dial.lock = lock; refresh() }
        val gd = GestureDetector(a, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean { if (abs(vx) > abs(vy) && abs(vx) > 600 && hasMag) { go(if (vx < 0) 1 else 0); return true }; return false } })
        FL.setOnTouchListener { _, e -> gd.onTouchEvent(e); true }
        dial.setOnTouchListener { _, e -> gd.onTouchEvent(e); false }
        FL.setOnApplyWindowInsetsListener { _, i -> c0.setPadding(0, i.systemWindowInsetTop, 0, i.systemWindowInsetBottom); c1.setPadding(0, i.systemWindowInsetTop, 0, i.systemWindowInsetBottom); i }
        dial.lock = lock; go(page); return FL
    }

    private fun go(p: Int) { page = p; c0.visibility = if (p == 0) View.VISIBLE else View.GONE; c1.visibility = if (p == 1) View.VISIBLE else View.GONE
        dots.text = if (hasMag) (if (p == 0) "●  ○" else "○  ●") else ""; dots.setTextColor(0xFFC7C7CC.toInt()); refresh() }

    override fun shown() {
        sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        if (a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) try {
            for (pr in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) if (lm.isProviderEnabled(pr)) { lm.requestLocationUpdates(pr, 5000, 5f, ll); lm.getLastKnownLocation(pr)?.let { if (loc == null) ll.onLocationChanged(it) } }
        } catch (_: SecurityException) {}
        info()
    }
    override fun hidden() { sm.unregisterListener(this); lm.removeUpdates(ll) }

    private fun info() {
        if (!::coord.isInitialized) return
        val l = loc
        coord.text = if (l == null) "Location not available" else "${dms(l.latitude, "N", "S")}  ${dms(l.longitude, "E", "W")}\n" +
            (if (l.hasAltitude()) "Elevation ${l.altitude.roundToInt()} m" else "Elevation not available")
    }

    override fun onAccuracyChanged(s: Sensor, x: Int) {}
    override fun onSensorChanged(e: SensorEvent) {
        val t = if (e.sensor.type == Sensor.TYPE_ACCELEROMETER) { haveA = true; acc } else { haveM = true; mag }
        for (i in 0..2) t[i] += 0.12f * (e.values[i] - t[i])
        val n = System.currentTimeMillis(); if (n - lastDraw < 33) return; lastDraw = n
        if (haveA && haveM) { val R = FloatArray(9); val o = FloatArray(3)
            if (SensorManager.getRotationMatrix(R, null, acc, mag)) { SensorManager.getOrientation(R, o)
                val target = deg(Math.toDegrees(o[0].toDouble()).toFloat() + decl); var dd = target - az; if (dd > 180) dd -= 360f; if (dd < -180) dd += 360f; az = deg(az + dd * 0.35f) } }
        refresh()
    }

    private fun refresh() {
        if (!::dial.isInitialized) return
        val g = hypot(acc[0], hypot(acc[1], acc[2])).coerceAtLeast(0.1f)
        val pitch = Math.toDegrees(asin((acc[1] / g).toDouble().coerceIn(-1.0, 1.0))).toFloat(); val roll = Math.toDegrees(asin((acc[0] / g).toDouble().coerceIn(-1.0, 1.0))).toFloat()
        val flat = abs(pitch) < 1f && abs(roll) < 1f
        if (page == 0) { dial.az = az; dial.invalidate(); big.text = "${az.roundToInt() % 360}° ${letter(az)}"
            val head = if (loc != null) "True north" else "Magnetic north"
            sub.text = lock?.let { "$head · locked ${it.roundToInt() % 360}° · off ${((az - it + 540) % 360 - 180).roundToInt()}°" } ?: "$head · tap to lock"
        } else { bub.bx0 = -roll; bub.by0 = pitch; bub.flat = flat; bub.invalidate(); lvl.text = if (flat) "0°" else "${max(abs(pitch), abs(roll)).roundToInt()}°" }
    }
}
