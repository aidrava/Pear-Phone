package xyz.pearos.apps

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.widget.RemoteViews
import java.time.Instant
import java.time.ZoneOffset
import kotlin.concurrent.thread

/** iOS-style weather widget for the place last opened in Weather. Never asks for a new position itself. */
class WeatherWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        draw(c)
        val p = place(c) ?: return
        if (System.currentTimeMillis() - (Weather.cached(c, p)?.at ?: 0) < 25 * 60_000) return
        val done = goAsync()
        thread { runCatching { Weather.load(c, p) }; runCatching { draw(c) }; done.finish() }
    }
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = draw(c)

    companion object {
        private fun place(c: Context) = Weather.places(c).let { l -> l.find { it.key == Weather.prefs(c).getString("last", "") } ?: l.firstOrNull() }

        /** Redraws every copy from the saved forecast. */
        fun draw(c: Context) {
            val m = AppWidgetManager.getInstance(c)
            for (id in m.getAppWidgetIds(ComponentName(c, WeatherWidget::class.java))) {
                val o = m.getAppWidgetOptions(id)
                val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 340
                val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).takeIf { it > 0 } ?: 160
                val open = PendingIntent.getActivity(c, 7, Intent(c, WeatherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
                m.updateAppWidget(id, RemoteViews(c.packageName, R.layout.widget_weather).apply {
                    setImageViewBitmap(R.id.pic, picture(c, w.coerceIn(120, 420), h.coerceIn(80, 400))); setOnClickPendingIntent(R.id.root, open)
                })
            }
        }

        private fun picture(c: Context, wd: Int, hd: Int): Bitmap {
            val d = c.resources.displayMetrics.density.coerceAtMost(2.5f); val W = wd * d; val H = hd * d
            val b = Bitmap.createBitmap(W.toInt(), H.toInt(), Bitmap.Config.ARGB_8888); val g = Canvas(b)
            fun view(v: View, x: Float, y: Float, w: Float, h: Float) {
                v.measure(View.MeasureSpec.makeMeasureSpec(w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h.toInt(), View.MeasureSpec.EXACTLY))
                v.layout(0, 0, w.toInt(), h.toInt()); g.save(); g.translate(x, y); v.draw(g); g.restore()
            }
            fun text(s: String, x: Float, y: Float, size: Float, face: String = "sans-serif", color: Int = Color.WHITE, align: Paint.Align = Paint.Align.LEFT, max: Float = W) {
                val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size * d; this.color = color; typeface = Typeface.create(face, Typeface.NORMAL); textAlign = align }
                g.drawText(TextUtils.ellipsize(s, p, max, TextUtils.TruncateAt.END).toString(), x, y, p)
            }
            val pad = 16 * d; val bold = "sans-serif-medium"; val dim = 0xCCFFFFFF.toInt()
            val p = place(c); val x = p?.let { Weather.cached(c, it) }
            if (p == null || x == null) {
                view(Sky(c, 0, true), 0f, 0f, W, H)
                text(p?.name ?: "Weather", pad, 30 * d, 17f, bold); text(if (p == null) "Tap to choose a city" else "Tap to update", pad, 52 * d, 14f, color = dim)
                return b
            }
            view(Sky(c, Weather.kind(x.code), x.day), 0f, 0f, W, H)
            val half = W / 2 - pad
            text(if (p.here && p.sub.isNotEmpty()) p.sub else p.name, pad, 28 * d, 16f, bold, max = half)
            text(Weather.deg(c, x.temp), pad, 70 * d, 42f, "sans-serif-light")
            view(WxIcon(c, Weather.kind(x.code), x.day), W - pad - 24 * d, 12 * d, 24 * d, 24 * d)
            text(Weather.name(x.code, x.day), W - pad, 52 * d, 13f, bold, align = Paint.Align.RIGHT, max = half)
            val now = System.currentTimeMillis() / 1000
            x.days.firstOrNull { it.t + 86_400 > now }?.let { text("H:${Weather.deg(c, it.hi)}  L:${Weather.deg(c, it.lo)}", W - pad, 70 * d, 13f, bold, align = Paint.Align.RIGHT) }
            val hs = x.hours.filter { it.t + 3600 > now }.take(6)
            if (hd < 140 || hs.isEmpty()) return b
            val cell = (W - 2 * pad) / hs.size; val top = H - 72 * d; val h24 = android.text.format.DateFormat.is24HourFormat(c)
            hs.forEachIndexed { i, o ->
                val cx = pad + cell * (i + .5f); val t = Instant.ofEpochSecond(o.t).atOffset(ZoneOffset.ofTotalSeconds(x.off)).hour
                text(if (i == 0) "Now" else if (h24) "%02d".format(t) else "${(t + 11) % 12 + 1} ${if (t < 12) "AM" else "PM"}", cx, top + 10 * d, 11f, bold, dim, Paint.Align.CENTER)
                view(WxIcon(c, Weather.kind(o.code), o.day), cx - 12 * d, top + 17 * d, 24 * d, 24 * d)
                text(Weather.deg(c, o.temp), cx, top + 59 * d, 14f, bold, align = Paint.Align.CENTER)
            }
            return b
        }
    }
}
