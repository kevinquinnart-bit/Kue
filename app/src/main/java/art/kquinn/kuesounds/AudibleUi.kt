// v2026.12.30
package art.kquinn.kuesounds

import android.media.session.PlaybackState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import art.kquinn.kuesounds.KueMotion.glides
import art.kquinn.kuesounds.KueSettings.surface
import kotlinx.coroutines.delay

/** Audible's audiobooks in Books: the list, and Audible's player worked from here. */
object AudibleUi {
    @Composable
    fun Page(back: () -> Unit) {
        val context = LocalContext.current
        var allowed by remember { mutableStateOf(Audible.allowed(context)) }
        var here by remember { mutableStateOf(Audible.here(context)) }
        // Asked again each time the page is come back to: from Android's page, or from Audible itself.
        val owner = LocalLifecycleOwner.current
        DisposableEffect(owner) {
            val watch = LifecycleEventObserver { _, e ->
                if (e == Lifecycle.Event.ON_RESUME) {
                    allowed = Audible.allowed(context)
                    here = Audible.here(context)
                    Audible.join(context)
                }
            }
            owner.lifecycle.addObserver(watch)
            Audible.shown(true)
            onDispose {
                owner.lifecycle.removeObserver(watch)
                Audible.shown(false)
            }
        }
        val list = Audible.books.sortedBy { Library.sortName(it.title) }
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop("Audible", if (list.isEmpty()) "" else count(list.size), back)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Audible.now?.let { n -> item(key = "now") { Player(n) } }
                Audible.stuck?.let { b ->
                    item(key = "stuck") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Ui.Words("Audible didn't start " + b.title + ".", 15, K.Accent)
                            Ui.Button("Start it in Audible", icon = MoreIcons.HEADPHONES) { Audible.open(context, b) }
                        }
                    }
                }
                if (here && Audible.door == Audible.Door.SHUT && !allowed) item(key = "allow") { Allow() }
                if (list.isEmpty())
                    item(key = "empty") {
                        Ui.Words(
                            when {
                                !here -> "Audible isn't on this device."
                                Audible.door == Audible.Door.ASKING -> "Asking Audible for your books…"
                                else ->
                                    "Play a book in Audible and it comes here. Or share one: in Audible's Library, " +
                                        "its three dots, Share, KueSounds."
                            },
                            15,
                            K.Soft,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                items(list, key = { it.key }) { b -> Box(glides()) { BookRow(b) } }
                item(key = "open") {
                    Front.LinkRow(MoreIcons.HEADPHONES, if (here) "Open Audible" else "Get Audible on Google Play") {
                        Audible.open(context)
                    }
                }
            }
        }
    }

    /** The one switch Android wants before KueSounds may press Audible's buttons. */
    @Composable
    private fun Allow() {
        val context = LocalContext.current
        Column(
            Modifier.fillMaxWidth().surface(Ui.look, fill = K.Raised).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Ui.Words("Let KueSounds work Audible", 17, bold = true)
            Ui.Words("Android calls it notification access. KueSounds looks at none of your notifications.", 13, K.Soft)
            Ui.Button("Allow it", icon = KueSettings.Icons.TICK) { Audible.ask(context) }
            Ui.Words(
                "If Android says restricted: KueSounds' App info, three dots, Allow restricted settings.",
                12,
                K.Soft,
            )
        }
    }

    /** What Audible is playing: its cover, how far it has got, and its buttons. */
    @Composable
    private fun Player(n: Audible.Now) {
        val context = LocalContext.current
        val at by
            produceState(n.positionMs(), n) {
                while (n.playing) {
                    value = n.positionMs()
                    delay(500)
                }
                value = n.positionMs()
            }
        Column(
            Modifier.fillMaxWidth().surface(Ui.look, fill = K.Raised).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(Audible.current(), 96.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Ui.Words(n.title, 17, bold = true)
                    if (n.author.isNotEmpty()) Ui.Words(n.author, 13, K.Soft)
                    if (n.chapter.isNotEmpty()) Ui.Words(n.chapter, 13, K.KueBlue)
                }
            }
            if (n.lengthMs > 0) {
                ProgressLine(at.toFloat() / n.lengthMs, track = K.Panel)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Ui.Words(Library.clock(at), 12, K.Soft)
                    Ui.Words(Library.clock(n.lengthMs), 12, K.Soft)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (Audible.can(PlaybackState.ACTION_SKIP_TO_PREVIOUS))
                    Round("Previous chapter", 48.dp, { Audible.previous(context) }) {
                        Sign(Glyph.PREVIOUS, 22.dp, K.Ink)
                    }
                if (Audible.moves)
                    Round("Back 30 seconds", 56.dp, { Audible.skip(context, -30_000) }) {
                        Ui.Words("−30", 17, bold = true)
                    }
                Round(if (n.playing) "Pause" else "Play", 72.dp, { Audible.toggle(context) }) {
                    if (n.waiting)
                        CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
                    else Sign(if (n.playing) Glyph.PAUSE else Glyph.PLAY, 44.dp, K.Accent)
                }
                if (Audible.moves)
                    Round("On 30 seconds", 56.dp, { Audible.skip(context, 30_000) }) {
                        Ui.Words("+30", 17, bold = true)
                    }
                if (Audible.can(PlaybackState.ACTION_SKIP_TO_NEXT))
                    Round("Next chapter", 48.dp, { Audible.next(context) }) { Sign(Glyph.NEXT, 22.dp, K.Ink) }
            }
        }
    }

    @Composable
    private fun Round(does: String, size: Dp, onClick: () -> Unit, sign: @Composable () -> Unit) =
        Box(
            Modifier.size(size).clip(CircleShape).clickable(onClickLabel = does, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            sign()
        }

    @Composable
    private fun Cover(b: Audible.Book?, size: Dp) =
        BookUi.BookCover(null, size, b?.cover?.takeIf { it.isNotEmpty() }, listened = true)

    /** One of Audible's books, as Books' own rows: a tap plays it, and a swipe opens it in Audible or takes it off. */
    @Composable
    internal fun BookRow(b: Audible.Book, onPlay: () -> Unit = {}) {
        val context = LocalContext.current
        val mine = Audible.now?.let { Audible.same(it.title, b.title) } == true
        val playing = mine && Audible.now?.playing == true
        val tap = {
            if (playing) Audible.toggle(context) else Audible.play(context, b)
            onPlay()
        }
        val opens = Motion.SwipeAct("Open in Audible", MoreIcons.HEADPHONES, K.KueBlue) { Audible.open(context, b) }
        // One from Audible's own list would only come back.
        val off =
            if (b.own) opens
            else Motion.SwipeAct("Take off the list", KueSettings.Icons.CROSS, K.Soft) { Audible.takeOff(b) }
        Motion.SwipeBothWays(right = opens, left = off) {
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = (if (playing) "Pause " else "Play ") + b.title, onClick = tap)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(b, 60.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Ui.Words(b.title, 15, bold = true)
                    if (b.author.isNotEmpty()) Ui.Words(b.author, 12, K.Soft)
                    Ui.Words("From Audible", 12, K.Soft)
                    if (b.share > 0f) Front.Progress(b.share)
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Sign(if (playing) Glyph.PAUSE else Glyph.PLAY, 28.dp, if (mine) K.Accent else K.Ink)
                }
            }
        }
    }

    /** The way in from Books: what is playing in Audible, or how many books it has here. */
    @Composable
    internal fun Way(open: () -> Unit) {
        val n = Audible.now
        Front.LinkRow(
            MoreIcons.HEADPHONES,
            "Audible",
            when {
                n != null && n.playing -> "Playing " + n.title
                Audible.books.isNotEmpty() -> count(Audible.books.size)
                else -> "Play your Audible audiobooks from here"
            },
            onClick = open,
        )
    }

    private fun count(n: Int) = String.format("%,d", n) + if (n == 1) " audiobook" else " audiobooks"
}
