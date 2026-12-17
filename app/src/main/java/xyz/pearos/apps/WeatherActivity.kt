package xyz.pearos.apps

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.Executors
import kotlin.math.round

class WeatherActivity : Base() {
    override val forceDark = true
    override fun accent(night: Boolean) = 0xFF64D2FF.toInt()
    override fun home(): Screen = PlacesScreen(this)
    private val pool = Executors.newFixedThreadPool(2); val h = Handler(Looper.getMainLooper())
    override fun onCreate(s: Bundle?) { super.onCreate(s); val l = Weather.places(this); if (l.isNotEmpty()) push(WxScreen(this, l.find { it.key == Weather.prefs(this).getString("last", "") } ?: l[0]), false) }
    override fun onPause() { super.onPause(); runCatching { WeatherWidget.draw(this) } }
    override fun onDestroy() { pool.shutdownNow(); stopFix(); super.onDestroy() }

    /** Runs [job] off the main thread and reports back on it. */
    fun <T> bg(job: () -> T, done: (Result<T>) -> Unit) { pool.execute { val r = runCatching(job); h.post { if (!isDestroyed) done(r) } } }
    fun why(e: Throwable?) = if (e is java.io.IOException && e.message?.startsWith("The weather") != true) "No connection" else e?.message ?: "Unknown error"

    // ---- location: asked for only when the user taps "My Location" ----
    private var onFix: ((Location?) -> Unit)? = null; private var listener: LocationListener? = null
    private val giveUp = Runnable { fix(null) }
    fun allowed() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun locate(fn: (Location?) -> Unit) { onFix = fn; if (allowed()) startFix() else requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1) }
    override fun onRequestPermissionsResult(q: Int, p: Array<String>, r: IntArray) {
        if (r.isEmpty()) return; if (r[0] == PackageManager.PERMISSION_GRANTED) startFix() else { onFix = null; alert("Location Is Off", if (shouldShowRequestPermissionRationale(p[0])) "Search for a city instead, or tap My Location to allow it." else "Allow location for Weather in Settings, or search for a city.", cancel = false) } }
    private fun startFix() { stopFix(); val m = getSystemService(LocationManager::class.java)
        try { val on = m.getProviders(true); val last = on.mapNotNull { m.getLastKnownLocation(it) }.maxByOrNull { it.time }
            if (last != null && System.currentTimeMillis() - last.time < 30 * 60_000) { fix(last); return }
            val use = on.filter { it != LocationManager.PASSIVE_PROVIDER }; if (use.isEmpty()) { fix(null); return }
            listener = object : LocationListener { override fun onLocationChanged(l: Location) = fix(l); override fun onStatusChanged(s: String?, i: Int, b: Bundle?) {}; override fun onProviderEnabled(s: String) {}; override fun onProviderDisabled(s: String) {} }
            use.forEach { m.requestLocationUpdates(it, 0, 0f, listener!!) }; h.postDelayed(giveUp, 45_000)
        } catch (e: SecurityException) { fix(null) } }
    private fun fix(l: Location?) { stopFix(); val f = onFix; onFix = null; f?.invoke(l) }
    private fun stopFix() { h.removeCallbacks(giveUp); listener?.let { getSystemService(LocationManager::class.java).removeUpdates(it) }; listener = null }
}

class PlacesScreen(val w: WeatherActivity) : Screen(w) {
    private var q = ""; private lateinit var p: Page; private var busy = false; private var n = 0; private val ask = Runnable { search() }
    override fun build(): View {
        p = Page(a, "Weather", this)
        p.right(if (Weather.f(a)) "°F" else "°C") { a.sheet("Units", listOf("Celsius" to false, "Fahrenheit" to true).map { (s, f) -> Base.Act(s, on = Weather.f(a) == f) { Weather.prefs(a).edit().putBoolean("f", f).apply(); a.onConfigurationChanged(a.resources.configuration) } }) }
        p.head.addView(a.search("Search for a city", q) { q = it; w.h.removeCallbacks(ask); n++; if (it.isBlank()) shown() else w.h.postDelayed(ask, 500) }); return p
    }
    private fun search() { val me = ++n; val s = q.trim(); if (s.length < 2) return
        w.bg({ Weather.find(s) }) { r -> if (me != n) return@bg; p.body.removeAllViews()
            r.onSuccess { l -> if (l.isEmpty()) p.body.addView(a.empty("No Results")) else p.body.addView(a.card(l.map { x -> a.row(x.name, x.sub) { a.hideKeyboard(); add(x) } })) }.onFailure { p.body.addView(a.empty(w.why(it))) } } }
    private fun add(x: Place) { val l = Weather.places(a); if (l.none { it.key == x.key }) Weather.save(a, if (x.here) listOf(x) + l else l + x) else if (x.here) Weather.save(a, l.map { if (it.here) x else it }); q = ""; p.head.removeViewAt(0); n++
        p.head.addView(a.search("Search for a city", "") { q = it; w.h.removeCallbacks(ask); n++; if (it.isBlank()) shown() else w.h.postDelayed(ask, 500) }); a.push(WxScreen(w, x)) }
    override fun shown() { if (q.isNotBlank()) return; p.render {
        val l = Weather.places(a)
        if (l.none { it.here }) p.body.addView(a.card(listOf(a.row(if (busy) "Finding Your Location…" else "My Location", "Sent to Open-Meteo rounded to about 1 km", lead = a.icon(R.drawable.i_near_me)) {
            if (!busy) { busy = w.allowed(); if (busy) shown(); w.locate { f -> busy = false; if (f == null) { a.err("Your location could not be found. Check that Location is on, or search for a city."); shown() } else add(Place("My Location", "", f.latitude, f.longitude, true)) } } })))
        for (x in l) { val c = Weather.cached(a, x); val box = FrameLayout(a); if (c != null) box.addView(Still(a, Sky(a, Weather.kind(c.code), c.day)), -1, -1) else box.setBackgroundColor(0xFF2B659F.toInt())
            val line = a.line().apply { setPadding(a.dp(18), a.dp(14), a.dp(18), a.dp(14)); minimumHeight = a.dp(104)
                addView(a.col().apply { addView(a.text(x.name, 23f, Color.WHITE, true, 1)); addView(a.text(if (x.here && x.sub.isEmpty()) "Current position" else x.sub, 14f, 0xCCFFFFFF.toInt(), lines = 1)); if (c != null) addView(a.text(Weather.name(c.code, c.day), 15f, Color.WHITE).apply { setPadding(0, a.dp(10), 0, 0) }) }, LinearLayout.LayoutParams(0, -2, 1f))
                if (c != null) addView(a.col().apply { gravity = Gravity.END; addView(a.text(Weather.deg(a, c.temp), 46f, Color.WHITE).apply { typeface = Typeface.create("sans-serif-light", 0) }); c.days.firstOrNull()?.let { addView(a.text("H:${Weather.deg(a, it.hi)}  L:${Weather.deg(a, it.lo)}", 14f, Color.WHITE)) } }) }
            box.addView(line, -1, -2); box.setOnClickListener { a.push(WxScreen(w, x)) }
            val r = SwipeRow(a, box, listOf(Swipe("Delete", RED) { Weather.save(a, Weather.places(a).filter { it.key != x.key }); Weather.forget(a, x); shown() })); a.clip(r, 18)
            p.body.addView(r, LinearLayout.LayoutParams(-1, -2).apply { setMargins(a.dp(16), a.dp(5), a.dp(16), a.dp(5)) }) }
        p.body.addView(a.note("Weather data by Open-Meteo.com (CC BY 4.0)").apply { setPadding(a.dp(20), a.dp(16), a.dp(20), 0); gravity = Gravity.CENTER })
    } }
}

/** Draws [v] once and never again, so list cards do not animate. */
class Still(a: Base, private val v: View) : View(a) {
    override fun onLayout(c: Boolean, l: Int, t: Int, r: Int, b: Int) { v.measure(MeasureSpec.makeMeasureSpec(r - l, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(b - t, MeasureSpec.EXACTLY)); v.layout(0, 0, r - l, b - t) }
    override fun onDraw(c: android.graphics.Canvas) = v.draw(c)
}

class WxScreen(val w: WeatherActivity, private var place: Place) : Screen(w) {
    private var wx: Wx? = Weather.cached(w, place); private var msg: String? = null; private var loading = false
    private lateinit var root: FrameLayout; private var insT = 0; private var insB = 0
    override fun build(): View { root = object : FrameLayout(a) { override fun onAttachedToWindow() { super.onAttachedToWindow(); requestApplyInsets() }
        override fun onApplyWindowInsets(i: WindowInsets): WindowInsets { if (insT != i.systemWindowInsetTop || insB != i.systemWindowInsetBottom) { insT = i.systemWindowInsetTop; insB = i.systemWindowInsetBottom; post { fill() } }; setPadding(0, 0, 0, 0); return i } }
        root.isClickable = true; fill(); return root }
    override fun shown() { Weather.prefs(a).edit().putString("last", place.key).apply(); if (wx == null || place.here && place.sub.isEmpty() || System.currentTimeMillis() - wx!!.at > 10 * 60_000) load() }
    private fun load() { if (loading) return; loading = true; msg = null
        val go = { w.bg({ if (place.here) Weather.city(a, place)?.let { place = Place(place.name, it, place.lat, place.lon, true) }; Weather.load(a, place) }) { r -> loading = false
            if (place.here) Weather.save(a, Weather.places(a).map { if (it.here) place else it })
             r.onSuccess { wx = it }.onFailure { msg = w.why(it) }; fill() } }
        if (place.here && w.allowed()) w.locate { f -> if (f != null) { place = Place(place.name, place.sub, f.latitude, f.longitude, true); Weather.save(a, Weather.places(a).map { if (it.here) place else it }) }; go() } else go()
        fill() }

    private fun panel(title: String, v: View): View = a.col().apply { background = a.round(0x38102840, 15f); setPadding(a.dp(14), a.dp(10), a.dp(14), a.dp(12)); addView(a.text(title.uppercase(), 12f, 0xB3FFFFFF.toInt(), true)); addView(v) }
    private fun hm(t: Long, x: Wx, min: Boolean) = Instant.ofEpochSecond(t).atOffset(ZoneOffset.ofTotalSeconds(x.off)).let { z -> val m = if (min) ":%02d".format(z.minute) else ""; if (android.text.format.DateFormat.is24HourFormat(a)) "%02d".format(z.hour) + m else "${(z.hour + 11) % 12 + 1}$m ${if (z.hour < 12) "AM" else "PM"}" }

    private var pos = 0
    private fun fill() {
        root.removeAllViews(); val x = wx; val W = Color.WHITE; val dim = 0xB3FFFFFF.toInt(); fun t(s: String, size: Float, c: Int = W, b: Boolean = false) = a.text(s, size, c, b)
        root.addView(Sky(a, if (x == null) 0 else Weather.kind(x.code), x?.day ?: true), -1, -1)
        val c = a.col().apply { setPadding(a.dp(16), insT + a.dp(54), a.dp(16), insB + a.dp(24)) }
        val s = ScrollView(a).apply { isVerticalScrollBarEnabled = false; addView(c); setOnScrollChangeListener { _, _, y, _, _ -> pos = y } }; root.addView(s, -1, -1)
        root.addView(a.icon(R.drawable.i_format_list_bulleted, W).apply { setPadding(a.dp(11), a.dp(11), a.dp(11), a.dp(11)); background = a.round(0x40102840, 99f); contentDescription = "Places"; tap { a.pop(this@WxScreen) } }, FrameLayout.LayoutParams(a.dp(44), a.dp(44), Gravity.TOP or Gravity.END).apply { topMargin = insT + a.dp(6); rightMargin = a.dp(14) })
        fun mid(v: android.widget.TextView) = c.addView(v.apply { gravity = Gravity.CENTER }, -1, -2)
        if (place.here && place.sub.isNotEmpty()) { mid(t(place.name.uppercase(), 12f, W, true)); mid(t(place.sub, 34f)) }
        else { mid(t(place.name, 32f)); if (place.sub.isNotEmpty()) mid(t(place.sub, 15f, dim)) }
        val state = if (loading) "Updating…" else msg?.let { if (x != null) "$it. Showing ${android.text.format.DateUtils.getRelativeTimeSpanString(x.at)}" else it }
        if (x == null) { mid(t(state ?: "", 17f).apply { setPadding(0, a.dp(80), 0, a.dp(16)) }); if (!loading) mid(t("Try Again", 17f, W, true).apply { tap { load() } }); return }
        mid(t(Weather.deg(a, x.temp), 96f).apply { typeface = Typeface.create("sans-serif-thin", 0); includeFontPadding = false }); mid(t(Weather.name(x.code, x.day), 20f))
        val now = System.currentTimeMillis() / 1000; val days = x.days.filter { it.t + 86_400 > now }; val d0 = days.firstOrNull(); d0?.let { mid(t("H:${Weather.deg(a, it.hi)}  L:${Weather.deg(a, it.lo)}", 20f)) }
        mid(t(state ?: "Updated ${hm(x.at / 1000, x, true)}", 13f, dim).apply { setPadding(0, a.dp(6), 0, a.dp(22)); if (msg != null) tap { load() } })
        fun put(v: View) = c.addView(v, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = a.dp(12) })

        val hs = x.hours.filter { it.t + 3600 > now }.take(26); val hl = LinearLayout(a)
        hs.forEachIndexed { i, o -> hl.addView(a.col().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, a.dp(10), 0, 0); addView(t(if (i == 0) "Now" else hm(o.t, x, false), 14f, W, true)); addView(WxIcon(a, Weather.kind(o.code), o.day), LinearLayout.LayoutParams(a.dp(30), a.dp(30)).apply { topMargin = a.dp(8) }); addView(t(if (o.rain >= 20) "${o.rain}%" else "", 12f, 0xFF7FDBFF.toInt(), true)); addView(t(Weather.deg(a, if (i == 0) x.temp else o.temp), 18f).apply { setPadding(a.dp(4), a.dp(2), 0, 0) }) }, LinearLayout.LayoutParams(a.dp(60), -2)) }
        if (hs.isNotEmpty()) put(panel("Hourly forecast", HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(hl) }))

        if (days.isNotEmpty()) { val lo = days.minOf { it.lo }; val hi = days.maxOf { it.hi }; val span = (hi - lo).coerceAtLeast(1.0); val list = a.col()
            days.forEachIndexed { i, o -> if (i > 0) list.addView(View(a).apply { setBackgroundColor(0x26FFFFFF) }, -1, 1)
                list.addView(a.line().apply { minimumHeight = a.dp(50)
                    addView(t(if (i == 0) "Today" else Instant.ofEpochSecond(o.t).atOffset(ZoneOffset.ofTotalSeconds(x.off)).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), 18f, W, true), LinearLayout.LayoutParams(a.dp(62), -2))
                    addView(a.col().apply { gravity = Gravity.CENTER; addView(WxIcon(a, Weather.kind(o.code), true), a.dp(26), a.dp(26)); if (o.chance >= 20) addView(t("${o.chance}%", 11f, 0xFF7FDBFF.toInt(), true)) }, LinearLayout.LayoutParams(a.dp(40), -2))
                    addView(t(Weather.deg(a, o.lo), 17f, dim).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(a.dp(44), -2))
                    addView(TempBar(a, ((o.lo - lo) / span).toFloat(), ((o.hi - lo) / span).toFloat(), if (i == 0) ((x.temp - lo) / span).toFloat() else null, intArrayOf(TempBar.color(o.lo), TempBar.color((o.lo + o.hi) / 2), TempBar.color(o.hi))), LinearLayout.LayoutParams(0, a.dp(14), 1f).apply { leftMargin = a.dp(10); rightMargin = a.dp(6) })
                    addView(t(Weather.deg(a, o.hi), 17f).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(a.dp(40), -2)) }) }
            put(panel("${days.size}-day forecast", list)) }

        fun tile(k: String, v: String, sub: String) = panel(k, a.col().apply { addView(t(v, 28f)); addView(t(sub, 14f, dim).apply { setPadding(0, a.dp(8), 0, 0); minLines = 2 }) })
        val us = Weather.f(a); val vis = hs.firstOrNull()?.vis ?: Double.NaN
        fun n(v: Double, dec: Int = 0) = if (v.isNaN()) "–" else "%.${dec}f".format(v)
        val tiles = ArrayList<View>()
        tiles += tile("Feels like", Weather.deg(a, x.feels), (x.feels - x.temp).let { if (it > 1.5) "Humidity makes it feel warmer." else if (it < -1.5) "Wind makes it feel cooler." else "Similar to the actual temperature." })
        d0?.let { val u = round(it.uv).toInt(); tiles += tile("UV index", "$u", (if (u < 3) "Low" else if (u < 6) "Moderate" else if (u < 8) "High" else if (u < 11) "Very high" else "Extreme") + " at today's peak") }
        tiles += tile("Wind", if (us) "${n(x.wind / 1.609344)} mph" else "${n(x.wind)} km/h", "From the " + listOf("north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west")[((x.dir + 22) / 45) % 8])
        d0?.let { if (it.rise > 0) tiles += if (now < it.rise) tile("Sunrise", hm(it.rise, x, true), "Sunset: ${hm(it.set, x, true)}") else tile("Sunset", hm(it.set, x, true), "Sunrise: ${hm(it.rise, x, true)}") }
        d0?.let { tiles += tile("Rain today", if (us) "${n(it.rain / 25.4, 2)} in" else "${n(it.rain, 1)} mm", "Chance of rain ${it.chance}%") }
        tiles += tile("Humidity", "${x.hum}%", ""); tiles += tile("Visibility", if (us) "${n(vis / 1609.344)} mi" else "${n(vis / 1000)} km", ""); tiles += tile("Pressure", "${n(x.press)} hPa", "At ground level")
        for (r in tiles.chunked(2)) c.addView(LinearLayout(a).apply { r.forEachIndexed { i, v -> addView(v, LinearLayout.LayoutParams(0, -1, 1f).apply { if (i == 1) leftMargin = a.dp(12) }) }; if (r.size == 1) addView(View(a), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = a.dp(12) }) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = a.dp(12) })
        mid(t("Weather data by Open-Meteo.com (CC BY 4.0)", 12f, dim).apply { setPadding(0, a.dp(6), 0, 0); setOnClickListener { a.safe { a.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://open-meteo.com/"))) } } })
        s.post { s.scrollTo(0, pos) }
    }
}
