package foundation.e.blisslauncher.control

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.wifi.WifiManager
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import foundation.e.blisslauncher.R
import foundation.e.blisslauncher.core.customviews.BlurBackgroundView
import foundation.e.blisslauncher.glass.GlassPainter
import foundation.e.blisslauncher.glass.Motion
import foundation.e.blisslauncher.lock.artOf
import foundation.e.blisslauncher.lock.nowPlaying
import foundation.e.blisslauncher.lock.openPlayer
import kotlin.math.abs

private const val BLUE = 0xFF0A84FF.toInt()

/** System-wide Control Centre: pull down from the top-right edge, follows the finger. */
@SuppressLint("ClickableViewAccessibility", "MissingPermission")
class ControlCenterService : AccessibilityService() {
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    internal val audio by lazy { getSystemService(AudioManager::class.java) }
    internal val wifi by lazy { applicationContext.getSystemService(WifiManager::class.java) }
    internal val notif by lazy { getSystemService(NotificationManager::class.java) }
    internal val camera by lazy { getSystemService(CameraManager::class.java) }
    private val bt: BluetoothAdapter? by lazy { BluetoothAdapter.getDefaultAdapter() }
    private val d by lazy { resources.displayMetrics.density }
    private var strip: StatusIcons? = null
    private var panel: Panel? = null
    private var leftStrip: View? = null
    private var center: NotificationCenter? = null
    internal var torch = false
    private val torchCallback =
        object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(id: String, on: Boolean) {
                torch = on
                panel?.refresh()
            }
        }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) { strip?.ask() }
    override fun onInterrupt() {}

    private fun params(w: Int, h: Int, flags: Int) =
        WindowManager.LayoutParams(
            w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )

    // Puts the lock screen in place while the screen is off, so it is there on wake. Never during a call.
    private val screenOff =
        object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: Intent) {
                if (audio.mode != AudioManager.MODE_NORMAL) return
                if (i.action == Intent.ACTION_SCREEN_ON) return lock()
                panel?.settle(false)
                closeCenter()
                lockNow()
            }
        }

    private fun lockNow() {
        runCatching {
            startActivity(
                Intent(this, foundation.e.blisslauncher.lock.LockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            )
        }
    }

    /** Covers the system's lock screen when ours is not there yet: after a restart or when Android removed it. */
    private fun lock() {
        if (!foundation.e.blisslauncher.lock.LockActivity.alive && audio.mode == AudioManager.MODE_NORMAL &&
            getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) lockNow()
    }

    override fun onServiceConnected() {
        registerReceiver(screenOff, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) })
        lock()
        camera.registerTorchCallback(torchCallback, null)
        val v = StatusIcons(this)
        var startY = 0f
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = e.rawY
                    show()
                }
                MotionEvent.ACTION_MOVE -> panel?.progress = (e.rawY - startY) / (260 * d)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    panel?.settle((panel?.progress ?: 0f) > 0.3f)
            }
            true
        }
        val w = (resources.displayMetrics.widthPixels * 0.34f).toInt()
        wm.addView(
            v,
            params(w, (24 * d).toInt(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).apply {
                gravity = Gravity.TOP or Gravity.END
            }
        )
        strip = v
        val left = View(this)
        var y = 0f
        left.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { y = e.rawY; showCenter() }
                MotionEvent.ACTION_MOVE -> center?.progress = (e.rawY - y) / resources.displayMetrics.heightPixels
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> center?.settle((center?.progress ?: 0f) > 0.18f)
            }
            true
        }
        wm.addView(
            left,
            params((resources.displayMetrics.widthPixels * 0.6f).toInt(), (24 * d).toInt(), WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE).apply {
                gravity = Gravity.TOP or Gravity.START
            }
        )
        leftStrip = left
    }

    private fun showCenter() {
        if (center != null) return
        center = NotificationCenter(this) { closeCenter() }.also {
            wm.addView(it, params(-1, -1, WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED))
        }
    }

    private fun closeCenter() {
        center?.let(wm::removeView)
        center = null
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOff) }
        camera.unregisterTorchCallback(torchCallback)
        strip?.let(wm::removeView)
        leftStrip?.let(wm::removeView)
        closeCenter()
        remove()
        super.onDestroy()
    }

    private fun show() {
        if (panel != null) return
        panel = Panel().also {
            wm.addView(it, params(-1, -1, WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED))
        }
    }

    private fun remove() {
        panel?.let(wm::removeView)
        panel = null
    }

    internal fun open(intent: Intent) {
        panel?.settle(false)
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    internal fun close() { panel?.settle(false) }
    internal fun later(ms: Long, block: ControlCenterService.() -> Unit) { android.os.Handler(mainLooper).postDelayed({ block() }, ms) }
    internal fun write(block: () -> Unit) {
        if (Settings.System.canWrite(this)) block()
        else open(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, android.net.Uri.parse("package:$packageName")))
    }

    private fun key(code: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        panel?.postDelayed({ panel?.refresh() }, 350)
    }

    private inner class Panel : FrameLayout(this@ControlCenterService) {
        private val back = BlurBackgroundView(context, null)
        private val grid = FrameLayout(context)
        private val updates = mutableListOf<() -> Unit>()
        private val margin = 26 * d
        private val gap = 14 * d
        private val unit = (resources.displayMetrics.widthPixels - 2 * margin - 3 * gap) / 4
        private var downY = 0f
        private var dragging = false
        private var anim: ValueAnimator? = null

        var progress = 0f
            set(v) {
                field = v
                val p = v.coerceIn(0f, 1f)
                back.alpha = p
                for (i in 0 until grid.childCount) {
                    val c = grid.getChildAt(i)
                    c.alpha = p
                    // Rows further down lag slightly and settle into place.
                    c.translationY = (v.coerceAtMost(1.25f) - 1) * (c.top * 0.35f + 30 * d)
                    c.scaleX = 0.8f + 0.2f * p
                    c.scaleY = c.scaleX
                }
            }

        init {
            setBackgroundColor(Color.TRANSPARENT)
            isFocusableInTouchMode = true
            addView(back, -1, -1)
            back.foreground = android.graphics.drawable.ColorDrawable(0x73000000)
            addView(grid, -1, -1)
            build()
            progress = 0f
            refresh()
        }

        fun refresh() = updates.forEach { runCatching(it) }

        // Switches done through root and song changes arrive late.
        private val tick = object : Runnable { override fun run() { refresh(); postDelayed(this, 1000) } }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); postDelayed(tick, 1000) }
        override fun onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow() }

        fun settle(open: Boolean) {
            anim?.cancel()
            anim =
                ValueAnimator.ofFloat(progress, if (open) 1f else 0f).apply {
                    duration = if (open) 520 else 320
                    interpolator = if (open) Motion.BOUNCY else Motion.SMOOTH
                    addUpdateListener {
                        progress = it.animatedValue as Float
                        if (!open && it.animatedFraction == 1f) post { remove() }
                    }
                    start()
                }
        }

        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            if (e.keyCode == KeyEvent.KEYCODE_BACK) {
                if (e.action == KeyEvent.ACTION_UP) settle(false)
                return true
            }
            return super.dispatchKeyEvent(e)
        }

        // Swipe up anywhere (except on a slider) or tap empty space to close.
        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                downY = e.rawY
                dragging = false
            }
            return e.actionMasked == MotionEvent.ACTION_MOVE && downY - e.rawY > 14 * d
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val dy = downY - e.rawY
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE ->
                    if (dragging || abs(dy) > 14 * d) {
                        dragging = true
                        progress = 1 - dy / (420 * d)
                    }
                MotionEvent.ACTION_UP -> settle(dragging && progress > 0.8f)
                MotionEvent.ACTION_CANCEL -> settle(true)
            }
            return true
        }

        private fun place(v: View, col: Int, row: Int, w: Int = 1, h: Int = 1) {
            val lp =
                LayoutParams(
                    (unit * w + gap * (w - 1)).toInt(),
                    (unit * h + gap * (h - 1)).toInt()
                )
            lp.leftMargin = (margin + col * (unit + gap)).toInt()
            lp.topMargin = (64 * d + row * (unit + gap)).toInt()
            grid.addView(v, lp)
        }

        private fun button(icon: Int, accent: Int, on: () -> Boolean, long: Intent?, tap: () -> Unit) =
            Toggle(icon, accent).apply {
                updates += { active = on() }
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    tap()
                    postDelayed({ refresh() }, 250)
                }
                long?.let { i -> setOnLongClickListener { open(i); true } }
            }

        private fun build() {
            val net = Glass(34 * d)
            val s = (unit * 0.88f).toInt()
            val cell = ((2 * unit + gap) / 2).toInt()
            listOf(
                button(R.drawable.cc_airplanemode_active, 0xFFFF9F0A.toInt(), { Tiles.airplane(this@ControlCenterService) },
                    Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) { Tiles.setAirplane(!Tiles.airplane(this@ControlCenterService)) },
                button(R.drawable.cc_signal_cellular_alt, 0xFF30D158.toInt(), { Tiles.data(this@ControlCenterService) },
                    Intent(Settings.ACTION_DATA_USAGE_SETTINGS)) { Tiles.setData(!Tiles.data(this@ControlCenterService)) },
                button(R.drawable.cc_wifi, BLUE, { wifi.isWifiEnabled }, Intent(Settings.ACTION_WIFI_SETTINGS)) {
                    @Suppress("DEPRECATION")
                    wifi.isWifiEnabled = !wifi.isWifiEnabled
                    postDelayed({ refresh() }, 1500)
                },
                button(R.drawable.cc_bluetooth, BLUE, { bt?.isEnabled == true }, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) {
                    bt?.let { if (it.isEnabled) it.disable() else it.enable() }
                    postDelayed({ refresh() }, 1500)
                }
            ).forEachIndexed { i, b ->
                net.addView(b, LayoutParams(s, s).apply {
                    leftMargin = i % 2 * cell + (cell - s) / 2
                    topMargin = i / 2 * cell + (cell - s) / 2
                })
            }
            place(net, 0, 0, 2, 2)
            place(mediaTile(), 2, 0, 2, 2)

            // Four buttons beside the sliders, then full rows for as long as the screen has room.
            val rows = ((resources.displayMetrics.heightPixels - 80 * d) / (unit + gap)).toInt()
            foundation.e.blisslauncher.core.Style.tiles(context)
                .mapNotNull { id -> Tiles.all.firstOrNull { it.id == id && it.has(context) } }
                .take(4 + (rows - 4).coerceAtLeast(0) * 4)
                .forEachIndexed { i, t ->
                    val b = button(t.icon, t.accent, { t.on(this@ControlCenterService) }, t.long?.let(::Intent)) { t.tap(this@ControlCenterService) }
                    b.contentDescription = t.name
                    if (i < 4) place(b, i % 2, 2 + i / 2) else place(b, i % 4, 3 + i / 4)
                }

            place(Slider(R.drawable.cc_light_mode,
                { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f }) { v ->
                write {
                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, (v * 255).toInt().coerceAtLeast(2))
                }
            }, 2, 2, 1, 2)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            place(Slider(R.drawable.cc_volume_up,
                { audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat() }) { v ->
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max + 0.5f).toInt(), 0)
            }, 3, 2, 1, 2)

        }

        private var shown = ""

        private fun mediaTile(): View {
            val box = Glass(34 * d)
            fun text(size: Float, color: Int, top: Float) =
                TextView(context).apply {
                    textSize = size
                    setTextColor(color)
                    isSingleLine = true
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    box.addView(this, LayoutParams(-1, -2).apply {
                        topMargin = (top * d).toInt()
                        leftMargin = (16 * d).toInt()
                        rightMargin = leftMargin
                    })
                }
            val art = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 8 * d; setColor(0x33FFFFFF) }
                clipToOutline = true
                box.addView(this, LayoutParams((40 * d).toInt(), (40 * d).toInt()).apply {
                    topMargin = (14 * d).toInt()
                    leftMargin = (16 * d).toInt()
                })
            }
            val title = text(13f, Color.WHITE, 58f)
            val artist = text(12f, 0xB3FFFFFF.toInt(), 75f)
            box.setOnClickListener { nowPlaying(context)?.let { m -> settle(false); openPlayer(context, m) } }
            fun control(icon: Int, g: Int, code: Int) =
                ImageView(context).apply {
                    setImageResource(icon)
                    val p = (6 * d).toInt()
                    setPadding(p, p, p, p)
                    pressable(this)
                    setOnClickListener { key(code) }
                    box.addView(this, LayoutParams((44 * d).toInt(), (44 * d).toInt(), Gravity.BOTTOM or g).apply {
                        bottomMargin = (6 * d).toInt()
                        leftMargin = (6 * d).toInt()
                        rightMargin = leftMargin
                    })
                }
            control(R.drawable.cc_skip_previous, Gravity.START, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            val play = control(R.drawable.cc_play_arrow, Gravity.CENTER_HORIZONTAL, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            control(R.drawable.cc_skip_next, Gravity.END, KeyEvent.KEYCODE_MEDIA_NEXT)
            updates += {
                val m = nowPlaying(context)
                val t = m?.metadata?.description?.title ?: if (m != null) "Playing" else "Not Playing"
                val by = m?.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: m?.metadata?.description?.subtitle ?: ""
                // Covers often arrive a moment after the title.
                val cover = m?.metadata?.let { it.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: it.getBitmap(MediaMetadata.METADATA_KEY_ART) }
                val now = "$t|$by|${m?.packageName}|${cover?.generationId}"
                if (now != shown) {
                    shown = now
                    title.text = t
                    artist.text = by
                    val none = m == null
                    val p = if (none) (9 * d).toInt() else 0
                    art.setPadding(p, p, p, p)
                    if (none) art.setImageResource(R.drawable.cc_music_note) else art.setImageDrawable(artOf(context, m!!))
                }
                play.setImageResource(
                    if (m?.playbackState?.state == PlaybackState.STATE_PLAYING) R.drawable.cc_pause
                    else R.drawable.cc_play_arrow
                )
            }
            return box
        }
    }

    private fun pressable(v: View) =
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(110).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Motion.release(v)
            }
            false
        }

    private open inner class Glass(private val radius: Float) : FrameLayout(this@ControlCenterService) {
        private val painter = GlassPainter(d)
        private val r = RectF()

        init {
            setWillNotDraw(false)
        }

        override fun onDraw(c: Canvas) {
            r.set(0f, 0f, width.toFloat(), height.toFloat())
            painter.draw(c, r, radius)
        }
    }

    private inner class Toggle(icon: Int, private val accent: Int) : Glass(1000f) {
        private val glyph = ImageView(context).apply { setImageResource(icon) }
        private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        var active = false
            set(v) {
                if (field == v) return
                field = v
                if (v) glyph.setColorFilter(accent) else glyph.setColorFilter(Color.WHITE)
                invalidate()
            }

        init {
            pressable(this)
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            if (glyph.parent == null) addView(glyph, LayoutParams((w * 0.46f).toInt(), (w * 0.46f).toInt(), Gravity.CENTER))
            post { requestLayout() }
        }

        override fun onDraw(c: Canvas) {
            if (active) c.drawCircle(width / 2f, height / 2f, width / 2f, disc) else super.onDraw(c)
        }
    }

    private inner class Slider(icon: Int, private val read: () -> Float, private val write: (Float) -> Unit) :
        Glass(28 * d) {
        private var value = read()
        private val fill = Paint().apply { color = 0xF2FFFFFF.toInt() }
        private val glyph = ImageView(context).apply { setImageResource(icon) }

        init {
            clipToOutline = true
            outlineProvider =
                object : ViewOutlineProvider() {
                    override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, 28 * d)
                }
            addView(glyph, LayoutParams((28 * d).toInt(), (28 * d).toInt(), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = (16 * d).toInt()
            })
            tintGlyph()
        }

        private fun tintGlyph() = glyph.setColorFilter(if (value > 0.16f) 0xFF6E6E73.toInt() else Color.WHITE)

        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            c.drawRect(0f, height * (1 - value), width.toFloat(), height.toFloat(), fill)
        }

        private var lastY = 0f
        private var raw = 0f

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent.requestDisallowInterceptTouchEvent(true)
                    lastY = e.rawY
                    raw = value
                    animate().scaleX(1.05f).setDuration(150).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    raw += (lastY - e.rawY) / height
                    lastY = e.rawY
                    value = raw.coerceIn(0f, 1f)
                    // Rubber-band stretch past either end.
                    val over = raw - value
                    pivotY = if (over > 0) height.toFloat() else 0f
                    scaleY = 1 + (abs(over) * 0.12f).coerceAtMost(0.1f)
                    write(value)
                    tintGlyph()
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Motion.release(this)
            }
            return true
        }
    }
}
