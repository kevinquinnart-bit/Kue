// v2026.12.30
package androidx.compose.ui.res

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import java.util.Locale
import kue.base.Res
import org.jetbrains.skia.Image

@Composable
fun painterResource(id: Int): Painter {
    val drawn = Res.vector(id)
    if (drawn != null) return rememberVectorPainter(drawn)
    return remember(id) { if (id in Res.pictures) BitmapPainter(picture(id)) else ColorPainter(Color.Transparent) }
}

@Composable fun ImageBitmap.Companion.imageResource(id: Int): ImageBitmap = remember(id) { picture(id) }

private fun picture(id: Int): ImageBitmap = Image.makeFromEncoded(Res.picture(id)).toComposeImageBitmap()

@Composable fun stringResource(id: Int): String = Res.string(id)

@Composable
fun stringResource(id: Int, vararg args: Any): String = kue.base.formatText(Locale.getDefault(), Res.string(id), args)

fun ImageVector.Companion.vectorResource(id: Int): ImageVector = Res.vector(id)!!
