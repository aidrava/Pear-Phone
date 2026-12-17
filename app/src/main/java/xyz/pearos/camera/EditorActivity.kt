package xyz.pearos.camera

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

/** Edits a photo with the camera's shader plus straighten/crop and saves a full-resolution COPY (EXIF kept). The original is never touched. */
class EditorActivity : AppCompatActivity() {
    private val d by lazy { resources.displayMetrics.density }
    private fun dp(v: Int) = (v * d).toInt()
    private var uri: Uri? = null
    private var small: Bitmap? = null
    private var angle = 0
    private var aspect = 0
    private val ratios = listOf(null, 4 / 3f, 3 / 4f, 1f, 16 / 9f, 3 / 2f)
    private val names = listOf("Original", "4:3", "3:4", "1:1", "16:9", "3:2")
    private lateinit var img: ImageView
    private lateinit var holder: FrameLayout
    private lateinit var guide: GuideView
    private lateinit var box: FrameLayout
    private lateinit var panel: LookPanel
    private fun sample(f: (Bitmap) -> Unit) { small?.let { b -> val n = minOf(b.width, b.height); f(Bitmap.createScaledBitmap(Bitmap.createBitmap(b, (b.width - n) / 2, (b.height - n) / 2, n, n), 160, 160, true)) } }
    private val ex = Executors.newSingleThreadExecutor()
    @Volatile private var gen = 0

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Params.load(this); Params.scratch = true; Params.filter = 0; Params.strength = 100; Params.adj.fill(0)
        window.statusBarColor = Color.BLACK; window.navigationBarColor = Color.BLACK
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        setContentView(root)
        root.addView(FrameLayout(this).apply {
            fun bt(s: String, c: Int, bold: Boolean, f: () -> Unit) = txt(s, 17f, c, bold).apply { setPadding(dp(16), dp(16), dp(16), dp(16)); setOnClickListener { f() } }
            addView(bt("Cancel", Color.WHITE, false) { finish() }, FrameLayout.LayoutParams(-2, -2, Gravity.START)); addView(bt("Edit", Color.WHITE, true) {}, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)); addView(bt("Save Copy", YEL, true) { save() }, FrameLayout.LayoutParams(-2, -2, Gravity.END)) })
        box = FrameLayout(this); root.addView(box, LinearLayout.LayoutParams(-1, 0, 1f))
        holder = FrameLayout(this); box.addView(holder, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        img = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }; holder.addView(img, -1, -1)
        guide = GuideView(this); holder.addView(guide, -1, -1)
        val crop = Tab("Crop", { angle != 0 || aspect != 0 }, { angle = 0; aspect = 0 }) { p -> LinearLayout(this).apply { orientation = LinearLayout.VERTICAL
            addView(LookPanel.choice(context, "Shape", names, aspect) { aspect = it; p.touch() }); addView(p.dialRow("Straighten", -45, 45, 0, { angle }, { "$it°" }) { angle = it }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) }) } }
        panel = LookPanel(this, listOf(LookPanel.filters(::sample), LookPanel.adjust, crop, LookPanel.guides), false) { guide.invalidate(); render() }
        root.addView(panel); panel.open(0)
        uri = intent.data ?: (if (intent.action == Intent.ACTION_SEND) intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) else null)
        if (uri == null) startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 5) else load()
    }

    override fun onActivityResult(r: Int, c: Int, d: Intent?) { if (r == 5 && c == RESULT_OK && d?.data != null) { uri = d.data; load() } else if (uri == null) finish() }

    private fun load() {
        ex.execute { try { small = Img.decode(this, uri!!, 1080); runOnUiThread { render(); panel.open(panel.tab) } } catch (e: Throwable) { android.util.Log.e("PearCamera", "load failed", e); runOnUiThread { toast("Can't open image") } } }
    }

    private fun pipeline(src: Bitmap, copy: Boolean): Bitmap {
        val b = Img.straightenCrop(if (copy) src.copy(Bitmap.Config.ARGB_8888, true) else src, angle.toFloat(), ratios[aspect])
        return if (Params.identity) b else PhotoGl.apply(b)
    }

    private fun render() {
        val s = small ?: return
        val my = ++gen
        ex.execute {
            if (my != gen) return@execute
            val out = pipeline(s, true)
            runOnUiThread {
                if (my != gen) return@runOnUiThread
                img.setImageBitmap(out)
                val bw = box.width.toFloat(); val bh = box.height.toFloat(); val k = minOf(bw / out.width, bh / out.height)
                holder.layoutParams = (holder.layoutParams as FrameLayout.LayoutParams).apply { width = (out.width * k).toInt(); height = (out.height * k).toInt() }
            }
        }
    }

    private fun save() {
        val u = uri ?: return
        toast("Saving...")
        ex.execute {
            try {
                val full = pipeline(Img.decode(this, u, 8192), false)
                val n = Img.saveCopy(this, full, u, "PEAR_EDIT_")
                runOnUiThread { toast("Saved copy"); setResult(RESULT_OK, Intent().setData(n)); finish() }
            } catch (e: Throwable) { android.util.Log.e("PearCamera", "save failed", e); runOnUiThread { toast("Save failed") } }
        }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
