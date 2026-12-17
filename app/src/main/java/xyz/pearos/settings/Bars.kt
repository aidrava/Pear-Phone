package xyz.pearos.settings

import android.os.Bundle
import android.provider.Settings
import kotlin.concurrent.thread

/** Status Bar and Navigation pages. Battery and network are drawn by the launcher; the rest is the system's. */
object Bars {
    private fun global(a: A, k: String, def: Int) = Settings.Global.getInt(a.contentResolver, k, def)
    /** Root command, then redraw the page. */
    private fun su(a: A, cmd: String) = thread { Bloat.su(cmd); a.window.decorView.postDelayed({ if (!a.isDestroyed) a.stack.lastOrNull()?.render() }, 600) }

    fun percent() = bar("Battery Percentage", "battery_full", GREEN, "percent", "battery number status bar hide show")
    private fun bar(t: String, i: String, c: Int, key: String, kw: String) =
        toggle(t, i, c, kw, get = { Look.call(it, "style")?.getBoolean(key, true) ?: true }) { a, v -> Look.change(a, "bar", key, Bundle().apply { putBoolean("on", v) }) }

    private fun hidden(a: A) = (Settings.Secure.getString(a.contentResolver, "icon_blacklist") ?: "").split(',').filter { it.isNotBlank() }
    private val clock = toggle("Show Clock", "schedule", GRAY, "time status bar hide", get = { "clock" !in hidden(it) }) { a, v ->
        val l = (hidden(a) - "clock" + if (v) emptyList() else listOf("clock")).filter { it.matches(Regex("[a-z0-9_]+")) }.joinToString(",")
        su(a, if (l.isEmpty()) "settings delete secure icon_blacklist" else "settings put secure icon_blacklist $l")
    }

    val status = Page("Status Bar") { _ -> listOf(
        Group(listOf(percent()), "Battery", "Off: the battery shows its level without the number."),
        Group(listOf(clock, hour24()), "Time"),
        Group(listOf(bar("Network Type", "signal_cellular_alt", GREEN, "network", "4g lte 3g label status bar")), "Network", "The 4G or 3G label, shown while you use mobile data."),
    ) }

    // ---- navigation: one system overlay holds the style, the home bar and the width of the back swipe ----
    private val widths = listOf("_narrow_back", "", "_wide_back", "_extra_wide_back")
    private fun apply(a: A, gestures: Boolean, hint: Boolean, width: Int) {
        val o = if (!gestures) "com.android.internal.systemui.navbar.threebutton"
            else if (hint) "com.android.internal.systemui.navbar.gestural${widths[width]}" else "com.samsung.internal.systemui.navbar.gestural_no_hint${widths[width]}"
        su(a, "settings put global navigation_bar_gesture_while_hidden ${if (gestures) 1 else 0}; settings put global navigation_bar_gesture_hint ${if (hint) 1 else 0}; " +
            "settings put global navigation_bar_back_gesture_sensitivity $width; cmd overlay enable-exclusive --user 0 --category $o")
    }
    private fun gestures(a: A) = Settings.Secure.getInt(a.contentResolver, "navigation_mode", 2) == 2
    private fun hint(a: A) = global(a, "navigation_bar_gesture_hint", 1) == 1
    private fun width(a: A) = global(a, "navigation_bar_back_gesture_sensitivity", 1).coerceIn(0, 3)
    private fun flag(t: String, i: String, kw: String, key: String) =
        toggle(t, i, BLUE, kw, get = { global(it, key, 0) == 1 }) { a, v -> su(a, "settings put global $key ${if (v) 1 else 0}") }

    val navigation = Page("Navigation") { a ->
        val style = Group(listOf(choice("Style", "touch_app", BLUE, "gestures swipe three buttons back home recents", listOf("Gestures", "Buttons"), get = { if (gestures(it)) 0 else 1 }) { x, i ->
            apply(x, i == 0, hint(x), width(x)) }), null, if (gestures(a)) "Swipe up to go home, swipe up and hold for open apps, and swipe in from the left or right edge to go back." else "Back, Home and Recents stay at the bottom of the screen.")
        val more = if (gestures(a)) Group(listOf(
            toggle("Home Bar", "home", BLUE, "line indicator pill hint bottom", get = ::hint) { x, v -> apply(x, true, v, width(x)) },
            choice("Back Swipe Area", "pan_tool", BLUE, "edge sensitivity back gesture", listOf("Narrow", "Default", "Wide", "Widest"), get = ::width) { x, i -> apply(x, true, hint(x), i) },
            flag("Back Swipe While Typing", "keyboard", "keyboard gesture back", "navigation_bar_back_gesture_on_keyboard"),
        ), "Gestures", "Choose a narrower area if going back gets in the way of side menus.")
        else Group(listOf(flag("Back Button on the Left", "pan_tool", "button order swap", "navigationbar_key_order")), "Buttons")
        listOf(style, more, Group(listOf(page("Control Centre", "toggle_on", GRAY, "", "controls"))))
    }
}
