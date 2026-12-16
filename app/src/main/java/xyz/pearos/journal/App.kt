package xyz.pearos.journal

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) { started++ }
            override fun onActivityStopped(a: Activity) { if (--started == 0 && !a.isChangingConfigurations) locked = true }
            override fun onActivityCreated(a: Activity, b: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }
    companion object { var started = 0; var locked = true }
}

fun Activity.authenticate(title: String, ok: () -> Unit, fail: () -> Unit = {}) {
    if (!getSystemService(KeyguardManager::class.java).isDeviceSecure) { Ui.toast(this, "Set a screen lock first"); fail(); return }
    BiometricPrompt.Builder(this).setTitle(title).setDeviceCredentialAllowed(true).build()
        .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) = ok()
            override fun onAuthenticationError(code: Int, msg: CharSequence) = fail()
        })
}

/** Optional app lock: overlay + system biometric/credential prompt after the app was left. */
open class BaseActivity : Activity() {
    private var overlay: FrameLayout? = null
    private var prompting = false

    override fun onResume() {
        super.onResume()
        if (Prefs(this).lock && App.locked) lock() else overlay?.let { (it.parent as ViewGroup).removeView(it); overlay = null }
    }

    private fun lock() {
        if (overlay == null) {
            overlay = FrameLayout(this).apply {
                background = Ui.bg(this@BaseActivity); isClickable = true
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                    addView(Ui.tv(context, "Journal is locked", 22f, bold = true))
                    addView(Ui.glassIcon(context, R.drawable.ic_menu_book, 72f).apply { setOnClickListener { prompt() } },
                        LinearLayout.LayoutParams(Ui.dpi(context, 72f), Ui.dpi(context, 72f)).apply { topMargin = Ui.dpi(context, 24f) })
                }, FrameLayout.LayoutParams(-1, -1))
            }
            addContentView(overlay, ViewGroup.LayoutParams(-1, -1))
        }
        prompt()
    }

    private fun prompt() {
        if (prompting) return
        prompting = true
        authenticate("Unlock Journal", {
            prompting = false; App.locked = false
            overlay?.let { (it.parent as ViewGroup).removeView(it) }; overlay = null
        }, { prompting = false })
    }
}
