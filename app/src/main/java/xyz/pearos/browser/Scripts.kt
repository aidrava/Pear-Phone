package xyz.pearos.browser

import android.content.*
import android.view.View
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/** One user script (Tampermonkey format). */
class UScript(val id: String, val src: String, var on: Boolean, val from: String) {
    private val meta = HashMap<String, MutableList<String>>()
    init { Regex("==UserScript==(.*?)==/UserScript==", RegexOption.DOT_MATCHES_ALL).find(src)?.groupValues?.get(1)?.lines()?.forEach { l -> Regex("^\\s*//\\s*@(\\S+)\\s*(.*?)\\s*$").find(l)?.let { meta.getOrPut(it.groupValues[1]) { ArrayList() } += it.groupValues[2] } } }
    fun all(k: String): List<String> = meta[k].orEmpty(); fun one(k: String) = all(k).firstOrNull().orEmpty()
    val valid get() = one("name").isNotEmpty(); val name get() = one("name"); val sites get() = all("match") + all("include"); val runAt get() = one("run-at").ifEmpty { "document-idle" }
    val needs get() = all("require") + all("resource").map { it.substringAfter(' ').trim() }
    private val inc by lazy { all("match").mapNotNull(::match) + all("include").mapNotNull(::glob) }; private val exc by lazy { all("exclude-match").mapNotNull(::match) + all("exclude").mapNotNull(::glob) }
    fun runs(u: String): Boolean { val s = u.substringBefore('#'); return on && inc.any { it.containsMatchIn(s) } && exc.none { it.containsMatchIn(s) } }
    private fun q(s: String) = s.split('*').joinToString(".*") { Regex.escape(it) }
    private fun match(p: String): Regex? { if (p == "<all_urls>") return Regex("^https?://"); val m = Regex("^(\\*|https?)://(\\*|(?:\\*\\.)?[^/*]+)(/.*)$").find(p) ?: return null; val (s, h, path) = m.destructured
        return Regex("^" + (if (s == "*") "https?" else s) + "://" + (if (h == "*") "[^/]+" else if (h.startsWith("*.")) "([^/]+\\.)?" + Regex.escape(h.drop(2)) else Regex.escape(h)) + "(:\\d+)?" + q(path) + "$") }
    private fun glob(p: String): Regex? = try { if (p.length > 2 && p.startsWith("/") && p.endsWith("/")) Regex(p.drop(1).dropLast(1)) else Regex("^" + q(p) + "$") } catch (_: Exception) { null }
    /** @connect: named hosts only; "*" never reaches addresses inside the home network. */
    fun mayReach(page: String, u: URL): Boolean { val h = u.host.lowercase(); val l = all("connect").map { it.lowercase() }
        if (l.any { it != "*" && (h == it || h.endsWith(".$it")) } || "self" in l && h == Url.host(page)) return true
        return "*" in l && InetAddress.getAllByName(h).none { it.isSiteLocalAddress || it.isLoopbackAddress || it.isLinkLocalAddress || it.isAnyLocalAddress } }
}

class Scripts(private val c: Context) {
    private val dir = File(c.filesDir, "scripts").apply { mkdirs() }; private val prefs = c.getSharedPreferences("scripts", 0)
    val list = ArrayList<UScript>()
    init { load() }
    fun load() { list.clear(); dir.listFiles { f -> f.name.endsWith(".js") }?.sortedBy { it.lastModified() }?.forEach { f -> val id = f.name.removeSuffix(".js"); list += UScript(id, f.readText(), prefs.getBoolean("on_$id", true), prefs.getString("from_$id", "") ?: "") } }
    fun toggle(s: UScript, v: Boolean) { s.on = v; prefs.edit().putBoolean("on_${s.id}", v).apply() }
    fun delete(s: UScript) { File(dir, "${s.id}.js").delete(); File(dir, "${s.id}.d").deleteRecursively(); c.deleteSharedPreferences("us_${s.id}"); prefs.edit().remove("on_${s.id}").remove("from_${s.id}").apply(); load() }
    private fun dep(id: String, u: String) = File(dir, "$id.d/" + java.security.MessageDigest.getInstance("SHA-256").digest(u.toByteArray()).joinToString("") { "%02x".format(it) })
    /** Off the main thread. Same name + namespace replaces the old version and keeps its saved values. */
    fun save(src: String, from: String, old: UScript? = null) {
        val n = UScript("", src, true, from); if (!n.valid) throw Exception("This is not a user script: it has no name.")
        val id = (old ?: list.firstOrNull { it.name == n.name && it.one("namespace") == n.one("namespace") })?.id ?: System.currentTimeMillis().toString(36)
        for (u in n.needs) { val t = fetch(u); dep(id, u).apply { parentFile!!.mkdirs(); writeText(t) } }
        File(dir, "$id.js").writeText(src); prefs.edit().putString("from_$id", from).apply()
    }
    fun fetch(u: String): String { if (!u.startsWith("https://")) throw Exception("Only https addresses are allowed: $u")
        val h = URL(u).openConnection() as HttpURLConnection; h.connectTimeout = 15000; h.readTimeout = 20000
        try { if (h.responseCode != 200) throw Exception("The server answered ${h.responseCode}."); return String(read(h.inputStream, 4 shl 20)) } finally { h.disconnect() } }
    private fun read(i: java.io.InputStream, max: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(16384); while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > max) throw Exception("The answer is too large.") }; return o.toByteArray() }

    /** Code for this page, or null. `tok` is secret per page load; the page itself cannot guess it. */
    fun code(u: String, tok: String): String? {
        val l = list.filter { it.runs(u) }; if (l.isEmpty()) return null; val api = c.assets.open("gm.js").bufferedReader().readText()
        val host = JSONObject.quote(java.net.URI(u.substringBefore('#').substringBefore('?')).host ?: "")
        return l.joinToString("\n", "(function(){if(location.hostname!==$host||window['$tok'])return;Object.defineProperty(window,'$tok',{value:{}});\n$api\n", "\n})()") { s ->
            val res = JSONObject(); s.all("resource").forEach { r -> val f = dep(s.id, r.substringAfter(' ').trim()); if (f.exists()) res.put(r.substringBefore(' '), f.readText()) }
            val info = JSONObject().put("scriptHandler", "Pear").put("version", "1.0").put("script", JSONObject().put("name", s.name).put("version", s.one("version")).put("namespace", s.one("namespace")).put("description", s.one("description")).put("matches", JSONArray(s.all("match"))).put("grant", JSONArray(s.all("grant"))))
            val req = s.all("require").joinToString("\n;\n") { r -> dep(s.id, r).takeIf { it.exists() }?.readText() ?: "" }
            "__pear('$tok','${s.id}',${JSONObject.quote(s.runAt)},$info,$res,function(GM,GM_info,unsafeWindow,GM_getValue,GM_setValue,GM_deleteValue,GM_listValues,GM_addStyle,GM_addElement,GM_openInTab,GM_setClipboard,GM_notification,GM_registerMenuCommand,GM_unregisterMenuCommand,GM_getResourceText,GM_getResourceURL,GM_xmlhttpRequest,GM_download,GM_log){\n$req\n;\n${s.src}\n});" }
    }

    /** Synchronous calls coming from gm.js through prompt(). Runs on the main thread. */
    fun call(b: BrowserScreen, x: Tab, w: WebView, j: JSONObject): String {
        val s = list.firstOrNull { it.id == j.getString("s") && it.runs(x.url) } ?: return ""; val kv = c.getSharedPreferences("us_${s.id}", 0); val k = j.optString("k"); val v = j.optString("v")
        val g = s.all("grant").map { it.removePrefix("GM_").removePrefix("GM.").lowercase() }
        when (val op = j.getString("op")) {
            "get" -> return kv.getString(k, "") ?: ""
            "set" -> if (v.length < 2 shl 20) kv.edit().putString(k, v).apply()
            "del" -> kv.edit().remove(k).apply()
            "list" -> return JSONArray(kv.all.keys.toList()).toString()
            "clip" -> if ("setclipboard" in g) c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("script", v))
            "note" -> b.toast(v.take(200))
            "menu" -> { x.cmds.removeAll { it.second == k }; if (x.cmds.size < 30) x.cmds += v to k }
            "unmenu" -> x.cmds.removeAll { it.second == k }
            "open" -> if ("openintab" in g && Url.web(v)) b.newTab(x.priv, v)
            "dl" -> if ("download" in g) b.download(v, if (k.isEmpty()) null else "attachment; filename=\"${k.replace("\"", "")}\"", null, w.settings.userAgentString)
            "xhr" -> if ("xmlhttprequest" in g) { val page = x.url; val ua = w.settings.userAgentString; Thread {
                val r = try { xhr(s, page, ua, JSONObject(v)) } catch (e: Exception) { JSONObject().put("error", e.message ?: "failed") }
                w.post { if (x.web === w) w.evaluateJavascript("window['${x.tok}']&&window['${x.tok}'][${JSONObject.quote(k)}]&&window['${x.tok}'][${JSONObject.quote(k)}]($r)", null) } }.start() } else return "no"
            else -> return "unknown $op"
        }
        return ""
    }
    private fun xhr(s: UScript, page: String, ua: String, o: JSONObject): JSONObject {
        var u = URL(URL(page), o.getString("url")); var body = o.optString("data").takeIf { it.isNotEmpty() }; var method = o.optString("method", "GET").uppercase()
        repeat(6) { // redirects by hand: every hop must be allowed too
            if (u.protocol !in listOf("http", "https") || !s.mayReach(page, u)) throw Exception("${u.host} is not in this script's @connect list")
            val h = u.openConnection() as HttpURLConnection; h.instanceFollowRedirects = false; h.connectTimeout = 15000; h.readTimeout = 30000; h.requestMethod = method; h.setRequestProperty("User-Agent", ua)
            o.optJSONObject("headers")?.let { hd -> hd.keys().forEach { k -> h.setRequestProperty(k, hd.getString(k)) } }
            try {
                if (body != null) { h.doOutput = true; h.outputStream.use { it.write(body!!.toByteArray()) } }
                val code = h.responseCode; val loc = h.getHeaderField("Location")
                if (code in 300..399 && loc != null) { val n = URL(u, loc); if (n.host != u.host) o.remove("headers"); u = n; if (code != 307 && code != 308) { method = "GET"; body = null }; return@repeat }
                val d = (if (code >= 400) h.errorStream else h.inputStream)?.use { read(it, 8 shl 20) } ?: ByteArray(0)
                val hs = h.headerFields.filterKeys { it != null }.entries.joinToString("\r\n") { "${it.key.lowercase()}: ${it.value.joinToString(", ")}" }
                val r = JSONObject().put("status", code).put("statusText", h.responseMessage ?: "").put("finalUrl", u.toString()).put("headers", hs)
                return if (o.optBoolean("bin")) r.put("b64", android.util.Base64.encodeToString(d, android.util.Base64.NO_WRAP)) else r.put("text", String(d))
            } finally { h.disconnect() }
        }
        throw Exception("Too many redirects")
    }
}

class ScriptsScreen(a: Base, private val b: BrowserScreen) : Screen(a) {
    private lateinit var page: Page
    override fun build(): View { page = Page(a, "User Scripts", this, "Back"); page.right(R.drawable.i_add) { a.sheet("Add a Script", listOf(Base.Act("Find Scripts on Greasy Fork") { a.popToRoot(); b.open("https://greasyfork.org/scripts") }, Base.Act("From Address") { a.alert("Script Address", "", "Get", input = "", hint = "https://….user.js") { if (it.isNotBlank()) b.install(it.trim()) { draw() } } }, Base.Act("Write or Paste") { a.push(EditScript(a, b, null), modal = true) })) }; draw(); return page }
    override fun shown() = draw()
    private fun draw(): Unit = page.render {
        val l = b.scripts.list; if (l.isEmpty()) page.body.addView(a.empty("No User Scripts"))
        else page.body.addView(a.card(l.map { s -> SwipeRow(a, a.row(s.name, s.one("version").let { v -> if (v.isEmpty()) s.sites.firstOrNull() else "Version $v" }, sw = s.on, onSw = { v -> b.scripts.toggle(s, v) }), listOf(
            Swipe("Edit", 0xFF8E8E93.toInt()) { a.push(EditScript(a, b, s), modal = true) }, Swipe("Update", a.th.accent) { val u = s.one("downloadURL").ifEmpty { s.from }; if (u.isEmpty()) b.toast("This script has no update address") else b.install(u) { draw() } },
            Swipe("Delete", RED) { a.alert("Delete “${s.name}”?", "Its saved data is deleted too.", "Delete", red = true) { b.scripts.delete(s); draw() } })) }))
        page.body.addView(a.note("Scripts can read and change the pages they run on. Add only scripts you trust. Swipe a script left to edit, update or delete it."))
    }
}
class EditScript(a: Base, private val b: BrowserScreen, private val s: UScript?) : Screen(a) {
    private var t = s?.src ?: "// ==UserScript==\n// @name        My Script\n// @match       https://example.com/*\n// @grant       none\n// ==/UserScript==\n\n"
    override fun build(): View { val p = Page(a, if (s == null) "New Script" else "Edit Script", this); p.left("Cancel") { a.pop(this) }
        p.right("Save") { b.work({ b.scripts.save(t, s?.from ?: "", s) }) { b.scripts.load(); a.pop(this) } }
        p.body.addView(a.card(listOf(a.field("Script", t, true) { t = it }.apply { typeface = android.graphics.Typeface.MONOSPACE; textSize = 13f; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; minLines = 16; gravity = android.view.Gravity.TOP }))); return p }
}
