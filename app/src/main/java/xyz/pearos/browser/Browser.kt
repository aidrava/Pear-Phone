package xyz.pearos.browser

import android.Manifest
import android.app.DownloadManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import android.os.*
import android.view.*
import android.view.inputmethod.EditorInfo
import android.webkit.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

class Tab(val priv: Boolean) {
    var web: WebView? = null; var url = ""; var title = ""; var thumb: Bitmap? = null; var desktop = false
    var state: Bundle? = null; var progress = 0; var loading = false; var err = false
    val media: MutableMap<String, Med> = java.util.Collections.synchronizedMap(LinkedHashMap()); val cmds = ArrayList<Pair<String, String>>(); var tok = ""
    var icon: Bitmap? = null; val blocked: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
}

private const val DESKTOP_UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
private val TILES = intArrayOf(0xFF0A84FF.toInt(), 0xFFFF9500.toInt(), 0xFF34C759.toInt(), 0xFFAF52DE.toInt(), 0xFFFF3B30.toInt(), 0xFF5AC8FA.toInt(), 0xFFFF2D55.toInt(), 0xFF5856D6.toInt())

class BrowserScreen(val ma: MainActivity) : Screen(ma) {
    val store = Store(ma); private val prefs = ma.getSharedPreferences("safari", 0)
    private val tabs = ArrayList<Tab>(); private var cur = 0; private var privMode = false
    private val dark by lazy { Th(true, a.th.accent) }
    private val pal get() = if (privMode) dark else a.th
    private lateinit var root: FrameLayout; private lateinit var holder: FrameLayout; private lateinit var bar: LinearLayout
    private lateinit var capRow: FrameLayout; private lateinit var tool: LinearLayout; private lateinit var filler: View
    private lateinit var disp: LinearLayout; private lateinit var host: TextView; private lateinit var lock: ImageView; private lateinit var edit: EditText
    private lateinit var aa: TextView; private lateinit var rel: ImageView; private lateinit var cancel: TextView; private lateinit var prog: View
    private lateinit var bBack: ImageView; private lateinit var bFwd: ImageView
    private var sugg: ScrollView? = null; private var ov: View? = null; private var fs: View? = null
    private var top = 0; private var bot = 0; private var editing = false; private var finding = false; private var collapsed = false
    private val closed = ArrayList<Pair<String, String>>(); private var reader: WebView? = null; private lateinit var cap: FrameLayout
    private val blockedAll = java.util.concurrent.atomic.AtomicInteger(prefs.getInt("blocked", 0))
    val ch = Choices(prefs); val scripts = Scripts(ma); private lateinit var play: ImageView
    private val blockAds get() = prefs.getBoolean("ads", true)

    init {
        Ads.load(ma)
        try { val j = JSONObject(prefs.getString("tabs", "") ?: ""); val ar = j.getJSONArray("t")
            for (i in 0 until ar.length()) tabs += Tab(false).apply { url = ar.getJSONObject(i).getString("u"); title = ar.getJSONObject(i).getString("t") }
            cur = j.getInt("c").coerceIn(0, (tabs.size - 1).coerceAtLeast(0)) } catch (_: Exception) {}
        if (tabs.isEmpty()) tabs += Tab(false)
    }
    private val t get() = tabs[cur]
    private fun dp(x: Int) = a.dp(x)

    override fun build(): View {
        root = object : FrameLayout(a) {
            override fun onAttachedToWindow() { super.onAttachedToWindow(); requestApplyInsets() }
            override fun onApplyWindowInsets(i: WindowInsets): WindowInsets { top = i.systemWindowInsetTop; bot = i.systemWindowInsetBottom; layoutBars(); return i }
        }.apply { setBackgroundColor(a.th.bg) }
        holder = FrameLayout(a); root.addView(holder, FrameLayout.LayoutParams(-1, -1))
        val p = a.th
        lock = a.icon(R.drawable.ic_lock, p.sec); host = a.text("", 16f, p.label, lines = 1)
        disp = a.line().apply { gravity = Gravity.CENTER; addView(lock, LinearLayout.LayoutParams(dp(12), dp(12)).apply { rightMargin = dp(4) }); addView(host, LinearLayout.LayoutParams(-2, -2)); setOnClickListener { if (collapsed) collapse(false) else startEdit(false) } }
        edit = EditText(a).apply { background = null; setTextColor(p.label); setHintTextColor(p.sec); textSize = 16f; hint = "Search or enter website"; maxLines = 1; setSingleLine()
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI; imeOptions = EditorInfo.IME_ACTION_GO; visibility = View.GONE; setPadding(dp(6), 0, dp(6), 0)
            setOnEditorActionListener { _, _, _ -> if (finding) t.web?.findNext(true) else go(text.toString()); true }
            onText { s -> if (editing) { if (finding) t.web?.findAllAsync(s) else suggest(s) } } }
        aa = a.text("aA", 15f, p.label, bold = true).apply { gravity = Gravity.CENTER; setOnClickListener { menu() } }
        rel = a.icon(R.drawable.ic_reload, p.label).apply { setPadding(dp(11), dp(11), dp(11), dp(11)); setOnClickListener { if (editing) edit.setText("") else if (t.loading) t.web?.stopLoading() else reload() } }
        play = a.icon(R.drawable.ic_playc).apply { setPadding(dp(7), dp(9), dp(7), dp(9)); visibility = View.GONE; contentDescription = "Media on this page"; setOnClickListener { media() } }
        prog = View(a).apply { setBackgroundColor(p.accent); pivotX = 0f; scaleX = 0f; visibility = View.GONE }
        cap = swipeCap().apply { background = a.round(p.field, 12f); a.clip(this, 12)
            addView(a.line().apply { addView(aa, LinearLayout.LayoutParams(dp(40), -1)); addView(FrameLayout(a).apply { addView(disp, FrameLayout.LayoutParams(-2, -1, Gravity.CENTER)); addView(edit, FrameLayout.LayoutParams(-1, -1)) }, LinearLayout.LayoutParams(0, -1, 1f)); addView(play, LinearLayout.LayoutParams(dp(36), -1)); addView(rel, LinearLayout.LayoutParams(dp(40), -1)) }, FrameLayout.LayoutParams(-1, -1))
            addView(prog, FrameLayout.LayoutParams(-1, dp(2), Gravity.BOTTOM)) }
        cancel = a.text("Cancel", 17f, p.accent).apply { gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(12), 0); visibility = View.GONE; setOnClickListener { stopEdit() } }
        capRow = FrameLayout(a).apply { setBackgroundColor(p.bar)
            addView(a.line().apply { addView(cap, LinearLayout.LayoutParams(0, dp(40), 1f)); addView(cancel, LinearLayout.LayoutParams(-2, dp(40))); setPadding(dp(10), 0, dp(10), 0) }, FrameLayout.LayoutParams(-1, dp(52), Gravity.CENTER_VERTICAL)) }
        bBack = tb(R.drawable.ic_back) { t.web?.goBack() }; bFwd = tb(R.drawable.ic_fwd) { t.web?.goForward() }
        tool = LinearLayout(a).apply { setBackgroundColor(p.bar); gravity = Gravity.CENTER_VERTICAL
            for (v in listOf(bBack, bFwd, tb(R.drawable.i_ios_share) { share() }, tb(R.drawable.ic_book) { bookmarks() }, tb(R.drawable.ic_tabs) { overview() }.apply { setOnLongClickListener { tabMenu(); true } })) addView(v, LinearLayout.LayoutParams(0, -1, 1f)) }
        filler = View(a).apply { setBackgroundColor(p.bar) }
        bar = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; addView(capRow, LinearLayout.LayoutParams(-1, dp(52))); addView(tool, LinearLayout.LayoutParams(-1, dp(44))); addView(filler, LinearLayout.LayoutParams(-1, 0))
            addView(View(a).apply { setBackgroundColor(p.sep) }, 0, LinearLayout.LayoutParams(-1, 1)) }
        root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        collapsed = false; editing = false; finding = false; sugg = null; ov = null; fs = null
        show(); return root
    }

    // swipe the address field sideways = next/previous tab (past the last one: new tab), up = tab overview
    private fun swipeCap() = object : FrameLayout(a) {
        var x0 = 0f; var y0 = 0f; var side = false
        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (editing) return false
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { x0 = e.rawX; y0 = e.rawY; side = false }
            if (e.actionMasked != MotionEvent.ACTION_MOVE) return false
            val dx = Math.abs(e.rawX - x0); val dy = y0 - e.rawY; side = dx > dy; return dx > dp(12) || dy > dp(16)
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val dx = e.rawX - x0
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (side) { translationX = dx; holder.translationX = dx }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val ok = e.actionMasked == MotionEvent.ACTION_UP
                    if (ok && side && Math.abs(dx) > dp(70)) step(if (dx < 0) 1 else -1) else if (ok && !side && y0 - e.rawY > dp(40)) overview()
                    for (v in listOf(this, holder)) v.animate().translationX(0f).setDuration(220).start() }
            }
            return true
        }
    }
    private fun step(d: Int) {
        val g = tabs.indices.filter { tabs[it].priv == t.priv }; val n = g.indexOf(cur) + d
        if (n in g.indices) select(g[n]) else if (d > 0 && t.url.isNotEmpty()) newTab(t.priv) else return
        holder.translationX = d * holder.width * 0.6f; cap.translationX = holder.translationX
    }
    private fun tabMenu() = a.sheet(null, listOf(Base.Act("New Tab") { newTab(false) }, Base.Act("New Private Tab") { newTab(true) }, Base.Act("Recently Closed Tabs") { recent() },
        Base.Act("Close This Tab", red = true) { val pv = t.priv; closeTab(t); settle(pv) }, Base.Act("Close All ${tabs.count { it.priv == t.priv }} Tabs", red = true) { closeAll(t.priv) }))
    private fun closeAll(pv: Boolean) = a.alert("Close All Tabs?", "", "Close All", red = true) { tabs.filter { it.priv == pv }.forEach { closeTab(it) }; settle(false); if (ov != null) { privMode = false; drawOverview() } }
    private fun settle(pv: Boolean) { if (t.priv != pv) { val i = tabs.indexOfLast { it.priv == pv }; if (i >= 0) { park(t); cur = i } }; privMode = t.priv; show() }
    private fun recent() = if (closed.isEmpty()) toast("No Recently Closed Tabs") else a.sheet("Recently Closed Tabs", closed.reversed().map { c -> Base.Act(c.second.ifEmpty { Url.host(c.first) }) { closed.remove(c); ov?.let { o -> root.removeView(o) }; ov = null; newTab(false, c.first) } })

    // ---- reader (Mozilla Readability); article is shown in a WebView without JavaScript ----
    private fun closeReader() { reader?.let { holder.removeView(it); it.destroy() }; reader = null }
    private fun openReader() {
        val x = t; val w = x.web ?: return
        val js = a.assets.open("Readability.js").bufferedReader().readText()
        w.evaluateJavascript("(function(){try{$js\nvar r=new Readability(document.cloneNode(true)).parse();return r?JSON.stringify({t:r.title||'',b:r.byline||'',c:r.content}):''}catch(e){return ''}})()") { res ->
            val s = try { org.json.JSONTokener(res).nextValue() as? String } catch (_: Exception) { null }
            if (x !== t || x.web !== w) return@evaluateJavascript
            if (s.isNullOrEmpty()) { toast("Reader is not available for this page"); return@evaluateJavascript }
            val j = JSONObject(s); closeReader()
            reader = WebView(a).apply {
                settings.apply { javaScriptEnabled = false; allowFileAccess = false; allowContentAccess = false; mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; textZoom = prefs.getInt("zoom", 100) }
                setBackgroundColor(if (pal.night) 0xFF121212.toInt() else Color.WHITE)
                webViewClient = object : WebViewClient() { override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean { if (r.hasGesture() && Url.web(r.url.toString())) go(r.url.toString()); return true }
                    override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = w.webViewClient.shouldInterceptRequest(v, r) }
                val c = if (pal.night) "background:#121212;color:#e5e5e7" else "background:#fff;color:#1c1c1e"
                loadDataWithBaseURL(x.url, "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'><style>body{$c;font:19px/1.6 serif;margin:0;padding:28px 22px 90px;overflow-wrap:break-word}h1{font-size:30px;line-height:1.2;margin:0 0 8px}.by{color:#8a8a8e;font:15px sans-serif;margin-bottom:24px}img,video,table,iframe,svg{max-width:100%;height:auto}pre{white-space:pre-wrap}a{color:${if (pal.night) "#0A84FF" else "#007AFF"};text-decoration:none}</style></head><body><h1>${esc(j.getString("t"))}</h1><div class='by'>${esc(j.getString("b"))} ${esc(Url.host(x.url))}</div>${j.getString("c")}</body></html>", "text/html", "utf-8", null)
            }
            holder.addView(reader, FrameLayout.LayoutParams(-1, -1))
        }
    }
    private fun report() { val l = t.blocked.sorted(); a.alert("Privacy Report", "${blockedAll.get()} ads and trackers blocked so far.\n\n" + if (l.isEmpty()) "None on this page." else "On this page:\n" + l.take(12).joinToString("\n") + if (l.size > 12) "\nand ${l.size - 12} more" else "", cancel = false) }
    private fun print() { val w = t.web ?: return; a.safe { val n = t.title.ifEmpty { Url.host(t.url) }; a.getSystemService(android.print.PrintManager::class.java).print(n, w.createPrintDocumentAdapter(n), null) } }

    private fun iconFile(h: String) = java.io.File(a.filesDir, "icons/" + h.lowercase().replace(Regex("[^a-z0-9.-]"), "_") + ".png")

    private fun tb(id: Int, fn: () -> Unit) = a.icon(id, a.th.accent).apply { setPadding(dp(14), dp(10), dp(14), dp(10)); setOnClickListener { fn() } }

    private fun layoutBars() {
        val ime = bot > dp(120); filler.layoutParams = LinearLayout.LayoutParams(-1, if (ime) 0 else bot)
        (bar.layoutParams as FrameLayout.LayoutParams).bottomMargin = if (ime) bot else 0
        (holder.layoutParams as FrameLayout.LayoutParams).apply { topMargin = top; bottomMargin = dp(52) + (if (ime) 0 else bot) }
        sugg?.let { (it.layoutParams as FrameLayout.LayoutParams).apply { topMargin = top; bottomMargin = dp(52) + bot } }
        root.requestLayout()
    }

    // ---- tabs ----
    private fun detach(w: View) { (w.parent as? ViewGroup)?.removeView(w) }
    private fun snap(v: View?): Bitmap? { if (v == null || v.width <= 0 || v.height <= 0) return null
        return try { val s = 300f / v.width; Bitmap.createBitmap(300, (v.height * s).toInt().coerceAtLeast(1), Bitmap.Config.RGB_565).also { b -> val c = Canvas(b); c.drawColor(Color.WHITE); c.scale(s, s); v.draw(c) } } catch (_: Throwable) { null } }
    private fun park(x: Tab) { x.web?.let { w -> if (x === t || x.thumb == null) snap(holder.getChildAt(0))?.let { x.thumb = it }
        val b = Bundle(); w.saveState(b); x.state = b; detach(w); w.stopLoading(); w.destroy(); x.web = null; x.loading = false } }
    private fun select(i: Int) { if (i != cur) { snap(holder.getChildAt(0))?.let { t.thumb = it }; park(t); cur = i }; show() }
    fun newTab(priv: Boolean, url: String? = null, transport: Message? = null): Tab {
        snap(holder.childCount.let { holder.getChildAt(0) })?.let { t.thumb = it }; park(t)
        val n = Tab(priv); tabs += n; cur = tabs.size - 1; privMode = priv
        if (transport != null) { n.web = makeWeb(n); (transport.obj as WebView.WebViewTransport).webView = n.web; transport.sendToTarget() }
        else if (url != null) { n.url = url }
        show(); return n
    }
    private fun closeTab(x: Tab) {
        val i = tabs.indexOf(x); if (i < 0) return; closeReader(); if (!x.priv && x.url.isNotEmpty()) { closed += x.url to x.title; if (closed.size > 20) closed.removeAt(0) }; x.web?.let { detach(it); it.destroy() }; x.web = null; tabs.removeAt(i)
        if (tabs.isEmpty()) tabs += Tab(false)
        cur = (if (i < cur) cur - 1 else cur).coerceIn(0, tabs.size - 1)
        if (tabs.none { it.priv }) wipePrivate()
    }
    private fun wipePrivate() { tabs.firstOrNull()?.web?.let { it.clearCache(true); it.clearFormData() } ?: run { val w = WebView(a); w.clearCache(true); w.clearFormData(); w.destroy() } }

    private fun show() {
        closeReader(); holder.removeAllViews(); val x = t; if (x.web == null && x.url.isEmpty() && x.state == null) { holder.addView(startPage()); refresh(); return }
        val w = x.web ?: makeWeb(x).also { x.web = it; if (x.state != null) it.restoreState(x.state!!) else { agent(it, x, x.url); it.loadUrl(x.url) } }
        detach(w); holder.addView(w, FrameLayout.LayoutParams(-1, -1)); refresh()
    }
    fun consume() { ma.pending?.let { ma.pending = null; open(it) } }
    fun open(u: String) { val x = t; if (x.url.isEmpty() && x.web == null) go(u) else { newTab(false, null); go(u) } }
    fun go(raw: String) {
        if (raw.isBlank()) { stopEdit(); return }; stopEdit(); closeReader(); val u = Url.fix(raw, ch::search); if (isScript(u)) { install(u); return }; val x = t
        x.err = false; x.url = u; x.state = null
        val w = x.web ?: makeWeb(x).also { x.web = it }
        if (holder.getChildAt(0) !== w) { holder.removeAllViews(); detach(w); holder.addView(w, FrameLayout.LayoutParams(-1, -1)) }
        agent(w, x, u); w.loadUrl(u); refresh()
    }
    private fun reload() { closeReader(); val x = t; if (x.err) x.web?.loadUrl(x.url) else x.web?.reload() }

    fun refresh() {
        if (!::host.isInitialized) return; val x = t; val w = x.web; val p = if (x.priv) dark else a.th
        for (v in listOf(capRow, tool, filler)) v.setBackgroundColor(p.bar); cap.background = a.round(p.field, 12f); aa.setTextColor(p.label); edit.setTextColor(p.label); rel.imageTintList = android.content.res.ColorStateList.valueOf(p.label)
        host.text = if (x.url.isEmpty()) "Search or enter website" else Url.host(x.url); host.setTextColor(if (x.url.isEmpty()) p.sec else p.label)
        play.visibility = if (!editing && x.media.isNotEmpty()) View.VISIBLE else View.GONE
        lock.visibility = if (x.url.startsWith("https")) View.VISIBLE else View.GONE
        rel.visibility = if (x.url.isEmpty() && !editing) View.INVISIBLE else View.VISIBLE
        rel.setImageResource(if (editing) R.drawable.ic_stop else if (x.loading) R.drawable.ic_stop else R.drawable.ic_reload)
        bBack.alpha = if (w?.canGoBack() == true) 1f else 0.3f; bFwd.alpha = if (w?.canGoForward() == true) 1f else 0.3f
        prog.visibility = if (x.loading) View.VISIBLE else View.GONE; prog.scaleX = x.progress / 100f
    }

    private fun collapse(c: Boolean) {
        if (collapsed == c || editing) return; collapsed = c; val h = if (c) dp(44).toFloat() else 0f
        capRow.animate().translationY(h).setDuration(220).start(); tool.animate().translationY(h).alpha(if (c) 0f else 1f).setDuration(220).start()
    }

    // ---- address field ----
    private fun startEdit(find: Boolean) {
        if (editing) return; editing = true; finding = find; collapse(false)
        disp.visibility = View.GONE; aa.visibility = View.GONE; tool.visibility = View.GONE; cancel.visibility = View.VISIBLE; cancel.text = if (find) "Done" else "Cancel"
        edit.hint = if (find) "Find on Page" else "Search or enter website"; edit.visibility = View.VISIBLE; edit.setText(if (find) "" else t.url); edit.selectAll()
        if (!find) { sugg = ScrollView(a).apply { setBackgroundColor(a.th.bg) }; root.addView(sugg, root.indexOfChild(bar), FrameLayout.LayoutParams(-1, -1)); layoutBars(); suggest(t.url.let { "" }) }
        ma.showKeyboard(edit); refresh()
    }
    fun stopEdit() {
        if (!editing) return; editing = false; if (finding) t.web?.clearMatches(); finding = false
        edit.visibility = View.GONE; disp.visibility = View.VISIBLE; aa.visibility = View.VISIBLE; tool.visibility = View.VISIBLE; cancel.visibility = View.GONE
        sugg?.let { root.removeView(it) }; sugg = null; ma.hideKeyboard(); refresh()
    }
    private fun suggest(q: String) {
        val s = sugg ?: return; val c = a.col(); val p = a.th
        if (q.isNotBlank()) c.addView(a.row(if (Url.fix(q, ch::search).startsWith("http") && !q.contains(' ') && q.contains('.')) "Go to “$q”" else "Search “$q”", lead = a.icon(R.drawable.i_search, p.sec).apply { layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)) }) { go(q) })
        val items = if (q.isBlank()) store.history(8) else store.suggest(q)
        if (items.isNotEmpty()) c.addView(a.card(items.distinctBy { it.url }.map { i -> a.row(i.title.ifEmpty { Url.host(i.url) }, i.url, lead = a.icon(R.drawable.i_language, p.sec).apply { layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)) }) { go(i.url) } }))
        s.removeAllViews(); s.addView(c)
    }

    // ---- menus ----
    private fun menu() {
        val x = t; val w = x.web; val bm = store.isBm(x.url); val has = w != null && Url.web(x.url)
        val acts = ArrayList<Base.Act>()
        if (has) {
            acts += if (reader == null) Base.Act("Show Reader") { openReader() } else Base.Act("Hide Reader") { closeReader() }
            acts += Base.Act(if (x.desktop) "Request Mobile Website" else "Request Desktop Website") { x.desktop = !x.desktop; agent(w!!, x, x.url); w.reload() }
            acts += Base.Act("Media on This Page") { media() }
            acts += Base.Act("User Agent: ${ch.name(uaText(x, x.url))}") { siteAgent() }
            for ((n, id) in x.cmds.toList()) acts += Base.Act(n) { w!!.evaluateJavascript("window['${x.tok}']&&window['${x.tok}'][${JSONObject.quote(id)}]&&window['${x.tok}'][${JSONObject.quote(id)}]()", null) }
            acts += Base.Act("Find on Page") { startEdit(true) }
            acts += Base.Act("Add to Reading List") { store.addReading(x.url, x.title); toast("Added to Reading List") }
            acts += if (bm == null) Base.Act("Add Bookmark") { store.addBm(x.url, x.title, false); toast("Bookmark added") } else Base.Act("Remove Bookmark", red = true) { store.del("bm", bm.id) }
            acts += Base.Act(if (bm?.fav == true) "Remove from Favourites" else "Add to Favourites") { store.addBm(x.url, x.title, bm?.fav != true) }
            acts += Base.Act("Print or Save as PDF") { print() }
            acts += Base.Act("Privacy Report") { report() }
            acts += Base.Act("Text Size  ${prefs.getInt("zoom", 100)}%") { zoom() }
        }
        acts += Base.Act("Downloads") { a.push(DownloadsScreen(a)) }
        acts += Base.Act("Settings") { a.push(SettingsScreen(a, this), modal = true) }
        a.sheet(null, acts)
    }
    private fun zoom() { a.sheet("Text Size", listOf(75, 100, 125, 150, 200).map { z -> Base.Act("$z%", on = prefs.getInt("zoom", 100) == z) { prefs.edit().putInt("zoom", z).apply(); tabs.forEach { it.web?.settings?.textZoom = z }; reader?.settings?.textZoom = z } }) }
    fun toast(s: String) = Toast.makeText(a, s, Toast.LENGTH_SHORT).show()
    private fun share() { val u = t.url; if (!Url.web(u)) return; a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, u).putExtra(Intent.EXTRA_SUBJECT, t.title), null)) }
    private fun bookmarks() { stopEdit(); a.push(BookmarksScreen(a, this), modal = true) }

    // ---- start page ----
    private fun startPage(): View {
        val p = pal; val sv = ScrollView(a).apply { setBackgroundColor(p.bg) }; val c = a.col().apply { setPadding(dp(16), dp(24), dp(16), dp(80)) }; sv.addView(c)
        if (privMode) { c.addView(a.text("Private Browsing", 28f, p.label, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(60), 0, dp(10)) })
            c.addView(a.text("Safari won't save the pages you visit in this mode. Closing all private tabs clears the cache. Cookies are shared with normal tabs.", 15f, p.sec).apply { gravity = Gravity.CENTER }); return sv }
        val favs = store.favs()
        c.addView(a.text("Favourites", 22f, p.label, true).apply { setPadding(dp(4), 0, 0, dp(10)) })
        for (r in favs.chunked(4)) c.addView(LinearLayout(a).apply { for (i in 0 until 4) { val f = r.getOrNull(i); addView(if (f != null) tile(f) else View(a), LinearLayout.LayoutParams(0, -2, 1f)) } }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        val fr = store.frequent().filter { f -> favs.none { Url.host(it.url) == Url.host(f.url) } }
        if (fr.isNotEmpty()) { c.addView(a.text("Frequently Visited", 22f, p.label, true).apply { setPadding(dp(4), dp(18), 0, dp(10)) })
            for (r in fr.chunked(4)) c.addView(LinearLayout(a).apply { for (i in 0 until 4) { val f = r.getOrNull(i); addView(if (f != null) tile(f, false) else View(a), LinearLayout.LayoutParams(0, -2, 1f)) } }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }) }
        c.addView(a.text("Privacy Report", 22f, p.label, true).apply { setPadding(dp(4), dp(18), 0, dp(8)) })
        c.addView(a.card(listOf(a.row("${blockedAll.get()} ads and trackers blocked", lead = a.icon(R.drawable.ic_shield, p.accent).apply { layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)) }))).apply { (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, 0, 0) })
        val rl = store.reading()
        if (rl.isNotEmpty()) { c.addView(a.text("Reading List", 22f, p.label, true).apply { setPadding(dp(4), dp(18), 0, dp(8)) })
            c.addView(a.card(rl.take(8).map { i -> a.row(i.title.ifEmpty { Url.host(i.url) }, Url.host(i.url), lead = a.icon(R.drawable.i_list_alt, p.sec).apply { layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)) }) { go(i.url) } }).apply { (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, 0, 0) }) }
        return sv
    }
    private fun tile(f: Item, fav: Boolean = true): View = a.col().apply { gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(4), 0, dp(4))
        val h = Url.host(f.url); val l = a.text((f.title.ifEmpty { h }).take(1).uppercase(), 26f, Color.WHITE, true).apply { gravity = Gravity.CENTER; background = a.round(TILES[Math.abs(h.hashCode()) % TILES.size], 14f) }
        val ic = iconFile(h).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        addView(if (ic == null) l else ImageView(a).apply { setImageBitmap(ic); scaleType = ImageView.ScaleType.FIT_CENTER; background = a.round(Color.WHITE, 14f); setPadding(dp(13), dp(13), dp(13), dp(13)) }, LinearLayout.LayoutParams(dp(60), dp(60))); addView(a.text(f.title.ifEmpty { h }, 11f, pal.label, lines = 1).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) }, LinearLayout.LayoutParams(dp(72), -2))
        setOnClickListener { go(f.url) }
        setOnLongClickListener { a.sheet(f.title, listOf(Base.Act("Open in New Tab") { newTab(t.priv, f.url) }, if (fav) Base.Act("Remove from Favourites", red = true) { store.addBm(f.url, f.title, false); show() } else Base.Act("Remove", red = true) { store.del("hist", f.id); show() })); true } }

    // ---- tab overview ----
    private fun overview() {
        stopEdit(); snap(holder.getChildAt(0))?.let { t.thumb = it }; privMode = t.priv; ov?.let { root.removeView(it) }
        val v = FrameLayout(a).apply { isClickable = true }; ov = v; root.addView(v, FrameLayout.LayoutParams(-1, -1)); drawOverview(); v.alpha = 0f; v.scaleX = 1.06f; v.scaleY = 1.06f; v.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(250).start()
    }
    private fun closeOverview() {
        val v = ov ?: return; ov = null
        if (!tabs.contains(t) || t.priv != privMode) { val g = tabs.indexOfLast { it.priv == privMode }; if (g >= 0) { park(t); cur = g } else { park(t); val n = Tab(privMode); tabs += n; cur = tabs.size - 1 } }
        show(); v.animate().alpha(0f).setDuration(180).withEndAction { root.removeView(v) }.start()
    }
    private fun drawOverview() {
        val v = ov as FrameLayout; v.removeAllViews(); val p = pal; v.setBackgroundColor(if (privMode) Color.BLACK else p.bg)
        val group = tabs.filter { it.priv == privMode }; val w = (a.resources.displayMetrics.widthPixels - dp(16) * 3) / 2; val ch = (w * 1.55f).toInt()
        val sv = ScrollView(a).apply { setPadding(dp(16), top + dp(16), dp(16), dp(80) + bot); clipToPadding = false }; val o = a.col().apply { isFocusableInTouchMode = true }; val c = a.col(); sv.addView(o)
        fun fill(q: String) { c.removeAllViews(); val g = group.filter { q.isBlank() || it.title.contains(q, true) || it.url.contains(q, true) }
        if (g.isEmpty()) c.addView(a.empty(if (q.isNotBlank()) "No Results" else if (privMode) "No Private Tabs" else "No Tabs"))
        for (r in g.chunked(2)) c.addView(LinearLayout(a).apply { for ((i, x) in r.withIndex()) addView(card(x, w, ch), LinearLayout.LayoutParams(w, -2).apply { rightMargin = if (i == 0) dp(16) else 0 }) }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) }) }
        if (group.size > 2) o.addView(a.search("Search Tabs", "") { fill(it) }.apply { (layoutParams as LinearLayout.LayoutParams).setMargins(0, 0, 0, dp(14)) }); o.addView(c); fill("")
        v.addView(sv, FrameLayout.LayoutParams(-1, -1))
        val b = a.line().apply { setBackgroundColor(p.bar); setPadding(dp(8), 0, dp(8), bot) }
        fun txt(s: String, on: Boolean, fn: () -> Unit) = a.text(s, 16f, if (on) Color.WHITE else p.label, on).apply { gravity = Gravity.CENTER; background = if (on) a.round(p.accent, 16f) else null; setPadding(dp(14), 0, dp(14), 0); setOnClickListener { fn() } }
        b.addView(a.icon(R.drawable.i_add, p.accent).apply { setPadding(dp(10), dp(10), dp(10), dp(10)); setOnClickListener { newTab(privMode); ov?.let { o -> root.removeView(o) }; ov = null }; setOnLongClickListener { recent(); true } }, LinearLayout.LayoutParams(dp(48), dp(48)))
        b.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        b.addView(txt("Private", privMode) { privMode = true; drawOverview() }, LinearLayout.LayoutParams(-2, dp(32)).apply { rightMargin = dp(8) })
        b.addView(txt("${tabs.count { !it.priv }} Tabs", !privMode) { privMode = false; drawOverview() }, LinearLayout.LayoutParams(-2, dp(32)))
        b.addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
        b.addView(a.text("Done", 17f, p.accent, true).apply { gravity = Gravity.CENTER; setPadding(dp(12), 0, dp(12), 0); setOnClickListener { closeOverview() }; setOnLongClickListener { closeAll(privMode); true } }, LinearLayout.LayoutParams(-2, dp(48)))
        v.addView(FrameLayout(a).apply { addView(b, FrameLayout.LayoutParams(-1, dp(48) + bot)); addView(View(a).apply { setBackgroundColor(p.sep) }, FrameLayout.LayoutParams(-1, 1)) }, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
    }
    private fun card(x: Tab, w: Int, ch: Int): View = a.col().apply {
        val p = pal; val card = this
        addView(a.line().apply { x.icon?.let { b -> addView(ImageView(a).apply { setImageBitmap(b) }, LinearLayout.LayoutParams(dp(16), dp(16)).apply { rightMargin = dp(6) }) }; addView(a.text(x.title.ifEmpty { if (x.url.isEmpty()) "Start Page" else Url.host(x.url) }, 13f, p.label, lines = 1), LinearLayout.LayoutParams(0, -2, 1f))
            addView(a.icon(R.drawable.i_close, p.sec).apply { setPadding(dp(4), dp(4), dp(4), dp(4)); setOnClickListener { closeTab(x); drawOverview() } }, LinearLayout.LayoutParams(dp(24), dp(24))) }, LinearLayout.LayoutParams(-1, dp(28)))
        val iv = ImageView(a).apply { scaleType = ImageView.ScaleType.MATRIX; setBackgroundColor(if (x.priv) 0xFF1C1C1E.toInt() else Color.WHITE); a.clip(this, 12)
            x.thumb?.let { b -> setImageBitmap(b); imageMatrix = Matrix().apply { val s = w.toFloat() / b.width; setScale(s, s) } }
            setOnClickListener { val i = tabs.indexOf(x); privMode = x.priv; ov?.let { o -> root.removeView(o) }; ov = null; select(i) }
            var x0 = 0f; var drag = false // swipe left closes the tab
            setOnTouchListener { _, e -> val d = e.rawX - x0; when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = e.rawX; drag = false; false }
                MotionEvent.ACTION_MOVE -> { if (!drag && d < -dp(14)) { drag = true; parent.requestDisallowInterceptTouchEvent(true); isPressed = false }; if (drag) { card.translationX = minOf(d, 0f); card.alpha = 1f + d / (w * 1.5f) }; drag }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (drag) { isPressed = false; if (e.actionMasked == MotionEvent.ACTION_UP && d < -w * 0.4f) { closeTab(x); drawOverview() } else card.animate().translationX(0f).alpha(1f).setDuration(200).start() }; drag }
                else -> false } } }
        val h = Url.host(x.url)
        addView(if (x.thumb != null) iv else FrameLayout(a).apply { addView(iv.apply { setBackgroundColor(p.card) }, FrameLayout.LayoutParams(-1, -1)); val ic = x.icon ?: iconFile(h).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
            addView(if (ic != null) ImageView(a).apply { setImageBitmap(ic) } else a.text((x.title.ifEmpty { h }).take(1).uppercase(), 34f, p.sec, true).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER)) }, LinearLayout.LayoutParams(w, ch)) }

    // ---- web ----
    private fun ua(desktop: Boolean) = if (desktop) DESKTOP_UA else WebSettings.getDefaultUserAgent(a).replace("; wv", "")
    private fun page(title: String, body: String) = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'><style>body{font-family:-apple-system,sans-serif;margin:0;padding:60px 28px;text-align:center;color:#000;background:#f2f2f7}h1{font-size:22px}p{color:#6c6c70;font-size:16px}@media(prefers-color-scheme:dark){body{background:#000;color:#fff}}</style></head><body><h1>$title</h1><p>$body</p></body></html>"
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&#39;").replace("\"", "&quot;")
    private fun showPage(x: Tab, html: String) { x.err = true; x.web?.post { x.web?.loadDataWithBaseURL(null, html, "text/html", "utf-8", null) } }

    private fun ask(title: String, msg: String, ok: String, no: () -> Unit, yes: () -> Unit) = a.alert(title, msg, ok, no = no) { yes() }
    private fun ensure(perms: List<String>, cb: (Boolean) -> Unit) {
        val miss = perms.filter { a.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (miss.isEmpty()) cb(true) else { ma.onPerm = cb; a.requestPermissions(miss.toTypedArray(), 1) }
    }
    private fun external(u: Uri, raw: String) {
        ask("Open in another app?", "“${Url.host(t.url)}” wants to open a link with “${u.scheme}”.", "Open", {}) {
            try { val i = if (u.scheme == "intent") Intent.parseUri(raw, Intent.URI_INTENT_SCHEME).apply { component = null; selector = null; addCategory(Intent.CATEGORY_BROWSABLE) } else Intent(Intent.ACTION_VIEW, u)
                a.startActivity(i) } catch (_: Exception) { a.err("No app can open this link.") } }
    }
    // ---- user agents ----
    private fun uaText(x: Tab, u: String) = if (x.desktop) DESKTOP_UA else ch.site(Url.host(u)) ?: ch.agent
    private fun agent(w: WebView, x: Tab, u: String) { val s = uaText(x, u).ifEmpty { ua(false) }; if (w.settings.userAgentString != s) w.settings.userAgentString = s }
    private fun siteAgent() { val x = t; val h = Url.host(x.url); val now = ch.site(h)
        a.sheet("User agent for $h", listOf(Base.Act("Same as Settings", on = now == null) { ch.site(h, null); agentChanged(); t.web?.reload() }) + ch.agents.map { g -> Base.Act(g.first, on = now == g.second) { x.desktop = false; ch.site(h, g.second); agentChanged(); t.web?.reload() } }) }
    fun agentChanged() { val x = t; x.web?.let { agent(it, x, x.url) } }

    // ---- user scripts ----
    private fun isScript(u: String) = Url.web(u) && (Uri.parse(u).path ?: "").endsWith(".user.js")
    fun work(job: () -> Unit, ok: () -> Unit) { Thread { val e = try { job(); null } catch (e: Exception) { e }; a.runOnUiThread { if (e == null) ok() else a.err(e.message ?: "It did not work.") } }.start() }
    fun install(u: String, then: () -> Unit = {}) { var src = ""; toast("Getting the script"); work({ src = scripts.fetch(u) }) {
        val s = UScript("", src, true, u)
        if (!s.valid) a.err("This is not a user script.") else {
            val more = s.all("connect").take(6).joinToString(", ").let { if (it.isEmpty()) "" else "\n\nIt can also contact: $it" }
            a.alert("Install “${s.name}”?", "From ${Url.host(u)}\n\nIt can read and change these pages: ${s.sites.take(6).joinToString(", ").ifEmpty { "none" }}${if (s.sites.size > 6) " and ${s.sites.size - 6} more" else ""}$more\n\nInstall only scripts you trust.", "Install") {
                work({ scripts.save(src, u) }) { scripts.load(); toast("Installed. Reload the page to use it."); then() } } } } }
    private fun inject(v: WebView, x: Tab) { if (!x.err && Url.web(x.url)) try { scripts.code(x.url, x.tok)?.let { v.evaluateJavascript(it, null) } } catch (e: Exception) { toast("A user script could not run") } }

    // ---- media ----
    private fun media() { val x = t; val w = x.web ?: return; w.evaluateJavascript(Sniff.JS) { r ->
        val l = (synchronized(x.media) { x.media.values.toList() } + Sniff.parse(r)).groupBy { it.url }.map { g -> g.value.firstOrNull { it.title.isNotEmpty() } ?: g.value[0] }
        a.push(MediaScreen(a, this, l, x.url), modal = true) } }
    private fun saw(x: Tab, r: WebResourceRequest) { val u = r.url.toString(); val k = Sniff.kind(u) ?: return; if (x.media.size > 200 || x.media.containsKey(u)) return
        x.media[u] = Med(u, k); a.runOnUiThread { if (x === t) refresh() } }
    fun mediaSheet(m: Med, ref: String) { val ua = t.web?.settings?.userAgentString; val l = ArrayList<Base.Act>()
        if (m.kind != Kind.IMAGE) l += Base.Act("Play") { a.startActivity(Intent(a, PlayerActivity::class.java).putExtra("u", m.url).putExtra("ua", ua).putExtra("ref", ref)) } else l += Base.Act("Open in New Tab") { a.popToRoot(); newTab(t.priv, m.url) }
        l += Base.Act(if (m.stream) "Download as MP4" else "Download") { if (m.stream) { val n = (t.title.ifEmpty { Url.host(ref) }).replace(Regex("[\\\\/:*?\"<>|\n]"), " ").trim().take(80) + ".mp4"
            a.startForegroundService(Intent(a, StreamService::class.java).putExtra("u", m.url).putExtra("ua", ua).putExtra("ref", ref).putExtra("name", n)); toast("Saving video. See the notification.") } else enqueueAsk(m.url, ref) }
        l += Base.Act("Open in Another App") { a.safe { a.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(m.url), if (m.hls) "application/x-mpegURL" else when (m.kind) { Kind.VIDEO -> "video/*"; Kind.AUDIO -> "audio/*"; else -> "image/*" }), null)) } }
        l += Base.Act("Copy Address") { a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", m.url)) }
        l += Base.Act("Share") { a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, m.url), null)) }
        a.sheet(m.title.ifEmpty { Url.host(m.url) }, l) }
    private fun enqueueAsk(u: String, ref: String?) { val n = URLUtil.guessFileName(u, null, null); ask("Download “$n”?", Url.host(u), "Download", {}) { enqueue(u, null, null, ref); toast("Downloading") } }
    fun enqueue(url: String, cd: String?, mime: String?, ref: String?, ua: String? = t.web?.settings?.userAgentString) { a.safe {
        val r = DownloadManager.Request(Uri.parse(url)).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, URLUtil.guessFileName(url, cd, mime)); mime?.let { r.setMimeType(it) }
        CookieManager.getInstance().getCookie(url)?.let { r.addRequestHeader("Cookie", it) }; ua?.let { r.addRequestHeader("User-Agent", it) }; ref?.let { r.addRequestHeader("Referer", it) }
        a.getSystemService(DownloadManager::class.java).enqueue(r) } }
    fun clearHistory() { store.clearHistory(); java.io.File(a.filesDir, "icons").deleteRecursively(); closed.clear() }
    fun clearData() { CookieManager.getInstance().removeAllCookies(null); WebStorage.getInstance().deleteAllData(); tabs.firstOrNull { it.web != null }?.web?.clearCache(true) }

    fun download(url: String, cd: String?, mime: String?, ua: String?) {
        if (!Url.web(url)) return; if (isScript(url)) { install(url); return }; val name = URLUtil.guessFileName(url, cd, mime)
        ask("Download “$name”?", Url.host(url), "Download", {}) { a.safe {
            val r = DownloadManager.Request(Uri.parse(url)).setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED).setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name).setMimeType(mime)
            CookieManager.getInstance().getCookie(url)?.let { r.addRequestHeader("Cookie", it) }; ua?.let { r.addRequestHeader("User-Agent", it) }
            a.getSystemService(DownloadManager::class.java).enqueue(r); toast("Downloading") } }
    }
    private fun linkSheet(w: WebView, h: WebView.HitTestResult) {
        val m = Handler(Looper.getMainLooper()) { msg -> val u = msg.data.getString("url"); if (Url.web(u)) {
            a.sheet(u, listOf(Base.Act("Open") { go(u!!) }, Base.Act("Open in New Tab") { val pv = privMode; val o = t; newTab(o.priv, u) },
                Base.Act("Add to Reading List") { store.addReading(u!!, "") }, Base.Act("Download Linked File") { enqueueAsk(u!!, t.url) }, Base.Act("Copy Link") { a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", u)) },
                Base.Act("Share") { a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, u), null)) })) }; true }
        w.requestFocusNodeHref(m.obtainMessage())
    }

    private fun makeWeb(x: Tab): WebView = WebView(a).apply web@{
        settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false
            allowFileAccessFromFileURLs = false; allowUniversalAccessFromFileURLs = false; mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false; setSupportMultipleWindows(true); mediaPlaybackRequiresUserGesture = true; safeBrowsingEnabled = true
            builtInZoomControls = true; displayZoomControls = false; useWideViewPort = true; loadWithOverviewMode = true; textZoom = prefs.getInt("zoom", 100)
            agent(this@web, x, x.url); if (x.priv) { cacheMode = WebSettings.LOAD_NO_CACHE; saveFormData = false } }
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        if (x.priv) setBackgroundColor(0xFF1C1C1E.toInt())
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url; when (u.scheme?.lowercase()) { "http", "https" -> { val s = u.toString(); if (r.isForMainFrame) { if (isScript(s)) { install(s); return true }; if (r.hasGesture() && !r.isRedirect && uaText(x, s).ifEmpty { ua(false) } != v.settings.userAgentString) { agent(v, x, s); v.loadUrl(s); return true } }; return false } "about" -> return u.toString() != "about:blank"
                    "file", "content", "javascript", "data", "blob", "filesystem" -> return true }
                if (r.hasGesture()) external(u, u.toString()); return true }
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? =
                if (blockAds && Ads.blocked(r.url.host)) { r.url.host?.let { if (x.blocked.size < 200) x.blocked += it }; blockedAll.incrementAndGet(); WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) } else { if (!r.isForMainFrame && prefs.getBoolean("media", true)) saw(x, r); null }
            override fun onPageStarted(v: WebView, u: String, f: Bitmap?) { if (u.startsWith("about:") || u.startsWith("data:")) return; x.err = false; if (x === t) closeReader(); x.blocked.clear(); x.media.clear(); x.cmds.clear(); x.tok = "p" + java.util.UUID.randomUUID().toString().replace("-", ""); if (Url.host(u) != Url.host(x.url)) x.icon = null; x.url = u; x.loading = true; x.progress = 5; inject(v, x); if (x === t) refresh() }
            override fun onPageFinished(v: WebView, u: String) { x.loading = false; x.progress = 0
                if (!x.err && Url.web(u)) { x.url = u; if (!x.priv) store.addHist(u, v.title ?: "") }; inject(v, x); if (x === t) refresh() }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) showPage(x, page("Cannot Open Page", "Safari cannot open the page “${esc(Url.host(r.url.toString()))}”.<br>${esc(e.description.toString())}")) }
            override fun onReceivedSslError(v: WebView, h: SslErrorHandler, e: android.net.http.SslError) { h.cancel(); if (e.url == x.url || e.url.startsWith("http")) showPage(x, page("This Connection Is Not Private", "Safari cannot verify the identity of “${esc(Url.host(e.url))}”. Its certificate is not valid, so the page was blocked. Someone may be pretending to be this site to steal your information.<br><br>Use the back button to leave.")) }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView, p: Int) { x.progress = p; if (p >= 100) x.loading = false; if (x === t) refresh() }
            override fun onReceivedIcon(v: WebView, b: Bitmap?) { if (b == null || x.err) return; x.icon = b; if (x.priv || b.width < 32) return
                val f = iconFile(Url.host(x.url)); val c = b.copy(Bitmap.Config.ARGB_8888, false) ?: return
                Thread { try { f.parentFile?.mkdirs(); f.outputStream().use { c.compress(Bitmap.CompressFormat.PNG, 100, it) } } catch (_: Exception) {} }.start() }
            override fun onReceivedTitle(v: WebView, s: String?) { if (!x.err) x.title = s ?: "" }
            override fun onCreateWindow(v: WebView, dialog: Boolean, gesture: Boolean, m: Message): Boolean { if (!gesture) return false; newTab(x.priv, null, m); return true }
            override fun onPermissionRequest(r: PermissionRequest) { a.runOnUiThread {
                val want = r.resources.filter { it == PermissionRequest.RESOURCE_VIDEO_CAPTURE || it == PermissionRequest.RESOURCE_AUDIO_CAPTURE }
                if (want.isEmpty()) { r.deny(); return@runOnUiThread }
                val what = want.joinToString(" and ") { if (it == PermissionRequest.RESOURCE_VIDEO_CAPTURE) "Camera" else "Microphone" }
                ask("“${Url.host(r.origin.toString())}” Would Like to Use Your $what", "", "Allow", { r.deny() }) {
                    ensure(want.map { if (it == PermissionRequest.RESOURCE_VIDEO_CAPTURE) Manifest.permission.CAMERA else Manifest.permission.RECORD_AUDIO }) { ok -> if (ok) r.grant(want.toTypedArray()) else r.deny() } } } }
            override fun onGeolocationPermissionsShowPrompt(o: String, cb: GeolocationPermissions.Callback) {
                ask("“${Url.host(o)}” Would Like to Use Your Current Location", "", "Allow", { cb.invoke(o, false, false) }) { ensure(listOf(Manifest.permission.ACCESS_FINE_LOCATION)) { ok -> cb.invoke(o, ok, false) } } }
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                ma.onResult = { c, d -> cb.onReceiveValue(FileChooserParams.parseResult(c, d)) }
                return try { @Suppress("DEPRECATION") a.startActivityForResult(p.createIntent(), 2); true } catch (_: Exception) { ma.onResult = null; cb.onReceiveValue(null); false } }
            override fun onShowCustomView(v: View, cb: CustomViewCallback) { fs = v; root.addView(v, FrameLayout.LayoutParams(-1, -1)); v.setBackgroundColor(Color.BLACK) }
            override fun onHideCustomView() { fs?.let { root.removeView(it) }; fs = null }
            override fun onJsAlert(v: WebView, u: String, m: String, r: JsResult): Boolean { ask("“${Url.host(u)}” says", m, "OK", { r.cancel() }) { r.confirm() }; return true }
            override fun onJsPrompt(v: WebView, u: String, m: String, d: String?, r: JsPromptResult): Boolean {
                if (x.tok.isNotEmpty() && m == x.tok) { r.confirm(try { scripts.call(this@BrowserScreen, x, v, JSONObject(d ?: "")) } catch (_: Exception) { "" }); return true }
                a.alert("“${Url.host(u)}” says", m, "OK", input = d ?: "", no = { r.cancel() }) { r.confirm(it) }; return true }
            override fun onJsConfirm(v: WebView, u: String, m: String, r: JsResult): Boolean { ask("“${Url.host(u)}” says", m, "OK", { r.cancel() }) { r.confirm() }; return true }
        }
        setDownloadListener { u, ua, cd, mime, _ -> download(u, cd, mime, ua) }
        setOnLongClickListener { val h = hitTestResult; if (h.type == WebView.HitTestResult.IMAGE_TYPE && Url.web(h.extra)) { mediaSheet(Med(h.extra!!, Kind.IMAGE), x.url); true } else if (h.type == WebView.HitTestResult.SRC_ANCHOR_TYPE || h.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) { linkSheet(this, h); true } else false }
        setOnScrollChangeListener { _, _, y, _, oy -> if (y > oy + 6 && y > dp(80)) collapse(true) else if (y < oy - 6 || y < dp(20)) collapse(false) }
        setFindListener { i, n, _ -> if (finding) rel.alpha = 1f.also { cancel.text = if (n == 0) "Done" else "${i + 1}/$n  Done" } }
    }

    override fun back(): Boolean {
        if (fs != null) { (fs?.let { root.removeView(it) }); fs = null; return true }
        if (ov != null) { closeOverview(); return true }
        if (editing) { stopEdit(); return true }
        if (reader != null) { closeReader(); return true }
        if (collapsed) collapse(false)
        val w = t.web; if (w != null && w.canGoBack()) { w.goBack(); return true }
        return false
    }
    override fun shown() { consume(); t.web?.onResume() }
    override fun hidden() {
        t.web?.onPause()
        val ar = JSONArray(); tabs.filter { !it.priv && (it.url.isNotEmpty()) }.forEach { ar.put(JSONObject().put("u", it.url).put("t", it.title)) }
        val idx = tabs.filter { !it.priv && it.url.isNotEmpty() }.indexOf(t).coerceAtLeast(0)
        prefs.edit().putString("tabs", JSONObject().put("t", ar).put("c", idx).toString()).putInt("blocked", blockedAll.get()).apply()
    }
}

class BookmarksScreen(a: Base, private val owner: BrowserScreen) : Screen(a) {
    private var tab = 0; private lateinit var page: Page
    override fun build(): View {
        page = Page(a, "Bookmarks", this); page.right("Done") { a.pop(this) }
        page.dock(TabBar(a, listOf(R.drawable.ic_book to "Bookmarks", R.drawable.i_list_alt to "Reading List", R.drawable.i_history to "History"), tab) { tab = it; draw() }, a.dp(50))
        draw(); return page
    }
    private fun draw() {
        val s = owner.store; page.title = listOf("Bookmarks", "Reading List", "History")[tab]
        val tbl = listOf("bm", "rl", "hist")[tab]
        page.render {
            val items = when (tab) { 0 -> s.bookmarks(); 1 -> s.reading(); else -> s.history(200) }
            if (items.isEmpty()) page.body.addView(a.empty("No ${page.title}"))
            else for ((day, l) in items.groupBy { i -> if (tab != 2) "" else android.text.format.DateUtils.getRelativeTimeSpanString(i.ts, System.currentTimeMillis(), android.text.format.DateUtils.DAY_IN_MILLIS).toString() }) { if (day.isNotEmpty()) page.body.addView(a.header(day)); page.body.addView(a.card(l.map { i ->
                val r = a.row(i.title.ifEmpty { Url.host(i.url) }, i.url, lead = a.icon(if (tab == 1) R.drawable.i_list_alt else if (tab == 2) R.drawable.i_history else if (i.fav) R.drawable.i_favorite else R.drawable.ic_book, a.th.sec).apply { layoutParams = LinearLayout.LayoutParams(a.dp(22), a.dp(22)) }) { owner.go(i.url); a.pop(this) }
                SwipeRow(a, r, listOf(Swipe("Delete", RED) { s.del(tbl, i.id); draw() })) })) }
        }
    }
}
