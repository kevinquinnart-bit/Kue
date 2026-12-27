// v2026.12.26
package art.kquinn.kuesounds

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.media3.cast.MediaRouteButton
import androidx.media3.common.Player
import art.kquinn.kuesounds.KueSettings.surface
import coil3.compose.AsyncImage
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// Playing

@Composable
internal fun Ui.MiniPlayer(open: () -> Unit) {
    var miniFraction by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            miniFraction =
                if (Playing.durationMs > 0 && !Playing.isRadio)
                    (Playing.positionMs().toFloat() / Playing.durationMs).coerceIn(0f, 1f)
                else 0f
            delay(1000)
        }
    }
    // Swipe it left or right to stop and close it; swipe up to open the player.
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(0f) }
    var rise by remember { mutableFloatStateOf(0f) }
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .graphicsLayer {
                translationX = slide.value
                alpha = 1f - (abs(slide.value) / (size.width * 1.2f)).coerceIn(0f, 0.8f)
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (abs(slide.value) > size.width * 0.35f) {
                            scope.launch {
                                slide.animateTo(if (slide.value > 0) size.width.toFloat() else -size.width.toFloat())
                                Playing.stopAll()
                                slide.snapTo(0f)
                            }
                        } else scope.launch { slide.animateTo(0f) }
                    },
                    onDragCancel = { scope.launch { slide.animateTo(0f) } },
                ) { change, dx ->
                    change.consume()
                    scope.launch { slide.snapTo(slide.value + dx) }
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(onDragStart = { rise = 0f }, onDragEnd = { if (rise < -60f) open() }) {
                    change,
                    dy ->
                    change.consume()
                    rise += dy
                }
            }
            .then(with(KueSettings) { Modifier.kueBox(look, 16.dp) })
            .drawBehind {
                // How far through, a thin cyan line along the bottom.
                val f = miniFraction
                if (f > 0f)
                    drawRect(
                        K.KueBlue,
                        topLeft = Offset(0f, size.height - 3.dp.toPx()),
                        size = Size(size.width * f, 3.dp.toPx()),
                    )
            }
            .clickable(onClick = open)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(K.Panel),
            contentAlignment = Alignment.Center,
        ) {
            val art = Playing.cover
            if (art != null)
                AsyncImage(
                    model = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            else Sign(Glyph.NOTE, 22.dp, K.Soft)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Words(Playing.title, 15, bold = true, slide = true)
            Words(
                if (Playing.problem.isNotEmpty()) Playing.problem else Playing.artist,
                13,
                if (Playing.problem.isNotEmpty()) K.Accent else K.Soft,
                slide = Playing.problem.isEmpty(),
            )
        }
        // Up next from the mini player too.
        var queueOpen by remember { mutableStateOf(false) }
        if (queueOpen)
            UpNext(
                onPlayer = {
                    queueOpen = false
                    open()
                }
            ) {
                queueOpen = false
            }
        if (!Playing.isRadio)
            Box(
                Modifier.size(44.dp).clickable(onClickLabel = "Queue") { queueOpen = true },
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(
                    KueSettings.Icons.QUEUE,
                    22.dp,
                    if (Playing.addedWaiting > 0) K.Accent else K.Soft,
                    2f,
                )
                // How many songs you put in are still to play, so the list is easy to find.
                if (Playing.addedWaiting > 0)
                    Box(
                        Modifier.align(Alignment.TopEnd)
                            .then(with(Motion) { Modifier.popIn(Playing.addedWaiting.toString()) })
                            .clip(RoundedCornerShape(8.dp))
                            .background(K.Accent)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            Playing.addedWaiting.toString(),
                            color = K.Page,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
            }
        Box(
            Modifier.size(48.dp).clickable(onClickLabel = if (Playing.isPlaying) "Pause" else "Play") {
                Playing.toggle()
            },
            contentAlignment = Alignment.Center,
        ) {
            if (Playing.buffering)
                CircularProgressIndicator(color = K.Accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            else Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 26.dp, K.Ink)
        }
    }
}

@Composable
internal fun Ui.NowPlaying(close: () -> Unit, go: (Screen) -> Unit) {
    var position by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragAt by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            if (!dragging) position = Playing.positionMs()
            delay(500)
        }
    }
    if (!Playing.active) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val duration = Playing.durationMs
    // A short line saying what a button just did, for 2 seconds.
    var said by remember { mutableStateOf("") }
    var saidCount by remember { mutableStateOf(0) }
    val say = { text: String ->
        said = text
        saidCount++
    }
    LaunchedEffect(saidCount) {
        if (said.isNotEmpty()) {
            delay(2_000)
            said = ""
        }
    }
    // The song whose full Song info was opened from the back of its cover.
    val scope = rememberCoroutineScope()
    // Pulled down anywhere it follows the finger, back to the small player.
    val page = KueMotion.page(close)
    // The song playing, as the library has it now.
    val songHere =
        remember(Playing.currentId, Scanner.data) { Scanner.data.tracks.firstOrNull { it.id == Playing.currentId } }
    // Swipe left for the next song, right for the one before, anywhere above the slider. A short drag or a flick does
    // it: the cover and the name leave the way they were pushed and the next song's come in from the other side.
    val swipes = !Playing.isRadio && !Playing.isPodcast && !Playing.isBook && !Playing.isRelax
    // Karaoke has the page to itself: the words from the top to the slider, with the play buttons under it. The
    // song's name is one small line; the rows of signs come back when karaoke is closed, by the cross on the words.
    @Suppress("UNUSED_VARIABLE") val seenSinging = PlayPrefs.changes
    val singing = swipes && PlayPrefs.lyricsOnCover
    val slide = remember { Animatable(0f) }
    val stillSwipe = Motion.still()
    var pageWide by remember { mutableFloatStateOf(1f) }
    var pageTop by remember { mutableFloatStateOf(0f) }
    var sliderTop by remember { mutableFloatStateOf(Float.MAX_VALUE) }
    var turning by remember { mutableStateOf(false) }
    val turnTo: (Int) -> Unit = turn@{ way ->
        if (turning) return@turn
        if (if (way > 0) !Playing.hasNext else !Playing.hasPrevious) {
            say(if (way > 0) "That's the last one lined up" else "That's the first one")
            scope.launch { slide.animateTo(0f) }
            return@turn
        }
        turning = true
        scope.launch {
            try {
                if (!stillSwipe) slide.animateTo(-way * pageWide, tween(KueMotion.SWAP))
                val was = Playing.currentId
                if (way > 0) Playing.next() else Playing.previousSong()
                // The next song's cover and name are there before they slide in.
                withTimeoutOrNull(600) { while (Playing.currentId == was) delay(16) }
                slide.snapTo(if (stillSwipe) 0f else way * pageWide)
            } finally {
                turning = false
            }
            slide.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 500f))
        }
    }
    Box(
        // A swipe on the cover goes to the next or the one before for episodes and chapters too, not only songs;
        // radio and sleep sounds have nothing to go to.
        Modifier.fillMaxSize()
            .pointerInput(Playing.isRadio || Playing.isRelax) {
                if (Playing.isRadio || Playing.isRelax) return@pointerInput
                val far = 28.dp.toPx()
                val flick = 350.dp.toPx()
                val speed = VelocityTracker()
                var mine = false
                detectHorizontalDragGestures(
                    // Below the slider a sideways drag is left alone: the slider and the buttons are there.
                    onDragStart = { at ->
                        mine = !turning && at.y + pageTop < sliderTop
                        speed.resetTracking()
                    },
                    onDragEnd = {
                        if (mine) {
                            val v = speed.calculateVelocity().x
                            val x = slide.value
                            when {
                                x < 0 && (x < -far || v < -flick) && v < flick -> turnTo(1)
                                x > 0 && (x > far || v > flick) && v > -flick -> turnTo(-1)
                                else -> scope.launch { slide.animateTo(0f) }
                            }
                        }
                    },
                    onDragCancel = { if (mine) scope.launch { slide.animateTo(0f) } },
                ) { change, dx ->
                    change.consume()
                    if (mine && !turning) {
                        speed.addPosition(change.uptimeMillis, change.position)
                        scope.launch { slide.snapTo(slide.value + dx) }
                    }
                }
            }
            .onGloballyPositioned {
                pageWide = it.size.width.toFloat()
                pageTop = it.positionInRoot().y
            }
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // A handle in place of the close and stop buttons. Pulling down anywhere already shrinks the player to
            // the mini player; Stop and close is in ⋯.
            Column(
                Modifier.fillMaxWidth().semantics { contentDescription = "Pull down to make the player small" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                KueSettings.Handle(page?.stretch ?: 0f, look)
            }
            // The player can't show in the pull-down: said here, with the switch to turn on.
            if (PlayerNotice.problem.isNotEmpty()) {
                val ctxN = LocalContext.current
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClickLabel = "Turn on") { PlayerNotice.fix(ctxN) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Words("Not in your pull-down", 15, bold = true)
                        Words(
                            if (PlayerNotice.problem == "player")
                                "The phone has \"Now playing\" notifications turned off for KueSounds."
                            else
                                "Notifications are off for KueSounds, so the player can't show when you leave the app.",
                            13,
                            K.Soft,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Words("Turn on", 15, K.Accent, bold = true)
                }
            }
            // On a shorter screen, with a long name and an episode's or book's buttons below, the square cover has
            // no room. Then it goes behind the words at the top, stretched and darkened, as on the cards at the top
            // of Home. Worked out each time the screen is laid out, from the room left once the words are in.
            val artNow = Playing.cover
            // Tapped, the cover turns over for what is known about the song; a new song comes face up.
            var over by remember(Playing.currentId) { mutableStateOf(false) }
            // Its story, over the front. It stays open as the next song comes on, and tells that one's.
            var telling by remember { mutableStateOf(false) }
            val canGoBehind =
                artNow != null &&
                    !(PlayPrefs.lyricsOnCover &&
                        !Playing.isRadio &&
                        !Playing.isPodcast &&
                        !Playing.isBook &&
                        !Playing.isRelax)
            Layout(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                content = {
                    // The cover behind the words, darkened so they read on any cover; laid out only when the square
                    // has no room.
                    Box(Modifier.clip(RoundedCornerShape(16.dp))) {
                        if (artNow != null)
                            AsyncImage(
                                model = artNow,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        Box(
                            Modifier.fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        // The page's own words go over it, so on the light theme it pales instead.
                                        if (KueSettings.light)
                                            listOf(K.Page.copy(alpha = 0.82f), K.Page.copy(alpha = 0.94f))
                                        else listOf(Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.85f))
                                    )
                                )
                        )
                    }
                    // A book says who wrote it. An episode has ⋮ at the right, with what isn't needed on the screen.
                    if (Playing.isPodcast)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(44.dp))
                            Words(
                                if (Playing.album.isEmpty()) "" else "Playing from " + Playing.album,
                                13,
                                K.Soft,
                                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                                centre = true,
                            )
                            Box(
                                Modifier.size(44.dp).clip(CircleShape).clickable(
                                    onClickLabel = "More for this episode"
                                ) {
                                    PodUi.playerMenu = true
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                KueSettings.Icon(KueSettings.Icons.MORE, 22.dp, K.Ink, 2f)
                            }
                        }
                    else if (singing)
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Words(Playing.title + " · " + Playing.artist, 13, K.Soft, slide = true, centre = true)
                        }
                    else
                        Words(
                            if (Playing.album.isEmpty()) ""
                            else if (Playing.isBook) "By " + Playing.album else "Playing from " + Playing.album,
                            13,
                            K.Soft,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            centre = true,
                        )
                    // The cover as big as the space allows and never bigger, so it can't cover "Playing from" above
                    // it or the song's name below. A swipe left or right on it changes song.
                    BoxWithConstraints(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
                        // Karaoke takes the whole space, not just the square, so the words are big enough to read.
                        @Suppress("UNUSED_VARIABLE") val seenKaraokeSize = PlayPrefs.changes
                        val karaoke = PlayPrefs.lyricsOnCover && swipes
                        val turn by
                            animateFloatAsState(
                                if (over && !karaoke) 180f else 0f,
                                if (stillSwipe) snap()
                                else
                                    tween(
                                        Motion.FLIP,
                                        easing = FastOutSlowInEasing,
                                    ),
                                label = "cover turns",
                            )
                        val back = turn > 90f
                        Box(
                            (if (karaoke) Modifier.fillMaxSize() else Modifier.size(side))
                                // The cover grows into place as Now Playing opens.
                                .then(with(Motion) { Modifier.growIn() })
                                .graphicsLayer {
                                    translationX = slide.value
                                    alpha = 1f - (abs(slide.value) / (pageWide * 1.2f)).coerceIn(0f, 0.7f)
                                    rotationY = turn
                                    cameraDistance = 14f * density
                                }
                                // A soft shadow and the thin Kue edge set the cover and the rolling words apart
                                // from the song's name below.
                                .shadow(
                                    10.dp,
                                    RoundedCornerShape(16.dp),
                                    ambientColor = Color.Black,
                                    spotColor = Color.Black,
                                )
                                .border(1.dp, K.Edge, RoundedCornerShape(16.dp))
                                .clip(RoundedCornerShape(16.dp))
                                .background(K.Panel)
                                .then(
                                    if (songHere == null || karaoke) Modifier
                                    else
                                        Modifier.clickable(
                                            onClickLabel = if (over) "Turn back to the cover" else "About this song"
                                        ) {
                                            over = !over
                                        }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            val art = artNow
                            if (back && songHere != null)
                                Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) {
                                    CoverBack(songHere, art)
                                }
                            else if (art != null)
                                AsyncImage(
                                    model = art,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            else Sign(Glyph.DISC, 96.dp, K.Soft)
                            // The song's story over the front, from the i in its corner.
                            if (songHere != null && !karaoke && turn == 0f)
                                StoryOver(songHere, telling) { telling = it }
                            // Karaoke: the words move up over the cover, darkened, as the song plays.
                            if (karaoke) {
                                Scanner.data.tracks
                                    .firstOrNull { it.id == Playing.currentId }
                                    ?.let {
                                        CoverLyrics(it) {
                                            PlayPrefs.lyricsOnCover = false
                                            say("Karaoke off")
                                        }
                                    }
                            }
                        }
                    }
                    // Smaller, so the cover and karaoke get the room: the name and artist, then one row of small
                    // icons with no words (sound, up next, sleep, playlist, karaoke, favourite), the slider, and
                    // the play controls. The name big and on the left, who it is by under it. In the middle, and
                    // moving with the cover when it is swiped.
                    Column(
                        Modifier.fillMaxWidth()
                            .graphicsLayer {
                                translationX = slide.value
                                alpha = 1f - (abs(slide.value) / (pageWide * 1.2f)).coerceIn(0f, 0.7f)
                            }
                            .then(
                                if (songHere == null || (PlayPrefs.lyricsOnCover && swipes)) Modifier
                                else
                                    Modifier.clickable(
                                        interactionSource =
                                            remember {
                                                MutableInteractionSource()
                                            },
                                        indication = null,
                                        onClickLabel = "About this song",
                                    ) {
                                        over = !over
                                    }
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        // A song's name on one line. An episode's or a chapter's keeps the lines it needs.
                        if (singing) Unit
                        else if (swipes) OneLineName(Playing.title)
                        // A very long name gets smaller until it fits, rather than running out of its box and over
                        // the buttons below.
                        else
                            BasicText(
                                Playing.title,
                                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                                style =
                                    TextStyle(
                                        color = K.Ink,
                                        fontFamily = K.Poppins,
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = 1.15.em,
                                        textAlign = TextAlign.Center,
                                    ),
                                autoSize =
                                    TextAutoSize.StepBased(
                                        minFontSize = 13.sp,
                                        maxFontSize = 24.sp,
                                        stepSize = 1.sp,
                                    ),
                            )
                        // An episode: the show, the day it came out, and the episode's details.
                        if (!singing) {
                            val epNow =
                                if (Playing.isPodcast) Podcasts.find(Playing.currentId.removePrefix("pod:")) else null
                            if (epNow != null)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Words(
                                        listOf(
                                                Playing.artist,
                                                Podcasts.dateWords(epNow.published).replace(' ', '\u00A0'),
                                            )
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                        15,
                                        K.Soft,
                                        modifier = Modifier.weight(1f, fill = false),
                                        centre = true,
                                    )
                                    Box(
                                        Modifier.size(40.dp).clip(CircleShape).clickable(
                                            onClickLabel = "Episode details"
                                        ) {
                                            close()
                                            go(Screen.EpisodePage(epNow.id))
                                        },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        KueSettings.Icon(KueSettings.Icons.INFO, 20.dp, K.Accent, 2f)
                                    }
                                }
                            else Words(Playing.artist, 15, K.Soft, centre = true)
                        }
                        if (Playing.problem.isNotEmpty()) Words(Playing.problem, 15, K.Accent, centre = true)
                    }
                },
            ) { parts, c ->
                // parts: 0 the cover behind, 1 "Playing from", 2 the square cover, 3 the name and who it is by.
                val w = c.maxWidth
                val h = c.maxHeight
                val gap = 10.dp.roundToPx()
                val room = h - parts[1].minIntrinsicHeight(w) - parts[3].minIntrinsicHeight(w) - gap * 2
                if (canGoBehind && room < 150.dp.roundToPx()) {
                    val pad = 14.dp.roundToPx()
                    val inner = (w - pad * 2).coerceAtLeast(0)
                    val back = parts[0].measure(Constraints.fixed(w, h))
                    val from = parts[1].measure(Constraints(minWidth = inner, maxWidth = inner))
                    val name =
                        parts[3].measure(
                            Constraints(
                                minWidth = inner,
                                maxWidth = inner,
                                maxHeight = (h - pad * 2 - from.height - gap).coerceAtLeast(0),
                            )
                        )
                    layout(w, h) {
                        back.place(0, 0)
                        from.place(pad, pad)
                        // The name at the foot of the box, or straight under "Playing from" if the box is shorter
                        // still.
                        name.place(pad, maxOf(pad + from.height + gap, h - pad - name.height))
                    }
                } else {
                    val from = parts[1].measure(Constraints(minWidth = w, maxWidth = w))
                    val name =
                        parts[3].measure(
                            Constraints(
                                minWidth = w,
                                maxWidth = w,
                                maxHeight = (h - from.height - gap * 2).coerceAtLeast(0),
                            )
                        )
                    val coverH = (h - from.height - name.height - gap * 2).coerceAtLeast(0)
                    val square = parts[2].measure(Constraints.fixed(w, coverH))
                    layout(w, h) {
                        from.place(0, 0)
                        square.place(0, from.height + gap)
                        name.place(0, from.height + gap + coverH + gap)
                    }
                }
            }
            var tool by remember { mutableStateOf("") }
            // A song: one row of up next, add to a playlist, karaoke, the heart, and ⋯ with the rest in a list:
            // cast, sound and sleep first ("x3 put to pop up"), then keep on phone, album, artist, mix, song info,
            // ringtone, delete. Podcasts, radio, books and sounds keep cast, sound and up next on the row.
            var action by remember { mutableStateOf("") }
            // The song a box was opened for, held until the box closes, whatever plays next meanwhile.
            var actionSong by remember { mutableStateOf<Track?>(null) }
            val act: (String, Track) -> Unit = { what, t ->
                actionSong = t
                action = what
            }
            actionSong?.let { t ->
                if (action == "tags")
                    ExtrasUi.TagBox(t.id, t.title) {
                        action = ""
                        actionSong = null
                    }
                else if (action.isNotEmpty())
                    SongBox(t, go, start = action) {
                        action = ""
                        actionSong = null
                    }
            }
            val songNow = swipes
            val soundOn =
                Sound.profile(Sound.kindOf(Playing.currentId)).let {
                    it.eqOn || it.bass > 0 || it.surround > 0 || it.louder > 0
                }
            // Songs, books and episodes have no row here: theirs is the one line under the play buttons, with More
            // at its end. The radio and relax sounds keep Cast, Sound and Queue up here.
            val fav = Sync.isFavourite(Playing.currentId)
            var adding by remember { mutableStateOf(false) }
            if (adding)
                ListUi.AddBox("this song", listOf(Playing.currentId), onAdded = { say("Added to " + it) }) {
                    adding = false
                }
            val ctxP = LocalContext.current
            var more by remember { mutableStateOf(false) }
            // The sheet stays on the song it was opened for, as its boxes do.
            var moreSong by remember { mutableStateOf<Track?>(null) }
            // The sheet in groups: the song at the top, then Playback & Listening, Discover & Organise and Song
            // Management, each line with an arrow. Three groups, not five, and lines as tall as the screen lets
            // them be, so it is all on one page with no scroll.
            val lines: @Composable ColumnScope.() -> Unit = {
                val line =
                    @Composable {
                        label: String,
                        icon: String?,
                        glyph: Glyph?,
                        lit: Boolean,
                        keepOpen: Boolean,
                        act: () -> Unit ->
                        Grouped.Line(label, icon, glyph, lit = lit) {
                            if (!keepOpen) more = false
                            act()
                        }
                    }
                val sheetSong = moreSong
                if (sheetSong != null) Grouped.Header(Scanner.coverOf(sheetSong), sheetSong.title, sheetSong.artist)
                Grouped.Group("Playback & Listening", KueSettings.Icons.MUSIC) {
                    line("Add to playlist", KueSettings.Icons.PLUS, null, false, false) { adding = true }
                    @Suppress("UNUSED_VARIABLE") val seenKaraokeLine = PlayPrefs.changes
                    val karaoke = PlayPrefs.lyricsOnCover
                    line(if (karaoke) "Karaoke is on" else "Karaoke", SongIcons.KARAOKE, null, karaoke, true) {
                        PlayPrefs.lyricsOnCover = !karaoke
                        say(if (!karaoke) "Karaoke on" else "Karaoke off")
                    }
                    val sp = Playing.speed
                    line(
                        "Playback speed: " + (if (sp % 1f == 0f) sp.toInt().toString() else sp.toString()) + "×",
                        MoreIcons.SPEED,
                        null,
                        sp != 1f,
                        true,
                    ) {
                        Playing.nextSpeed()
                    }
                    // Cast: the phone's own cast button laid unseen over the whole line, so a tap anywhere on it
                    // opens the list of speakers and TVs.
                    Box {
                        line("Cast to a speaker or TV", KueSettings.Icons.CAST, null, false, true) {}
                        MediaRouteButton(Modifier.matchParentSize().alpha(0f))
                    }
                    line("Stop and close", null, Glyph.CLOSE, false, false) {
                        Playing.stopAll()
                        close()
                    }
                }
                if (sheetSong != null) {
                    Grouped.Group("Discover & Organise", KueSettings.Icons.DISC) {
                        Scanner.albumOf(sheetSong)?.let { al ->
                            line("Go to the album", SongIcons.ALBUM, null, false, false) {
                                close()
                                go(Screen.AlbumPage(al.key))
                            }
                        }
                        if (Scanner.view.artists.any { it.name == sheetSong.artist })
                            line("Go to the artist", null, Glyph.PERSON, false, false) {
                                close()
                                go(Screen.ArtistPage(sheetSong.artist))
                            }
                        line("Mix like this song", null, Glyph.SHUFFLE, false, false) {
                            Playing.play(
                                listOf(sheetSong) +
                                    Smart.suggest(listOf(sheetSong), Scanner.data.tracks, Scanner.data, 40).shuffled(),
                                0,
                            )
                            say("Mix: this song, then ones like it")
                        }
                        // Stars 1 to 5, a tap moving one on and round to none; kept in step across devices.
                        val stars = Sync.rating(sheetSong.id)
                        line(
                            if (stars == 0) "Rate this song" else "Rated $stars of 5",
                            KueSettings.Icons.STAR,
                            null,
                            stars > 0,
                            true,
                        ) {
                            val n = (stars + 1) % 6
                            Sync.rate(sheetSong.id, n)
                            say(if (n == 0) "Rating taken off" else "Rated $n of 5")
                        }
                        // Tags of your own on the song.
                        val songTags = Tags.of(sheetSong.id)
                        line(
                            if (songTags.isEmpty()) "Tag this song" else "Tags: " + songTags.joinToString(", "),
                            ExtrasUi.TAG,
                            null,
                            songTags.isNotEmpty(),
                            false,
                        ) {
                            act("tags", sheetSong)
                        }
                    }
                    Grouped.Group("Song Management", KueSettings.Icons.INFO) {
                        line("Song info & edit", KueSettings.Icons.INFO, null, false, false) {
                            act("info", sheetSong)
                        }
                        line("Set as ringtone", KueSettings.Icons.RING, null, false, false) {
                            act("ring", sheetSong)
                        }
                        val kept = sheetSong.id in Offline.saved
                        // The app's one name for it, not the draft's "Remove download".
                        line(
                            if (kept) "Delete from device" else "Save to device",
                            if (kept) KueSettings.Icons.BIN else KueSettings.Icons.PHONE,
                            null,
                            false,
                            false,
                        ) {
                            if (kept) {
                                Offline.remove(listOf(sheetSong))
                                say("Deleted from this device. It stays in your Drive.")
                            } else {
                                Offline.save(ctxP, listOf(sheetSong))
                                say("Saving to this device")
                            }
                        }
                        // Into the Drive's bin, where Google keeps it 30 days, so not "for good".
                        Grouped.Line("Delete song", KueSettings.Icons.BIN, danger = true) {
                            more = false
                            act("delete", sheetSong)
                        }
                    }
                }
                Grouped.End()
            }
            // A sheet up from the bottom.
            if (more)
                Sheet({ more = false }) { _ ->
                    val fit = Grouped.lineToFit(if (moreSong != null) 14 else 5, if (moreSong != null) 3 else 1)
                    CompositionLocalProvider(Grouped.LocalLine provides fit) {
                        Column { lines() }
                    }
                }
            if (!(Playing.isBook || Playing.isPodcast || singing) && !songNow)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CastButton(54.dp, round = true)
                        Spacer(Modifier.height(4.dp))
                        Words("Cast", 12, K.Soft)
                    }
                    NamedAction(KueSettings.Icons.EQUALISER, null, "Sound", soundOn) { tool = "sound" }
                    if (!Playing.isRadio) NamedAction(SongIcons.UP_NEXT, null, "Queue", false) { tool = "queue" }
                }
            Column(Modifier.onGloballyPositioned { sliderTop = it.positionInRoot().y }) {
                KueSlider(
                    value =
                        if (dragging) dragAt
                        else if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                    onValueChange = {
                        dragging = true
                        dragAt = it
                    },
                    onValueChangeFinished = {
                        Playing.seekTo((dragAt * duration).toLong())
                        position = (dragAt * duration).toLong()
                        dragging = false
                    },
                    colors =
                        SliderDefaults.colors(
                            thumbColor = K.Accent,
                            activeTrackColor = K.Accent,
                            inactiveTrackColor = K.Raised,
                        ),
                )
                Row {
                    Words(
                        Library.clock(if (dragging) (dragAt * duration).toLong() else position),
                        12,
                        K.Soft,
                        modifier = Modifier.weight(1f),
                    )
                    Words(Library.clock(duration), 12, K.Soft)
                }
            }
            when (tool) {
                "sound" -> SoundBox(Sound.kindOf(Playing.currentId)) { tool = "" }
                "queue" -> UpNext { tool = "" }
                "info" ->
                    Scanner.data.tracks.firstOrNull { it.id == Playing.currentId }?.let { SongInfo(it) { tool = "" } }
                        ?: run { tool = "" }
                "lyrics" ->
                    Scanner.data.tracks.firstOrNull { it.id == Playing.currentId }?.let { LyricsBox(it) { tool = "" } }
                        ?: run { tool = "" }
            }
            if (Playing.isRadio) OnlineUi.RadioControls()
            else if (Playing.isBook) BookUi.Controls()
            else if (Playing.isRelax) RelaxUi.Controls()
            else if (Playing.isPodcast) PodUi.Controls(go, close)
            else
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Control(Glyph.SHUFFLE, "Shuffle", 44.dp, if (Playing.shuffle) K.Accent else K.Soft) {
                            say(if (Playing.shuffle) "Shuffle off: in order" else "Shuffle on: mixed up")
                            Playing.flipShuffle()
                        }
                        Control(Glyph.PREVIOUS, "Previous", 48.dp, K.Ink) { Playing.previous() }
                        // In a raised round button, yellow.
                        Box(
                            Modifier.size(68.dp)
                                .shadow(8.dp, CircleShape)
                                .clip(CircleShape)
                                .background(K.Raised)
                                .border(1.dp, K.Edge, CircleShape)
                                .clickable(onClickLabel = if (Playing.isPlaying) "Pause" else "Play") {
                                    Playing.toggle()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (Playing.buffering)
                                CircularProgressIndicator(
                                    color = K.Accent,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(28.dp),
                                )
                            else Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 34.dp, K.Accent)
                        }
                        Control(Glyph.NEXT, "Next", 48.dp, K.Ink) { Playing.next() }
                        Control(
                            if (Playing.repeat == Player.REPEAT_MODE_ONE) Glyph.REPEAT_ONE else Glyph.REPEAT,
                            "Repeat",
                            44.dp,
                            if (Playing.repeat != Player.REPEAT_MODE_OFF) K.Accent else K.Soft,
                        ) {
                            say(
                                when (Playing.repeat) {
                                    Player.REPEAT_MODE_OFF -> "Repeat on: the whole list again"
                                    Player.REPEAT_MODE_ALL -> "Repeat this song"
                                    else -> "Repeat off"
                                }
                            )
                            Playing.nextRepeat()
                        }
                    }
                    // The player kit; sleep goes round off, timers and end of song. Shown with karaoke on too.
                    PlayerKit(
                        when {
                            Playing.sleepAtEnd -> "Song end"
                            Playing.sleepAt > 0 ->
                                ((Playing.sleepAt - System.currentTimeMillis()) / 60_000 + 1).toString() + " min"
                            else -> "Off"
                        },
                        Playing.sleepAt > 0 || Playing.sleepAtEnd,
                        speed = !songNow,
                        before = {
                            // Favourite stays one tap away.
                            if (songNow)
                                KitSign(
                                    null,
                                    if (fav) "Liked" else "Like",
                                    if (fav) "Liked" else "Like",
                                    fav,
                                    Modifier.weight(1f),
                                    glyph = if (fav) Glyph.HEART_FULL else Glyph.HEART,
                                ) {
                                    Sync.flipFavourite(Playing.currentId)
                                    say(if (fav) "Taken out of favourites" else "Added to favourites")
                                }
                        },
                        after = {
                            if (songNow)
                                KitSign(KueSettings.Icons.MORE, "More", "More", more, Modifier.weight(1f)) {
                                    moreSong = songHere
                                    more = true
                                }
                        },
                    ) {
                        Playing.nextMusicSleep()
                    }
                }
        }
        if (said.isNotEmpty())
            Box(
                Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = 128.dp)
                    .surface(Ui.look, fill = K.Raised)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Words(said, 15, K.Ink, bold = true)
            }
    }
}

/**
 * The song's words, line by line as it is sung, for singing along: the line being sung big and yellow in the middle,
 * the list moving with the song, a tap on a line going to it, and Sing along to turn the singer down.
 */
@Composable
private fun Ui.LyricsBox(t: Track, onClose: () -> Unit) {
    var loading by remember(t.id) { mutableStateOf(true) }
    var problem by remember(t.id) { mutableStateOf("") }
    val words by
        produceState<Lyrics.Words?>(null, t.id) {
            value =
                withContext(Dispatchers.IO) {
                    runCatching { Lyrics.get(t.id, t.artist, t.title, t.album, t.durationMs / 1000) }
                        .onFailure {
                            problem = "The lyrics library couldn't be reached. Check the internet and try again."
                        }
                        .getOrNull()
                }
            loading = false
        }
    var position by remember { mutableLongStateOf(Playing.positionMs()) }
    LaunchedEffect(t.id) {
        while (true) {
            position = Playing.positionMs()
            delay(200)
        }
    }
    var singAlong by remember { mutableStateOf(SingAlong.on) }
    Over(t.title, onClose, t.artist, gap = 12.dp) { _ ->
        @Suppress("UNUSED_VARIABLE") val seenKaraoke = PlayPrefs.changes
        KueSettings.Toggle(
            "Karaoke",
            "The words move up over the cover as the song plays.",
            PlayPrefs.lyricsOnCover,
            look,
        ) {
            PlayPrefs.lyricsOnCover = it
        }
        KueSettings.Toggle(
            "Sing along",
            "Turns the singer down so you can sing. Some bass goes with it.",
            singAlong,
            look,
        ) { on ->
            singAlong = on
            SingAlong.on = on
        }
        val w = words
        val timed = w?.timed.orEmpty()
        when {
            loading -> Working("Finding the words…")
            problem.isNotEmpty() -> Words(problem, 15, K.Accent)
            w == null || w.none -> Words("No words found for this song in the lyrics library.", 15, K.Soft)
            w.instrumental && timed.isEmpty() && w.plain.isBlank() ->
                Words("This one has no words: it's an instrumental.", 15, K.Soft)
            timed.isNotEmpty() -> {
                val now = Lyrics.lineNow(timed, position, Lyrics.shift(t.id))
                val list = rememberLazyListState()
                LaunchedEffect(now) {
                    if (now >= 0) runCatching { list.animateScrollToItem((now - 3).coerceAtLeast(0)) }
                }
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    state = list,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(vertical = 40.dp),
                ) {
                    itemsIndexed(timed) { i, line ->
                        val on = i == now
                        Text(
                            noEmoji(line.words).ifBlank { "· · ·" },
                            color = if (on) K.Accent else if (i < now) K.Soft.copy(alpha = 0.6f) else K.Ink,
                            fontSize = if (on) 24.sp else 20.sp,
                            fontFamily = K.Poppins,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            lineHeight = if (on) 32.sp else 26.sp,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { Playing.seekTo((line.at + Lyrics.shift(t.id)).coerceAtLeast(0)) }
                                    .padding(vertical = 4.dp, horizontal = 6.dp),
                        )
                    }
                }
            }
            else ->
                Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Words("These words don't have their timings, so they don't move with the song.", 13, K.Soft)
                        Words(w.plain, 20)
                    }
                }
        }
        Words("Words from LRCLIB, the free lyrics library.", 12, K.Soft)
    }
}

/**
 * A song's name on one line, in the middle: as big as fits, down to 14; a name longer than that slides along to show
 * the rest, or takes two lines where the phone has animations off.
 */
@Composable
private fun Ui.OneLineName(text: String) {
    val name = noEmoji(text)
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    val wide = with(density) { (LocalConfiguration.current.screenWidthDp - 48).dp.toPx() }
    val style = TextStyle(fontFamily = K.Poppins, fontWeight = FontWeight.Bold)
    val size =
        remember(name, wide, density) {
            (26 downTo 14).firstOrNull {
                measure.measure(name, style.copy(fontSize = it.sp), softWrap = false, maxLines = 1).size.width <= wide
            }
        }
    val slides = size == null && !Motion.still()
    Text(
        name,
        color = K.Ink,
        fontSize = (size ?: if (slides) 20 else 16).sp,
        fontFamily = K.Poppins,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = if (size == null && !slides) Int.MAX_VALUE else 1,
        softWrap = size == null && !slides,
        modifier =
            Modifier.fillMaxWidth()
                .then(
                    if (slides) Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1_500)
                    else Modifier
                ),
    )
}

/**
 * The back of the player's cover: what is known about the song, over its own cover darkened. A tap turns it back.
 * Editing is in More.
 */
@Composable
private fun Ui.CoverBack(t: Track, art: Any?) {
    val album = remember(t.id, Scanner.view) { Scanner.albumOf(t) }
    val facts by
        produceState(album?.let { Scanner.data.facts[it.key] }, t.id) {
            if (album != null && value?.detailed != true)
                value = withContext(Dispatchers.IO) { runCatching { Scanner.detailsFor(album) }.getOrNull() } ?: value
        }
    val rows = buildList {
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
    if (art != null)
        AsyncImage(
            model = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    val scroll = rememberScrollState()
    // More than fits moves up slowly by itself.
    Motion.SlowScroll(scroll, t.id)
    Column(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.86f))
            .verticalScroll(scroll, enabled = scroll.maxValue > 0)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        for ((label, value) in rows) Row {
            Words(label, 13, Color.White.copy(alpha = 0.7f), modifier = Modifier.width(78.dp))
            Words(value, 13, Color.White, bold = true, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * The i in the corner of the cover, and the song's story it opens over the front: who wrote it, when and why, from
 * Wikipedia (see [Story]). A tap on it, or on the cross where the i was, closes it.
 */
@Composable
fun Ui.StoryOver(t: Track, open: Boolean, onOpen: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            open,
            enter = fadeIn(tween(KueMotion.SWAP)),
            exit = fadeOut(tween(KueMotion.SWAP)),
        ) {
            val answer by
                produceState<Story.Answer?>(null, t.id) {
                    value = null
                    value = withContext(Dispatchers.IO) { Story.of(t.title, t.artist, t.album) }
                }
            val told = answer?.told
            Column(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.84f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = "Close the story",
                    ) {
                        onOpen(false)
                    }
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp)
            ) {
                Words(
                    told?.about ?: "The story",
                    13,
                    Bright.Accent,
                    bold = true,
                    modifier = Modifier.padding(end = 40.dp),
                )
                if (told != null)
                    Words(
                        told.page,
                        17,
                        Color.White,
                        bold = true,
                        modifier = Modifier.padding(end = 40.dp, bottom = 6.dp),
                    )
                when {
                    answer == null ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Motion.ThinkingDots(Bright.Accent)
                        }
                    told == null ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Words(
                                if (answer?.lost == true) "Couldn't reach Wikipedia. Check the internet and try again."
                                else "Wikipedia has no story for this one.",
                                15,
                                Color.White.copy(alpha = 0.8f),
                                centre = true,
                            )
                        }
                    else ->
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            Words(told.text, 15, Color.White.copy(alpha = 0.92f))
                            Words(
                                "Read more on Wikipedia",
                                13,
                                Bright.Accent,
                                bold = true,
                                modifier =
                                    Modifier.padding(top = 6.dp, bottom = 8.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(onClickLabel = "Read more on Wikipedia") {
                                            runCatching {
                                                ctx.startActivity(
                                                    Intent(
                                                            Intent.ACTION_VIEW,
                                                            Uri.parse(told.url),
                                                        )
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }
                                        }
                                        .padding(vertical = 8.dp),
                            )
                        }
                }
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).size(48.dp).clip(CircleShape).clickable(
                onClickLabel = if (open) "Close the story" else "The story of this song"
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

/** A song's file in a few words: "MP3 · 8.4 MB · 320 kbps". */
internal fun Ui.fileWords(t: Track): String =
    listOfNotNull(
            Library.ending(Library.realName(t)).uppercase().ifBlank { null },
            if (t.size > 0) String.format(Locale.UK, "%.1f MB", t.size / 1_000_000.0) else null,
            if (t.size > 0 && t.durationMs > 0)
                ((t.size * 8 / (t.durationMs / 1000.0)) / 1000).toInt().toString() + " kbps"
            else null,
        )
        .joinToString(" · ")

/**
 * Karaoke on the cover: the cover dimmed, the words over it, the line being sung big and yellow in the middle, moving
 * up as the song plays. Words with no timings move down the cover with the song.
 */
@Composable
private fun Ui.CoverLyrics(t: Track, onOff: () -> Unit) {
    val words by
        produceState<Lyrics.Words?>(null, t.id) {
            value =
                withContext(Dispatchers.IO) {
                    runCatching { Lyrics.get(t.id, t.artist, t.title, t.album, t.durationMs / 1000) }.getOrNull()
                        ?: Lyrics.Words()
                }
        }
    var position by remember { mutableLongStateOf(Playing.positionMs()) }
    LaunchedEffect(t.id) {
        while (true) {
            position = Playing.positionMs()
            delay(100)
        }
    }
    val w = words
    val timed = w?.timed.orEmpty()
    val shift = remember(t.id, Sync.entries) { Lyrics.shift(t.id) }
    // Fix timing: the words wait for a tap on the line being heard.
    var fixing by remember(t.id) { mutableStateOf(false) }
    // The cover almost black behind the words, the words bright, darker still so they read easily.
    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.92f))) {
        val tall = maxHeight
        Box(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            if (w == null || (timed.isEmpty() && w.plain.isBlank())) {
                // Said while the words are found, and when there are none, so it never just looks broken.
                Words(
                    if (w == null) "Finding the words…" else "No words found for this song",
                    15,
                    Bright.Ink,
                    centre = true,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else if (timed.isNotEmpty()) {
                val now = Lyrics.lineNow(timed, position, shift)
                val list = rememberLazyListState()
                // The line being sung stays a third of the way down, with what comes next in view under it.
                LaunchedEffect(now, fixing) {
                    if (now >= 0 && !fixing)
                        runCatching {
                            list.animateScrollToItem(
                                now,
                                -(list.layoutInfo.viewportSize.height * 0.3f).toInt() +
                                    list.layoutInfo.beforeContentPadding,
                            )
                        }
                }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(top = 64.dp, bottom = tall * 0.6f),
                ) {
                    itemsIndexed(timed) { i, line ->
                        val on = i == now
                        val text = noEmoji(line.words)
                        Text(
                            text.ifBlank { "· · ·" },
                            color =
                                if (on) Bright.Accent
                                else if (i < now && !fixing) Color.White.copy(alpha = 0.45f) else Color.White,
                            fontSize = if (on) 32.sp else 24.sp,
                            fontFamily = K.Poppins,
                            textAlign = TextAlign.Center,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            lineHeight = if (on) 40.sp else 32.sp,
                            // The line being sung sharpens out of a blur as it comes up.
                            modifier =
                                Modifier.fillMaxWidth()
                                    .then(if (on) with(Motion) { Modifier.sharpenIn(i, from = 0.4f) } else Modifier)
                                    .then(
                                        if (fixing && text.isNotBlank())
                                            Modifier.clickable(onClickLabel = "This line is being sung now") {
                                                Lyrics.setShift(
                                                    t.id,
                                                    Lyrics.shiftFor(line.at, Playing.positionMs()),
                                                )
                                            }
                                        else Modifier
                                    ),
                        )
                    }
                }
            } else {
                val scroll = rememberScrollState()
                val length = Playing.durationMs.coerceAtLeast(1L)
                LaunchedEffect(position / 2000) {
                    runCatching {
                        scroll.animateScrollTo((scroll.maxValue * (position.toFloat() / length)).toInt())
                    }
                }
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 64.dp, bottom = 60.dp)) {
                    Text(
                        noEmoji(w.plain),
                        color = Color.White,
                        fontSize = 24.sp,
                        fontFamily = K.Poppins,
                        textAlign = TextAlign.Center,
                        lineHeight = 34.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        // The words fade out at the top and bottom instead of running into the box's edge.
        val dark = Color.Black.copy(alpha = 0.92f)
        // Dark right down past "Singer down", so a line of the song never runs through it.
        Box(
            Modifier.align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(72.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black,
                        0.65f to Color.Black,
                        1f to Color.Transparent,
                    )
                )
        )
        Box(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(40.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, dark)))
        )
        // Along the top: Fix timing, Sing along (the singer turned down, which belongs to karaoke) and the cross.
        var singAlong by remember { mutableStateOf(SingAlong.on) }
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = 6.dp, start = 6.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val sign =
                @Composable { text: String, lit: Boolean, label: String, act: () -> Unit ->
                    Text(
                        text,
                        color = if (lit) Bright.Accent else Bright.Ink,
                        fontSize = 15.sp,
                        fontFamily = K.Poppins,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier =
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .clickable(onClickLabel = label, onClick = act)
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                    )
                }
            if (timed.isNotEmpty())
                sign(if (fixing) "Done" else "Fix timing", fixing, "Line the words up with the song") {
                    fixing = !fixing
                }
            Spacer(Modifier.weight(1f))
            sign(if (singAlong) "Singer down: on" else "Singer down", singAlong, "Turn the singer down") {
                singAlong = !singAlong
                SingAlong.on = singAlong
            }
            KueSettings.CloseButton(look.copy(ink = Bright.Ink), "Karaoke off", onClick = onOff)
        }
        if (fixing && timed.isNotEmpty())
            Column(
                Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(K.Panel)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Words("Tap the line you hear now", 15, K.Accent, bold = true, centre = true)
                Words(Lyrics.shiftWords(shift) + if (shift == 0L) "" else " · kept", 13, K.Soft, centre = true)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button("Earlier", main = false, icon = KueSettings.Icons.MINUS) {
                        Lyrics.setShift(t.id, shift - 500)
                    }
                    Button("Later", main = false, icon = KueSettings.Icons.PLUS) {
                        Lyrics.setShift(t.id, shift + 500)
                    }
                    if (shift != 0L) Button("Reset", main = false) { Lyrics.setShift(t.id, 0) }
                }
            }
    }
}

/**
 * A round button with its name under it, for the player: a yellow ring and a yellow sign when on. Its colours swap over
 * in 0.15s (motion 5 of the samples).
 */
@Composable
fun Ui.NamedAction(icon: String?, glyph: Glyph?, label: String, on: Boolean, onClick: () -> Unit) {
    val still = Motion.still()
    val spec = if (still) snap<Color>() else tween(KueMotion.SWAP)
    val ink by animateColorAsState(if (on) K.Accent else K.Ink, spec, label = "ink")
    // No ring or fill round it: the sign alone, yellow when on.
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = label, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
            if (icon != null) KueSettings.Icon(icon, 28.dp, ink, SongIcons.lineFor(icon, 2f))
            else if (glyph != null) Sign(glyph, 28.dp, ink)
        }
        Spacer(Modifier.height(4.dp))
        Words(label, 12, if (on) K.Accent else K.Soft)
    }
}

/**
 * A box for the player's settings while a book or episode plays: a sign, the setting's value in bold, and its name
 * under it. A cyan edge when it is doing something.
 */
@Composable
fun Ui.PlayTile(
    icon: String,
    value: String,
    label: String,
    lit: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        // No box: the sign turns cyan when it is doing something.
        modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KueSettings.Icon(icon, 26.dp, if (lit) K.KueBlue else K.Accent, SongIcons.lineFor(icon, 2f))
        Spacer(Modifier.width(10.dp))
        Column {
            Words(value, 15, bold = true)
            if (label.isNotEmpty()) Words(label, 12, K.Soft)
        }
    }
}

/**
 * Under the play buttons in the music, podcast and book players, all on one line: the sound, speed, the sleep timer,
 * the equaliser and the queue, each a drawn sign with a short word under it. Books have Cast at the end (an episode's
 * is in its ⋮ list).
 */
@Composable
fun Ui.PlayerKit(
    sleepWords: String,
    sleepLit: Boolean,
    /** The speed on the line (episodes and books); a song's is in its More list. */
    speed: Boolean = true,
    /** Put at the start and the end of the line: a song's Like and More. */
    before: @Composable RowScope.() -> Unit = {},
    after: @Composable RowScope.() -> Unit = {},
    onSleep: () -> Unit,
) {
    var open by remember { mutableStateOf("") }
    val kind = Sound.kindOf(Playing.currentId)
    @Suppress("UNUSED_VARIABLE") val seen = Sound.changes
    val all = Sound.profile(kind)
    val song =
        remember(Playing.currentId, Scanner.data) {
            if (kind == Sound.Kind.MUSIC) Scanner.data.tracks.firstOrNull { it.id == Playing.currentId } else null
        }
    // What this song really plays with, so the word under the speaker changes as the songs do.
    val p = if (song != null) Sound.forTrack(all, song) else all
    val eqOn = p.eqOn || p.bass > 0 || p.surround > 0 || p.louder > 0 || p.voiceBoost > 0
    val soundWord =
        when {
            !p.eqOn -> "Sound"
            song == null && p.followKind ->
                if (Sound.followingPreset >= 0) Sound.presets[Sound.followingPreset].name else "Adaptive"
            p.parametric || p.preset == Sound.OWN -> "Your own"
            // Always the sound that is playing: a song with no setting said only "Adaptive", which told them nothing.
            else -> Sound.presets[p.preset].name
        }
    // Fewer and quieter: EQ went inside Sound, and the signs are grey, yellow only when on, as Shuffle and Repeat are.
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        before()
        KitSign(MoreIcons.READ_ALOUD, soundWord, "Sound: $soundWord", p.eqOn || eqOn, Modifier.weight(1.3f)) {
            open = "pick"
        }
        if (speed) {
            val s = Playing.speed
            KitSign(
                MoreIcons.SPEED,
                (if (s % 1f == 0f) s.toInt().toString() else s.toString()) + "×",
                "Speed",
                s != 1f,
                Modifier.weight(1f),
            ) {
                Playing.nextSpeed()
            }
        }
        KitSign(
            KueSettings.Icons.SLEEP,
            if (sleepLit) sleepWords else "Sleep",
            "Sleep timer",
            sleepLit,
            Modifier.weight(1f),
            onClick = onSleep,
        )
        KitSign(SongIcons.UP_NEXT, "Queue", "Queue", false, Modifier.weight(1f)) { open = "queue" }
        if (Playing.isBook)
            Column(
                Modifier.weight(1f).padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CastButton(36.dp, round = true, plain = true)
                Words("Cast", 12, K.Soft, centre = true)
            }
        after()
    }
    when (open) {
        "pick" -> SoundPick(kind, all, song) { toEq -> open = if (toEq) "sound" else "" }
        "sound" -> SoundBox(kind, song) { open = "" }
        "queue" -> UpNext { open = "" }
    }
}

/** One of the kit's signs: the drawn sign, yellow when it is doing something, and its word on one line under it. */
@Composable
private fun Ui.KitSign(
    icon: String?,
    word: String,
    label: String,
    lit: Boolean,
    modifier: Modifier,
    glyph: Glyph? = null,
    onClick: () -> Unit,
) {
    // On: in a raised box, sign and word yellow.
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .padding(horizontal = 2.dp)
            .clip(shape)
            .then(if (lit) Modifier.background(K.Raised).border(1.dp, K.Edge, shape) else Modifier)
            .clickable(onClickLabel = label, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val c = if (lit) K.Accent else K.Soft
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            if (icon != null) KueSettings.Icon(icon, 24.dp, c, SongIcons.lineFor(icon, 2f))
            else if (glyph != null) Sign(glyph, 24.dp, c)
        }
        // A longer word ("Country and folk", "Episode end") gets smaller to stay on its line.
        BasicText(
            word,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            maxLines = 1,
            softWrap = false,
            style =
                TextStyle(
                    color = if (lit) K.Accent else K.Soft,
                    fontFamily = K.Poppins,
                    textAlign = TextAlign.Center,
                    fontWeight = if (lit) FontWeight.SemiBold else FontWeight.Normal,
                ),
            autoSize =
                TextAutoSize.StepBased(
                    minFontSize = 10.sp,
                    maxFontSize = 12.sp,
                    stepSize = 0.5.sp,
                ),
        )
    }
}

/**
 * The list of sounds in the player. For a song, a sound picked here is for that song only and every other song takes
 * the one for its genre; for episodes, books and radio it is for all of them.
 */
@Composable
private fun Ui.SoundPick(kind: Sound.Kind, p: Sound.Profile, song: Track?, onClose: (toEqualiser: Boolean) -> Unit) {
    val since = remember { System.currentTimeMillis() }
    val mine = if (song != null) Sound.forSong(p, song.id) else null
    val adaptive = mine == null && p.followKind
    val now = mine ?: p
    var toEq by remember { mutableStateOf(false) }
    Sheet({ onClose(toEq) }) { close ->
        // In groups, as every menu.
        Grouped.Header(song?.let { Scanner.coverOf(it) }, "Sound", song?.title.orEmpty())
        val genre = song?.let { t -> Sound.presetFor(t)?.let { Sound.presets[it].name + " for this one" } }
        // First, above the list of sounds, so it is easy to find.
        val effects = p.bass > 0 || p.surround > 0 || p.louder > 0 || p.voiceBoost > 0
        Grouped.Group("Equaliser & Effects", KueSettings.Icons.EQUALISER) {
            SheetLine(
                "Equaliser and effects",
                0,
                since,
                icon = KueSettings.Icons.EQUALISER,
                below = "Your own bars, bass, surround and louder",
                lit = effects || now.parametric,
            ) {
                toEq = true
                close()
            }
        }
        Grouped.Group("Automatic", KueSettings.Icons.EQUALISER) {
            SheetLine(
                "Adaptive",
                0,
                since,
                icon = KueSettings.Icons.EQUALISER,
                below =
                    "Changes with each " +
                        (if (song != null) "song" else "thing you play") +
                        (genre?.let { ". $it" } ?: ""),
                lit = adaptive,
                choice = true,
            ) {
                if (song != null) Sound.adaptive(song.id)
                else Sound.change(kind) { it.copy(followKind = true, eqOn = true, parametric = false) }
                close()
            }
        }
        Grouped.Group(if (song != null) "Just for This Song" else "Sound Profiles", KueSettings.Icons.MUSIC) {
            SheetLine("Off", 1, since, lit = !adaptive && !now.eqOn, choice = true) {
                if (song != null) Sound.offForSong(song.id)
                else Sound.change(kind) { it.copy(followKind = false, eqOn = false) }
                close()
            }
            for ((i, pr) in Sound.presets.withIndex()) {
                // "Your own" for a song is made in EQ, by moving its bars.
                if (song != null && i == Sound.OWN && now.preset != Sound.OWN) continue
                SheetLine(
                    pr.name,
                    2 + i,
                    since,
                    lit = !adaptive && now.eqOn && !now.parametric && now.preset == i,
                    choice = true,
                ) {
                    if (song == null)
                        Sound.change(kind) {
                            it.copy(followKind = false, eqOn = true, parametric = false, preset = i)
                        }
                    else if (i != Sound.OWN) Sound.presetForSong(song.id, i)
                    close()
                }
            }
        }
    }
}

/** Under a name in Up next: who it is by, and for an episode the day it came out. */
private fun Ui.queueUnder(q: Playing.Lined): String {
    if (!q.id.startsWith("pod:")) return q.artist
    val e = Podcasts.find(q.id.removePrefix("pod:"))
    return listOf(q.artist, e?.let { Podcasts.dateWords(it.published) }.orEmpty())
        .filter { it.isNotBlank() }
        .joinToString(" · ")
}

/** A small picture in Up next: a song's cover from the library, otherwise the picture it came with (episode, book). */
@Composable
private fun Ui.QueueArt(q: Playing.Lined, byId: Map<String, Track>, size: Dp, corner: Dp) {
    val song = byId[q.id]
    val url =
        if (song != null) ""
        else
            q.id
                .takeIf { it.startsWith("pod:") }
                ?.let { Podcasts.find(it.removePrefix("pod:")) }
                ?.let { e -> e.art.ifEmpty { Podcasts.showOf(e)?.art.orEmpty() } }
                .orEmpty()
                .ifEmpty { q.art }
    if (song != null || url.isEmpty())
        Cover(
            song?.let { Scanner.singleArtFor(it) ?: Scanner.artForTrack(it) },
            Modifier.size(size),
            corner = corner,
            glyphSize = size * 0.45f,
            glyph = Glyph.NOTE,
        )
    else
        Box(Modifier.size(size).clip(RoundedCornerShape(corner)).background(K.Panel)) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
}

/**
 * What is lined up to play: tap one to play it, drag its handle to move it, the cross to take it out; Save as a
 * playlist and Clear at the bottom.
 */
@Composable
private fun Ui.UpNext(onPlayer: (() -> Unit)? = null, onClose: () -> Unit) {
    var lined by remember { mutableStateOf(Playing.queue()) }
    val seenInLine = remember { lined.map { it.id + "|" + it.title }.toMutableSet() }
    val lineOpened = remember { System.currentTimeMillis() }
    var saving by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var sureClear by remember { mutableStateOf(false) }
    val rowHeight = 72.dp
    val rowPx = with(LocalDensity.current) { rowHeight.toPx() }
    val list = rememberLazyListState()
    val byId = remember(Scanner.data) { Scanner.data.tracks.associateBy { it.id } }
    // Kept up to date as songs change.
    LaunchedEffect(Playing.currentId, Playing.addedWaiting, Playing.shuffle) { lined = Playing.queue() }
    // The whole screen, the song playing at the top and what plays after it, in the order it plays.
    KueMotion.Over(onClose, K.Page, paint = K.Back) { close ->
        Grab {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                // Hold a sign to see its name; clearing is asked first.
                val ctxU = LocalContext.current
                PageTop("Queue", "", close, room = 128.dp) {
                    // Queues kept by name, songs, episodes and books together.
                    if (Sync.queueNames().isNotEmpty())
                        HeadIcon(SongIcons.UP_NEXT, "Your saved queues", picking, ctxU) { picking = !picking }
                    if (lined.isNotEmpty()) {
                        HeadIcon(KueSettings.Icons.PLAYLIST, "Save as a playlist or a queue", saving, ctxU) {
                            saving = !saving
                        }
                        HeadIcon(SongIcons.CLEAR, "Clear the queue", false, ctxU) { sureClear = true }
                    }
                }
                Column(
                    Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val toCome = lined.count { !it.now }
                    // Episodes called episodes.
                    val rest = lined.filter { !it.now }
                    val noun =
                        when {
                            rest.isNotEmpty() && rest.all { it.id.startsWith("pod:") } -> "episode"
                            rest.isNotEmpty() &&
                                rest.all {
                                    !it.id.startsWith("pod:") &&
                                        !it.id.startsWith(Books.PREFIX) &&
                                        !it.id.startsWith("radio:")
                                } -> "song"
                            else -> ""
                        }
                    Words(
                        if (toCome == 0) "Nothing after this one"
                        else
                            (if (noun.isEmpty()) "$toCome" else count(toCome, noun)) +
                                " to come" +
                                (lined.count { it.added }.takeIf { it > 0 }?.let { ", $it added by you" } ?: ""),
                        13,
                        K.Soft,
                        centre = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (sureClear)
                        HoldBox("Clear the queue?", count(lined.size, "song"), { sureClear = false }) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button("Clear", icon = SongIcons.CLEAR, modifier = Modifier.weight(1f)) {
                                    Playing.clearQueue()
                                    lined = Playing.queue()
                                    sureClear = false
                                }
                                Button("Not now", main = false, modifier = Modifier.weight(1f)) {
                                    sureClear = false
                                }
                            }
                        }
                    LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
                        // The songs to come; the one playing is the small player at the bottom.
                        val coming = lined.filter { !it.now }
                        itemsIndexed(coming, key = { _, it -> it.index.toString() + it.title }) { at, q ->
                            // Where each part starts: the songs you put in, then the rest.
                            val before = coming.getOrNull(at - 1)
                            val part =
                                when {
                                    q.added && before == null -> "Added by you"
                                    !q.added && (before == null || before.added) ->
                                        if (Playing.shuffle) "Then, shuffled" else "Then"
                                    else -> null
                                }
                            if (part != null)
                                Words(
                                    part,
                                    13,
                                    K.Accent,
                                    bold = true,
                                    modifier = Modifier.padding(top = if (at == 0) 0.dp else 10.dp, bottom = 4.dp),
                                )
                            var dragged by remember(q.index) { mutableFloatStateOf(0f) }
                            // A song added while Up next is open slides in from the left.
                            val fresh =
                                remember(q.id, q.title) {
                                    (q.id + "|" + q.title) !in seenInLine &&
                                        System.currentTimeMillis() - lineOpened > 800
                                }
                            seenInLine.add(q.id + "|" + q.title)
                            // Swipe a song left to take it out; the cross stays too.
                            Box(with(Motion) { Modifier.slideFromLeft(fresh) }) {
                                Motion.SwipeRow(
                                    enabled = !q.now,
                                    label = "Take out",
                                    onGone = {
                                        Playing.removeAt(q.index)
                                        lined = Playing.queue()
                                    },
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .height(rowHeight)
                                            .graphicsLayer { translationY = dragged }
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (dragged != 0f) K.Raised else Color.Transparent)
                                            .nowMark(q.now)
                                            .clickable {
                                                Playing.jumpTo(q.index)
                                                lined = Playing.queue()
                                            },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        // The handle: hold and drag up or down to move the song.
                                        Box(
                                            Modifier.size(44.dp).pointerInput(q.index) {
                                                detectVerticalDragGestures(
                                                    onDragEnd = {
                                                        val steps = Math.round(dragged / rowPx)
                                                        val first = lined.firstOrNull { !it.now }?.index ?: q.index
                                                        val to = (q.index + steps).coerceIn(first, lined.last().index)
                                                        dragged = 0f
                                                        if (to != q.index) {
                                                            Playing.move(q.index, to)
                                                            lined = Playing.queue()
                                                        }
                                                    },
                                                    onDragCancel = { dragged = 0f },
                                                ) { change, dy ->
                                                    change.consume()
                                                    dragged += dy
                                                }
                                            },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            KueSettings.Icon(KueSettings.Icons.DRAG, 20.dp, K.Soft, 2.2f)
                                        }
                                        // Each one's small picture: a song's cover, an episode's or book's own picture.
                                        QueueArt(q, byId, 44.dp, 8.dp)
                                        Spacer(Modifier.width(10.dp))
                                        // The name in two lines at most, smaller if it needs to be, so rows never
                                        // run into each other; an episode's show and the day it came out under it.
                                        Column(Modifier.weight(1f)) {
                                            BasicText(
                                                noEmoji(q.title),
                                                maxLines = 2,
                                                style =
                                                    TextStyle(
                                                        color = if (q.now) K.Accent else K.Ink,
                                                        fontFamily = K.Poppins,
                                                        fontWeight = if (q.now) FontWeight.Bold else FontWeight.Normal,
                                                        lineHeight = 1.2.em,
                                                    ),
                                                autoSize =
                                                    TextAutoSize.StepBased(
                                                        minFontSize = 12.sp,
                                                        maxFontSize = 15.sp,
                                                        stepSize = 1.sp,
                                                    ),
                                            )
                                            val under = queueUnder(q)
                                            if (under.isNotEmpty()) Words(under, 13, K.Soft, slide = true)
                                        }
                                        if (!q.now)
                                            Box(
                                                Modifier.size(40.dp).clickable(onClickLabel = "Take it out") {
                                                    Playing.removeAt(q.index)
                                                    lined = Playing.queue()
                                                },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                KueSettings.Icon(KueSettings.Icons.CROSS, 18.dp, K.Soft, 2.2f)
                                            }
                                    }
                                }
                            }
                        }
                    }
                    // The song playing as a small player, fixed at the bottom with its cover and controls.
                    lined
                        .firstOrNull { it.now }
                        ?.let { q ->
                            // The words have the whole width and the controls go under them, so a long episode name
                            // isn't squeezed into a narrow column. A tap on it opens the full player, as a usual
                            // player's does; from the player itself it goes back to it.
                            Column(
                                Modifier.fillMaxWidth()
                                    .surface(Ui.look, RoundedCornerShape(12.dp))
                                    .clickable(onClickLabel = "Open the player") { (onPlayer ?: close)() }
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    QueueArt(q, byId, 56.dp, 10.dp)
                                    Column(Modifier.weight(1f)) {
                                        Words("Playing now", 12, K.Accent, bold = true)
                                        Words(q.title, 15, K.Ink, bold = true)
                                        val under = queueUnder(q)
                                        if (under.isNotEmpty()) Words(under, 13, K.Soft)
                                    }
                                    KueSettings.Icon(KueSettings.Icons.CHEVRON, 18.dp, K.Soft, 2.2f)
                                }
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Control(Glyph.PREVIOUS, "Previous", 44.dp, K.Ink) { Playing.previous() }
                                    Control(
                                        if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY,
                                        if (Playing.isPlaying) "Pause" else "Play",
                                        44.dp,
                                        K.Ink,
                                    ) {
                                        Playing.toggle()
                                    }
                                    Control(Glyph.NEXT, "Next", 44.dp, K.Ink) { Playing.next() }
                                }
                            }
                        }
                    if (saving) {
                        Words("Its name", 13, K.Soft)
                        EditField(name) { name = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            // A playlist holds songs; a queue holds songs, episodes and books, in this order, from
                            // this one on.
                            Button("Playlist", modifier = Modifier.weight(1f)) {
                                val episodes = Playing.isPodcast
                                val ids = if (episodes) Playing.queueForKeeping() else Playing.queueIds()
                                if (name.isNotBlank() && ids.isNotEmpty()) {
                                    if (episodes) EpisodeLists.create(name, ids.map { it.removePrefix("pod:") })
                                    else Playlists.create(name.trim(), ids)
                                    saving = false
                                    name = ""
                                }
                            }
                            Button("Queue", modifier = Modifier.weight(1f)) {
                                val ids = Playing.queueForKeeping()
                                if (name.isNotBlank() && ids.isNotEmpty()) {
                                    Sync.keepQueue(name, ids)
                                    Toast.makeText(
                                            ctxU,
                                            "Kept as the queue \"" + name.trim() + "\"",
                                            Toast.LENGTH_SHORT,
                                        )
                                        .show()
                                    saving = false
                                    name = ""
                                }
                            }
                            Button("Cancel", main = false, modifier = Modifier.weight(1f)) { saving = false }
                        }
                    }
                    if (picking)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Words("Your saved queues", 13, K.Soft)
                            for (q in Sync.queueNames()) Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClickLabel = "Play the queue " + q) {
                                        if (Playing.playQueue(q)) {
                                            picking = false
                                            lined = Playing.queue()
                                        } else
                                            Toast.makeText(
                                                    ctxU,
                                                    "Nothing in that queue can be found now",
                                                    Toast.LENGTH_SHORT,
                                                )
                                                .show()
                                    }
                                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Words(q, 15, bold = true)
                                    Words(count(Sync.queueIds(q).size, "item"), 12, K.Soft)
                                }
                                Box(
                                    Modifier.size(40.dp).clip(CircleShape).clickable(
                                        onClickLabel = "Forget the queue " + q
                                    ) {
                                        Sync.forgetQueue(q)
                                    },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    KueSettings.Icon(KueSettings.Icons.BIN, 18.dp, K.Soft, 2f)
                                }
                            }
                        }
                }
            }
        }
    }
}
