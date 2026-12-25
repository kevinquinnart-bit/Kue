// v2026.12.25
package art.kquinn.kuephone

import android.app.WallpaperManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kue.base.PhotoPicker

/** The picture behind the home screen: a page's own here, as an iPhone's wallpaper is only the person's to change. */
object Wall {
    private var picture by mutableStateOf<ImageBitmap?>(null)

    private fun file(context: Context) = File(context.filesDir, "wall.jpg")

    fun init(context: Context) {
        val app = context.applicationContext
        WallpaperManager.takes = { set(app, it) }
        CoroutineScope(Dispatchers.IO).launch { read(app) }
    }

    private fun read(context: Context) {
        val f = file(context)
        picture =
            if (f.exists()) runCatching { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull() else null
    }

    fun set(context: Context, bytes: ByteArray) {
        file(context).writeBytes(bytes)
        read(context)
    }

    /** Asks for one of the person's own pictures. */
    fun choose(context: Context) =
        PhotoPicker.show(1, ActivityResultContracts.PickVisualMedia.ImageOnly) { chosen ->
            val one = chosen.firstOrNull() ?: return@show
            CoroutineScope(Dispatchers.IO).launch {
                val bytes = runCatching { context.contentResolver.openInputStream(one)?.use { it.readBytes() } }
                bytes.getOrNull()?.let { set(context, it) } ?: Ui.say("That picture couldn't be read")
            }
        }

    @Composable
    fun Behind() {
        Box(Modifier.fillMaxSize().background(K.Page)) {
            picture?.let {
                Image(
                    it,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}
