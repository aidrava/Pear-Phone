package xyz.pearos.settings

import android.app.ActivityManager
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.telephony.TelephonyManager
import android.text.format.Formatter
import android.view.inputmethod.InputMethodManager
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

typealias A = MainActivity

enum class T { TOGGLE, SLIDER, CHOICE, VALUE, LINK, PAGE, PICK, PROFILE }

/** One row. get: Boolean (toggle) | Float 0..1 (slider) | Int index (choice) | String (others). */
class Row(
    val title: String, val icon: String = "", val color: Int = 0, val kw: String = "", val type: T,
    val get: (A) -> Any? = { null },
    val set: (A, Any) -> Unit = { _, _ -> },
    val opts: List<String> = emptyList(),
    val page: String? = null, val arg: String? = null,
    val go: List<Any> = emptyList(),      // "action" | "pkg/cls" | "launch:pkg" | (A)->Intent?
    val run: ((A) -> Unit)? = null,
    val need: String? = null,             // "write" | "dnd" | "loc": special access asked on first use
    val drawable: ((A) -> Drawable?)? = null,
)
/** view: drawn instead of rows. */
class Group(val rows: List<Row>, val header: String? = null, val footer: String? = null, val view: ((A) -> android.view.View)? = null)
class Page(val title: String, val groups: (A) -> List<Group>)

const val ORANGE = 0xFFFF9500.toInt(); const val BLUE = 0xFF007AFF.toInt(); const val GREEN = 0xFF34C759.toInt()
const val RED = 0xFFFF3B30.toInt(); const val PURPLE = 0xFFAF52DE.toInt(); const val GRAY = 0xFF8E8E93.toInt()
const val INDIGO = 0xFF5856D6.toInt(); const val PINK = 0xFFFF2D55.toInt(); const val TEAL = 0xFF32ADE6.toInt()
const val DGRAY = 0xFF636366.toInt()

fun toggle(t: String, i: String, c: Int, kw: String = "", need: String? = null, get: (A) -> Boolean, set: (A, Boolean) -> Unit) =
    Row(t, i, c, kw, T.TOGGLE, get, { a, v -> set(a, v as Boolean) }, need = need)
fun slider(t: String, i: String, c: Int, kw: String = "", need: String? = null, get: (A) -> Float, set: (A, Float) -> Unit) =
    Row(t, i, c, kw, T.SLIDER, get, { a, v -> set(a, v as Float) }, need = need)
fun choice(t: String, i: String, c: Int, kw: String = "", opts: List<String>, need: String? = null, get: (A) -> Int, set: (A, Int) -> Unit) =
    Row(t, i, c, kw, T.CHOICE, get, { a, v -> set(a, v as Int) }, opts, need = need)
fun value(t: String, kw: String = "", get: (A) -> String) = Row(t, "", 0, kw, T.VALUE, get)
fun link(t: String, i: String = "", c: Int = 0, kw: String = "", v: ((A) -> String)? = null, vararg go: Any) =
    Row(t, i, c, kw, T.LINK, { a -> v?.invoke(a) }, go = go.toList())
fun act(t: String, i: String = "", c: Int = 0, kw: String = "", v: ((A) -> String)? = null, run: (A) -> Unit) =
    Row(t, i, c, kw, T.LINK, { a -> v?.invoke(a) }, run = run)
fun page(t: String, i: String, c: Int, kw: String = "", key: String, arg: String? = null, v: ((A) -> String)? = null) =
    Row(t, i, c, kw, T.PAGE, { a -> v?.invoke(a) }, page = key, arg = arg)
fun ring(t: String, i: String, c: Int, type: Int) = Row(t, i, c, "ringtone sound tone melody", T.PICK,
    { a -> RingtoneManager.getActualDefaultRingtoneUri(a, type)?.let { RingtoneManager.getRingtone(a, it)?.getTitle(a) } ?: "None" },
    { a, v -> RingtoneManager.setActualDefaultRingtoneUri(a, type, v as? Uri) },
    go = listOf { a: A ->
        Intent(RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, type)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, RingtoneManager.getActualDefaultRingtoneUri(a, type))
    }, need = "write")

// ---- system helpers ----
private fun si(a: A, k: String, d: Int) = Settings.System.getInt(a.contentResolver, k, d)
private fun wi(a: A, k: String, v: Int) { Settings.System.putInt(a.contentResolver, k, v) }
private fun onOff(b: Boolean) = if (b) "On" else "Off"
private fun nearest(vals: List<Float>, v: Float) = vals.indices.minByOrNull { abs(vals[it] - v) } ?: 0
private fun wifi(a: A) = a.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
private fun bt(a: A) = BluetoothAdapter.getDefaultAdapter()
private fun audio(a: A) = a.getSystemService(Context.AUDIO_SERVICE) as AudioManager
private fun nm(a: A) = a.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
private fun bat(a: A) = a.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
private fun mem(a: A) = ActivityManager.MemoryInfo().also { (a.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it) }
private fun fs(a: A, n: Long) = Formatter.formatFileSize(a, n)
private fun stat() = StatFs(Environment.getDataDirectory().path)
fun deviceName(a: A) = Settings.Global.getString(a.contentResolver, "device_name") ?: Build.MODEL
private fun volume(t: String, i: String, c: Int, s: Int, kw: String = "") = slider(t, i, c, "volume sound $kw",
    get = { a -> audio(a).let { it.getStreamVolume(s).toFloat() / it.getStreamMaxVolume(s) } },
    set = { a, v -> audio(a).let { it.setStreamVolume(s, (v * it.getStreamMaxVolume(s)).roundToInt(), 0) } })
private fun accCount(a: A) = (Settings.Secure.getString(a.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").split(":").count { it.isNotBlank() }
private fun appLabel(a: A, p: String) = runCatching { a.packageManager.getApplicationInfo(p, 0).loadLabel(a.packageManager).toString() }.getOrDefault(p)

val TIMEOUTS = listOf(15000, 30000, 60000, 120000, 300000, 600000)
val SCALES = listOf(0.85f, 1f, 1.15f, 1.3f)

fun launchables(a: A) = a.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
    .filter { it.activityInfo.packageName != a.packageName }.distinctBy { it.activityInfo.packageName }
    .sortedBy { it.loadLabel(a.packageManager).toString().lowercase() }

fun intents(a: A, specs: List<Any>): List<Intent> = specs.mapNotNull { s ->
    @Suppress("UNCHECKED_CAST")
    when {
        s is String && s.startsWith("launch:") -> a.packageManager.getLaunchIntentForPackage(s.substring(7))
        s is String && '/' in s -> s.split('/').let { Intent().setClassName(it[0], if (it[1].startsWith(".")) it[0] + it[1] else it[1]) }
        s is String -> Intent(s)
        else -> (s as (A) -> Intent?)(a)
    }
}

fun hour24() = toggle("24-Hour Time", "schedule", GRAY, "clock format", "write", { a -> android.text.format.DateFormat.is24HourFormat(a) },
    { a, v -> Settings.System.putString(a.contentResolver, Settings.System.TIME_12_24, if (v) "24" else "12"); kotlin.concurrent.thread { Bloat.su("am broadcast -a android.intent.action.TIME_SET --ei android.intent.extra.TIME_PREF_24_HOUR_FORMAT ${if (v) 1 else 0}") } })

val PAGES: Map<String, (A, String?) -> Page> = mapOf(
    "main" to { _, _ -> Page("Settings") { listOf(
        Group(listOf(Row("", "", 0, "", T.PROFILE, { a -> "Android ${Build.VERSION.RELEASE}  ·  ${Build.MODEL}" }, page = "about", arg = "", opts = listOf("name")))),
        Group(listOf(
            link("Airplane Mode", "airplanemode_active", ORANGE, "flight radios", { a -> onOff(Settings.Global.getInt(a.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1) }, "android.settings.AIRPLANE_MODE_SETTINGS", "android.settings.WIRELESS_SETTINGS"),
            page("Wi-Fi", "wifi", BLUE, "wireless network internet", "wifi", v = { a -> if (!wifi(a).isWifiEnabled) "Off" else wifi(a).connectionInfo?.ssid?.trim('"')?.takeIf { it != "<unknown ssid>" && it.isNotBlank() } ?: "On" }),
            page("Bluetooth", "bluetooth", BLUE, "pair headphones devices", "bluetooth", v = { a -> onOff(bt(a)?.isEnabled == true) }),
            page("Mobile Data", "signal_cellular_alt", GREEN, "cellular sim network roaming", "mobile", v = { a -> (a.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).networkOperatorName.ifBlank { "No SIM" } }),
            page("Hotspot", "wifi_tethering", GREEN, "tethering personal hotspot share internet", "hotspot"),
        )),
        Group(listOf(
            page("Notifications", "notifications", RED, "alerts badges banners", "notifications"),
            page("Sounds & Haptics", "volume_up", PINK, "volume ringtone vibration silent ringer", "sounds"),
            page("Focus", "bedtime", INDIGO, "do not disturb dnd silence", "focus", v = { a -> onOff(nm(a).currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) }),
            page("Screen Time", "hourglass_empty", INDIGO, "digital wellbeing usage limits", "screentime"),
        )),
        Group(listOf(
            page("General", "settings", GRAY, "about update storage language keyboard date time", "general"),
            page("Control Centre", "toggle_on", GRAY, "quick settings shortcuts buttons tiles customise", "controls"),
            page("Status Bar", "battery_full", GRAY, "battery percentage clock 24 hour 12 hour time network icons", "statusbar"),
            page("Navigation", "touch_app", BLUE, "gestures buttons home bar back swipe navigation bar", "navigation"),
            page("Display & Brightness", "brightness_6", BLUE, "screen dark light text size timeout rotation", "display"),
            page("Home Screen", "apps", PURPLE, "launcher home app", "home"),
            page("Wallpaper", "wallpaper", TEAL, "background lock screen image", "wallpaper"),
            page("Accessibility", "accessibility_new", BLUE, "vision hearing talkback magnification", "access", v = { a -> accCount(a).let { if (it == 0) "" else "$it On" } }),
            page("Face ID & Passcode", "face", GREEN, "fingerprint lock screen security biometrics pin password", "passcode"),
            page("Battery", "battery_full", GREEN, "power charge health saver", "battery", v = { a -> "${bat(a)?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)}%" }),
            page("Privacy & Security", "privacy_tip", BLUE, "location permissions tracking", "privacy"),
        )),
        Group(listOf(link("Phone", "phone_android", GREEN, "caller id spam protection block telemarketer silence unknown callers", { _ -> "Caller ID & Spam" },
            { _: A -> Intent().setClassName("xyz.pearos.phone", "xyz.pearos.phone.MainActivity").putExtra("tab", "spam").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }))),
        Group(listOf(page("Apps", "layers", INDIGO, "applications installed app info uninstall", "apps", v = { a -> launchables(a).size.toString() }),
            page("App Icons", "apps", PURPLE, "icon shape circle squircle square corner radius rename name", "icons"),
            page("Hide Apps", "apps", INDIGO, "hidden home screen app library conceal", "hide", v = { a -> Hidden.list(a).size.let { if (it == 0) "" else "$it" } }),
            page("Remove Bloatware", "layers", RED, "bloat uninstall remove preinstalled unwanted junk apps", "bloat", v = { a -> Bloat.count(a).let { if (it == 0) "" else "$it" } }))),
    ) } },

    "wifi" to { _, _ -> Page("Wi-Fi") { a ->
        val w = wifi(a); val on = w.isWifiEnabled
        val nets: List<Row> = when {
            !on -> emptyList()
            a.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ->
                listOf(act("Allow Location to List Networks", "location_on", BLUE) { it.ensure("loc") })
            else -> {
                if (a.topKey == "wifi") w.startScan()
                val cur = w.connectionInfo?.ssid?.trim('"')
                w.scanResults.filter { it.SSID.isNotBlank() }.sortedByDescending { it.level }.distinctBy { it.SSID }.take(25).map {
                    link(it.SSID, if ("WPA" in it.capabilities || "WEP" in it.capabilities) "lock" else "wifi", GRAY, "", { _ -> if (it.SSID == cur) "Connected" else "" }, "android.settings.WIFI_SETTINGS")
                }
            }
        }
        listOf(
            Group(listOf(toggle("Wi-Fi", "wifi", BLUE, "wireless", get = { wifi(it).isWifiEnabled }, set = { a2, v -> wifi(a2).isWifiEnabled = v }))),
            Group(nets, header = if (nets.isEmpty()) null else "Networks"),
            Group(listOf(link("Wi-Fi Settings", "settings", GRAY, "advanced saved networks", null, "android.settings.WIFI_SETTINGS"))),
        ) } },

    "bluetooth" to { _, _ -> Page("Bluetooth") { a ->
        val b = bt(a)
        val devs = if (b?.isEnabled == true) b.bondedDevices.sortedBy { it.name ?: "" }.map {
            link(it.name ?: it.address, "bluetooth", BLUE, "", { _ -> "Paired" }, "android.settings.BLUETOOTH_SETTINGS") } else emptyList()
        listOf(
            Group(listOf(toggle("Bluetooth", "bluetooth", BLUE, "wireless", get = { bt(it)?.isEnabled == true }, set = { _, v -> if (v) bt(a)?.enable() else bt(a)?.disable() })),
                footer = if (b == null) "This device has no Bluetooth." else "Now discoverable as \"${deviceName(a)}\"."),
            Group(devs, header = if (devs.isEmpty()) null else "My Devices"),
            Group(listOf(link("Pair New Device", "bluetooth", BLUE, "connect headphones", null, "android.settings.BLUETOOTH_SETTINGS"))),
        ) } },

    "mobile" to { _, _ -> Page("Mobile Data") { listOf(
        Group(listOf(
            value("Carrier") { a -> (a.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager).networkOperatorName.ifBlank { "No SIM" } },
            value("Connection") { a -> (a.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetworkInfo?.typeName ?: "None" },
        )),
        Group(listOf(
            link("Mobile Data Options", "signal_cellular_alt", GREEN, "roaming data switch", null, "android.settings.DATA_ROAMING_SETTINGS", "android.settings.NETWORK_OPERATOR_SETTINGS", "android.settings.WIRELESS_SETTINGS"),
            link("Data Usage", "storage", GREEN, "limit warning cellular", null, "android.settings.DATA_USAGE_SETTINGS", "android.settings.WIRELESS_SETTINGS"),
            link("SIM Cards", "phone_android", GREEN, "sim dual", null, "com.android.settings/.sim.SimSettings", "android.settings.NETWORK_OPERATOR_SETTINGS", "android.settings.WIRELESS_SETTINGS"),
        ), footer = "Android does not let apps turn mobile data on or off."),
    ) } },

    "hotspot" to { _, _ -> Page("Hotspot") { listOf(Group(listOf(
        link("Personal Hotspot", "wifi_tethering", GREEN, "tether wifi share", null, "com.android.settings/.TetherSettings", "android.settings.TETHER_SETTINGS", "android.settings.WIRELESS_SETTINGS"),
        link("Bluetooth & USB Tethering", "bluetooth", BLUE, "usb tether", null, "com.android.settings/.TetherSettings", "android.settings.WIRELESS_SETTINGS"),
    ))) } },

    "notifications" to { _, _ -> Page("Notifications") { listOf(
        Group(listOf(toggle("Pop-Up Banners", "notifications", RED, "heads up notification appear over screen banner",
            get = { a -> Settings.Global.getInt(a.contentResolver, "heads_up_notifications_enabled", 1) == 1 }) { _, v ->
            kotlin.concurrent.thread { Bloat.su("settings put global heads_up_notifications_enabled ${if (v) 1 else 0}") }
        }), null, "Off: new notifications go to Notification Centre without appearing over the screen. Calls still show."),
        Group(listOf(
            link("App Notifications", "notifications", RED, "banners badges per app", null, "android.settings.ALL_APPS_NOTIFICATION_SETTINGS", "android.settings.NOTIFICATION_SETTINGS", { a: A -> Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", a.packageName) }),
            link("Notification Access", "notifications", RED, "listeners read", null, "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"),
            link("Do Not Disturb Access", "do_not_disturb_on", INDIGO, "dnd policy", { a -> if (nm(a).isNotificationPolicyAccessGranted) "Allowed" else "Not Allowed" }, "android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS"),
        )),
        Group(listOf(link("Lock Screen Notifications", "lock", RED, "show hide sensitive", null, "android.settings.NOTIFICATION_SETTINGS", "android.settings.SECURITY_SETTINGS"))),
    ) } },

    "sounds" to { _, _ -> Page("Sounds & Haptics") { listOf(
        Group(listOf(
            volume("Ringer and Alerts", "vibration", PINK, AudioManager.STREAM_RING, "ring"),
            volume("Media", "music_note", PINK, AudioManager.STREAM_MUSIC, "music video"),
            volume("Alarm", "schedule", PINK, AudioManager.STREAM_ALARM),
            volume("Notifications", "notifications", PINK, AudioManager.STREAM_NOTIFICATION),
        ), header = "Volume"),
        Group(listOf(choice("Ringer Mode", "volume_up", PINK, "silent vibrate ring mute", listOf("Ring", "Vibrate", "Silent"),
            get = { a -> when (audio(a).ringerMode) { AudioManager.RINGER_MODE_NORMAL -> 0; AudioManager.RINGER_MODE_VIBRATE -> 1; else -> 2 } },
            set = { a, i -> if (i < 2 || a.ensure("dnd")) audio(a).ringerMode = intArrayOf(AudioManager.RINGER_MODE_NORMAL, AudioManager.RINGER_MODE_VIBRATE, AudioManager.RINGER_MODE_SILENT)[i] }))),
        Group(listOf(
            ring("Ringtone", "music_note", PINK, RingtoneManager.TYPE_RINGTONE),
            ring("Text Tone", "notifications", PINK, RingtoneManager.TYPE_NOTIFICATION),
            ring("Alarm Tone", "schedule", PINK, RingtoneManager.TYPE_ALARM),
        ), header = "Sounds"),
        Group(listOf(
            toggle("System Haptics", "vibration", PINK, "vibrate touch feedback", "write", { a -> si(a, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1 }, { a, v -> wi(a, Settings.System.HAPTIC_FEEDBACK_ENABLED, if (v) 1 else 0) }),
            toggle("Touch Sounds", "volume_up", PINK, "click tap sound effects", "write", { a -> si(a, Settings.System.SOUND_EFFECTS_ENABLED, 1) == 1 }, { a, v -> wi(a, Settings.System.SOUND_EFFECTS_ENABLED, if (v) 1 else 0) }),
            toggle("Dial Pad Tones", "touch_app", PINK, "keypad tones", "write", { a -> si(a, Settings.System.DTMF_TONE_WHEN_DIALING, 1) == 1 }, { a, v -> wi(a, Settings.System.DTMF_TONE_WHEN_DIALING, if (v) 1 else 0) }),
        ), header = "System Sounds"),
    ) } },

    "focus" to { _, _ -> Page("Focus") { listOf(
        Group(listOf(toggle("Do Not Disturb", "bedtime", INDIGO, "dnd silence quiet", "dnd",
            { a -> nm(a).currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL },
            { a, v -> nm(a).setInterruptionFilter(if (v) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL) })),
            footer = "Priority only while on. Needs Do Not Disturb access."),
        Group(listOf(
            link("Allowed Notifications", "notifications", INDIGO, "exceptions priority", null, "android.settings.ZEN_MODE_PRIORITY_SETTINGS", "android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS"),
            link("Schedules", "schedule", INDIGO, "automatic bedtime sleep", null, "android.settings.ZEN_MODE_AUTOMATION_SETTINGS", "android.settings.ZEN_MODE_PRIORITY_SETTINGS", "android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS"),
        )),
    ) } },

    "screentime" to { _, _ -> Page("Screen Time") { listOf(Group(listOf(
        link("Digital Wellbeing", "hourglass_empty", INDIGO, "usage limits app timers", null, "launch:com.samsung.android.forest", "launch:com.google.android.apps.wellbeing", "android.settings.USAGE_ACCESS_SETTINGS"),
        link("Usage Access", "touch_app", INDIGO, "apps allowed usage data", null, "android.settings.USAGE_ACCESS_SETTINGS"),
        link("Battery Usage", "battery_full", GREEN, "apps drain", null, "android.intent.action.POWER_USAGE_SUMMARY"),
    ))) } },

    "general" to { _, _ -> Page("General") { listOf(
        Group(listOf(
            page("About", "info", GRAY, "model version serial memory", "about"),
            link("Software Update", "system_update", GRAY, "upgrade firmware", { a -> "Android ${Build.VERSION.RELEASE}" }, "android.settings.SYSTEM_UPDATE_SETTINGS", "android.settings.DEVICE_INFO_SETTINGS"),
            page("Storage", "storage", GRAY, "space memory free", "storage", v = { a -> fs(a, stat().availableBytes) + " free" }),
        )),
        Group(listOf(
            page("Date & Time", "schedule", GRAY, "clock timezone 24 hour", "datetime"),
            link("Keyboard", "keyboard", GRAY, "input method typing", { a -> (a.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList.firstOrNull { it.id == Settings.Secure.getString(a.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) }?.loadLabel(a.packageManager)?.toString() ?: "" }, "android.settings.INPUT_METHOD_SETTINGS"),
            link("Language & Region", "language", GRAY, "locale translate", { _ -> Locale.getDefault().displayName }, "android.settings.LOCALE_SETTINGS"),
        )),
    ) } },

    "about" to { _, _ -> Page("About") { listOf(
        Group(listOf(
            value("Name", "device") { a -> deviceName(a) },
            value("Model Name", "galaxy") { Build.MODEL.let { m -> "${Build.MANUFACTURER.replaceFirstChar(Char::uppercase)} $m" } },
            value("Software Version", "android") { a -> "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})" },
            value("Security Patch") { Build.VERSION.SECURITY_PATCH },
            value("Build") { Build.DISPLAY },
        )),
        Group(listOf(
            value("Capacity", "storage") { a -> fs(a, stat().totalBytes) },
            value("Available") { a -> fs(a, stat().availableBytes) },
            value("Memory", "ram") { a -> fs(a, mem(a).totalMem) },
            value("Processor", "chip cpu") { Build.HARDWARE + " · " + Build.SUPPORTED_ABIS.first() },
            value("Display") { a -> a.resources.displayMetrics.let { "${it.widthPixels}×${it.heightPixels} · ${it.densityDpi} dpi" } },
            value("Kernel") { System.getProperty("os.version") ?: "" },
        )),
    ) } },

    "storage" to { _, _ -> Page("Storage") { listOf(
        Group(listOf(
            value("Used") { a -> fs(a, stat().totalBytes - stat().availableBytes) },
            value("Available") { a -> fs(a, stat().availableBytes) },
            value("Total") { a -> fs(a, stat().totalBytes) },
            value("Memory in Use", "ram") { a -> mem(a).let { fs(a, it.totalMem - it.availMem) + " of " + fs(a, it.totalMem) } },
        )),
        Group(listOf(link("Manage Storage", "storage", GRAY, "clean free up space files", null, "android.settings.INTERNAL_STORAGE_SETTINGS", "android.settings.MEMORY_CARD_SETTINGS"))),
    ) } },

    "datetime" to { _, _ -> Page("Date & Time") { listOf(
        Group(listOf(
            hour24(),
            value("Time Zone") { java.util.TimeZone.getDefault().id },
        )),
        Group(listOf(link("Date & Time Settings", "settings", GRAY, "automatic set time zone", null, "android.settings.DATE_SETTINGS"))),
    ) } },

    "display" to { _, _ -> Page("Display & Brightness") { listOf(
        Group(listOf(
            slider("Brightness", "brightness_6", BLUE, "screen light dim", "write", { a -> si(a, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f }, { a, v -> wi(a, Settings.System.SCREEN_BRIGHTNESS, (v * 255).roundToInt().coerceIn(1, 255)) }),
            toggle("Auto-Brightness", "brightness_auto", BLUE, "adaptive automatic", "write", { a -> si(a, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == 1 }, { a, v -> wi(a, Settings.System.SCREEN_BRIGHTNESS_MODE, if (v) 1 else 0) }),
        ), header = "Brightness"),
        Group(listOf(
            choice("Text Size", "text_fields", BLUE, "font scale bigger larger", listOf("Small", "Default", "Large", "Extra Large"), "write",
                { a -> nearest(SCALES, Settings.System.getFloat(a.contentResolver, Settings.System.FONT_SCALE, 1f)) },
                { a, i -> Settings.System.putFloat(a.contentResolver, Settings.System.FONT_SCALE, SCALES[i]) }),
            choice("Auto-Lock", "timer", BLUE, "screen timeout sleep off", listOf("15 Seconds", "30 Seconds", "1 Minute", "2 Minutes", "5 Minutes", "10 Minutes"), "write",
                { a -> TIMEOUTS.indexOf(si(a, Settings.System.SCREEN_OFF_TIMEOUT, 30000)) },
                { a, i -> wi(a, Settings.System.SCREEN_OFF_TIMEOUT, TIMEOUTS[i]) }),
            toggle("Portrait Orientation Lock", "screen_rotation", BLUE, "rotation auto rotate", "write", { a -> si(a, Settings.System.ACCELEROMETER_ROTATION, 1) == 0 }, { a, v -> wi(a, Settings.System.ACCELEROMETER_ROTATION, if (v) 0 else 1) }),
        )),
        Group(listOf(link("Dark Mode & More", "bedtime", BLUE, "appearance night theme blue light", null, "android.settings.DISPLAY_SETTINGS"))),
    ) } },

    "home" to { _, _ -> Page("Home Screen") { listOf(Group(listOf(
        link("Home App", "home", PURPLE, "launcher default", { a -> a.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.loadLabel(a.packageManager)?.toString() ?: "" }, "android.settings.HOME_SETTINGS", "android.settings.MANAGE_DEFAULT_APPS_SETTINGS"),
        page("Wallpaper", "wallpaper", TEAL, "background", "wallpaper"),
        page("App Library", "apps", PURPLE, "all apps drawer", "apps"),
        link("Notification Badges", "notifications", RED, "dots icon badges", null, "android.settings.NOTIFICATION_SETTINGS"),
    ))) } },

    "wallpaper" to { _, _ -> Page("Wallpaper") { listOf(Group(listOf(
        link("Choose New Wallpaper", "wallpaper", TEAL, "photo image background", null, "android.intent.action.SET_WALLPAPER"),
        link("Live Wallpapers", "layers", TEAL, "animated", null, "android.service.wallpaper.LIVE_WALLPAPER_CHOOSER"),
        link("Themes", "wallpaper", PINK, "samsung galaxy themes", null, "launch:com.samsung.android.themestore", "android.settings.DISPLAY_SETTINGS"),
    )), Group(emptyList(), "Collection", view = Walls::grid)) } },

    "access" to { _, _ -> Page("Accessibility") { listOf(
        Group(listOf(
            link("Accessibility Services", "accessibility_new", BLUE, "talkback screen reader services", { a -> accCount(a).let { if (it == 0) "Off" else "$it On" } }, "android.settings.ACCESSIBILITY_SETTINGS"),
            link("Captions", "closed_caption", BLUE, "subtitles", null, "android.settings.CAPTIONING_SETTINGS", "android.settings.ACCESSIBILITY_SETTINGS"),
            link("Colour Inversion", "invert_colors", BLUE, "negative", null, "android.settings.COLOR_INVERSION_SETTINGS", "android.settings.ACCESSIBILITY_SETTINGS"),
            link("Colour Correction", "invert_colors", BLUE, "colour blind daltonizer", null, "android.settings.COLOR_CORRECTION_SETTINGS", "android.settings.ACCESSIBILITY_SETTINGS"),
        )),
        Group(listOf(link("Text Size", "text_fields", BLUE, "font", null, "android.settings.DISPLAY_SETTINGS"))),
    ) } },

    "passcode" to { _, _ -> Page("Face ID & Passcode") { listOf(
        Group(listOf(
            link("Screen Lock", "lock", GREEN, "passcode pin pattern password", null, "android.app.action.SET_NEW_PASSWORD", "android.settings.SECURITY_SETTINGS"),
            link("Biometrics", "face", GREEN, "face recognition fingerprint", null, "android.settings.FINGERPRINT_ENROLL", "android.settings.SECURITY_SETTINGS"),
            link("Smart Lock", "fingerprint", GREEN, "trusted places devices", null, "android.settings.SECURITY_SETTINGS"),
        )),
        Group(listOf(link("Security Settings", "shield", GREEN, "encryption device admin", null, "android.settings.SECURITY_SETTINGS"))),
    ) } },

    "battery" to { _, _ -> Page("Battery") { listOf(
        Group(listOf(Bars.percent())),
        Group(listOf(
            value("Charge") { a -> "${bat(a)?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0)}%" },
            value("State") { a -> when (bat(a)?.getIntExtra(BatteryManager.EXTRA_STATUS, 0)) { BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"; BatteryManager.BATTERY_STATUS_FULL -> "Full"; BatteryManager.BATTERY_STATUS_DISCHARGING -> "On Battery"; else -> "Not Charging" } },
            value("Health") { a -> when (bat(a)?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) { BatteryManager.BATTERY_HEALTH_GOOD -> "Good"; BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheated"; BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"; BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"; BatteryManager.BATTERY_HEALTH_COLD -> "Cold"; else -> "Unknown" } },
            value("Temperature") { a -> "%.1f °C".format((bat(a)?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f) },
            value("Voltage") { a -> "%.2f V".format((bat(a)?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000f) },
            value("Technology") { a -> bat(a)?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "" },
        )),
        Group(listOf(
            link("Battery Usage", "battery_full", GREEN, "apps drain", null, "android.intent.action.POWER_USAGE_SUMMARY", "android.settings.BATTERY_SAVER_SETTINGS"),
            link("Low Power Mode", "battery_full", ORANGE, "battery saver", { a -> onOff((a.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isPowerSaveMode) }, "android.settings.BATTERY_SAVER_SETTINGS"),
        )),
    ) } },

    "privacy" to { _, _ -> Page("Privacy & Security") { listOf(
        Group(listOf(
            link("Location Services", "location_on", BLUE, "gps", { a -> onOff((a.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager).isLocationEnabled) }, "android.settings.LOCATION_SOURCE_SETTINGS"),
            link("App Permissions", "shield", BLUE, "camera microphone contacts access", null, "android.intent.action.MANAGE_PERMISSIONS", "android.settings.PRIVACY_SETTINGS"),
            link("Privacy", "privacy_tip", BLUE, "ads data", null, "android.settings.PRIVACY_SETTINGS", "android.settings.SECURITY_SETTINGS"),
        )),
        Group(listOf(
            link("Usage Access", "touch_app", BLUE, "", null, "android.settings.USAGE_ACCESS_SETTINGS"),
            link("Install Unknown Apps", "system_update", BLUE, "sideload sources", null, "android.settings.MANAGE_UNKNOWN_APP_SOURCES", "android.settings.SECURITY_SETTINGS"),
            link("Modify System Settings", "settings", BLUE, "write settings", { a -> if (Settings.System.canWrite(a)) "Allowed" else "Not Allowed" }, { a: A -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${a.packageName}")) }),
            link("Device Admin Apps", "lock", BLUE, "", null, "android.settings.DEVICE_ADMIN_SETTINGS", "com.android.settings/.DeviceAdminSettings", "android.settings.SECURITY_SETTINGS"),
        )),
    ) } },

    "hide" to { _, _ -> Hidden.page },
    "statusbar" to { _, _ -> Bars.status },
    "navigation" to { _, _ -> Bars.navigation },
    "icons" to { _, _ -> Look.icons },
    "icon" to { a, p -> Look.app(a, p ?: "") },
    "iconsets" to { _, p -> Sets.page(p ?: "") },
    "iconfrom" to { _, p -> Look.from(p ?: "") },
    "controls" to { _, _ -> Look.controls(link("Access", "toggle_on", GRAY, "quick settings shortcuts accessibility service pear", { a -> if ((Settings.Secure.getString(a.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").contains("pear", true)) "On" else "Off" }, "android.settings.ACCESSIBILITY_SETTINGS")) },

    "bloat" to { _, _ -> Bloat.page },

    "apps" to { _, _ -> Page("Apps") { a -> listOf(Group(launchables(a).map { ri ->
        val p = ri.activityInfo.packageName
        Row(ri.loadLabel(a.packageManager).toString(), "", 0, p, T.PAGE, page = "app", arg = p, drawable = { ri.loadIcon(it.packageManager) })
    })) } },

    "app" to { a0, p -> Page(appLabel(a0, p ?: "")) { a ->
        val pm = a.packageManager; val pkg = p ?: ""
        val pi = runCatching { pm.getPackageInfo(pkg, 0) }.getOrNull()
        listOf(
            Group(listOf(Row(appLabel(a, pkg), "", 0, "", T.PROFILE, { pkg + (pi?.versionName?.let { "  ·  v$it" } ?: "") }, drawable = { runCatching { pm.getApplicationIcon(pkg) }.getOrNull() }))),
            Group(listOf(
                link("Open", "apps", BLUE, "launch start", null, "launch:$pkg"),
                link("Notifications", "notifications", RED, "banners", null, { _: A -> Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", pkg) }),
                link("App Info & Permissions", "info", GRAY, "storage force stop permissions", null, { _: A -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")) }),
            )),
            Group(listOfNotNull(Bloat.deleteRow(a, pkg)).ifEmpty { listOf(value("Delete App") { "Needed by the phone" }) }),
            Group(listOf(value("Package") { pkg }, value("Version") { pi?.versionName ?: "" })),
        ) } },
)
