package xyz.pearos.camera

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.*
import android.widget.*

/** Draws the guide over the stock Samsung camera: one untouchable full-screen guide window plus a small draggable control window. */
class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var guide: View? = null
    private var ctl: View? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (i?.action == "close") { stopSelf(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("g", "Guides", NotificationManager.IMPORTANCE_LOW))
        val close = PendingIntent.getService(this, 0, Intent(this, OverlayService::class.java).setAction("close"), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "g").setSmallIcon(R.drawable.ic_grid_on).setContentTitle("Camera guides on")
            .addAction(Notification.Action.Builder(null, "Close guides", close).build()).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        if (guide == null) show()
        return START_NOT_STICKY
    }

    private fun show() {
        Params.load(this)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val d = resources.displayMetrics.density
        val g = GuideView(this); guide = g
        wm.addView(g, WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val label = TextView(this).apply { setTextColor(0xFFFFD60A.toInt()); textSize = 13f; setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt()); gravity = Gravity.CENTER }
        fun upd() { label.text = "Guide: " + GuideView.NAMES[Params.guide]; g.invalidate() }
        val seek = SeekBar(this).apply { max = 90; progress = Params.opacity - 10; setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { Params.opacity = p + 10; Params.save(); g.invalidate() }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {} }) }
        val close = TextView(this).apply { text = "Close"; setTextColor(0xFFFF453A.toInt()); gravity = Gravity.CENTER; setPadding(0, (8 * d).toInt(), 0, (8 * d).toInt()); setOnClickListener { stopSelf() } }
        label.setOnClickListener { Params.guide = (Params.guide + 1) % GuideView.NAMES.size; Params.save(); upd() }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; addView(label); addView(seek); addView(close) }
        val btn = GlassButton(this, R.drawable.ic_grid_on)
        col.addView(btn, LinearLayout.LayoutParams((48 * d).toInt(), (48 * d).toInt())); col.addView(panel, LinearLayout.LayoutParams((200 * d).toInt(), -2))
        col.background = GradientDrawable().apply { setColor(0x00000000); cornerRadius = 24 * d }
        upd()
        val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.TOP or Gravity.START; x = (16 * d).toInt(); y = (120 * d).toInt() }
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false
        btn.setOnTouchListener { _, e -> when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false }
            MotionEvent.ACTION_MOVE -> { if (Math.abs(e.rawX - dx) + Math.abs(e.rawY - dy) > 12 * d) moved = true; if (moved) { lp.x = sx + (e.rawX - dx).toInt(); lp.y = sy + (e.rawY - dy).toInt(); wm.updateViewLayout(col, lp) } }
            MotionEvent.ACTION_UP -> if (!moved) panel.visibility = if (panel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }; true }
        ctl = col; wm.addView(col, lp)
    }

    override fun onDestroy() { guide?.let { wm.removeView(it) }; ctl?.let { wm.removeView(it) }; guide = null; ctl = null; super.onDestroy() }
}
