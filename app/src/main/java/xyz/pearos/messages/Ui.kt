package xyz.pearos.messages

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.widget.*
import androidx.recyclerview.widget.RecyclerView

const val GREEN = 0xFF34C759.toInt()
const val RED = 0xFFFF3B30.toInt()

class Th(val night: Boolean) {
    private fun c(l: Long, d: Long) = (if (night) d else l).toInt()
    val bg = c(0xFFFFFFFF, 0xFF000000); val card = c(0xFFFFFFFF, 0xFF1C1C1E)
    val label = c(0xFF000000, 0xFFFFFFFF); val sec = 0xFF8E8E93.toInt()
    val sep = c(0xFFD1D1D6, 0xFF38383A); val field = c(0xFFE9E9EB, 0xFF1C1C1E)
    val press = c(0xFFE5E5EA, 0xFF2C2C2E); val accent = c(0xFF007AFF, 0xFF0A84FF)
    val bubble = c(0xFFE9E9EB, 0xFF26262A); val glass = c(0xA6FFFFFF, 0x8C1C1C1E)
}
val Context.th get() = Th(resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
fun Context.dp(x: Int) = (x * resources.displayMetrics.density).toInt()
fun Context.dpf(x: Float) = x * resources.displayMetrics.density
fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

fun Context.tv(sp: Float, color: Int, s: String = "", bold: Boolean = false, lines: Int = 0) = TextView(this).apply {
    textSize = sp; setTextColor(color); text = s; if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    if (lines > 0) { maxLines = lines; ellipsize = TextUtils.TruncateAt.END }
}
fun Context.icon(id: Int, color: Int) = ImageView(this).apply { setImageResource(id); setColorFilter(color); scaleType = ImageView.ScaleType.CENTER }
fun lp(w: Int, h: Int, weight: Float = 0f, f: LinearLayout.LayoutParams.() -> Unit = {}) = LinearLayout.LayoutParams(w, h, weight).apply(f)
fun fl(w: Int, h: Int, g: Int = Gravity.TOP, f: FrameLayout.LayoutParams.() -> Unit = {}) = FrameLayout.LayoutParams(w, h, g).apply(f)
fun Context.row(g: Int = Gravity.CENTER_VERTICAL) = LinearLayout(this).apply { gravity = g }
fun Context.col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
fun fill(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r }
fun pressBg(color: Int) = StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_pressed), ColorDrawable(color)); addState(intArrayOf(), ColorDrawable(0)) }
fun EditText.onText(f: (String) -> Unit) = addTextChangedListener(object : TextWatcher {
    override fun afterTextChanged(s: Editable?) = f(s.toString())
    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
})
@SuppressLint("ClickableViewAccessibility")
fun View.springy(click: () -> Unit) {
    setOnClickListener { click() }
    setOnTouchListener { v, e ->
        when (e.actionMasked) { MotionEvent.ACTION_DOWN -> Motion.press(v); MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Motion.release(v) }
        false
    }
}

fun round(b: Bitmap): Bitmap {
    val s = minOf(b.width, b.height); val o = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setTranslate((s - b.width) / 2f, (s - b.height) / 2f) }) } }
    Canvas(o).drawCircle(s / 2f, s / 2f, s / 2f, p); return o
}

/** Contact photo, else initials, else a person glyph, on the iOS grey gradient. */
class Avatar(c: Context) : View(c) {
    private var photo: Bitmap? = null; private var ini = ""
    private val person = c.getDrawable(R.drawable.i_person)!!.mutate().apply { setTint(Color.WHITE) }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG); private val pp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    fun set(k: Contact) {
        photo = k.photo?.let(::round)
        ini = if (k.known) k.name.split(' ').filter { it.isNotEmpty() && it[0].isLetter() }.let { l -> (l.take(1) + l.drop(1).takeLast(1)).joinToString("") { it.substring(0, 1).uppercase() } } else ""
        invalidate()
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { bg.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFFA5ABB9.toInt(), 0xFF858994.toInt(), Shader.TileMode.CLAMP); tp.textSize = h * .4f }
    override fun onDraw(c: Canvas) {
        photo?.let { c.drawBitmap(it, null, Rect(0, 0, width, height), pp); return }
        c.drawCircle(width / 2f, height / 2f, width / 2f, bg)
        if (ini.isEmpty()) { val i = width / 6; person.setBounds(i, i, width - i, height - i); person.draw(c) }
        else c.drawText(ini, width / 2f, height / 2f - (tp.ascent() + tp.descent()) / 2, tp)
    }
}

/** iOS bubble: 18dp corners and, on the last bubble of a group, a tail. */
class Bubble(c: Context, private val color: Int, private val out: Boolean, private val tail: Boolean) : Drawable() {
    private val d = c.resources.displayMetrics.density; private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = this@Bubble.color }; private val path = Path()
    override fun onBoundsChange(b: Rect) {
        val w = b.width().toFloat(); val h = b.height().toFloat(); val r = w - T * d; val rad = minOf(18 * d, h / 2)
        path.rewind(); path.addRoundRect(0f, 0f, r, h, rad, rad, Path.Direction.CW)
        if (tail) path.op(Path().apply {
            moveTo(r, h - 16 * d); cubicTo(r, h - 7 * d, r + 1.5f * d, h - 2.5f * d, w, h)
            cubicTo(r, h + .2f * d, r - 5 * d, h - 1.5f * d, r - 8 * d, h - 5 * d); lineTo(r - 12 * d, h - 16 * d); close()
        }, Path.Op.UNION)
        if (!out) path.transform(Matrix().apply { setScale(-1f, 1f, w / 2, 0f) })
    }
    override fun draw(c: Canvas) { c.save(); c.translate(bounds.left.toFloat(), bounds.top.toFloat()); c.drawPath(path, p); c.restore() }
    override fun setAlpha(a: Int) {} 
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    companion object { const val T = 6 }
}

/** iOS 18 bottom bar: nearly opaque fill with a hairline on top. */
class Glass(c: Context, bgColor: Int) : FrameLayout(c) {
    private val fill = (bgColor and 0xFFFFFF) or (0xF5 shl 24)
    private val line = Paint().apply { color = if (c.th.night) 0x33FFFFFF else 0x33000000 }
    init { setWillNotDraw(false) }
    override fun onDraw(c: Canvas) { c.drawColor(fill); c.drawRect(0f, 0f, width.toFloat(), context.dpf(.5f).coerceAtLeast(1f), line) }
}

class Act(val text: String, val red: Boolean = false, val run: () -> Unit)

/** iOS action sheet. */
fun Context.sheet(title: String?, vararg acts: Act) {
    val t = th; val d = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar); val r = dpf(14f)
    val box = col().apply { setPadding(dp(8), 0, dp(8), dp(8)) }
    fun item(a: Act, bold: Boolean) = tv(19f, if (a.red) RED else t.accent, a.text, bold).apply {
        gravity = Gravity.CENTER; background = pressBg(t.press); setOnClickListener { d.dismiss(); a.run() } }
    fun card() = col().apply { background = fill(t.card, r); clipToOutline = true }
    box.addView(card().apply {
        title?.let { addView(tv(13f, t.sec, it).apply { gravity = Gravity.CENTER; setPadding(dp(16), dp(14), dp(16), dp(14)) }) }
        acts.forEachIndexed { i, a ->
            if (i > 0 || title != null) addView(View(context).apply { setBackgroundColor(t.sep) }, lp(-1, 1))
            addView(item(a, false), lp(-1, dp(56)))
        }
    })
    box.addView(card().apply { addView(item(Act("Cancel") {}, true), lp(-1, dp(56))) }, lp(-1, -2) { topMargin = dp(8) })
    val root = FrameLayout(this).apply { setOnClickListener { d.dismiss() }; addView(box, fl(-1, -2, Gravity.BOTTOM)) }
    d.setContentView(root, ViewGroup.LayoutParams(-1, -1))
    d.window!!.apply { setLayout(-1, -1); addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND); setDimAmount(.35f) }
    box.translationY = dpf(320f); box.animate().translationY(0f).setDuration(420).setInterpolator(Motion.SMOOTH).start()
    d.show()
}
