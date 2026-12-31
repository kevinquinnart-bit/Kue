// v2026.12.31
package art.kquinn.kuephone

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State

/** The moves that are KuePhone's own; the ones every Kue app shares are in KueMotion. */
internal object Motion {
    /** One slow breath in, before an app opens. */
    private const val BREATH = 4_600

    @Composable
    fun breath(big: Boolean): State<Float> =
        animateFloatAsState(if (big) 1f else 0.5f, tween(if (Phone.reduceMotion) 0 else BREATH, easing = LinearEasing), label = "breath")
}
