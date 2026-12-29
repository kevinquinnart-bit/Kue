// v2026.12.24
package art.kquinn.kuesounds

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// What the pages that check the library share: a row, what stands at its end, and the buttons at the foot.

/**
 * One song or album on a page that checks the library: its [picture], its name, a soft line about it, what was found in
 * yellow and a last soft line. [over] stands on the picture. At its end [end], or an arrow. Both ends are on the page's
 * own edges.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Ui.CheckRow(
    picture: Any?,
    name: String,
    below: String,
    found: String = "",
    note: String = "",
    tapSays: String,
    modifier: Modifier = Modifier,
    glyph: Glyph = Glyph.NOTE,
    over: (@Composable () -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
    onHold: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(onClickLabel = tapSays, onLongClick = onHold, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(K.Panel),
            contentAlignment = Alignment.Center,
        ) {
            if (picture != null) Motion.Picture(picture, Modifier.fillMaxSize())
            else if (over == null) Sign(glyph, 24.dp, K.Soft)
            over?.invoke()
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Words(name, 15, bold = true)
            if (below.isNotEmpty()) Words(below, 13, K.Soft)
            if (found.isNotEmpty()) Words(found, 13, K.Accent)
            if (note.isNotEmpty()) Words(note, 13, K.Soft)
        }
        Spacer(Modifier.width(8.dp))
        if (end != null) end() else KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2f)
    }
}

/** A number with its thousands apart. */
internal fun counted(n: Int): String = String.format("%,d", n)

/** The number beside a page's name: nothing for none. */
internal fun headCount(n: Int): String = if (n == 0) "" else counted(n)

/** A song's artist and album on one line, whichever of them is known. */
internal fun artistAndAlbum(t: Track): String = listOf(t.artist, t.album).filter { it.isNotBlank() }.joinToString(" · ")

/** What a song's file is: its kind, how many kilobits a second and how long, whichever are known. */
internal fun fileLine(t: Track): String =
    listOf(
            Library.ending(Library.realName(t)).uppercase(),
            Library.kbps(t).takeIf { it > 0 }?.let { "$it kbps" }.orEmpty(),
            if (t.durationMs > 0) Library.clock(t.durationMs) else "",
        )
        .filter { it.isNotEmpty() }
        .joinToString(" · ")

/** The albums to give a cover to: not songs with no album, nor those left as they are by hand. */
internal fun coverless(view: Scanner.LibraryView): List<Album> =
    view.albums.filter {
        it.title.isNotBlank() &&
            Library.sortName(it.title) != Library.sortName(Library.UNKNOWN_ALBUM) &&
            !Scanner.keptBare(it) &&
            Scanner.artFor(it) == null
    }

/** The box at a row's end, yellow once ticked: 44 to touch, its sign level with the arrows of other rows. */
@Composable
internal fun Ui.TickBox(on: Boolean, onTick: () -> Unit) {
    Box(
        Modifier.size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = if (on) "Untick" else "Tick", onClick = onTick),
        contentAlignment = Alignment.CenterEnd,
    ) {
        KueSettings.Icon(
            if (on) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX,
            24.dp,
            if (on) K.Accent else K.Soft,
            2f,
        )
    }
}

/** A sign to tap at a row's end: 44 to touch, level with the arrows of other rows. */
@Composable
internal fun EndSign(icon: String, says: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = says, onClick = onClick)
            .padding(end = 2.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        KueSettings.Icon(icon, 20.dp, K.Ink, SongIcons.lineFor(icon, 2f))
    }
}

/** The ring at a row's end where one of several is chosen: filled yellow with a tick on the one that is. */
@Composable
internal fun PickRing(on: Boolean) {
    Box(
        Modifier.padding(end = 4.dp)
            .size(24.dp)
            .clip(CircleShape)
            .background(if (on) K.Accent else Color.Transparent)
            .border(2.dp, if (on) K.Accent else K.Soft, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) KueSettings.Icon(KueSettings.Icons.TICK, 16.dp, K.Page, 2.6f)
    }
}

/** Buttons at the foot of a page: from its left edge, 20 apart, the main one first. */
@Composable
internal fun FootButtons(content: @Composable RowScope.() -> Unit) {
    CompositionLocalProvider(KueSettings.LocalLeft provides true) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** The foot of a list to tick: Tick all, or once some are ticked what to do with them ([act]) and Clear. */
@Composable
internal fun Ui.TickFoot(ticked: Int, act: String, onAct: () -> Unit, onAll: () -> Unit, onClear: () -> Unit) =
    FootButtons {
        if (ticked == 0) Button("Tick all", main = false, icon = KueSettings.Icons.BOX_TICK, onClick = onAll)
        else {
            Button(act, icon = KueSettings.Icons.TICK, onClick = onAct)
            Button("Clear", main = false, onClick = onClear)
        }
    }

/** How far something has got: a thin yellow line that fills, with nothing at its far end. */
@Composable
internal fun ProgressLine(share: Float, modifier: Modifier = Modifier, high: Dp = 6.dp, track: Color = K.Raised) =
    LinearProgressIndicator(
        progress = { share.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(high).clip(RoundedCornerShape(3.dp)),
        color = K.Accent,
        trackColor = track,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )

/** The words over a page's list: one short soft line, or two. */
@Composable
internal fun Ui.PageLine(text: String, done: Boolean = false) =
    Words(text, 13, if (done) K.Accent else K.Soft, modifier = Modifier.fillMaxWidth())

/** Words in the middle of a page with nothing on it. */
@Composable
internal fun Ui.NothingHere(text: String) =
    Box(Modifier.fillMaxSize().heightIn(min = 120.dp), contentAlignment = Alignment.Center) {
        Words(text, 15, K.Soft, centre = true)
    }
