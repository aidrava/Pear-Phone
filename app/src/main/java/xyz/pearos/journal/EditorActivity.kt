package xyz.pearos.journal

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class EditorActivity : BaseActivity() {
    companion object { val MOODS = arrayOf("😞", "😕", "😐", "🙂", "😄") }

    private lateinit var db: Db
    private lateinit var e: Entry
    private lateinit var title: EditText
    private lateinit var body: EditText
    private lateinit var place: EditText
    private lateinit var date: TextView
    private lateinit var mood: TextView
    private lateinit var bmIcon: ImageView
    private lateinit var strip: LinearLayout
    private lateinit var audioRow: GlassBox
    private lateinit var audioLabel: TextView
    private lateinit var micIcon: ImageView
    private val h = Handler(Looper.getMainLooper())
    private val save = Runnable { persist() }
    private val fmt = SimpleDateFormat("EEE, MMM d, yyyy", Locale.getDefault())
    private var rec: MediaRecorder? = null
    private var recName = ""
    private var player: MediaPlayer? = null
    private var camFile: File? = null
    private var loading = true

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        db = Db.get(this)
        window.setBackgroundDrawable(Ui.bg(this))
        val id = b?.getString("id") ?: intent.getStringExtra("id")
        e = (id?.let { db.get(it) }) ?: Entry(id ?: UUID.randomUUID().toString())
        b?.getString("cam")?.let { camFile = File(it) }
        val d = { v: Float -> Ui.dpi(this, v) }
        val root = FrameLayout(this)
        val sv = ScrollView(this).apply { isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(18f), d(12f), d(18f), d(110f)) }
        sv.addView(col)
        // top bar
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(Ui.glassIcon(this, R.drawable.ic_arrow_back_ios_new, 44f).apply { setOnClickListener { finish() } }, LinearLayout.LayoutParams(d(44f), d(44f)))
        date = Ui.tv(this, "", 15f).apply { gravity = Gravity.CENTER; setPadding(d(16f), 0, d(16f), 0) }
        val dateBox = GlassBox(this).apply { addView(date, FrameLayout.LayoutParams(-2, -1)); setOnClickListener { pickDate() } }
        top.addView(dateBox, LinearLayout.LayoutParams(-2, d(40f)).apply { marginStart = d(10f) })
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        mood = Ui.tv(this, "", 20f).apply { gravity = Gravity.CENTER }
        top.addView(GlassBox(this).apply { addView(mood, FrameLayout.LayoutParams(-1, -1)); setOnClickListener { pickMood() } }, LinearLayout.LayoutParams(d(44f), d(44f)).apply { marginEnd = d(8f) })
        val bmBox = Ui.glassIcon(this, R.drawable.ic_bookmark_border, 44f).apply { setOnClickListener { e.bookmark = !e.bookmark; refresh(); persist() } }
        bmIcon = bmBox.getChildAt(0) as ImageView
        top.addView(bmBox, LinearLayout.LayoutParams(d(44f), d(44f)))
        col.addView(top)
        val tw = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { if (!loading) { h.removeCallbacks(save); h.postDelayed(save, 600) } }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        fun field(hint: String, sp: Float, bold: Boolean) = EditText(this).apply {
            this.hint = hint; textSize = sp; background = null; setPadding(0, d(8f), 0, d(8f))
            setTextColor(Ui.text(context)); setHintTextColor(Ui.sub(context)); if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
            addTextChangedListener(tw)
        }
        title = field("Title", 28f, true).apply { setSingleLine(); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        col.addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = d(14f) })
        strip = LinearLayout(this).apply { setPadding(0, d(4f), 0, d(8f)) }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(strip) })
        body = field("Write about your day...", 17f, false).apply { gravity = Gravity.TOP; minLines = 8; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        col.addView(body, LinearLayout.LayoutParams(-1, -2))
        audioLabel = Ui.tv(this, "", 15f).apply { setPadding(d(8f), 0, d(16f), 0); gravity = Gravity.CENTER_VERTICAL }
        audioRow = GlassBox(this).apply {
            radius = -1f
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(d(14f), 0, d(6f), 0)
                addView(Ui.icon(context, R.drawable.ic_play_arrow, 22f, Ui.ACCENT).also { it.layoutParams = LinearLayout.LayoutParams(d(22f), d(22f)) })
                addView(audioLabel)
                addView(Ui.icon(context, R.drawable.ic_close, 20f, Ui.sub(context)).apply {
                    layoutParams = LinearLayout.LayoutParams(d(36f), d(36f)); setPadding(d(8f), d(8f), d(8f), d(8f))
                    setOnClickListener { stopPlay(); File(Files.dir(this@EditorActivity, "audio"), e.audio).delete(); e.audio = ""; refresh(); persist() }
                })
            }, FrameLayout.LayoutParams(-2, -1))
            setOnClickListener { togglePlay() }
        }
        col.addView(audioRow, LinearLayout.LayoutParams(-2, d(44f)).apply { topMargin = d(8f) })
        place = field("Add a place", 15f, false).apply { setSingleLine(); setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0); compoundDrawablePadding = d(8f) }
        place.setCompoundDrawablesRelative(null, null, null, null)
        col.addView(place, LinearLayout.LayoutParams(-1, -2).apply { topMargin = d(8f) })
        root.addView(sv)
        // bottom glass toolbar
        val bar = GlassBox(this).apply { pressable = false }
        val bl = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(d(10f), 0, d(10f), 0) }
        fun tool(res: Int, f: () -> Unit): ImageView = Ui.icon(this, res, 24f, Ui.ACCENT).apply {
            setPadding(d(12f), d(12f), d(12f), d(12f)); layoutParams = LinearLayout.LayoutParams(d(52f), d(52f)); setOnClickListener { f() }
            setOnTouchListener { v, ev -> when (ev.action) { android.view.MotionEvent.ACTION_DOWN -> Motion.press(v); android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> Motion.release(v) }; false }
        }
        bl.addView(tool(R.drawable.ic_photo_library) { startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 1) })
        bl.addView(tool(R.drawable.ic_photo_camera) { camera() })
        micIcon = tool(R.drawable.ic_mic) { toggleRec() }
        bl.addView(micIcon)
        bar.addView(bl, FrameLayout.LayoutParams(-2, -1))
        root.addView(bar, FrameLayout.LayoutParams(-2, d(56f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = d(24f) })
        setContentView(root)

        title.setText(e.title); body.setText(e.body); place.setText(e.place)
        intent.getStringExtra("prompt")?.let { if (b == null && e.body.isEmpty()) { body.setText("$it\n\n"); body.setSelection(body.text.length); body.requestFocus() } }
        loading = false
        refresh()
    }

    private fun refresh() {
        date.text = fmt.format(Date(e.date))
        mood.text = if (e.mood in MOODS.indices) MOODS[e.mood] else "🙂"
        mood.alpha = if (e.mood in MOODS.indices) 1f else 0.4f
        bmIcon.setImageResource(if (e.bookmark) R.drawable.ic_bookmark else R.drawable.ic_bookmark_border)
        bmIcon.imageTintList = android.content.res.ColorStateList.valueOf(if (e.bookmark) Ui.ACCENT else Ui.text(this))
        audioRow.visibility = if (e.audio.isEmpty()) View.GONE else View.VISIBLE
        audioLabel.text = if (player != null) "Playing..." else "Voice note"
        strip.removeAllViews()
        val s = Ui.dpi(this, 110f)
        e.photos.forEach { n ->
            strip.addView(MosaicView(this).apply {
                radii = FloatArray(8) { Ui.dp(context, 16f) }; set(listOf(Files.file(context, n)))
                setOnClickListener { AlertDialog.Builder(this@EditorActivity).setTitle("Remove photo?").setNegativeButton("Cancel", null)
                    .setPositiveButton("Remove") { _, _ -> e.photos.remove(n); Files.file(context, n).delete(); refresh(); persist() }.show() }
            }, LinearLayout.LayoutParams(s, s).apply { marginEnd = Ui.dpi(this@EditorActivity, 8f) })
        }
        strip.visibility = if (e.photos.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun persist() {
        if (loading) return
        e.title = title.text.toString(); e.body = body.text.toString(); e.place = place.text.toString().trim()
        if (e.empty) db.delete(e.id) else db.save(e)
    }

    private fun pickDate() {
        val c = Calendar.getInstance().apply { timeInMillis = e.date }
        DatePickerDialog(this, { _, y, m, dd ->
            val n = Calendar.getInstance().apply { timeInMillis = e.date; set(y, m, dd) }
            e.date = n.timeInMillis; refresh(); persist()
        }, c[Calendar.YEAR], c[Calendar.MONTH], c[Calendar.DAY_OF_MONTH]).show()
    }

    private fun pickMood() = Ui.sheet(this) { box, close ->
        box.addView(Ui.tv(this, "How are you feeling?", 20f, bold = true))
        val r = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dpi(context, 12f), 0, 0) }
        MOODS.forEachIndexed { i, m ->
            r.addView(Ui.tv(this, m, 34f).apply { gravity = Gravity.CENTER
                setOnClickListener { e.mood = if (e.mood == i) -1 else i; refresh(); persist(); close() } }, LinearLayout.LayoutParams(0, Ui.dpi(this, 56f), 1f))
        }
        box.addView(r)
    }

    private fun camera() {
        val f = File(File(cacheDir, "cam").apply { mkdirs() }, UUID.randomUUID().toString() + ".jpg")
        camFile = f
        val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, FileProvider.getUriForFile(this, "xyz.pearos.journal.files", f))
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (i.resolveActivity(packageManager) == null) Ui.toast(this, "No camera app") else startActivityForResult(i, 2)
    }

    override fun onActivityResult(rc: Int, res: Int, data: Intent?) {
        if (res != RESULT_OK) return
        val uris = mutableListOf<android.net.Uri>()
        if (rc == 1) { data?.clipData?.let { c -> for (i in 0 until c.itemCount) uris += c.getItemAt(i).uri } ?: data?.data?.let { uris += it } }
        thread {
            val names = if (rc == 2) listOfNotNull(camFile?.let { f -> Files.importPhoto(this) { f.inputStream() }.also { f.delete() } })
            else uris.mapNotNull { u -> Files.importPhoto(this) { contentResolver.openInputStream(u) } }
            runOnUiThread { e.photos.addAll(names); refresh(); persist() }
        }
    }

    // voice note
    private fun toggleRec() {
        if (rec != null) { stopRec(); return }
        if (checkSelfPermission("android.permission.RECORD_AUDIO") != PackageManager.PERMISSION_GRANTED) { requestPermissions(arrayOf("android.permission.RECORD_AUDIO"), 5); return }
        stopPlay()
        recName = UUID.randomUUID().toString() + ".m4a"
        @Suppress("DEPRECATION")
        rec = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC); setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC); setOutputFile(File(Files.dir(this@EditorActivity, "audio"), recName).path)
            runCatching { prepare(); start() }.onFailure { rec = null; Ui.toast(this@EditorActivity, "Recording failed"); return }
        }
        micIcon.imageTintList = android.content.res.ColorStateList.valueOf(0xFFFF453A.toInt()); micIcon.setImageResource(R.drawable.ic_stop)
    }

    private fun stopRec() {
        runCatching { rec?.stop() }; rec?.release(); rec = null
        micIcon.imageTintList = android.content.res.ColorStateList.valueOf(Ui.ACCENT); micIcon.setImageResource(R.drawable.ic_mic)
        if (e.audio.isNotEmpty()) File(Files.dir(this, "audio"), e.audio).delete()
        e.audio = recName; refresh(); persist()
    }

    override fun onRequestPermissionsResult(rc: Int, p: Array<out String>, g: IntArray) { if (rc == 5 && g.firstOrNull() == PackageManager.PERMISSION_GRANTED) toggleRec() }

    private fun togglePlay() {
        if (player != null) { stopPlay(); return }
        player = MediaPlayer().apply { setDataSource(File(Files.dir(this@EditorActivity, "audio"), e.audio).path); prepare(); setOnCompletionListener { stopPlay() }; start() }
        refresh()
    }
    private fun stopPlay() { player?.release(); player = null; if (::audioLabel.isInitialized) audioLabel.text = "Voice note" }

    override fun onPause() { if (rec != null) stopRec(); stopPlay(); h.removeCallbacks(save); persist(); super.onPause() }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("id", e.id); camFile?.let { o.putString("cam", it.path) } }
}
