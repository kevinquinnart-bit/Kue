// v2026.12.29.2
package art.kquinn.kuebooks

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize

/**
 * KueBooks' own movement: a book comes off the shelf towards you as its cover opens round the spine, with its page
 * under it, and shuts again as it goes back to its place.
 */
object Motion {
    /** From the shelf to open in front of you. */
    private const val OPEN = 900

    /** Shut, and back on the shelf. */
    private const val SHUT = 580

    /** This much of the way it is shut, and comes near with its cover in full view; only then does it open. */
    private const val NEAR = 0.52f

    /** How wide it is by then, on the page, and how tall for its width. */
    private const val HELD_WIDE = 0.76f
    private const val HELD_TALL = 1.45f

    /** Past upright, and out of sight at the left. */
    private const val OVER = 122f

    /** How far off the cover is seen from, in its own widths. */
    private const val SEEN_FROM = 2.8f

    /** A page from flat on the right to gone at the left. */
    const val TURN = 920

    /** A page that turns with no finger on it: it lifts, goes over and is laid down. */
    val turning = CubicBezierEasing(0.42f, 0f, 0.4f, 1f)

    /** A page let go of on its way: it keeps the pace it has, and is laid down gently. */
    val letGo = CubicBezierEasing(0.3f, 0.3f, 0.42f, 1f)

    /** Where each cover on the shelf is now, by its place there. */
    private val spots = HashMap<String, Rect>()

    /** The place whose book is out, empty meanwhile. */
    private var out by mutableStateOf("")

    /** The place that was tapped. */
    private var tapped = ""

    /** The book that is read now, and its row in the list. */
    fun carry(id: String) = "carry:$id"

    fun row(id: String) = "row:$id"

    /** A cover on the shelf at [place], which its book opens from and goes back to. */
    @Composable
    fun Modifier.standing(place: String): Modifier {
        DisposableEffect(place) { onDispose { spots.remove(place) } }
        return onGloballyPositioned { spots[place] = Rect(it.positionInRoot(), it.size.toSize()) }
            .graphicsLayer { alpha = if (out == place) 0f else 1f }
    }

    fun tap(place: String) {
        tapped = place
    }

    /** Where [id] stands: the cover tapped, else at the top of the page, else in the list. */
    private fun place(id: String): String? =
        listOf(tapped, carry(id), row(id)).firstOrNull { it.endsWith(":$id") && it in spots }

    /** How the book [id] opens, when it is on the shelf that shows; null when it isn't, and its page rises. */
    fun opening(id: String): KueMotion.Entrance? {
        if (place(id) == null) return null
        return KueMotion.Entrance(OPEN, SHUT, LinearEasing) { at, page -> Opening(id, at, page) }
    }

    @Composable
    private fun Opening(id: String, at: () -> Float, page: @Composable (Modifier) -> Unit) {
        var frame by remember { mutableStateOf(Rect.Zero) }
        val moving by remember { derivedStateOf { at() < 1f } }
        LaunchedEffect(Unit) {
            snapshotFlow { moving }
                .collect { going ->
                    // The shelf has been laid out by the frame after it is uncovered.
                    if (going) withFrameNanos {} else tapped = ""
                    out = if (going) place(id).orEmpty() else ""
                }
        }
        DisposableEffect(Unit) { onDispose { out = "" } }
        val edge = KueSettings.hairline(K.look)
        // From its place on the shelf to held in front of you, and on to all of the page, in the page's own measure.
        fun now(t: Float): Rect? {
            val from = place(id)?.let { spots[it] }?.translate(-frame.left, -frame.top) ?: return null
            val wide = frame.width * HELD_WIDE
            val held = Rect(frame.size.center - Offset(wide, wide * HELD_TALL) / 2f, Size(wide, wide * HELD_TALL))
            return if (t < NEAR) lerp(from, held, eased(t / NEAR))
            else lerp(held, Rect(Offset.Zero, frame.size), opened(t))
        }
        Box(Modifier.fillMaxSize().onGloballyPositioned { frame = Rect(it.positionInRoot(), it.size.toSize()) }) {
            page(
                Modifier.graphicsLayer {
                        val t = at()
                        if (t >= 1f) return@graphicsLayer
                        val r = now(t)
                        if (r == null || size.isEmpty()) {
                            // Not on the part of the shelf that shows: it drops away as every page does.
                            translationY = (1f - t) * size.height
                            return@graphicsLayer
                        }
                        // Behind the cover until it opens, and not to be seen round its corners.
                        alpha = if (t < NEAR) 0f else 1f
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = r.width / size.width
                        scaleY = r.height / size.height
                        translationX = r.left
                        translationY = r.top
                    }
                    // The page's edge, or a night page would be lost against the shelf.
                    .drawWithContent {
                        drawContent()
                        if (at() < 1f) drawRect(edge, style = Stroke(2.dp.toPx()))
                    }
            )
            val book = Shelf.get(id)
            if (moving && book != null)
                Box(
                    Modifier.graphicsLayer {
                            val t = at()
                            val r = now(t)
                            if (r == null || size.isEmpty()) {
                                alpha = 0f
                                return@graphicsLayer
                            }
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = r.width / size.width
                            scaleY = r.height / size.height
                            translationX = r.left
                            translationY = r.center.y - size.height / 2f
                            rotationY = -OVER * opened(t)
                            // Measured in 72 dots, whatever the screen's own.
                            cameraDistance = r.width * SEEN_FROM / 72f
                        }
                        .drawWithContent {
                            val turned = OVER * opened(at())
                            // Past upright it is the inside of the cover that shows.
                            if (turned < UPRIGHT) drawContent() else drawRect(K.Raised)
                            drawRect(Color.Black.copy(alpha = SHADE * (turned / OVER).coerceIn(0f, 1f)))
                        }
                ) {
                    Cover(book, 66.dp, large = true)
                }
        }
    }

    /** How far open it is, 0 to 1, at [t] of the way. */
    private fun opened(t: Float) = eased((t - NEAR) / (1 - NEAR))

    /** Starts and ends at rest. */
    private fun eased(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    private const val UPRIGHT = 90f

    /** How dark the cover gets as it turns away from the light. */
    private const val SHADE = 0.45f
}
