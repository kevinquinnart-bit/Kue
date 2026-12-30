// v2026.12.30.3
package art.kquinn.kuesounds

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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

/** Audible's audiobooks in Books: the list, and Audible's player worked from here. */
object AudibleUi {
    /**
     * What every page that works Audible does: it is asked in again each time the page is come back to, from Android's
     * page or from Audible itself, and left to rest once the page has gone. Answers whether Android allows it.
     */
    @Composable
    internal fun attend(): Boolean {
        val context = LocalContext.current
        var allowed by remember { mutableStateOf(Audible.allowed(context)) }
        val owner = LocalLifecycleOwner.current
        DisposableEffect(owner) {
            val watch = LifecycleEventObserver { _, e ->
                if (e == Lifecycle.Event.ON_RESUME) {
                    allowed = Audible.allowed(context)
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
        return allowed
    }

    @Composable
    fun Page(back: () -> Unit, go: (Screen) -> Unit) {
        val context = LocalContext.current
        val allowed = attend()
        val here = Audible.here(context)
        val list = Audible.books.sortedBy { Library.sortName(it.title) }
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop("Audible", if (list.isEmpty()) "" else count(list.size), back)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Audible.now?.let { n -> item(key = "now") { Now(n) { go(Screen.AudiblePlayer) } } }
                Audible.stuck?.let { b -> item(key = "stuck") { Stuck(b) } }
                if (here && Audible.door == Audible.Door.SHUT && !allowed && !Audible.heard)
                    item(key = "allow") { Allow() }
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
                items(list, key = { it.key }) { b -> Box(glides()) { BookRow(b) { go(Screen.AudiblePlayer) } } }
                item(key = "open") {
                    Front.LinkRow(MoreIcons.HEADPHONES, if (here) "Open Audible" else "Get Audible on Google Play") {
                        Audible.open(context)
                    }
                }
            }
        }
    }

    /** A book Audible was asked for and didn't start, with the way to start it there. */
    @Composable
    internal fun Stuck(b: Audible.Book) {
        val context = LocalContext.current
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Ui.Words("Audible didn't start " + b.title + ".", 15, K.Accent)
            Ui.Button("Start it in Audible", icon = MoreIcons.HEADPHONES) { Audible.open(context, b) }
        }
    }

    /** The one switch Android wants before KueSounds may press Audible's buttons. */
    @Composable
    internal fun Allow() {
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

    /** What Audible is playing, over its books: a tap opens the player. */
    @Composable
    private fun Now(n: Audible.Now, open: () -> Unit) {
        val context = LocalContext.current
        val at = AudiblePlayer.where(n)
        Column(
            Modifier.fillMaxWidth()
                .surface(Ui.look, fill = K.Raised)
                .clickable(onClickLabel = "Open the player", onClick = open)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(Audible.current(), 72.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Ui.Words(n.title, 17, bold = true)
                    if (n.chapter.isNotEmpty()) Ui.Words(n.chapter, 13, K.KueBlue)
                    else if (n.author.isNotEmpty()) Ui.Words(n.author, 13, K.Soft)
                    if (n.part > 0) Ui.Words(n.partWords, 12, K.Soft)
                }
                Box(
                    Modifier.size(56.dp).clip(CircleShape).clickable(
                        onClickLabel = if (n.playing) "Pause" else "Play"
                    ) {
                        Audible.toggle(context)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Sign(if (n.playing) Glyph.PAUSE else Glyph.PLAY, 36.dp, K.Accent)
                }
            }
            if (n.lengthMs > 0) ProgressLine(at.toFloat() / n.lengthMs, track = K.Panel)
        }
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
        // The one playing opens the player; its own sign pauses it.
        val tap = {
            if (!playing) Audible.play(context, b)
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
                    .clickable(onClickLabel = (if (playing) "Open " else "Play ") + b.title, onClick = tap)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(b, 60.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Ui.Words(b.title, 15, bold = true)
                    if (b.author.isNotEmpty()) Ui.Words(b.author, 12, K.Soft)
                    val n = Audible.now?.takeIf { mine }
                    if (!n?.chapter.isNullOrEmpty())
                        Ui.Words(
                            listOf(n.chapter, n.partWords).filter { it.isNotEmpty() }.joinToString(" · "),
                            12,
                            K.KueBlue,
                        )
                    Ui.Words(if (b.done) "Finished · From Audible" else "From Audible", 12, K.Soft)
                    val far = n?.through?.takeIf { it > 0f } ?: b.share
                    if (far > 0f && !b.done) Front.Progress(far)
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = if (playing) "Pause" else "Play") {
                        if (playing) Audible.toggle(context) else Audible.play(context, b)
                    },
                    contentAlignment = Alignment.Center,
                ) {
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
