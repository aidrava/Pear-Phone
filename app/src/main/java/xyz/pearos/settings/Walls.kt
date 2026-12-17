package xyz.pearos.settings

import android.app.AlertDialog
import android.app.WallpaperManager
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.Toast
import kotlin.concurrent.thread

/** Built-in pictures: assets/wallpapers (private, never published), drawn as a grid on the Wallpaper page. */
object Walls {
    fun names(a: A): List<String> = a.assets.list("wallpapers").orEmpty().sorted()

    fun grid(a: A): View = GridLayout(a).apply {
        columnCount = 3
        setPadding(a.dp(10), a.dp(8), a.dp(10), 0)
        val w = (a.resources.displayMetrics.widthPixels - a.dp(20)) / 3 - a.dp(12)
        names(a).forEach { n ->
            val v = ImageView(a).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
                background = GradientDrawable().apply { cornerRadius = a.dp(12).toFloat(); setColor(0x33888888) }
                setOnClickListener { ask(a, n) }
            }
            addView(v, GridLayout.LayoutParams().apply { width = w; height = w * 2; setMargins(a.dp(6), a.dp(6), a.dp(6), a.dp(6)) })
        }
        thread {
            names(a).forEachIndexed { i, n ->
                val b = a.assets.open("wallpapers/$n").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 }) }
                a.runOnUiThread { (getChildAt(i) as ImageView).setImageDrawable(BitmapDrawable(a.resources, b)) }
            }
        }
    }

    private fun ask(a: A, n: String) {
        val both = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
        AlertDialog.Builder(a, if (a.th.night) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle("Set as wallpaper").setItems(arrayOf("Both Screens", "Home Screen", "Lock Screen")) { _, k ->
                set(a, n, listOf(both, WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_LOCK)[k])
            }.show()
    }

    fun set(a: A, n: String, which: Int) {
        thread {
            val ok = runCatching { a.assets.open("wallpapers/$n").use { WallpaperManager.getInstance(a).setStream(it, null, true, which) } }.isSuccess
            a.runOnUiThread { Toast.makeText(a, if (ok) "Wallpaper set" else "The wallpaper could not be set", Toast.LENGTH_SHORT).show() }
        }
    }
}
