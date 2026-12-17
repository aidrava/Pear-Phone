package foundation.e.blisslauncher.lock

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.text.TextUtils
import android.text.format.DateUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import foundation.e.blisslauncher.R
import foundation.e.blisslauncher.features.notification.NotificationService
import foundation.e.blisslauncher.glass.GlassPainter
import foundation.e.blisslauncher.glass.Motion

private fun playing(m: MediaController) =
    m.playbackState?.state.let { it == PlaybackState.STATE_PLAYING || it == PlaybackState.STATE_BUFFERING }

/** The playing app's session, otherwise a paused one that still has a title. Needs notification access. */
fun nowPlaying(c: Context): MediaController? = runCatching {
    val all = c.getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(c, NotificationService::class.java))
    all.firstOrNull { playing(it) }
        ?: all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PAUSED && it.metadata?.description?.title != null }
}.getOrNull()

/** Cover of the current song, otherwise the player's icon. */
fun artOf(c: Context, m: MediaController): Drawable? {
    val x = m.metadata
    val b = x?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: x?.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: x?.description?.iconBitmap
    return if (b != null) BitmapDrawable(c.resources, b) else runCatching { c.packageManager.getApplicationIcon(m.packageName) }.getOrNull()
}

/** The player's own screen, or the app when it does not offer one. */
fun openPlayer(c: Context, m: MediaController) {
    runCatching { m.sessionActivity!!.send() }.onFailure {
        runCatching { c.startActivity(c.packageManager.getLaunchIntentForPackage(m.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

/** iOS "Now Playing" card for Notification Centre and the lock screen. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class MediaCard(c: Context, private val m: MediaController, private val open: () -> Unit) : FrameLayout(c) {
    private val d = resources.displayMetrics.density
    private val painter = GlassPainter(d).apply { tint = 0x40303038 }
    private val r = RectF()
    private fun px(v: Int) = (v * d).toInt()
    private val art = ImageView(c).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = GradientDrawable().apply { cornerRadius = 8 * d; setColor(0x33FFFFFF) }
        clipToOutline = true
    }
    private val title = label(15f, Color.WHITE, true)
    private val artist = label(14f, 0xB3FFFFFF.toInt(), false)
    private val past = label(11f, 0x99FFFFFF.toInt(), false)
    private val rest = label(11f, 0x99FFFFFF.toInt(), false)
    private val bar = Bar()
    private val play = button(R.drawable.cc_play_arrow, 38) { if (playing(m)) m.transportControls.pause() else m.transportControls.play() }
    private val tick = object : Runnable { override fun run() { time(); postDelayed(this, 1000) } }
    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(x: MediaMetadata?) = show()
        override fun onPlaybackStateChanged(x: PlaybackState?) = show()
        override fun onSessionDestroyed() { visibility = View.GONE }
    }

    init {
        setWillNotDraw(false)
        setPadding(px(14), px(14), px(14), px(8))
        val col = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        val head = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(art, LinearLayout.LayoutParams(px(48), px(48)))
        head.addView(LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(title); addView(artist) },
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = px(12) })
        head.setOnClickListener { open() }
        col.addView(head)
        col.addView(bar, LinearLayout.LayoutParams(-1, px(24)).apply { topMargin = px(6) })
        col.addView(FrameLayout(c).apply { addView(past, FrameLayout.LayoutParams(-2, -2)); addView(rest, FrameLayout.LayoutParams(-2, -2, Gravity.END)) })
        col.addView(LinearLayout(c).apply {
            gravity = Gravity.CENTER
            addView(button(R.drawable.cc_skip_previous, 32) { m.transportControls.skipToPrevious() })
            addView(play)
            addView(button(R.drawable.cc_skip_next, 32) { m.transportControls.skipToNext() })
        })
        addView(col, LayoutParams(-1, -2))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8) }
        show()
    }

    private fun label(size: Float, color: Int, bold: Boolean) = TextView(context).apply {
        textSize = size; setTextColor(color); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun button(icon: Int, size: Int, tap: () -> Unit) = ImageView(context).apply {
        setImageResource(icon); setColorFilter(Color.WHITE)
        val p = px((56 - size) / 2); setPadding(p, p, p, p)
        layoutParams = LinearLayout.LayoutParams(px(56), px(56)).apply { leftMargin = px(12); rightMargin = px(12) }
        setOnTouchListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) v.animate().scaleX(.85f).scaleY(.85f).setDuration(90).start()
            else if (e.actionMasked != MotionEvent.ACTION_MOVE) Motion.release(v)
            false
        }
        setOnClickListener { runCatching(tap) }
    }

    private fun show() {
        val x = m.metadata
        val t = x?.description
        title.text = t?.title ?: runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(m.packageName, 0)) } }.getOrDefault("Playing")
        artist.text = x?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: t?.subtitle ?: ""
        artist.visibility = if (artist.text.isNullOrBlank()) View.GONE else View.VISIBLE
        art.setImageDrawable(artOf(context, m))
        play.setImageResource(if (playing(m)) R.drawable.cc_pause else R.drawable.cc_play_arrow)
        time()
    }

    private fun length() = m.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L

    private fun time() {
        val s = m.playbackState
        val len = length()
        val known = if (len > 0) View.VISIBLE else View.GONE
        bar.visibility = known; past.visibility = known; rest.visibility = known
        if (len <= 0 || bar.held) return
        var pos = s?.position ?: 0L
        if (s != null && s.state == PlaybackState.STATE_PLAYING && s.lastPositionUpdateTime > 0)
            pos += ((SystemClock.elapsedRealtime() - s.lastPositionUpdateTime) * s.playbackSpeed).toLong()
        at(pos.coerceIn(0, len), len)
    }

    private fun at(pos: Long, len: Long) {
        bar.part = pos.toFloat() / len
        past.text = DateUtils.formatElapsedTime(pos / 1000)
        rest.text = "-" + DateUtils.formatElapsedTime((len - pos) / 1000)
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); m.registerCallback(callback); show(); postDelayed(tick, 1000) }
    override fun onDetachedFromWindow() { m.unregisterCallback(callback); removeCallbacks(tick); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) { r.set(0f, 0f, width.toFloat(), height.toFloat()); painter.draw(c, r, 22 * d) }

    /** Progress line; drag to seek. */
    private inner class Bar : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        var held = false
        var part = 0f
            set(v) { field = v.coerceIn(0f, 1f); invalidate() }

        override fun onDraw(c: Canvas) {
            val h = (if (held) 4.5f else 3f) * d
            val y = height / 2f
            p.color = 0x40FFFFFF; c.drawRoundRect(0f, y - h, width.toFloat(), y + h, h, h, p)
            p.color = if (held) Color.WHITE else 0xCCFFFFFF.toInt()
            c.save(); c.clipRect(0f, 0f, width * part, height.toFloat()); c.drawRoundRect(0f, y - h, width.toFloat(), y + h, h, h, p); c.restore()
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val len = length()
            if (len <= 0 || (m.playbackState?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO == 0L) return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { held = true; parent.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_UP -> { held = false; m.transportControls.seekTo((part * len).toLong()) }
                MotionEvent.ACTION_CANCEL -> { held = false; time(); return true }
            }
            at(((e.x / width).coerceIn(0f, 1f) * len).toLong(), len)
            return true
        }
    }
}
