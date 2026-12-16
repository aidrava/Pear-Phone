package foundation.e.blisslauncher.features.launcher

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import foundation.e.blisslauncher.R
import foundation.e.blisslauncher.core.Utilities
import foundation.e.blisslauncher.core.customviews.BlurBackgroundView
import foundation.e.blisslauncher.core.database.model.ApplicationItem
import foundation.e.blisslauncher.core.utils.AppUtils
import foundation.e.blisslauncher.glass.GlassPainter
import foundation.e.blisslauncher.glass.Motion
import kotlin.math.abs

/**
 * iOS App Library. A layer over the workspace, not a pager page: the drag-and-drop code indexes
 * pager children everywhere. HorizontalPager forwards overscroll past the last page to [drag].
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class AppLibrary(private val host: LauncherActivity, private val behind: List<View>) : FrameLayout(host) {
    private val d = resources.displayMetrics.density
    private val w = resources.displayMetrics.widthPixels
    private val body = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(host).apply { isVerticalScrollBarEnabled = false; clipToPadding = false }
    private val search = EditText(host)
    private var apps = listOf<ApplicationItem>()
    private var category: String? = null
    private var dirty = true
    private var loading = false
    private var anim: ValueAnimator? = null
    private val packages =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                dirty = true
                if (progress > 0f) load()
            }
        }

    var progress = 0f
        private set(v) {
            field = v.coerceIn(0f, 1f)
            visibility = if (field > 0f) VISIBLE else GONE
            translationX = (1 - field) * w
            behind.forEach { it.alpha = 1 - field }
        }

    init {
        addView(BlurBackgroundView(host, null).apply { foreground = ColorDrawable(0x59000000) }, -1, -1)
        val col = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(40), dp(18), 0) }
        val bar = Glass(22 * d)
        search.apply {
            background = null
            hint = "App Library"
            gravity = Gravity.CENTER
            textSize = 17f
            setTextColor(Color.WHITE)
            setHintTextColor(0xB3FFFFFF.toInt())
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(
                object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) = render()
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                }
            )
            setOnFocusChangeListener { _, _ -> render() }
        }
        bar.addView(search, -1, -1)
        col.addView(bar, LinearLayout.LayoutParams(-1, dp(44)))
        scroll.setPadding(0, dp(14), 0, dp(40))
        scroll.addView(body)
        col.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(col, -1, -1)
        isClickable = true
        progress = 0f
        postDelayed({ load() }, 3000)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.registerReceiver(
            packages,
            IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
        )
    }

    override fun onDetachedFromWindow() {
        context.unregisterReceiver(packages)
        super.onDetachedFromWindow()
    }

    private fun dp(v: Int) = (v * d).toInt()

    // Opening and closing

    fun drag(dx: Float) {
        anim?.cancel()
        if (dirty) load()
        progress += dx / w
    }

    fun settle(velocityX: Float) = animateTo(if (abs(velocityX) > 600) velocityX < 0 else progress > 0.35f)

    /** One step back: search, then category, then the library. Returns false if nothing was open. */
    fun back(): Boolean {
        if (progress == 0f) return false
        when {
            search.hasFocus() || search.text.isNotEmpty() -> endSearch()
            category != null -> { category = null; render() }
            else -> animateTo(false)
        }
        return true
    }

    fun close() {
        if (progress > 0f) { endSearch(); animateTo(false) }
    }

    private fun endSearch() {
        search.setText("")
        search.clearFocus()
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
    }

    private fun animateTo(open: Boolean) {
        anim?.cancel()
        anim =
            ValueAnimator.ofFloat(progress, if (open) 1f else 0f).apply {
                duration = 420
                interpolator = Motion.SMOOTH
                addUpdateListener {
                    progress = it.animatedValue as Float
                    if (!open && it.animatedFraction == 1f) { category = null; render() }
                }
                start()
            }
    }

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var tracker: VelocityTracker? = null

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = e.rawX; downY = e.rawY; lastX = downX
        }
        val dx = e.rawX - downX
        return e.actionMasked == MotionEvent.ACTION_MOVE && dx > 12 * d && dx > 1.5f * abs(e.rawY - downY)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        // Raw coordinates: this view moves under the finger.
        val t = tracker ?: VelocityTracker.obtain().also { tracker = it }
        val raw = MotionEvent.obtain(e).apply { setLocation(e.rawX, e.rawY) }
        t.addMovement(raw)
        raw.recycle()
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { drag(lastX - e.rawX); lastX = e.rawX }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                t.computeCurrentVelocity(1000)
                settle(t.xVelocity)
                t.recycle()
                tracker = null
            }
        }
        return true
    }

    // Content

    private fun load() {
        if (loading) return
        loading = true
        dirty = false
        Utilities.THREAD_POOL_EXECUTOR.execute {
            val all = runCatching { AppUtils.loadAll(context.applicationContext).values.toList() }.getOrDefault(emptyList())
            post {
                loading = false
                apps = all.sortedBy { it.title.toString().lowercase() }
                render()
            }
        }
    }

    private fun categoryOf(a: ApplicationItem): String {
        val p = a.packageName
        HINTS.firstOrNull { (k, _) -> k.containsMatchIn(p) }?.let { return it.second }
        val info = runCatching { context.packageManager.getApplicationInfo(p, 0) }.getOrNull()
        return when (info?.category) {
            ApplicationInfo.CATEGORY_GAME -> "Games"
            ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO -> "Entertainment"
            ApplicationInfo.CATEGORY_IMAGE -> "Creativity"
            ApplicationInfo.CATEGORY_SOCIAL -> "Social"
            ApplicationInfo.CATEGORY_NEWS -> "Reading"
            ApplicationInfo.CATEGORY_MAPS -> "Travel"
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
            else -> if (info != null && info.flags and ApplicationInfo.FLAG_SYSTEM != 0) "Utilities" else "Other"
        }
    }

    private fun render() {
        body.removeAllViews()
        val q = search.text.toString().trim()
        val cat = category
        when {
            q.isNotEmpty() -> list(apps.filter { it.title.toString().contains(q, true) })
            search.hasFocus() -> list(apps)
            cat != null -> {
                body.addView(label("‹  $cat", 28f).apply {
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setPadding(dp(4), dp(4), 0, dp(16))
                    setOnClickListener { back() }
                })
                grid(apps.filter { categoryOf(it) == cat })
            }
            else -> categories()
        }
    }

    private fun label(s: CharSequence, size: Float) =
        TextView(context).apply { text = s; textSize = size; setTextColor(Color.WHITE); isSingleLine = true }

    private fun icon(a: ApplicationItem, named: Boolean): View =
        host.prepareSuggestedApp(a).apply {
            (parent as? ViewGroup)?.removeView(this)
            findViewById<View>(R.id.app_label).visibility = if (named) VISIBLE else GONE
            findViewById<View>(R.id.app_icon).setOnLongClickListener {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}"))
                )
                true
            }
        }

    private fun categories() {
        val groups = apps.groupBy { categoryOf(it) }.toList().sortedBy { ORDER.indexOf(it.first).let { i -> if (i < 0) 99 else i } }
        val gap = dp(16)
        val size = (w - dp(36) - gap) / 2
        val cell = (size - dp(16)) / 2
        val table = GridLayout(context).apply { columnCount = 2 }
        groups.forEachIndexed { i, (name, items) ->
            val box = Glass(30 * d)
            fun put(v: View, at: Int) =
                box.addView(v, LayoutParams(cell, cell).apply {
                    leftMargin = dp(8) + at % 2 * cell
                    topMargin = dp(8) + at / 2 * cell
                })
            val big = if (items.size > 4) 3 else items.size
            items.take(big).forEachIndexed { k, a -> put(icon(a, false), k) }
            if (items.size > 4) {
                val more = GridLayout(context).apply { columnCount = 2; setPadding(dp(8), dp(8), dp(8), dp(8)) }
                val s = (cell - dp(16)) / 2
                items.drop(3).take(4).forEach { a ->
                    more.addView(
                        ImageView(context).apply { setImageDrawable(a.icon); setPadding(dp(3), dp(3), dp(3), dp(3)) },
                        ViewGroup.LayoutParams(s, s)
                    )
                }
                more.setOnClickListener { category = name; render(); scroll.scrollTo(0, 0) }
                put(more, 3)
            }
            box.setOnClickListener { category = name; render(); scroll.scrollTo(0, 0) }
            val wrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            wrap.addView(box, LinearLayout.LayoutParams(size, size))
            wrap.addView(label(name, 13f).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(14)) }, LinearLayout.LayoutParams(size, -2))
            table.addView(wrap, GridLayout.LayoutParams().apply { width = size; if (i % 2 == 0) rightMargin = gap })
        }
        body.addView(table)
    }

    private fun grid(items: List<ApplicationItem>) {
        val cell = (w - dp(36)) / 4
        val table = GridLayout(context).apply { columnCount = 4 }
        items.forEach { table.addView(icon(it, true), ViewGroup.LayoutParams(cell, (cell * 1.25f).toInt())) }
        body.addView(table)
    }

    private fun list(items: List<ApplicationItem>) =
        items.forEach { a ->
            body.addView(
                LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    val v = icon(a, false)
                    addView(v, LinearLayout.LayoutParams(dp(64), dp(60)))
                    addView(label(a.title, 17f).apply { setPadding(dp(10), 0, 0, 0) })
                    setOnClickListener { v.findViewById<View>(R.id.app_icon).performClick() }
                }
            )
        }

    private inner class Glass(private val radius: Float) : FrameLayout(host) {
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

    private companion object {
        val ORDER = listOf("Social", "Entertainment", "Productivity", "Creativity", "Utilities", "Reading", "Travel", "Shopping & Finance", "Games", "Other")
        // Many apps declare no category, so match well-known packages first.
        val HINTS =
            listOf(
                "instagram|facebook|whatsapp|telegram|messag|dialer|contacts|tachyon|discord|twitter|snapchat" to "Social",
                "youtube|music|netflix|spotify|video|\\.fm$" to "Entertainment",
                "camera|gallery|photos|journal" to "Creativity",
                "reader|tachi|komikku|shiro|books|news" to "Reading",
                "docs|keep|calendar|\\.gm$|office|tracker" to "Productivity",
                "maps|uber|ola" to "Travel",
                "vending|samsungapps|airtel|paytm|phonepe|amazon|flipkart|bank" to "Shopping & Finance",
                "play\\.games|gamehome" to "Games",
                "chrome|browser|settings|calculator|clock|myfiles|launcher|editor|quicksearch|toolkit|inputmethod" to "Utilities"
            ).map { Regex(it.first) to it.second }
    }
}
