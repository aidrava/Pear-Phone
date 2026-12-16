package xyz.pearos.settings

import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/** Hide apps from Pear Launcher's home screen, App Library and search. The list itself lives in the launcher. */
object Hidden {
    private val uri = Uri.parse("content://xyz.pearos.launcher.hidden")
    private fun call(a: A, method: String, pkg: String? = null): List<String>? =
        runCatching { a.contentResolver.call(uri, method, pkg, Bundle())?.getStringArrayList("packages") }.getOrNull()

    fun list(a: A): Set<String> = call(a, "list").orEmpty().toSet()

    val page = Page("Hide Apps") { a ->
        val hidden = list(a)
        val apps = launchables(a).filter { it.activityInfo.packageName != a.packageName }
            .distinctBy { it.activityInfo.packageName }
        listOf(Group(apps.sortedBy { it.activityInfo.packageName !in hidden }.map { ri ->
            val p = ri.activityInfo.packageName
            Row(ri.loadLabel(a.packageManager).toString(), "", 0, p, T.TOGGLE, { x -> p in list(x) }, { x, v ->
                if (call(x, if (v as Boolean) "hide" else "show", p) == null)
                    Toast.makeText(x, "Pear Launcher is not available", Toast.LENGTH_SHORT).show()
            }, drawable = { ri.loadIcon(it.packageManager) })
        }, "Hidden apps", "Switched-on apps disappear from the home screen but stay installed and keep working. Settings can't be hidden, so you can always undo this."))
    }
}
