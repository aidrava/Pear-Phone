package xyz.pearos.camera

import android.content.Context
import kotlin.math.cos
import kotlin.math.sin

/** Shader inputs: bright, contrast, sat, vignette, warmth, highlights, shadows, fade, tint, sharp, grain, split tone; and a column-major 3x3 hue matrix. */
class Look(val v: FloatArray, val hue: FloatArray)

/** Live adjustments shared by preview, photo, video and editor; persisted in SharedPreferences. */
object Params {
    class Filter(val name: String, val b: Float = 0f, val c: Float = 1f, val s: Float = 1f, val v: Float = 0f, val w: Float = 0f,
        val hi: Float = 0f, val sh: Float = 0f, val fade: Float = 0f, val tint: Float = 0f, val grain: Float = 0f, val split: Float = 0f)
    val FILTERS = listOf(
        Filter("Original"), Filter("Vivid", s = 1.25f, c = 1.1f), Filter("Vivid Warm", s = 1.25f, c = 1.1f, w = 0.35f),
        Filter("Vivid Cool", s = 1.25f, c = 1.1f, w = -0.35f), Filter("Dramatic", b = -0.04f, c = 1.35f, s = 0.7f, v = 0.3f),
        Filter("Mono", s = 0f), Filter("Silvertone", b = 0.05f, c = 0.9f, s = 0f), Filter("Noir", b = -0.08f, c = 1.5f, s = 0f, v = 0.3f),
        Filter("Golden", s = 1.1f, w = 0.6f, sh = 0.2f, fade = 0.12f), Filter("Cinema", c = 1.12f, s = 0.9f, hi = -0.25f, split = 0.9f),
        Filter("Film", s = 0.92f, w = 0.12f, sh = 0.2f, fade = 0.4f, grain = 0.4f, split = 0.3f), Filter("Faded", c = 0.92f, s = 0.75f, fade = 0.75f), Filter("Rose", w = 0.12f, sh = 0.15f, fade = 0.2f, tint = 0.6f)
    )
    class Adj(val name: String, val group: String, val index: Int, val lo: Int = -100)
    /** In display order; [Adj.index] is the saved slot. */
    val ADJ = listOf(Adj("Brightness", "Light", 0), Adj("Highlights", "Light", 6), Adj("Shadows", "Light", 7), Adj("Contrast", "Light", 1), Adj("Fade", "Light", 8, 0),
        Adj("Saturation", "Colour", 2), Adj("Warmth", "Colour", 5), Adj("Tint", "Colour", 9), Adj("Hue", "Colour", 4),
        Adj("Sharpness", "Detail", 10, 0), Adj("Grain", "Detail", 11, 0), Adj("Vignette", "Detail", 3, 0))
    val adj = IntArray(12)
    var filter = 0
    /** Filter intensity, 0..100. */
    var strength = 100
    var guide = 0; var guideRot = 0; var opacity = 60; var level = true
    var histogram = false; var wb = 0; var uhd = 1
    private lateinit var p: android.content.SharedPreferences

    fun load(c: Context) {
        p = c.getSharedPreferences("pear", 0)
        filter = p.getInt("filter", 0).coerceIn(FILTERS.indices); strength = p.getInt("k", 100); guide = p.getInt("guide", 0); guideRot = p.getInt("rot", 0); opacity = p.getInt("op", 60)
        level = p.getBoolean("level", true); histogram = p.getBoolean("hist", false); uhd = p.getInt("vq", 1)
        for (i in adj.indices) adj[i] = p.getInt("a$i", 0)
    }
    /** While the editor is open: changes are for that picture only. */
    var scratch = false
    fun save() { if (!scratch) store() }
    private fun store() = p.edit().putInt("filter", filter).putInt("k", strength).putInt("guide", guide).putInt("rot", guideRot).putInt("op", opacity)
        .putBoolean("level", level).putBoolean("hist", histogram).putInt("vq", uhd).apply { adj.forEachIndexed { i, v -> putInt("a$i", v) } }.apply()

    val adjusted get() = adj.any { it != 0 }
    val identity get() = (filter == 0 || strength == 0) && !adjusted

    fun look(fi: Int = filter, strength: Int = this.strength, withAdj: Boolean = true): Look {
        val f = FILTERS[fi]; val k = strength / 100f; fun a(i: Int) = if (withAdj) adj[i] / 100f else 0f
        val v = floatArrayOf(f.b * k + a(0) * 0.3f, (1 + (f.c - 1) * k) * (1 + a(1) * 0.5f), (1 + (f.s - 1) * k) * (1 + a(2)), (f.v * k + a(3)).coerceIn(0f, 1f), f.w * k + a(5),
            f.hi * k + a(6), f.sh * k + a(7), (f.fade * k + a(8)).coerceIn(0f, 1f), f.tint * k + a(9), a(10), (f.grain * k + a(11)).coerceIn(0f, 1f), f.split * k)
        // Rotation about the grey axis (1,1,1)/sqrt(3).
        val r = a(4) * 1.05f; val cs = cos(r); val q = 0.57735f * sin(r); val t = 1f / 3f
        val d = cs + (1 - cs) * t; val e = (1 - cs) * t - q; val g = (1 - cs) * t + q
        return Look(v, floatArrayOf(d, g, e, e, d, g, g, e, d))
    }
}
