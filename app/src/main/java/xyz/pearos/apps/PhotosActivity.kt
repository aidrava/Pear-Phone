package xyz.pearos.apps

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.*
import android.widget.*
import androidx.viewpager.widget.PagerAdapter
import androidx.viewpager.widget.ViewPager
import java.util.Calendar
import java.util.concurrent.Executors

private fun ok(a: Activity) = a.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
fun length(ms: Long): String = (ms + 500).div(1000).let { s -> if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

abstract class MediaBase : Base() {
    var all = listOf<Shot>(); private set
    var hiddenShots = listOf<Shot>(); private set
    var ready = false; private set
    private val load = Runnable { if (ok(this)) Photos.io.execute {
        val l = try { Photos.load(this) } catch (e: Exception) { android.util.Log.e("PearApps", "photos", e); emptyList() }
        val h = Photos.hidden(this); runOnUiThread { all = l.filter { "${it.id}" !in h }; hiddenShots = l.filter { "${it.id}" in h }; ready = true; if (!isDestroyed) stack.lastOrNull()?.shown() } } }
    private val obs = object : ContentObserver(Photos.ui) { override fun onChange(s: Boolean) { Photos.ui.removeCallbacks(load); Photos.ui.postDelayed(load, 400) } }
    override fun accent(night: Boolean) = if (night) 0xFF0A84FF.toInt() else BLUE
    fun allowed() = ok(this)
    fun reload() = load.run()
    private var unlock: (() -> Unit)? = null
    /** Runs [go] after the phone's own lock, or at once when the phone has none. */
    fun locked(why: String, go: () -> Unit) {
        val k = getSystemService(android.app.KeyguardManager::class.java)
        val i = if (k.isDeviceSecure) k.createConfirmDeviceCredentialIntent(why, null) else null
        if (i == null) return go()
        unlock = go; startActivityForResult(i, 7)
    }
    override fun onActivityResult(r: Int, c: Int, d: Intent?) { if (r == 7 && c == RESULT_OK) unlock?.invoke(); unlock = null }
    fun ask() = if (shouldShowRequestPermissionRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE) || !asked) { asked = true; requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 1) }
        else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    private var asked = false
    override fun onCreate(s: Bundle?) {
        super.onCreate(s); contentResolver.registerContentObserver(MediaStore.Files.getContentUri("external"), true, obs)
        if (allowed()) { load.run(); Photos.io.execute { runCatching { Photos.clean(this) } } } else ask()
    }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) { if (allowed()) load.run() else stack.lastOrNull()?.shown() }
    override fun onDestroy() { contentResolver.unregisterContentObserver(obs); super.onDestroy() }
    fun share(l: List<Shot>) {
        if (l.isEmpty()) return
        val i = if (l.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, l[0].uri) else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(l.map { it.uri }))
        i.type = if (l.all { it.video }) "video/*" else if (l.none { it.video }) "image/*" else "*/*"
        startActivity(Intent.createChooser(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }
    fun bin(l: List<Shot>, done: () -> Unit) {
        val what = if (l.size == 1) (if (l[0].video) "Video" else "Photo") else "${l.size} Items"
        sheet("You can get it back from Recently Deleted for 30 days.", listOf(Act("Delete $what", true) {
            Photos.io.execute { val e = try { Photos.delete(this, l); null } catch (x: Exception) { x.message ?: "error" }; runOnUiThread { if (e != null) err(e) else done() } } }))
    }
}

class PhotosActivity : MediaBase() { override fun home(): Screen = LibraryScreen(this) }

/** A picture opened from another app, or a chooser for one. */
class PhotoOpenActivity : MediaBase() {
    override fun home(): Screen {
        if (intent.action == Intent.ACTION_PICK || intent.action == Intent.ACTION_GET_CONTENT) {
            val t = intent.type.orEmpty() + intent.data?.toString().orEmpty(); val v = "video" in t; val i = "image" in t
            return GridScreen(this, "Choose a Photo", "Cancel", { l -> l.filter { if (it.video) v || !i else i || !v } }, { s -> setResult(RESULT_OK, Intent().setData(s.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); finish() })
        }
        val u = intent.data ?: Uri.EMPTY; val type = intent.type ?: contentResolver.getType(u).orEmpty()
        return Viewer(this, listOf(Shot(-1, u, type.startsWith("video"), 0, 0, 0, 0, u.lastPathSegment.orEmpty(), 0, 0, "", "")), 0)
    }
}

/** Grid by month, newest at the bottom like on an iPhone. [pick]: one tap chooses. */
class GridScreen(private val m: MediaBase, private val title: String, private val back: String?, private val filter: (List<Shot>) -> List<Shot>, private val pick: ((Shot) -> Unit)? = null, private val tabs: (() -> View)? = null) : Screen(m) {
    private val cols = 4
    private var items = listOf<Shot>(); private var rows = listOf<Any>(); private val sel = LinkedHashSet<Long>(); private var selecting = false; private var start = true
    private lateinit var lv: ListView; private lateinit var top: FrameLayout; private lateinit var bot: FrameLayout; private lateinit var select: TextView; private lateinit var sub: TextView; private lateinit var ad: BaseAdapter; private lateinit var none: LinearLayout
    private var state: android.os.Parcelable? = null

    override fun build(): View {
        val f = object : FrameLayout(m) {
            override fun onAttachedToWindow() { super.onAttachedToWindow(); requestApplyInsets() }
            override fun onApplyWindowInsets(i: WindowInsets): WindowInsets {
                val t = i.systemWindowInsetTop; val b = i.systemWindowInsetBottom
                this@GridScreen.top.setPadding(0, t, 0, 0); this@GridScreen.top.layoutParams.height = t + m.dp(56); this@GridScreen.top.requestLayout(); bot.setPadding(0, 0, 0, b); bot.layoutParams.height = b + m.dp(50); bot.requestLayout()
                lv.setPadding(0, t + m.dp(56), 0, b + if (bot.visibility == VISIBLE) m.dp(50) else 0); return i
            }
        }
        f.setBackgroundColor(m.th.bg)
        lv = ListView(m).apply { divider = null; selector = android.graphics.drawable.ColorDrawable(0); clipToPadding = false; isVerticalScrollBarEnabled = false }
        ad = object : BaseAdapter() {
            override fun getCount() = rows.size; override fun getItem(p: Int) = null; override fun getItemId(p: Int) = p.toLong(); override fun isEnabled(p: Int) = false
            override fun getViewTypeCount() = 2; override fun getItemViewType(p: Int) = if (rows[p] is String) 0 else 1
            override fun getView(p: Int, v: View?, g: ViewGroup?): View {
                val r = rows[p]; if (r is String) return ((v as? TextView) ?: m.header("")).apply { text = r }
                @Suppress("UNCHECKED_CAST") val l = r as List<Int>
                return ((v as? LinearLayout) ?: LinearLayout(m).apply { repeat(cols) { i -> addView(Cell(), LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = m.dp(2); bottomMargin = m.dp(2) }) } }).apply {
                    for (i in 0 until cols) (getChildAt(i) as Cell).set(l.getOrNull(i)) }
            }
        }
        lv.adapter = ad; f.addView(lv, FrameLayout.LayoutParams(-1, -1))
        none = m.col(); f.addView(none, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        top = FrameLayout(m).apply { setBackgroundColor(m.th.bar); isClickable = true }
        val names = m.col().apply { gravity = if (back == null) Gravity.START else Gravity.CENTER_HORIZONTAL }
        names.addView(m.text(title, if (back == null) 26f else 17f, bold = true, lines = 1)); sub = m.text("", 12f, m.th.sec); names.addView(sub); if (back != null) for (i in 0..1) (names.getChildAt(i) as TextView).gravity = Gravity.CENTER
        top.addView(names, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL).apply { leftMargin = m.dp(if (back == null) 16 else 96); rightMargin = m.dp(96) })
        if (back != null) top.addView(m.line().apply { setPadding(m.dp(8), 0, m.dp(12), 0); if (pick == null) addView(m.icon(R.drawable.i_arrow_back_ios), LinearLayout.LayoutParams(m.dp(20), m.dp(20))); addView(m.text(back, color = m.th.accent)); setOnClickListener { m.onBackPressed() } }, FrameLayout.LayoutParams(-2, -1))
        select = m.text("", 16f, m.th.accent, true).apply { gravity = Gravity.CENTER; setPadding(m.dp(16), 0, m.dp(16), 0); tap { selecting = !selecting; sel.clear(); bars(); ad.notifyDataSetChanged() } }
        if (pick == null) top.addView(select, FrameLayout.LayoutParams(-2, -1, Gravity.END))
        f.addView(top, FrameLayout.LayoutParams(-1, m.dp(56)))
        bot = FrameLayout(m).apply { setBackgroundColor(m.th.bar); isClickable = true }; f.addView(bot, FrameLayout.LayoutParams(-1, m.dp(50), Gravity.BOTTOM))
        bars(); rows(); return f
    }
    private fun chosen() = items.filter { it.id in sel }
    private fun bars() {
        select.text = if (selecting) "Cancel" else "Select"; bot.removeAllViews()
        if (selecting) bot.addView(m.line().apply {
            fun b(i: Int, fn: () -> Unit) = addView(FrameLayout(m).apply { addView(m.icon(i, if (sel.isEmpty()) m.th.sec else m.th.accent), FrameLayout.LayoutParams(m.dp(24), m.dp(24), Gravity.CENTER)); if (sel.isNotEmpty()) tap(fn) }, LinearLayout.LayoutParams(0, -1, 1f))
            b(R.drawable.i_ios_share) { m.share(chosen()) }; b(R.drawable.i_favorite_border) { Photos.fav(m, chosen(), true); done() }
            addView(m.text(if (sel.isEmpty()) "Select Items" else "${sel.size} Selected", 14f, bold = true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, -2, 2f))
            b(R.drawable.i_delete) { m.bin(chosen()) { done() } }
        }, FrameLayout.LayoutParams(-1, m.dp(50))) else tabs?.let { bot.addView(it(), FrameLayout.LayoutParams(-1, m.dp(50))) }
        bot.visibility = if (selecting || tabs != null) View.VISIBLE else View.GONE; bot.requestApplyInsets()
    }
    private fun done() { selecting = false; sel.clear(); bars(); shown() }
    override fun back(): Boolean { if (!selecting) return false; done(); return true }
    private fun rows() {
        val out = ArrayList<Any>(); val cal = Calendar.getInstance(); var key = -1; var run = ArrayList<Int>()
        items.forEachIndexed { i, s -> cal.timeInMillis = s.date; val k = cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH)
            if (k != key) { if (run.isNotEmpty()) out.add(run); run = ArrayList(); key = k; out.add(DateUtils.formatDateTime(m, s.date, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_SHOW_YEAR)) }
            if (run.size == cols) { out.add(run); run = ArrayList() }; run.add(i) }
        if (run.isNotEmpty()) out.add(run)
        rows = out; ad.notifyDataSetChanged()
        val p = items.count { !it.video }; val v = items.size - p
        sub.text = listOfNotNull(if (p > 0) "$p Photo${if (p == 1) "" else "s"}" else null, if (v > 0) "$v Video${if (v == 1) "" else "s"}" else null).joinToString(", "); sub.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
        none.removeAllViews()
        if (!m.allowed()) { none.addView(m.text("Photos needs access to your pictures.", 20f, m.th.sec).apply { gravity = Gravity.CENTER; setPadding(m.dp(30), 0, m.dp(30), m.dp(12)) }); none.addView(m.text("Allow Access", 17f, m.th.accent, true).apply { gravity = Gravity.CENTER; setPadding(0, m.dp(12), 0, m.dp(12)); tap { m.ask() } }) }
        else if (items.isEmpty() && m.ready) none.addView(m.text("No Photos or Videos", 20f, m.th.sec).apply { gravity = Gravity.CENTER })
        select.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
    }
    override fun shown() {
        val n = filter(m.all); val same = n.size == items.size && n.indices.all { n[it].uri == items[it].uri }
        items = n; sel.retainAll(n.map { it.id }.toSet()); if (!same || n.isEmpty()) rows() else ad.notifyDataSetChanged()
        state?.let { lv.onRestoreInstanceState(it); state = null }
        if (start && n.isNotEmpty()) { start = false; lv.setSelection(rows.size - 1) }
    }
    override fun hidden() { state = lv.onSaveInstanceState() }

    private inner class Cell : FrameLayout(m) {
        val img = Square(m).apply { setBackgroundColor(m.th.field) }; val len = m.text("", 12f, Color.WHITE, true).apply { setShadowLayer(4f, 0f, 1f, 0x99000000.toInt()) }
        val heart = m.icon(R.drawable.i_favorite, Color.WHITE); val tick = m.icon(R.drawable.i_check_circle, Color.WHITE).apply { background = m.round(BLUE, 99f) }; private var at = -1
        init {
            addView(img, LayoutParams(-1, -2)); addView(len, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, m.dp(5), m.dp(3)) })
            addView(heart, LayoutParams(m.dp(14), m.dp(14), Gravity.BOTTOM or Gravity.START).apply { setMargins(m.dp(5), 0, 0, m.dp(5)) }); addView(tick, LayoutParams(m.dp(22), m.dp(22), Gravity.TOP or Gravity.END).apply { setMargins(0, m.dp(4), m.dp(4), 0) })
            setOnClickListener { val s = items.getOrNull(at) ?: return@setOnClickListener
                if (pick != null) pick.invoke(s) else if (selecting) { if (!sel.remove(s.id)) sel.add(s.id); bars(); ad.notifyDataSetChanged() } else m.push(Viewer(m, items, at), false) }
            setOnLongClickListener { val s = items.getOrNull(at); if (s != null && pick == null) { selecting = true; sel.add(s.id); bars(); ad.notifyDataSetChanged() }; true }
        }
        fun set(i: Int?) {
            at = i ?: -1; val s = items.getOrNull(at); visibility = if (s == null) INVISIBLE else VISIBLE; if (s == null) return
            Thumbs.into(img, s); len.text = if (s.video) length(s.dur) else ""; contentDescription = (if (s.video) "Video, " else "Photo, ") + Clock.time(m, s.date)
            heart.visibility = if ("${s.id}" in Photos.favs(m)) VISIBLE else GONE; tick.visibility = if (s.id in sel) VISIBLE else GONE; img.alpha = if (s.id in sel) .7f else 1f
        }
    }
}

class BinScreen(private val m: MediaBase) : Screen(m) {
    private lateinit var p: Page
    override fun build(): View { p = Page(m, "Recently Deleted", this, "Library"); p.right("Empty", false) { val l = Photos.trash(m); if (l.isNotEmpty()) m.alert("Delete ${l.size} Items?", "They will be gone for good.", "Delete", true) { m.safe { Photos.erase(m, l) }; shown() } }; return p }
    override fun shown(): Unit = p.render {
        val l = Photos.trash(m); p.body.addView(m.note("Photos and videos are deleted for good after 30 days."))
        if (l.isEmpty()) p.body.addView(m.empty("No Items"))
        p.lazy(l.chunked(3).asSequence().map { r -> LinearLayout(m).apply { for (i in 0..2) addView(r.getOrNull(i)?.let { b -> Square(m).apply { setBackgroundColor(m.th.field); Thumbs.into(this, b); tap { act(b) } } } ?: View(m), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(m.dp(1), m.dp(1), m.dp(1), m.dp(1)) }) } })
    }
    private fun act(b: Binned): Unit = m.sheet("${(30 - (System.currentTimeMillis() - b.at) / 86_400_000).coerceAtLeast(0)} days left", listOf(Base.Act("Recover") { m.safe { Photos.restore(m, b) }; shown() },
        Base.Act("Delete for Good", true) { m.alert("Delete for Good?", ok = "Delete", red = true) { m.safe { Photos.erase(m, listOf(b)) }; shown() } }))
}
