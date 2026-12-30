// v2026.12.30.2
package art.kquinn.kuesounds

import android.content.Context
import android.content.Intent
import android.media.session.PlaybackState
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.delay

/** Audible's player worked from KueSounds, full size: laid out as Audible has it, with KueSounds' own signs. */
object AudiblePlayer {
    @Composable
    fun Page(back: () -> Unit, go: (Screen) -> Unit) {
        val context = LocalContext.current
        val allowed = AudibleUi.attend()
        val b = Audible.shownBook()
        val n = Audible.now.takeIf { Audible.asked == null }
        var open by remember { mutableStateOf("") }
        var telling by remember(b?.key) { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop("Audible", "", back) { if (b != null) More(b, back) }
            if (b == null) {
                Ui.NothingHere("Pick a book to play.")
                return@Column
            }
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(252.dp).clip(RoundedCornerShape(16.dp))) {
                    BookUi.BookCover(null, 252.dp, b.cover.takeIf { it.isNotEmpty() }, listened = true)
                    with(Ui) { BookInfo(b, telling) { telling = it } }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Ui.Words(b.title, 20, bold = true, centre = true)
                    if (b.author.isNotEmpty()) Ui.Words(b.author, 15, K.Soft, centre = true)
                    if (!n?.chapter.isNullOrEmpty()) Ui.Words(n.chapter, 15, K.KueBlue, bold = true, centre = true)
                    if (n != null && n.part > 0) {
                        val about = (n.through * 100).toInt()
                        val far = if (n.through > 0f) " · about $about% of the book" else ""
                        Ui.Words(n.partWords + far, 13, K.Soft, centre = true)
                    }
                }
                Audible.stuck?.let { AudibleUi.Stuck(it) }
                if (!allowed && Audible.door == Audible.Door.SHUT && !Audible.heard) AudibleUi.Allow()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!n?.chapters.isNullOrEmpty())
                        KueSettings.SubChip("Chapters", false, Ui.look) { open = "chapters" }
                    val marks = Audible.marksOf(b).size
                    KueSettings.SubChip(if (marks == 0) "Bookmarks" else "Bookmarks · $marks", false, Ui.look) {
                        open = "marks"
                    }
                    KueSettings.SubChip("Details", telling, Ui.look) { telling = !telling }
                }
                if (n != null) Position(n)
                Buttons(n, 76.dp)
                Kit(n, go) { open = it }
            }
        }
        val shut = { open = "" }
        if (b != null)
            when (open) {
                "chapters" -> Chapters(b, shut)
                "marks" -> Marks(b, shut)
                "speed" -> Speed(shut)
                "sleep" -> Sleep(n, shut)
                "mark" -> Marking(shut)
            }
    }

    /** How far it has got, to be pulled along; the time gone and the time left under it. */
    @Composable
    private fun Position(n: Audible.Now) {
        if (n.lengthMs <= 0) return
        val context = LocalContext.current
        var dragging by remember { mutableStateOf(false) }
        var share by remember { mutableFloatStateOf(0f) }
        val at = where(n)
        val shown = if (dragging) (share * n.lengthMs).toLong() else at
        Column {
            KueSlider(
                value = (shown.toFloat() / n.lengthMs).coerceIn(0f, 1f),
                onValueChange = {
                    dragging = true
                    share = it
                },
                enabled = Audible.can(PlaybackState.ACTION_SEEK_TO),
                onValueChangeFinished = {
                    Audible.seek(context, (share * n.lengthMs).toLong())
                    dragging = false
                },
                colors =
                    SliderDefaults.colors(
                        thumbColor = K.Accent,
                        activeTrackColor = K.Accent,
                        inactiveTrackColor = K.Raised,
                        disabledThumbColor = K.Accent,
                        disabledActiveTrackColor = K.Accent,
                        disabledInactiveTrackColor = K.Raised,
                    ),
            )
            Row {
                Ui.Words(Library.clock(shown), 12, K.Soft, modifier = Modifier.weight(1f))
                Ui.Words("−" + Library.clock(n.lengthMs - shown), 12, K.Soft)
            }
        }
    }

    /** Where it is, moving on as it plays. */
    @Composable
    internal fun where(n: Audible.Now): Long {
        val at by
            produceState(n.positionMs(), n) {
                value = n.positionMs()
                while (n.playing) {
                    delay(500)
                    value = n.positionMs()
                }
            }
        return at
    }

    /** The chapter before, back 30, play, on 30, the chapter after: those of them Audible takes. */
    @Composable
    private fun Buttons(n: Audible.Now?, big: Dp, chapters: Boolean = true) {
        val context = LocalContext.current
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = if (chapters) Arrangement.SpaceBetween else Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val words = if (big > 100.dp) 24 else 17
            if (chapters && Audible.can(PlaybackState.ACTION_SKIP_TO_PREVIOUS))
                Round("Previous chapter", 48.dp, { Audible.previous(context) }) { Sign(Glyph.PREVIOUS, 22.dp, K.Ink) }
            if (n != null && Audible.moves)
                Round("Back 30 seconds", big * 0.79f, { Audible.skip(context, -30_000) }) {
                    Ui.Words("−30", words, bold = true)
                }
            if (!chapters || n == null) Spacer(Modifier.width(1.dp))
            Round(if (n?.playing == true) "Pause" else "Play", big, { Audible.toggle(context) }) {
                if (Audible.asked != null || n?.waiting == true)
                    CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(40.dp))
                else Sign(if (n?.playing == true) Glyph.PAUSE else Glyph.PLAY, big * 0.63f, K.Accent)
            }
            if (!chapters || n == null) Spacer(Modifier.width(1.dp))
            if (n != null && Audible.moves)
                Round("On 30 seconds", big * 0.79f, { Audible.skip(context, 30_000) }) {
                    Ui.Words("+30", words, bold = true)
                }
            if (chapters && Audible.can(PlaybackState.ACTION_SKIP_TO_NEXT))
                Round("Next chapter", 48.dp, { Audible.next(context) }) { Sign(Glyph.NEXT, 22.dp, K.Ink) }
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

    /** Speed, car mode, sleep and bookmark, a sign and a word each. */
    @Composable
    private fun Kit(n: Audible.Now?, go: (Screen) -> Unit, open: (String) -> Unit) {
        // The minutes left on the sleep timer count down.
        var clock by remember { mutableLongStateOf(0L) }
        Every(10_000) { clock++ }
        @Suppress("UNUSED_VARIABLE") val seen = clock
        val speed = Audible.speed
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            with(Ui) {
                KitSign(MoreIcons.SPEED, BookUi.speedWords(speed), "Speed", speed != 1f, Modifier.weight(1f)) {
                    open("speed")
                }
                KitSign(MoreIcons.CAR, "Car mode", "Car mode", false, Modifier.weight(1f)) { go(Screen.AudibleCar) }
                KitSign(
                    KueSettings.Icons.SLEEP,
                    AudibleSleep.words,
                    "Sleep timer",
                    AudibleSleep.on,
                    Modifier.weight(1f),
                ) {
                    open("sleep")
                }
                KitSign(MoreIcons.BOOKMARK, "Bookmark", "Bookmark here", false, Modifier.weight(1f)) {
                    if (n != null) open("mark")
                }
            }
        }
    }

    @Composable
    private fun Speed(close: () -> Unit) {
        val context = LocalContext.current
        val since = remember { System.currentTimeMillis() }
        if (Audible.speedHere == false)
            Ui.HoldBox("Speed", "Audible only lets this be changed in Audible.", close) {
                Ui.SheetLine("Open Audible", 0, since, icon = MoreIcons.HEADPHONES) {
                    close()
                    Audible.open(context)
                }
            }
        else
            Ui.HoldBox("Speed", "", close) {
                for ((i, s) in SPEEDS.withIndex())
                    Ui.SheetLine(BookUi.speedWords(s), i, since, lit = s == Audible.speed, choice = true) {
                        close()
                        Audible.setSpeed(context, s)
                    }
            }
    }

    @Composable
    private fun Sleep(n: Audible.Now?, close: () -> Unit) {
        val context = LocalContext.current
        val since = remember { System.currentTimeMillis() }
        Ui.HoldBox("Sleep timer", if (AudibleSleep.on) "Stops: " + AudibleSleep.words.lowercase() else "", close) {
            Ui.SheetLine("Off", 0, since, lit = !AudibleSleep.on, choice = true) {
                close()
                AudibleSleep.after(context, 0)
            }
            for ((i, m) in listOf(5, 15, 30, 45, 60, 90).withIndex())
                Ui.SheetLine("$m minutes", i + 1, since, choice = true) {
                    close()
                    AudibleSleep.after(context, m)
                }
            // Known only when Audible says which chapter it is in.
            if (!n?.chapter.isNullOrEmpty())
                Ui.SheetLine("End of the chapter", 7, since, lit = AudibleSleep.atEnd, choice = true) {
                    close()
                    AudibleSleep.atChapterEnd(context)
                }
        }
    }

    @Composable
    private fun Chapters(b: Audible.Book, close: () -> Unit) {
        val context = LocalContext.current
        val since = remember { System.currentTimeMillis() }
        val n = Audible.now ?: return
        Ui.HoldBox("Chapters", b.title, close) {
            for ((i, c) in n.chapters.withIndex()) {
                val here = c.id == n.chapterId || (n.chapterId < 0 && c.name == n.chapter)
                Ui.SheetLine(c.name, i.coerceAtMost(12), since, lit = here, choice = true) {
                    close()
                    Audible.chapter(context, c)
                }
            }
        }
    }

    /** A bookmark where it is, with a note if one is wanted. */
    @Composable
    private fun Marking(close: () -> Unit) {
        val context = LocalContext.current
        val m = remember { Audible.markHere() }
        var note by remember { mutableStateOf("") }
        if (m == null) return close()
        Ui.HoldBox("Bookmark", "A note to go with it, if you want one", close) {
            Ui.EditField(note) { note = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Ui.Button("Keep it", modifier = Modifier.weight(1f)) {
                    Audible.addMark(m.copy(note = note.trim()))
                    say(context, "Bookmarked")
                    close()
                }
                Ui.Button("Cancel", main = false, modifier = Modifier.weight(1f), onClick = close)
            }
        }
    }

    @Composable
    private fun Marks(b: Audible.Book, close: () -> Unit) {
        val marks = Audible.marksOf(b)
        Ui.HoldBox("Bookmarks", b.title, close) {
            if (marks.isEmpty()) Ui.Words("None yet. Bookmark keeps your place, with a note.", 15, K.Soft)
            for (m in marks) MarkRow(m, named = false, close)
        }
    }

    /** One bookmark: a tap goes to it, the cross takes it off. */
    @Composable
    internal fun MarkRow(m: Audible.Mark, named: Boolean, went: () -> Unit) {
        val context = LocalContext.current
        val where = listOf(m.chapter, Library.clock(m.ms)).filter { it.isNotEmpty() }.joinToString(" · ")
        val lines = listOf(if (named) m.title else "", m.note, where).filter { it.isNotEmpty() }
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Go to this bookmark") {
                    if (Audible.goTo(context, m)) went()
                    else say(context, "Go to " + m.chapter + " first, then tap this again.")
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(MoreIcons.BOOKMARK, 20.dp, K.KueBlue, 2f)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(lines.first(), 15, bold = true)
                for (l in lines.drop(1)) Ui.Words(l, 12, K.Soft)
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Remove this bookmark") {
                    Audible.removeMark(m)
                },
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(KueSettings.Icons.CROSS, 16.dp, K.Soft, 2f)
            }
        }
    }

    /** The ⋮: what else can be done with the book, what more Audible's player offers, and the way into Audible. */
    @Composable
    private fun More(b: Audible.Book, back: () -> Unit) {
        val context = LocalContext.current
        val since = remember { System.currentTimeMillis() }
        val kindle = remember { Books.Apps.all.first { it.name == "Kindle" } }
        val extras = Audible.now?.extras.orEmpty().filter { !it.back && !it.on }
        Ui.PageMenu(since, b.title, b.author, cover = b.cover.takeIf { it.startsWith("/") }?.let(::File)) {
            Line(
                if (b.done) "Mark as not finished" else "Mark as finished",
                icon = KueSettings.Icons.TICK,
                below = "In KueSounds",
            ) {
                Audible.finish(b, !b.done)
            }
            Line("Share", icon = PodUi.SHARE) { share(context, b) }
            if (Books.Apps.installed(context, kindle))
                Line("Open Kindle", icon = MoreIcons.BOOK, below = "To read it, if you have the ebook") {
                    Books.Apps.open(context, kindle)
                }
            for (x in extras) Line(x.name, icon = MoreIcons.HEADPHONES, below = "Audible's own") {
                Audible.extra(context, x)
            }
            Line("Open in Audible", icon = MoreIcons.HEADPHONES, below = "Reminders, loudness, Read & Listen") {
                Audible.open(context, b)
            }
            if (!b.own)
                Line("Take off the list", icon = KueSettings.Icons.CROSS) {
                    Audible.takeOff(b)
                    back()
                }
        }
    }

    private fun share(context: Context, b: Audible.Book) {
        val words = b.title + (if (b.author.isEmpty()) "" else " by " + b.author)
        val page = Audible.straight(b.link)
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, if (page.isEmpty()) words else "$words\n$page")
        runCatching {
            context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun say(context: Context, words: String) = Toast.makeText(context, words, Toast.LENGTH_LONG).show()

    /** Car mode for Audible: the book's name and three big buttons, with the screen kept on. */
    @Composable
    fun Car(back: () -> Unit) {
        AudibleUi.attend()
        val view = LocalView.current
        DisposableEffect(Unit) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
        val n = Audible.now
        Column(Modifier.fillMaxSize().background(K.Back)) {
            Ui.PageTop("Car mode", "", back)
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Ui.Words(Audible.shownBook()?.title ?: "Nothing playing", 32, bold = true, centre = true)
                    if (!n?.chapter.isNullOrEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Ui.Words(n.chapter, 20, K.KueBlue, centre = true)
                        if (n.part > 0) Ui.Words(n.partWords, 17, K.Soft, centre = true)
                    }
                }
                Buttons(n, 132.dp, chapters = false)
            }
        }
    }

    private val SPEEDS = listOf(0.75f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
}
