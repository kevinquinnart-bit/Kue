// v2026.12.31.4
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File
import kotlinx.coroutines.delay

object ReaderUi {
    /** How many days it was since the open book was last read; 0 for one just begun. */
    internal var away = 0
        private set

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
                val before = Shelf.place(b.id).at
                away = if (before == 0L) 0 else ((System.currentTimeMillis() - before) / 86_400_000L).toInt()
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
            Rules.isPictures(b.kind) -> PictureReader.Show(b, f, back)
            else -> TextReader.Show(b, f, here, back)
        }
    }

    /**
     * What makes reading easy whatever the book: the screen as bright as was chosen, and kept on until [since], when
     * the page was last turned, is long ago; the volume buttons turning pages, and the keys of a keyboard when nothing
     * is [open] over the page; and the phone's own bar of time and signs out of the way while the book's are ([bars]).
     */
    @Composable
    internal fun Comforts(since: Long, open: Boolean, bars: Boolean, paper: Color, onTurn: (Int) -> Unit) {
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
            Ui.onVolume = if (look.volume) ({ turn(it) }) else null
            onDispose { Ui.onVolume = null }
        }
        DisposableEffect(open) {
            Ui.onKeys = if (open) null else ({ turn(it) })
            onDispose { Ui.onKeys = null }
        }
        val whole = look.whole && !bars && !open
        DisposableEffect(paper, bars) {
            Ui.behind = if (bars) null else paper
            onDispose { Ui.behind = null }
        }
        DisposableEffect(window, whole) {
            val at = window?.let { WindowCompat.getInsetsController(it, view) }
            at?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (whole) at?.hide(WindowInsetsCompat.Type.statusBars())
            onDispose { if (whole) at?.show(WindowInsetsCompat.Type.statusBars()) }
        }
    }

    private const val AWAKE = 10 * 60_000L
}
