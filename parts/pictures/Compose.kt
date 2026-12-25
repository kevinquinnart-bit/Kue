// v2026.12.25
package coil3.compose

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import coil3.request.ImageRequest
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.withContext
import kue.parts.Pictures

/** How getting a picture went. */
class AsyncImagePainter private constructor() {
    sealed class State {
        object Empty : State()

        class Loading(val painter: Painter? = null) : State()

        class Success(val width: Int, val height: Int) : State()

        class Error(val why: Throwable?) : State()
    }
}

/** A picture that shows once it has been read: from the phone, a file or the web. */
@Composable
fun AsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholder: Painter? = null,
    error: Painter? = null,
    fallback: Painter? = error,
    onLoading: ((AsyncImagePainter.State.Loading) -> Unit)? = null,
    onSuccess: ((AsyncImagePainter.State.Success) -> Unit)? = null,
    onError: ((AsyncImagePainter.State.Error) -> Unit)? = null,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null,
) {
    val asked = model as? ImageRequest
    val of = if (asked != null) asked.data else model
    val said =
        if (contentDescription == null) Modifier
        else Modifier.semantics { this.contentDescription = contentDescription }
    BoxWithConstraints(modifier.then(said).clipToBounds(), Alignment.Center, propagateMinConstraints = true) {
        val side =
            asked?.side?.takeIf { it > 0 }
                ?: maxOf(
                        if (constraints.hasBoundedWidth) constraints.maxWidth else 0,
                        if (constraints.hasBoundedHeight) constraints.maxHeight else 0,
                    )
                    .takeIf { it > 0 }
                    ?.coerceAtMost(2400)
                ?: 800
        var got by remember(of, side) { mutableStateOf<Bitmap?>(of?.let { Pictures.kept(it, side) }) }
        var failed by remember(of, side) { mutableStateOf(false) }
        LaunchedEffect(of, side) {
            if (of == null) return@LaunchedEffect
            if (got == null) {
                onLoading?.invoke(AsyncImagePainter.State.Loading())
                try {
                    got = withContext(Pictures.turn) { Pictures.read(of, side, asked?.heads.orEmpty()) }
                    if (got == null) throw IllegalStateException("not a picture")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    failed = true
                    onError?.invoke(AsyncImagePainter.State.Error(e))
                }
            }
            got?.let { onSuccess?.invoke(AsyncImagePainter.State.Success(it.width, it.height)) }
        }
        val picture = got
        if (picture != null)
            Image(
                remember(picture) { picture.asImageBitmap() },
                null,
                Modifier,
                alignment,
                contentScale,
                alpha,
                colorFilter,
            )
        else {
            val stand = if (of == null) fallback else if (failed) error else placeholder
            if (stand != null) Image(stand, null, Modifier, alignment, contentScale, alpha, colorFilter)
        }
    }
}
