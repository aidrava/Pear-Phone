package foundation.e.blisslauncher.control

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import android.widget.TextView
import foundation.e.blisslauncher.core.customviews.BlurBackgroundView
import foundation.e.blisslauncher.features.notification.NotificationService
import foundation.e.blisslauncher.glass.Motion
import foundation.e.blisslauncher.lock.MediaCard
import foundation.e.blisslauncher.lock.NotificationCard
import foundation.e.blisslauncher.lock.hidePrivate
import foundation.e.blisslauncher.lock.nowPlaying
import foundation.e.blisslauncher.lock.openPlayer
import foundation.e.blisslauncher.lock.visibleNotifications

/** iOS-style Notification Centre: slides down with the finger from the top-left edge, swipe up to close. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class NotificationCenter(c: Context, private val gone: () -> Unit) : FrameLayout(c) {
    private val d = resources.displayMetrics.density
    private val screen = resources.displayMetrics.heightPixels.toFloat()
    private val sheet = FrameLayout(c)
    private val list = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = object : ScrollView(c) {
        override fun onTouchEvent(e: MotionEvent) = canScrollVertically(1) && super.onTouchEvent(e)
    }
    private val back = BlurBackgroundView(c, null)
    private var y0 = 0f
    private var anim: ValueAnimator? = null

    var progress = 0f
        set(v) {
            field = v.coerceIn(0f, 1.05f)
            back.alpha = field.coerceAtMost(1f)
            sheet.translationY = (field - 1) * screen
        }

    init {
        isFocusableInTouchMode = true
        addView(back, -1, -1)
        back.foreground = ColorDrawable(0x73000000)
        addView(sheet, -1, -1)
        fun px(v: Int) = (v * d).toInt()
        fun clock(f: String, size: Float, top: Int, f24: String = f) = sheet.addView(TextClock(c).apply {
            format12Hour = f; format24Hour = f24; textSize = size; gravity = Gravity.CENTER; includeFontPadding = false
            setTextColor(Color.WHITE); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }, LayoutParams(-1, -2).apply { topMargin = px(top) })
        clock("EEEE d MMMM", 18f, 52)
        clock("h:mm", 76f, 76, "H:mm")
        sheet.addView(TextView(c).apply {
            text = "Notification Centre"; textSize = 20f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        }, LayoutParams(-2, -2).apply { topMargin = px(186); leftMargin = px(18) })
        sheet.addView(TextView(c).apply {
            text = "Clear"; textSize = 15f; setTextColor(Color.WHITE); setPadding(px(14), px(8), px(14), px(8))
            setOnClickListener { visibleNotifications().forEach { NotificationService.clear(it.key) }; settle(false) }
        }, LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { topMargin = px(181); rightMargin = px(8) })
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(list, LayoutParams(-1, -2))
        sheet.addView(scroll, LayoutParams(-1, -1).apply { topMargin = px(216); bottomMargin = px(40); leftMargin = px(12); rightMargin = px(12) })
        val all = visibleNotifications()
        val hide = hidePrivate(c)
        val media = nowPlaying(c)
        media?.let { m -> list.addView(MediaCard(c, m) { settle(false); openPlayer(c, m) }) }
        all.forEach { n -> list.addView(NotificationCard(c, n, hide) { settle(false); runCatching { n.notification.contentIntent?.send() } }) }
        if (all.isEmpty() && media == null) list.addView(TextView(c).apply {
            text = "No Notifications"; textSize = 16f; gravity = Gravity.CENTER; setTextColor(0x99FFFFFF.toInt()); setPadding(0, px(60), 0, 0)
        })
        progress = 0f
    }

    fun settle(open: Boolean) {
        anim?.cancel()
        anim = ValueAnimator.ofFloat(progress, if (open) 1f else 0f).apply {
            duration = if (open) 460 else 300
            interpolator = Motion.SMOOTH
            addUpdateListener {
                progress = it.animatedValue as Float
                if (!open && it.animatedFraction == 1f) post { gone() }
            }
            start()
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_UP) settle(false)
        return true
    }

    // Swipe up closes, unless the list can still scroll and the finger started on it.
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) y0 = e.rawY
        val onList = scroll.canScrollVertically(1) && y0 in 216 * d..screen - 60 * d
        return e.actionMasked == MotionEvent.ACTION_MOVE && y0 - e.rawY > 14 * d && !onList
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> progress = 1 + (e.rawY - y0).coerceAtMost(0f) / screen
            MotionEvent.ACTION_UP -> settle(progress > 0.88f)
            MotionEvent.ACTION_CANCEL -> settle(true)
        }
        return true
    }
}
