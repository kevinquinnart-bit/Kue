// v2026.12.31.4
package art.kquinn.kuesounds

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import art.kquinn.kuesounds.KueSettings.field
import art.kquinn.kuesounds.KueSettings.surface
import coil3.compose.AsyncImage
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Drawn icons for KueSounds' newer parts, in the same 24-square line style as KueSettings.Icons. */
object MoreIcons {
    /**
     * The second More sign: three dots across, on rows, covers and section headings. A page's own menu, at its top,
     * keeps the three dots down (KueSettings.Icons.MORE).
     */
    const val MORE_ACROSS =
        "M4.6 12a1.4 1.4 0 1 1 2.8 0 1.4 1.4 0 0 1-2.8 0zM10.6 12a1.4 1.4 0 1 1 2.8 0 1.4 1.4 0 0 1-2.8 0zM16.6 12a1.4 1.4 0 1 1 2.8 0 1.4 1.4 0 0 1-2.8 0z"

    /** Scissors, for making a clip. */
    const val SCISSORS =
        "M6 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM8.1 7.6L20 18M8.1 16.4L20 6"
    /** A tree: round crown, trunk and two branches, for Forest. */
    const val TREE =
        "M12 3.5a4.5 4.5 0 0 1 4.3 3.2A3.8 3.8 0 0 1 16 14H8a3.8 3.8 0 0 1-.3-7.3A4.5 4.5 0 0 1 12 3.5zM12 21v-9M12 16.5l-2.5-2.5M12 15l2.5-2.5M8.5 21h7"
    /** A desk fan: the round guard, three blades round the middle and its stand. */
    const val FAN =
        "M5 10a7 7 0 1 0 14 0a7 7 0 1 0-14 0M12 10c-.5-3 1.5-4.5 3-3.5s.5 3-3 3.5zM12 10c2.6 1.5 2.3 4 .6 4.5s-2.6-1.5-.6-4.5zM12 10c-2.5 1.6-4.6.3-4.3-1.5s2.8-1.7 4.3 1.5zM12 17v3.5M8.5 21h7"
    /** A singing bowl with its striker, and the ring of its sound. */
    const val BOWL =
        "M3.5 12h17a8.5 8.5 0 0 1-17 0zM9 20.5h6M13.5 10.5l6-7M2.5 7c1-1 1-2.5 0-3.5M21.5 13c1 1 1 2.5 0 3.5"
    const val BOOK =
        "M12 6.5C10 5 7 4.5 3.5 5v13c3.5-.5 6.5 0 8.5 1.5 2-1.5 5-2 8.5-1.5V5c-3.5-.5-6.5 0-8.5 1.5zM12 6.5v13"
    const val CHART = "M4 20h16M7 20v-6M12 20V7M17 20v-10"
    const val MOON = "M19 14.5A7.5 7.5 0 0 1 9.5 5a7.5 7.5 0 1 0 9.5 9.5zM17 3.5v3M15.5 5h3"
    const val LEAF = "M5 19c0-8 5-13 14-14-1 9-6 14-14 14zM5 19l7-7"
    const val WAVES = "M3 9c2-2 4-2 6 0s4 2 6 0 4-2 6 0M3 15c2-2 4-2 6 0s4 2 6 0 4-2 6 0"
    const val FOCUS = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 12.6v-1.2"
    const val ALARM = "M12 21a7.5 7.5 0 1 0 0-15 7.5 7.5 0 0 0 0 15zM12 10v3.8l2.5 2M4 6.5l3-2.5M20 6.5l-3-2.5"
    const val CAR = "M4 16v-4l2.2-5h11.6L20 12v4zM4 12h16M6 16v3h2.5v-3M15.5 16v3H18v-3M7.5 14h1M15.5 14h1"
    const val FIND_WORDS = "M4 5h12M4 9.5h8M4 14h4M15 19a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM17.6 17.6L21 21"
    const val HEADPHONES = "M4 15v-3a8 8 0 0 1 16 0v3M4 15h3.5v5H4zM16.5 15H20v5h-3.5z"
    const val BOOKMARK = "M7 4h10v16l-5-4-5 4z"
    const val HISTORY = "M4 12a8 8 0 1 0 2.4-5.7M4 4v4h4M12 8v4.5l3 2"
    const val DOWNLOAD = "M12 4v11M7.5 10.5L12 15l4.5-4.5M5 20h14"
    const val SPEED = "M4.5 16a8 8 0 1 1 15 0M12 15l4-5M12 15.5v.01"
    const val CHAPTERS = "M4 6h2M9 6h11M4 12h2M9 12h11M4 18h2M9 18h11"
    const val TEXT = "M4 19L9 5l5 14M6 14h6M15 19l3-8 3 8M16 17h4"
    const val READ_ALOUD = "M4 9h4l5-4v14l-5-4H4zM16.5 9a4 4 0 0 1 0 6M19 6.5a7.5 7.5 0 0 1 0 11"
    const val SUN =
        "M12 16.5a4.5 4.5 0 1 0 0-9 4.5 4.5 0 0 0 0 9zM12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"
    const val BELL = "M6 17V11a6 6 0 0 1 12 0v6l1.5 2h-15zM10 21h4"
    const val RAIN = "M7 14a4 4 0 0 1-.5-8A5.5 5.5 0 0 1 17 6.5a3.8 3.8 0 0 1 .5 7.5zM8 17l-1 3M12 17l-1 3M16 17l-1 3"
    const val FIRE =
        "M12 21c-3.6 0-6-2.4-6-5.6 0-3.2 2.5-4.6 3.4-8.4 1.9 1.4 2.4 3 2.4 4.5 1-.6 1.6-1.6 1.8-3 2 1.6 2.4 4.3 2.4 6.9 0 3.2-2.4 5.6-6 5.6z"
    const val WIND = "M3 8h11a2.5 2.5 0 1 0-2.5-2.5M3 12h15a2.5 2.5 0 1 1-2.5 2.5M3 16h8a2.5 2.5 0 1 1-2.5 2.5"
    const val BIRD = "M4 13c3 0 5-2 6-5 1.5 3 4 4.5 7 4.5l3-2-1 3c-1.5 3.5-5 5.5-9 5.5H6zM15 9.5h.01"
    const val FOLDER = "M3 6h6l2 2h10v11H3z"
    /** Where music is kept online: a cloud. */
    const val CLOUD = "M7 18.5a4 4 0 0 1-.6-8A5.5 5.5 0 0 1 17 9a4.2 4.2 0 0 1 .5 9.5z"
    /** Discover on the welcome screen: a compass. */
    const val COMPASS = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM15.8 8.2l-2.1 5.5-5.5 2.1 2.1-5.5z"
    /** Experience on the welcome screen: a four-point sparkle and a small one. */
    const val SPARKLE =
        "M11 3.5l1.9 5.1 5.1 1.9-5.1 1.9-1.9 5.1-1.9-5.1L4 10.5l5.1-1.9zM18 15l.8 2.2 2.2.8-2.2.8L18 21l-.8-2.2-2.2-.8 2.2-.8z"
    const val NOISE = "M3 12h2l1.5-5 2 10 2-12 2 14 2-11 2 8 1.5-4H21"
}

/**
 * KueSounds' front page: a "carry on" card that swipes between what is playing, a podcast part-heard and the last song
 * played, then the app in three parts. Listen: music, albums, playlists, radio, podcasts and books. Discover: naming a
 * song, finding songs by their words, what you play most, Spotify and YouTube. Experience: sleep and relaxing sounds,
 * the sound profiles and the other sound tools. Settings last.
 */
object Front {
    /**
     * One box on the front page: its icon, name, the line under it, and where it goes. [art] is what it shows behind
     * its words: covers from your own music, a show's or a book's picture. With none, the box is drawn in the Kue
     * colours with its icon large behind the words.
     */
    class Spot(
        val name: String,
        val icon: String,
        val line: String,
        val warn: Boolean = false,
        val art: List<Any> = emptyList(),
        val go: () -> Unit,
    )

    /**
     * One card in Recently played: a song, an episode or a book, what it is ([tag], with its icon), and when it was
     * played.
     */
    class Recent(
        val art: Any?,
        val title: String,
        val below: String,
        val tagIcon: String,
        val tag: String,
        val at: Long,
        val play: () -> Unit,
    )

    private val look
        get() = Ui.look

    /**
     * The front page, phone first: the carry-on card large at the top, a row of small pills for the parts of KueSounds
     * (not big boxes), then rows that scroll sideways, two and a half covers showing so it is plain they scroll: what
     * you played lately, mixes made from your music, and sounds to relax to. The tools used now and then (Name that
     * song, Car mode, Wake-up music and the rest) are in the ⋮ at the top.
     */
    @Composable
    fun Page(pills: List<Spot>, recent: List<Recent>, mixes: List<Smart.Mix>, relax: List<Spot>, go: (Screen) -> Unit) {
        val since = remember { System.currentTimeMillis() }
        // The part of KueSounds the card at the top is from: its button is the yellow one. "" until the card is up.
        var part by remember { mutableStateOf("") }
        // Relax and unwind stays in view at the foot of the page while the rest scrolls above it.
        Column(Modifier.fillMaxSize()) {
            Column(
                // A fresh scroll each time, so coming back from a song, mix or sound lands at the top; room at the
                // bottom so the last row's boxes are never under anything.
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(remember { ScrollState(0) })
                    .padding(top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Not signed in to anything: where to bring music in from, first thing.
                if (!Ui.signedIn) Box(Modifier.padding(horizontal = 16.dp)) { Ui.AddMusic() }
                Box(with(Motion) { Modifier.arriving(0, since) }) {
                    CarryOn(go, pills) { part = it }
                }
                Pills(pills, part, since)
                if (recent.isNotEmpty()) {
                    Box(with(Motion) { Modifier.arriving(2, since) }.padding(horizontal = 16.dp)) {
                        Heading("Recently played", "Pick up where you left off", "See all") { go(Screen.Recent) }
                    }
                    CoverRow(recent.size, since) { i, w ->
                        val r = recent[i]
                        Cover(r.art, r.title, r.below, w, r.tagIcon, tag = r.tag, onClick = r.play)
                    }
                }
                if (mixes.isNotEmpty()) {
                    Box(with(Motion) { Modifier.arriving(4, since) }.padding(horizontal = 16.dp)) {
                        Heading("Made from your music", "Mixes from what you play")
                    }
                    CoverRow(mixes.size, since) { i, w ->
                        val m = mixes[i]
                        Cover(
                            m.songs.firstNotNullOfOrNull { Scanner.coverOf(it) },
                            m.name,
                            m.below,
                            w,
                            KueSettings.Icons.PLAYLIST,
                            tag = "Mix",
                        ) {
                            Playing.play(m.songs, 0, shuffled = true)
                            go(Screen.NowPlaying)
                        }
                    }
                }
            }
            // The four ways to relax side by side, none hidden off the edge, held in view under the scrolling rows.
            // Kept short, so Recently played shows whole above it.
            if (relax.isNotEmpty())
                Column(
                    Modifier.fillMaxWidth().background(K.Page).padding(bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(K.Edge))
                    // No heading or See all over the four. Round signs with their names, no boxes.
                    Box(Modifier.fillMaxWidth()) {
                        // 2 dp of the row, 4 of the sign and half its 48.
                        Waves(relax.size, 30.dp, Modifier.matchParentSize())
                        val size = oneSize(relax.map { it.name }, share(relax.size))
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            relax.forEachIndexed { i, sp -> Box(Modifier.weight(1f)) { Stone(sp, i, size) } }
                        }
                    }
                }
        }
    }

    /**
     * Everything played lately: songs, episodes and books, newest first, under Today, Yesterday and the days before,
     * with a choice of All, Songs, Podcasts or Books. Rows arrive one after another as the page opens (the motion
     * library's no. 13).
     */
    @Composable
    fun RecentPage(all: List<Recent>, back: () -> Unit) {
        val since = remember { System.currentTimeMillis() }
        var kind by remember { mutableStateOf("All") }
        val shown =
            remember(all, kind) {
                when (kind) {
                    "Songs" -> all.filter { it.tag == "Song" }
                    "Podcasts" -> all.filter { it.tag == "Podcast" }
                    "Books" -> all.filter { it.tag == "Book" || it.tag == "Audiobook" }
                    else -> all
                }
            }
        val day = { at: Long ->
            val zone = ZoneId.systemDefault()
            val d = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
            val today = LocalDate.now(zone)
            when {
                d == today -> "Today"
                d == today.minusDays(1) -> "Yesterday"
                d.isAfter(today.minusDays(7)) -> d.format(DateTimeFormatter.ofPattern("EEEE"))
                d.year == today.year -> d.format(DateTimeFormatter.ofPattern("d MMMM"))
                else -> d.format(DateTimeFormatter.ofPattern("d MMMM yyyy"))
            }
        }
        val time = { at: Long ->
            Instant.ofEpochMilli(at)
                .atZone(ZoneId.systemDefault())
                .toLocalTime()
                .format(DateTimeFormatter.ofPattern("HH:mm"))
        }
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop("Recently played", "", back)
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Motion.SlidingChips(listOf("All", "Songs", "Podcasts", "Books"), kind, look) { kind = it }
            }
            if (shown.isEmpty()) Ui.Words("Nothing played here yet.", 15, K.Soft, modifier = Modifier.padding(16.dp))
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding =
                    PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 90.dp,
                    ),
            ) {
                var lastDay = ""
                shown.forEachIndexed { i, r ->
                    val d = day(r.at)
                    if (d != lastDay) {
                        lastDay = d
                        item(key = "day:" + d + i) {
                            Ui.Words(
                                d,
                                13,
                                K.Accent,
                                bold = true,
                                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                            )
                        }
                    }
                    item(key = "r:" + i + r.title) {
                        Row(
                            with(Motion) { Modifier.arriving(minOf(i, 12), since) }
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClickLabel = r.title, onClick = r.play)
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(K.Raised),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (r.art != null)
                                    AsyncImage(
                                        model = r.art,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                else KueSettings.Icon(r.tagIcon, 24.dp, K.KueBlue, SongIcons.lineFor(r.tagIcon, 1.8f))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Ui.Words(r.title, 15, bold = true)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    KueSettings.Icon(
                                        r.tagIcon,
                                        12.dp,
                                        if (r.tagIcon == KueSettings.Icons.MUSIC) K.Accent else K.KueBlue,
                                        SongIcons.lineFor(r.tagIcon, 2f),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Ui.Words(
                                        listOf(r.below, r.tag).filter { it.isNotEmpty() }.joinToString(" · "),
                                        12,
                                        K.Soft,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            if (r.at > 0) Ui.Words(time(r.at), 12, K.Soft, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
    }

    /**
     * One relax choice, in the app's own look rather than stones: the sign in a round raised button, as on the player
     * and the episode page, and its name under it; no box. From the motion library: it pops in with a small bounce, a
     * soft glow breathes round it, each in its own time, and it squashes under the finger. All still when the phone is
     * set to Remove animations.
     */
    @Composable
    private fun Stone(sp: Spot, index: Int, size: TextUnit) =
        RoundSign(sp.name, sp.icon, index, fit = size, onClick = sp.go)

    /**
     * A round raised sign with its name under it. [circle] is its size and [words] the name's, or [fit], the one for
     * its row (see [oneSize]); [wait] how long before the first pops in; [art] a picture to fill it instead of the
     * sign.
     */
    @Composable
    internal fun RoundSign(
        name: String,
        icon: String,
        index: Int,
        circle: Dp = 48.dp,
        words: Int = 12,
        fit: TextUnit = words.sp,
        wait: Long = 380L,
        art: Any? = null,
        onClick: () -> Unit,
    ) {
        val still = Motion.still()
        val arrive = remember { Animatable(if (still) 1f else 0f) }
        LaunchedEffect(Unit) {
            if (!still) {
                delay(wait + index * (if (wait < 100L) 45L else 90L))
                arrive.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 380f))
            }
        }
        // Looked at only as the glow is drawn, so that nothing else of the sign is made again for each step of it.
        val glow =
            if (still) null
            else
                rememberInfiniteTransition(label = "breath")
                    .animateFloat(
                        0f,
                        1f,
                        infiniteRepeatable(
                            tween<Float>(
                                Motion.BREATHE,
                                easing = FastOutSlowInEasing,
                            ),
                            RepeatMode.Reverse,
                            StartOffset(index * 600),
                        ),
                        label = "glow",
                    )
        val press = remember { MutableInteractionSource() }
        Column(
            Modifier.fillMaxWidth()
                .graphicsLayer {
                    val a = arrive.value
                    scaleX = a
                    scaleY = a
                    alpha = a.coerceIn(0f, 1f)
                }
                .clickable(interactionSource = press, indication = null, onClickLabel = name, onClick = onClick)
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                with(KueMotion) { Modifier.dips(press, 0.9f) }
                    .size(circle)
                    .drawBehind {
                        // The breathing glow, then the raised circle lit a little from the top.
                        val breath = glow?.value ?: 0f
                        drawCircle(
                            K.KueBlue.copy(alpha = 0.10f + breath * 0.14f),
                            radius = size.minDimension / 2 + (2f + breath * 4f) * density,
                        )
                        drawCircle(K.Page, radius = size.minDimension / 2 + 2f * density)
                        drawCircle(
                            Brush.verticalGradient(listOf(K.Raised.copy(alpha = 1f), K.Panel.copy(alpha = 1f))),
                            radius = size.minDimension / 2,
                        )
                        drawCircle(
                            K.Edge,
                            radius = size.minDimension / 2 - 0.5f * density,
                            style = Stroke(width = 1f * density),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (art != null)
                    AsyncImage(
                        model = art,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().padding(2.dp).clip(CircleShape),
                    )
                else KueSettings.Icon(icon, circle * 0.5f, K.KueBlue, SongIcons.lineFor(icon, 1.8f))
            }
            // One line, shrinking to fit.
            BasicText(
                Ui.noEmoji(name),
                maxLines = 1,
                softWrap = false,
                style =
                    TextStyle(
                        color = K.Ink,
                        fontFamily = K.Poppins,
                        fontWeight = FontWeight.SemiBold,
                    ),
                autoSize =
                    TextAutoSize.StepBased(
                        minFontSize = least(),
                        maxFontSize = fit,
                        stepSize = 0.5.sp,
                    ),
            )
        }
    }

    /**
     * A heading on the front page: the name in bold, a short line under it in grey, and "See all" in yellow on the
     * right when there is more to see.
     */
    @Composable
    private fun Heading(title: String, below: String, more: String = "", onMore: () -> Unit = {}) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Ui.Words(title, 17, bold = true)
                Ui.Words(below, 12, K.Soft)
            }
            if (more.isNotEmpty())
                Ui.Words(
                    more,
                    15,
                    K.Accent,
                    bold = true,
                    modifier =
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .clickable(onClickLabel = more + ": " + title, onClick = onMore)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                )
        }
    }

    /**
     * The parts of KueSounds as small pills, all the same size and all in view, no scrolling and no counts: the sign
     * over its name. The one the card above is from ([part]) is yellow, and the yellow slides along to the next as the
     * cards turn.
     */
    @Composable
    private fun Pills(pills: List<Spot>, part: String, since: Long) {
        val size = oneSize(pills.map { it.name }, share(pills.size) - 10.dp)
        val at = pills.indexOfFirst { it.name == part }
        val still = Motion.still()
        // Where the yellow is, in buttons along, and how strong: gone when the card is from none of them.
        val place = remember { Animatable(0f) }
        val strength = remember { Animatable(0f) }
        LaunchedEffect(at) {
            if (at < 0) {
                if (still) strength.snapTo(0f) else strength.animateTo(0f, tween(KueMotion.SLIDE))
                return@LaunchedEffect
            }
            // Round from the last button to the first, or back, it goes out and comes up there: no run along them all.
            if (!still && strength.value > 0f && abs(place.value - at) > pills.size - 1.5f)
                strength.animateTo(0f, tween(KueMotion.SWAP))
            // From nowhere it comes up in its place; from another button it slides.
            if (still || strength.value == 0f) place.snapTo(at.toFloat())
            launch { if (still) strength.snapTo(1f) else strength.animateTo(1f, tween(KueMotion.SLIDE)) }
            if (!still) place.animateTo(at.toFloat(), tween(KueMotion.SLIDE, easing = FastOutSlowInEasing))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pills.forEachIndexed { i, sp ->
                // How much of the yellow is on this one.
                val lit = (1f - abs(place.value - i)).coerceIn(0f, 1f) * strength.value
                val sign = lerp(K.KueBlue, K.Page, lit)
                val shape = RoundedCornerShape(16.dp)
                Column(
                    with(Motion) { Modifier.arriving(1 + i, since) }
                        .weight(1f)
                        .height(44.dp)
                        .clip(shape)
                        .background(K.Raised)
                        .drawBehind {
                            if (lit > 0f)
                                drawRoundRect(
                                    K.Accent.copy(alpha = strength.value),
                                    Offset((place.value - i) * (this.size.width + 8.dp.toPx()), 0f),
                                    this.size,
                                    CornerRadius(16.dp.toPx()),
                                )
                        }
                        .border(1.dp, lerp(K.Edge, K.Accent, lit), shape)
                        .clickable(onClickLabel = sp.name, onClick = sp.go)
                        .padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    KueSettings.Icon(sp.icon, 17.dp, sign, SongIcons.lineFor(sp.icon, 2f))
                    BasicText(
                        sp.name,
                        maxLines = 1,
                        softWrap = false,
                        style =
                            TextStyle(
                                color = lerp(K.Ink, K.Page, lit),
                                fontSize = size,
                                fontFamily = K.Poppins,
                                fontWeight = FontWeight.SemiBold,
                            ),
                    )
                }
            }
        }
    }

    /**
     * What joins the relax signs: three thin strands from edge to edge behind the signs, rolling slowly like water and
     * swelling between one sign and the next like a sound wave, so each seems to ring out to its neighbour. Still when
     * the phone is set to Remove animations. [middle] is how far down the signs' middles are; [count] how many signs.
     */
    @Composable
    private fun Waves(count: Int, middle: Dp, modifier: Modifier) {
        val roll =
            if (Motion.still()) remember { mutableStateOf(0.6f) }
            else
                rememberInfiniteTransition(label = "waves")
                    .animateFloat(
                        0f,
                        6.2832f,
                        infiniteRepeatable(
                            tween<Float>(
                                Motion.RIPPLE,
                                easing = LinearEasing,
                            )
                        ),
                        label = "roll",
                    )
        val colour = K.KueBlue
        Canvas(modifier) {
            // The signs' middles, as the row under lays them out: 16 dp either side, 8 dp between.
            val edge = 16.dp.toPx()
            val gap = 8.dp.toPx()
            val each = (size.width - edge * 2 - gap * (count - 1)) / count
            val step = each + gap
            val first = edge + each / 2
            val y0 = middle.toPx()
            val bit = 2.dp.toPx()
            // Strand: how tall, how many ripples from one sign to the next, which way and how fast it rolls (a whole
            // number, so it joins up with itself), how bright and how thick.
            for (st in
                listOf(
                    floatArrayOf(9f, 1f, 1f, 0.85f, 2f),
                    floatArrayOf(7f, 2f, -1f, 0.45f, 1.5f),
                    floatArrayOf(5f, 3f, 2f, 0.28f, 1f),
                )) {
                val path = Path()
                var x = 0f
                while (x <= size.width + bit) {
                    val along = (x - first) / step * 3.1416f
                    // Quiet at each sign, loudest half way to the next.
                    val swell = 0.25f + 0.75f * abs(sin(along))
                    val y = y0 + st[0].dp.toPx() * swell * sin(along * 2f * st[1] - roll.value * st[2])
                    if (x == 0f) path.moveTo(x, y) else path.lineTo(x, y)
                    x += bit
                }
                drawPath(
                    path,
                    colour.copy(alpha = st[3]),
                    style =
                        Stroke(
                            width = st[4].dp.toPx(),
                            cap = StrokeCap.Round,
                        ),
                )
            }
        }
    }

    /** A row of [n] cards that scrolls sideways, each two-fifths of the width, so two and a half show. */
    @Composable
    private fun CoverRow(n: Int, since: Long, card: @Composable (Int, Dp) -> Unit) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = (maxWidth - 32.dp - 16.dp) / 2.5f
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(n) { i -> Box(with(Motion) { Modifier.arriving(3 + i, since) }) { card(i, w) } }
            }
        }
    }

    /** The smallest a name shrinks to: 10 as seen on the screen, whatever text size the phone is set to. */
    @Composable private fun least() = with(LocalDensity.current) { 10.dp.toSp() }

    /**
     * One size for a row of [names], so none is bigger than its neighbours: [most], or what lets the longest fit [room]
     * on one line.
     */
    @Composable
    internal fun oneSize(names: List<String>, room: Dp, most: Int = 12): TextUnit {
        val measure = rememberTextMeasurer()
        val density = LocalDensity.current
        val style =
            TextStyle(
                fontFamily = K.Poppins,
                fontWeight = FontWeight.SemiBold,
                fontSize = most.sp,
            )
        return remember(names, room, density) {
            val widest = names.maxOf { measure.measure(it, style, softWrap = false, maxLines = 1).size.width }
            val share = with(density) { room.toPx() } / widest
            (floor(most * minOf(1f, share) * 2) / 2).sp
        }
    }

    /** How wide each of [count] things is in a row across the page: 16 at the sides, 8 between. */
    @Composable
    internal fun share(count: Int): Dp =
        (LocalConfiguration.current.screenWidthDp.dp - 32.dp - 8.dp * (count - 1)) / count

    /**
     * One card: the cover square, the name in bold and the line under it. [short] cards have no picture, just the icon.
     */
    @Composable
    private fun Cover(
        art: Any?,
        title: String,
        below: String,
        w: Dp,
        icon: String,
        short: Boolean = false,
        tag: String = "",
        onClick: () -> Unit,
    ) {
        Column(
            Modifier.width(w)
                .surface(Ui.look, RoundedCornerShape(12.dp))
                .clickable(onClickLabel = title, onClick = onClick)
        ) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(if (short) 1.6f else 1f).background(K.Raised),
                contentAlignment = Alignment.Center,
            ) {
                if (art != null)
                    AsyncImage(
                        model = art,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                else KueSettings.Icon(icon, if (short) 34.dp else 44.dp, K.KueBlue, SongIcons.lineFor(icon, 1.8f))
                // The play button in the cover's bottom right corner, a ring round it.
                if (!short)
                    Box(
                        Modifier.align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(K.Page.copy(alpha = 0.7f))
                            .border(1.dp, K.Ink.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Sign(Glyph.PLAY, 14.dp, K.Ink)
                    }
            }
            // One height for every card in the row, growing with the text size: the name in up to three lines, who it
            // is by straight under it, and what it is at the foot.
            val tall = with(LocalDensity.current) { 90.sp.toDp() }
            Column(Modifier.fillMaxWidth().height(tall).padding(horizontal = 10.dp, vertical = 6.dp)) {
                Column(Modifier.weight(1f)) {
                    BasicText(
                        Ui.noEmoji(title),
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        maxLines = 3,
                        style =
                            TextStyle(
                                color = K.Ink,
                                fontFamily = K.Poppins,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 1.2.em,
                            ),
                        autoSize =
                            TextAutoSize.StepBased(
                                minFontSize = 10.sp,
                                maxFontSize = 12.sp,
                                stepSize = 1.sp,
                            ),
                    )
                    if (below.isNotEmpty()) Ui.Words(below, 12, K.Soft, slide = true)
                }
                // What it is: Song, Podcast, Audiobook, Mix, with its icon.
                if (tag.isNotEmpty())
                    Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        KueSettings.Icon(
                            icon,
                            13.dp,
                            if (icon == KueSettings.Icons.MUSIC || icon == KueSettings.Icons.PLAYLIST) K.Accent
                            else K.KueBlue,
                            SongIcons.lineFor(icon, 2f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Ui.Words(tag, 12, K.Soft)
                    }
            }
        }
    }

    /**
     * The bar along the bottom belongs to the part you are in: in Music, Music's own parts; in Podcasts, the podcast
     * lists; in Radio, its lists of stations; on the front page and elsewhere, no bar. [area] is the part, [at] what is
     * showing, [want] what was tapped.
     */
    object Nav {
        /** Whether the bar is on screen, so menus stop above it. */
        var bar by mutableStateOf(false)
        var area by mutableStateOf("")
        var at by mutableStateOf("")
        var want by mutableStateOf<String?>(null)
    }

    /** The bar's places for each part: (what it asks for, its name, its icon). */
    private fun places(area: String): List<Triple<String, String, String>> =
        when (area) {
            "music" ->
                listOf(
                    Triple("tab:SONGS", "Songs", KueSettings.Icons.MUSIC),
                    Triple("tab:ALBUMS", "Albums", SongIcons.ALBUM),
                    Triple("tab:ARTISTS", "Artists", KueSettings.Icons.PERSON),
                    Triple("tab:PLAYLISTS", "Playlists", KueSettings.Icons.PLAYLIST),
                    Triple("tab:MORE", "More", KueSettings.Icons.PARTS),
                )
            "podcasts" ->
                listOf(
                    Triple("pod:" + PodUi.SHOWS, "Shows", KueSettings.Icons.PODCAST),
                    Triple("pod:" + PodUi.QUEUE, "Queue", SongIcons.UP_NEXT),
                    Triple("pod:" + PodUi.UNPLAYED, "Unplayed", MoreIcons.HEADPHONES),
                    Triple("pod:" + PodUi.DOWNLOADS, "Downloads", MoreIcons.DOWNLOAD),
                    Triple("pod:" + PodUi.PLAYLISTS, "Playlists", KueSettings.Icons.PLAYLIST),
                )
            "radio" ->
                listOf(
                    Triple("radio:" + OnlineUi.STARS, OnlineUi.STARS, KueSettings.Icons.STAR),
                    Triple("radio:" + OnlineUi.LATELY, OnlineUi.LATELY, MoreIcons.HISTORY),
                    Triple("radio:" + OnlineUi.GENRES, OnlineUi.GENRES, KueSettings.Icons.GENRE),
                    Triple("radio:" + OnlineUi.PLACES, OnlineUi.PLACES, MoreIcons.COMPASS),
                    Triple("radio:" + OnlineUi.FIND, OnlineUi.FIND, KueSettings.Icons.SEARCH),
                )
            else -> emptyList()
        }

    /**
     * The bar along the bottom for the part showing: the one showing lit in yellow, with a line under it that slides.
     */
    @Composable
    fun BottomBar() {
        val places = places(Nav.area)
        if (places.isNotEmpty()) KueSettings.Bar(places, Nav.at, look) { Nav.want = it }
    }

    @Composable
    private fun IconSquare(icon: String, size: Dp = 42.dp) {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(K.Page.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(icon, size * 0.55f, K.Accent, SongIcons.lineFor(icon, 2f))
        }
    }

    /**
     * One card for each of the [buttons], in their order: the first of [cards] from its part, or [plain] when there is
     * none.
     */
    internal fun <T> onePerButton(
        cards: List<T>,
        buttons: List<String>,
        part: (T) -> String,
        plain: (String) -> T,
    ): List<T> = buttons.map { b -> cards.firstOrNull { part(it) == b } ?: plain(b) }

    /** One card of the carry-on strip. */
    private class Card(
        val label: String,
        val title: String,
        val below: String,
        val art: Any?,
        val progress: () -> Float,
        val icon: String,
        /** The part of KueSounds it is from, by the name on its button on the front page. */
        val part: String,
        /**
         * The yellow button on the card, where it does something other than a tap on the card: play or pause, play the
         * album.
         */
        val play: (() -> Unit)? = null,
        val playGlyph: Glyph = Glyph.PLAY,
        /** What is playing now: back and on buttons either side of the play button, and the times under the bar. */
        val now: Boolean = false,
        /** Whether it has something to play, and so the yellow button; without, a tap opens its part. */
        val plays: Boolean = true,
        val go: () -> Unit,
    )

    /** How many times round the cards can be turned, either way, before they stop: more than anyone would. */
    private const val ROUNDS = 1_000

    /** The part of KueSounds that what is playing now belongs to, by the name on its button on the front page. */
    private fun partPlaying(): String =
        when {
            Playing.isPodcast -> "Podcasts"
            Playing.isBook -> "Books"
            Playing.isRadio -> "Radio"
            Playing.isRelax -> "Relax"
            else -> "Music"
        }

    /**
     * The card at the top, turning by itself every 7 seconds: one for each of the [buttons] under it, in their order,
     * round and round, starting from what is playing. Each shows the first there is of what is playing now, what is part
     * heard or read, and what was last played or is new; with none of them, the part itself. With nothing at all in
     * KueSounds, a welcome. [onPart] is told the part the card in front is from, each time it changes.
     */
    @Composable
    fun CarryOn(go: (Screen) -> Unit, buttons: List<Spot>, onPart: (String) -> Unit) {
        val context = LocalContext.current
        val cards = ArrayList<Card>()
        if (Playing.active) {
            cards +=
                Card(
                    if (Playing.isPlaying) "Playing now" else "Paused",
                    Playing.title,
                    Playing.artist,
                    Playing.cover,
                    { 0f },
                    KueSettings.Icons.MUSIC,
                    partPlaying(),
                    play = { Playing.toggle() },
                    playGlyph = if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY,
                    now = true,
                ) {
                    go(Screen.NowPlaying)
                }
        }
        Books.inProgress().firstOrNull()?.let { b ->
            cards +=
                Card(
                    "Carry on reading or listening",
                    b.title,
                    b.author.ifEmpty { if (b.audio) "Audiobook" else "Book" },
                    Books.coverOf(b),
                    { Books.progress(b) },
                    MoreIcons.BOOK,
                    "Books",
                ) {
                    go(Screen.BookPage(b.id))
                }
        }
        val begun = remember(Podcasts.episodes) { Podcasts.inProgress().firstOrNull() }
        begun?.let { e ->
            val show = Podcasts.showOf(e)
            cards +=
                Card(
                    "Carry on listening",
                    e.title,
                    show?.title.orEmpty(),
                    e.art.ifEmpty { show?.art.orEmpty() }.ifEmpty { null },
                    {
                        if (e.durationSec > 0) (Podcasts.position(e.id) / 1000f / e.durationSec).coerceIn(0f, 1f)
                        else 0f
                    },
                    KueSettings.Icons.PODCAST,
                    "Podcasts",
                ) {
                    Playing.playEpisode(e)
                }
        }
        Audible.started().firstOrNull()?.let { b ->
            cards +=
                Card(
                    "Carry on listening",
                    b.title,
                    b.author.ifEmpty { "From Audible" },
                    b.cover.takeIf { it.isNotEmpty() },
                    { b.share },
                    MoreIcons.HEADPHONES,
                    "Books",
                    play = {
                        Audible.play(context, b)
                        go(Screen.AudiblePlayer)
                    },
                ) {
                    go(Screen.AudiblePlayer)
                }
        }
        val last = remember(Scanner.data, Playing.currentId) { Stats.lastPlayed() }
        if (last != null)
            cards +=
                Card(
                    "Last played",
                    last.title,
                    last.artist,
                    Scanner.coverOf(last),
                    { 0f },
                    KueSettings.Icons.MUSIC,
                    "Music",
                ) {
                    Playing.play(listOf(last), 0)
                    go(Screen.NowPlaying)
                }
        // A new episode of a show you follow, out in the last week and not started.
        val fresh =
            remember(Podcasts.episodes) {
                val week = System.currentTimeMillis() - 7L * 86_400_000
                Podcasts.latest(30).firstOrNull {
                    it.published >= week &&
                        !Podcasts.isPlayed(it.id) &&
                        Podcasts.position(it.id) == 0L
                }
            }
        if (fresh != null) {
            val show = Podcasts.showOf(fresh)
            cards +=
                Card(
                    "New episode",
                    fresh.title,
                    show?.title.orEmpty(),
                    fresh.art.ifEmpty { show?.art.orEmpty() }.ifEmpty { null },
                    { 0f },
                    KueSettings.Icons.PODCAST,
                    "Podcasts",
                ) {
                    Playing.playEpisode(fresh)
                    go(Screen.NowPlaying)
                }
        }
        // The album added to your Drive last.
        val newest =
            remember(Scanner.view) {
                Scanner.view.albums.maxByOrNull { al -> al.tracks.maxOfOrNull { it.modified }.orEmpty() }
            }
        if (newest != null)
            cards +=
                Card(
                    "New in your music",
                    newest.title,
                    newest.artist,
                    Scanner.artFor(newest),
                    { 0f },
                    SongIcons.ALBUM,
                    "Music",
                    play = {
                        Playing.play(newest.tracks, 0)
                        go(Screen.NowPlaying)
                    },
                ) {
                    go(Screen.AlbumPage(newest.key))
                }
        // The station you had on last, or else one of your favourites.
        val station = remember(Sync.entries) { Radio.recent().firstOrNull() ?: Radio.favourites().firstOrNull() }
        if (station != null)
            cards +=
                Card(
                    "Your radio",
                    station.name,
                    station.tags.ifBlank { "Live" },
                    station.logo.takeIf { it.startsWith("http") },
                    { 0f },
                    KueSettings.Icons.RADIO,
                    "Radio",
                ) {
                    Playing.playRadio(station)
                    go(Screen.NowPlaying)
                }
        // A mix made from your music: songs you loved and haven't heard for a while, else your most played, else a
        // decade.
        val mix by
            produceState<Smart.Mix?>(null, Scanner.view.songs.size) {
                value =
                    withContext(Dispatchers.Default) {
                        runCatching {
                            val all = Smart.mixes(Scanner.view.songs, Scanner.data, Sync.favouriteIds())
                            all.firstOrNull { it.name == "Not heard for a while" }
                                ?: all.firstOrNull { it.name == "Most played" }
                                ?: all.firstOrNull { it.name.endsWith("s") && it.name.first().isDigit() }
                        }
                            .getOrNull()
                    }
            }
        mix?.let { m ->
            cards +=
                Card(
                    "A mix for you",
                    m.name,
                    m.below,
                    m.songs.firstNotNullOfOrNull { Scanner.coverOf(it) },
                    { 0f },
                    KueSettings.Icons.PLAYLIST,
                    "Playlists",
                ) {
                    Playing.play(m.songs, 0, shuffled = true)
                    go(Screen.NowPlaying)
                }
        }
        if (cards.isEmpty()) {
            LaunchedEffect(Unit) { onPart("Music") }
            Welcome()
            return
        }
        val names = buttons.map { it.name }
        val turn =
            onePerButton(cards, names, { it.part }) { name ->
                val b = buttons.first { it.name == name }
                Card(name, PLAIN[name] ?: name, "", null, { 0f }, b.icon, name, plays = false, go = b.go)
            }
        val start = remember { if (Playing.active) names.indexOf(partPlaying()).coerceAtLeast(0) else 0 }
        Strip(turn, start) { onPart(it.part) }
    }

    /** What the card of a part says when there is nothing of it to show yet. */
    private val PLAIN =
        mapOf(
            "Music" to "Songs, albums and artists",
            "Podcasts" to "Find a podcast to follow",
            "Books" to "Audiobooks and ebooks",
            "Radio" to "Stations from all over the world",
            "Playlists" to "Your playlists, all in one place",
        )

    /** The cards of [turn] one after another, from the one at [start], round and round; [onFront] is told each. */
    @Composable
    private fun Strip(turn: List<Card>, start: Int, onFront: (Card) -> Unit) {
        val count = turn.size
        // The same few cards over and over, begun in the middle: after the last comes the first, the way they were
        // going, and not a run back past them all.
        val pager =
            rememberPagerState(if (count < 2) 0 else count * (ROUNDS / 2) + start) {
                if (count < 2) count else count * ROUNDS
            }
        val now = turn[pager.currentPage % count]
        LaunchedEffect(now.part) { onFront(now) }
        // Turns to the next card every 7 seconds; a swipe or a touch starts the wait again.
        val held by pager.interactionSource.collectIsDraggedAsState()
        // Waits on the page it has come to rest on, not the one it is passing: that one changes mid-turn, which would
        // stop the turn halfway and leave the card off centre.
        LaunchedEffect(pager.settledPage, held) {
            if (held || count < 2) return@LaunchedEffect
            delay(7_000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage(pager.settledPage + 1)
        }
        // Whatever stops a turn part-way (the cards changing, a touch), it finishes on the nearest card, centred.
        // Watched as a stream, not as keys: keyed on "is it moving", its own finishing turn would cancel itself.
        LaunchedEffect(pager) {
            snapshotFlow { pager.isScrollInProgress || held }
                .collect { busy ->
                    if (!busy && abs(pager.currentPageOffsetFraction) > 0.001f)
                        pager.animateScrollToPage(pager.currentPage)
                }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // The card in front, with the ones either side just showing and set back a little; the yellow button plays.
            androidx.compose.foundation.pager.HorizontalPager(
                pager,
                pageSpacing = 10.dp,
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) { i ->
                val c = turn[i % count]
                val away = abs((pager.currentPage - i) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                // Over a cover the words are bright whatever the theme; with none they are the page's own.
                val on = if (c.art != null) KueSettings.Dark else KueSettings.colours
                val quiet = on.ink.copy(alpha = 0.78f)
                // Every card the same size: the cover stretched across the whole card behind, darkened so the words
                // read, and the words on top. A long name gets smaller until it fits rather than growing the card or
                // being cut short.
                Box(
                    Modifier.fillMaxWidth()
                        .height(212.dp)
                        .graphicsLayer {
                            scaleY = 1f - away * 0.08f
                            alpha = 1f - away * 0.35f
                        }
                        .then(with(KueSettings) { Modifier.kueHero(look) })
                        .clickable(onClickLabel = c.title, onClick = c.go)
                ) {
                    if (c.art != null)
                        AsyncImage(
                            model = c.art,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    else
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                            KueSettings.Icon(
                                c.icon,
                                150.dp,
                                K.KueBlue.copy(alpha = 0.18f),
                                SongIcons.lineFor(c.icon, 1.2f),
                            )
                        }
                    Box(
                        Modifier.fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = if (c.art != null) 0.55f else 0f),
                                    0.45f to Color.Black.copy(alpha = if (c.art != null) 0.55f else 0f),
                                    1f to Color.Black.copy(alpha = if (c.art != null) 0.85f else 0f),
                                )
                            )
                    )
                    Column(
                        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Ui.Words(c.label, 15, on.ink, bold = true, modifier = Modifier.weight(1f))
                            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, on.accent, 2.2f)
                        }
                        BasicText(
                            c.title,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            style =
                                TextStyle(
                                    color = on.ink,
                                    fontFamily = K.Poppins,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 1.15.em,
                                ),
                            autoSize =
                                TextAutoSize.StepBased(
                                    minFontSize = 13.sp,
                                    maxFontSize = 20.sp,
                                    stepSize = 1.sp,
                                ),
                        )
                        if (c.below.isNotEmpty()) Ui.Words(c.below, 13, quiet, slide = true)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            HowFar(c, on.accent, quiet, Modifier.weight(1f))
                            Spacer(Modifier.width(10.dp))
                            val tap = c.play ?: c.go
                            if (c.now)
                                Box(
                                    Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Previous") {
                                        Playing.previous()
                                    },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Sign(Glyph.PREVIOUS, 20.dp, on.ink)
                                }
                            if (c.plays)
                                Box(
                                    Modifier.size(50.dp)
                                        .clip(CircleShape)
                                        .background(on.accent)
                                        .clickable(
                                            onClickLabel = if (c.playGlyph == Glyph.PAUSE) "Pause" else "Play",
                                            onClick = tap,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Sign(c.playGlyph, 23.dp, on.page)
                                }
                            if (c.now)
                                Box(
                                    Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Next") {
                                        Playing.next()
                                    },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Sign(Glyph.NEXT, 20.dp, on.ink)
                                }
                        }
                    }
                }
            }
            if (count > 1)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    for (i in turn.indices) {
                        val on = i == pager.currentPage % count
                        Box(
                            Modifier.padding(horizontal = 4.dp)
                                .size(width = if (on) 18.dp else 7.dp, height = 7.dp)
                                .clip(CircleShape)
                                .background(if (on) K.KueBlue else K.Soft.copy(alpha = 0.4f))
                        )
                    }
                }
        }
    }

    /** How far card [c] has got; for what is playing, with the times under it, a second at a time. */
    @Composable
    private fun HowFar(c: Card, colour: Color, quiet: Color, modifier: Modifier) {
        var at by remember { mutableLongStateOf(Playing.positionMs()) }
        if (c.now) Every(1000) { at = Playing.positionMs() }
        val f =
            if (c.now && Playing.durationMs > 0) (at.toFloat() / Playing.durationMs).coerceIn(0f, 1f) else c.progress()
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (f > 0f || c.now) Progress(f, colour = colour)
            if (c.now && Playing.durationMs > 0)
                Row {
                    Ui.Words(clock(at), 12, quiet, modifier = Modifier.weight(1f))
                    Ui.Words(clock(Playing.durationMs), 12, quiet)
                }
        }
    }

    /** How far through: a thin bar on a dark track, cyan unless [colour] says otherwise. */
    @Composable
    fun Progress(f: Float, modifier: Modifier = Modifier, colour: Color = K.KueBlue) {
        Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(K.Page.copy(alpha = 0.6f))) {
            Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(colour))
        }
    }

    private fun clock(ms: Long): String {
        val sec = (ms / 1000).coerceAtLeast(0)
        return if (sec >= 3600) String.format("%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60)
        else String.format("%d:%02d", sec / 60, sec % 60)
    }

    @Composable
    private fun Welcome() {
        Row(
            Modifier.fillMaxWidth().height(132.dp).then(with(KueSettings) { Modifier.kueHero(look) }).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Ui.Words("Your music,", 20, bold = true)
                Ui.Words("your way", 20, bold = true)
                Ui.Words("Listen · Discover · Experience", 13, K.Soft)
            }
            KueSettings.Icon(MoreIcons.HEADPHONES, 72.dp, K.Accent, 1.6f)
        }
    }

    /**
     * The top of a section's page: the header box with the back arrow, its icon, name and what is in it, and the cross.
     */
    @Composable
    fun SectionTop(
        icon: String,
        title: String,
        line: String,
        back: () -> Unit,
        header: Boolean = true,
        right: (@Composable () -> Unit)? = null,
        extra: @Composable () -> Unit = {},
    ) {
        // The one Kue page header: the name in the middle with its line under it, buttons on the right, all one pull
        // area.
        Ui.PageTop(title, line, back) {
            extra()
            right?.invoke()
        }
    }

    /** A row that goes somewhere: icon, words, chevron. No box round it. */
    @Composable
    fun LinkRow(
        icon: String,
        title: String,
        below: String = "",
        tint: Color = K.Accent,
        wide: Boolean = false,
        onClick: () -> Unit,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = title, onClick = onClick)
                .padding(horizontal = if (wide) 8.dp else 0.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(if (wide) 34.dp else 24.dp), contentAlignment = Alignment.Center) {
                KueSettings.Icon(icon, 24.dp, tint, SongIcons.lineFor(icon, 2f))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(title, 15, bold = true)
                if (below.isNotEmpty()) Ui.Words(below, 12, K.Soft)
            }
            Box(Modifier.width(if (wide) 44.dp else 16.dp), contentAlignment = Alignment.Center) {
                KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2f)
            }
        }
    }

    /**
     * A search box for the newer pages: a magnifier, the words typed, a cross to clear; Search on the keyboard runs it.
     */
    @Composable
    fun Field(text: String, hint: String, onChange: (String) -> Unit, onSearch: () -> Unit) {
        Row(
            Modifier.field(Ui.look, KueSettings.FIELD_ROW),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft, 2f)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Ui.Words(hint, 15, K.Soft)
                BasicTextField(
                    value = text,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (text.isNotEmpty())
                KueSettings.Clear(Ui.look) {
                    onChange("")
                    onSearch()
                }
            Box(
                Modifier.size(36.dp).clickable(onClickLabel = "Search", onClick = onSearch),
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Accent, 2.2f)
            }
        }
    }
}
