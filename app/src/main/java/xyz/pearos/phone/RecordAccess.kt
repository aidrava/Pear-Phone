package xyz.pearos.phone

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/** Reads nothing. Android 10+ only lets a non-system app hear the mic during a call if it has an
 *  accessibility service, its own screen is on top and the source is VOICE_RECOGNITION. */
class RecordAccess : AccessibilityService() {
    companion object { @Volatile var on = false }
    override fun onServiceConnected() { on = true }
    override fun onUnbind(i: Intent?): Boolean { on = false; return super.onUnbind(i) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}
