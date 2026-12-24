// v2026.12.24
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A picture from Wikimedia (a person's photo), asked for with KueTV's own name: Wikimedia turns away picture requests
 * that don't say who is asking.
 */
internal fun wikiPicture(context: Context, url: String): ImageRequest =
    ImageRequest.Builder(context)
        .data(url)
        .httpHeaders(
            NetworkHeaders.Builder().set("User-Agent", "KueTV/1.0 (https://github.com/kevinquinnart-bit/Kue)").build()
        )
        .build()

/** A search result's poster, small, beside its name; looked up by name when the place it came from gave none. */
@Composable
internal fun SearchPoster(poster: String, name: String, kind: String) {
    val picture =
        if (poster.isNotBlank()) poster
        else
            produceState("", name, kind) {
                    value =
                        withContext(Dispatchers.IO) { runCatching { PosterLookup.poster(kind, name) }.getOrDefault("") }
                }
                .value
    Box(
        Modifier.size(width = 52.dp, height = 78.dp).clip(RoundedCornerShape(6.dp)).background(Looks.faint),
        contentAlignment = Alignment.Center,
    ) {
        if (picture.isNotBlank())
            AsyncImage(
                model = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
    }
}

@Composable
internal fun Logo(url: String) {
    Box(
        Modifier.size(width = 64.dp, height = 40.dp).clip(RoundedCornerShape(6.dp)).background(Looks.faint),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNotBlank())
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(4.dp),
            )
    }
}

@Composable
internal fun Poster(
    name: String,
    poster: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    favourite: Boolean = false,
    onHold: (() -> Unit)? = null,
    onFocus: () -> Unit = {},
    /** Watched to the end: a ✓ in the corner. */
    watched: Boolean = false,
    /** Part way through: how far, 0 to 1, as a bar along the bottom of the picture. */
    progress: Float? = null,
    /** The rating out of 10, shown in the bottom corner of the picture; 0 for none. */
    rating: Float = 0f,
    /** "movie" or "series": with no [poster] from the provider, one is found by name in the film index. */
    lookup: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    // Phone: the yellow edge while a finger is on it too, as the remote gives it.
    val touch = remember { MutableInteractionSource() }
    val touched by touch.collectIsPressedAsState()
    val picture =
        if (poster.isNotBlank() || lookup == null) poster
        else
            produceState("", name, lookup) { value = withContext(Dispatchers.IO) { PosterLookup.poster(lookup, name) } }
                .value
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .border(
                (3 + Looks.outlineWidth).dp,
                if (focused || touched) Accent else Color.Transparent,
                RoundedCornerShape(12.dp),
            )
            .onFocusChanged {
                if (it.isFocused && !focused) onFocus()
                focused = it.isFocused
            }
            .press(onClick, onHold, touch)
            .padding(6.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(Panel)) {
            if (picture.isNotBlank())
                AsyncImage(
                    model = picture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            else
                Text(
                    name,
                    color = Soft,
                    fontSize = 16.sp,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(8.dp),
                )
            if (favourite) {
                Box(
                    Modifier.align(Alignment.TopStart)
                        .padding(6.dp)
                        .background(Looks.page.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .semantics { contentDescription = "Favourite" }
                ) {
                    KueSettings.Icon(KueSettings.Icons.STAR, 20.dp, AccentInk, filled = true)
                }
            }
            if (watched) {
                Box(
                    Modifier.align(Alignment.TopEnd)
                        .padding(6.dp)
                        .background(WatchedGreen, RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .semantics { contentDescription = "Watched" }
                ) {
                    KueSettings.Icon(KueSettings.Icons.TICK, 18.dp, Color.Black, 2.6f)
                }
            }
            if (rating > 0f) {
                // The rating, with KueTV's own star, in the bottom right of the picture.
                Row(
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 6.dp, bottom = 10.dp)
                        .background(Color(0xCC0E1626), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueIcon(Glyph.STAR, Color(0xFFFFD23F), Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        String.format(Locale.UK, "%.1f", rating),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            if (progress != null && !watched) {
                PlayedMark(Played(false, progress), Modifier.align(Alignment.TopEnd).padding(6.dp))
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(6.dp).background(Color(0x99000000))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).fillMaxHeight().background(Accent))
                }
            }
        }
        Text(
            name,
            color = if (focused) AccentInk else Ink,
            fontSize = 18.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            minLines = 2,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

private val WatchedGreen = Color(0xFF66BB6A)

@Composable
internal fun playedOf(url: String): Played {
    val context = LocalContext.current
    return remember(url, Watched.changes, Positions.changes) { Played.of(context, url) }
}

/** "Watched" on green, "43%" on the accent colour, "Unplayed" outlined. */
@Composable
internal fun PlayedMark(p: Played, modifier: Modifier = Modifier, small: Boolean = false) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier
            .then(
                when {
                    p.watched -> Modifier.background(WatchedGreen, shape)
                    p.part != null ->
                        Modifier.background(Accent, shape).border(1.dp, Color.Black.copy(alpha = 0.35f), shape)
                    else -> Modifier.background(Color(0xCC0E1626), shape).border(1.dp, Color(0x99FFFFFF), shape)
                }
            )
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val ink = if (p.watched || p.part != null) Color.Black else Color.White
        if (p.watched) KueSettings.Icon(KueSettings.Icons.TICK, 13.dp, ink, 2.8f)
        Text(p.words, color = ink, fontSize = if (small) 12.sp else 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Along the bottom of a picture: how far through it is, full and green once watched. */
@Composable
internal fun BoxScope.PlayedBar(p: Played) {
    if (!p.watched && p.part == null) return
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color(0x99000000))) {
        Box(
            Modifier.fillMaxWidth(if (p.watched) 1f else p.part!!.coerceIn(0.02f, 1f))
                .fillMaxHeight()
                .background(if (p.watched) WatchedGreen else Accent)
        )
    }
}
