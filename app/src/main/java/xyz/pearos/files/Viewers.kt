package xyz.pearos.files

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.*
import java.io.File

/** Own bar (back, title, share) over a full-height view, for viewers that cannot live in a Page. */
private fun frame(a: Base, f: File, back: String, content: View, bg: Int): View = FrameLayout(a).apply {
    setBackgroundColor(bg); val h = a.dp(44)
    addView(content, FrameLayout.LayoutParams(-1, -1))
    val bar = FrameLayout(a).apply { setBackgroundColor(a.th.bar)
        addView(a.line().apply { setPadding(a.dp(8), 0, a.dp(16), 0); addView(a.icon(R.drawable.i_arrow_back_ios), LinearLayout.LayoutParams(a.dp(20), a.dp(20))); addView(a.text(back, color = a.th.accent)); setOnClickListener { a.pop() } }, FrameLayout.LayoutParams(-2, h))
        addView(a.text(f.name, 17f, a.th.label, true, 1).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(-1, h).apply { leftMargin = a.dp(96); rightMargin = a.dp(56) })
        addView(a.icon(R.drawable.i_ios_share).apply { setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(10)); tap { Acts(a).share(listOf(f)) } }, FrameLayout.LayoutParams(a.dp(44), h, Gravity.END)) }
    addView(bar, FrameLayout.LayoutParams(-1, h, Gravity.TOP))
    isClickable = true
    setOnApplyWindowInsetsListener { _, i -> val t = i.systemWindowInsetTop
        bar.setPadding(0, t, 0, 0); (bar.layoutParams as FrameLayout.LayoutParams).height = h + t
        (content.layoutParams as FrameLayout.LayoutParams).topMargin = h + t; content.requestLayout(); bar.requestLayout()
        content.setPadding(0, 0, 0, i.systemWindowInsetBottom); i }
}

class ImageScreen(a: Base, private val f: File) : Screen(a) {
    override fun build(): View {
        val z = ZoomView(a) {}; z.setBackgroundColor(Color.BLACK)
        Fs.io.execute { val b = Thumb.decode(f, 1100); Fs.ui.post { if (b == null) a.err("This picture could not be opened.") else z.setImageBitmap(b) } }
        return frame(a, f, "Back", z, Color.BLACK)
    }
}

class TextScreen(a: Base, private val f: File, private val from: String) : Screen(a) {
    override fun build(): View {
        val p = Page(a, f.name, this, from, false)
        p.right(R.drawable.i_ios_share) { Acts(a).share(listOf(f)) }
        val t = a.text("", 15f).apply { typeface = Typeface.MONOSPACE; setTextIsSelectable(true); setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(16)) }
        p.body.addView(t)
        Fs.io.execute {
            val s = try { f.inputStream().use { i -> val b = i.readNBytes(512 * 1024); String(b) + if (f.length() > b.size) "\n\n… (only the first 512 KB are shown)" else "" } } catch (e: Exception) { e.message ?: "Could not be read." }
            Fs.ui.post { t.text = s } }
        return p
    }
}

class PdfScreen(a: Base, private val f: File) : Screen(a) {
    private var pfd: ParcelFileDescriptor? = null; private var r: PdfRenderer? = null; private val lock = Any()
    private val cache = object : android.util.LruCache<Int, Bitmap>(24 * 1024 * 1024) { override fun sizeOf(k: Int, b: Bitmap) = b.allocationByteCount }
    private val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun open() { if (r == null) try { pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); r = PdfRenderer(pfd!!) } catch (e: Exception) { r = null } }
    private fun close() { synchronized(lock) { r?.close(); pfd?.close(); r = null; pfd = null } }
    override fun shown() { open() }
    override fun hidden() { close(); cache.evictAll() }

    override fun build(): View {
        open(); val w = a.resources.displayMetrics.widthPixels
        val n = r?.pageCount ?: 0
        if (n == 0) return frame(a, f, "Back", a.empty("This PDF could not be opened."), a.th.bg)
        val sizes = IntArray(n)
        fun hOf(i: Int): Int { if (sizes[i] == 0) synchronized(lock) { r?.openPage(i)?.use { sizes[i] = (w.toFloat() * it.height / it.width).toInt() } }; return sizes[i].coerceAtLeast(1) }
        val lv = ListView(a).apply { divider = null; setBackgroundColor(0xFF8E8E93.toInt()); dividerHeight = 0; setPadding(0, 0, 0, 0); clipToPadding = false
            adapter = object : BaseAdapter() {
                override fun getCount() = n; override fun getItem(i: Int) = i; override fun getItemId(i: Int) = i.toLong()
                override fun getView(i: Int, v: View?, p: ViewGroup): View {
                    val iv = (v as? ImageView) ?: ImageView(a).apply { setBackgroundColor(Color.WHITE); scaleType = ImageView.ScaleType.FIT_XY }
                    iv.layoutParams = AbsListView.LayoutParams(-1, hOf(i) + a.dp(6)); iv.setPadding(0, 0, 0, a.dp(6)); iv.tag = i
                    val hit = cache.get(i); iv.setImageBitmap(hit)
                    if (hit == null) pool.execute { if (iv.tag != i) return@execute
                        val b = synchronized(lock) { try { r?.openPage(i)?.use { pg -> Bitmap.createBitmap(w, (w.toFloat() * pg.height / pg.width).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); pg.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } } catch (e: Exception) { null } } ?: return@execute
                        cache.put(i, b); Fs.ui.post { if (iv.tag == i) iv.setImageBitmap(b) } }
                    return iv } } }
        return frame(a, f, "Back", lv, 0xFF8E8E93.toInt())
    }
}
