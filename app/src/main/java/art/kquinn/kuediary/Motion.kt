// v2026.12.27
package art.kquinn.kuediary

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics

/** KueDiary's own movements: the lace and the cover, a page turning, and the sun breathing. */
object Motion {
    /** The lace untied and the cover turned, from shut to open. */
    const val OPEN = 1_700

    /** A page turning to the next day, or back. */
    const val TURN = 520

    /** The first part of [OPEN] is the lace; the cover turns in the rest. */
    const val LACE = 0.5f

    /** Past upright, and out of sight at the left. */
    const val OVER = 104f

    /** How far off a turning leaf is seen from, in its own widths. */
    private const val SEEN_FROM = 2.8f

    /** A breath in, then a longer one out. */
    private const val IN = 4_000
    private const val OUT = 6_000

    val lift = CubicBezierEasing(0.45f, 0.05f, 0.3f, 1f)

    fun opening(from: Float) = tween<Float>((OPEN * (1f - from)).toInt().coerceAtLeast(KueMotion.CLOSE), easing = lift)

    /** The breath, 0 empty to 1 full, for as long as it is on the screen. */
    @Composable
    fun breath(): State<Float> =
        rememberInfiniteTransition(label = "breath")
            .animateFloat(
                0f,
                0f,
                InfiniteRepeatableSpec(
                    keyframes {
                        durationMillis = IN + OUT
                        0f at 0 using FastOutSlowInEasing
                        1f at IN using FastOutSlowInEasing
                        0f at IN + OUT
                    },
                    RepeatMode.Restart,
                ),
                label = "breath",
            )

    /** What a leaf hinged at its left edge does [turned] degrees over. */
    fun Modifier.leaf(turned: () -> Float): Modifier = graphicsLayer {
        transformOrigin = TransformOrigin(0f, 0.5f)
        rotationY = -turned()
        // Seen from well back, however many dots the screen has: this is in 72 dots.
        cameraDistance = size.width * SEEN_FROM / 72f
    }

    /**
     * A book's page: going on to a later one, this one lifts and turns over to the left; going back, the earlier one
     * comes back down on top.
     */
    @Composable
    fun <T : Comparable<T>> Turn(
        page: T,
        colour: Color,
        modifier: Modifier = Modifier,
        content: @Composable (T) -> Unit,
    ) {
        var under by remember { mutableStateOf(page) }
        var over by remember { mutableStateOf<T?>(null) }
        val turned = remember { Animatable(0f) }
        LaunchedEffect(page) {
            if (page == under) return@LaunchedEffect
            val on = page > under
            try {
                if (on) {
                    over = under
                    under = page
                    turned.snapTo(0f)
                    turned.animateTo(OVER, tween(TURN, easing = lift))
                } else {
                    turned.snapTo(OVER)
                    over = page
                    turned.animateTo(0f, tween(TURN, easing = KueMotion.glide))
                }
            } finally {
                under = page
                over = null
            }
        }
        Box(modifier.fillMaxSize()) {
            key(under) { content(under) }
            over?.let { top ->
                key(top) {
                    Box(
                        Modifier.fillMaxSize()
                            .clearAndSetSemantics {}
                            .leaf { turned.value }
                            .background(colour)
                            .drawWithContent {
                                drawContent()
                                val t = (turned.value / OVER).coerceIn(0f, 1f)
                                drawRect(
                                    Brush.horizontalGradient(
                                        listOf(Color.Black.copy(alpha = 0.05f * t), Color.Black.copy(alpha = 0.32f * t))
                                    )
                                )
                            }
                    ) {
                        content(top)
                    }
                }
            }
        }
    }
}
