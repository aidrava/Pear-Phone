package xyz.pearos.camera

import android.content.Context
import kotlin.math.cos
import kotlin.math.sin

/** Live adjustments shared by the preview and capture shaders; persisted in SharedPreferences. */
object Params {
    class Filter(val name: String, val b: Float = 0f, val c: Float = 1f, val s: Float = 1f, val v: Float = 0f, val w: Float = 0f)
    val FILTERS = listOf(
        Filter("None"), Filter("Vivid", s = 1.25f, c = 1.1f), Filter("Vivid Warm", s = 1.25f, c = 1.1f, w = 0.35f),
        Filter("Vivid Cool", s = 1.25f, c = 1.1f, w = -0.35f), Filter("Dramatic", b = -0.04f, c = 1.35f, s = 0.7f, v = 0.3f),
        Filter("Mono", s = 0f), Filter("Silvertone", b = 0.05f, c = 0.9f, s = 0f), Filter("Noir", b = -0.08f, c = 1.5f, s = 0f, v = 0.3f)
    )
    val NAMES = listOf("Brightness", "Contrast", "Saturation", "Vignette", "Hue", "Warmth", "Guide opacity")
    // Brightness, Contrast, Saturation, Vignette, Hue, Warmth in -100..100 (Vignette 0..100); guide opacity 10..100.
    val adj = IntArray(6)
    var filter = 0
    var guide = 0
    var guideRot = 0
    var opacity = 60
    private lateinit var p: android.content.SharedPreferences

    fun load(c: Context) {
        p = c.getSharedPreferences("pear", 0)
        filter = p.getInt("filter", 0); guide = p.getInt("guide", 0); guideRot = p.getInt("rot", 0); opacity = p.getInt("op", 60)
        for (i in adj.indices) adj[i] = p.getInt("a$i", 0)
    }

    fun save() = p.edit().putInt("filter", filter).putInt("guide", guide).putInt("rot", guideRot).putInt("op", opacity)
        .apply { adj.forEachIndexed { i, v -> putInt("a$i", v) } }.apply()

    val identity get() = filter == 0 && adj.all { it == 0 }

    /** [bright, contrast, sat, vignette, warmth] and a column-major 3x3 hue matrix. */
    fun shader(u: FloatArray, hue: FloatArray) {
        val f = FILTERS[filter]
        u[0] = f.b + adj[0] / 100f * 0.3f
        u[1] = f.c * (1 + adj[1] / 100f * 0.5f)
        u[2] = f.s * (1 + adj[2] / 100f)
        u[3] = (f.v + adj[3] / 100f).coerceIn(0f, 1f)
        u[4] = f.w + adj[5] / 100f
        val a = adj[4] / 100f * 1.05f
        val cs = cos(a); val sn = sin(a)
        // Rotation about the grey axis (1,1,1)/sqrt(3).
        val k = 1f / 3f; val q = 0.57735f * sn
        val d = cs + (1 - cs) * k; val e = (1 - cs) * k - q; val g = (1 - cs) * k + q
        hue[0] = d; hue[1] = g; hue[2] = e; hue[3] = e; hue[4] = d; hue[5] = g; hue[6] = g; hue[7] = e; hue[8] = d
    }
}
