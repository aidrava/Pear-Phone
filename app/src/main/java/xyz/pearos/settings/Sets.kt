package xyz.pearos.settings

import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/** Icon sets for one app: our own icons (assets/icons) and the packs the launcher offers (core/Packs). */
object Sets {
    private const val PEAR = "pear"
    private val pool = Executors.newFixedThreadPool(3)
    private val cache = object : LruCache<String, Bitmap>(12 shl 20) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount }

    fun page(p: String) = Page("Icon Sets") { a ->
        val s = Look.call(a, "packs")
        val titles = s?.getStringArrayList("titles").orEmpty()
        listOf(Group(listOf(act("Pear Icons") { x -> grid(x, p, PEAR, "Pear Icons") }) +
            s?.getStringArrayList("ids").orEmpty().mapIndexed { i, id -> act(titles[i]) { x -> grid(x, p, id, titles[i]) } },
            null, "Icon packs you install from a store show up here too."))
    }

    /** The icon the app brings along, whatever set the home screen uses. */
    fun own(a: A, p: String) {
        val png = runCatching {
            val d = Look.apps(a).first { it.first == p }.second.loadIcon(a.packageManager)
            val b = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, 192, 192); d.draw(Canvas(b))
            ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }.getOrNull()
        if (png != null) Look.change(a, "icon", p, Bundle().apply { putByteArray("png", png) })
        else Toast.makeText(a, "This app has no icon of its own", Toast.LENGTH_SHORT).show()
    }

    private fun names(a: A, id: String): List<String> =
        if (id == PEAR) a.assets.list("icons").orEmpty().sorted()
        else Look.call(a, "packnames", id)?.getByteArray("names")?.let { String(it) }?.split("\n")?.filter { it.isNotEmpty() }.orEmpty()

    private fun png(a: A, id: String, n: String): ByteArray? =
        if (id == PEAR) a.assets.open("icons/$n").use { it.readBytes() }
        else Look.call(a, "packicon", id, Bundle().apply { putString("name", n) })?.getByteArray("png")

    private fun words(n: String) = n.substringBeforeLast(".").removePrefix("a_").replace('_', ' ').replace('-', ' ').trim()

    private fun grid(a: A, p: String, id: String, title: String) {
        val th = a.th
        val d = Dialog(a, if (th.night) android.R.style.Theme_DeviceDefault_NoActionBar else android.R.style.Theme_DeviceDefault_Light_NoActionBar)
        val wait = TextView(a).apply { text = "Loading…"; setTextColor(th.sec); textSize = 15f; gravity = Gravity.CENTER; setPadding(0, a.dp(40), 0, a.dp(40)) }
        var all = emptyList<String>(); var shown = all
        val ad = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, g: ViewGroup): View {
                val n = shown[i]
                val v = old as? LinearLayout ?: LinearLayout(a).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, a.dp(8), 0, a.dp(8))
                    addView(ImageView(a).apply {
                        clipToOutline = id == PEAR // our pictures are full squares
                        outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) = o.setRoundRect(0, 0, v.width, v.height, v.width * .24f) }
                    }, a.dp(60), a.dp(60))
                    addView(TextView(a).apply { textSize = 11f; setTextColor(th.sec); maxLines = 1; gravity = Gravity.CENTER; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(a.dp(2), a.dp(4), a.dp(2), 0) })
                }
                val img = v.getChildAt(0) as ImageView; val key = "$id/$n"
                (v.getChildAt(1) as TextView).text = words(n); v.contentDescription = words(n)
                img.tag = key; img.setImageBitmap(cache.get(key))
                if (cache.get(key) == null) pool.execute {
                    if (img.tag != key || !d.isShowing) return@execute // scrolled away
                    val b = runCatching { png(a, id, n)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull() ?: return@execute
                    cache.put(key, b)
                    a.runOnUiThread { if (img.tag == key) img.setImageBitmap(b) }
                }
                return v
            }
        }
        val find = EditText(a).apply {
            hint = "Search"; setHintTextColor(th.sec); setTextColor(th.label); textSize = 17f; setSingleLine()
            background = GradientDrawable().apply { cornerRadius = a.dp(10f); setColor(th.card) }
            setPadding(a.dp(14), a.dp(9), a.dp(14), a.dp(9))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, n: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, c: Int, n: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val q = s.toString().trim()
                    shown = all.filter { words(it).contains(q, true) }.sortedBy { if (words(it).startsWith(q, true)) 0 else 1 }
                    ad.notifyDataSetChanged()
                }
            })
        }
        val top = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10))
            addView(TextView(a).apply { text = title; textSize = 20f; setTextColor(th.label); typeface = android.graphics.Typeface.DEFAULT_BOLD; maxLines = 1 }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(a).apply { text = "Cancel"; textSize = 17f; setTextColor(th.accent); setPadding(a.dp(12), a.dp(8), 0, a.dp(8)); setOnClickListener { d.dismiss() } })
        }
        val g = GridView(a).apply {
            numColumns = 4; adapter = ad; clipToPadding = false; setPadding(a.dp(8), a.dp(6), a.dp(8), a.dp(32)); emptyView = wait
            setOnItemClickListener { _, _, i, _ ->
                val b = runCatching { png(a, id, shown[i]) }.getOrNull()
                d.dismiss()
                if (b == null) Toast.makeText(a, "This icon can't be opened", Toast.LENGTH_SHORT).show()
                else { a.pop(); Look.change(a, "icon", p, Bundle().apply { putByteArray("png", b) }) }
            }
        }
        d.setContentView(LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(th.bg); fitsSystemWindows = true
            addView(top)
            addView(find, LinearLayout.LayoutParams(-1, -2).apply { setMargins(a.dp(16), 0, a.dp(16), a.dp(8)) })
            addView(wait); addView(g, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        d.window?.navigationBarColor = th.bg
        d.show()
        pool.execute {
            val l = names(a, id)
            a.runOnUiThread { all = l; wait.text = "No icons"; find.text = find.text }
        }
    }
}
