// v2026.12.30
package art.kquinn.kuebooks

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.delay

object ReaderUi {
    /** The thin cyan line of how far through, the same as KueSounds. */
    @Composable
    fun Progress(frac: Float, modifier: Modifier = Modifier) {
        Box(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(K.Raised)) {
            Box(
                Modifier.fillMaxHeight()
                    .fillMaxWidth(frac.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(2.dp))
                    .background(K.KueBlue)
            )
        }
    }

    @Composable
    internal fun Message(text: String, back: () -> Unit) {
        Column(Modifier.fillMaxSize()) {
            Title("", back, form = true)
            Words(text, 15, K.Soft, modifier = Modifier.padding(16.dp))
        }
    }

    @Composable
    fun Reader(id: String, back: () -> Unit) {
        val b = Shelf.get(id)
        if (b == null) {
            Message("This book is no longer in KueBooks.", back)
            return
        }
        var file by remember(id) { mutableStateOf<File?>(null) }
        var failed by remember(id) { mutableStateOf(false) }
        // The page has come to rest: the shelf under it is put in its new order, and the words drawn, only then.
        val page = KueMotion.LocalPage.current
        var here by remember(id) { mutableStateOf(page == null) }
        LaunchedEffect(id) {
            page?.arrived()
            here = true
        }
        LaunchedEffect(id) {
            file = Shelf.fileOf(b)
            if (file == null) failed = true
            else {
                page?.arrived()
                Shelf.keep(b.id, Shelf.place(b.id).copy(at = System.currentTimeMillis(), done = false))
            }
        }
        val f = file
        when {
            failed ->
                Message(
                    if (b.account.isNotEmpty())
                        "This book couldn't be opened. It needs the internet the first time it is read from your Drive."
                    else "This book couldn't be opened. It may have been moved or deleted.",
                    back,
                )
            f == null ->
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = K.KueBlue)
                    Spacer(Modifier.height(12.dp))
                    Words(
                        if (b.account.isNotEmpty()) "Getting " + b.title + " from your Drive" else "Opening " + b.title,
                        15,
                        K.Soft,
                        modifier = Modifier.padding(horizontal = 24.dp),
                        centre = true,
                    )
                }
            b.kind == "pdf" || b.kind == "cbz" -> PictureReader.Show(b, f, back)
            else -> TextReader.Show(b, f, here, back)
        }
    }

    /**
     * What makes reading easy whatever the book: the screen as bright as was chosen, and kept on until [since], when
     * the page was last turned, is long ago; and the volume buttons turning pages.
     */
    @Composable
    internal fun Comforts(since: Long, onTurn: (Int) -> Unit) {
        val look = ReadLook.now
        val view = LocalView.current
        val window = (LocalContext.current as? Activity)?.window
        DisposableEffect(window, look.light) {
            window?.let { it.attributes = it.attributes.apply { screenBrightness = look.light.coerceAtLeast(-1f) } }
            onDispose { window?.let { it.attributes = it.attributes.apply { screenBrightness = -1f } } }
        }
        LaunchedEffect(since, look.awake) {
            view.keepScreenOn = look.awake
            delay(AWAKE)
            view.keepScreenOn = false
        }
        DisposableEffect(view) { onDispose { view.keepScreenOn = false } }
        val turn by rememberUpdatedState(onTurn)
        DisposableEffect(look.volume) {
            if (look.volume)
                Ui.onVolume = { by ->
                    // While a book is read aloud they are for how loud it is.
                    (!Voice.speaking || Voice.paused).also { if (it) turn(by) }
                }
            onDispose { Ui.onVolume = null }
        }
    }

    private const val AWAKE = 10 * 60_000L
}
