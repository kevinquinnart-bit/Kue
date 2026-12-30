// v2026.12.30.2
package art.kquinn.kuesounds

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// What is known about a song, an album or an artist, shown where it is: over the cover, or beside the picture.

/** What is known about a song: its album, date, genre, length, writer, label and file. */
@Composable
internal fun Ui.songFacts(t: Track): List<Pair<String, String>> {
    val album = remember(t.id, Scanner.view) { Scanner.albumOf(t) }
    val facts by
        produceState(album?.let { Scanner.data.facts[it.key] }, t.id) {
            if (album != null && value?.detailed != true)
                value = withContext(Dispatchers.IO) { runCatching { Scanner.detailsFor(album) }.getOrNull() } ?: value
        }
    return buildList {
        if (t.album.isNotBlank()) add("Album" to t.album)
        val out = facts?.firstOut?.takeIf { it.isNotBlank() }
        if (out != null) add("First out" to Library.date(out)) else if (t.year > 0) add("Year" to t.year.toString())
        Library.shownGenre(t, Scanner.data).takeIf { it.isNotBlank() }?.let { add("Genre" to it) }
        if (t.trackNo > 0) add("Track" to t.trackNo.toString() + if (t.discNo > 1) ", disc " + t.discNo else "")
        if (t.durationMs > 0) add("Length" to Library.clock(t.durationMs))
        if (!t.composer.isNullOrBlank()) add("Written by" to t.composer!!)
        facts?.label?.takeIf { it.isNotBlank() }?.let { add("Label" to it) }
        add("File" to fileWords(t))
    }
}

/** The song playing, over its cover: its details, then its story when Wikipedia has a page for the song itself. */
@Composable
internal fun Ui.SongInfo(t: Track, open: Boolean, onOpen: (Boolean) -> Unit) =
    InfoOver(
        "The song",
        t.title,
        t.id,
        open,
        onOpen,
        15,
        { listOf("Artist" to t.artist).filter { it.second.isNotBlank() } + songFacts(t) },
    ) {
        Story.of(t.title, t.artist)
    }

/** An Audible book over its cover: its details, then what it is about, from the book catalogues. */
@Composable
internal fun Ui.BookInfo(b: Audible.Book, open: Boolean, onOpen: (Boolean) -> Unit) =
    InfoOver(
        "The book",
        b.title,
        b.key,
        open,
        onOpen,
        13,
        {
            buildList {
                if (b.author.isNotBlank()) add("Author" to b.author)
                b.year?.takeIf { it.isNotBlank() }?.let { add("Year" to it) }
                if (b.done) add("Heard" to "Finished")
                else if (b.share > 0f) add("Heard" to (b.share * 100).toInt().toString() + "%")
                add("From" to "Audible")
            }
        },
    ) {
        val about = Audible.details(b).about.orEmpty()
        Story.Answer(if (about.isBlank()) null else Story.Told("The book", b.title, about, ""), false)
    }

/** An album over its cover: its details, then its story. */
@Composable
internal fun Ui.AlbumInfoOver(al: Album, open: Boolean, onOpen: (Boolean) -> Unit) =
    InfoOver(
        "The album",
        al.title,
        al.key,
        open,
        onOpen,
        13,
        {
            val facts by
                produceState(Scanner.data.facts[al.key], al.key) {
                    if (value?.detailed != true)
                        value =
                            withContext(Dispatchers.IO) { runCatching { Scanner.detailsFor(al) }.getOrNull() } ?: value
                }
            val f = facts
            val kinds =
                al.tracks.map { Library.shownGenre(it, Scanner.data) }.filter { it.isNotBlank() }.distinct().take(3)
            buildList {
                add("Artist" to al.artist)
                val out = f?.firstOut?.takeIf { it.isNotBlank() }
                if (out != null) add("First out" to Library.date(out))
                else if (al.year > 0) add("Year" to al.year.toString())
                if (kinds.isNotEmpty()) add("Genre" to kinds.joinToString(", "))
                f?.label?.takeIf { it.isNotBlank() }?.let { add("Label" to it) }
                add("Songs" to al.tracks.size.toString())
                val ms = al.tracks.sumOf { it.durationMs }
                if (ms > 0) add("Length" to Library.clock(ms))
            }
        },
    ) {
        Story.ofAlbum(al.title, al.artist)
    }

/**
 * The i at the corner of a cover, and what it opens over it. A tap there, or on the cross where the i was, closes it.
 * The story is in [size].
 */
@Composable
private fun Ui.InfoOver(
    about: String,
    name: String,
    key: String,
    open: Boolean,
    onOpen: (Boolean) -> Unit,
    size: Int,
    facts: @Composable () -> List<Pair<String, String>>,
    story: suspend () -> Story.Answer,
) {
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            open,
            enter = fadeIn(tween(KueMotion.SWAP)),
            exit = fadeOut(tween(KueMotion.SWAP)),
        ) {
            val answer by
                produceState<Story.Answer?>(null, key) {
                    value = null
                    value = withContext(Dispatchers.IO) { story() }
                }
            Column(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.84f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Close",
                    ) {
                        onOpen(false)
                    }
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp)
            ) {
                Words(about, 13, Bright.Accent, bold = true, modifier = Modifier.padding(end = 40.dp))
                Words(name, 17, Color.White, bold = true, modifier = Modifier.padding(end = 40.dp, bottom = 6.dp))
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Facts(facts(), 76.dp)
                    val told = answer?.told
                    when {
                        answer == null ->
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                Motion.ThinkingDots(Bright.Accent)
                            }
                        told != null -> {
                            Spacer(Modifier.height(4.dp))
                            Words(told.text, size, Color.White.copy(alpha = 0.92f))
                            if (told.url.isNotEmpty()) ReadMore(told, Bright.Accent)
                        }
                        answer?.lost == true ->
                            Words("Couldn't reach Wikipedia for its story.", 13, Color.White.copy(alpha = 0.7f))
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).size(48.dp).clip(CircleShape).clickable(
                onClickLabel = if (open) "Close" else about.replaceFirst("The", "About the")
            ) {
                onOpen(!open)
            },
            contentAlignment = Alignment.Center,
        ) {
            // A soft dark round behind it, so it shows on a white cover.
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = if (open) 0f else 0.5f)),
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(
                    if (open) KueSettings.Icons.CROSS else KueSettings.Icons.INFO,
                    20.dp,
                    Color.White,
                    2f,
                )
            }
        }
    }
}

/** Details a line each, over a darkened cover: what each is, then what it says. */
@Composable
internal fun Ui.Facts(rows: List<Pair<String, String>>, names: Dp) {
    for ((label, value) in rows) Row {
        Words(label, 13, Color.White.copy(alpha = 0.7f), modifier = Modifier.width(names))
        Words(value, 13, Color.White, bold = true, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Ui.ReadMore(told: Story.Told, colour: Color) {
    val context = LocalContext.current
    Words(
        "Read more on Wikipedia",
        13,
        colour,
        bold = true,
        modifier =
            Modifier.clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = "Read more on Wikipedia") { openPage(context, told.url) }
                .padding(vertical = 8.dp),
    )
}

private fun openPage(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Who an artist is, from Wikipedia; null while it is looked for, and when there is nothing. */
@Composable
internal fun Ui.artistStory(name: String): Story.Told? {
    val told by
        produceState<Story.Told?>(null, name) {
            value = null
            value = withContext(Dispatchers.IO) { Story.ofArtist(name).told }
        }
    return told
}

/** The first lines of who an artist is, for beside their picture; a tap opens the rest under it. */
@Composable
internal fun Ui.ArtistOpening(told: Story.Told, onMore: () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = "More about " + told.page, onClick = onMore)
            .padding(top = 6.dp, bottom = 4.dp)
    ) {
        Text(
            noEmoji(told.text),
            maxLines = OPENING_LINES,
            overflow = TextOverflow.Ellipsis,
            color = K.Ink,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontFamily = K.Poppins,
        )
        Words("More", 13, K.Accent, bold = true, modifier = Modifier.padding(top = 2.dp))
    }
}

private const val OPENING_LINES = 5

/** All of who an artist is, across the page. */
@Composable
internal fun Ui.ArtistWhole(told: Story.Told, onLess: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Words(told.text, 15, K.Ink)
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            ReadMore(told, K.Accent)
            Words(
                "Less",
                13,
                K.Accent,
                bold = true,
                modifier =
                    Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable(onClickLabel = "Less", onClick = onLess)
                        .padding(vertical = 8.dp),
            )
        }
    }
}
