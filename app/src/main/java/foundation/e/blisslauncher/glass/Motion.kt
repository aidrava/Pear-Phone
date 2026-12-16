package foundation.e.blisslauncher.glass

import android.view.View
import android.view.animation.Interpolator
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Apple-style motion. Response/damping follow SwiftUI's spring(response:dampingFraction:). */
class Spring(private val damping: Float) : Interpolator {
    private val omega = 8.5f / damping.coerceAtLeast(0.5f)

    override fun getInterpolation(t: Float): Float {
        if (t >= 1f) return 1f
        val d = omega * sqrt(1 - damping * damping)
        return 1 - exp(-damping * omega * t) * (cos(d * t) + damping * omega / d * sin(d * t))
    }
}

object Motion {
    @JvmField val SMOOTH: Interpolator = Spring(0.9f)
    @JvmField val BOUNCY: Interpolator = Spring(0.62f)

    @JvmStatic
    fun press(v: View) {
        v.animate().scaleX(0.9f).scaleY(0.9f).alpha(0.72f).setDuration(120).start()
    }

    @JvmStatic
    fun release(v: View) {
        v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(480).setInterpolator(BOUNCY).start()
    }
}
