package xyz.pearos.browser

import android.app.*
import android.content.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.view.*
import android.webkit.*
import android.widget.LinearLayout
import androidx.media3.common.*
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.transformer.*
import androidx.media3.ui.PlayerView
import org.json.JSONArray

enum class Kind(val label: String) { VIDEO("Video"), AUDIO("Audio"), IMAGE("Images") }
class Med(val url: String, val kind: Kind, val title: String = "") { val hls get() = Sniff.ext(url) == "m3u8"; val stream get() = hls || Sniff.ext(url) == "mpd" }

object Sniff {
    private val V = setOf("mp4", "m4v", "webm", "mkv", "mov", "3gp", "m3u8", "mpd", "flv", "avi"); private val A = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac")
    fun ext(u: String) = (Uri.parse(u).lastPathSegment ?: "").substringAfterLast('.', "").lowercase()
    fun kind(u: String): Kind? = ext(u).let { if (it in V) Kind.VIDEO else if (it in A) Kind.AUDIO else null }
    const val JS = """(function(){var r=[];function p(u,k,t){if(u&&/^https?:/.test(u))r.push([u,k,(t||'').slice(0,120)])}
document.querySelectorAll('video,audio').forEach(function(e){var k=e.tagName=='VIDEO'?0:1;p(e.currentSrc||e.src,k,e.title);e.querySelectorAll('source').forEach(function(s){p(s.src,k,e.title)})});
document.querySelectorAll('meta[property="og:video"],meta[property="og:video:url"],meta[property="og:video:secure_url"],meta[property="og:audio"]').forEach(function(m){p(m.content,-1,document.title)});
document.querySelectorAll('a[href]').forEach(function(a){p(a.href,-1,a.textContent.trim())});
document.querySelectorAll('img').forEach(function(i){if(i.naturalWidth>=200&&i.naturalHeight>=150)p(i.currentSrc||i.src,2,i.alt)});return JSON.stringify(r.slice(0,3000))})()"""
    fun parse(s: String?): List<Med> = try { val a = JSONArray(org.json.JSONTokener(s).nextValue() as String)
        (0 until a.length()).mapNotNull { i -> val x = a.getJSONArray(i); val u = x.getString(0); val k = x.getInt(1); (if (k < 0) kind(u) else Kind.values()[k])?.let { Med(u, it, x.getString(2)) } } } catch (_: Exception) { emptyList() }
}

class MediaScreen(a: Base, private val b: BrowserScreen, private val all: List<Med>, private val referer: String) : Screen(a) {
    private var tab = Kind.values().indexOfFirst { k -> all.any { it.kind == k } }.coerceAtLeast(0); private lateinit var page: Page
    override fun build(): View {
        page = Page(a, "Media", this); page.right("Done") { a.pop(this) }
        page.dock(TabBar(a, listOf(R.drawable.ic_film to "Video", R.drawable.ic_music to "Audio", R.drawable.i_photo to "Images"), tab) { tab = it; draw() }, a.dp(50)); draw(); return page
    }
    private fun draw(): Unit = page.render {
        val k = Kind.values()[tab]; val l = all.filter { it.kind == k }
        if (l.isEmpty()) { page.body.addView(a.empty("No ${k.label}")); if (k != Kind.IMAGE) page.body.addView(a.note("Start the video or sound on the page first, then look here again. Protected (DRM) films cannot be listed.")); return@render }
        if (k == Kind.IMAGE && l.size > 1) page.body.addView(a.card(listOf(a.row("Save All ${l.size} Images", color = a.th.accent) { a.alert("Save ${l.size} images?", "", "Save") { l.forEach { b.enqueue(it.url, null, null, referer) }; b.toast("Downloading ${l.size} images") } })))
        page.body.addView(a.card(l.map { m ->
            val name = m.title.ifEmpty { Uri.parse(m.url).lastPathSegment ?: m.url }
            a.row(name, "${if (m.hls) "Stream" else Sniff.ext(m.url).uppercase().take(5)}  ${Url.host(m.url)}".trim(), lead = a.icon(if (k == Kind.VIDEO) R.drawable.ic_film else if (k == Kind.AUDIO) R.drawable.ic_music else R.drawable.i_photo)) { b.mediaSheet(m, referer) } }))
    }
}

/** Headers for one address only, so cookies never reach another host. */
@androidx.annotation.OptIn(UnstableApi::class)
fun sources(c: Context, ua: String?, referer: String?): DefaultMediaSourceFactory {
    val http = DefaultHttpDataSource.Factory().apply { ua?.let { setUserAgent(it) } }
    val f = ResolvingDataSource.Factory(http) { s -> val u = s.uri.toString(); val h = HashMap<String, String>(); referer?.let { h["Referer"] = it }; CookieManager.getInstance().getCookie(u)?.let { h["Cookie"] = it }; s.withAdditionalHeaders(h) }
    return DefaultMediaSourceFactory(c).setDataSourceFactory(f)
}
private fun item(u: String) = MediaItem.Builder().setUri(u).apply { when (Sniff.ext(u)) { "m3u8" -> setMimeType(MimeTypes.APPLICATION_M3U8); "mpd" -> setMimeType(MimeTypes.APPLICATION_MPD) } }.build()

@androidx.annotation.OptIn(UnstableApi::class)
class PlayerActivity : Activity() {
    private var p: ExoPlayer? = null; private lateinit var v: PlayerView
    override fun onCreate(s: Bundle?) { super.onCreate(s); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        v = PlayerView(this).apply { setBackgroundColor(0xFF000000.toInt()); setShowSubtitleButton(true); setShowNextButton(false); setShowPreviousButton(false) }; setContentView(v); hideBars(); start(0) }
    private fun hideBars() { @Suppress("DEPRECATION") window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) hideBars() }
    private fun start(at: Long) {
        val u = intent.getStringExtra("u") ?: return finish()
        p = ExoPlayer.Builder(this).setMediaSourceFactory(sources(this, intent.getStringExtra("ua"), intent.getStringExtra("ref"))).setSeekBackIncrementMs(15000).setSeekForwardIncrementMs(15000)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true).setHandleAudioBecomingNoisy(true).build().apply {
                addListener(object : Player.Listener { override fun onPlayerError(e: PlaybackException) { android.widget.Toast.makeText(this@PlayerActivity, "Cannot play this: ${e.errorCodeName}", android.widget.Toast.LENGTH_LONG).show() } })
                setMediaItem(item(u)); seekTo(at); prepare(); playWhenReady = true }
        v.player = p
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); intent = i; p?.release(); start(0) }
    override fun onUserLeaveHint() { if (p?.isPlaying == true) enterPictureInPictureMode(PictureInPictureParams.Builder().build()) }
    override fun onPictureInPictureModeChanged(on: Boolean, c: android.content.res.Configuration) { super.onPictureInPictureModeChanged(on, c); v.useController = !on }
    override fun onStop() { super.onStop(); p?.pause() }
    override fun onDestroy() { super.onDestroy(); p?.release() }
}

/** Saves an HLS/DASH stream as one MP4 in Downloads (Media3 Transformer). One at a time, others wait. */
@androidx.annotation.OptIn(UnstableApi::class)
class StreamService : Service() {
    private val q = ArrayDeque<Intent>(); private var t: Transformer? = null; private var out: java.io.File? = null; private val h = Handler(Looper.getMainLooper())
    private val nm get() = getSystemService(NotificationManager::class.java)
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        nm.createNotificationChannel(NotificationChannel("dl", "Downloads", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, note("Saving video", 0))
        if (i?.action == "stop") { t?.cancel(); t = null; out?.delete(); q.clear(); end() } else if (i != null) { q += i; if (t == null) next() }
        return START_NOT_STICKY
    }
    private fun note(s: String, pct: Int) = Notification.Builder(this, "dl").setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(s).setProgress(100, pct, pct == 0).setOngoing(true)
        .addAction(Notification.Action.Builder(null, "Cancel", PendingIntent.getService(this, 1, Intent(this, javaClass).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)).build()).build()
    private fun end() { h.removeCallbacksAndMessages(null); @Suppress("DEPRECATION") stopForeground(true); stopSelf() }
    private fun done(s: String, u: Uri?) { nm.notify(System.currentTimeMillis().toInt(), Notification.Builder(this, "dl").setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(s).setAutoCancel(true).apply {
        u?.let { setContentIntent(PendingIntent.getActivity(this@StreamService, it.hashCode(), Intent(Intent.ACTION_VIEW).setDataAndType(it, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), PendingIntent.FLAG_IMMUTABLE)) } }.build()) }
    private fun next() {
        val i = q.removeFirstOrNull() ?: return end(); val name = i.getStringExtra("name")!!; val f = java.io.File(cacheDir, "stream-${System.nanoTime()}.mp4"); out = f
        val src = sources(this, i.getStringExtra("ua"), i.getStringExtra("ref"))
        val x = Transformer.Builder(this).setAssetLoaderFactory(DefaultAssetLoaderFactory(this, DefaultDecoderFactory.Builder(this).build(), Clock.DEFAULT, src, DataSourceBitmapLoader(this))).addListener(object : Transformer.Listener {
            override fun onCompleted(c: Composition, r: ExportResult) { h.removeCallbacksAndMessages(null); Thread { val u = try { publish(f, name) } catch (_: Exception) { null }; f.delete(); h.post { done(if (u != null) "Saved $name" else "Could not save $name", u); t = null; next() } }.start() }
            override fun onError(c: Composition, r: ExportResult, e: ExportException) { h.removeCallbacksAndMessages(null); f.delete(); done("Could not save $name: ${e.errorCodeName}", null); t = null; next() }
        }).build()
        t = x; x.start(item(i.getStringExtra("u")!!), f.path)
        val ph = ProgressHolder(); h.post(object : Runnable { override fun run() { if (t !== x) return; val s = x.getProgress(ph); nm.notify(1, note(name, if (s == Transformer.PROGRESS_STATE_AVAILABLE) ph.progress else 0)); h.postDelayed(this, 1500) } })
    }
    private fun publish(f: java.io.File, name: String): Uri {
        val u = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.MIME_TYPE, "video/mp4") })!!
        try { contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } } } catch (e: Exception) { contentResolver.delete(u, null, null); throw e }
        return u
    }
    override fun onDestroy() { super.onDestroy(); t?.cancel(); out?.delete() }
}

class DownloadsScreen(a: Base) : Screen(a) {
    private lateinit var page: Page
    override fun build(): View { page = Page(a, "Downloads", this, "Back"); draw(); return page }
    override fun shown() = draw()
    private fun draw(): Unit = page.render {
        val dm = a.getSystemService(DownloadManager::class.java); val rows = ArrayList<View>()
        dm.query(DownloadManager.Query())?.use { c -> while (c.moveToNext() && rows.size < 200) {
            fun s(n: String) = c.getString(c.getColumnIndexOrThrow(n)) ?: ""
            fun l(n: String) = c.getLong(c.getColumnIndexOrThrow(n))
            val id = l(DownloadManager.COLUMN_ID); val st = l(DownloadManager.COLUMN_STATUS).toInt(); val got = l(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR); val tot = l(DownloadManager.COLUMN_TOTAL_SIZE_BYTES); val mime = s(DownloadManager.COLUMN_MEDIA_TYPE)
            val sz = android.text.format.Formatter.formatShortFileSize(a, maxOf(got, 0))
            val sub = when (st) { DownloadManager.STATUS_SUCCESSFUL -> sz; DownloadManager.STATUS_FAILED -> "Failed"; DownloadManager.STATUS_PAUSED -> "Waiting, $sz"; else -> if (tot > 0) "${got * 100 / tot}% of ${android.text.format.Formatter.formatShortFileSize(a, tot)}" else sz }
            val r = a.row(s(DownloadManager.COLUMN_TITLE), sub, lead = a.icon(R.drawable.ic_down)) { if (st == DownloadManager.STATUS_SUCCESSFUL) a.safe { a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(dm.getUriForDownloadedFile(id), mime.ifEmpty { dm.getMimeTypeForDownloadedFile(id) }).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } }
            rows += SwipeRow(a, r, listOf(Swipe("Delete", RED) { a.alert("Delete this file?", "", "Delete", red = true) { dm.remove(id); draw() } })) } }
        if (rows.isEmpty()) page.body.addView(a.empty("No Downloads")) else page.body.addView(a.card(rows))
        page.body.addView(a.note("Streams saved as MP4 are in the Files app, under Downloads."))
    }
}
