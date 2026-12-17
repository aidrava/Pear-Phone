package xyz.pearos.settings

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread

/** App icons, names, icon shape and Control Centre buttons. Everything is stored by the launcher (core/Style). */
object Look {
    private val uri = Uri.parse("content://xyz.pearos.launcher.hidden")
    private val shapes = listOf("Squircle", "Circle", "Square")

    fun call(a: A, method: String, arg: String? = null, x: Bundle? = null): Bundle? =
        runCatching { a.contentResolver.call(uri, method, arg, x) }.getOrNull()
    fun change(a: A, method: String, arg: String?, x: Bundle? = null) {
        if (call(a, method, arg, x) == null) Toast.makeText(a, "That didn't work. Is Pear Launcher up to date?", Toast.LENGTH_SHORT).show()
        a.stack.lastOrNull()?.render()
    }
    fun theme(a: A) = if (a.th.night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert

    val icons = Page("App Icons") { a ->
        val s = call(a, "style")
        val shape = choice("Shape", "apps", PURPLE, "icon circle squircle square round", shapes, get = { call(it, "style")?.getInt("shape") ?: 0 }) { x, i -> change(x, "shape", "$i") }
        val radius = slider("Corner Radius", "", 0, "icon roundness corners", get = { call(it, "style")?.getFloat("radius") ?: .25f }) { x, v -> call(x, "radius", "$v") }
        listOf(
            Group(if (s?.getInt("shape") == 2) listOf(shape, radius) else listOf(shape), "Icon shape",
                "Square has its own corner radius. The home screen redraws a moment after each change."),
            Group(apps(a).map { (p, ri) ->
                Row(ri.loadLabel(a.packageManager).toString(), "", 0, "rename icon $p", T.LINK, run = { x -> x.push("icon", p) }, drawable = { ri.loadIcon(it.packageManager) })
            }, "Icon and name", "Changes only what the home screen shows. The app itself stays the same."),
        )
    }

    fun app(a0: A, p: String) = Page(label(a0, p)) { a ->
        val l = call(a, "look", p)
        @Suppress("DEPRECATION") val now = l?.getParcelable<Bitmap>("icon")
        val name = l?.getString("name")
        val edit = listOfNotNull(
            Row("Name", "", 0, "", T.LINK, { name ?: label(a, p) }, run = { x -> rename(x, p, name ?: label(x, p)) }, drawable = now?.let { b -> { x: A -> BitmapDrawable(x.resources, b) } }),
            act("Choose from Icon Sets") { x -> x.push("iconsets", p) },
            act("App's Own Icon") { x -> Sets.own(x, p) },
            Row("Icon from Photos", "", 0, "", T.PICK, { "" }, { x, v -> photo(x, p, v as? Uri) }, go = listOf(Intent.ACTION_GET_CONTENT.let { act -> { _: A -> Intent(act).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE) } })),
            act("Use Another App's Icon") { x -> x.push("iconfrom", p) },
        )
        val back = listOfNotNull(
            if (l?.getBoolean("custom") == true) act("Original Icon") { x -> change(x, "icon", p) } else null,
            if (name != null) act("Original Name") { x -> change(x, "name", p) } else null,
        )
        listOf(Group(edit), Group(back, "Reset"))
    }

    fun from(p: String) = Page("Choose Icon") { a ->
        listOf(Group(apps(a).map { (q, ri) ->
            Row(ri.loadLabel(a.packageManager).toString(), "", 0, "", T.LINK, run = { x -> x.pop(); change(x, "icon", p, Bundle().apply { putString("from", q) }) },
                drawable = { ri.loadIcon(it.packageManager) })
        }))
    }

    /** Home screen apps by key: the package, or the activity's class when a package holds several apps. */
    fun apps(a: A): List<Pair<String, ResolveInfo>> = a.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .groupBy { it.activityInfo.packageName }.flatMap { (p, l) -> l.map { (if (l.size == 1) p else it.activityInfo.name) to it } }
        .sortedBy { it.second.loadLabel(a.packageManager).toString().lowercase() }

    private fun label(a: A, p: String) = apps(a).find { it.first == p }?.second?.loadLabel(a.packageManager)?.toString() ?: p

    private fun rename(a: A, p: String, old: String) {
        val f = EditText(a).apply { setText(old); setSingleLine(); selectAll() }
        val box = FrameLayout(a).apply { setPadding(a.dp(20), a.dp(8), a.dp(20), 0); addView(f) }
        AlertDialog.Builder(a, theme(a)).setTitle("Name on the home screen").setView(box).setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ -> change(a, "name", p, Bundle().apply { putString("name", f.text.toString()) }) }.show()
        f.requestFocus()
    }

    /** Centre square of the photo, small enough to hand to the launcher. */
    private fun photo(a: A, p: String, u: Uri?) {
        if (u == null) return
        thread {
            val png = runCatching {
                val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(a.contentResolver, u)) { d, info, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val k = 256f / minOf(info.size.width, info.size.height)
                    d.setTargetSize(Math.ceil((info.size.width * k).toDouble()).toInt(), Math.ceil((info.size.height * k).toDouble()).toInt())
                }
                val n = minOf(b.width, b.height)
                ByteArrayOutputStream().also { Bitmap.createBitmap(b, (b.width - n) / 2, (b.height - n) / 2, n, n).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            }.getOrNull()
            a.runOnUiThread {
                if (a.isDestroyed) return@runOnUiThread
                if (png == null) Toast.makeText(a, "This picture can't be opened", Toast.LENGTH_SHORT).show()
                else change(a, "icon", p, Bundle().apply { putByteArray("png", png) })
            }
        }
    }

    fun controls(access: Row) = Page("Control Centre") { a ->
        val s = call(a, "style")
        val names = s?.getBundle("names") ?: Bundle()
        val on = s?.getStringArrayList("tiles").orEmpty().filter { names.containsKey(it) }
        fun save(x: A, l: List<String>) = change(x, "tiles", l.joinToString(","))
        val used = on.mapIndexed { i, id ->
            act(names.getString(id)!!, v = { "${i + 1}" }) { x ->
                fun move(to: Int) = save(x, on.toMutableList().apply { remove(id); add(to.coerceIn(0, size), id) })
                AlertDialog.Builder(x, theme(x)).setTitle(names.getString(id)).setItems(arrayOf("Move Up", "Move Down", "Move to Top", "Remove")) { _, k ->
                    when (k) { 0 -> move(i - 1); 1 -> move(i + 1); 2 -> move(0); else -> save(x, on - id) }
                }.show()
            }
        }
        val more = names.keySet().filter { it !in on }.sortedBy { names.getString(it) }.map { id -> act(names.getString(id)!!, v = { "Add" }) { x -> save(x, on + id) } }
        listOf(Group(listOf(access)),
            Group(used, "Included controls", "Tap a control to move or remove it. The first four sit beside the sliders. Hold a button in the Control Centre to open its settings."),
            Group(more, "More controls"))
    }
}
