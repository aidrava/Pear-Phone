package xyz.pearos.browser

import android.content.SharedPreferences
import android.view.View
import android.webkit.*
import org.json.JSONArray
import org.json.JSONObject

val AGENTS = listOf("Default (this phone)" to "",
    "iPhone, Safari" to "Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1",
    "iPad, Safari" to "Mozilla/5.0 (iPad; CPU OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1",
    "Mac, Safari" to "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Safari/605.1.15",
    "Android, Chrome" to "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Mobile Safari/537.36",
    "Windows, Chrome" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36",
    "Windows, Edge" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0.0.0 Safari/537.36 Edg/138.0.0.0",
    "Linux, Firefox" to "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0")

/** User agents and search engines: built-in lists plus the user's own, default and per site. */
class Choices(val p: SharedPreferences) {
    private fun own(k: String): List<Pair<String, String>> = try { JSONArray(p.getString(k, "[]")).let { a -> (0 until a.length()).map { a.getJSONArray(it).getString(0) to a.getJSONArray(it).getString(1) } } } catch (_: Exception) { emptyList() }
    private fun put(k: String, l: List<Pair<String, String>>) = p.edit().putString(k, JSONArray(l.map { JSONArray(listOf(it.first, it.second)) }).toString()).apply()
    val ownAgents get() = own("agents"); val agents get() = AGENTS + ownAgents
    val ownEngines get() = own("engines"); val engines get() = ENGINES + ownEngines
    fun add(k: String, n: String, v: String) = put(k, own(k).filter { it.first != n } + (n to v)); fun remove(k: String, n: String) = put(k, own(k).filter { it.first != n })
    var agent: String get() = p.getString("ua", "") ?: ""; set(v) = p.edit().putString("ua", v).apply()
    private val sites get() = try { JSONObject(p.getString("uaSites", "{}")!!) } catch (_: Exception) { JSONObject() }
    fun site(h: String): String? = sites.let { if (it.has(h)) it.getString(h) else null }
    fun site(h: String, ua: String?) { val s = sites; if (ua == null) s.remove(h) else s.put(h, ua); p.edit().putString("uaSites", s.toString()).apply() }
    fun siteList() = sites.let { s -> s.keys().asSequence().map { it to s.getString(it) }.toList() }
    fun name(ua: String) = agents.firstOrNull { it.second == ua }?.first ?: "Custom"
    var engine: Int get() = engines.indexOfFirst { it.first == p.getString("engineName", "") }.let { if (it >= 0) it else p.getInt("engine", 0).coerceIn(0, ENGINES.size - 1) }; set(i) = p.edit().putString("engineName", engines[i].first).apply()
    fun search(q: String): String { val e = engines[engine].second; val s = android.net.Uri.encode(q); return if ("%s" in e) e.replace("%s", s) else if ("%keywords%" in e) e.replace("%keywords%", s) else e + s }
}

class SettingsScreen(a: Base, private val b: BrowserScreen) : Screen(a) {
    private lateinit var page: Page
    override fun build(): View { page = Page(a, "Settings", this); page.right("Done") { a.pop(this) }; draw(); return page }
    override fun shown() = draw()
    private fun draw(): Unit = page.render {
        val c = b.ch
        page.body.addView(a.header("Search")); page.body.addView(a.card(listOf(a.row("Search Engine", value = c.engines[c.engine].first, chev = true) { a.push(PickScreen(a, b, "engines")) })))
        page.body.addView(a.header("Websites")); page.body.addView(a.card(listOf(
            a.row("User Agent", value = c.name(c.agent), chev = true) { a.push(PickScreen(a, b, "agents")) },
            a.row("User Scripts", value = "${b.scripts.list.count { it.on }}", chev = true) { a.push(ScriptsScreen(a, b)) },
            a.row("Find Media on Pages", sw = c.p.getBoolean("media", true), onSw = { c.p.edit().putBoolean("media", it).apply() }),
            a.row("Block Ads and Trackers", sw = c.p.getBoolean("ads", true), onSw = { c.p.edit().putBoolean("ads", it).apply() }))))
        page.body.addView(a.card(listOf(a.row("Downloads", chev = true) { a.push(DownloadsScreen(a)) })))
        page.body.addView(a.header("Privacy")); page.body.addView(a.card(listOf(
            a.row("Clear History", color = RED) { a.alert("Clear History?", "", "Clear", red = true) { b.clearHistory() } },
            a.row("Clear Website Data", color = RED) { a.alert("Clear Website Data?", "You will be signed out of websites.", "Clear", red = true) { b.clearData() } })))
        page.body.addView(a.note("Ad list: AdAway (CC BY 3.0). Reader: Mozilla Readability. Player: AndroidX Media3 (both Apache 2.0). Icons: Framework7 (MIT)."))
    }
}

/** k = "engines" or "agents": pick the default, add own ones, per-site agents. */
class PickScreen(a: Base, private val b: BrowserScreen, private val k: String) : Screen(a) {
    private lateinit var page: Page; private val ag = k == "agents"
    override fun build(): View { page = Page(a, if (ag) "User Agent" else "Search Engine", this, "Settings"); page.right(R.drawable.i_add) { add() }; draw(); return page }
    private fun add() = a.alert("Name", "", "Next", input = "") { n -> if (n.isNotBlank()) a.alert(if (ag) "User Agent Text" else "Search Address", if (ag) "" else "Put %s where the search words go.", "Add", input = if (ag) WebSettings.getDefaultUserAgent(a) else "https://", hint = "") { v ->
        val s = v.trim().replace("\n", ""); if (ag && s.isNotEmpty() || s.startsWith("https://") && s.length > 12) { b.ch.add(k, n.trim(), s); draw() } else a.err(if (ag) "The text is empty." else "The address must start with https://") } }
    private fun draw(): Unit = page.render {
        val c = b.ch; val own = (if (ag) c.ownAgents else c.ownEngines).map { it.first }
        val l = if (ag) c.agents else c.engines; val cur = if (ag) l.indexOfFirst { it.second == c.agent } else c.engine
        page.body.addView(a.card(l.mapIndexed { i, e -> val r = a.row(e.first, if (e.first in own) e.second else null) { if (ag) c.agent = e.second else c.engine = i; b.agentChanged(); draw() }
            if (i == cur) r.addView(a.icon(R.drawable.i_check), android.widget.LinearLayout.LayoutParams(a.dp(22), a.dp(22)))
            if (e.first in own) SwipeRow(a, r, listOf(Swipe("Delete", RED) { if (ag && c.agent == e.second) c.agent = ""; c.remove(k, e.first); draw() })) else r }))
        if (ag) { val s = c.siteList(); if (s.isNotEmpty()) { page.body.addView(a.header("Websites")); page.body.addView(a.card(s.map { (h, u) -> SwipeRow(a, a.row(h, value = c.name(u)), listOf(Swipe("Delete", RED) { c.site(h, null); draw() })) })) }
            page.body.addView(a.note("The default applies to every website. To choose one for a single website, open it and use aA, User Agent. A wrong user agent can break pages.")) }
        else page.body.addView(a.note("Tap + to add your own."))
    }
}
