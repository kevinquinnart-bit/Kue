// v2026.12.30
package art.kquinn.kuebooks

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A picture out of a book, as large as the screen lets it be; two fingers or two taps bring it nearer. */
@Composable
internal fun BoxScope.PicturePanel(at: File, onClose: () -> Unit) {
    val picture by produceState<Bitmap?>(null, at) { value = withContext(Dispatchers.IO) { read(at) } }
    var zoom by remember(at) { mutableFloatStateOf(1f) }
    var moved by remember(at) { mutableStateOf(Offset.Zero) }
    var room by remember { mutableStateOf(IntSize.Zero) }
    fun hold(z: Float, to: Offset) {
        zoom = z.coerceIn(1f, NEAREST)
        val (x, y) = room.width * (zoom - 1) / 2 to room.height * (zoom - 1) / 2
        moved = Offset(to.x.coerceIn(-x, x), to.y.coerceIn(-y, y))
    }
    android.util.Log.i("KueTry", "panel composed")
    BackHandler { android.util.Log.i("KueTry", "panel back"); onClose() }
    Box(
        Modifier.fillMaxSize()
            .background(K.Page)
            .clipToBounds()
            .onSizeChanged { room = it }
            .pointerInput(at) {
                detectTransformGestures { centre, pan, by, _ ->
                    val from = centre - Offset(room.width / 2f, room.height / 2f)
                    val z = (zoom * by).coerceIn(1f, NEAREST)
                    hold(z, from - (from - moved) * (z / zoom) + pan)
                }
            }
            .pointerInput(at) {
                detectTapGestures(
                    onTap = { if (zoom == 1f) onClose() },
                    onDoubleTap = { p ->
                        val from = p - Offset(room.width / 2f, room.height / 2f)
                        if (zoom > 1f) hold(1f, Offset.Zero) else hold(TWICE, from * (1 - TWICE))
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        picture?.let {
            Image(
                it.asImageBitmap(),
                contentDescription = "Picture",
                contentScale = ContentScale.Fit,
                modifier =
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoom
                        scaleY = zoom
                        translationX = moved.x
                        translationY = moved.y
                    },
            )
        }
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            ReaderParts.Sign(KueSettings.Icons.CROSS, "Close", size = 44.dp, onClick = onClose)
        }
    }
}

private const val NEAREST = 6f
private const val TWICE = 2.5f

/** The picture, at most as many dots as can be drawn at once. */
private fun read(file: File): Bitmap? {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, size)
    var part = 1
    while (maxOf(size.outWidth, size.outHeight) / part > 4_000) part *= 2
    return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = part })
}
