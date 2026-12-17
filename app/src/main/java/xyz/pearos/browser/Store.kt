package xyz.pearos.browser

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri

class Item(val id: Long, val url: String, val title: String, val fav: Boolean = false, val ts: Long = 0)

class Store(c: Context) : SQLiteOpenHelper(c, "safari.db", null, 2) {
    override fun onCreate(d: SQLiteDatabase) {
        d.execSQL("create table bm(id integer primary key, url text unique, title text, fav int, ts int)")
        d.execSQL("create table hist(id integer primary key, url text unique, title text, ts int, n int default 1)")
        d.execSQL("create table rl(id integer primary key, url text unique, title text, ts int)")
        for ((t, u) in listOf("Wikipedia" to "https://www.wikipedia.org/", "DuckDuckGo" to "https://duckduckgo.com/", "OpenStreetMap" to "https://www.openstreetmap.org/", "F-Droid" to "https://f-droid.org/"))
            d.insert("bm", null, ContentValues().apply { put("url", u); put("title", t); put("fav", 1); put("ts", System.currentTimeMillis()) })
    }
    override fun onUpgrade(d: SQLiteDatabase, o: Int, n: Int) { if (o < 2) d.execSQL("alter table hist add column n int default 1") }

    private fun list(t: String, where: String? = null, args: Array<String>? = null, limit: String? = null, order: String = "ts desc") = readableDatabase.query(t, null, where, args, null, null, order, limit).use { c ->
        val r = ArrayList<Item>(); while (c.moveToNext()) r += Item(c.getLong(0), c.getString(1), c.getString(2) ?: "", c.getColumnIndex("fav").let { it >= 0 && c.getInt(it) == 1 }, c.getLong(c.getColumnIndexOrThrow("ts"))); r }
    private fun put(t: String, url: String, title: String, extra: ContentValues.() -> Unit = {}) { writableDatabase.insertWithOnConflict(t, null, ContentValues().apply { put("url", url); put("title", title); put("ts", System.currentTimeMillis()); extra() }, SQLiteDatabase.CONFLICT_REPLACE) }

    fun bookmarks() = list("bm"); fun favs() = list("bm", "fav=1")
    fun isBm(url: String) = list("bm", "url=?", arrayOf(url)).firstOrNull()
    fun addBm(url: String, title: String, fav: Boolean) = put("bm", url, title) { put("fav", if (fav) 1 else 0) }
    fun history(n: Int = 300) = list("hist", limit = "$n")
    fun addHist(url: String, title: String) {
        val st = writableDatabase.compileStatement("update hist set title=?, ts=?, n=n+1 where url=?").apply { bindString(1, title); bindLong(2, System.currentTimeMillis()); bindString(3, url) }
        if (st.use { it.executeUpdateDelete() } == 0) put("hist", url, title)
    }
    fun frequent() = list("hist", "n>2", null, "24", "n desc").distinctBy { Url.host(it.url) }.take(8)
    fun reading() = list("rl"); fun addReading(url: String, title: String) = put("rl", url, title)
    fun del(t: String, id: Long) { writableDatabase.delete(t, "id=?", arrayOf("$id")) }
    fun clearHistory() { writableDatabase.delete("hist", null, null) }
    fun suggest(q: String): List<Item> { val l = "%$q%"; return list("bm", "url like ? or title like ?", arrayOf(l, l), "4") + list("hist", "url like ? or title like ?", arrayOf(l, l), "6") }
}

object Ads {
    private val hosts = HashSet<String>(); @Volatile private var ready = false
    fun load(c: Context) { Thread { try { c.assets.open("adhosts.txt").bufferedReader().useLines { it.forEach { l -> hosts += l.trim() } } } catch (_: Exception) {}; ready = true }.start() }
    fun blocked(h: String?): Boolean { if (!ready || h == null) return false; var s: String = h; while (true) { if (s in hosts) return true; val i = s.indexOf('.'); if (i < 0 || s.indexOf('.', i + 1) < 0) return false; s = s.substring(i + 1) } }
}

val ENGINES = listOf("DuckDuckGo" to "https://duckduckgo.com/?q=", "Startpage" to "https://www.startpage.com/do/search?q=", "Bing" to "https://www.bing.com/search?q=", "Google" to "https://www.google.com/search?q=",
    "Yahoo" to "https://search.yahoo.com/search?p=", "Brave Search" to "https://search.brave.com/search?q=", "Ecosia" to "https://www.ecosia.org/search?q=", "Wikipedia" to "https://en.wikipedia.org/w/index.php?search=")

object Url {
    fun fix(raw: String, search: (String) -> String): String {
        val s = raw.trim(); val low = s.lowercase()
        if (low.startsWith("http://") || low.startsWith("https://")) return s
        if (!s.contains(' ') && !s.contains(':') && (s.contains('.') || low.startsWith("localhost")) && !s.startsWith(".") && !s.endsWith(".")) return "https://$s"
        return search(s)
    }
    fun host(u: String): String = try { Uri.parse(u).host?.removePrefix("www.") ?: u } catch (_: Exception) { u }
    fun web(u: String?): Boolean = u != null && (u.startsWith("http://", true) || u.startsWith("https://", true))
}
