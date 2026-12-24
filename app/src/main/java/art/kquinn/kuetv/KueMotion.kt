// v2026.12.24
package art.kquinn.kuetv

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer

/**
 * How things move in KueTV: each kind of movement has its one timing. They are the Motion & effects library's (v7),
 * named here by its numbers. Few and short, as a TV stick is slow and the remote must never wait for one. With the
 * device's animations off, everything still changes, without the movement.
 */
internal object KueMotion {
    /** A little past and back: a switch's knob (30). */
    val settle = CubicBezierEasing(0.34f, 1.3f, 0.5f, 1f)

    /** A spring: a tile or poster lifting (94). */
    val spring = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

    /** A tile or poster lifting as the remote comes onto it, and settling as it leaves (94). */
    const val LIFT = 320
    /** A switch's knob across (30). */
    const val SWITCH = 400
    /** An arrow turning as what is under it opens (25). */
    const val FOLD = 220
    /** A page fading in as it opens (3). */
    const val SWAP = 180
    /** One picture in the banner fading into the next (162). */
    const val BLEND = 400
    /** The ring that grows out from the yellow Update and fades, again and again (38). */
    const val RING = 1600

    /** How much bigger a tile or poster is while the remote is on it. */
    private const val LIFTED = 1.04f

    /** Lifts what the remote is on ([on]) a little towards the viewer. */
    @Composable
    fun Modifier.lifts(on: Boolean): Modifier {
        val size by animateFloatAsState(if (on) LIFTED else 1f, tween(LIFT, easing = spring), label = "lift")
        return graphicsLayer {
            scaleX = size
            scaleY = size
        }
    }

    /**
     * A page fades in as it is opened, each [page] afresh. Only the new one is drawn, so it costs a slow TV next to
     * nothing.
     */
    @Composable
    fun Modifier.fadesIn(page: Any): Modifier {
        val seen = remember(page) { Animatable(0f) }
        LaunchedEffect(page) { seen.animateTo(1f, tween(SWAP)) }
        return graphicsLayer {
            alpha = seen.value
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
    }
}
