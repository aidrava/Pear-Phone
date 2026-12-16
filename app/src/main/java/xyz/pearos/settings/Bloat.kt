package xyz.pearos.settings

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Suggests preinstalled apps that are safe to remove. Removal is for this user only, so Restore always works for system apps. */
object Bloat {
    // package (or prefix ending in '.') -> why it is suggested. Never list dialer, messages, contacts, camera, SystemUI or Google core here.
    private val known = linkedMapOf(
        "com.facebook." to "Facebook preload", "com.instagram.lite" to "Preinstalled social app",
        "com.linkedin.android" to "Preinstalled social app", "com.eterno.shortvideos" to "Promoted video app",
        "flipboard.boxer.app" to "News feed", "com.opera.max." to "Data saver with ads",
        "com.microsoft.office." to "Office preload", "com.microsoft.skydrive" to "OneDrive preload",
        "com.netflix." to "Streaming preload", "com.amazon." to "Shopping preload",
        "com.mygalaxy" to "Samsung offers", "com.samsung.android.bixby." to "Bixby", "com.samsung.android.app.settings.bixby" to "Bixby",
        "com.samsung.android.app.spage" to "Bixby Home", "com.samsung.android.app.social" to "Samsung Social",
        "com.samsung.android.app.camera.sticker." to "Camera stickers", "com.samsung.android.stickercenter" to "Stickers",
        "com.samsung.android.app.dressroom" to "Samsung wallpapers", "com.samsung.android.themestore" to "Galaxy Themes",
        "com.samsung.android.game.gamehome" to "Game Launcher", "com.samsung.android.game.gametools" to "Game Tools",
        "com.samsung.android.kidsinstaller" to "Kids Home", "com.samsung.android.smartfitting" to "Smart fitting",
        "com.samsung.android.app.watchmanagerstub" to "Galaxy Wearable installer", "com.samsung.android.beaconmanager" to "Nearby ads and beacons",
        "com.samsung.android.rubin.app" to "Samsung usage profiling", "com.samsung.android.spaymini" to "Samsung Pay",
        "com.samsung.android.samsungpass" to "Samsung Pass", "com.samsung.android.samsungpassautofill" to "Samsung Pass",
        "com.samsung.knox.securefolder" to "Secure Folder", "com.sec.android.widgetapp." to "Samsung widget",
        "com.sec.android.app.samsungapps" to "Galaxy Store", "com.sec.android.app.fm" to "FM Radio",
        "com.google.android.apps.tachyon" to "Google Meet / Duo", "com.google.android.videos" to "Google TV",
        "com.google.android.music" to "Google Play Music", "com.google.android.play.games" to "Google Play Games",
    )
    private fun why(p: String) = known[p] ?: known.entries.firstOrNull { it.key.endsWith('.') && p.startsWith(it.key) }?.value
    private fun system(i: ApplicationInfo) = i.flags and ApplicationInfo.FLAG_SYSTEM != 0

    private fun all(a: A, installed: Boolean): List<ApplicationInfo> =
        a.packageManager.getInstalledApplications(PackageManager.MATCH_UNINSTALLED_PACKAGES)
            .filter { (it.flags and ApplicationInfo.FLAG_INSTALLED != 0) == installed && if (installed) why(it.packageName) != null else system(it) }
            .sortedBy { name(a, it).lowercase() }
    private fun name(a: A, i: ApplicationInfo) = i.loadLabel(a.packageManager).toString()
    fun count(a: A) = all(a, true).size

    private fun su(cmd: String): Boolean = runCatching {
        val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
        val out = StringBuilder(); val r = thread { out.append(p.inputStream.bufferedReader().readText()) }
        if (!p.waitFor(60, TimeUnit.SECONDS)) { p.destroy(); return false }
        r.join(1000); p.exitValue() == 0 && !out.contains("Failure")
    }.getOrDefault(false)

    private fun ask(a: A, title: String, msg: String, yes: String, ok: () -> Unit) {
        AlertDialog.Builder(a, if (a.th.night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle(title).setMessage(msg).setNegativeButton("Cancel", null).setPositiveButton(yes) { _, _ -> ok() }.show()
    }

    private fun apply(a: A, items: List<ApplicationInfo>, remove: Boolean, done: () -> Unit = {}) {
        Toast.makeText(a, if (remove) "Removing…" else "Restoring…", Toast.LENGTH_SHORT).show()
        thread {
            val failed = items.filterNot { su(if (remove) "pm uninstall --user 0 ${it.packageName}" else "cmd package install-existing --user 0 ${it.packageName}") }
            a.runOnUiThread {
                if (a.isDestroyed) return@runOnUiThread
                if (failed.size == 1 && items.size == 1 && remove && !system(failed[0]))
                    a.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${failed[0].packageName}")))
                else Toast.makeText(a, if (failed.isEmpty()) "Done" else "${failed.size} not changed. Allow Settings in Magisk → Superuser.", Toast.LENGTH_LONG).show()
                if (failed.isEmpty()) done()
                a.stack.lastOrNull()?.render()
            }
        }
    }

    /** Without these the phone has no home screen, no way to delete or restore apps, or no basic system. */
    private val needed = setOf("android", "com.android.systemui", "xyz.pearos.launcher", "xyz.pearos.settings", "com.topjohnwu.magisk")

    /** "Delete App" row of an app's page; null where deleting would break the phone. */
    fun deleteRow(a: A, pkg: String): Row? {
        val i = runCatching { a.packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: return null
        if (pkg in needed) return null
        val n = name(a, i)
        return Row("Delete App", "info", RED, "uninstall remove delete", T.LINK, run = { x ->
            ask(x, "Delete “$n”?", "The app and its data are deleted from this phone." + if (system(i)) " It came with the phone, so you can bring it back, without its data, from Remove Bloatware." else "", "Delete") { apply(x, listOf(i), true) { x.pop() } }
        })
    }

    private fun row(a: A, i: ApplicationInfo, remove: Boolean): Row {
        val n = name(a, i)
        return Row(n, "", 0, i.packageName, T.LINK, { why(i.packageName) }, drawable = { i.loadIcon(it.packageManager) }, run = { x ->
            if (remove) ask(x, "Remove “$n”?", if (system(i)) "Its data is deleted. You can restore the app later from this page." else "Its data is deleted. You can install it again from the Play Store.", "Remove") { apply(x, listOf(i), true) }
            else ask(x, "Restore “$n”?", "The app is installed again without its old data.", "Restore") { apply(x, listOf(i), false) }
        })
    }

    val page = Page("Remove Bloatware") { a ->
        val on = all(a, true); val off = all(a, false)
        listOfNotNull(
            if (on.size > 1) Group(listOf(Row("Remove All Suggested", "layers", RED, "bloatware clean", T.LINK, { on.size.toString() }, run = { x ->
                ask(x, "Remove ${on.size} apps?", on.joinToString("\n") { name(x, it) } + "\n\nTheir data is deleted.", "Remove All") { apply(x, on, true) }
            }))) else null,
            Group(on.map { row(a, it, true) }.ifEmpty { listOf(value("Nothing to remove") { "" }) }, "Suggested", "Phone, Messages, Contacts and system parts are never suggested. Removing system apps needs root."),
            if (off.isNotEmpty()) Group(off.map { row(a, it, false) }, "Removed", "Tap an app to restore it.") else null,
        )
    }
}
