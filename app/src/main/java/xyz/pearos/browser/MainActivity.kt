package xyz.pearos.browser

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle

class MainActivity : Base() {
    var pending: String? = null
    var onResult: ((Int, Intent?) -> Unit)? = null
    var onPerm: ((Boolean) -> Unit)? = null
    override fun accent(night: Boolean) = if (night) 0xFF0A84FF.toInt() else BLUE
    override fun home(): Screen = BrowserScreen(this)
    override fun onCreate(s: Bundle?) { take(intent); super.onCreate(s) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i); (stack.firstOrNull() as? BrowserScreen)?.consume() }
    private fun take(i: Intent?) {
        pending = when (i?.action) {
            Intent.ACTION_VIEW -> i.dataString?.takeIf { Url.web(it) }
            Intent.ACTION_WEB_SEARCH -> i.getStringExtra(SearchManager.QUERY)
            else -> null }
    }
    @Deprecated("") override fun onActivityResult(r: Int, c: Int, d: Intent?) { onResult?.invoke(c, d); onResult = null }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { onPerm?.invoke(r.isNotEmpty() && r.all { it == 0 }); onPerm = null }
}
