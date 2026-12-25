// v2026.12.25
package kue.base

import androidx.compose.ui.graphics.vector.ImageVector
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import platform.Foundation.NSBundle

/** The app's own drawings, letters and words, by the numbers its code calls them by. */
object Res {
    val vectors = HashMap<Int, () -> ImageVector>()
    val fonts = HashMap<Int, String>()
    val strings = HashMap<Int, String>()
    val raws = HashMap<Int, String>()
    val pictures = HashMap<Int, String>()
    private val made = HashMap<Int, ImageVector>()

    internal fun inside(path: String) = File((NSBundle.mainBundle.resourcePath ?: "") + "/" + path)

    fun vector(id: Int): ImageVector? = made[id] ?: vectors[id]?.invoke()?.also { made[id] = it }

    fun font(id: Int): ByteArray = inside("fonts/" + fonts.getValue(id)).readBytes()

    fun string(id: Int): String = strings[id] ?: ""

    fun raw(id: Int): InputStream = FileInputStream(inside("raw/" + raws.getValue(id)))

    fun picture(id: Int): ByteArray = inside("pictures/" + pictures.getValue(id)).readBytes()
}
