package foundation.e.blisslauncher.lock

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.Notification
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import foundation.e.blisslauncher.features.notification.NotificationService
import foundation.e.blisslauncher.glass.GlassPainter
import foundation.e.blisslauncher.glass.Motion
import kotlin.math.abs

fun visibleNotifications(): List<StatusBarNotification> =
    NotificationService.current()
        .filter { it.isClearable && it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
        .sortedByDescending { it.postTime }

/** True when the phone is locked with a PIN and the user keeps notification text private. */
fun hidePrivate(c: Context): Boolean {
    val guard = c.getSystemService(KeyguardManager::class.java)
    return guard.isDeviceSecure && guard.isDeviceLocked &&
        Settings.Secure.getInt(c.contentResolver, "lock_screen_allow_private_notifications", 0) == 0
}

/** One glass notification. Tap opens it, a sideways swipe clears it. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class NotificationCard(c: Context, private val n: StatusBarNotification, hide: Boolean, private val open: () -> Unit) : FrameLayout(c) {
    private val d = resources.displayMetrics.density
    private val painter = GlassPainter(d).apply { tint = 0x40303038 }
    private val r = RectF()
    private var x0 = 0f
    private var drag = false
    private fun px(v: Int) = (v * d).toInt()

    init {
        setWillNotDraw(false)
        setPadding(px(12), px(11), px(14), px(11))
        val pm = c.packageManager
        val app = runCatching { pm.getApplicationInfo(n.packageName, 0) }.getOrNull()
        val x = n.notification.extras
        addView(ImageView(c).apply { setImageDrawable(app?.loadIcon(pm)) }, LayoutParams(px(36), px(36), Gravity.CENTER_VERTICAL))
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        fun line(t: CharSequence?, bold: Boolean, lines: Int) {
            if (t.isNullOrBlank()) return
            col.addView(TextView(c).apply {
                text = t; textSize = 14.5f; setTextColor(Color.WHITE); maxLines = lines; ellipsize = TextUtils.TruncateAt.END
                if (bold) { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); setPadding(0, 0, px(44), 0) }
            })
        }
        val label = app?.loadLabel(pm) ?: n.packageName
        line(if (hide) label else x.getCharSequence(Notification.EXTRA_TITLE) ?: label, true, 1)
        line(if (hide) "Notification" else x.getCharSequence(Notification.EXTRA_TEXT), false, 2)
        addView(col, LayoutParams(-1, -2, Gravity.CENTER_VERTICAL).apply { leftMargin = px(48) })
        addView(TextView(c).apply {
            val m = (System.currentTimeMillis() - n.postTime) / DateUtils.MINUTE_IN_MILLIS
            text = when { m < 1 -> "now"; m < 60 -> "${m}m"; m < 1440 -> "${m / 60}h"; else -> "${m / 1440}d" }
            textSize = 12f; setTextColor(0x99FFFFFF.toInt())
        }, LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8) }
    }

    override fun onDraw(c: Canvas) { r.set(0f, 0f, width.toFloat(), height.toFloat()); painter.draw(c, r, 22 * d) }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val dx = e.rawX - x0
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x0 = e.rawX; drag = false }
            MotionEvent.ACTION_MOVE -> {
                if (!drag && abs(dx) > 12 * d) { drag = true; parent.requestDisallowInterceptTouchEvent(true) }
                if (drag) { translationX = dx; alpha = 1 - abs(dx) / width }
            }
            MotionEvent.ACTION_UP ->
                if (!drag) open()
                else if (abs(dx) > width * 0.35f)
                    animate().translationX(if (dx > 0) width * 1.2f else -width * 1.2f).alpha(0f).setDuration(200)
                        .withEndAction { visibility = View.GONE; NotificationService.clear(n.key) }.start()
                else settle()
            MotionEvent.ACTION_CANCEL -> settle()
        }
        return true
    }

    private fun settle() { animate().translationX(0f).alpha(1f).setDuration(380).setInterpolator(Motion.BOUNCY).start() }
}
