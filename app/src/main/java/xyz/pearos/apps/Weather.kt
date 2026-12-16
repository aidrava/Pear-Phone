package xyz.pearos.apps

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.round

/** lat/lon are always rounded to 2 decimals (about 1 km) before they are stored or sent. */
class Place(val name: String, val sub: String, lat: Double, lon: Double, val here: Boolean = false) {
    val lat = round(lat * 100) / 100; val lon = round(lon * 100) / 100
    val key get() = if (here) "here" else String.format(Locale.US, "%.2f_%.2f", lat, lon)
    fun json(): JSONObject = JSONObject().put("n", name).put("s", sub).put("la", lat).put("lo", lon).put("h", here)
    constructor(j: JSONObject) : this(j.getString("n"), j.getString("s"), j.getDouble("la"), j.getDouble("lo"), j.optBoolean("h"))
}
class Hour(val t: Long, val temp: Double, val code: Int, val day: Boolean, val rain: Int, val vis: Double)
class Day(val t: Long, val code: Int, val hi: Double, val lo: Double, val rise: Long, val set: Long, val uv: Double, val rain: Double, val chance: Int)
class Wx(j: JSONObject, val at: Long) {
    val off = j.getInt("utc_offset_seconds")
    private val c = j.getJSONObject("current")
    val temp = c.getDouble("temperature_2m"); val feels = c.optDouble("apparent_temperature"); val hum = c.optInt("relative_humidity_2m"); val day = c.optInt("is_day") == 1; val code = c.optInt("weather_code"); val wind = c.optDouble("wind_speed_10m"); val dir = c.optInt("wind_direction_10m"); val press = c.optDouble("surface_pressure")
    val hours = j.getJSONObject("hourly").let { h -> val t = h.getJSONArray("time"); (0 until t.length()).mapNotNull { i -> if (h.getJSONArray("temperature_2m").isNull(i)) null else Hour(t.getLong(i), h.getJSONArray("temperature_2m").getDouble(i), h.getJSONArray("weather_code").optInt(i), h.getJSONArray("is_day").optInt(i) == 1, h.getJSONArray("precipitation_probability").optInt(i), h.getJSONArray("visibility").optDouble(i)) } }
    val days = j.getJSONObject("daily").let { d ->
        val a = { k: String -> d.getJSONArray(k) }
        val t = a("time")
        (0 until t.length()).mapNotNull { i -> if (a("temperature_2m_max").isNull(i)) null else Day(t.getLong(i), a("weather_code").optInt(i), a("temperature_2m_max").getDouble(i), a("temperature_2m_min").getDouble(i), a("sunrise").optLong(i), a("sunset").optLong(i), a("uv_index_max").optDouble(i, 0.0), a("precipitation_sum").optDouble(i, 0.0), a("precipitation_probability_max").optInt(i)) } }
}

object Weather {
    fun prefs(c: Context) = c.getSharedPreferences("weather", Context.MODE_PRIVATE)
    fun places(c: Context): List<Place> = JSONArray(prefs(c).getString("places", "[]")).let { j -> (0 until j.length()).map { Place(j.getJSONObject(it)) } }
    fun save(c: Context, l: List<Place>) = prefs(c).edit().putString("places", JSONArray(l.map { it.json() }).toString()).apply()
    fun f(c: Context) = prefs(c).getBoolean("f", false)
    fun deg(c: Context, v: Double) = if (v.isNaN()) "–" else "${round(if (f(c)) v * 9 / 5 + 32 else v).toInt()}°"

    /** Blocking. Both requests go to open-meteo.com and carry only the typed name or the rounded coordinates. */
    private fun get(u: String): String { val h = URL(u).openConnection() as HttpURLConnection; h.connectTimeout = 12_000; h.readTimeout = 15_000; h.setRequestProperty("User-Agent", "weather-app")
        try { if (h.responseCode != 200) throw java.io.IOException("The weather service answered with error ${h.responseCode}."); return h.inputStream.bufferedReader().use { it.readText() } } finally { h.disconnect() } }
    fun find(q: String): List<Place> { val j = JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?count=12&format=json&language=${Locale.getDefault().language}&name=" + URLEncoder.encode(q, "UTF-8"))).optJSONArray("results") ?: return emptyList()
        return (0 until j.length()).map { j.getJSONObject(it).run { Place(getString("name"), listOf(optString("admin1"), optString("country")).filter { s -> s.isNotEmpty() }.joinToString(", "), getDouble("latitude"), getDouble("longitude")) } } }
    /** Blocking. Town of the rounded position from the phone's own geocoder (Google); null when there is none. */
    fun city(c: Context, p: Place): String? = runCatching { @Suppress("DEPRECATION") android.location.Geocoder(c, Locale.getDefault()).getFromLocation(p.lat, p.lon, 1)?.firstOrNull()
        ?.run { locality ?: subAdminArea ?: adminArea } }.getOrNull()
    private fun file(c: Context, p: Place) = File(File(c.filesDir, "wx").apply { mkdirs() }, p.key + ".json")
    fun cached(c: Context, p: Place): Wx? = runCatching { val f = file(c, p); if (f.exists()) Wx(JSONObject(f.readText()), f.lastModified()) else null }.getOrNull()
    fun load(c: Context, p: Place): Wx {
        val s = get(String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f", p.lat, p.lon) + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,is_day,weather_code,wind_speed_10m,wind_direction_10m,surface_pressure&hourly=temperature_2m,weather_code,is_day,precipitation_probability,visibility&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_sum,precipitation_probability_max&timezone=auto&forecast_days=10&timeformat=unixtime")
        val w = Wx(JSONObject(s), System.currentTimeMillis()); val f = file(c, p); val t = File(f.path + ".tmp"); t.writeText(s); t.renameTo(f); return w
    }
    fun forget(c: Context, p: Place) { file(c, p).delete() }

    /** WMO code to: 0 clear, 1 partly cloudy, 2 cloudy, 3 fog, 4 rain, 5 snow, 6 thunder */
    fun kind(code: Int) = when (code) { 0, 1 -> 0; 2 -> 1; 3 -> 2; 45, 48 -> 3; in 51..67, in 80..82 -> 4; in 71..77, 85, 86 -> 5; in 95..99 -> 6; else -> 2 }
    fun name(code: Int, day: Boolean = true) = when (code) { 0 -> if (day) "Sunny" else "Clear"; 1 -> if (day) "Mostly Sunny" else "Mostly Clear"; 2 -> "Partly Cloudy"; 3 -> "Cloudy"; 45, 48 -> "Fog"; in 51..57 -> "Drizzle"; 61, 80 -> "Light Rain"; 63, 81 -> "Rain"; 65, 82 -> "Heavy Rain"; 66, 67 -> "Freezing Rain"; in 71..77 -> "Snow"; 85, 86 -> "Snow Showers"; in 95..99 -> "Thunderstorm"; else -> "Cloudy" }
}
