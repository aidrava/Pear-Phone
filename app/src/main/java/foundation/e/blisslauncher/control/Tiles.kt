package foundation.e.blisslauncher.control

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.nfc.NfcAdapter
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import foundation.e.blisslauncher.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

private const val BLUE = 0xFF0A84FF.toInt()
private const val GREEN = 0xFF30D158.toInt()
private const val ORANGE = 0xFFFF9F0A.toInt()
private const val RED = 0xFFFF453A.toInt()
private const val INDIGO = 0xFF5E5CE6.toInt()
private typealias S = ControlCenterService

fun root(cmd: String) { thread { runCatching { ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start().run { inputStream.readBytes(); waitFor() } } } }

/** One small Control Centre button. long: settings page opened by a long press. */
class Tile(val id: String, val name: String, val icon: Int, val accent: Int, val long: String? = null,
           val has: (Context) -> Boolean = { true }, val on: (S) -> Boolean = { false }, val tap: (S) -> Unit)

/** Everything the user can put in the Control Centre (Settings → Control Centre). The order lives in core/Style. */
object Tiles {
    private var rec: Process? = null
    private fun glob(s: S, k: String) = Settings.Global.getInt(s.contentResolver, k, 0)
    private fun sys(s: S, k: String) = Settings.System.getInt(s.contentResolver, k, 0)
    private fun dark(s: S) = s.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    private fun hotspot(s: S) = runCatching { s.wifi.javaClass.getMethod("getWifiApState").invoke(s.wifi) as Int in 12..13 }.getOrDefault(false)
    fun airplane(s: S) = glob(s, "airplane_mode_on") == 1
    fun data(s: S) = glob(s, "mobile_data") == 1
    fun setAirplane(v: Boolean) = root("settings put global airplane_mode_on ${if (v) 1 else 0}; am broadcast -a android.intent.action.AIRPLANE_MODE --ez state $v")
    fun setData(v: Boolean) = root("svc data ${if (v) "enable" else "disable"}")

    val all = listOf(
        Tile("rotation", "Rotation Lock", R.drawable.cc_screen_lock_rotation, RED, Settings.ACTION_DISPLAY_SETTINGS, on = { sys(it, Settings.System.ACCELEROMETER_ROTATION) == 0 }) {
            val v = sys(it, Settings.System.ACCELEROMETER_ROTATION)
            it.write { Settings.System.putInt(it.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1 - v) }
        },
        Tile("focus", "Focus", R.drawable.cc_dark_mode, INDIGO, "android.settings.ZEN_MODE_SETTINGS", on = { it.notif.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL }) {
            if (!it.notif.isNotificationPolicyAccessGranted) it.open(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            else it.notif.setInterruptionFilter(
                if (it.notif.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else NotificationManager.INTERRUPTION_FILTER_ALL)
        },
        Tile("torch", "Torch", R.drawable.cc_flashlight_on, BLUE, on = { it.torch }) { runCatching { it.camera.setTorchMode(it.camera.cameraIdList[0], !it.torch) } },
        Tile("silent", "Silent Mode", R.drawable.cc_notifications_off, RED, Settings.ACTION_SOUND_SETTINGS, on = { it.audio.ringerMode != AudioManager.RINGER_MODE_NORMAL }) {
            runCatching { it.audio.ringerMode = if (it.audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL }
        },
        Tile("hotspot", "Personal Hotspot", R.drawable.cc_wifi_tethering, GREEN, "android.settings.TETHER_SETTINGS", on = ::hotspot) {
            root("CLASSPATH=${it.packageCodePath} exec app_process /system/bin ${Tether::class.java.name} ${if (hotspot(it)) "off" else "on"}")
        },
        Tile("dark", "Dark Mode", R.drawable.cc_contrast, INDIGO, Settings.ACTION_DISPLAY_SETTINGS, on = ::dark) { root("cmd uimode night ${if (dark(it)) "no" else "yes"}") },
        Tile("location", "Location", R.drawable.cc_location_on, BLUE, Settings.ACTION_LOCATION_SOURCE_SETTINGS, on = { it.getSystemService(LocationManager::class.java).isLocationEnabled }) {
            root("settings put secure location_mode ${if (it.getSystemService(LocationManager::class.java).isLocationEnabled) 0 else 3}")
        },
        Tile("battery", "Low Power Mode", R.drawable.cc_battery_saver, ORANGE, Intent.ACTION_POWER_USAGE_SUMMARY, on = { it.getSystemService(PowerManager::class.java).isPowerSaveMode }) {
            root("cmd power set-mode ${if (it.getSystemService(PowerManager::class.java).isPowerSaveMode) 0 else 1}")
        },
        Tile("eye", "Blue Light Filter", R.drawable.cc_visibility, ORANGE, Settings.ACTION_DISPLAY_SETTINGS, on = { sys(it, "blue_light_filter") == 1 }) { root("settings put system blue_light_filter ${1 - sys(it, "blue_light_filter")}") },
        Tile("screenshot", "Screenshot", R.drawable.cc_screenshot_region, BLUE) {
            it.close()
            it.later(700) { performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) }
        },
        Tile("record", "Screen Recording", R.drawable.cc_radio_button_checked, RED, on = { rec != null }) { record(it) },
        Tile("timer", "Timer", R.drawable.cc_timer, BLUE) { it.open(Intent(AlarmClock.ACTION_SHOW_TIMERS)) },
        Tile("alarm", "Alarm", R.drawable.cc_alarm, BLUE) { it.open(Intent(AlarmClock.ACTION_SHOW_ALARMS)) },
        Tile("calculator", "Calculator", R.drawable.cc_calculate, BLUE) { it.open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)) },
        Tile("camera", "Camera", R.drawable.cc_photo_camera, BLUE) { it.open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) },
        Tile("settings", "Settings", R.drawable.cc_settings, BLUE) { it.open(Intent(Settings.ACTION_SETTINGS)) },
        Tile("lock", "Lock Screen", R.drawable.cc_lock, BLUE) { it.close(); it.later(350) { performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) } },
        Tile("power", "Power Off", R.drawable.cc_power_settings_new, RED) { it.close(); it.later(350) { performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG) } },
        Tile("cast", "Screen Mirroring", R.drawable.cc_cast, BLUE) { it.open(Intent(Settings.ACTION_CAST_SETTINGS)) },
        Tile("sync", "Auto Sync", R.drawable.cc_sync, GREEN, Settings.ACTION_SYNC_SETTINGS, on = { ContentResolver.getMasterSyncAutomatically() }) {
            ContentResolver.setMasterSyncAutomatically(!ContentResolver.getMasterSyncAutomatically())
        },
        Tile("saver", "Data Saver", R.drawable.cc_data_saver_on, BLUE, Settings.ACTION_DATA_USAGE_SETTINGS, on = ::saver) { root("cmd netpolicy set restrict-background ${!saver(it)}") },
        Tile("nfc", "NFC", R.drawable.cc_nfc, BLUE, Settings.ACTION_NFC_SETTINGS, has = { NfcAdapter.getDefaultAdapter(it) != null }, on = { NfcAdapter.getDefaultAdapter(it)?.isEnabled == true }) {
            root("svc nfc ${if (NfcAdapter.getDefaultAdapter(it)?.isEnabled == true) "disable" else "enable"}")
        },
    )
    val defaults = listOf("rotation", "focus", "torch", "silent", "hotspot", "dark", "location", "battery", "eye", "screenshot", "record", "timer", "calculator", "camera", "settings", "lock")

    fun names(c: Context) = Bundle().apply { all.filter { it.has(c) }.forEach { putString(it.id, it.name) } }

    private fun saver(s: S) = s.getSystemService(ConnectivityManager::class.java).restrictBackgroundStatus != ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED

    /** The system tool stops by itself after three minutes and records no sound. */
    private fun record(s: S) {
        if (rec != null) { root("pkill -2 screenrecord"); return }
        val dir = File(Environment.getExternalStorageDirectory(), "Movies/Screen Recordings")
        val f = File(dir, SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date()) + ".mp4")
        s.close()
        s.later(600) {
            thread {
                runCatching {
                    val p = ProcessBuilder("su", "-c", "mkdir -p '$dir'; screenrecord --time-limit 180 '$f'").redirectErrorStream(true).start()
                    rec = p
                    p.inputStream.readBytes()
                    p.waitFor()
                    MediaScannerConnection.scanFile(s, arrayOf(f.path), null, null)
                }
                rec = null
            }
        }
    }
}
