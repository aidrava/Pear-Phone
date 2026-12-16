package xyz.pearos.camera

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.*

class Entry(val name: String, val lo: Int, val hi: Int, val def: Int, val get: () -> Int, val set: (Int) -> Unit)

/** Filter chips + parameter chips + slider + reset; shared by the camera and the editor. */
class AdjustPanel(c: Context, entries: List<Entry>, actions: List<Pair<String, () -> Unit>> = emptyList(), private val onChange: () -> Unit) : LinearLayout(c) {
    private val d = c.resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private var sel = 0
    private val seek = SeekBar(c)

    private fun txt(s: String, col: Int = Color.WHITE) = TextView(context).apply {
        text = s; setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); setTextColor(col); typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); gravity = Gravity.CENTER; setPadding(dp(12), dp(6), dp(12), dp(6))
    }

    private fun chips(items: List<String>, cur: Int, onSel: (Int) -> Unit): HorizontalScrollView {
        val row = LinearLayout(context); val tvs = ArrayList<TextView>()
        items.forEachIndexed { i, s -> tvs.add(txt(s, if (i == cur) YEL else Color.WHITE).also { t -> t.setOnClickListener { onSel(i); tvs.forEachIndexed { j, x -> x.setTextColor(if (j == i) YEL else Color.WHITE) } }; row.addView(t) }) }
        return HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    init {
        orientation = VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8))
        background = GradientDrawable().apply { setColor(0xE61C1C1E.toInt()); cornerRadius = dp(20).toFloat() }
        if (actions.isNotEmpty()) addView(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false
            addView(LinearLayout(c).also { r -> actions.forEach { (n, f) -> r.addView(txt(n, 0xFF0A84FF.toInt()).also { it.setOnClickListener { f() } }) } }) })
        addView(chips(Params.FILTERS.map { it.name }, Params.filter) { Params.filter = it; Params.save(); onChange() })
        addView(chips(entries.map { it.name }, 0) { sel = it; sync(entries) })
        val reset = txt("Reset", 0xFF0A84FF.toInt())
        addView(LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; addView(seek, LayoutParams(0, -2, 1f)); addView(reset) })
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) { if (u) { entries[sel].set(p + entries[sel].lo); Params.save(); onChange() } }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        reset.setOnClickListener { entries[sel].set(entries[sel].def); sync(entries); Params.save(); onChange() }
        sync(entries)
    }

    private fun sync(e: List<Entry>) { seek.max = e[sel].hi - e[sel].lo; seek.progress = e[sel].get() - e[sel].lo }

    companion object {
        const val YEL = 0xFFFFD60A.toInt()
        fun params(withOpacity: Boolean): List<Entry> = Params.NAMES.take(6).mapIndexed { i, n -> Entry(n, if (i == 3) 0 else -100, 100, 0, { Params.adj[i] }, { Params.adj[i] = it }) } +
            (if (withOpacity) listOf(Entry("Guide opacity", 10, 100, 60, { Params.opacity }, { Params.opacity = it })) else emptyList())
    }
}
