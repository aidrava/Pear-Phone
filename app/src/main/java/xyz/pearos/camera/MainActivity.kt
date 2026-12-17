package xyz.pearos.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Size
import android.util.TypedValue
import android.view.*
import android.widget.*
import androidx.camera.core.*
import androidx.camera.core.Camera
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.core.resolutionselector.*
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import android.provider.Settings
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

/** Flat round button; yellow glyph while its feature is on. */
class GlassButton(c: Context, icon: Int?) : ImageView(c) {
    init { icon?.let { setImageResource(it) }; setColorFilter(Color.WHITE); scaleType = ScaleType.CENTER; background = round(0x66303034, 99f * resources.displayMetrics.density) }
    var lit = false; set(v) { field = v; setColorFilter(if (v) YEL else Color.WHITE) }
}

class Shutter(c: Context) : View(c) {
    var rec = false; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var video = false
    override fun onDraw(c: Canvas) {
        val r = width / 2f; val d = resources.displayMetrics.density
        p.style = Paint.Style.STROKE; p.strokeWidth = 4 * d; p.color = Color.WHITE
        c.drawCircle(r, r, r - 2 * d, p)
        p.style = Paint.Style.FILL; p.color = if (video) 0xFFFF3B30.toInt() else Color.WHITE
        if (rec) c.drawRoundRect(r - 14 * d, r - 14 * d, r + 14 * d, r + 14 * d, 6 * d, 6 * d, p) else c.drawCircle(r, r, r - 8 * d, p)
    }
}

class MainActivity : AppCompatActivity() {
    private val d by lazy { resources.displayMetrics.density }
    private fun dp(v: Int) = (v * d).toInt()
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var pv: PreviewView
    private lateinit var guide: GuideView
    private lateinit var frame: FrameLayout
    private lateinit var shutter: Shutter
    private lateinit var thumb: ImageView
    private lateinit var modes: List<TextView>
    private lateinit var flashBtn: GlassButton
    private lateinit var panel: LookPanel; private lateinit var mrow: View
    private lateinit var offChips: LinearLayout; private lateinit var gBtn: GlassButton; private lateinit var tBtn: GlassButton
    private lateinit var hist: Histogram; private lateinit var zooms: List<TextView>; private lateinit var recTime: TextView
    private lateinit var focus: View
    private lateinit var expo: SeekBar
    private lateinit var lockLbl: TextView
    private lateinit var count: TextView
    private lateinit var chipTimer: TextView; private lateinit var chipAspect: TextView; private lateinit var chipExt: TextView
    private var provider: ProcessCameraProvider? = null
    private var extMgr: ExtensionsManager? = null
    private var extModes = listOf<Int>()
    private var extIdx = 0
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var recording: Recording? = null
    private var mode = 1 // 0 video, 1 photo, 2 square
    private var aspect = 0 // 0 4:3, 1 16:9, 2 1:1 (photo)
    private var timer = 0
    private var counting: Runnable? = null
    private var fxOn = false
    private var front = false
    private var flash = 0
    private val fx = GlEffect()
    private val wbNames = listOf("Auto", "Daylight", "Cloudy", "Shade", "Tungsten", "Fluorescent")
    private val wbModes = intArrayOf(1, 5, 6, 8, 2, 3)
    private val small = Bitmap.createBitmap(72, 96, Bitmap.Config.ARGB_8888)
    private val tex get() = pv.getChildAt(0) as? TextureView
    private val meter = object : Runnable { override fun run() { if (Params.histogram) tex?.takeIf { it.isAvailable }?.let { hist.feed(it.getBitmap(small)) }; ui.postDelayed(this, 300) } }
    override fun onStart() { super.onStart(); if (Params.scratch) { Params.scratch = false; Params.load(this); status(); guide.invalidate() }; ui.post(meter) }
    override fun onStop() { super.onStop(); ui.removeCallbacks(meter) }
    override fun onBackPressed() { if (panel.visibility == View.VISIBLE) sheet(-1) else super.onBackPressed() }
    private var lastUri: Uri? = null
    private val flashIcons = listOf(R.drawable.ic_flash_off, R.drawable.ic_flash_auto, R.drawable.ic_flash_on)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Params.load(this)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        window.statusBarColor = Color.BLACK; window.navigationBarColor = Color.BLACK
        buildUi()
        if (intent.getBooleanExtra("overlay", false)) ui.postDelayed({ launchStock() }, 800)
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) start()
        else requestPermissions(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO), 1)
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { if (r.isNotEmpty() && r[0] == 0) start() else finish() }
    override fun onResume() { super.onResume(); stopService(Intent(this, OverlayService::class.java)); refreshThumb() }
    override fun onKeyDown(k: Int, e: KeyEvent): Boolean {
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN) { if (e.repeatCount == 0) shoot(); return true }
        return super.onKeyDown(k, e)
    }

    private fun start() {
        ProcessCameraProvider.getInstance(this).also { f -> f.addListener({
            provider = f.get()
            val ef = ExtensionsManager.getInstanceAsync(this, provider!!)
            ef.addListener({
                try { extMgr = ef.get(); extModes = listOf(ExtensionMode.HDR, ExtensionMode.NIGHT).filter { extMgr!!.isExtensionAvailable(CameraSelector.DEFAULT_BACK_CAMERA, it) } } catch (_: Exception) {}
                updateChips(); bind()
            }, ContextCompat.getMainExecutor(this))
        }, ContextCompat.getMainExecutor(this)) }
    }

    private fun chip(f: () -> Unit) = txt("", 12f).apply { setPadding(dp(12), dp(5), dp(12), dp(5)); background = GradientDrawable().apply { setColor(0x80000000.toInt()); cornerRadius = dp(14).toFloat() }; setOnClickListener { f() } }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        setContentView(root)
        val w = resources.displayMetrics.widthPixels
        frame = FrameLayout(this).also { root.addView(it, FrameLayout.LayoutParams(w, w * 4 / 3, Gravity.TOP).apply { topMargin = dp(64) }) }
        pv = PreviewView(this).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FILL_CENTER }
        frame.addView(pv, -1, -1)
        guide = GuideView(this); frame.addView(guide, -1, -1)
        focus = View(this).apply { visibility = View.GONE; background = GradientDrawable().apply { setStroke(dp(2), YEL); cornerRadius = dp(4).toFloat() } }
        frame.addView(focus, dp(70), dp(70))
        expo = SeekBar(this).apply { visibility = View.GONE
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { if (u) { camera?.cameraControl?.setExposureCompensationIndex(p + (camera!!.cameraInfo.exposureState.exposureCompensationRange.lower)); hideExpoLater() } }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            }) }
        frame.addView(expo, FrameLayout.LayoutParams(dp(220), -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(58) })
        lockLbl = txt("AE/AF LOCK", 12f, YEL).apply { visibility = View.GONE; setPadding(dp(10), dp(4), dp(10), dp(4)); background = GradientDrawable().apply { setColor(0x80000000.toInt()); cornerRadius = dp(10).toFloat() } }
        frame.addView(lockLbl, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(92) })
        count = txt("", 80f).apply { visibility = View.GONE }
        frame.addView(count, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        chipTimer = chip { timer = when (timer) { 0 -> 3; 3 -> 10; else -> 0 }; updateChips() }
        chipAspect = chip { aspect = (aspect + 1) % 3; updateModes(); bind() }
        chipExt = chip { extIdx = (extIdx + 1) % (extModes.size + 1); updateChips(); bind() }
        frame.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; addView(chipTimer); addView(chipAspect, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }); addView(chipExt, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(8) }) },
            FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = dp(8) })
        val sg = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(s: ScaleGestureDetector): Boolean {
                camera?.let { it.cameraControl.setZoomRatio((it.cameraInfo.zoomState.value!!.zoomRatio * s.scaleFactor)) }; return true
            }
        })
        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean { tapFocus(e.x, e.y, false); return true }
            override fun onLongPress(e: MotionEvent) { if (!sg.isInProgress) tapFocus(e.x, e.y, true) }
        })
        frame.setOnTouchListener { _, e -> sg.onTouchEvent(e); if (!sg.isInProgress) gd.onTouchEvent(e); true }
        // top bar
        flashBtn = GlassButton(this, flashIcons[0]).also { it.click { flash = (flash + 1) % 3; applyFlash() } }
        gBtn = GlassButton(this, R.drawable.ic_grid_on).also { it.contentDescription = "Guides"; it.click { sheet(2) } }
        tBtn = GlassButton(this, R.drawable.ic_tune).also { it.contentDescription = "Filters and adjustments"; it.click { sheet(if (panel.tab == 2) 0 else panel.tab) } }
        flashBtn.contentDescription = "Flash"
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), 0) }
        offChips = LinearLayout(this).apply { gravity = Gravity.CENTER }
        top.addView(flashBtn, dp(40), dp(40)); top.addView(offChips, LinearLayout.LayoutParams(0, dp(40), 1f).apply { leftMargin = dp(6); rightMargin = dp(6) })
        top.addView(gBtn, dp(40), dp(40)); top.addView(tBtn, LinearLayout.LayoutParams(dp(40), dp(40)).apply { leftMargin = dp(10) })
        root.addView(top, FrameLayout.LayoutParams(-1, dp(56), Gravity.TOP).apply { topMargin = dp(4) })
        hist = Histogram(this); frame.addView(hist, FrameLayout.LayoutParams(dp(92), dp(48), Gravity.TOP or Gravity.END).apply { topMargin = dp(44); rightMargin = dp(10) })
        recTime = txt("", 15f, bold = true).apply { visibility = View.GONE; fontFeatureSettings = "tnum"; setPadding(dp(10), dp(5), dp(10), dp(5)); background = round(0xFFFF3B30.toInt(), dp(6).toFloat()) }
        frame.addView(recTime, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(10) })
        zooms = listOf(1f, 2f, 4f).map { z -> txt("", 12f, bold = true).apply { gravity = Gravity.CENTER; tag = z; setOnClickListener { camera?.cameraControl?.setZoomRatio(z) } } }
        frame.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; zooms.forEach { addView(it, LinearLayout.LayoutParams(dp(36), dp(36)).apply { setMargins(dp(4), 0, dp(4), 0) }) } }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(12) })
        panel = LookPanel(this, listOf(LookPanel.filters(::sample), LookPanel.adjust, LookPanel.guides, pro), true) { onAdjust() }.apply { visibility = View.GONE; onClose = { sheet(-1) } }
        root.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = dp(142); leftMargin = dp(8); rightMargin = dp(8) })
        modes = listOf("VIDEO", "PHOTO", "SQUARE").mapIndexed { i, s -> txt(s).apply { setPadding(dp(14), dp(8), dp(14), dp(8)); setOnClickListener { setMode(i) } } }
        mrow = LinearLayout(this).apply { gravity = Gravity.CENTER; modes.forEach { addView(it) } }
        root.addView(mrow, FrameLayout.LayoutParams(-1, dp(40), Gravity.BOTTOM).apply { bottomMargin = dp(150) })
        shutter = Shutter(this).apply { setOnTouchListener { v, e -> when (e.action) { MotionEvent.ACTION_DOWN -> Motion.press(v); MotionEvent.ACTION_UP -> { Motion.release(v); shoot() }; MotionEvent.ACTION_CANCEL -> Motion.release(v) }; true } }
        root.addView(shutter, FrameLayout.LayoutParams(dp(72), dp(72), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(60) })
        thumb = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(0xFF2C2C2E.toInt()); clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, v.width / 2f) }
            setOnClickListener { lastUri?.let { startActivity(Intent(Intent.ACTION_VIEW, it).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } }
            setOnLongClickListener { openEditor(lastUri); true } }
        root.addView(thumb, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.BOTTOM or Gravity.START).apply { bottomMargin = dp(70); leftMargin = dp(32) })
        val flip = GlassButton(this, R.drawable.ic_flip_camera_ios).also { it.click { front = !front; bind() } }
        root.addView(flip, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.BOTTOM or Gravity.END).apply { bottomMargin = dp(70); rightMargin = dp(32) })
        status(); updateModes(); updateChips()
    }

    private fun View.click(f: () -> Unit) { setOnClickListener { f() }; setOnTouchListener { v, e -> when (e.action) { MotionEvent.ACTION_DOWN -> Motion.press(v); MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Motion.release(v) }; false } }
    /** Opens page [i] of the sheet; the same button, or -1, closes it. */
    private fun sheet(i: Int) {
        val shut = i < 0 || panel.visibility == View.VISIBLE && (panel.tab == i)
        if (shut) { panel.animate().translationY(dp(60).toFloat()).alpha(0f).setDuration(180).withEndAction { panel.visibility = View.GONE }.start(); mrow.visibility = View.VISIBLE; return }
        val was = panel.visibility == View.VISIBLE; panel.animate().cancel(); panel.open(i); panel.visibility = View.VISIBLE; mrow.visibility = View.INVISIBLE
        if (!was) { panel.alpha = 0f; panel.translationY = dp(60).toFloat() }; panel.animate().translationY(0f).alpha(1f).setDuration(320).setInterpolator(Motion.SMOOTH).withEndAction(null).start()
    }
    private fun sample(f: (Bitmap) -> Unit) { if (fxOn) return fx.sample(f)
        val t = tex?.takeIf { it.isAvailable } ?: return; val b = t.getBitmap(160, 160 * t.height / t.width.coerceAtLeast(1)) ?: return; f(if (b.height > 160) Bitmap.createBitmap(b, 0, (b.height - 160) / 2, 160, 160) else b) }

    /** What is on, as chips that switch it off with one tap. */
    private fun status() {
        offChips.removeAllViews()
        fun chip(s: String, off: () -> Unit) = offChips.addView(txt("$s  ✕", 12f, Color.BLACK).apply { contentDescription = "Turn off $s"; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE; setPadding(dp(10), dp(7), dp(10), dp(7)); background = round(YEL, dp(14).toFloat()); setOnClickListener { off(); Params.save(); onAdjust(); if (panel.visibility == View.VISIBLE) panel.open(panel.tab) } }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(3), 0, dp(3), 0) })
        if (Params.filter != 0) chip(Params.FILTERS[Params.filter].name) { Params.filter = 0; Params.strength = 100 }
        if (Params.adjusted) chip("Edits") { Params.adj.fill(0) }
        if (Params.guide != 0) chip(GuideView.NAMES[Params.guide].removePrefix("Golden ")) { Params.guide = 0 }
        gBtn.lit = Params.guide != 0; tBtn.lit = !Params.identity; hist.visibility = if (Params.histogram) View.VISIBLE else View.GONE
    }
    private fun onAdjust() { status(); guide.invalidate(); if (!Params.identity && !fxOn && recording == null && !(mode != 0 && extIdx > 0)) bind() }

    private val pro = Tab("Camera", { Params.histogram || Params.wb != 0 }, { Params.histogram = false; Params.wb = 0; whiteBalance() }) { p ->
        ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL
            val e = camera?.cameraInfo?.exposureState; val step = e?.exposureCompensationStep?.toFloat() ?: 0f
            fun gap(v: View) = addView(v, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
            if (e != null && e.isExposureCompensationSupported) gap(p.dialRow("Exposure", e.exposureCompensationRange.lower, e.exposureCompensationRange.upper, 0, { camera?.cameraInfo?.exposureState?.exposureCompensationIndex ?: 0 }, { "%+.1f EV".format(it * step) }) { camera?.cameraControl?.setExposureCompensationIndex(it) })
            gap(LookPanel.choice(context, "White Balance", wbNames, Params.wb) { Params.wb = it; whiteBalance(); p.touch() })
            gap(LookPanel.choice(context, "Histogram", listOf("Off", "On"), if (Params.histogram) 1 else 0) { Params.histogram = it == 1; p.touch() })
            gap(LookPanel.choice(context, "Video Quality", listOf("HD 720p", "Full HD 1080p"), Params.uhd) { Params.uhd = it; p.touch(); if (mode == 0 && recording == null) bind() })
            gap(LookPanel.choice(context, "More", listOf("Edit a Photo", "Samsung Camera with Guides"), -1) { if (it == 0) openEditor(null) else launchStock() }) }) }
    }
    @androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
    private fun whiteBalance() { camera?.let { androidx.camera.camera2.interop.Camera2CameraControl.from(it.cameraControl).setCaptureRequestOptions(androidx.camera.camera2.interop.CaptureRequestOptions.Builder()
        .setCaptureRequestOption(android.hardware.camera2.CaptureRequest.CONTROL_AWB_MODE, wbModes[Params.wb]).build()) } }
    private fun setMode(m: Int) { if (recording != null || m == mode) return; mode = m; updateModes(); updateChips(); bind() }
    private fun curAspect() = if (mode == 2) 2 else aspect
    private fun updateChips() {
        chipTimer.text = if (timer == 0) "Timer off" else "Timer ${timer}s"
        chipAspect.text = listOf("4:3", "16:9", "1:1")[aspect]; chipAspect.visibility = if (mode == 1) View.VISIBLE else View.GONE
        chipExt.text = if (extIdx == 0) "Std" else listOf("HDR", "Night")[if (extModes[extIdx - 1] == ExtensionMode.HDR) 0 else 1]
        chipExt.visibility = if (extModes.isNotEmpty() && mode != 0) View.VISIBLE else View.GONE
        chipTimer.visibility = if (mode == 0) View.GONE else View.VISIBLE
    }
    private fun updateModes() {
        modes.forEachIndexed { i, t -> t.setTextColor(if (i == mode) YEL else Color.WHITE) }
        shutter.video = mode == 0; shutter.invalidate()
        val w = resources.displayMetrics.widthPixels
        frame.layoutParams = (frame.layoutParams as FrameLayout.LayoutParams).apply { height = if (mode == 0) w * 16 / 9 else when (curAspect()) { 0 -> w * 4 / 3; 1 -> w * 16 / 9; else -> w }; topMargin = if (mode != 0 && curAspect() == 2) dp(100) else dp(64) }
    }

    private fun bind() {
        val p = provider ?: return
        p.unbindAll()
        val extMode = if (mode != 0 && extIdx > 0) extModes[extIdx - 1] else null
        var sel = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        if (extMode != null) sel = extMgr!!.getExtensionEnabledCameraSelector(sel, extMode)
        val ratio = when { mode == 0 -> android.util.Rational(9, 16); curAspect() == 0 -> android.util.Rational(3, 4); curAspect() == 1 -> android.util.Rational(9, 16); else -> android.util.Rational(1, 1) }
        val prev = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
        val g = UseCaseGroup.Builder().setViewPort(ViewPort.Builder(ratio, Surface.ROTATION_0).build()).addUseCase(prev)
        fxOn = false
        if (mode == 0) {
            videoCapture = VideoCapture.withOutput(Recorder.Builder().setQualitySelector(QualitySelector.from(if (Params.uhd == 0) Quality.HD else Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.HD))).build())
            g.addUseCase(videoCapture!!)
            if (!Params.identity) { fxOn = true; g.addEffect(Fx(CameraEffect.PREVIEW or CameraEffect.VIDEO_CAPTURE, java.util.concurrent.Executors.newSingleThreadExecutor(), fx)) }
        } else {
            val rs = ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY).build()
            imageCapture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setJpegQuality(97).setResolutionSelector(rs).build()
            g.addUseCase(imageCapture!!)
            if (!Params.identity && extMode == null) { fxOn = true; g.addEffect(Fx(CameraEffect.PREVIEW, java.util.concurrent.Executors.newSingleThreadExecutor(), fx)) }
        }
        try { camera = p.bindToLifecycle(this, sel, g.build()) } catch (e: Exception) { android.util.Log.e("PearCamera", "bind failed: $e"); if (extIdx != 0) { extIdx = 0; updateChips(); bind() }; return }
        flashBtn.visibility = if (camera!!.cameraInfo.hasFlashUnit()) View.VISIBLE else View.INVISIBLE
        applyFlash(); if (Params.wb != 0) whiteBalance()
        camera!!.cameraInfo.zoomState.removeObservers(this)
        camera!!.cameraInfo.zoomState.observe(this) { z -> val near = zooms.last { (it.tag as Float) <= z.zoomRatio + .05f || it === zooms[0] }
            zooms.forEach { v -> val on = v === near; v.text = if (on) "%.1f×".format(z.zoomRatio).replace(".0×", "×") else "${(v.tag as Float).toInt()}"; v.setTextColor(if (on) YEL else Color.WHITE); v.background = round(0x80000000.toInt(), dp(18).toFloat()) } }
        if (mode != 0) android.util.Log.i("PearCamera", "sensor max JPEG ${maxJpeg()} fx=$fxOn ext=$extMode")
    }

    private fun maxJpeg(): String {
        val cm = getSystemService(CAMERA_SERVICE) as CameraManager
        val face = if (front) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == face } ?: return "?"
        val s = cm.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!.getOutputSizes(android.graphics.ImageFormat.JPEG).maxByOrNull { it.width.toLong() * it.height }
        return "$s"
    }

    private fun applyFlash() {
        flashBtn.setImageResource(flashIcons[flash])
        imageCapture?.flashMode = intArrayOf(ImageCapture.FLASH_MODE_OFF, ImageCapture.FLASH_MODE_AUTO, ImageCapture.FLASH_MODE_ON)[flash]
        camera?.cameraControl?.enableTorch(mode == 0 && flash == 2)
    }

    private fun hideExpoLater() { ui.removeCallbacks(hideExpo); ui.postDelayed(hideExpo, 4000) }
    private val hideExpo = Runnable { expo.visibility = View.GONE; focus.visibility = View.GONE }

    private fun tapFocus(x: Float, y: Float, lock: Boolean) {
        val cam = camera ?: return
        val pt = pv.meteringPointFactory.createPoint(x, y)
        val a = FocusMeteringAction.Builder(pt).apply { if (lock) disableAutoCancel() }.build()
        cam.cameraControl.cancelFocusAndMetering()
        cam.cameraControl.startFocusAndMetering(a)
        lockLbl.visibility = if (lock) View.VISIBLE else View.GONE
        focus.x = x - dp(35); focus.y = y - dp(35); focus.visibility = View.VISIBLE; focus.scaleX = 1.4f; focus.scaleY = 1.4f; focus.alpha = 1f
        focus.animate().scaleX(1f).scaleY(1f).setDuration(350).setInterpolator(Motion.BOUNCY).start()
        val r = cam.cameraInfo.exposureState.exposureCompensationRange
        if (r.upper > 0) { expo.max = r.upper - r.lower; expo.progress = cam.cameraInfo.exposureState.exposureCompensationIndex - r.lower; expo.visibility = View.VISIBLE }
        if (!lock) hideExpoLater() else ui.removeCallbacks(hideExpo)
    }

    private fun shoot() {
        if (mode == 0) return video()
        counting?.let { ui.removeCallbacks(it); counting = null; count.visibility = View.GONE; return }
        if (timer == 0) return capture()
        var n = timer
        counting = object : Runnable { override fun run() {
            if (n == 0) { counting = null; count.visibility = View.GONE; capture(); return }
            count.text = "$n"; count.visibility = View.VISIBLE; n--; ui.postDelayed(this, 1000) } }.also { ui.post(it) }
    }

    private fun capture() {
        val ic = imageCapture ?: return
        val ex = ContextCompat.getMainExecutor(this)
        if (Params.identity) {
            val cv = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, Img.name()); put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg"); put(MediaStore.MediaColumns.RELATIVE_PATH, "DCIM/Camera") }
            ic.takePicture(ImageCapture.OutputFileOptions.Builder(contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv).build(), ex, object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(r: ImageCapture.OutputFileResults) { android.util.Log.i("PearCamera", "saved ${r.savedUri} straight (no filter)"); logSize(r.savedUri); refreshThumb() }
                override fun onError(e: ImageCaptureException) { android.util.Log.e("PearCamera", "capture failed", e) }
            })
            return
        }
        val tmp = java.io.File(cacheDir, "shot.jpg")
        ic.takePicture(ImageCapture.OutputFileOptions.Builder(tmp).build(), ex, object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(r: ImageCapture.OutputFileResults) {
                Thread {
                    try {
                        val u = Uri.fromFile(tmp)
                        val bmp = PhotoGl.apply(Img.decode(this@MainActivity, u, 8192))
                        Img.saveCopy(this@MainActivity, bmp, u, "PEAR_")
                    } catch (e: Throwable) { android.util.Log.e("PearCamera", "process failed", e) }
                    tmp.delete(); runOnUiThread { refreshThumb() }
                }.start()
            }
            override fun onError(e: ImageCaptureException) { android.util.Log.e("PearCamera", "capture failed", e) }
        })
    }

    private fun logSize(u: Uri?) { u ?: return; val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }; android.util.Log.i("PearCamera", "size ${o.outWidth}x${o.outHeight}") }

    @SuppressLint("MissingPermission")
    private fun video() {
        recording?.let { it.stop(); recording = null; shutter.rec = false; return }
        val vc = videoCapture ?: return
        val cv = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, Img.name()); put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4"); put(MediaStore.MediaColumns.RELATIVE_PATH, "DCIM/Camera") }
        val o = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(cv).build()
        var pr = vc.output.prepareRecording(this, o)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) pr = pr.withAudioEnabled()
        recording = pr.start(ContextCompat.getMainExecutor(this)) { if (it is VideoRecordEvent.Finalize) { recording = null; shutter.rec = false; recTime.visibility = View.GONE; refreshThumb() } else { val t = it.recordingStats.recordedDurationNanos / 1_000_000_000; recTime.text = "%02d:%02d".format(t / 60, t % 60); recTime.visibility = View.VISIBLE } }
        shutter.rec = true
    }

    private fun openEditor(u: Uri?) { startActivity(Intent(this, EditorActivity::class.java).apply { if (u != null) data = u; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }) }

    private fun launchStock() {
        if (!Settings.canDrawOverlays(this)) {
            android.app.AlertDialog.Builder(this).setMessage("Allow display over other apps so guides can be drawn over the Samsung camera.")
                .setPositiveButton("Allow") { _, _ -> startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }.setNegativeButton("Cancel", null).show()
            return
        }
        val i = packageManager.getLaunchIntentForPackage("com.sec.android.app.camera") ?: return Toast.makeText(this, "Samsung camera not found", Toast.LENGTH_SHORT).show()
        startForegroundService(Intent(this, OverlayService::class.java)); startActivity(i)
    }

    private fun latest(base: Uri): Pair<Uri, Long>? = contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DATE_ADDED),
        MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?", arrayOf("DCIM/Camera%"), MediaStore.MediaColumns.DATE_ADDED + " DESC")?.use {
        if (it.moveToFirst()) ContentUris.withAppendedId(base, it.getLong(0)) to it.getLong(1) else null }

    private fun refreshThumb() {
        val a = latest(MediaStore.Images.Media.EXTERNAL_CONTENT_URI); val v = latest(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        val u = listOfNotNull(a, v).maxByOrNull { it.second }?.first ?: return
        lastUri = u
        try { thumb.setImageBitmap(contentResolver.loadThumbnail(u, Size(160, 160), null)) } catch (_: Exception) {}
    }
}

class Fx(t: Int, e: java.util.concurrent.Executor, p: SurfaceProcessor) : CameraEffect(t, e, p, { })
