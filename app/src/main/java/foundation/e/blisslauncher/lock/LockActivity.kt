package foundation.e.blisslauncher.lock

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import foundation.e.blisslauncher.R
import foundation.e.blisslauncher.features.notification.NotificationService
import foundation.e.blisslauncher.glass.GlassPainter
import foundation.e.blisslauncher.glass.Motion

/** iOS-style lock screen shown in front of the system keyguard; a PIN is still asked by the system. */
@SuppressLint("ClickableViewAccessibility", "SetTextI18n")
class LockActivity : Activity() {
    private val d by lazy { resources.displayMetrics.density }
    private val guard by lazy { getSystemService(KeyguardManager::class.java) }
    private val camera by lazy { getSystemService(CameraManager::class.java) }
    private lateinit var content: FrameLayout
    private lateinit var cards: LinearLayout
    private var torch = false
    private var leaving = false
    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, on: Boolean) { torch = on; light?.lit = on }
    }
    private var light: Round? = null
    private val present = object : BroadcastReceiver() {
        // Without a PIN, Samsung reports "unlocked" as soon as the screen wakes; ignore that.
        override fun onReceive(c: Context, i: Intent) { if (guard.isDeviceSecure) close() }
    }
    private val changed = Runnable { if (!isDestroyed) fill() }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        alive = true
        setShowWhenLocked(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        content = FrameLayout(this)
        setContentView(Root(this).apply { addView(content, -1, -1) })
        build()
        registerReceiver(present, IntentFilter(Intent.ACTION_USER_PRESENT))
        camera.registerTorchCallback(torchCallback, null)
        NotificationService.sListener = Runnable { runOnUiThread(changed) }
    }

    override fun onResume() {
        super.onResume()
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        leaving = false
        content.translationY = 0f
        content.alpha = 1f
        fill()
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (i.getBooleanExtra("unlock", false)) content.post { unlock() }
    }

    override fun onDestroy() {
        alive = false
        unregisterReceiver(present)
        camera.unregisterTorchCallback(torchCallback)
        NotificationService.sListener = null
        super.onDestroy()
    }

    companion object { @Volatile var alive = false }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = Unit

    private fun close() { alive = false; finish(); overridePendingTransition(0, android.R.anim.fade_out) }

    private fun unlock(then: Intent? = null) {
        if (leaving) return
        leaving = true
        val done = {
            then?.let { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            close()
        }
        if (!guard.isKeyguardLocked) return done()
        guard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = done()
            override fun onDismissCancelled() = back()
            override fun onDismissError() = back()
        })
    }

    private fun back() {
        leaving = false
        content.animate().translationY(0f).alpha(1f).setDuration(480).setInterpolator(Motion.BOUNCY).start()
    }

    private fun px(v: Int) = (v * d).toInt()

    private fun build() {
        fun add(v: View, w: Int, h: Int, g: Int, top: Int = 0, bottom: Int = 0, side: Int = 0) =
            content.addView(v, FrameLayout.LayoutParams(w, h, g).apply {
                topMargin = px(top); bottomMargin = px(bottom); leftMargin = px(side); rightMargin = px(side)
            })
        fun clock(format: String, format24: String, size: Float, face: String) = TextClock(this).apply {
            format12Hour = format; format24Hour = format24
            textSize = size; setTextColor(Color.WHITE); typeface = Typeface.create(face, Typeface.NORMAL)
            includeFontPadding = false; gravity = Gravity.CENTER
            setShadowLayer(6 * d, 0f, d, 0x40000000)
        }
        add(ImageView(this).apply { setImageResource(R.drawable.lock_glyph) }, px(22), px(22), Gravity.TOP or Gravity.CENTER_HORIZONTAL, 44)
        add(clock("EEEE d MMMM", "EEEE d MMMM", 20f, "sans-serif-medium"), -1, -2, Gravity.TOP, 78)
        add(clock("h:mm", "H:mm", 92f, "sans-serif-medium"), -1, -2, Gravity.TOP, 102)
        cards = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.BOTTOM }
        add(cards, -1, -2, Gravity.BOTTOM, 0, 124, 12)
        light = Round(R.drawable.cc_flashlight_on) { runCatching { camera.setTorchMode(camera.cameraIdList[0], !torch) } }
        add(light!!, px(52), px(52), Gravity.BOTTOM or Gravity.START, 0, 48, 44)
        add(Round(R.drawable.cc_photo_camera) {
            startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, px(52), px(52), Gravity.BOTTOM or Gravity.END, 0, 48, 44)
        add(View(this).apply { background = GradientDrawable().apply { cornerRadius = 3 * d; setColor(Color.WHITE) } },
            px(134), px(5), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, 9)
    }

    /** Newest notifications, hidden text when the phone is secured and private content is off. */
    private fun fill() {
        cards.removeAllViews()
        val hide = hidePrivate(this)
        nowPlaying(this)?.let { m -> cards.addView(MediaCard(this, m) { leave { openPlayer(this, m) } }) }
        if (Settings.Secure.getInt(contentResolver, "lock_screen_show_notifications", 1) == 0) return
        visibleNotifications().take(if (cards.childCount > 0) 2 else 4).forEachIndexed { i, n -> cards.addView(card(n, hide), i) }
    }

    private fun card(n: StatusBarNotification, hide: Boolean): View =
        NotificationCard(this, n, hide) { leave { n.notification.contentIntent?.send() } }

    /** Unlocks if needed, runs [then] and closes. */
    private fun leave(then: () -> Unit) {
        if (leaving) return
        leaving = true
        val go = { runCatching(then); close() }
        if (!guard.isKeyguardLocked) return go()
        guard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { go() }
            override fun onDismissCancelled() = back()
            override fun onDismissError() = back()
        })
    }

    /** Follows the finger upwards; a long enough or fast swipe unlocks. */
    private inner class Root(c: Context) : FrameLayout(c) {
        private var y0 = 0f
        private var vt: VelocityTracker? = null
        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) start(e)
            return e.actionMasked == MotionEvent.ACTION_MOVE && y0 - e.rawY > 12 * d
        }
        private fun start(e: MotionEvent) { y0 = e.rawY; vt?.recycle(); vt = VelocityTracker.obtain() }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            vt?.addMovement(e)
            val dy = (e.rawY - y0).coerceAtMost(0f)
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> { content.translationY = dy; content.alpha = 1 + dy / (height * 0.8f) }
                MotionEvent.ACTION_UP -> {
                    vt?.computeCurrentVelocity(1000)
                    if (-dy > height * 0.22f || (dy < -20 * d && (vt?.yVelocity ?: 0f) < -900 * d / 2)) {
                        content.animate().translationY(-height.toFloat()).alpha(0f).setDuration(260).setInterpolator(Motion.SMOOTH).start()
                        unlock()
                    } else back()
                }
                MotionEvent.ACTION_CANCEL -> back()
            }
            return true
        }
    }

    private open inner class Glass(private val radius: Float) : FrameLayout(this@LockActivity) {
        protected val painter = GlassPainter(d).apply { tint = 0x40303038 }
        private val r = RectF()
        init { setWillNotDraw(false) }
        override fun onDraw(c: Canvas) { r.set(0f, 0f, width.toFloat(), height.toFloat()); painter.draw(c, r, radius) }
    }

    private inner class Round(icon: Int, tap: () -> Unit) : Glass(1000f) {
        private val glyph = ImageView(context).apply { setImageResource(icon) }
        var lit = false
            set(v) {
                field = v
                painter.tint = if (v) 0xF2FFFFFF.toInt() else 0x40303038
                glyph.setColorFilter(if (v) 0xFF0A84FF.toInt() else Color.WHITE)
                invalidate()
            }
        init {
            addView(glyph, LayoutParams(px(25), px(25), Gravity.CENTER))
            lit = false
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> v.animate().scaleX(1.18f).scaleY(1.18f).setDuration(140).start()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Motion.release(v)
                }
                false
            }
            setOnClickListener { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); tap() }
        }
    }
}
