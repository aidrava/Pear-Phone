package foundation.e.blisslauncher.glass

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.min

/** iOS 18 material: one flat translucent fill over the (already blurred) backdrop. Kept under its old name so callers stay the same. */
class GlassPainter(@Suppress("UNUSED_PARAMETER") density: Float) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()
    private val last = RectF()
    private var lastRadius = -1f

    var tint = 0x33FFFFFF

    /** Pass [backdrop] only when something really is drawn behind; leave it out for a plain fill. */
    fun draw(canvas: Canvas, rect: RectF, radius: Float, backdrop: ((Canvas) -> Unit)? = null) {
        if (rect.isEmpty) return
        val r = min(radius, min(rect.width(), rect.height()) / 2)
        fill.color = tint
        if (backdrop == null) { canvas.drawRoundRect(rect, r, r, fill); return }
        if (rect != last || r != lastRadius) {
            last.set(rect); lastRadius = r
            shape.rewind(); shape.addRoundRect(rect, r, r, Path.Direction.CW)
        }
        val save = canvas.save()
        canvas.clipPath(shape)
        backdrop(canvas)
        canvas.drawRect(rect, fill)
        canvas.restoreToCount(save)
    }
}
