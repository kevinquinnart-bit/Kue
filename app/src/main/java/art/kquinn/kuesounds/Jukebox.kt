// v2026.12.24
package art.kquinn.kuesounds

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.launch

/**
 * The Jukebox way of showing albums, artists, kinds of music and writers: one big cover at a time on a turning wheel,
 * the ones either side turned away from you, over a glowing ring. Its name and what is in it underneath, then Shuffle,
 * Repeat, Play, its list of songs, and Favourites.
 */
object Jukebox {
    /**
     * One thing on the wheel. [songs] is everything of it to play; [open] shows its page; [more] is every action for
     * it.
     */
    class Disc(
        val key: String,
        val title: String,
        val below: String,
        val cover: () -> File?,
        val glyph: Glyph,
        val round: Boolean,
        val songs: () -> List<Track>,
        val open: () -> Unit,
        val more: (() -> Unit)?,
    )

    private val COVER = 200.dp

    @Composable
    fun Wheel(discs: List<Disc>, go: (Screen) -> Unit) {
        if (discs.isEmpty()) return
        val pager = rememberPagerState { discs.size }
        val scope = rememberCoroutineScope()
        val here = discs[pager.currentPage.coerceIn(0, discs.size - 1)]
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(COVER + 64.dp)) {
                val side = ((maxWidth - COVER) / 2).coerceAtLeast(0.dp)
                Ring(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(70.dp).padding(horizontal = 14.dp))
                HorizontalPager(
                    pager,
                    pageSize = PageSize.Fixed(COVER),
                    contentPadding = PaddingValues(horizontal = side),
                    beyondViewportPageCount = 3,
                    // The cover stands in the ring, its foot on the ring's middle line, not on its back edge. The
                    // ring's oval runs 10.5 to 59.5 dp down its 70 dp box, which sits at the foot of this one: its
                    // middle is 229 dp down, and the 200 dp cover from 28 dp ends at 228.
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                ) { i ->
                    val d = discs[i]
                    val off = (pager.currentPage - i) + pager.currentPageOffsetFraction
                    val far = abs(off).coerceAtMost(3f)
                    Box(
                        Modifier.size(COVER)
                            .zIndex(-far)
                            .graphicsLayer {
                                cameraDistance = 14f * density
                                rotationY = (off * 42f).coerceIn(-62f, 62f)
                                // Pulled in towards the middle so the turned covers stack up against the one in front.
                                translationX = off * size.width * 0.42f
                                val s = 1f - 0.16f * far.coerceAtMost(2f)
                                scaleX = s
                                scaleY = s
                                alpha = 1f - 0.22f * far
                            }
                            .then(
                                if (far < 0.5f)
                                    Modifier.border(
                                        2.dp,
                                        K.KueBlue.copy(alpha = 0.8f),
                                        RoundedCornerShape(if (d.round) COVER / 2 else 16.dp),
                                    )
                                else Modifier
                            )
                            .clickable(onClickLabel = d.title) {
                                if (i == pager.currentPage) d.open() else scope.launch { pager.animateScrollToPage(i) }
                            }
                    ) {
                        Ui.Cover(
                            d.cover(),
                            Modifier.fillMaxSize(),
                            corner = 16.dp,
                            glyphSize = 72.dp,
                            glyph = d.glyph,
                            round = d.round,
                        )
                    }
                }
                // A step either way, for when the wheel is long.
                Step(
                    KueSettings.Icons.CHEVRON,
                    "Previous",
                    true,
                    Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
                ) {
                    scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) }
                }
                Step(
                    KueSettings.Icons.CHEVRON,
                    "Next",
                    false,
                    Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
                ) {
                    scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(discs.size - 1)) }
                }
            }
            Spacer(Modifier.height(10.dp))
            // The name takes the same room on every disc, up to two lines of name and two under it, so the bar and the
            // buttons below stay put while the wheel turns.
            val nameRoom =
                with(LocalDensity.current) {
                    TextUnit((2 * 30 + 2 * 22).toFloat(), TextUnitType.Sp).toDp()
                }
            Row(
                Modifier.fillMaxWidth().height(nameRoom).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(40.dp))
                Column(
                    Modifier.weight(1f).wrapContentHeight(unbounded = true),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Ui.Words(here.title, 20, bold = true, centre = true)
                    if (here.below.isNotEmpty()) Ui.Words(here.below, 15, K.Soft, centre = true)
                }
                val more = here.more
                if (more != null)
                    Box(
                        Modifier.size(40.dp)
                            .clip(CircleShape)
                            .clickable(onClickLabel = "Everything you can do with it", onClick = more),
                        contentAlignment = Alignment.Center,
                    ) {
                        KueSettings.Icon(MoreIcons.MORE_ACROSS, 22.dp, K.Soft, 2f, filled = true)
                    }
                else Spacer(Modifier.width(40.dp))
            }
            Spacer(Modifier.height(10.dp))
            // How far along the wheel: a thin bar, as long lists have too many for dots.
            Front.Progress(if (discs.size > 1) pager.currentPage / (discs.size - 1f) else 1f, Modifier.width(120.dp))
            Spacer(Modifier.height(16.dp))
            val favs = Sync.favouriteIds()
            val songsHere = remember(here.key, Scanner.view) { here.songs() }
            val allFav = songsHere.isNotEmpty() && songsHere.all { it.id in favs }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Yellow while it is on for what is on the wheel: this one's songs playing, shuffled or on repeat.
                // Tapped while yellow, it goes off and the song carries on.
                val ids = remember(songsHere) { songsHere.map { it.id }.toSet() }
                val playingThis = Playing.currentId in ids
                val shuffling = playingThis && Playing.shuffle
                val repeating = playingThis && Playing.repeat != Player.REPEAT_MODE_OFF
                Button(Glyph.SHUFFLE, null, if (shuffling) "Shuffle off" else "Shuffle", on = shuffling) {
                    if (shuffling) Playing.flipShuffle()
                    else {
                        Playing.play(songsHere, 0, shuffled = true)
                        go(Screen.NowPlaying)
                    }
                }
                Button(Glyph.REPEAT, null, if (repeating) "Repeat off" else "Play on repeat", on = repeating) {
                    if (repeating) Playing.repeatOff()
                    else {
                        Playing.playOnRepeat(songsHere)
                        go(Screen.NowPlaying)
                    }
                }
                Box(
                    Modifier.size(68.dp).clip(CircleShape).clickable(onClickLabel = "Play") {
                        Playing.play(songsHere, 0)
                        go(Screen.NowPlaying)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Sign(Glyph.PLAY, 44.dp, K.Accent)
                }
                Button(null, MoreIcons.CHAPTERS, "Its songs", onClick = here.open)
                Button(
                    null,
                    KueSettings.Icons.STAR,
                    if (allFav) "Take its songs out of Favourites" else "Add its songs to Favourites",
                    on = allFav,
                ) {
                    for (t in songsHere) if ((t.id in favs) == allFav) Sync.flipFavourite(t.id)
                }
            }
        }
    }

    /** One of the buttons under the wheel: a drawn sign or a drawn icon, no circle round it; yellow when [on]. */
    @Composable
    private fun Button(glyph: Glyph?, icon: String?, label: String, on: Boolean = false, onClick: () -> Unit) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (glyph != null) Sign(glyph, 26.dp, if (on) K.Accent else K.Ink)
            if (icon != null) KueSettings.Icon(icon, 26.dp, if (on) K.Accent else K.Ink, 2f, filled = on)
        }
    }

    @Composable
    private fun Step(icon: String, label: String, back: Boolean, modifier: Modifier, onClick: () -> Unit) {
        Box(
            modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(K.Panel.copy(alpha = 0.85f))
                .border(1.dp, K.Edge, CircleShape)
                .clickable(onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.graphicsLayer { rotationZ = if (back) 180f else 0f }) {
                KueSettings.Icon(icon, 18.dp, K.Ink, 2.2f)
            }
        }
    }

    /** The glowing ring the covers stand on: a dark platform with a cyan edge and a soft glow round it. */
    @Composable
    private fun Ring(modifier: Modifier) {
        Canvas(modifier) {
            val top = Offset(0f, size.height * 0.15f)
            val oval = Size(size.width, size.height * 0.7f)
            drawOval(Brush.verticalGradient(listOf(K.Raised.copy(alpha = 0.9f), K.Page)), top, oval)
            for (k in 4 downTo 1) drawOval(
                K.KueBlue.copy(alpha = 0.06f * (5 - k)),
                top,
                oval,
                style = Stroke(width = k * 6f),
            )
            drawOval(K.KueBlue, top, oval, style = Stroke(width = 3f))
        }
    }
}
