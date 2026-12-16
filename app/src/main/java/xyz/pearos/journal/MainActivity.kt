package xyz.pearos.journal

import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Outline
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.widget.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class MainActivity : BaseActivity() {
    private lateinit var db: Db
    private lateinit var list: ListView
    private lateinit var stats: TextView
    private lateinit var empty: TextView
    private lateinit var search: EditText
    private lateinit var fab: GlassBox
    private val rows = mutableListOf<Any>()
    private val chips = BooleanArray(3)
    private val h = Handler(Looper.getMainLooper())
    private val month = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
    private val day = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    private val reload = Runnable { load() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        db = Db.get(this)
        window.setBackgroundDrawable(Ui.bg(this))
        val d = { v: Float -> Ui.dpi(this, v) }
        val root = FrameLayout(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = LinearLayout(this).apply { setPadding(d(20f), d(12f), d(16f), 0); gravity = Gravity.CENTER_VERTICAL }
        top.addView(Ui.tv(this, "Journal", 34f, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(Ui.glassIcon(this, R.drawable.ic_settings, 44f).apply { setOnClickListener { settings() } }, LinearLayout.LayoutParams(d(44f), d(44f)))
        col.addView(top)
        stats = Ui.tv(this, "", 14f, Ui.sub(this)).apply { setPadding(d(20f), 0, d(20f), d(10f)) }
        col.addView(stats)
        val sb = GlassBox(this).apply { pressable = false; radius = Ui.dp(context, 22f) }
        sb.addView(Ui.icon(this, R.drawable.ic_search, 20f, Ui.sub(this)).apply { (layoutParams as FrameLayout.LayoutParams).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START; marginStart = d(14f) } })
        search = EditText(this).apply {
            hint = "Search"; background = null; textSize = 16f; setSingleLine(); setTextColor(Ui.text(context)); setHintTextColor(Ui.sub(context))
            setPadding(d(44f), 0, d(14f), 0); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { h.removeCallbacks(reload); h.postDelayed(reload, 200) }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        sb.addView(search, FrameLayout.LayoutParams(-1, -1))
        col.addView(sb, LinearLayout.LayoutParams(-1, d(44f)).apply { setMargins(d(16f), 0, d(16f), d(10f)) })
        val cr = LinearLayout(this).apply { setPadding(d(16f), 0, d(16f), d(6f)) }
        listOf("Bookmarked", "Photos", "Audio").forEachIndexed { i, s ->
            val c = GlassBox(this)
            val t = Ui.tv(this, s, 14f).apply { gravity = Gravity.CENTER; setPadding(d(16f), 0, d(16f), 0) }
            c.addView(t, FrameLayout.LayoutParams(-2, -1))
            c.setOnClickListener { chips[i] = !chips[i]; c.active = chips[i]; t.setTextColor(if (chips[i]) 0xFFFFFFFF.toInt() else Ui.text(this)); load() }
            cr.addView(c, LinearLayout.LayoutParams(-2, d(34f)).apply { marginEnd = d(8f) })
        }
        col.addView(cr)
        list = ListView(this).apply { divider = null; selector = android.graphics.drawable.ColorDrawable(0); clipToPadding = false; setPadding(0, 0, 0, d(100f)); overScrollMode = View.OVER_SCROLL_NEVER }
        list.adapter = adapter
        col.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(col)
        empty = Ui.tv(this, "No entries yet.\nTap + to write.", 16f, Ui.sub(this)).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        root.addView(empty, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        fab = Ui.glassIcon(this, R.drawable.ic_add, 64f, Ui.ACCENT).apply { setOnClickListener { prompts() } }
        root.addView(fab, FrameLayout.LayoutParams(d(64f), d(64f), Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, d(24f), d(28f)) })
        setContentView(root)
    }

    override fun onResume() { super.onResume(); load() }

    private fun load() {
        val all = db.all(search.text.toString(), chips[0], chips[1], chips[2])
        rows.clear(); var m = ""
        for (e in all) { val k = month.format(Date(e.date)); if (k != m) { m = k; rows += k }; rows += e }
        (list.adapter as BaseAdapter).notifyDataSetChanged()
        empty.visibility = if (all.isEmpty()) View.VISIBLE else View.GONE
        val days = db.days(); val st = Stats.streak(days)
        stats.text = "${days.size} ${if (days.size == 1) "entry" else "entries"}  ·  🔥 $st day streak"
    }

    private fun open(e: String?, from: View?, prompt: String? = null) {
        val i = Intent(this, EditorActivity::class.java).putExtra("id", e).putExtra("prompt", prompt)
        val o = from?.let { ActivityOptions.makeScaleUpAnimation(it, 0, 0, it.width, it.height).toBundle() }
        startActivity(i, o)
    }

    private fun prompts() = Ui.sheet(this) { box, close ->
        box.addView(Ui.tv(this, "Start writing", 20f, bold = true))
        box.addView(Ui.row(this, "✏️  New Entry", Ui.ACCENT) { close(); open(null, fab) })
        box.addView(Ui.tv(this, "PROMPTS", 12f, Ui.sub(this)).apply { setPadding(Ui.dpi(context, 8f), Ui.dpi(context, 12f), 0, 0) })
        resources.getStringArray(R.array.prompts).toList().shuffled().take(3).forEach { p ->
            box.addView(Ui.row(this, p) { close(); open(null, fab, p) })
        }
    }

    private fun settings() = Ui.sheet(this) { box, close ->
        val p = Prefs(this)
        fun sw(label: String, on: Boolean, f: (Switch) -> Unit) {
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(context, 8f), Ui.dpi(context, 6f), Ui.dpi(context, 8f), Ui.dpi(context, 6f)) }
            r.addView(Ui.tv(this, label, 17f), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(Switch(this).apply { isChecked = on; setOnClickListener { f(this) } })
            box.addView(r)
        }
        box.addView(Ui.tv(this, "Settings", 20f, bold = true))
        val time = Ui.row(this, "Reminder time: %02d:%02d".format(p.hour, p.min), Ui.ACCENT) {}
        time.setOnClickListener {
            TimePickerDialog(this, { _, hh, mm -> p.hour = hh; p.min = mm; time.text = "Reminder time: %02d:%02d".format(hh, mm); Reminder.schedule(this) }, p.hour, p.min, true).show()
        }
        sw("Daily reminder", p.reminder) { s ->
            p.reminder = s.isChecked
            if (s.isChecked && Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 3)
            Reminder.schedule(this)
        }
        box.addView(time)
        sw("Lock with biometrics / passcode", p.lock) { s ->
            if (s.isChecked) authenticate("Enable lock", { p.lock = true }, { s.isChecked = false }) else authenticate("Disable lock", { p.lock = false }, { s.isChecked = true })
        }
        box.addView(Ui.row(this, "Export everything (zip)", Ui.ACCENT) {
            close()
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
                .putExtra(Intent.EXTRA_TITLE, "Journal-" + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) + ".zip"), 7)
        })
    }

    override fun onActivityResult(rc: Int, res: Int, data: Intent?) {
        val u = data?.data
        if (rc == 7 && res == RESULT_OK && u != null) thread {
            val ok = runCatching { contentResolver.openOutputStream(u)!!.use { Files.export(this, it) } }.isSuccess
            runOnUiThread { Ui.toast(this, if (ok) "Exported" else "Export failed") }
        }
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(i: Int) = rows[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(i: Int) = if (rows[i] is String) 0 else 1
        override fun isEnabled(i: Int) = rows[i] !is String
        override fun getView(i: Int, v: View?, p: ViewGroup): View {
            val r = rows[i]
            if (r is String) return ((v as? TextView) ?: Ui.tv(this@MainActivity, "", 13f, Ui.sub(this@MainActivity), true).apply {
                setPadding(Ui.dpi(context, 24f), Ui.dpi(context, 16f), 0, Ui.dpi(context, 4f))
            }).apply { text = r.uppercase() }
            val c = (v?.tag as? CardView) ?: CardView()
            c.bind(r as Entry)
            return c.v
        }
    }

    private inner class CardView {
        val v = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }.also { it.tag = this }
        private val mosaic = MosaicView(this@MainActivity)
        private val title = Ui.tv(this@MainActivity, "", 18f, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        private val body = Ui.tv(this@MainActivity, "", 15f, Ui.sub(this@MainActivity)).apply { maxLines = 4; ellipsize = TextUtils.TruncateAt.END }
        private val meta = Ui.tv(this@MainActivity, "", 13f, Ui.sub(this@MainActivity))
        private val bm = Ui.icon(this@MainActivity, R.drawable.ic_bookmark, 18f, Ui.ACCENT)
        private val more = ImageView(this@MainActivity)
        private lateinit var e: Entry

        init {
            val d = { x: Float -> Ui.dpi(this@MainActivity, x) }
            val card = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; background = Ui.round(Ui.card(context), Ui.dp(context, 24f)) }
            card.clipToOutline = true
            card.outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, Ui.dp(v.context, 24f)) }
            card.addView(mosaic, LinearLayout.LayoutParams(-1, d(190f)))
            val inner = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; setPadding(d(18f), d(14f), d(10f), d(14f)) }
            val tr = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            tr.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
            more.apply { setImageResource(R.drawable.ic_more_horiz); imageTintList = android.content.res.ColorStateList.valueOf(Ui.sub(context)); setPadding(d(10f), d(6f), d(10f), d(6f)); setOnClickListener { menu(it) } }
            tr.addView(more, LinearLayout.LayoutParams(d(44f), d(36f)))
            inner.addView(tr); inner.addView(body)
            val mr = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, d(8f), d(8f), 0) }
            mr.addView(meta, LinearLayout.LayoutParams(0, -2, 1f)); mr.addView(bm, LinearLayout.LayoutParams(d(18f), d(18f)))
            inner.addView(mr); card.addView(inner)
            v.setPadding(d(16f), d(6f), d(16f), d(6f)); v.addView(card, -1, -2)
            v.setOnClickListener { open(e.id, card) }
            v.setOnTouchListener { vv, ev -> when (ev.action) { MotionEvent.ACTION_DOWN -> Motion.press(card); MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Motion.release(card) }; false }
        }

        fun bind(x: Entry) {
            e = x
            mosaic.visibility = if (x.photos.isEmpty()) View.GONE else View.VISIBLE
            mosaic.set(x.photos.map { Files.file(this@MainActivity, it) })
            title.text = x.title; title.visibility = if (x.title.isBlank()) View.GONE else View.VISIBLE
            body.text = x.body; body.visibility = if (x.body.isBlank()) View.GONE else View.VISIBLE
            val mood = if (x.mood in EditorActivity.MOODS.indices) EditorActivity.MOODS[x.mood] + "  " else ""
            meta.text = mood + day.format(Date(x.date)) + (if (x.audio.isNotEmpty()) "  🎙" else "") + (if (x.place.isNotBlank()) "  ·  " + x.place else "")
            bm.visibility = if (x.bookmark) View.VISIBLE else View.GONE
        }

        private fun menu(anchor: View) = PopupMenu(this@MainActivity, anchor).apply {
            menu.add(0, 1, 0, "Edit"); menu.add(0, 2, 1, if (e.bookmark) "Remove bookmark" else "Bookmark"); menu.add(0, 3, 2, "Delete")
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> open(e.id, v)
                    2 -> { e.bookmark = !e.bookmark; db.save(e); load() }
                    3 -> AlertDialog.Builder(this@MainActivity).setTitle("Delete this entry?").setMessage("This cannot be undone.")
                        .setNegativeButton("Cancel", null).setPositiveButton("Delete") { _, _ -> db.delete(e.id); load() }.show()
                }
                true
            }
        }.show()
    }
}
