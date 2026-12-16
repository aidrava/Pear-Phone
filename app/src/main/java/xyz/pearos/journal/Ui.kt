package xyz.pearos.journal

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import java.io.File

object Ui {
    const val ACCENT = 0xFF0A84FF.toInt()
    fun dp(c: Context, v: Float) = v * c.resources.displayMetrics.density
    fun dpi(c: Context, v: Float) = dp(c, v).toInt()
    fun dark(c: Context) = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    fun bg(c: Context) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (dark(c)) intArrayOf(0xFF1A1030.toInt(), 0xFF2B1238.toInt(), 0xFF12102A.toInt())
        else intArrayOf(0xFFF1E6FF.toInt(), 0xFFFCE1F0.toInt(), 0xFFE8E2FF.toInt())
    )
    fun text(c: Context) = if (dark(c)) 0xFFFFFFFF.toInt() else 0xFF1C1C1E.toInt()
    fun sub(c: Context) = if (dark(c)) 0xFFB4AFC6.toInt() else 0xFF6E6A7C.toInt()
    fun card(c: Context) = if (dark(c)) 0xE02A2140.toInt() else 0xE6FFFFFF.toInt()
    fun round(color: Int, r: Float, top: Boolean = false) = GradientDrawable().apply {
        setColor(color)
        if (top) cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) else cornerRadius = r
    }
    fun icon(c: Context, res: Int, size: Float = 24f, color: Int = text(c)) = ImageView(c).apply {
        setImageResource(res); imageTintList = ColorStateList.valueOf(color)
        layoutParams = FrameLayout.LayoutParams(dpi(c, size), dpi(c, size), Gravity.CENTER)
    }
    fun tv(c: Context, s: String, sp: Float, color: Int = text(c), bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = sp; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    fun glassIcon(c: Context, res: Int, size: Float = 48f, color: Int = text(c)) =
        GlassBox(c).apply { addView(icon(c, res, 22f, color)); minimumWidth = dpi(c, size); minimumHeight = dpi(c, size) }
    fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()

    fun sheet(a: Activity, build: (LinearLayout, () -> Unit) -> Unit) {
        val d = Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(a, 20f), dpi(a, 16f), dpi(a, 20f), dpi(a, 28f))
            background = round(if (dark(a)) 0xFF2A2140.toInt() else 0xFFFBF8FF.toInt(), dp(a, 28f), true)
        }
        build(box) { d.dismiss() }
        d.setContentView(box)
        d.window!!.apply {
            setBackgroundDrawable(ColorDrawable(0)); setLayout(-1, -2); setGravity(Gravity.BOTTOM); setDimAmount(0.4f)
        }
        d.setOnShowListener {
            box.translationY = dp(a, 500f)
            box.animate().translationY(0f).setDuration(550).setInterpolator(Motion.SMOOTH).start()
        }
        d.show()
    }

    fun row(c: Context, label: String, color: Int = text(c), click: () -> Unit) = tv(c, label, 17f, color).apply {
        setPadding(dpi(c, 8f), dpi(c, 14f), dpi(c, 8f), dpi(c, 14f))
        setOnClickListener { click() }
        setOnTouchListener { v, e ->
            when (e.action) { MotionEvent.ACTION_DOWN -> Motion.press(v); MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Motion.release(v) }
            false
        }
    }
}

/** Flat iOS 18 container. radius < 0 means a pill. */
class GlassBox(c: Context) : FrameLayout(c) {
    private val g = GlassPainter(resources.displayMetrics.density)
    private val r = RectF()
    var radius = -1f
    var pressable = true
    var active = false
        set(v) { field = v; invalidate() }

    init {
        setWillNotDraw(false); isClickable = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, if (radius < 0) v.height / 2f else radius)
        }
        if (!Ui.dark(c)) elevation = Ui.dp(c, 1f)
    }

    override fun onDraw(canvas: Canvas) {
        r.set(0f, 0f, width.toFloat(), height.toFloat())
        g.tint = when { active -> 0xFF0A84FF.toInt(); Ui.dark(context) -> 0xFF2C2C2E.toInt(); else -> Color.WHITE }
        g.draw(canvas, r, if (radius < 0) height / 2f else radius)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (pressable) when (e.action) { MotionEvent.ACTION_DOWN -> Motion.press(this); MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Motion.release(this) }
        return super.onTouchEvent(e)
    }
}

/** Photo mosaic (1 to 4 tiles) with cached thumbnails. */
class MosaicView(c: Context) : View(c) {
    private var files = listOf<File>()
    private var extra = 0
    private val p = Paint(Paint.FILTER_BITMAP_FLAG)
    private val ph = Paint().apply { color = if (Ui.dark(c)) 0x22FFFFFF else 0x14000000 }
    private val clip = Path()
    private val gap = Ui.dp(c, 2f)
    var radii = FloatArray(8) { Ui.dp(c, 24f) }.also { for (i in 4..7) it[i] = 0f }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = Ui.dp(c, 22f); textAlign = Paint.Align.CENTER }

    fun set(list: List<File>) { files = list.take(4); extra = list.size - files.size; invalidate() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        clip.rewind(); clip.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), radii, Path.Direction.CW)
    }

    private fun tiles(): List<RectF> {
        val w = width.toFloat(); val h = height.toFloat(); val hw = w / 2; val hh = h / 2
        return when (files.size) {
            1 -> listOf(RectF(0f, 0f, w, h))
            2 -> listOf(RectF(0f, 0f, hw - gap, h), RectF(hw, 0f, w, h))
            3 -> listOf(RectF(0f, 0f, hw - gap, h), RectF(hw, 0f, w, hh - gap), RectF(hw, hh, w, h))
            else -> listOf(RectF(0f, 0f, hw - gap, hh - gap), RectF(hw, 0f, w, hh - gap), RectF(0f, hh, hw - gap, h), RectF(hw, hh, w, h))
        }
    }

    override fun onDraw(cv: Canvas) {
        cv.clipPath(clip)
        val t = tiles()
        files.forEachIndexed { i, f ->
            val d = t[i]; val px = maxOf(d.width(), d.height()).toInt().coerceAtLeast(64)
            val bm = Thumbs.peek(f, px) ?: Thumbs.load(f, px) { invalidate() }.let { null }
            if (bm == null) { cv.drawRect(d, ph); return@forEachIndexed }
            val s = maxOf(d.width() / bm.width, d.height() / bm.height)
            val sw = d.width() / s; val sh = d.height() / s
            val sx = (bm.width - sw) / 2; val sy = (bm.height - sh) / 2
            cv.drawBitmap(bm, Rect(sx.toInt(), sy.toInt(), (sx + sw).toInt(), (sy + sh).toInt()), d, p)
        }
        if (extra > 0) { val d = t.last(); cv.drawRect(d, Paint().apply { color = 0x66000000 }); cv.drawText("+$extra", d.centerX(), d.centerY() + txt.textSize / 3, txt) }
    }
}
