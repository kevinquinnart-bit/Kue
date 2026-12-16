package art.kquinn.kuesounds

// v2026.12.12: no box buttons on a phone (Kevin, 12 December 2026).

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** KueSounds' colours: KueTV's dark blue page, deeper blue boxes, and its yellow. */
/**
 * The row that is playing, open or chosen gets a short cyan bar at its left instead of a box round it (Kevin, 12 December
 * 2026: no boxes round list or choice rows on a phone; cyan marks where you are, design.md).
 */
internal fun Modifier.nowMark(on: Boolean): Modifier = if (!on) this else this.drawBehind {
    val w = 3.dp.toPx()
    val h = size.height * 0.6f
    drawRoundRect(K.KueBlue, topLeft = Offset(0f, (size.height - h) / 2f), size = Size(w, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2f))
}

object K {
    /** The page: dark blue, or black when chosen in Settings › Look and feel (CloudPlayer's black theme). */
    val Page: Color get() = if (PlayPrefs.changes >= 0 && PlayPrefs.black) Color.Black else Color(0xFF0E1626)
    /** Boxes on the page; see-through with the glass look (Settings › Look and feel), as in KueTV. */
    val Panel: Color get() = glassy(Color(0xFF16213A), 0.62f, 0.4f)
    val Raised: Color get() = glassy(Color(0xFF263A63), 0.7f, 0.5f)
    private val glassStep: Int get() = if (PlayPrefs.changes >= 0) PlayPrefs.glass else 0
    private fun glassy(solid: Color, soft: Float, strong: Float): Color = when (glassStep) {
        1 -> solid.copy(alpha = soft)
        2 -> solid.copy(alpha = strong)
        else -> solid
    }

    /**
     * Behind a whole screen: the page colour, or with the glass look a soft glow of the yellow from the top left fading to
     * a deeper page at the far corner, as KueTV's (Looks.backdrop), so the see-through boxes have something to show.
     */
    val Back: androidx.compose.ui.graphics.Brush
        get() = when (val g = glassStep) {
            0 -> androidx.compose.ui.graphics.SolidColor(Page)
            else -> androidx.compose.ui.graphics.Brush.radialGradient(
                listOf(androidx.compose.ui.graphics.lerp(Page, Accent, if (g == 2) 0.28f else 0.16f), Page, androidx.compose.ui.graphics.lerp(Page, Color.Black, 0.35f)),
                center = Offset(0f, 0f), radius = 2400f,
            )
        }
    /** The thin edge on fields, drop-downs and second-choice buttons, the same in every Kue app. */
    val Edge: Color get() = Soft.copy(alpha = 0.45f)
    val Accent = Color(0xFFFFD23F)
    val Ink = Color.White
    /** Soft grey text; nearly white with Stronger contrast on (Settings › Look and feel). */
    val Soft: Color get() = if (KueSettings.contrast) Color(0xFFE8EDF5) else Color(0xFFB9C2D3)
    /** The light blue of the Kue K: the second word of every Kue app's name ("TV", "Sounds"). */
    val KueBlue = Color(0xFF5CCEFF)
    /**
     * The name, KueSounds, only: Unbounded SemiBold (Kevin, 1 December 2026), wide and round, so the name reads as the
     * logo and not as more of the app's words, which stay Poppins. Free under the SIL Open Font License.
     */
    val Unbounded = FontFamily(androidx.compose.ui.text.font.Font(R.font.unbounded_semibold, FontWeight.SemiBold))

    val Poppins = FontFamily(
        Font(R.font.poppins_regular, FontWeight.Normal),
        Font(R.font.poppins_bold, FontWeight.Bold),
        Font(R.font.poppins_bold, FontWeight.SemiBold),
    )
}

/** The screens a person can be on, newest last. */
/**
 * KueSounds' slider (the spec's component sheet, 9 December 2026: "progress bar, yellow fill and thumb"): a round thumb
 * on a thin rounded track, filled up to the thumb, with no gap and no end dot. Used for every slider in the app.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@androidx.compose.runtime.Composable
fun KueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: androidx.compose.material3.SliderColors = androidx.compose.material3.SliderDefaults.colors(),
) {
    androidx.compose.material3.Slider(
        value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled, valueRange = valueRange, steps = steps,
        onValueChangeFinished = onValueChangeFinished, colors = colors,
        thumb = {
            androidx.compose.foundation.layout.Box(
                androidx.compose.ui.Modifier.size(18.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(if (enabled) colors.thumbColor else colors.disabledThumbColor),
            )
        },
        track = { state ->
            androidx.compose.material3.SliderDefaults.Track(
                sliderState = state, modifier = androidx.compose.ui.Modifier.height(5.dp), enabled = enabled, colors = colors,
                drawStopIndicator = null, drawTick = { _, _ -> }, thumbTrackGapSize = 0.dp,
            )
        },
    )
}

sealed class Screen {
    data object Home : Screen()
    data class AlbumPage(val key: String) : Screen()
    data class ArtistPage(val name: String) : Screen()
    data class FolderPage(val id: String?, val name: String) : Screen()
    data class GenrePage(val name: String) : Screen()
    data class ComposerPage(val name: String) : Screen()
    data object NowPlaying : Screen()
    data object Settings : Screen()
    data object PodcastFind : Screen()
    /** Name that song: the microphone, or what another app on the phone is playing (26 November 2026). */
    data object NameSong : Screen()
    data class ShowPage(val feed: String) : Screen()
    data class EpisodePage(val id: String) : Screen()
    data class PlaylistPage(val id: String) : Screen()
    /** YouTube's player. [tries]: found videos for a song, tried in turn when one can't play inside KueSounds. */
    data class YouTubePlayer(val url: String, val tries: List<String> = emptyList(), val name: String = "") : Screen()
    /** Books: Continue, Library and Browse (30 November 2026). */
    data object Books : Screen()
    data class BookPage(val id: String) : Screen()
    /** An ebook open for reading; [aloud]: start reading it aloud. */
    data class Reader(val id: String, val aloud: Boolean = false) : Screen()
    /** Most played songs, artists and genres. */
    data object Stats : Screen()
    /** Sleep, Relax, Focus or Meditation ([part]). */
    data class Relax(val part: String) : Screen()
    /** Making your own mix of sounds; [name]: one of your mixes to change, or blank for a new one. */
    data class RelaxMix(val part: String, val name: String) : Screen()
    /** A smart playlist, and making or changing one (blank id: a new one). */
    data class SmartList(val id: String) : Screen()
    data class SmartEdit(val id: String) : Screen()
    /** Every tag and what has it. */
    data object Tags : Screen()
    /** Your podcast clips. */
    data object Clips : Screen()
    data object WakeUp : Screen()
    data object Car : Screen()
    /** Find a song by words remembered from it. */
    data object LyricsFind : Screen()
}

/** The parts of the music, shown under Music (Kevin, 25 November 2026: all music under one category). */
// Singles are shown among the songs, each with its single's cover (Kevin, 25 November 2026: one less part).
// The parts of Music in their first order (Kevin, 30 November 2026: Playlists, Favourites, Songs, Albums first); his own
// order, set by holding and dragging a part, is PlayPrefs.musicOrder.
val musicViews = listOf(Tab.PLAYLISTS, Tab.FAVOURITES, Tab.SONGS, Tab.ALBUMS, Tab.ARTISTS, Tab.GENRES, Tab.COMPOSERS, Tab.ON_PHONE, Tab.FOLDERS)

/** The categories along the top: Music, then everything that isn't your own music. */
val topTabs = listOf(Tab.PODCASTS, Tab.RADIO, Tab.SPOTIFY, Tab.YOUTUBE)

enum class Tab(val label: String) {
    // The music first (Kevin, 25 November 2026), then everything else, in the order it was before.
    ALBUMS("Albums"), SONGS("Songs"), ARTISTS("Artists"), GENRES("Genres"), COMPOSERS("Composers"), PLAYLISTS("Playlists"), FAVOURITES("Favourites"), ON_PHONE("On phone"),
    PODCASTS("Podcasts"), RADIO("Radio"), SPOTIFY("Spotify"), YOUTUBE("YouTube"), FOLDERS("Folders"),
}

object Ui {
    /** Where Settings opens next: a group and section ("app|Library tools"), set by tapping the message on the main screen. */
    var settingsAt by mutableStateOf<String?>(null)

    /** A link shared to KueSounds from another app, to open. */
    var sharedLink by mutableStateOf<String?>(null)

    /** Voice (30 November 2026): ask what to play now, and what was done with the last thing said. */
    var askVoice by mutableStateOf(false)
    var voiceSaid by mutableStateOf("")

    /** The player's notice was tapped: open Now Playing. */
    var openPlayer by mutableStateOf(false)

    /** A sleep sounds part asked for by the sounds widget ("sleep", "relax", "focus", "meditate"); "" when none. */
    var openRelax by mutableStateOf("")

    /** A book opened with KueSounds from another app, to open. */
    var openBook by mutableStateOf<String?>(null)

    /** A song's video found by Watch it on YouTube, to open in KueSounds' own YouTube player. */
    var watch by mutableStateOf<Screen.YouTubePlayer?>(null)

    /** Signed in to Google Drive, and how to start signing in, for the screens that offer it. */
    var signedIn by mutableStateOf(false)
        private set
    private var signingInNow by mutableStateOf(false)
    private var signInTrouble by mutableStateOf("")
    private var startSignIn: () -> Unit = {}

    /** Settings › Help and about › Version and updates › Show the welcome screen. */
    private var showWelcome by mutableStateOf(false)

    @Composable
    fun App(signedIn: Boolean, signingIn: Boolean, signInProblem: String, onSignIn: () -> Unit) {
        Ui.signedIn = signedIn
        signingInNow = signingIn
        signInTrouble = signInProblem
        startSignIn = onSignIn
        // Settings › Look and feel › Text size: every word in the app drawn bigger or smaller.
        val d = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, d.fontScale * KueSettings.textScale),
        ) {
            Box(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding()) {
                // Opens without signing in (Kevin, 1 December 2026: not "dictating Google"): the welcome screen the first
                // time, then Home, where Add your music picks where the music is.
                @Suppress("UNUSED_VARIABLE") val seen = PlayPrefs.changes
                if (showWelcome || (!signedIn && !PlayPrefs.welcomed)) Welcome() else Main()
            }
        }
    }

    @Composable
    internal fun Words(
        text: String,
        size: Int = 16,
        colour: Color = K.Ink,
        bold: Boolean = false,
        lines: Int = 1,
        modifier: Modifier = Modifier,
        centre: Boolean = false,
        /**
         * One line that slides sideways to show the rest when it doesn't fit, never cut short (9 December 2026: the
         * player bar grew to half the screen with a long name at the largest text). With animations off, it wraps.
         */
        slide: Boolean = false,
        /**
         * A name: when it doesn't fit on one line, what is in brackets goes on a line of its own, not broken in the
         * middle (Kevin, 16 December 2026, on "Never Enough (Bright Light Bright Light Remix)": "Separate lines").
         */
        name: Boolean = false,
    ) {
        var apart by remember(text) { mutableStateOf(false) }
        // Never cut short with "…" (Kevin, 26 November 2026: nothing truncated at the normal text size). [lines] no
        // longer limits; words take the lines they need.
        val sliding = slide && !Motion.still()
        Text(
            if (apart) Plain.bracketsBelow(noEmoji(text)) else noEmoji(text), modifier = if (sliding) modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1_500) else modifier,
            maxLines = if (sliding) 1 else Int.MAX_VALUE, softWrap = !sliding, color = colour, fontSize = size.sp, fontFamily = K.Poppins,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = if (centre) TextAlign.Center else null, lineHeight = (size * 1.3f).sp,
            onTextLayout = { if (name && !apart && it.lineCount > 1) apart = true },
        )
    }

    /**
     * Words with any emoji taken out (Kevin, 26 November 2026: "never use stock emojis in apps I build", which takes in
     * the ones in other people's names for things, such as Spotify playlists called by a picture). Signs such as ©
     * and ® stay.
     */
    fun noEmoji(text: String): String = Plain.noEmoji(text)

    /** "Kue" in white and "Sounds" in the Kue blue, as KueTV's name is written. */
    @Composable
    private fun Brand(size: Int, modifier: Modifier = Modifier, fit: Boolean = false) {
        val name = androidx.compose.ui.text.buildAnnotatedString {
            append("Kue")
            withStyle(
                androidx.compose.ui.text.SpanStyle(
                    color = K.KueBlue,
                    shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC000000), androidx.compose.ui.geometry.Offset(0f, 2f), 6f),
                ),
            ) { append("Sounds") }
        }
        // On the home bar the name shrinks to fit beside the icons instead of being cut (Kevin, 30 November 2026:
        // "KueSou" truncated).
        if (fit) {
            androidx.compose.foundation.text.BasicText(
                name, modifier = modifier, maxLines = 1, softWrap = false,
                style = androidx.compose.ui.text.TextStyle(color = K.Ink, fontSize = size.sp, fontFamily = K.Unbounded, fontWeight = FontWeight.SemiBold),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = size.sp),
            )
            return
        }
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                append("Kue")
                // A soft dark shadow keeps the light blue clear on any background.
                withStyle(
                    androidx.compose.ui.text.SpanStyle(
                        color = K.KueBlue,
                        shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC000000), androidx.compose.ui.geometry.Offset(0f, 2f), 6f),
                    ),
                ) { append("Sounds") }
            },
            modifier = modifier, color = K.Ink, fontSize = size.sp, fontFamily = K.Unbounded, fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
    }

    /** The Kue K, the same mark as KueTV's. */
    @Composable
    private fun Mark(size: Dp) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.kue_mark),
            contentDescription = null,
            modifier = Modifier.size(size),
        )
    }

    /**
     * A button: its drawn icon and its words, no fill and no edge; the main one is yellow words (Kevin, 12 December 2026,
     * said many times: no clunky box buttons on a phone; only KueTV draws boxes, for the remote).
     */
    @Composable
    internal fun Button(label: String, main: Boolean = true, glyph: Glyph? = null, modifier: Modifier = Modifier, icon: String? = null, onClick: () -> Unit) {
        val ink = if (main) K.Accent else K.Ink
        Row(
            modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (glyph != null) {
                Sign(glyph, 20.dp, ink)
                Spacer(Modifier.width(10.dp))
            } else if (icon != null) {
                KueSettings.Icon(icon, 20.dp, ink, SongIcons.lineFor(icon, 2f), filled = icon == KueSettings.Icons.PLAY)
                Spacer(Modifier.width(10.dp))
            }
            Words(label, 16, ink, bold = main, centre = true, modifier = Modifier.padding(vertical = 8.dp))
        }
    }

    @Composable
    internal fun RoundButton(glyph: Glyph, label: String, size: Dp = 44.dp, onClick: () -> Unit) {
        Box(
            // Every close and back button: the drawn cross or arrow alone, no box (Kevin, 12 December 2026).
            Modifier.size(size).clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Sign(glyph, size * 0.5f, K.Ink) }
    }

    // ---------------------------------------------------------------------------------------------
    // Phone-first page parts (Kevin, 5 December 2026: "really designed with a TV in mind, big block buttons ... Instead of
    // back buttons use pull down and minimise or close, big text buttons should be icons ... Drop down menus that you can
    // see over the existing page").

    /**
     * A page opened over another, with no Back or close button: [content] puts the handle at its top and the modifier on
     * the box round its list. Pulling the handle down moves the page with the finger and closes it past a short way;
     * pulling the list down when it is already at its top closes it too. Let go early and it springs back.
     */
    @Composable
    internal fun PullPage(back: () -> Unit, content: @Composable (handle: @Composable () -> Unit, listBox: Modifier) -> Unit) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val scope = rememberCoroutineScope()
        val pull = remember { androidx.compose.animation.core.Animatable(0f) }
        val closeAt = with(density) { 120.dp.toPx() }
        val listBox = Modifier.pullToClose(back)
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = pull.value; alpha = 1f - (pull.value / (closeAt * 4f)).coerceIn(0f, 0.4f) }) {
            content({
                Box(
                    Modifier.fillMaxWidth().height(KueSettings.HANDLE_STRIP).draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { d -> scope.launch { pull.snapTo((pull.value + d).coerceAtLeast(0f)) } },
                        onDragStopped = { v -> if (pull.value > closeAt || v > 1_500f) back() else pull.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f)) },
                    ).semantics { contentDescription = "Pull down to close" },
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(width = 44.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(K.Soft.copy(alpha = 0.6f))) }
            }, listBox)
        }
    }

    /** A round icon button that dips a little while pressed (a spring), lit yellow when [lit]. */
    @Composable
    internal fun IconCircle(label: String, size: Dp = 52.dp, glyph: Glyph? = null, icon: String? = null, lit: Boolean = false, onClick: () -> Unit) {
        val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val down by press.collectIsPressedAsState()
        val k by androidx.compose.animation.core.animateFloatAsState(if (down && !Motion.still()) 0.9f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 600f), label = "press")
        // No circle round it (no boxes on a phone, 12 December 2026): the icon, yellow when lit.
        val ink = if (lit) K.Accent else K.Ink
        Box(
            Modifier.size(size).graphicsLayer { scaleX = k; scaleY = k }.clip(CircleShape)
                .clickable(interactionSource = press, indication = androidx.compose.material3.ripple(), onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) KueSettings.Icon(icon, size * 0.44f, ink, SongIcons.lineFor(icon, 2f)) else if (glyph != null) Sign(glyph, size * 0.44f, ink)
        }
    }

    /**
     * A ⋮ menu that drops down over the page, against the right-hand side of the screen (Kevin, 5 December 2026: "Drop
     * down needs to go to the right hand side"), just under the button that opened it. It grows from its top right corner
     * as it fades in (0.18s) and shrinks back the same way; it scrolls when it is taller than the room. Solid, even with
     * the glass look, so the page under it doesn't show through the words.
     */
    @Composable
    internal fun DropMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
        val shown = remember { androidx.compose.animation.core.MutableTransitionState(false) }
        shown.targetState = expanded
        if (!shown.currentState && !shown.targetState) return
        val density = androidx.compose.ui.platform.LocalDensity.current
        val margin = with(density) { 12.dp.roundToPx() }
        // Where the button is, so the menu stops above the bar along the bottom (Kevin, 6 December 2026: "overlaps").
        var anchorTop by remember { mutableFloatStateOf(0f) }
        Spacer(Modifier.size(1.dp).onGloballyPositioned { anchorTop = it.positionInWindow().y })
        val screenH = with(density) { androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp.toPx() }
        // The whole screen less the bar along the bottom: the menu moves up to fit rather than being cut short (Kevin,
        // 7 December 2026, on Now Playing's ⋮: "open up (full)").
        @Suppress("UNUSED_VARIABLE") val at = anchorTop
        val roomPx = (screenH - with(density) { (48 + if (Front.Nav.bar) 76 else 12).dp.toPx() }).coerceAtLeast(with(density) { 200.dp.toPx() })
        val room = with(density) { roomPx.toDp() }
        val place = remember(margin) {
            object : androidx.compose.ui.window.PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize,
                    layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize,
                ): androidx.compose.ui.unit.IntOffset {
                    val x = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
                    val below = anchorBounds.bottom + margin / 2
                    val y = if (below + popupContentSize.height <= windowSize.height - margin) below
                        else (windowSize.height - margin - popupContentSize.height).coerceAtLeast(margin)
                    return androidx.compose.ui.unit.IntOffset(x, y)
                }
            }
        }
        androidx.compose.ui.window.Popup(popupPositionProvider = place, onDismissRequest = onDismiss, properties = androidx.compose.ui.window.PopupProperties(focusable = true)) {
            val still = Motion.still()
            val corner = androidx.compose.ui.graphics.TransformOrigin(1f, 0f)
            androidx.compose.animation.AnimatedVisibility(
                visibleState = shown,
                enter = if (still) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)) +
                    androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(180), initialScale = 0.85f, transformOrigin = corner),
                exit = if (still) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) +
                    androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(120), targetScale = 0.9f, transformOrigin = corner),
            ) {
                val shape = RoundedCornerShape(16.dp)
                Column(Modifier.widthIn(min = 220.dp, max = 320.dp).heightIn(max = room).shadow(12.dp, shape).clip(shape).background(K.Panel.copy(alpha = 1f)).border(1.dp, K.Edge, shape)) {
                    // The closer: a handle at the top; tap it or push it up to close (Kevin, 6 December 2026: "need a closer").
                    Box(
                        Modifier.fillMaxWidth().height(24.dp).clickable(onClickLabel = "Close", onClick = onDismiss)
                            .draggable(orientation = Orientation.Vertical, state = rememberDraggableState { d -> if (d < -6f) onDismiss() }),
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(width = 40.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(K.Soft.copy(alpha = 0.6f))) }
                    Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = 8.dp), content = content)
                }
            }
        }
    }

    /** The lines of a ⋮ menu; each arrives just after the one above as the menu drops (the motion library's no. 13). */
    class MenuLines(val since: Long, val sheet: Boolean = false, val close: () -> Unit) {
        private var n = 0

        @Composable
        fun Line(label: String, icon: String? = null, glyph: Glyph? = null, below: String = "", lit: Boolean = false, keepOpen: Boolean = false, act: () -> Unit) {
            val c = if (lit) K.Accent else K.Ink
            val at = n++
            if (sheet) SheetLine(label, at, since, icon, glyph, below, lit) { if (!keepOpen) close(); act() }
            else androidx.compose.material3.DropdownMenuItem(
                modifier = with(Motion) { Modifier.arriving(at, since) },
                text = { Column { Words(label, 15, c, bold = lit); if (below.isNotEmpty()) Words(below, 12, K.Soft) } },
                leadingIcon = { if (icon != null) KueSettings.Icon(icon, 20.dp, c, SongIcons.lineFor(icon, 2f)) else if (glyph != null) Sign(glyph, 20.dp, c) },
                onClick = { if (!keepOpen) close(); act() },
            )
        }

        /** A small grey heading between groups of lines. */
        @Composable
        fun Heading(text: String) {
            Words(text, 13, K.Soft, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 2.dp))
        }
    }

    /**
     * A page's actions: one main button (Play), Shuffle as an icon, and everything else in ⋮, a sheet up from the bottom
     * like a song's own (Kevin, 16 December 2026, his pictures of the two side by side: "Repetition and confusing
     * layout"; "Bottom up is better", 7 December). It starts with the [cover], [title] and [about] of what it is for.
     * [since] is when the page opened, so the three arrive in turn. No Play when [onPlay] is null.
     */
    @Composable
    internal fun ActionRow(since: Long, onPlay: (() -> Unit)?, onShuffle: (() -> Unit)?, title: String, about: String, cover: File? = null, round: Boolean = false, playLabel: String = "Play", menu: @Composable MenuLines.() -> Unit) {
        var open by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onPlay != null) Box(with(Motion) { Modifier.weight(1f).arriving(0, since) }) { Button(playLabel, glyph = Glyph.PLAY, modifier = Modifier.fillMaxWidth(), onClick = onPlay) }
            else Spacer(Modifier.weight(1f))
            if (onShuffle != null) Box(with(Motion) { Modifier.arriving(1, since) }) { IconCircle("Shuffle", glyph = Glyph.SHUFFLE, onClick = onShuffle) }
            Box(with(Motion) { Modifier.arriving(2, since) }) {
                IconCircle("More", icon = KueSettings.Icons.MORE, lit = open) { open = true }
                if (open) Sheet({ open = false }) { _ ->
                    val opened = remember { System.currentTimeMillis() }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (cover != null) { Cover(cover, Modifier.size(60.dp), corner = 10.dp, glyphSize = 26.dp, round = round); Spacer(Modifier.width(14.dp)) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Words(title, 17, bold = true, lines = 2)
                            Words(about, 13, K.Soft, lines = 2)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    MenuLines(opened, sheet = true) { open = false }.menu()
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Signing in

    /**
     * The first screen (Kevin, 1 December 2026, picture B): the K, the name, then Listen, Discover and Experience, each
     * with its mark, then Start listening, which goes to Home with no sign-in, and Add your music.
     */
    @Composable
    private fun Welcome() {
        var adding by remember { mutableStateOf(false) }
        if (adding) AddMusicBox { adding = false }
        // Kevin's picture, 1 December 2026: glowing blue and yellow curves in two corners, a row of sound bars under the
        // name, three rings evenly spaced across the middle, a glowing yellow button, and Add your music between lines.
        Box(Modifier.fillMaxSize()) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { welcomeCurves() }
            Column(
                Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Sizes measured off Kevin's draft (1 December 2026): the K a quarter of the width less a bit, the name
                // under half the width, both closer together, and lower sound bars close under the name.
                Mark(85.dp)
                Spacer(Modifier.height(12.dp))
                // 25 in Unbounded is the width 30 was in Poppins (measured from the two fonts): just under half the screen,
                // as in Kevin's draft.
                Brand(25)
                Spacer(Modifier.height(6.dp))
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(44.dp)) { soundBars() }
                Spacer(Modifier.height(18.dp))
                // Three columns of one width, the middle one under the K. The width fits the space between the margins:
                // set to 104 each (312) on a phone with 304 between the margins, the row could not centre and ran 4 dp to
                // the right (Kevin's picture, 1 December 2026). Experience, the long word, in the middle, so the two
                // short words either side balance (Kevin, same day).
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val column = minOf(104.dp, maxWidth / 3)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        for ((word, icon, colour) in listOf(
                            Triple("Listen", MoreIcons.HEADPHONES, K.Accent),
                            Triple("Experience", MoreIcons.SPARKLE, K.Ink),
                            Triple("Discover", MoreIcons.COMPASS, K.KueBlue),
                        )) {
                            Column(Modifier.width(column), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(72.dp).border(2.5.dp, colour, CircleShape), contentAlignment = Alignment.Center) {
                                    KueSettings.Icon(icon, 28.dp, colour, 2f)
                                }
                                Spacer(Modifier.height(12.dp))
                                Words(word, 16, K.Ink, bold = true, centre = true)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(48.dp))
                Box(
                    Modifier.fillMaxWidth().height(58.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClickLabel = "Start listening") { PlayPrefs.welcomed = true; showWelcome = false },
                    contentAlignment = Alignment.Center,
                ) { Words("Start listening", 20, K.Accent, bold = true) }
                Spacer(Modifier.height(22.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(1.dp).background(K.Soft.copy(alpha = 0.4f)))
                    Box(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Add your sounds") { adding = true }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Words("Add your sounds", 17, K.Soft)
                    }
                    Box(Modifier.weight(1f).height(1.dp).background(K.Soft.copy(alpha = 0.4f)))
                }
            }
        }
    }

    /** The welcome screen's corners: a lit blue curve top left and bottom right, a yellow one inside each, with a soft glow. */
    private fun DrawScope.welcomeCurves() {
        val w = size.width
        val h = size.height
        val blue = Color(0xFF1E7BFF)
        val yellow = K.Accent
        fun glow(path: Path, brush: androidx.compose.ui.graphics.Brush, width: Float) {
            drawPath(path, brush, alpha = 0.10f, style = Stroke(width * 7f, cap = StrokeCap.Round))
            drawPath(path, brush, alpha = 0.22f, style = Stroke(width * 3f, cap = StrokeCap.Round))
            drawPath(path, brush, style = Stroke(width, cap = StrokeCap.Round))
        }
        val line = 2.5.dp.toPx()
        // Top left: from the left edge a fifth of the way down, up to the top edge two thirds across.
        val tl = Path().apply { moveTo(0f, h * 0.21f); cubicTo(w * 0.18f, h * 0.10f, w * 0.38f, h * 0.02f, w * 0.72f, 0f) }
        val tlFill = Path().apply { addPath(tl); lineTo(0f, 0f); close() }
        drawPath(tlFill, androidx.compose.ui.graphics.Brush.linearGradient(listOf(blue.copy(alpha = 0.22f), Color.Transparent), Offset(0f, 0f), Offset(w * 0.4f, h * 0.14f)))
        glow(tl, androidx.compose.ui.graphics.SolidColor(blue), line)
        // The yellow line just inside it, bright at the edge of the screen and fading out along the curve (no muddy mix
        // of yellow into blue).
        val tl2 = Path().apply { moveTo(0f, h * 0.245f); cubicTo(w * 0.16f, h * 0.14f, w * 0.32f, h * 0.07f, w * 0.62f, h * 0.035f) }
        glow(tl2, androidx.compose.ui.graphics.Brush.linearGradient(listOf(yellow, yellow.copy(alpha = 0f)), Offset(0f, h * 0.245f), Offset(w * 0.55f, h * 0.04f)), line * 0.8f)
        // Bottom right: the same turned round.
        val br = Path().apply { moveTo(w, h * 0.80f); cubicTo(w * 0.82f, h * 0.90f, w * 0.62f, h * 0.98f, w * 0.18f, h) }
        val brFill = Path().apply { addPath(br); lineTo(w, h); close() }
        drawPath(brFill, androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color.Transparent, blue.copy(alpha = 0.22f)), Offset(w * 0.6f, h * 0.86f), Offset(w, h)))
        glow(br, androidx.compose.ui.graphics.SolidColor(blue), line)
        val br2 = Path().apply { moveTo(w, h * 0.755f); cubicTo(w * 0.84f, h * 0.86f, w * 0.68f, h * 0.93f, w * 0.38f, h * 0.965f) }
        glow(br2, androidx.compose.ui.graphics.Brush.linearGradient(listOf(yellow, yellow.copy(alpha = 0f)), Offset(w, h * 0.755f), Offset(w * 0.45f, h * 0.96f)), line * 0.8f)
    }

    /** A still row of sound-meter bars in the Kue blue, tallest near the middle, fading out to both sides, on a soft glow. */
    private fun DrawScope.soundBars() {
        val w = size.width
        val h = size.height
        val columns = 33
        val pitch = w / columns
        val barW = pitch * 0.62f
        val seg = 3.dp.toPx()
        val gap = 1.8.dp.toPx()
        val floor = h - 4.dp.toPx()
        // Fixed heights, so it looks the same every time: a wave with a little unevenness.
        for (i in 0 until columns) {
            val x = i * pitch + (pitch - barW) / 2f
            val fromMiddle = kotlin.math.abs(i - (columns - 1) / 2f) / ((columns - 1) / 2f)
            val fade = (1f - fromMiddle).coerceIn(0f, 1f)
            val tall = (0.25f + 0.75f * kotlin.math.abs(kotlin.math.sin(i * 1.37f + 0.6f)) * (0.45f + 0.55f * fade)).coerceIn(0.15f, 1f)
            val segments = ((floor * tall) / (seg + gap)).toInt().coerceAtLeast(1)
            for (k in 0 until segments) {
                val top = floor - (k + 1) * (seg + gap) + gap
                val a = (0.25f + 0.75f * fade) * (1f - 0.5f * k / segments.toFloat())
                drawRect(K.KueBlue.copy(alpha = a.coerceIn(0.06f, 1f)), Offset(x, top), Size(barW, seg))
            }
        }
        // A soft light rising from under the bars, as in the draft.
        drawRect(
            androidx.compose.ui.graphics.Brush.radialGradient(
                listOf(K.KueBlue.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(w / 2f, floor), radius = w * 0.45f,
            ),
            Offset(0f, h * 0.35f), Size(w, h * 0.65f),
        )
        // The glow along the bottom.
        drawRect(
            androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, K.KueBlue.copy(alpha = 0.55f), Color.Transparent)),
            Offset(0f, floor + 1.dp.toPx()), Size(w, 2.dp.toPx()),
        )
    }

    /**
     * Where the music is, picked by the person, not set to Google (Kevin, 1 December 2026). Google Drive is the one place
     * KueSounds can read music from today.
     */
    @Composable
    private fun AddMusicBox(onClose: () -> Unit) {
        androidx.compose.ui.window.Dialog(onDismissRequest = onClose) { Ui.Grab {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(K.Panel).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Words("Where is your music?", 19, bold = true)
                Words("KueSounds plays it from there. Radio, podcasts, Relax and Meditation work without it.", 14, K.Soft, lines = 3)
                if (signingInNow) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = K.Accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Words("Opening Google…", 15, K.Soft)
                    }
                } else {
                    Front.LinkRow(MoreIcons.CLOUD, "Google Drive", "Pick the Google account your music is in") { startSignIn() }
                }
                if (signInTrouble.isNotBlank()) Words(signInTrouble, 14, K.Accent, lines = 6)
                Button("Not now", main = false, modifier = Modifier.fillMaxWidth(), onClick = onClose)
            }
        } }
    }

    /** On Home and in Music while not signed in: a box that opens the choice of where the music is. */
    @Composable
    internal fun AddMusic() {
        var adding by remember { mutableStateOf(false) }
        // Signed in while it is open: it closes itself.
        if (adding && !signedIn) AddMusicBox { adding = false }
        val again = Scanner.data.tracks.isNotEmpty()
        Front.LinkRow(
            MoreIcons.CLOUD,
            if (again) "Sign in to your music again" else "Add your sounds",
            if (again) "Google took the sign-in back" else "Choose where your music is",
        ) { adding = true }
    }

    // ---------------------------------------------------------------------------------------------
    // The library

    /** The pages to open on instead of Home; set only by the screen pictures made in each build (ScreensTest). */
    internal var startStack: List<Screen>? = null

    @Composable
    private fun Main() {
        var stack by remember { mutableStateOf(startStack ?: listOf<Screen>(Screen.Home)) }
        // Each screen in the stack keeps what it had (what was searched, how far down a list was scrolled), so Back
        // or Close returns to it just as it was left (Kevin, 26 November 2026: back to the search results, not the start).
        val kept = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        val keyAt = { i: Int, sc: Screen -> "$i:$sc" }
        val go: (Screen) -> Unit = { stack = stack + it }
        val back: () -> Unit = {
            if (stack.size > 1) {
                kept.removeState(keyAt(stack.lastIndex, stack.last()))
                stack = stack.dropLast(1)
            }
        }
        // A link shared to KueSounds from YouTube, YouTube Music or Spotify.
        val shared = sharedLink
        LaunchedEffect(shared) {
            if (shared == null) return@LaunchedEffect
            sharedLink = null
            if (YouTube.read(shared) != null) go(Screen.YouTubePlayer(shared))
            else if (!SpotifyLink.playLink(shared)) Unit
        }
        BackHandler(enabled = stack.size > 1, onBack = back)
        // Two or more pages in (an album from an artist from a search): a cross on the right goes straight back to the
        // start, as well as the back arrow on the left going one page back (Kevin, 29 November 2026: "a cancel out of
        // page more deep into the app rather than rely on the back arrow").
        val closeAll: (() -> Unit)? = if (stack.size > 2) ({
            for (i in 1 until stack.size) kept.removeState(keyAt(i, stack[i]))
            stack = listOf(stack.first())
        }) else null
        // Say what to play: Android's speech screen, then the music (KueSounds' microphone, or the shortcut).
        val ctxVoice = LocalContext.current
        val listen = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
            val words = r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (words.isNotBlank()) Voice.playWhenReady(ctxVoice, words) { voiceSaid = it }
        }
        LaunchedEffect(askVoice) {
            if (!askVoice) return@LaunchedEffect
            askVoice = false
            runCatching { listen.launch(Voice.askIntent()) }.onFailure { voiceSaid = "This phone has no speech service." }
        }
        LaunchedEffect(voiceSaid) {
            if (voiceSaid.isEmpty()) return@LaunchedEffect
            android.widget.Toast.makeText(ctxVoice, voiceSaid, android.widget.Toast.LENGTH_LONG).show()
            voiceSaid = ""
        }
        // The player's notice tapped: Now Playing, full size.
        val playerAsked = openPlayer
        LaunchedEffect(playerAsked) {
            if (!playerAsked) return@LaunchedEffect
            openPlayer = false
            if (Playing.active && stack.lastOrNull() != Screen.NowPlaying) go(Screen.NowPlaying)
        }
        // The sounds widget tapped: that part of the sleep sounds.
        val relaxAsked = openRelax
        LaunchedEffect(relaxAsked) {
            if (relaxAsked.isEmpty()) return@LaunchedEffect
            openRelax = ""
            go(Screen.Relax(relaxAsked))
        }
        // A book opened with KueSounds from another app: straight into it.
        val bookAsked = openBook
        LaunchedEffect(bookAsked) {
            if (bookAsked == null) return@LaunchedEffect
            openBook = null
            val b = Books.get(bookAsked) ?: return@LaunchedEffect
            go(if (b.audio) Screen.BookPage(b.id) else Screen.Reader(b.id))
        }
        val wanted = watch
        LaunchedEffect(wanted) {
            if (wanted == null) return@LaunchedEffect
            watch = null
            go(wanted)
        }

        val data = Scanner.data
        val view = Scanner.view
        val albums = view.albums
        val artists = view.artists
        val songs = view.songs

        // The whole page moves down with a pull on its handle (Kevin, 6 December 2026: on Songs only the little bar slid
        // down over the page), and springs back if let go early.
        val pagePull = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(stack.size, stack.last()) { pagePull.snapTo(0f) }
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f).graphicsLayer { translationY = pagePull.value; alpha = 1f - (pagePull.value / 2400f).coerceIn(0f, 0.35f) }) {
                androidx.compose.runtime.CompositionLocalProvider(LocalCloseAll provides closeAll, LocalPagePull provides pagePull) {
                val top = stack.last()
                kept.SaveableStateProvider(keyAt(stack.lastIndex, top)) {
                when (val s = top) {
                    Screen.Home -> Home(albums, artists, songs, go)
                    is Screen.AlbumPage -> (view.byKey[s.key] ?: Scanner.renamed[s.key]?.let { id -> albums.firstOrNull { al -> al.tracks.any { it.id == id } } })
                        ?.let { AlbumPage(it, back, go) } ?: Gone(back)
                    is Screen.ArtistPage -> artists.firstOrNull { it.name == s.name }?.let { ArtistPage(it, back, go) } ?: Gone(back)
                    is Screen.FolderPage -> FolderPage(s, data, back, go)
                    is Screen.GenrePage -> GenrePage(s.name, albums, back, go)
                    is Screen.ComposerPage -> ComposerPage(s.name, back, go)
                    Screen.NowPlaying -> NowPlaying(back, go)
                    Screen.Settings -> Settings(back, go)
                    Screen.PodcastFind -> PodUi.Find(back, go)
                    Screen.NameSong -> NameUi.Page(back)
                    is Screen.ShowPage -> PodUi.ShowPage(s.feed, back, go)
                    is Screen.EpisodePage -> PodUi.EpisodePage(s.id, back, go)
                    is Screen.PlaylistPage -> ListUi.Page(s.id, back, go)
                    is Screen.YouTubePlayer -> OnlineUi.YouTubePlayer(s.url, back, s.tries, s.name)
                    Screen.Books -> BookUi.Home(back, go)
                    is Screen.BookPage -> BookUi.Page(s.id, back, go)
                    is Screen.Reader -> BookUi.Reader(s.id, s.aloud, back)
                    Screen.Stats -> StatsUi.Page(back, go)
                    is Screen.Relax -> RelaxUi.Page(s.part, back, go)
                    is Screen.RelaxMix -> RelaxUi.MixPage(s.part, s.name, back)
                    is Screen.SmartList -> ExtrasUi.SmartPage(s.id, back, go)
                    is Screen.SmartEdit -> ExtrasUi.SmartEditPage(s.id, back, go)
                    Screen.Tags -> ExtrasUi.TagsPage(back, go)
                    Screen.Clips -> ExtrasUi.ClipsPage(back, go)
                    Screen.WakeUp -> AlarmUi.Page(back)
                    Screen.Car -> CarUi.Page(back, go)
                    Screen.LyricsFind -> LyricsFindUi.Page(back, go)
                }
                }
                }
            }
            if (stack.last() != Screen.NowPlaying && stack.last() !is Screen.Reader && stack.last() != Screen.Car && Playing.active) MiniPlayer { go(Screen.NowPlaying) }
            // Home, Library, Search and Favourites along the bottom, under the small player (Kevin, 6 December 2026).
            Front.Nav.bar = stack.last() == Screen.Home && Front.Nav.area.isNotEmpty()
            if (stack.last() == Screen.Home) Front.BottomBar()
        }
    }

    /** Back to the start, when two or more pages in (see Main). Null on the first page down. */
    val LocalCloseAll = androidx.compose.runtime.staticCompositionLocalOf<(() -> Unit)?> { null }

    /** Whether words on screen can be held to select and copy; read by [Grab]. */
    var textGrabOn by mutableStateOf(true)

    /**
     * Every page and pop-up's words can be held to select and copy (Kevin, 6 December 2026: "enable text grab in all kue
     * apps until completion"). A pop-up is a window of its own, so each one is wrapped as well as the app.
     */
    @Composable
    internal fun Grab(content: @Composable () -> Unit) {
        if (textGrabOn) androidx.compose.foundation.text.selection.SelectionContainer { content() } else content()
    }

    /**
     * Pull anywhere on a page down from its top to close it, the whole page following the finger (Kevin, 6 December
     * 2026, on Settings: "whole area pull downable"). Put before the page's own scrolling, so it gets what the page
     * can't use: a pull down once the page is at its top. Let go past the line, or flick, and it closes; else it springs
     * back.
     */
    @Composable
    internal fun Modifier.pullToClose(back: () -> Unit): Modifier {
        val page = LocalPagePull.current ?: return this.nestedScroll(KueSettings.rememberPullToClose(back))
        val scope = rememberCoroutineScope()
        val closeAt = with(androidx.compose.ui.platform.LocalDensity.current) { 110.dp.toPx() }
        val close = androidx.compose.runtime.rememberUpdatedState(back)
        val conn = remember(page) {
            object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                var at = 0f
                override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                    // Pulled down a bit and now pushing back up: the page goes up first, before the list scrolls.
                    if (available.y < 0f && at > 0f) {
                        val use = kotlin.math.max(available.y, -at)
                        at += use
                        scope.launch { page.snapTo(at) }
                        return androidx.compose.ui.geometry.Offset(0f, use)
                    }
                    return androidx.compose.ui.geometry.Offset.Zero
                }
                override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                    if (available.y > 0f && source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) {
                        at += available.y * 0.7f
                        scope.launch { page.snapTo(at) }
                        return androidx.compose.ui.geometry.Offset(0f, available.y)
                    }
                    return androidx.compose.ui.geometry.Offset.Zero
                }
                override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                    if (at <= 0f) return androidx.compose.ui.unit.Velocity.Zero
                    val far = at > closeAt || available.y > 1_500f
                    at = 0f
                    if (far) { Scanner.note("page closed by pulling down"); page.snapTo(0f); close.value() }
                    else page.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f))
                    return available
                }
            }
        }
        return this.nestedScroll(conn)
    }

    /** How far the page on screen is pulled down by its handle, so the whole page follows the finger. */
    val LocalPagePull = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>?> { null }

    /** The cross on the right of a page's top row that goes back to the start; nothing when only one page in. */
    @Composable
    internal fun CloseAll() {
        // No cross on pages (Kevin, 6 December 2026: "remove X on pages"): pages close by pulling down.
    }

    /** A page's top row with only the back arrow: back on the left, and the close cross on the right when deep in. */
    @Composable
    internal fun TopBack(back: () -> Unit) {
        // A handle in place of the Back button (Kevin, 6 December 2026: "remove [back] + pull down for all pages").
        PullHandle(back)
    }

    /**
     * The handle at the top of a page, in place of a Back button (Kevin, 6 December 2026: "remove [back] + pull down for
     * all pages"). Pull it down and the page goes back; it follows the finger and springs back if let go early. A tap on
     * it goes back too, for anyone who can't drag.
     */
    @Composable
    internal fun PullHandle(back: () -> Unit, modifier: Modifier = Modifier) {
        val scope = rememberCoroutineScope()
        // The page itself when it can move (every page shown in the app's page area); else just this bar.
        val page = LocalPagePull.current
        val own = remember { androidx.compose.animation.core.Animatable(0f) }
        val pull = page ?: own
        val closeAt = with(androidx.compose.ui.platform.LocalDensity.current) { 110.dp.toPx() }
        Box(
            modifier.fillMaxWidth().height(KueSettings.HANDLE_STRIP)
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { d -> scope.launch { pull.snapTo((pull.value + d).coerceAtLeast(0f)) } },
                    onDragStopped = { v -> if (pull.value > closeAt || v > 1_500f) { Scanner.note("page closed by pulling down" + if (page != null) "" else " (bar only)"); pull.snapTo(0f); back() } else pull.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 500f)) },
                )
                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClickLabel = "Back", onClick = back)
                .semantics { contentDescription = "Pull down to go back" },
            contentAlignment = Alignment.Center,
        ) {
            val stretch = (pull.value / closeAt).coerceIn(0f, 1f)
            Box(
                Modifier.graphicsLayer { translationY = if (page != null) 0f else pull.value * 0.4f }.size(width = (44 + 20 * stretch).dp, height = 5.dp).clip(RoundedCornerShape(3.dp))
                    .background(if (stretch >= 1f) K.Accent else K.Soft.copy(alpha = 0.6f)),
            )
        }
    }

    /**
     * THE page header, the same on every page of KueSounds and every Kue app (Kevin, 6 December 2026: "a consistent
     * approach ... one big pullable area"): the handle strip, then the name in the middle with one line under it, and at
     * most a button or two on the right. The whole of it is the pull area: pull anywhere on it and the page follows the
     * finger; past the line it closes, else it springs back. A tap on the handle goes back too. Same sizes as the pop-ups'
     * header (KueSettings.PanelHeader), so a page and a pop-up look alike.
     */
    @Composable
    internal fun PageTop(title: String, line: String = "", back: () -> Unit, right: (@Composable () -> Unit)? = null) {
        val scope = rememberCoroutineScope()
        val page = LocalPagePull.current
        val own = remember { androidx.compose.animation.core.Animatable(0f) }
        val pull = page ?: own
        val closeAt = with(androidx.compose.ui.platform.LocalDensity.current) { 110.dp.toPx() }
        // In the same box as the bar along the bottom: its colour and its edge (Kevin, 7 December 2026: "match box style").
        Column(
            Modifier.fillMaxWidth()
                .graphicsLayer { translationY = if (page != null) 0f else own.value * 0.5f }
                .clip(RoundedCornerShape(16.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(16.dp))
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { d -> scope.launch { pull.snapTo((pull.value + d).coerceAtLeast(0f)) } },
                    onDragStopped = { v ->
                        if (pull.value > closeAt || v > 1_500f) { Scanner.note("page closed by pulling down"); pull.snapTo(0f); back() }
                        else pull.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f))
                    },
                )
                .semantics { contentDescription = "$title. Pull down to go back" },
        ) {
            val stretch = (pull.value / closeAt).coerceIn(0f, 1f)
            Box(
                Modifier.fillMaxWidth().height(KueSettings.HANDLE_STRIP)
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClickLabel = "Back", onClick = back),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(width = (44 + 20 * stretch).dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(if (stretch >= 1f) K.Accent else K.Soft.copy(alpha = 0.6f)))
            }
            Box(Modifier.fillMaxWidth().heightIn(min = KueSettings.TITLE_ROW).padding(start = 8.dp, end = 8.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
                Column(Modifier.padding(horizontal = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Words(title, KueSettings.TITLE_SP, bold = true, lines = 1, centre = true)
                    if (line.isNotEmpty()) Words(line, 13, K.Soft, lines = 1, centre = true)
                }
                if (right != null) Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) { right() }
            }
        }
    }

    @Composable
    private fun Gone(back: () -> Unit) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            PullHandle(back)
            Spacer(Modifier.height(20.dp))
            Words("This is no longer in your music.", 17, K.Soft)
        }
    }

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Composable
    private fun Home(albums: List<Album>, artists: List<Artist>, songs: List<Track>, go: (Screen) -> Unit) {
        // Opens on the part chosen in Settings (CloudPlayer's "default screen").
        var tab by rememberSaveable { mutableStateOf(Tab.entries.firstOrNull { it.name == PlayPrefs.startPart } ?: Tab.ALBUMS) }
        var query by rememberSaveable { mutableStateOf("") }
        // The phone's Back goes back one step (Kevin, 27 November 2026): clears a search, then returns to the part shown
        // before (Songs back to Albums, Radio back to Music), and only then leaves KueSounds.
        val trail = remember { androidx.compose.runtime.mutableStateListOf<Tab>() }
        var shownTab by remember { mutableStateOf(tab) }
        var stepping by remember { mutableStateOf(false) }
        LaunchedEffect(tab) {
            if (tab != shownTab) {
                if (!stepping) { trail.remove(shownTab); trail.add(shownTab) }
                stepping = false
                shownTab = tab
            }
        }
        // The search box shows once the search icon is tapped (Kevin, 29 November 2026: "move to search icon").
        var searching by rememberSaveable { mutableStateOf(false) }
        var fixing by remember { mutableStateOf(false) }
        // The landing page: big boxes for Music, Playlists, Podcasts and the rest, each with what is in it (Kevin, 30
        // November 2026: "a nice landing page... each section box could say eg 2,866 songs, 53 new podcasts"). KueSounds
        // opens on it; the K and the name, or Back, come back to it.
        var landing by rememberSaveable { mutableStateOf(true) }
        val enter = { t: Tab -> trail.clear(); tab = t; shownTab = t; landing = false; query = ""; searching = false }
        // The bar along the bottom, for the part showing (Kevin, 7 December 2026): a place asked for, and which is showing.
        LaunchedEffect(Front.Nav.want) {
            val w = Front.Nav.want ?: return@LaunchedEffect
            when {
                w.startsWith("tab:") -> Tab.entries.firstOrNull { it.name == w.removePrefix("tab:") }?.let { enter(it) }
                w.startsWith("pod:") -> PodUi.view = w.removePrefix("pod:")
            }
            Front.Nav.want = null
        }
        Front.Nav.area = when {
            landing || searching || query.isNotBlank() -> ""
            tab in musicViews -> "music"
            tab == Tab.PODCASTS -> "podcasts"
            else -> ""
        }
        Front.Nav.at = when (Front.Nav.area) {
            "music" -> "tab:" + tab.name
            "podcasts" -> "pod:" + PodUi.view
            else -> ""
        }
        BackHandler(enabled = searching || query.isNotBlank() || trail.isNotEmpty() || !landing) {
            if (searching || query.isNotBlank()) { query = ""; searching = false }
            else if (trail.isNotEmpty()) { stepping = true; tab = trail.removeAt(trail.lastIndex) }
            else landing = true
        }
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // The K and the name with the icons show on the front page and while searching; a section's own page has
                // its back arrow, name and cross instead (Kevin's mock-up, 30 November 2026).
                if (landing || searching || query.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The K and the name take you home: Albums, nothing searched (Kevin, 25 November 2026).
                    Row(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Home") { landing = true; query = ""; searching = false; trail.clear() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Mark(36.dp)
                        Spacer(Modifier.width(10.dp))
                        Brand(24, Modifier.weight(1f), fit = true)
                    }
                    // What is left to check: a spanner with how many, opening a pop-up of the ways to fix them.
                    val view0 = Scanner.view
                    val toCheck = remember(Scanner.data, view0, Scanner.running) { Scanner.left(view0, Scanner.data).total }
                    if (toCheck > 0 && !Scanner.running && !Fixer.running) {
                        TopIcon(KueSettings.Icons.FIX, toCheck.toString() + " music files to check", on = fixing, badge = if (toCheck > 99) "99+" else toCheck.toString(), tint = K.Accent) { fixing = !fixing }
                        Spacer(Modifier.width(6.dp))
                    }
                    // Cast is in Settings › Playback and on the player, not up here (Kevin, 30 November 2026: room for the bigger name).
                    TopIcon(KueSettings.Icons.SEARCH, "Search everything", on = searching || query.isNotBlank()) {
                        if (searching || query.isNotBlank()) { searching = false; query = "" } else searching = true
                    }
                    Spacer(Modifier.width(6.dp))
                    // The tools used now and then, in one ⋮ that drops down on the right (Kevin, 6 December 2026, from his draft:
                    // Car mode, Sound, Wake-up and the rest were big boxes on the front page).
                    var tools by remember { mutableStateOf(false) }
                    Box {
                        TopIcon(KueSettings.Icons.MORE, "More", on = tools) { tools = true }
                        DropMenu(expanded = tools, onDismiss = { tools = false }) {
                            val opened = remember(tools) { System.currentTimeMillis() }
                            with(MenuLines(opened) { tools = false }) {
                                Heading("Find music")
                                Line("Name that song", icon = SongIcons.WAVE) { go(Screen.NameSong) }
                                Line("Say what to play", icon = KueSettings.Icons.MIC) { askVoice = true }
                                Line("Find by the words", icon = MoreIcons.FIND_WORDS) { go(Screen.LyricsFind) }
                                Line("Most played", icon = MoreIcons.CHART) { go(Screen.Stats) }
                                Heading("Elsewhere")
                                Line("Spotify", icon = KueSettings.Icons.MUSIC) { enter(Tab.SPOTIFY) }
                                Line("YouTube", icon = KueSettings.Icons.VIDEO) { enter(Tab.YOUTUBE) }
                                Heading("Tools")
                                Line("Car mode", icon = MoreIcons.CAR) { go(Screen.Car) }
                                Line("Wake-up music", icon = MoreIcons.ALARM, below = Alarm.summary()) { go(Screen.WakeUp) }
                                Line("Sound", icon = KueSettings.Icons.EQUALISER) { settingsAt = "app|Sound profiles"; go(Screen.Settings) }
                            }
                        }
                    }
                    // Settings back up here: the front page has no bar along the bottom now (Kevin, 7 December 2026).
                    Spacer(Modifier.width(6.dp))
                    RoundButton(Glyph.GEAR, "Settings", 40.dp) { go(Screen.Settings) }

                }
                // The spanner's choices drop down from the top bar, over nothing below (Kevin, 30 November 2026: "drop down").
                androidx.compose.animation.AnimatedVisibility(
                    fixing,
                    enter = androidx.compose.animation.expandVertically(androidx.compose.animation.core.tween(220)) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
                    exit = androidx.compose.animation.shrinkVertically(androidx.compose.animation.core.tween(180)) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(140)),
                ) { FixPopup(go) { fixing = false } }
                }
                BackHandler(enabled = fixing) { fixing = false }
                if (searching || query.isNotBlank()) SearchBox(query, focus = searching && query.isEmpty()) { query = it }
                if (query.isBlank() && !landing) {
                    // The music part last shown, so Music opens where it was left.
                    var lastMusic by rememberSaveable { mutableStateOf(if (tab in musicViews) tab else PlayPrefs.musicOrder().first()) }
                    if (tab in musicViews) lastMusic = tab
                    val inMusic = tab in musicViews
                    // The row of Music, Podcasts, Radio... is gone: those are the landing page's boxes now. Outside Music, the
                    // part's name, with Back to the landing page.
                    // The section's top: back, its name, search and the cross; then its header box (Kevin's mock-up).
                    val nf = { x: Int -> String.format("%,d", x) }
                    val head: Pair<String, String> = when (tab) {
                        Tab.SONGS -> KueSettings.Icons.MUSIC to nf(Scanner.view.songs.size) + " songs · " + nf(Scanner.view.albums.size) + " albums"
                        Tab.ALBUMS -> SongIcons.ALBUM to nf(Scanner.view.albums.size) + " albums"
                        Tab.ARTISTS -> KueSettings.Icons.PERSON to nf(Scanner.view.artists.size) + " artists"
                        Tab.GENRES -> KueSettings.Icons.GENRE to "Your music by its kind"
                        Tab.COMPOSERS -> KueSettings.Icons.COMPOSER to "Who wrote it"
                        Tab.PLAYLISTS -> KueSettings.Icons.PLAYLIST to remember(Sync.entries) { Playlists.all().size + SmartLists.all().size }.let { if (it == 0) "Make your first playlist" else nf(it) + if (it == 1) " playlist" else " playlists" }
                        Tab.FAVOURITES -> KueSettings.Icons.STAR to remember(Sync.entries) { Sync.favouriteIds().size }.let { nf(it) + if (it == 1) " song" else " songs" }
                        Tab.ON_PHONE -> KueSettings.Icons.PHONE to "Saved to play with no internet"
                        Tab.FOLDERS -> MoreIcons.FOLDER to "As they are in your Drive"
                        Tab.PODCASTS -> KueSettings.Icons.PODCAST to remember(Podcasts.shows, Podcasts.episodes) { Podcasts.shows.sumOf { Podcasts.unplayedCount(it.feed) } }.let { n ->
                            if (Podcasts.shows.isEmpty()) "Find a show" else nf(Podcasts.shows.size) + " shows" + if (n > 0) " · " + nf(n) + " new episodes" else "" }
                        Tab.RADIO -> KueSettings.Icons.RADIO to "Live stations"
                        Tab.SPOTIFY -> KueSettings.Icons.MUSIC to if (SpotifyLink.connected) "Connected" else "Not linked yet"
                        Tab.YOUTUBE -> KueSettings.Icons.VIDEO to "Music videos"
                    }
                    // Shuffle is in the ⋮ menu now, a group of its own above Show as and Sort by (Kevin, 5 December 2026).
                    Front.SectionTop(head.first, tab.label, head.second, back = { landing = true }, header = true, extra = {
                        // Search, how it is shown, picking and sorting, all in one ⋮ in the header (Kevin, 1 December 2026:
                        // "search icon to within more, and move up to bar"). Parts with nothing else keep the search icon.
                        if (tab in Views.defaults || sortsFor(tab) != null || shuffleHere != null || Playing.shuffle) HeaderMenu(tab) { searching = true }
                        else TopIcon(KueSettings.Icons.SEARCH, "Search everything") { searching = true }
                        Spacer(Modifier.width(6.dp))
                    })
                    // Under Music: its parts, and how the one showing is laid out.
                    if (inMusic) Row(verticalAlignment = Alignment.CenterVertically) {
                        // The parts chosen in Settings (CloudPlayer's "navigation drawer: show or hide items"), in his order.
                        val hidden = PlayPrefs.changes.let { PlayPrefs.hiddenParts }
                        // The parts on the bar along the bottom aren't repeated here.
                        MusicParts(tab, hidden + Front.barParts.map { it.name }, Modifier.weight(1f)) { tab = it }
                    }
                }
                Status(go)
            }
            // Pull down on a music list to look for new music (the motion library's pull to refresh, Kevin 2 December
            // 2026). The spinner shows a moment; the look itself is shown in the line above, as before.
            var pulled by remember { mutableStateOf(false) }
            LaunchedEffect(pulled) { if (pulled) { delay(1200); pulled = false } }
            val pullable = !landing && query.isBlank() && tab in listOf(Tab.ALBUMS, Tab.SONGS, Tab.ARTISTS, Tab.GENRES, Tab.COMPOSERS) && Scanner.data.tracks.isNotEmpty()
            val part: @Composable () -> Unit = {
                when {
                    landing && query.isBlank() -> Landing(go) { enter(it) }
                    // Podcasts don't need any music in the Drive.
                    tab == Tab.PODCASTS && query.isBlank() -> PodUi.Home(go)
                    tab == Tab.RADIO && query.isBlank() -> OnlineUi.RadioTab()
                    tab == Tab.SPOTIFY && query.isBlank() -> OnlineUi.SpotifyTab()
                    tab == Tab.YOUTUBE && query.isBlank() -> OnlineUi.YouTubeTab(go)
                    tab == Tab.PLAYLISTS && query.isBlank() && Scanner.data.tracks.isNotEmpty() -> ListUi.Home(go, Views.layout(Tab.PLAYLISTS))
                    query.isNotBlank() -> {
                        val results = remember(query, albums) { Library.search(query, Scanner.data.tracks, albums, artists) }
                        // Everything else too: playlists, genres, podcasts and their episodes, books, sounds and radio
                        // (Kevin, 3 December 2026: "find all sound + podcasts etc").
                        val genres = remember(Scanner.data) { Scanner.data.tracks.map { Library.shownGenre(it, Scanner.data) }.filter { it.isNotBlank() }.distinct().sorted() }
                        val more = remember(query, genres, Podcasts.shows, Podcasts.episodes, Books.books) { searchElsewhere(query, genres, go) }
                        SearchResults(results, more, go)
                    }
                    Scanner.data.tracks.isEmpty() -> Empty()
                    tab == Tab.ALBUMS -> AlbumsPart(albums, Tab.ALBUMS, go)
                    tab == Tab.ARTISTS -> ArtistList(artists, Views.layout(Tab.ARTISTS), go)
                    tab == Tab.GENRES -> GenreList(albums, Views.layout(Tab.GENRES), go)
                    tab == Tab.COMPOSERS -> ComposerList(Views.layout(Tab.COMPOSERS), go)
                    tab == Tab.SONGS -> SongsPart(songs, Tab.SONGS, go)
                    tab == Tab.FAVOURITES -> {
                        val ids = Sync.favouriteIds()
                        val favs = remember(ids, songs) { songs.filter { it.id in ids } }
                        if (favs.isEmpty()) Note("Tap the heart on a playing song to keep it here.") else SongsPart(favs, Tab.FAVOURITES, go)
                    }
                    tab == Tab.ON_PHONE -> {
                        val saved = Offline.saved
                        val onPhone = remember(saved, albums) { albums.filter { al -> al.tracks.any { it.id in saved } } }
                        if (onPhone.isEmpty()) Note("Save an album to play it with no internet. Open an album and tap Save to phone.")
                        else AlbumShelf(onPhone, Views.layout(Tab.ON_PHONE), go)
                    }
                    else -> FolderList(null, Scanner.data, go)
                }
            }
            // Swipe the list sideways for the next or previous part of Music, in his order (Kevin, 2 December 2026:
            // "should be swipable left right"). Not on the Jukebox, which turns sideways itself.
            val inOrder = PlayPrefs.changes.let { PlayPrefs.musicOrder().filter { t -> t.name !in PlayPrefs.hiddenParts || t == tab } }
            val swipes = !landing && query.isBlank() && tab in musicViews && Views.layout(tab) != Views.Layout.JUKEBOX
            val sideways = if (swipes) with(Motion) { Modifier.swipeBetween(inOrder.size, inOrder.indexOf(tab).coerceAtLeast(0)) { tab = inOrder[it] } } else Modifier
            if (pullable) androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = pulled, onRefresh = { pulled = true; if (!Scanner.running) Scanner.scan() }, modifier = Modifier.weight(1f).then(sideways),
            ) { part() }
            else Box(Modifier.weight(1f).then(sideways)) { part() }
        }
    }

    /**
     * The front page (Kevin's mock-up, 30 November 2026): the carry-on card, then Listen, Discover and Experience, each
     * box saying what is in it, and Settings.
     */
    @Composable
    private fun Landing(go: (Screen) -> Unit, open: (Tab) -> Unit) {
        val data = Scanner.data
        val view = Scanner.view
        val n = { x: Int -> String.format("%,d", x) }
        val songs = view.songs.size
        val lists = remember(Sync.entries) { Playlists.all().size }
        val favs = remember(Sync.entries) { Sync.favouriteIds().size }
        val newEpisodes = remember(Podcasts.shows, Podcasts.episodes) { Podcasts.shows.sumOf { Podcasts.unplayedCount(it.feed) } }
        val toCheck = remember(data, view) { Scanner.left(view, data).total }
        @Suppress("UNUSED_VARIABLE") val seenBooks = Books.changes
        val books = Books.books
        val music = Tab.entries.firstOrNull { it.name == PlayPrefs.startPart && it in musicViews && it != Tab.PLAYLISTS && it != Tab.FAVOURITES && it != Tab.ALBUMS } ?: Tab.SONGS
        fun S(name: String, icon: String, line: String, warn: Boolean = false, go: () -> Unit) = Front.Spot(name, icon, line, warn, emptyList(), go)
        // The parts as small pills (Kevin, 6 December 2026, from his draft): Music holds songs, albums, artists, playlists
        // and the rest, picked inside it (Kevin, 7 December 2026: "this should all be put under music").
        val pills = listOf(
            S("Music", KueSettings.Icons.MUSIC, if (songs == 0) "" else n(songs) + " songs") { open(PlayPrefs.musicOrder().first { it != Tab.FAVOURITES }) },
            S("Podcasts", KueSettings.Icons.PODCAST, if (newEpisodes > 0) n(newEpisodes) + " new" else "", newEpisodes > 0) { open(Tab.PODCASTS) },
            S("Books", MoreIcons.BOOK, if (books.isEmpty()) "" else n(books.size)) { go(Screen.Books) },
            S("Radio", KueSettings.Icons.RADIO, "") { open(Tab.RADIO) },
            S("Tags", KueSettings.Icons.PLAYLIST, "") { go(Screen.Tags) },
        ) + (if (toCheck > 0) listOf(S("To check", KueSettings.Icons.FIX, n(toCheck), true) { go(Screen.Settings) }) else emptyList())
        // What was played last, newest first: songs, podcast episodes and books together, each with what it is (the
        // spec's Home picture, 7 December 2026).
        val recent = remember(data, Playing.currentId, Podcasts.episodes, Books.changes) {
            val songs = data.tracks.asSequence().filter { Smart.playsOf(it.id).second > 0 }.sortedByDescending { Smart.playsOf(it.id).second }.take(12).toList()
            val songCards = songs.mapIndexed { i, t ->
                Front.Recent(Scanner.coverOf(t), t.title, t.artist, KueSettings.Icons.MUSIC, "Song", Smart.playsOf(t.id).second) {
                    Playing.play(songs, i); go(Screen.NowPlaying)
                }
            }
            val eps = Podcasts.inProgress().take(4)
            val epCards = eps.map { e ->
                val show = Podcasts.showOf(e)
                Front.Recent(e.art.ifEmpty { show?.art.orEmpty() }.ifEmpty { null }, e.title, show?.title.orEmpty(), KueSettings.Icons.PODCAST, "Podcast", Podcasts.lastHeard(e.id)) {
                    Playing.playEpisodes(eps, eps.indexOf(e)); go(Screen.NowPlaying)
                }
            }
            val bookCards = Books.inProgress().take(4).map { b ->
                Front.Recent(Books.coverOf(b), b.title, b.author, MoreIcons.BOOK, if (b.audio) "Audiobook" else "Book", Books.place(b.id).at) { go(Screen.BookPage(b.id)) }
            }
            (songCards + epCards + bookCards).sortedByDescending { it.at }.take(14)
        }
        // Mixes made from your music.
        val mixes by androidx.compose.runtime.produceState(emptyList<Smart.Mix>(), view.songs.size) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching { Smart.mixes(view.songs, Scanner.data, Sync.favouriteIds()).filter { it.songs.size >= 5 }.take(10) }.getOrDefault(emptyList())
            }
        }
        val relax = listOf(
            S("Sleep", MoreIcons.MOON, "Fall asleep") { go(Screen.Relax("sleep")) },
            S("Relax", SongIcons.RELAX, "Rain, sea, noise") { go(Screen.Relax("relax")) },
            S("Focus", MoreIcons.FOCUS, "Work to sound") { go(Screen.Relax("focus")) },
            S("Meditation", SongIcons.MEDITATE, "Timer with bells") { go(Screen.Relax("meditate")) },
        )
        Front.Page(pills, recent, mixes, relax, go)
    }

    @Composable
    internal fun Note(text: String) {
        Box(Modifier.fillMaxSize().padding(28.dp)) { Words(text, 17, K.Soft, lines = 4) }
    }

    /**
     * The parts of Music as a row of choices. Tap one to show it; hold one, then drag it left or right to put the row in
     * your own order, kept from then on (Kevin, 30 November 2026: "hold + drag to reorder").
     */
    @Composable
    private fun MusicParts(tab: Tab, hidden: Set<String>, modifier: Modifier, onPick: (Tab) -> Unit) {
        var order by remember { mutableStateOf(PlayPrefs.musicOrder()) }
        val widths = remember { androidx.compose.runtime.mutableStateMapOf<Tab, Int>() }
        var dragging by remember { mutableStateOf<Tab?>(null) }
        var dx by remember { mutableFloatStateOf(0f) }
        val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.toPx() }
        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
        val pick by androidx.compose.runtime.rememberUpdatedState(onPick)
        val shownNow by androidx.compose.runtime.rememberUpdatedState(order.filter { it.name !in hidden || it == tab })
        // The part picked, by tap or by swiping the list, is scrolled into sight (Kevin, 2 December 2026).
        val partsScroll = androidx.compose.foundation.rememberScrollState()
        LaunchedEffect(tab) {
            val i = shownNow.indexOf(tab)
            if (i >= 0) partsScroll.animateScrollTo((shownNow.take(i).sumOf { widths[it] ?: 0 } + gap * i - 80f).toInt().coerceAtLeast(0))
        }
        Row(modifier.horizontalScroll(partsScroll), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (t in shownNow) androidx.compose.runtime.key(t) {
                val on = t == tab
                val held = dragging == t
                Box(
                    Modifier.onGloballyPositioned { widths[t] = it.size.width }
                        .zIndex(if (held) 1f else 0f)
                        .graphicsLayer { translationX = if (held) dx else 0f; scaleX = if (held) 1.08f else 1f; scaleY = if (held) 1.08f else 1f }
                        .pointerInput(t) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var longPress = false
                                val up = try {
                                    withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                                } catch (_: androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException) { longPress = true; null }
                                if (!longPress) { if (up != null) pick(t); return@awaitEachGesture }
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                dragging = t
                                dx = 0f
                                while (true) {
                                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                    if (!c.pressed) break
                                    dx += c.positionChange().x
                                    c.consume()
                                    val vis = shownNow
                                    val i = vis.indexOf(t)
                                    if (dx > 0 && i in 0 until vis.lastIndex) {
                                        val w = (widths[vis[i + 1]] ?: 0) + gap
                                        if (dx > w / 2) { order = moveNextTo(order, t, vis[i + 1], after = true); dx -= w }
                                    } else if (dx < 0 && i > 0) {
                                        val w = (widths[vis[i - 1]] ?: 0) + gap
                                        if (-dx > w / 2) { order = moveNextTo(order, t, vis[i - 1], after = false); dx += w }
                                    }
                                }
                                dragging = null
                                dx = 0f
                                PlayPrefs.setMusicOrder(order)
                            }
                        }
                        .height(34.dp).clip(RoundedCornerShape(17.dp))
                        .background(if (held) K.Raised else if (on) K.KueBlue else Color.Transparent)
                        .border(1.dp, if (held) K.Accent else if (on) Color.Transparent else K.Raised, RoundedCornerShape(17.dp))
                        .semantics { contentDescription = t.label }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Words(t.label, 14, if (held) K.Accent else if (on) K.Page else K.Soft, bold = on) }
            }
        }
    }

    /** [order] with [t] moved to just after (or before) [other]. */
    private fun moveNextTo(order: List<Tab>, t: Tab, other: Tab, after: Boolean): List<Tab> {
        val list = order.toMutableList()
        list.remove(t)
        val at = list.indexOf(other).coerceAtLeast(0)
        list.add(if (after) at + 1 else at, t)
        return list
    }

    /**
     * Cast: Google's own cast button in a Kue square (Kevin, 30 November 2026). Tapped, it lists the TVs and speakers on
     * the home Wi-Fi; picked, the music moves there from where it had got to, and the same button lets it go again.
     */
    @Composable
    private fun CastButton(size: Dp, round: Boolean = false, plain: Boolean = false) {
        Box(
            Modifier.size(size).clip(if (round) CircleShape else RoundedCornerShape(12.dp)).then(if (plain) Modifier else Modifier.background(K.Panel)),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides if (round) K.Soft else K.Ink) {
                androidx.media3.cast.MediaRouteButton(Modifier.size(size))
            }
        }
    }

    /** A square icon in the top bar; its name said when held; a number on its corner when given. */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable
    private fun TopIcon(icon: String, label: String, on: Boolean = false, badge: String = "", tint: Color = K.Ink, onClick: () -> Unit) {
        val ctx = LocalContext.current
        Box(Modifier.size(40.dp)) {
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                    .combinedClickable(onClickLabel = label, onLongClick = { android.widget.Toast.makeText(ctx, label, android.widget.Toast.LENGTH_SHORT).show() }, onClick = onClick)
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) { KueSettings.Icon(icon, 22.dp, if (on) K.Accent else tint, SongIcons.lineFor(icon, 2f)) }
            if (badge.isNotEmpty()) Box(
                Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-5).dp).clip(RoundedCornerShape(9.dp)).background(K.Accent).padding(horizontal = 5.dp, vertical = 1.dp),
            ) { androidx.compose.material3.Text(badge, color = K.Page, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
        }
    }

    /**
     * The ways to fix what is left, as a pop-up from the spanner at the top (Kevin, 29 November 2026): check by hand,
     * Fix with AI, the AI's answers, the changes to review, and the whole of Fix your music files in Settings.
     */
    @Composable
    private fun FixPopup(go: (Screen) -> Unit, onClose: () -> Unit) {
        val data = Scanner.data
        val view = Scanner.view
        val leftNow = remember(data, view) { Scanner.left(view, data) }
        val items = remember(leftNow) { ReviewUi.items(leftNow) }
        val toReview = remember(data) { Scanner.toReview(data) }
        val answersWaiting = remember(leftNow, AiSort.lastResult, AiSort.running) { AiSort.answersFor(items).count { it.second != null } }
        var doing by remember { mutableStateOf("") }
        when (doing) {
            "check" -> { ReviewUi.Review(items) { doing = ""; onClose() }; return }
            "ai" -> { AiSortPanel(items, onByHand = { doing = "check" }) { doing = ""; onClose() }; return }
            "answers" -> { ReviewUi.AiAnswers(items) { doing = ""; onClose() }; return }
            "review" -> { ReviewUi.ReviewChanges(toReview) { doing = ""; onClose() }; return }
        }
        val n = { x: Int -> String.format("%,d", x) }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(K.Panel).border(1.dp, K.Accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Words(n(leftNow.total) + (if (leftNow.total == 1) " music file" else " music files") + " to check", 17, bold = true)
                    Words(if (AiSort.running) AiSort.status else "Hold an icon to see its name.", 13, K.Soft)
                }
                RoundButton(Glyph.CLOSE, "Close", 36.dp, onClose)
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // One tile to fix the files, by hand or with AI, on one page (Kevin, 3 December 2026: "combine into 1 fix
                // area"). The number is the AI's answers waiting to be looked over, or else the files to check.
                ActionTile(KueSettings.Icons.FIX, if (answersWaiting > 0) "Fix these files: $answersWaiting AI answers to look over" else "Fix these files: by hand or with AI",
                    if (answersWaiting > 0) n(answersWaiting) else n(leftNow.total), true, Modifier.weight(1f)) { doing = "ai" }
                if (toReview.isNotEmpty()) ActionTile(KueSettings.Icons.BOX_TICK, "Review the changes", n(toReview.size), false, Modifier.weight(1f)) { doing = "review" }
                ActionTile(KueSettings.Icons.GEAR, "Library tools, in Settings", "", false, Modifier.weight(1f)) { onClose(); settingsAt = "app|Library tools"; go(Screen.Settings) }
            }
        }
    }

    @Composable
    private fun SearchBox(query: String, focus: Boolean = false, onChange: (String) -> Unit) {
        val typing = remember { androidx.compose.ui.focus.FocusRequester() }
        if (focus) LaunchedEffect(Unit) { runCatching { typing.requestFocus() } }
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Sign(Glyph.SEARCH, 20.dp, K.Soft)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Words("Search music, podcasts, books, sounds", 16, K.Soft)
                BasicTextField(
                    value = query,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().focusRequester(typing),
                )
            }
            if (query.isNotEmpty()) {
                Box(Modifier.size(36.dp).clickable(onClickLabel = "Clear") { onChange("") }, contentAlignment = Alignment.Center) {
                    Sign(Glyph.CLOSE, 18.dp, K.Soft)
                }
            }
            // Say it instead (Kevin, 30 November 2026: "play U2, One").
            Box(Modifier.size(36.dp).clickable(onClickLabel = "Say what to play") { askVoice = true }, contentAlignment = Alignment.Center) {
                KueSettings.Icon(KueSettings.Icons.MIC, 20.dp, K.Accent, 2f)
            }
        }
    }

    /** One line saying what the scan is doing, or what went wrong, or that a newer KueSounds is ready. */
    @Composable
    private fun Status(go: (Screen) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var updating by remember { mutableStateOf("") }
        var reopenNote by remember { mutableStateOf("") }
        val offer = Updates.offer
        if (offer != null) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Raised).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val quietNow = Updates.quiet(context)
                Words(
                    if (updating.isNotEmpty()) updating
                    else if (reopenNote.isNotEmpty()) reopenNote
                    else "KueSounds " + offer.name + " is ready." + if (quietNow) " Update now, or it goes on when you leave KueSounds." else "",
                    15, lines = 3, modifier = Modifier.weight(1f),
                )
                if (updating.isEmpty()) {
                    // A ring keeps growing out of the button until it is tapped (the library's live pulse, Kevin 2 December 2026).
                    Button("Update", modifier = with(Motion) { Modifier.pingRing(true, corner = 22.dp) }.height(44.dp)) {
                        if (!Updates.mayInstall(context)) {
                            Updates.openInstallPermission(context)
                        } else if (!Updates.mayReopen(context) && !Updates.askedReopen(context)) {
                            // Once: Android's switch that lets KueSounds open itself again after the update. Turned
                            // down, the update still goes on next tap, with a notice to open it.
                            Updates.markAskedReopen(context)
                            reopenNote = "Turn on \"Allow display over other apps\" so KueSounds opens again by itself after updating, then come back and tap Update."
                            Updates.openReopenPermission(context)
                        } else {
                            // Already downloaded and written into the installer out of sight, so it goes on at once.
                            // Through Android's own installer, so from now on updates go on by themselves.
                            updating = "Putting version " + offer.name + " on…"
                            scope.launch {
                                val word = Updates.updateByHand(context) { updating = it }
                                if (Updates.offer == null) Updates.offer = offer.takeIf { !word.startsWith("Putting") }
                                updating = if (word.startsWith("Putting")) "" else word
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.size(40.dp).clickable(onClickLabel = "Not now") { Updates.putOff = offer.code; Updates.offer = null }, contentAlignment = Alignment.Center) {
                        Sign(Glyph.CLOSE, 18.dp, K.Soft)
                    }
                }
            }
        }
        val status = Scanner.status.ifEmpty { Fixer.status }.ifEmpty { Offline.status }.ifEmpty { Updates.doing }
        if (status.isNotEmpty()) {
            // Tapped, it opens the part of Settings that shows it in full (Kevin, 25 November 2026).
            val where = when {
                Scanner.status.isNotEmpty() -> "app|Library tools"
                Fixer.status.isNotEmpty() -> "app|Library tools"
                Offline.status.isNotEmpty() -> "privacy|Space on this phone"
                else -> "help|Version and updates"
            }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Open in Settings") { settingsAt = where; go(Screen.Settings) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(color = K.Accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(10.dp))
                Words(status, 14, K.Soft, modifier = Modifier.weight(1f))
                KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
            }
        }
        // What is left to check is the spanner at the top now, with its number (Kevin, 29 November 2026: "small icon
        // with pop up", in place of the "N to check. Tap to fix them." line).
        if (Scanner.problem.isNotEmpty() && status.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words(Scanner.problem, 14, K.Accent, lines = 2, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Button("Try again", main = false, modifier = Modifier.height(44.dp)) { Scanner.scan() }
            }
        }
    }

    @Composable
    private fun Empty() {
        Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            if (Scanner.running) {
                CircularProgressIndicator(color = K.Accent)
                Spacer(Modifier.height(16.dp))
                Words("Looking through your Google Drive.", 17, K.Soft, lines = 2, centre = true)
            } else if (!signedIn) {
                Words("No music added yet.", 18, lines = 2, centre = true)
                Spacer(Modifier.height(20.dp))
                AddMusic()
            } else {
                Words("No music found in this Google Drive.", 18, lines = 2, centre = true)
                Spacer(Modifier.height(8.dp))
                Words(Google.email, 15, K.Soft, centre = true)
                Spacer(Modifier.height(20.dp))
                Button("Look again") { Scanner.scan() }
            }
        }
    }

    @Composable
    internal fun Cover(file: File?, modifier: Modifier, corner: Dp = 14.dp, glyphSize: Dp = 40.dp, glyph: Glyph = Glyph.DISC, round: Boolean = false) {
        Box(modifier.clip(if (round) CircleShape else RoundedCornerShape(corner)).background(K.Panel), contentAlignment = Alignment.Center) {
            if (file != null) {
                // A soft light passes over it until it has loaded (motion library no. 64, Kevin 2 December 2026).
                Motion.Picture(file, Modifier.fillMaxSize())
            } else {
                Sign(glyph, glyphSize, K.Soft)
            }
        }
    }

    /** One thing in a list: its name, the line under it, its picture, and what a tap, a hold and its ⋮ do. */
    private class Item(
        val key: String,
        val title: String,
        val below: String,
        val glyph: Glyph,
        val cover: () -> File?,
        val highlight: Boolean = false,
        val round: Boolean = false,
        val onHold: (() -> Unit)? = null,
        /** Everything of it to play, for the Jukebox's buttons. */
        val songs: (() -> List<Track>)? = null,
        val onClick: () -> Unit,
    )

    /** The ⋮ on a row or cover: every action for it (Kevin, 25 November 2026). */
    @Composable
    private fun MoreButton(label: String, onClick: () -> Unit) {
        Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
            KueSettings.Icon(KueSettings.Icons.MORE, 22.dp, K.Soft, 2f, filled = true)
        }
    }

    /**
     * A part of the music section shown the chosen way (Settings button by the parts, Kevin 25 November 2026): a
     * plain list, a list with small pictures, or large covers. A tap opens or plays; a hold or the ⋮ gives every action.
     */
    @Composable
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    private fun Shelf(things: List<Item>, layout: Views.Layout, chosen: Set<String>? = null, onChoose: (String) -> Unit = {}, go: (Screen) -> Unit = {}) {
        if (layout == Views.Layout.JUKEBOX && chosen == null) {
            val discs = remember(things) {
                things.map { x -> Jukebox.Disc(x.key, x.title, x.below, x.cover, x.glyph, x.round, x.songs ?: { emptyList() }, x.onClick, x.onHold) }
            }
            Jukebox.Wheel(discs, go)
        } else if (layout == Views.Layout.COVERS) {
            val across = PlayPrefs.changes.let { PlayPrefs.coverColumns }
            LazyVerticalGrid(
                columns = if (across > 0) GridCells.Fixed(across) else GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(things, key = { it.key }) { x ->
                    Column(Modifier.combinedClickable(onClick = x.onClick, onLongClick = x.onHold), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Cover(x.cover(), Modifier.fillMaxWidth().aspectRatio(1f), glyph = x.glyph, round = x.round)
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f).padding(top = 2.dp)) {
                                Words(x.title, 15, if (x.highlight) K.Accent else K.Ink, bold = true)
                                if (x.below.isNotEmpty()) Words(x.below, 13, K.Soft)
                            }
                            if (x.onHold != null) MoreButton("Everything you can do with it", x.onHold)
                        }
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                items(things, key = { it.key }) { x ->
                    val picking = chosen != null
                    val picked = chosen?.contains(x.key) == true
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(12.dp))
                            .nowMark(picked || x.highlight)
                            .combinedClickable(onClick = if (picking) ({ onChoose(x.key) }) else x.onClick, onLongClick = if (picking) null else x.onHold)
                            .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(x.cover(), Modifier.size(56.dp), corner = 10.dp, glyphSize = 24.dp, glyph = x.glyph, round = x.round)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Words(x.title, 16, if (x.highlight) K.Accent else K.Ink, bold = x.highlight)
                            if (x.below.isNotEmpty()) Words(x.below, 13, K.Soft)
                        }
                        if (picking) Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            KueSettings.Icon(if (picked) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX, 22.dp, if (picked) K.Accent else K.Soft, 2f)
                        } else if (x.onHold != null) MoreButton("Everything you can do with it", x.onHold)
                    }
                }
            }
        }
    }

    /**
     * The row over a list of songs or albums (Kevin, 25 November 2026, CloudPlayer as the least): how many, Sort (by
     * what, and the other way round), Select to pick several, and Shuffle all.
     */
    @Composable
    private fun ListTools(tab: Tab, onShuffle: () -> Unit) {
        // Shuffle all moved up into the header, where the cross was (Kevin, 2 December 2026); this only tells the header
        // what to shuffle. Not in the Jukebox, which has its own Shuffle under the cover.
        val shuffle by androidx.compose.runtime.rememberUpdatedState(onShuffle)
        val jukebox = Views.layout(tab) == Views.Layout.JUKEBOX
        androidx.compose.runtime.DisposableEffect(tab, jukebox) {
            val mine: () -> Unit = { shuffle() }
            shuffleHere = if (jukebox) null else mine
            onDispose { if (shuffleHere === mine) shuffleHere = null }
        }
    }

    /** What the header's Shuffle plays: the list showing, set by it. */
    private var shuffleHere by mutableStateOf<(() -> Unit)?>(null)

    /** The orders a part's ⋯ offers, or none. */
    private fun sortsFor(tab: Tab): List<String>? = when (tab) {
        Tab.SONGS, Tab.FAVOURITES -> Views.songSorts
        Tab.ALBUMS -> Views.albumSorts
        else -> null
    }

    /** Select songs, asked from the header's ⋯, for the part named, which picks it up. */
    private var selectAskedFor by mutableStateOf<Tab?>(null)

    /** The header's ⋯: Search, then Show as, Select songs and Sort by where the part has them. */
    @Composable
    private fun HeaderMenu(tab: Tab, onSearch: () -> Unit) {
        var menu by remember { mutableStateOf(false) }
        Box {
            TopIcon(KueSettings.Icons.MORE, "Search, view, select and sort", on = menu) { menu = true }
            DropMenu(expanded = menu, onDismiss = { menu = false }) {
                // Each line arrives just after the one above as the menu drops (the motion library's no. 13).
                val since = remember(menu) { System.currentTimeMillis() }
                var n = 0
                val arrive = { with(Motion) { Modifier.arriving(n++, since) } }
                // Shuffle, a group of its own (Kevin, 5 December 2026: "the shuffle button should go onto the drop down as
                // well, separate category than view or sort"). Lit while shuffle is on, when a tap turns it off.
                val here = shuffleHere
                if (here != null || Playing.shuffle) {
                    Words("Play", 13, K.Soft, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 2.dp))
                    androidx.compose.material3.DropdownMenuItem(
                        modifier = arrive(),
                        text = { Words(if (Playing.shuffle) "Shuffle is on" else "Shuffle this list", 15, if (Playing.shuffle) K.Accent else K.Ink, bold = Playing.shuffle) },
                        leadingIcon = { Sign(Glyph.SHUFFLE, 20.dp, if (Playing.shuffle) K.Accent else K.Ink) },
                        trailingIcon = { if (Playing.shuffle) Words("Turn off", 12, K.Soft) },
                        onClick = { menu = false; if (Playing.shuffle) Playing.flipShuffle() else here?.invoke() },
                    )
                    // No lines in a drop-down (Kevin, 7 December 2026); the headings part the groups.
                }
                if (tab == Tab.PLAYLISTS) {
                    // Were buttons on the page (Kevin, 5 December 2026: "options from here", as a drop down).
                    val all = Scanner.data.tracks
                    val ctx = LocalContext.current
                    androidx.compose.material3.DropdownMenuItem(
                        modifier = arrive(), text = { Words("New playlist", 15) },
                        leadingIcon = { KueSettings.Icon(KueSettings.Icons.PLAYLIST, 20.dp, K.Accent, SongIcons.lineFor(KueSettings.Icons.PLAYLIST, 2f)) },
                        onClick = { menu = false; ListUi.asked = "new" },
                    )
                    androidx.compose.material3.DropdownMenuItem(
                        modifier = arrive(), text = { Words("New smart playlist", 15) },
                        leadingIcon = { KueSettings.Icon(KueSettings.Icons.PLUS, 20.dp, K.Accent, 2f) },
                        onClick = { menu = false; ListUi.asked = "smart" },
                    )
                    androidx.compose.material3.DropdownMenuItem(
                        modifier = arrive(), text = { Words(if (ListUi.busy) "Reading…" else "Import playlist", 15) },
                        leadingIcon = { KueSettings.Icon(KueSettings.Icons.OPEN, 20.dp, K.Ink, 2f) },
                        onClick = { menu = false; ListUi.asked = "import" },
                    )
                    androidx.compose.material3.DropdownMenuItem(
                        modifier = arrive(), text = { Column { Words("Shuffle all my music", 15); Words(String.format("%,d", all.size) + " songs", 12, K.Soft) } },
                        leadingIcon = { Sign(Glyph.SHUFFLE, 20.dp, K.Ink) },
                        onClick = { menu = false; Playing.play(all, 0, shuffled = true) },
                    )
                    val kept = Offline.keepAll
                    androidx.compose.material3.DropdownMenuItem(
                        modifier = arrive(),
                        text = { Column { Words(if (kept) "Kept on device" else "Keep all on device", 15, if (kept) K.Accent else K.Ink); Words(String.format("%,d", all.count { it.id in Offline.saved }) + " on this phone", 12, K.Soft) } },
                        leadingIcon = { KueSettings.Icon(if (kept) KueSettings.Icons.TICK else KueSettings.Icons.PHONE, 20.dp, if (kept) K.Accent else K.Ink, 2f) },
                        onClick = { menu = false; Offline.setKeepAll(ctx, !kept) },
                    )
                    // No lines in a drop-down (Kevin, 7 December 2026); the headings part the groups.
                }
                androidx.compose.material3.DropdownMenuItem(
                    modifier = arrive(), text = { Words("Search", 15) },
                    leadingIcon = { KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Ink, 2f) },
                    onClick = { menu = false; onSearch() },
                )
                ShowAsItems(tab) { menu = false }
                if (tab == Tab.SONGS || tab == Tab.FAVOURITES) androidx.compose.material3.DropdownMenuItem(
                    text = { Words("Select songs", 15) },
                    leadingIcon = { KueSettings.Icon(KueSettings.Icons.BOX_TICK, 20.dp, K.Ink, 2f) },
                    onClick = { menu = false; selectAskedFor = tab },
                )
                val sorts = sortsFor(tab)
                if (sorts != null) {
                    Words("Sort by", 13, K.Soft, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 2.dp))
                    sorts.forEachIndexed { i, name ->
                        val on = Views.sortOf(tab) == i
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Words(name, 15, if (on) K.Accent else K.Ink, bold = on) },
                            leadingIcon = {
                                Box(Modifier.size(18.dp).border(2.dp, if (on) K.Accent else K.Soft, CircleShape), contentAlignment = Alignment.Center) {
                                    if (on) Box(Modifier.size(9.dp).clip(CircleShape).background(K.Accent))
                                }
                            },
                            onClick = { Views.setSort(tab, i); menu = false },
                        )
                    }
                    val rev = Views.reversedOf(tab)
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Words("Reverse the order", 15) },
                        trailingIcon = { KueSettings.Icon(if (rev) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX, 20.dp, if (rev) K.Accent else K.Soft, 2f) },
                        onClick = { Views.setReversed(tab, !rev) },
                    )
                }
            }
        }
    }

    /** "Show as": each way [tab] can be shown, the one in use ticked; picking one shows it that way at once. */
    @Composable
    private fun ShowAsItems(tab: Tab, close: () -> Unit) {
        if (tab !in Views.defaults) return
        Words("Show as", 13, K.Soft, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 2.dp))
        for (way in Views.layoutsFor(tab)) {
            val on = Views.layout(tab) == way
            androidx.compose.material3.DropdownMenuItem(
                text = { Words(way.label, 15, if (on) K.Accent else K.Ink, bold = on) },
                leadingIcon = { KueSettings.Icon(way.icon, 20.dp, if (on) K.Accent else K.Ink, SongIcons.lineFor(way.icon, 2f)) },
                trailingIcon = { if (on) KueSettings.Icon(KueSettings.Icons.TICK, 18.dp, K.Accent, 2f) },
                onClick = { Views.set(tab, way); close() },
            )
        }
    }

    /**
     * Picking songs (Kevin, 30 November 2026, CloudPlayer's bar): back on the left, how many, then icons: pick all (or
     * none), add to a playlist, delete the files, and ⋮ for the rest. Hold an icon to see its name.
     */
    @Composable
    private fun SelectBar(all: List<Track>, chosen: Set<String>, onChange: (Set<String>?) -> Unit) {
        val ctx = LocalContext.current
        val picked = remember(all, chosen) { all.filter { it.id in chosen } }
        var adding by remember { mutableStateOf(false) }
        var deleting by remember { mutableStateOf(false) }
        var more by remember { mutableStateOf(false) }
        if (adding) ListUi.AddBox(count(picked.size, "song"), picked.map { it.id }, onClose = { adding = false; onChange(null) })
        if (deleting) DeleteFiles(picked, count(picked.size, "song")) { deleting = false; onChange(null) }
        BackHandler { onChange(null) }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RoundButton(Glyph.BACK, "Stop selecting", 40.dp) { onChange(null) }
            Words(if (picked.isEmpty()) "Tap songs" else count(picked.size, "song"), 16, bold = true, modifier = Modifier.weight(1f).padding(start = 4.dp))
            val allOn = all.isNotEmpty() && chosen.size == all.size
            HeadIcon(SongIcons.SELECT_ALL, if (allOn) "Pick none" else "Pick all " + String.format("%,d", all.size), allOn, ctx) { onChange(if (allOn) emptySet() else all.map { it.id }.toSet()) }
            if (picked.isNotEmpty()) {
                HeadIcon(KueSettings.Icons.PLAYLIST, "Add to a playlist", false, ctx) { adding = true }
                HeadIcon(KueSettings.Icons.BIN, "Delete the files", false, ctx) { deleting = true }
                Box {
                    HeadIcon(KueSettings.Icons.MORE, "More", more, ctx) { more = true }
                    DropMenu(expanded = more, onDismiss = { more = false }) {
                        val item = @Composable { label: String, icon: String, go: () -> Unit ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Words(label, 15) }, leadingIcon = { KueSettings.Icon(icon, 20.dp, K.Ink, SongIcons.lineFor(icon, 2f)) },
                                onClick = { more = false; go(); onChange(null) },
                            )
                        }
                        item("Play", KueSettings.Icons.PLAY) { Playing.play(picked, 0) }
                        item("Play next", KueSettings.Icons.PLAY_NEXT) { Playing.playNext(picked); upNextSaid(ctx, "Plays after this song.") }
                        item("Add to Up next", KueSettings.Icons.QUEUE) { Playing.addToQueue(picked); upNextSaid(ctx, "Added to the end of Up next.") }
                        item("Keep on device", KueSettings.Icons.PHONE) { Offline.save(ctx, picked) }
                        item("Add to favourites", KueSettings.Icons.STAR) { picked.forEach { Sync.put("fav:" + it.id, "1") } }
                    }
                }
            }
        }
    }

    /** Songs with their row of tools: sorted, picked several at a time, shuffled. */
    @Composable
    private fun SongsPart(songs: List<Track>, tab: Tab, go: (Screen) -> Unit) {
        val sorted = remember(songs, Views.sortOf(tab), Views.reversedOf(tab)) { Views.sortSongs(songs, tab) }
        var chosen by remember { mutableStateOf<Set<String>?>(null) }
        Column(Modifier.fillMaxSize()) {
            val now = chosen
            LaunchedEffect(selectAskedFor) { if (selectAskedFor == tab) { chosen = emptySet(); selectAskedFor = null } }
            if (now == null) ListTools(tab) { Playing.play(sorted, 0, shuffled = true) }
            else SelectBar(sorted, now) { chosen = it }
            Box(Modifier.weight(1f)) { SongList(sorted, go, Views.layout(tab), chosen, Views.sortOf(tab)) { id -> chosen = chosen?.let { if (id in it) it - id else it + id } } }
        }
    }

    /** Albums with their row of tools: sorted and shuffled. */
    @Composable
    private fun AlbumsPart(albums: List<Album>, tab: Tab, go: (Screen) -> Unit) {
        val sorted = remember(albums, Views.sortOf(tab), Views.reversedOf(tab)) { Views.sortAlbums(albums, tab) }
        Column(Modifier.fillMaxSize()) {
            ListTools(tab) { Playing.play(albums.flatMap { it.tracks }, 0, shuffled = true) }
            Box(Modifier.weight(1f)) { AlbumShelf(sorted, Views.layout(tab), go) }
        }
    }

    /** Albums, shown the chosen way. */
    @Composable
    private fun AlbumShelf(albums: List<Album>, layout: Views.Layout, go: (Screen) -> Unit) {
        var held by remember { mutableStateOf<Album?>(null) }
        held?.let { al -> AlbumBox(al, go) { held = null } }
        val things = remember(albums) {
            albums.map { al ->
                Item(
                    al.key, al.title, listOfNotNull(al.artist, al.year.takeIf { it > 0 }?.toString()).joinToString(" · "), Glyph.DISC, { Scanner.artFor(al) },
                    onHold = { held = al }, songs = { al.tracks },
                ) { go(Screen.AlbumPage(al.key)) }
            }
        }
        Shelf(things, layout, go = go)
    }

    @Composable
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    private fun AlbumGrid(albums: List<Album>, go: (Screen) -> Unit, itemLook: Modifier = Modifier, state: androidx.compose.foundation.lazy.grid.LazyGridState? = null, header: (@Composable () -> Unit)? = null) {
        // Hold an album: play, queue, add to a playlist, save to the phone, fix its files, go to its artist.
        var heldAlbum by remember { mutableStateOf<Album?>(null) }
        heldAlbum?.let { al -> AlbumBox(al, go) { heldAlbum = null } }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize(),
            state = state ?: androidx.compose.foundation.lazy.grid.rememberLazyGridState(),
        ) {
            if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
            items(albums, key = { it.key }) { al ->
                Column(itemLook.combinedClickable(onClick = { go(Screen.AlbumPage(al.key)) }, onLongClick = { heldAlbum = al }), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Cover(Scanner.artFor(al), Modifier.fillMaxWidth().aspectRatio(1f))
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f).padding(top = 2.dp)) {
                            Words(al.title, 15, bold = true)
                            Words(listOfNotNull(al.artist, al.year.takeIf { it > 0 }?.toString()).joinToString(" · "), 13, K.Soft)
                        }
                        MoreButton("Everything you can do with it") { heldAlbum = al }
                    }
                }
            }
        }
    }

    @Composable
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    private fun Row2(top: String, below: String, glyph: Glyph?, highlight: Boolean = false, lead: String = "", onHold: (() -> Unit)? = null, picture: (() -> File?)? = null, round: Boolean = false, play: Boolean = false, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp))
                .nowMark(highlight)
                .then(if (onHold != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onHold) else Modifier.clickable(onClick = onClick))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (play) {
                Box(Modifier.width(30.dp), contentAlignment = Alignment.CenterStart) { Sign(Glyph.PLAY, 22.dp, K.Accent) }
                Spacer(Modifier.width(8.dp))
            } else if (lead.isNotEmpty()) {
                Words(lead, 15, if (highlight) K.Accent else K.Soft, modifier = Modifier.width(30.dp))
                Spacer(Modifier.width(8.dp))
            } else if (picture != null) {
                // Its picture, the drawn sign when it has none (Kevin, 27 November 2026: photos in the search results).
                Cover(picture(), Modifier.size(44.dp), corner = 10.dp, glyphSize = 22.dp, glyph = glyph ?: Glyph.DISC, round = round)
                Spacer(Modifier.width(12.dp))
            } else if (glyph != null) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(K.Panel), contentAlignment = Alignment.Center) { Sign(glyph, 22.dp, K.Soft) }
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Words(top, 16, if (highlight) K.Accent else K.Ink, bold = highlight, name = true)
                if (below.isNotEmpty()) Words(below, 13, K.Soft)
            }
            if (onHold != null) MoreButton("Everything you can do with it", onHold)
        }
    }

    @Composable
    private fun ArtistList(artists: List<Artist>, layout: Views.Layout, go: (Screen) -> Unit) {
        // Hold an artist, or its ⋮: play or queue everything of theirs, add it to a playlist, save it to the phone.
        var held by remember { mutableStateOf<Artist?>(null) }
        held?.let { a -> ArtistBox(a) { held = null } }
        val things = remember(artists) {
            artists.map { a ->
                // An artist's own photo when one is found (Kevin, 25 November 2026), else their first album's cover.
                Item("a:" + a.name, a.name, count(a.albums.size, "album") + " · " + count(a.songCount, "song"), Glyph.PERSON,
                    { Scanner.artistPicture(a.name) ?: a.albums.firstNotNullOfOrNull { Scanner.artFor(it) } }, round = true, onHold = { held = a },
                    songs = { a.albums.flatMap { it.tracks } }) { go(Screen.ArtistPage(a.name)) }
            }
        }
        Shelf(things, layout, go = go)
    }

    /**
     * Kinds of music, condensed into their main families (Kevin, 29 November 2026: "huge list of genres, needs to be
     * condensed"): Rock, Pop, Irish folk and so on, the biggest first. Each opens with its own genres as choices.
     */
    @Composable
    private fun GenreList(albums: List<Album>, layout: Views.Layout, go: (Screen) -> Unit) {
        val data = Scanner.data
        val families = remember(albums, data.facts) { Library.families(albums, data) }
        if (families.isEmpty()) {
            Note(if (Scanner.running) "Genres show here once they have been looked up." else "No genres known yet. They are found while KueSounds looks through your music.")
            return
        }
        val things = remember(families) {
            families.map { (name, list) ->
                val songs = list.sumOf { al -> al.tracks.count { Library.shownGenre(it, data) == name } }
                val kinds = list.flatMap { al -> al.tracks.map { Library.genreOf(it, data) } }.filter { it.isNotBlank() && Library.family(it) == name }.distinctBy { it.lowercase() }.size
                Item("g:" + name, name, count(list.size, "album") + " · " + count(songs, "song") + if (kinds > 1) " · " + count(kinds, "genre") else "", Glyph.DISC,
                    { list.firstNotNullOfOrNull { Scanner.artFor(it) } },
                    songs = { list.flatMap { al -> al.tracks.filter { Library.shownGenre(it, data) == name } } }) { go(Screen.GenrePage(name)) }
            }
        }
        Shelf(things, layout, go = go)
    }

    /**
     * One family of music (or one genre): its albums and songs to play or mix. A family shows its genres as a row of
     * choices, All first, to narrow it down.
     */
    @Composable
    private fun GenrePage(name: String, albums: List<Album>, back: () -> Unit, go: (Screen) -> Unit) {
        val data = Scanner.data
        val isFamily = name in Library.FAMILIES
        var pick by remember(name) { mutableStateOf("") }
        val inFamily = remember(albums, data.facts, name) {
            if (isFamily) albums.filter { al -> al.tracks.any { Library.shownGenre(it, data) == name } }
            else Library.genres(albums, data).firstOrNull { it.first.equals(name, ignoreCase = true) }?.second.orEmpty()
        }
        val kinds = remember(inFamily) {
            if (!isFamily) emptyList()
            else inFamily.flatMap { al -> al.tracks.map { Library.genreOf(it, data) } }.filter { it.isNotBlank() && Library.family(it) == name }
                .groupBy { it.lowercase() }.values.sortedByDescending { it.size }.map { it.first() }
        }
        // The albums swap over when another genre is picked (motion 3, Kevin 2 December 2026): the old ones fade and
        // lift, then the new ones fade in and drop into place.
        val (shownPick, swapLook) = Motion.swapping(pick)
        val fits = { t: Track ->
            val g = Library.genreOf(t, data)
            when {
                !isFamily -> g.equals(name, ignoreCase = true)
                shownPick.isNotEmpty() -> g.equals(shownPick, ignoreCase = true)
                else -> Library.shownGenre(t, data) == name
            }
        }
        val list = remember(inFamily, shownPick) { inFamily.filter { al -> al.tracks.any(fits) } }
        val songs = remember(list, shownPick) { list.flatMap { al -> al.tracks.filter(fits) } }
        AlbumGrid(list, go, itemLook = swapLook) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PageTop(pick.ifEmpty { name }, Motion.rolling(count(list.size, "album") + " · " + count(songs.size, "song")), back)
                // Its genres as names in a row, with a line under the one picked that travels to the next (motion 2).
                if (kinds.size > 1) {
                    val names = remember(kinds) { listOf("All") + kinds }
                    Motion.UnderlineTabs(names, if (pick.isEmpty()) 0 else kinds.indexOfFirst { it.equals(pick, ignoreCase = true) } + 1) { i -> pick = if (i == 0) "" else kinds[i - 1] }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button("Play all", glyph = Glyph.PLAY, modifier = Modifier.weight(1f)) { Playing.play(songs, 0); go(Screen.NowPlaying) }
                    Button("Shuffle", main = false, glyph = Glyph.SHUFFLE, modifier = Modifier.weight(1f)) { Playing.play(songs, 0, shuffled = true); go(Screen.NowPlaying) }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    /** Who wrote the songs, from the files (Kevin, 25 November 2026, as CloudPlayer has). */
    @Composable
    private fun ComposerList(layout: Views.Layout, go: (Screen) -> Unit) {
        val data = Scanner.data
        val writers = remember(data.tracks) { Library.composers(data.tracks) }
        if (writers.isEmpty()) {
            val left = data.tracks.count { !it.composerRead }
            Note(if (left > 0) "Who wrote each song is read from the files at step 4 in Settings: " + count(left, "song") + " still to read." else "None of your songs' files name who wrote them.")
            return
        }
        val things = remember(writers) {
            writers.map { (name, songs) ->
                Item("c:" + name, name, count(songs.map { it.album }.distinct().size, "album") + " · " + count(songs.size, "song"), Glyph.PERSON,
                    { songs.firstNotNullOfOrNull { Scanner.coverOf(it) } }, songs = { songs }) { go(Screen.ComposerPage(name)) }
            }
        }
        Shelf(things, layout, go = go)
    }

    @Composable
    private fun ComposerPage(name: String, back: () -> Unit, go: (Screen) -> Unit) {
        val songs = remember(Scanner.data.tracks, name) { Library.composers(Scanner.data.tracks).firstOrNull { it.first == name }?.second.orEmpty() }
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PageTop(name, count(songs.size, "song"), back)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button("Play all", glyph = Glyph.PLAY, modifier = Modifier.weight(1f)) { Playing.play(songs, 0); go(Screen.NowPlaying) }
                    Button("Shuffle", main = false, glyph = Glyph.SHUFFLE, modifier = Modifier.weight(1f)) { Playing.play(songs, 0, shuffled = true); go(Screen.NowPlaying) }
                }
            }
            Box(Modifier.weight(1f)) { SongList(songs, go) }
        }
    }

    private fun count(n: Int, word: String): String = String.format("%,d", n) + " " + word + if (n == 1) "" else "s"

    @Composable
    private fun SongList(songs: List<Track>, go: (Screen) -> Unit, layout: Views.Layout = Views.Layout.LIST, chosen: Set<String>? = null, sortedBy: Int = 0, onChoose: (String) -> Unit = {}) {
        // A tap plays and opens the full player (Kevin, 29 November 2026: "tap opens full player"); a hold or the ⋮ gives the song's every action (see SongBox).
        var held by remember { mutableStateOf<Track?>(null) }
        val playing = Playing.currentId
        val things = remember(songs, playing, sortedBy) {
            songs.mapIndexed { i, t ->
                // A song that came out as a single shows its single's cover and says so; the rest show their album's
                // (Kevin, 25 November 2026: Singles is part of Songs now).
                val single = t.id in Scanner.data.singleTitles
                // The line under each song shows what the list is sorted by (Kevin, 5 December 2026: sorted by album
                // didn't look sorted, as a song from a single said "single" in place of the album it's sorted by).
                val second = when (sortedBy) {
                    2 -> t.album
                    3 -> if (t.year > 0) t.year.toString() else "Year not known"
                    4 -> if (t.durationMs > 0) Library.clock(t.durationMs) else "Length not known"
                    else -> if (single) "single" else t.album
                }
                Item(t.id, t.title, listOf(t.artist, second).filter { it.isNotBlank() }.joinToString(" · "), Glyph.NOTE,
                    { (if (single) Scanner.singleArtFor(t) else null) ?: Scanner.artForTrack(t) ?: Scanner.singleArtFor(t) }, highlight = t.id == playing, onHold = { held = t }) { Playing.play(songs, i); go(Screen.NowPlaying) }
            }
        }
        Shelf(things, layout, chosen, onChoose)
        held?.let { t -> SongBox(t, go) { held = null } }
    }

    /**
     * A sheet that slides up from the bottom of the screen over the page (Kevin, 5 December 2026: a song's ⋮ "in another
     * app ... I expect our app to be a lot more polished"). It rises with a spring, the page behind dims, and a tap above
     * it, a pull down on its handle or a pull down past the top of what's in it sends it back down. [content] is given the
     * way to close it with the sheet sliding away. Scrolls when taller than nine tenths of the screen.
     */
    @Composable
    internal fun Sheet(onClose: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.(close: () -> Unit) -> Unit) {
        val scope = rememberCoroutineScope()
        val still = Motion.still()
        val drop = remember { androidx.compose.animation.core.Animatable(if (still) 0f else 2400f) }
        var closing by remember { mutableStateOf(false) }
        val close: () -> Unit = {
            if (!closing) {
                closing = true
                scope.launch {
                    if (!still) drop.animateTo(2400f, androidx.compose.animation.core.tween(200))
                    onClose()
                }
            }
        }
        LaunchedEffect(Unit) { if (!still) drop.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 420f)) }
        val tallest = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.9f).dp
        Dialog(onDismissRequest = close, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            Box(
                Modifier.fillMaxSize().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = close),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                Column(
                    Modifier.fillMaxWidth().heightIn(max = tallest).graphicsLayer { translationY = drop.value }
                        .clip(shape).background(K.Panel.copy(alpha = 1f)).border(1.dp, K.Edge, shape)
                        .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
                        .nestedScroll(KueSettings.rememberPullToClose(close))
                        .verticalScroll(androidx.compose.foundation.rememberScrollState())
                        .padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(30.dp).draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { d -> scope.launch { drop.snapTo((drop.value + d).coerceAtLeast(0f)) } },
                            onDragStopped = { v -> if (drop.value > 160f || v > 1_500f) close() else drop.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f)) },
                        ).semantics { contentDescription = "Pull down to close" },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(width = 44.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(K.Soft.copy(alpha = 0.6f))) }
                    content(close)
                }
            }
        } }
    }

    /**
     * A short "done" pop-up in the middle of the screen: a yellow ring whose tick draws itself (the motion library's
     * no. 60), the words under it, and it goes by itself after a moment or at a tap (Kevin, 6 December 2026: "pop up with
     * tick motion instead").
     */
    @Composable
    internal fun DonePop(title: String, below: String, onClose: () -> Unit) {
        val still = Motion.still()
        val grow = remember { androidx.compose.animation.core.Animatable(if (still) 1f else 0.7f) }
        LaunchedEffect(Unit) {
            if (!still) grow.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 500f))
            kotlinx.coroutines.delay(1_600)
            onClose()
        }
        Dialog(onDismissRequest = onClose) { Ui.Grab {
            Column(
                Modifier.graphicsLayer { scaleX = grow.value; scaleY = grow.value }.clip(RoundedCornerShape(24.dp)).background(K.Panel.copy(alpha = 1f))
                    .border(1.dp, K.Edge, RoundedCornerShape(24.dp)).clickable(onClickLabel = "Close", onClick = onClose).padding(horizontal = 36.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(72.dp).clip(CircleShape).background(K.Accent), contentAlignment = Alignment.Center) { Motion.DrawnTick(40.dp, K.Page, 4.dp) }
                Words(title, 20, bold = true, centre = true)
                if (below.isNotEmpty()) Words(below, 15, K.Soft, centre = true)
            }
        } }
    }

    /** One line on a sheet: an icon and its name, arriving just after the line above (the motion library's no. 13). */
    @Composable
    internal fun SheetLine(label: String, at: Int, since: Long, icon: String? = null, glyph: Glyph? = null, below: String = "", lit: Boolean = false, onClick: () -> Unit) {
        val c = if (lit) K.Accent else K.Ink
        Row(
            with(Motion) { Modifier.arriving(at, since) }.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                if (icon != null) KueSettings.Icon(icon, 22.dp, c, SongIcons.lineFor(icon, 2f)) else if (glyph != null) Sign(glyph, 22.dp, c)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Words(label, 16, c)
                if (below.isNotEmpty()) Words(below, 12, K.Soft)
            }
        }
    }

    /** One of a sheet's quick actions: a round icon with a short word under it. */
    @Composable
    private fun QuickAction(label: String, at: Int, since: Long, icon: String? = null, glyph: Glyph? = null, lit: Boolean = false, onClick: () -> Unit) {
        Column(with(Motion) { Modifier.arriving(at, since) }.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            IconCircle(label, 52.dp, glyph = glyph, icon = icon, lit = lit, onClick = onClick)
            Words(label, 12, if (lit) K.Accent else K.Soft, centre = true, lines = 1)
        }
    }

    /**
     * A hold menu: a sheet from the bottom with the name of what was held and a line under it, then its choices. No
     * close cross (Kevin, 5 December 2026): a tap above it or a pull down closes it.
     */
    @Composable
    internal fun HoldBox(title: String, below: String, onClose: () -> Unit, choices: @Composable () -> Unit) {
        Sheet(onClose) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Words(title, 18, bold = true, lines = 2)
                if (below.isNotEmpty()) Words(below, 14, K.Soft, lines = 2)
            }
            Spacer(Modifier.height(14.dp))
            choices()
        }
    }

    /** One square on a hold menu: a drawn icon (or one of the app's own signs) with its short name under it; the full name said when held. */
    private class Tile(val label: String, val icon: String? = null, val glyph: Glyph? = null, val main: Boolean = false, val on: Boolean = false, val short: String = label, val onClick: () -> Unit)

    /**
     * A hold menu's choices as icon squares with a word under each (Kevin, 3 December 2026: "add the text to each of
     * these and spread out in a more even way"). Rows as even as they go: at most four to a row, the rows sharing the
     * squares out (11 is 4, 4, 3), a shorter row centred, every square the same width. Hold one for its full name.
     */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable
    private fun Tiles(tiles: List<Tile>) {
        val ctx = LocalContext.current
        val rows = (tiles.size + 3) / 4
        val across = if (rows == 0) 1 else (tiles.size + rows - 1) / rows
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = (maxWidth - 8.dp * (across - 1)) / across
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in tiles.chunked(across)) {
                Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    for (t in row) {
                        // No box round it (Kevin, 12 December 2026: no boxed tiles in pop-ups): the icon and its word,
                        // yellow when it is the main one or on.
                        val ink = if (t.main || t.on) K.Accent else K.Ink
                        Column(
                            Modifier.width(wide).heightIn(min = 68.dp).fillMaxHeight().clip(RoundedCornerShape(12.dp))
                                .combinedClickable(onClickLabel = t.label, onLongClick = { android.widget.Toast.makeText(ctx, t.label, android.widget.Toast.LENGTH_SHORT).show() }, onClick = t.onClick)
                                .semantics { contentDescription = t.label }
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                        ) {
                            if (t.icon != null) KueSettings.Icon(t.icon, 24.dp, ink, SongIcons.lineFor(t.icon, 2f))
                            else if (t.glyph != null) Sign(t.glyph, 24.dp, ink)
                            Words(t.short, 12, ink, bold = t.main, centre = true)
                        }
                    }
                }
            }
        }
        }
    }

    /** Play next, add to the queue, add to a playlist and save to (or take off) the phone: the same on songs, albums and artists. */
    private fun commonTiles(context: android.content.Context, songs: List<Track>, onAdd: () -> Unit, onClose: () -> Unit): List<Tile> {
        val kept = songs.isNotEmpty() && songs.all { it.id in Offline.saved }
        return listOf(
            Tile("Play next", KueSettings.Icons.PLAY_NEXT) { Playing.playNext(songs); upNextSaid(context, "Plays after this song. The list button on the player shows Up next."); onClose() },
            Tile("Add to Up next", KueSettings.Icons.QUEUE, short = "Up next") { Playing.addToQueue(songs); upNextSaid(context, "Added to Up next, after any songs you put in. The list button on the player shows it."); onClose() },
            Tile("Add to a playlist", KueSettings.Icons.PLAYLIST, short = "Playlist", onClick = onAdd),
            if (kept) Tile("Take off device", KueSettings.Icons.PHONE, on = true) { Offline.remove(songs); upNextSaid(context, "Taken off this device."); onClose() }
            else Tile("Keep on device", KueSettings.Icons.PHONE) { Offline.save(context, songs); upNextSaid(context, "Being kept on this device."); onClose() },
        )
    }

    /**
     * What can be done with a held song. Add to a playlist stays first, as before; then playing it next or later,
     * favourites, saving it to the phone, going to its album or artist, and putting its name right (Kevin, 24 Nov 2026).
     */
    @Composable
    fun SongBox(t: Track, go: ((Screen) -> Unit)? = null, start: String = "", onAlbum: String = "", onFix: (() -> Unit)? = null, onClose: () -> Unit) {
        var doing by remember { mutableStateOf(start) }
        when (doing) {
            "add" -> ListUi.AddBox("\"" + t.title + "\"", listOf(t.id), onClose = onClose)
            "edit" -> EditSong(t, onClose)
            "info" -> SongInfo(t, onClose)
            "match" -> MatchBox(listOf(t), onClose)
            "delete" -> DeleteFiles(listOf(t), t.title, onClose)
            "ring" -> RingtoneBox(t, onClose)
            "cover" -> Scanner.albumOf(t)?.let { CoverPicker(it, onClose) } ?: onClose()
            // A sheet from the bottom (Kevin, 5 December 2026, showing another app's song menu: "I expect our app to be a lot
            // more polished"): the song with its cover and a heart, four quick actions as round icons, then the rest as
            // lines, each arriving just after the one above.
            else -> Sheet(onClose) { close ->
                val context = LocalContext.current
                val since = remember { System.currentTimeMillis() }
                val fav = Sync.isFavourite(t.id)
                val kept = t.id in Offline.saved
                val album = if (go != null) Scanner.view.albums.firstOrNull { al -> al.tracks.any { it.id == t.id } } else null
                val artist = album?.artist ?: t.artist
                val hasArtist = go != null && Scanner.view.artists.any { it.name == artist }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(Scanner.artForTrack(t) ?: Scanner.singleArtFor(t), Modifier.size(60.dp), corner = 10.dp, glyphSize = 26.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Words(t.title, 17, bold = true, lines = 2, name = true)
                        Words(listOf(t.artist, t.album).filter { it.isNotBlank() }.joinToString(" · "), 13, K.Soft, lines = 2)
                    }
                    Spacer(Modifier.width(10.dp))
                    IconCircle(if (fav) "Take out of favourites" else "Add to favourites", 44.dp, glyph = if (fav) Glyph.HEART_FULL else Glyph.HEART, lit = fav) { Sync.flipFavourite(t.id) }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    QuickAction("Play next", 0, since, icon = KueSettings.Icons.PLAY_NEXT) { Playing.playNext(listOf(t)); upNextSaid(context, "Plays after this song."); close() }
                    QuickAction("Up next", 1, since, icon = KueSettings.Icons.QUEUE) { Playing.addToQueue(listOf(t)); upNextSaid(context, "Added to the end of Up next."); close() }
                    QuickAction("Playlist", 2, since, icon = KueSettings.Icons.PLAYLIST) { doing = "add" }
                    QuickAction(if (kept) "On phone" else "Keep", 3, since, icon = KueSettings.Icons.PHONE, lit = kept) {
                        if (kept) { Offline.remove(listOf(t)); upNextSaid(context, "Taken off this device.") } else { Offline.save(context, listOf(t)); upNextSaid(context, "Being kept on this device.") }
                        close()
                    }
                }
                Spacer(Modifier.height(14.dp))
                androidx.compose.material3.HorizontalDivider(color = K.Edge)
                Spacer(Modifier.height(6.dp))
                var n = 4
                SheetLine("Song info and edit", n++, since, icon = KueSettings.Icons.INFO, below = "Everything in the file, to change") { doing = "info" }
                if (onFix != null) SheetLine("Fix the file", n++, since, icon = KueSettings.Icons.FIX, below = "The right cover and album put in") { onFix() }
                // Not offered on the album's own page.
                if (album != null && go != null && album.key != onAlbum) SheetLine("Go to the album", n++, since, icon = SongIcons.ALBUM, below = album.title) { onClose(); go(Screen.AlbumPage(album.key)) }
                if (hasArtist && go != null) SheetLine("Go to the artist", n++, since, icon = KueSettings.Icons.PERSON, below = artist) { onClose(); go(Screen.ArtistPage(artist)) }
                // This song, then songs from your music that go with it; the player opens full screen (3 December 2026).
                SheetLine("Mix: this song, then ones like it", n++, since, icon = KueSettings.Icons.SHUFFLE) {
                    Playing.play(listOf(t) + Smart.suggest(listOf(t), Scanner.data.tracks, Scanner.data, 40).shuffled(), 0)
                    onClose()
                    go?.invoke(Screen.NowPlaying)
                }
                SheetLine("Set as ringtone", n++, since, icon = KueSettings.Icons.RING) { doing = "ring" }
                SheetLine("Delete the file", n++, since, icon = KueSettings.Icons.BIN) { doing = "delete" }
            }
        }
    }

    /**
     * Everything about one song in one place (Kevin, 26 November 2026: "the file editing should be in a table list in
     * info"). Its cover (tap to choose another), then one table of what is written in the file: song name, artist,
     * album, album artist, year, track and disc, each tapped to change. Match by sound fills the table from the song's
     * own sound. Save writes it all into the file in the Drive and names the file after the song. Under it, what the
     * catalogue knows and the file's own details, then where else to open the song.
     */
    @Composable
    fun SongInfo(t: Track, onClose: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val open = { url: String ->
            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            Unit
        }
        val album0 = remember(t.id) { Scanner.albumOf(t) }
        val facts by androidx.compose.runtime.produceState(album0?.let { Scanner.data.facts[it.key] }, t.id) {
            if (album0 != null && value?.detailed != true) value = withContext(Dispatchers.IO) { runCatching { Scanner.detailsFor(album0) }.getOrNull() } ?: value
        }
        // The table as it is in the file now, and as edited.
        val was = remember(t.id) {
            androidx.compose.runtime.mutableStateListOf(t.title, t.artist, t.album, Library.albumArtistOf(t), if (t.year > 0) t.year.toString() else "",
                if (t.trackNo > 0) t.trackNo.toString() else "", if (t.discNo > 0) t.discNo.toString() else "", Library.genreOf(t, Scanner.data))
        }
        val now = remember(t.id) { androidx.compose.runtime.mutableStateListOf(*was.toTypedArray()) }
        val labels = listOf("Song name", "Artist", "Album", "Album artist", "Year", "Track number", "Disc", "Genre")
        var editing by remember { mutableStateOf(-1) }
        var saying by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf("") }
        var choosing by remember { mutableStateOf(false) }
        var checkAfter by remember { mutableStateOf(false) }
        if (choosing) album0?.let { al -> CoverPicker(al) { choosing = false } } ?: run { choosing = false }
        val changed = now.indices.any { now[it].trim() != was[it] }
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val save = {
            keyboard?.hide()
            editing = -1
            busy = "Saving into the file…"
            saying = ""
            val e = Fixer.Edit(
                now[0].trim(), now[1].trim(), now[2].trim(), now[3].trim().ifBlank { now[1].trim() },
                now[4].trim().toIntOrNull() ?: 0, now[5].trim().toIntOrNull() ?: 0, now[6].trim().toIntOrNull() ?: 0, now[7].trim(),
            )
            val go = {
                scope.launch {
                    saying = withContext(Dispatchers.IO) { Fixer.saveDetails(context.applicationContext, t, e) }
                    // Saved: the file now holds what was typed, so Save goes and the box being typed in closes (Kevin,
                    // 27 November 2026: "says edit is saved but still gives option to save ... and is open").
                    if (saying.startsWith("Saved into")) { now.indices.forEach { i -> was[i] = now[i].trim(); now[i] = now[i].trim() }; editing = -1; checkAfter = true }
                    busy = ""
                }
                Unit
            }
            if (Google.canEdit) go() else Fixer.askPermission { go() }
        }
        // Saved: the file as it is now, then close (Kevin, 27 November 2026: save, final check, close).
        if (checkAfter) ReviewUi.FinalCheck(t, 1, onChangeAgain = { checkAfter = false }) { checkAfter = false; onClose() }
        val infoScroll = androidx.compose.foundation.rememberScrollState()
        val pullClose = KueSettings.rememberPullToClose { if (busy.isEmpty()) onClose() }
        Dialog(onDismissRequest = { if (busy.isEmpty()) onClose() }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
          // The one Kue header: the title in the middle, one close on the right, rolling up as the page scrolls.
          Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(horizontal = 18.dp)) {
            KueSettings.PanelHeader("Song info", look, scrolled = infoScroll.value > 0) { if (busy.isEmpty()) onClose() }
            Column(
                Modifier.weight(1f).fillMaxWidth().nestedScroll(pullClose).verticalScroll(infoScroll).padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.fillMaxWidth().clickable(onClickLabel = "Choose the cover") { choosing = true }) {
                    Cover(Scanner.artForTrack(t) ?: Scanner.singleArtFor(t), Modifier.fillMaxWidth().aspectRatio(1f), corner = 16.dp, glyphSize = 72.dp)
                }
                Button("Choose the cover", main = false, icon = KueSettings.Icons.DISC, modifier = Modifier.fillMaxWidth()) { choosing = true }
                ReviewTick(t)

                // 1. What is written in the file, each line tapped to change.
                Words("In the file", 17, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(horizontal = 14.dp, vertical = 6.dp)) {
                    labels.forEachIndexed { i, label ->
                        if (editing == i) {
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Words(label, 13, K.Soft)
                                EditField(now[i]) { now[i] = it }
                            }
                        } else {
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Change $label") { editing = i }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Words(label, 14, K.Soft, modifier = Modifier.width(118.dp))
                                Words(now[i].ifBlank { "Not set" }, 15, if (now[i].trim() != was[i]) K.Accent else if (now[i].isBlank()) K.Soft else K.Ink, modifier = Modifier.weight(1f))
                                KueSettings.Icon(KueSettings.Icons.EDIT, 16.dp, K.Soft, 2f)
                            }
                        }
                    }
                }
                // Match by sound fills the table from the song itself; nothing is written until Save.
                Button(if (busy == "listen") "Listening to the song…" else "Fill in by its sound (Shazam)", main = false, icon = KueSettings.Icons.MIC, modifier = Modifier.fillMaxWidth()) {
                    if (busy.isNotEmpty()) return@Button
                    busy = "listen"
                    saying = ""
                    scope.launch {
                        val got = withContext(Dispatchers.IO) { runCatching { SoundMatch.identify(t) } }
                        busy = ""
                        val f = got.getOrNull()?.firstOrNull()
                        when {
                            f != null -> {
                                now[0] = f.title; now[1] = f.artist
                                f.albums.firstOrNull()?.let { now[2] = it; now[3] = f.artist }
                                if (f.year.length >= 4) now[4] = f.year.take(4)
                                saying = "Found by its sound: " + f.title + " by " + f.artist + ". Check it, then Save."
                            }
                            got.isFailure -> saying = got.exceptionOrNull()?.message ?: "Listening didn't work."
                            else -> saying = "Not known by its sound. Put the names in by hand."
                        }
                    }
                }
                // Every detail in the file, look-ups and the cover in one place (Kevin, 27 November 2026: "full access").
                var byHand by remember { mutableStateOf(false) }
                if (byHand) FixByHandUi.Page(listOf(t), null, Scanner.data.fixProblems[t.id].orEmpty()) { byHand = false }
                Button("Everything in the file, and look it up", main = false, icon = KueSettings.Icons.EDIT, modifier = Modifier.fillMaxWidth()) { byHand = true }
                if (busy.isNotEmpty() && busy != "listen") Working(busy)
                if (saying.isNotEmpty()) Words(saying, 14, K.Accent)
                if (changed && busy.isEmpty()) {
                    Button("Save into the file", icon = KueSettings.Icons.TICK, modifier = Modifier.fillMaxWidth()) { save() }
                    Button("Undo changes", main = false, modifier = Modifier.fillMaxWidth()) { was.forEachIndexed { i, v -> now[i] = v }; editing = -1 }
                    Words("Saved into the file in your Drive, which is then named after the song. Google keeps the old version for 30 days.", 13, K.Soft)
                }

                // 2. What the music catalogue knows.
                val about = buildList {
                    // The short genre first, for anyone's music (2 December 2026); the longer names after it.
                    val kind = Library.shownGenre(t, Scanner.data)
                    if (kind.isNotBlank()) add("Genre" to kind)
                    val more = (listOf(Library.genreOf(t, Scanner.data)) + facts?.genres.orEmpty().map { Library.tidyGenre(it) })
                        .filter { it.isNotBlank() && !it.equals(kind, ignoreCase = true) }.distinctBy { it.lowercase() }
                    if (more.isNotEmpty()) add("Also" to more.joinToString(", "))
                    if (!t.composer.isNullOrBlank()) add("Written by" to t.composer!!)
                    if (t.durationMs > 0) add("Length" to Library.clock(t.durationMs))
                    facts?.firstOut?.takeIf { it.isNotBlank() }?.let { add("First out" to Library.date(it)) }
                    facts?.type?.takeIf { it.isNotBlank() }?.let { add("Album type" to it) }
                    facts?.label?.takeIf { it.isNotBlank() }?.let { add("Record label" to it + (facts?.catalogueNo?.takeIf { c -> c.isNotBlank() }?.let { c -> " · $c" } ?: "")) }
                    facts?.country?.takeIf { it.isNotBlank() }?.let { add("Released in" to (java.util.Locale("", it).displayCountry.ifBlank { it })) }
                    Scanner.data.singleTitles[t.id]?.let { add("Came out as a single" to it) }
                }
                if (about.isNotEmpty()) {
                    Words("About it", 17, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                    FactTable(about)
                }

                // 3. The file itself.
                Words("The file", 17, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                FactTable(buildList {
                    add("File" to t.fileName)
                    add("Type" to Library.ending(Library.realName(t)).uppercase())
                    if (t.size > 0) add("Size" to String.format("%.1f MB", t.size / 1_000_000.0))
                    if (t.size > 0 && t.durationMs > 0) add("Quality" to ((t.size * 8 / (t.durationMs / 1000.0)) / 1000).toInt().toString() + " kbps")
                    Scanner.data.folders.firstOrNull { it.id == t.folderId }?.let { add("Folder in your Drive" to it.name) }
                    add("On this phone" to if (t.id in Offline.saved) "Yes" else "No")
                    add("Written to the file" to when { t.fixed && t.fixedFully -> "Yes, with its cover"; t.fixed -> "Yes, no cover yet"; else -> "Not yet" })
                    Scanner.data.fixProblems[t.id]?.let { add("Why not" to it) }
                })

                Button("Play it", glyph = Glyph.PLAY, modifier = Modifier.fillMaxWidth()) { Playing.play(listOf(t), 0); onClose() }
                OpenSong.Choices(t.artist, t.title)
                Button("Look it up on the web", main = false, icon = KueSettings.Icons.WEB, modifier = Modifier.fillMaxWidth()) { open("https://www.google.com/search?q=" + java.net.URLEncoder.encode(Library.webSearchWords(t.artist, t.title, t.album), "UTF-8")) }
                Scanner.releaseFor(t)?.let { release ->
                    Button("Its record in the catalogue", main = false, icon = KueSettings.Icons.OPEN, modifier = Modifier.fillMaxWidth()) { open("https://musicbrainz.org/release/" + release.first) }
                }
            }
          }
        } }
    }

    /**
     * The bar at the top of a panel: pull it down to close the panel (Kevin, 26 November 2026: swipes and pull-downs to
     * close, no build-up of screens). Tapping outside a panel or Back closes it too.
     */
    @Composable
    internal fun PullBar(onClose: () -> Unit) {
        var pulled by remember { mutableFloatStateOf(0f) }
        Box(
            Modifier.fillMaxWidth().height(28.dp).pointerInput(Unit) {
                detectVerticalDragGestures(onDragStart = { pulled = 0f }, onDragEnd = { if (pulled > 60f) onClose() }) { change, dy -> change.consume(); pulled += dy }
            }.clickable(onClickLabel = "Close", onClick = onClose),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.size(width = 44.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(K.Soft.copy(alpha = 0.6f))) }
    }

    /** Says where songs put in Up next went. */
    private fun upNextSaid(context: android.content.Context, text: String) =
        android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_SHORT).show()

    /** A plain two-column table: label on the left, value on the right. */
    @Composable
    private fun FactTable(rows: List<Pair<String, String>>) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, value) in rows) Row {
                Words(label, 14, K.Soft, modifier = Modifier.width(118.dp))
                Words(value, 14, modifier = Modifier.weight(1f))
            }
        }
    }

    /**
     * Match by sound, for one song or every song on an album (Kevin, 25 November 2026): KueSounds listens to each file,
     * says what it is and how sure it is, then Use these puts the names right in the files and the songs on their album.
     */
    @Composable
    private fun MatchBox(songs: List<Track>, onClose: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val found = remember { androidx.compose.runtime.mutableStateMapOf<String, List<SoundMatch.Found>>() }
        val problems = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
        var listening by remember { mutableStateOf(0) }
        var saving by remember { mutableStateOf("") }
        var done by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            for ((i, t) in songs.withIndex()) {
                listening = i + 1
                val got = withContext(Dispatchers.IO) { runCatching { SoundMatch.identify(t) } }
                got.onSuccess { found[t.id] = it }.onFailure { problems[t.id] = it.message ?: "It didn't work." }
                // A wrong key stops the lot: every song would say the same.
                if (got.exceptionOrNull()?.message?.contains("key") == true) break
            }
            listening = 0
        }
        // The album most of the songs are on, for an album's worth: every matched song goes on it when it lists it.
        val album = remember(found.size) {
            found.values.mapNotNull { it.firstOrNull()?.albums }.flatten().groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        }
        Dialog(onDismissRequest = { if (saving.isEmpty()) onClose() }) { Ui.Grab {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Page).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Words("Match by sound", 19, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                if (listening > 0) Working("Listening to " + (if (songs.size == 1) "the song" else "song $listening of ${songs.size}") + "…")
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(songs, key = { it.id }) { t ->
                        val best = found[t.id]?.firstOrNull()
                        // The album's cover beside each find (Kevin, 29 November 2026: "album artwork"): the one the
                        // sound finder gave, else the cover the song has now, else the drawn disc.
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(K.Panel).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val pic = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)).background(K.Raised)
                        val own = remember(t.id) { Scanner.coverOf(t) }
                        when {
                            !best?.cover.isNullOrBlank() -> coil3.compose.AsyncImage(model = best!!.cover, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = pic)
                            own != null -> coil3.compose.AsyncImage(model = own, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = pic)
                            else -> Box(pic, contentAlignment = Alignment.Center) { KueSettings.Icon(KueSettings.Icons.DISC, 28.dp, K.Soft, 2f) }
                        }
                        Column(Modifier.weight(1f)) {
                            Words(t.title + " · " + t.artist, 13, K.Soft, lines = 2)
                            when {
                                best != null -> {
                                    Words(best.title, 16, bold = true, lines = 2)
                                    Words(best.artist, 14, K.Accent, lines = 2)
                                    val on = when {
                                        album != null && album in best.albums -> "On " + album
                                        best.albums.isNotEmpty() -> "On " + best.albums.first()
                                        best.single != null -> "Single: " + best.single
                                        else -> ""
                                    }
                                    if (on.isNotEmpty()) Words(on, 13, K.Soft, lines = 2)
                                    Words(if (best.from == "Shazam") "Named by Shazam" else "Sure: " + (best.score * 100).toInt() + "%", 13, K.Soft)
                                }
                                t.id in problems -> Words(problems[t.id].orEmpty(), 13, K.Accent, lines = 3)
                                t.id in found -> Words("Not in the sound database.", 13, K.Soft)
                                else -> Words("Waiting", 13, K.Soft)
                            }
                        }
                        }
                    }
                }
                if (saving.isNotEmpty()) Working(saving)
                val usable = songs.filter { found[it.id]?.firstOrNull() != null }
                if (listening == 0 && saving.isEmpty() && !done && usable.isNotEmpty()) {
                    Words("Use these: puts each name and artist into its file in your Drive, and the songs on their album. Google keeps the old version for 30 days.", 13, K.Soft, lines = 4)
                    Button("Use these", icon = KueSettings.Icons.TICK, modifier = Modifier.fillMaxWidth()) {
                        val go = {
                            scope.launch {
                                for ((i, t) in usable.withIndex()) {
                                    val best = found[t.id]!!.first()
                                    saving = "Saving " + (i + 1) + " of " + usable.size + "…"
                                    withContext(Dispatchers.IO) { Fixer.rename(context.applicationContext, t, best.title, best.artist) }
                                }
                                // Each song on the album most of them share, or its own first album, or its single.
                                val byAlbum = usable.groupBy { t ->
                                    val best = found[t.id]!!.first()
                                    when { album != null && album in best.albums -> album; best.albums.isNotEmpty() -> best.albums.first(); else -> best.single }
                                }
                                Scanner.markSoundMatched(usable.map { it.id }.toSet())
                                for ((name, list) in byAlbum) if (name != null) Scanner.setSongsAlbum(list.map { it.id }.toSet(), name, found[list.first().id]!!.first().artist)
                                saving = ""
                                done = true
                            }
                            Unit
                        }
                        if (Google.canEdit) go() else Fixer.askPermission { go() }
                    }
                }
                if (done) Words("Saved. The albums are looked up again with the right names.", 14, K.Accent, lines = 2)
                Button("Close", main = false, icon = KueSettings.Icons.CROSS, modifier = Modifier.fillMaxWidth()) { if (saving.isEmpty()) onClose() }
            }
        } }
    }

    /** Set as ringtone: asked first, then done, saying how it went. */
    @Composable
    private fun RingtoneBox(t: Track, onClose: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var busy by remember { mutableStateOf(false) }
        var said by remember { mutableStateOf("") }
        HoldBox("Make \"" + t.title + "\" your ringtone?", t.artist, { if (!busy) onClose() }) {
            Words("It's copied into the phone's Ringtones folder and set as the ringtone for calls.", 14, K.Soft, lines = 3)
            if (busy) Working("Setting it…")
            if (said.isNotEmpty()) Words(said, 14, K.Accent, lines = 5)
            // One question, Yes / Not now (design.md); the foot Cancel is gone from hold boxes.
            if (!busy && said.isEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button("Set it", icon = KueSettings.Icons.RING, modifier = Modifier.weight(1f)) {
                    busy = true
                    scope.launch {
                        said = withContext(Dispatchers.IO) { runCatching { Ringtone.set(context.applicationContext, t) }.getOrElse { "It didn't work: " + (it.message ?: "the song couldn't be fetched") } }
                        busy = false
                    }
                }
                Button("Not now", main = false, modifier = Modifier.weight(1f), onClick = onClose)
            }
        }
    }

    private val deleteWork = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)

    /**
     * Which file a delete is about, in full (Kevin, 16 December 2026, marked on the box: "make better ID of file"): the
     * album, its length, the file's own name, what kind and size it is, and the folder it is in on the Drive.
     */
    private fun fileFacts(t: Track): List<Pair<String, String>> = buildList {
        add("File" to t.fileName)
        if (t.album.isNotBlank()) add("Album" to t.album + if (t.year > 0) " (" + t.year + ")" else "")
        if (t.durationMs > 0) add("Length" to Library.clock(t.durationMs))
        fileWords(t).takeIf { it.isNotBlank() }?.let { add("Type" to it) }
        Scanner.data.folders.firstOrNull { it.id == t.folderId }?.let { add("Folder" to it.name) }
        val twins = Scanner.data.tracks.count { it.id != t.id && it.title.equals(t.title, ignoreCase = true) && it.artist.equals(t.artist, ignoreCase = true) }
        if (twins > 0) add("Copies" to if (twins == 1) "You have 1 other file of this song" else "You have $twins other files of this song")
    }

    /**
     * Deletes songs' files: one song, or every song on an album (Kevin, 29 November 2026: "put in Delete file" on the
     * album menu). Asked first. Each file goes to the Drive's bin (kept 30 days there) and leaves KueSounds.
     */
    @Composable
    internal fun DeleteFiles(songs: List<Track>, name: String, onClose: () -> Unit) {
        val context = LocalContext.current
        // Carries on to the end whatever happens to the page behind: the box used to be taken off the screen as the song
        // left the library, which stopped it half way, before it could say "Deleted" and close (16 December 2026).
        val scope = deleteWork
        var busy by remember { mutableStateOf(false) }
        var done by remember { mutableIntStateOf(0) }
        var saying by remember { mutableStateOf("") }
        val many = songs.size > 1
        // A smarter ask (Kevin, 6 December 2026: "smarten up"): a red bin in a soft red ring, the question, the song with
        // its cover, one short line, then a red Delete across the sheet and Cancel under it. Each part arrives in turn.
        val danger = Color(0xFFE5484D)
        val first = songs.firstOrNull()
        val act: () -> Unit = act@{
                if (busy) return@act
                val go = {
                    busy = true
                    done = 0
                    scope.launch {
                        val gone = mutableSetOf<String>()
                        var failed: Throwable? = null
                        withContext(Dispatchers.IO) {
                            for (t in songs) {
                                val r = runCatching { Drive.trash(t.id, Google.editToken() ?: throw Drive.SignedOut()) }
                                if (r.isSuccess) {
                                    gone += t.id
                                    Scanner.note("deleted by hand (to the Drive's bin): " + t.fileName)
                                } else {
                                    failed = r.exceptionOrNull()
                                    if (failed is Drive.SignedOut) break
                                }
                                done++
                            }
                            val goneSongs = songs.filter { it.id in gone }
                            if (goneSongs.isNotEmpty()) {
                                Offline.remove(goneSongs)
                                Scanner.removeTracks(gone)
                            }
                        }
                        // Out of what is lined up too; the one playing gives way to the next.
                        if (gone.isNotEmpty()) Playing.dropSongs(gone)
                        busy = false
                        val f = failed
                        if (f == null) {
                            android.widget.Toast.makeText(context, (if (many) "Deleted " + songs.size + " files." else "Deleted.") + " They're in your Drive's bin for 30 days.", android.widget.Toast.LENGTH_SHORT).show()
                            onClose()
                        } else {
                            val why = if (f is Drive.SignedOut) "Google needs the edit permission. Try again." else (f.message ?: "it didn't work")
                            saying = (if (gone.isEmpty()) "Not deleted: " else "Deleted " + gone.size + " of " + songs.size + ". The rest weren't: ") + why
                        }
                    }
                    Unit
                }
                if (Google.canEdit) go() else Fixer.askPermission { go() }
        }
        Sheet({ if (!busy) onClose() }) { close ->
            val since = remember { System.currentTimeMillis() }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(with(Motion) { Modifier.arriving(0, since) }.size(60.dp).clip(CircleShape).background(danger.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    KueSettings.Icon(KueSettings.Icons.BIN, 28.dp, danger, SongIcons.lineFor(KueSettings.Icons.BIN, 2f))
                }
                Words(if (many) "Delete these " + songs.size + " songs?" else "Delete this song?", 20, bold = true, centre = true, modifier = with(Motion) { Modifier.arriving(1, since) })
                Row(
                    with(Motion) { Modifier.arriving(2, since) }.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Raised).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(first?.let { Scanner.coverOf(it) }, Modifier.size(72.dp), corner = 10.dp, glyphSize = 30.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Words(name, 16, bold = true, lines = 2)
                        Words(if (many) count(songs.size, "song") else first?.artist.orEmpty(), 13, K.Soft, lines = 1)
                    }
                }
                // The very file: its name, album, length, type and folder; for several, their file names.
                if (!many && first != null) Column(with(Motion) { Modifier.arriving(3, since) }.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, value) in remember(first.id) { fileFacts(first) }) Row {
                        Words(label, 14, K.Soft, modifier = Modifier.width(72.dp))
                        Words(value, 14, modifier = Modifier.weight(1f))
                    }
                } else if (many) Column(with(Motion) { Modifier.arriving(3, since) }.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (t in songs.take(8)) Words(t.fileName, 13)
                    if (songs.size > 8) Words("and " + (songs.size - 8) + " more", 13, K.Soft)
                }
                Words(
                    "It goes to your Google Drive bin. You can get " + (if (many) "them" else "it") + " back from there for 30 days.",
                    14, K.Soft, centre = true, lines = 3, modifier = with(Motion) { Modifier.arriving(3, since) },
                )
                if (busy && many) Working("Deleting " + (done + 1).coerceAtMost(songs.size) + " of " + songs.size + "…")
                if (saying.isNotEmpty()) Words(saying, 14, K.Accent, centre = true, lines = 3)
                Box(
                    // Red words and the bin, no filled button (no boxes on a phone, 12 December 2026).
                    with(Motion) { Modifier.arriving(4, since) }.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(16.dp)).graphicsLayer { alpha = if (busy) 0.6f else 1f }
                        .clickable(onClickLabel = "Delete", onClick = act),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KueSettings.Icon(KueSettings.Icons.BIN, 22.dp, danger, SongIcons.lineFor(KueSettings.Icons.BIN, 2f))
                        Spacer(Modifier.width(10.dp))
                        Words(if (busy) "Deleting…" else "Delete", 18, danger, bold = true)
                    }
                }
                Box(
                    with(Motion) { Modifier.arriving(5, since) }.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).clickable(onClickLabel = "Cancel") { if (!busy) close() },
                    contentAlignment = Alignment.Center,
                ) { Words("Cancel", 16, K.Ink) }
            }
        }
    }

    /** What can be done with a held album (Kevin, 24 November 2026). */
    @Composable
    private fun AlbumBox(al: Album, go: (Screen) -> Unit, onClose: () -> Unit) {
        val context = LocalContext.current
        var adding by remember { mutableStateOf(false) }
        var editing by remember { mutableStateOf(false) }
        // Edit file: every detail in the files, the cover, sound and web, then the check (Kevin, 27 November 2026: "give
        // full file edit"). An album of one song opens as that song.
        if (editing) { FixByHandUi.Page(al.tracks, if (al.tracks.size == 1) null else al.title, "", onClose = onClose); return }
        var matching by remember { mutableStateOf(false) }
        if (matching) { MatchBox(al.tracks, onClose); return }
        if (adding) { ListUi.AddBox("the album", al.tracks.map { it.id }, onClose = onClose); return }
        var picking by remember { mutableStateOf(false) }
        if (picking) { CoverPicker(al, onClose); return }
        var deleting by remember { mutableStateOf(false) }
        if (deleting) { DeleteFiles(al.tracks, al.title, onClose); return }
        HoldBox(al.title, listOf(al.artist, count(al.tracks.size, "song")).joinToString(" · "), onClose) {
            // Icon squares with a word under each, in place of the stack of big buttons (Kevin, 29 November 2026:
            // "condense, put in Delete file"; 3 December 2026: words back, spread evenly).
            Tiles(buildList {
                add(Tile("Play", glyph = Glyph.PLAY, main = true) { Playing.play(al.tracks, 0); onClose() })
                add(Tile("Shuffle", KueSettings.Icons.SHUFFLE) { Playing.play(al.tracks, 0, shuffled = true); onClose() })
                addAll(commonTiles(context, al.tracks, { adding = true }, onClose))
                add(Tile("Edit file", KueSettings.Icons.EDIT, short = "Edit") { editing = true })
                add(Tile("Cover", KueSettings.Icons.PHOTO) { picking = true })
                add(Tile("Name it by its sound", KueSettings.Icons.MIC, short = "By sound") { matching = true })
                if (Scanner.view.artists.any { it.name == al.artist }) add(Tile("Artist", KueSettings.Icons.PERSON) { onClose(); go(Screen.ArtistPage(al.artist)) })
                if (Fixer.hasWork(al)) add(Tile("Fix the files", KueSettings.Icons.FIX, short = "Fix") { Fixer.fix(context, listOf(al)); onClose() })
                add(Tile(if (al.tracks.size == 1) "Delete file" else "Delete the files", KueSettings.Icons.BIN, short = "Delete") { deleting = true })
            })
        }
    }

    /** What can be done with a held artist: everything of theirs (Kevin, 24 November 2026). */
    @Composable
    private fun ArtistBox(a: Artist, onClose: () -> Unit) {
        val all = remember(a) { a.albums.flatMap { it.tracks } }
        var adding by remember { mutableStateOf(false) }
        if (adding) { ListUi.AddBox(a.name, all.map { it.id }, onClose = onClose); return }
        HoldBox(a.name, count(a.albums.size, "album") + " · " + count(a.songCount, "song"), onClose) {
            val context = LocalContext.current
            Tiles(listOf(
                Tile("Play all", glyph = Glyph.PLAY, main = true) { Playing.play(all, 0); onClose() },
                Tile("Shuffle", KueSettings.Icons.SHUFFLE) { Playing.play(all, 0, shuffled = true); onClose() },
            ) + commonTiles(context, all, { adding = true }, onClose))
        }
    }

    /**
     * Puts an album's name and artist right by hand (Kevin, 25 November 2026: an album the catalogue didn't find is
     * usually a spelling). Kept in KueSounds at once and looked up again; written into the files when they are fixed.
     */
    @Composable
    private fun EditAlbum(al: Album, onClose: () -> Unit) {
        var title by remember { mutableStateOf(al.title) }
        var artist by remember { mutableStateOf(al.artist) }
        var saying by remember { mutableStateOf("") }
        Dialog(onDismissRequest = onClose) { Ui.Grab {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Page).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Words("Edit the album", 18, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                Words("Album name", 13, K.Soft)
                EditField(title) { title = it }
                Words("Artist", 13, K.Soft)
                EditField(artist) { artist = it }
                Words("It's looked up again straight away. The files get the new name when you next press Fix.", 13, K.Soft, lines = 3)
                if (saying.isNotEmpty()) Words(saying, 14, K.Accent, lines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button("Save", modifier = Modifier.weight(1f)) {
                        val name = title.trim()
                        val who = artist.trim()
                        if (name.isEmpty() || who.isEmpty()) { saying = "The album needs a name and an artist."; return@Button }
                        Scanner.renameAlbum(al, name, who)
                        onClose()
                    }
                    Button("Cancel", main = false, modifier = Modifier.weight(1f), onClick = onClose)
                }
            }
        } }
    }

    /**
     * Puts a song's name and artist right by hand, and writes them into its file in the Drive with everything
     * else inside taken out (old comments, wrong album names, wrong pictures). Kevin, 23 November 2026.
     */
    @Composable
    private fun EditSong(t: Track, onClose: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var title by remember { mutableStateOf(t.title) }
        var artist by remember { mutableStateOf(t.artist) }
        var saying by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        Dialog(onDismissRequest = { if (!busy) onClose() }) { Ui.Grab {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Page).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Words("Edit the song", 18, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                Words("Song name", 13, K.Soft)
                EditField(title) { title = it }
                val plain = Library.withoutBrackets(title)
                if (plain != title.trim()) Button("Take out the part in brackets", main = false, modifier = Modifier.fillMaxWidth()) { title = plain }
                Words("Artist", 13, K.Soft)
                EditField(artist) { artist = it }
                Words(
                    "Saving writes this into the file in your Drive and takes everything else out of it: old comments, wrong album " +
                        "names and wrong pictures. Its album, year and the album's own cover stay. Google keeps the old version for 30 days.",
                    13, K.Soft, lines = 6,
                )
                if (saying.isNotEmpty()) Words(saying, 14, K.Accent, lines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(if (busy) "Saving…" else "Save", modifier = Modifier.weight(1f)) {
                        val name = title.trim()
                        val who = artist.trim()
                        if (busy) return@Button
                        if (name.isEmpty() || who.isEmpty()) { saying = "The song needs a name and an artist."; return@Button }
                        val go = {
                            busy = true
                            saying = ""
                            scope.launch {
                                val said = withContext(Dispatchers.IO) { Fixer.rename(context.applicationContext, t, name, who) }
                                busy = false
                                if (said.startsWith("Saved")) {
                                    android.widget.Toast.makeText(context, said, android.widget.Toast.LENGTH_SHORT).show()
                                    onClose()
                                } else saying = said
                            }
                            Unit
                        }
                        if (Google.canEdit) go() else Fixer.askPermission { go() }
                    }
                    Button("Cancel", main = false, modifier = Modifier.weight(1f)) { if (!busy) onClose() }
                }
            }
        } }
    }

    /**
     * Sort with AI (Kevin, 28 November 2026): get a free key, paste it, sort. The sure ones are written into the files,
     * the rest wait in Check one at a time with the AI's answer filled in.
     */
    @Composable
    private fun AiSortPanel(items: List<ReviewUi.Item>, onByHand: () -> Unit, onClose: () -> Unit) {
        val ctx = LocalContext.current
        val k = remember(AiSort.keyChanges) { AiSort.key }
        var typed by remember { mutableStateOf("") }
        var changing by remember { mutableStateOf(AiSort.whose(k).isEmpty()) }
        var checkingKey by remember { mutableStateOf(false) }
        var keySaid by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()
        val open = { url: String ->
            runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            Unit
        }
        Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(start = 18.dp, end = 18.dp, bottom = 18.dp)) {
                KueSettings.PanelHeader("Fix these files", look, onClose = onClose)
                // One place to fix the files, by hand or with AI (Kevin, 3 December 2026: two tiles, a pencil and the AI,
                // were unclear; "combine into 1 fix area"). By hand first: it needs no key.
                if (items.isNotEmpty()) {
                    Button("One by one, by hand", main = false, icon = KueSettings.Icons.EDIT, modifier = Modifier.fillMaxWidth()) { onByHand() }
                    Words("Or with AI:", 17, bold = true, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                }
                if (changing) Column(Modifier.weight(1f).verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Short, one action at a time (Kevin, 29 November 2026: "word salad", "why 2 buttons"). The how-it-works
                    // words only while the key is being set up.
                    if (changing) {
                        Words("AI looks up each song and puts its details right. The ones it is sure of are written into the files; you look over the rest.", 15)
                        Words("1. Get a free key", 17, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                        Button("Get a free Google key", icon = KueSettings.Icons.WEB, modifier = Modifier.fillMaxWidth()) { open("https://aistudio.google.com/apikey") }
                        Words("Sign in with your Google account, tap Create API key, then copy it. Free, no card needed.", 13, K.Soft)
                        Button("Or an OpenRouter key", main = false, icon = KueSettings.Icons.WEB, modifier = Modifier.fillMaxWidth()) { open("https://openrouter.ai/keys") }
                        Words("OpenRouter: only its free models are used, so it costs nothing.", 13, K.Soft)
                        Words("2. Paste it here", 17, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) { EditField(typed) { typed = it.trim() } }
                            Button("Paste", main = false, modifier = Modifier.height(52.dp)) {
                                typed = (ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
                                    ?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty().trim()
                            }
                        }
                        if (typed.isNotBlank() && AiSort.whose(typed).isEmpty()) Words("That isn't a Google or OpenRouter key. A Google key starts AQ. or AIza, an OpenRouter key sk-or-.", 13, K.Accent)
                        // Tried before it is kept, so a key that won't work says why at once, in Google's own words.
                        if (checkingKey) Words("Checking the key…", 14, K.Accent)
                        else if (AiSort.whose(typed).isNotEmpty()) Button("Use this key", icon = KueSettings.Icons.TICK, modifier = Modifier.fillMaxWidth()) {
                            checkingKey = true
                            keySaid = ""
                            val tried = typed
                            scope.launch {
                                val why = withContext(Dispatchers.IO) { AiSort.test(tried) }
                                checkingKey = false
                                if (why == null) { AiSort.key = tried; changing = false; keySaid = "The key works." } else keySaid = why
                            }
                        }
                        if (keySaid.isNotEmpty()) Words(keySaid, 14, K.Accent)
                    }
                    if (changing) Words("The key stays on this phone. When the day's free allowance is used up it stops and says so; tap Fix again the next day and it carries on.", 13, K.Soft)
                }
                // One page for the AI (Kevin, 2 December 2026: Fix with AI was a near-blank page and its answers a
                // second one, "combine them"): the key, what it is doing, then its answers to tick and save, below.
                if (!changing) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Words(AiSort.whose(k) + " key, ending " + k.takeLast(4) + if (keySaid == "The key works.") ". It works." else "", 14, K.Soft, modifier = Modifier.weight(1f))
                        Words("Change", 14, K.Accent, bold = true, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { typed = ""; changing = true }.padding(8.dp))
                    }
                    if (AiSort.running) {
                        // The motion library's "thinking": dots while the AI works (Kevin, 2 December 2026).
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Motion.ThinkingDots()
                            Words(AiSort.status, 15, K.Accent, modifier = Modifier.weight(1f))
                        }
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { if (AiSort.total == 0) 0f else AiSort.done.toFloat() / AiSort.total }, color = K.Accent, trackColor = K.Raised,
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        )
                        Words("It carries on with this closed and the screen off.", 13, K.Soft)
                        Button("Stop", main = false, modifier = Modifier.fillMaxWidth()) { AiSort.stop() }
                    } else {
                        val n = remember(items, AiSort.lastResult) { AiSort.notAsked(items) }
                        if (AiSort.lastResult.isNotEmpty()) Words(AiSort.lastResult, 15)
                        if (n > 0) Button("Fix the $n", icon = KueSettings.Icons.FIX, modifier = Modifier.fillMaxWidth()) { AiSort.queue(ctx, items) }
                    }
                    }
                    Spacer(Modifier.height(12.dp))
                    val notAskedNow = remember(items, AiSort.lastResult) { AiSort.notAsked(items) }
                    val asking = AiSort.running || notAskedNow > 0
                    with(ReviewUi) { AiAnswersBody(items, showEmpty = !asking, onSaved = onClose) }
                }
            }
        } }
    }

    /**
     * The reviewed tick on a song KueSounds or the AI changed, not Kevin by hand (Kevin, 28 November 2026: "enable a
     * reviewed tick ... on each non manual edit"). Nothing shows for a song he put right himself.
     */
    @Composable
    internal fun ReviewTick(t: Track) {
        val d = Scanner.data
        if (!Scanner.changedForMe(t, d)) return
        val on = t.id in d.reviewed
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .clickable(onClickLabel = if (on) "Untick reviewed" else "Tick as reviewed") { Scanner.markReviewed(t.id, !on) }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Words(if (on) "Reviewed" else "Not reviewed yet", 16, if (on) K.Accent else K.Ink, bold = true)
                Words(if (t.id in d.aiWritten) "Put right by the AI." else "Put right by KueSounds.", 13, K.Soft)
            }
            KueSettings.Icon(if (on) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX, 28.dp, if (on) K.Accent else K.Soft, 2f)
        }
    }

    @Composable
    internal fun EditField(value: String, secret: Boolean = false, onChange: (String) -> Unit) {
        Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = secret,
                // A password shows as dots.
                visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                textStyle = TextStyle(color = K.Ink, fontSize = 16.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent), modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    @Composable
    private fun FolderList(folder: String?, data: LibraryData, go: (Screen) -> Unit) {
        val subs = remember(data, folder) { Library.foldersIn(folder, data.folders, data.tracks) }
        val songs = remember(data, folder) { Library.songsIn(folder, data.folders, data.tracks) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
            items(subs, key = { "f:" + it.id }) { f -> Row2(f.name, "", Glyph.FOLDER) { go(Screen.FolderPage(f.id, f.name)) } }
            itemsIndexed(songs, key = { _, t -> t.id }) { i, t ->
                Row2(t.title, t.artist, Glyph.NOTE, highlight = t.id == Playing.currentId) { Playing.play(songs, i); go(Screen.NowPlaying) }
            }
        }
    }

    /** One thing found outside the music: its part of the list, its name, the line under it, and where it goes. */
    private class Found(val part: String, val top: String, val below: String, val glyph: Glyph, val key: String, val open: () -> Unit)

    /** Playlists, genres, podcasts and episodes, books, sounds and radio whose names have every word searched for. */
    private fun searchElsewhere(query: String, genres: List<String>, go: (Screen) -> Unit): List<Found> {
        val out = ArrayList<Found>()
        Playlists.all().filter { Library.matches(query, it.name) }.take(20)
            .forEach { pl -> out += Found("Playlists", pl.name, count(pl.ids.size, "song"), Glyph.NOTE, "p:" + pl.id) { go(Screen.PlaylistPage(pl.id)) } }
        genres.filter { Library.matches(query, it) }.take(10)
            .forEach { g -> out += Found("Genres", g, "Genre", Glyph.DISC, "g:$g") { go(Screen.GenrePage(g)) } }
        Podcasts.shows.filter { Library.matches(query, it.title, it.author) }.take(20)
            .forEach { sh -> out += Found("Podcasts", sh.title, sh.author, Glyph.PERSON, "w:" + sh.feed) { go(Screen.ShowPage(sh.feed)) } }
        val shows = Podcasts.shows.associateBy { it.feed }
        Podcasts.episodes.values.asSequence().flatten().filter { Library.matches(query, it.title) }.take(30).toList()
            .forEach { e -> out += Found("Podcast episodes", e.title, shows[e.feed]?.title.orEmpty(), Glyph.PLAY, "e:" + e.id) { go(Screen.EpisodePage(e.id)) } }
        // Said in an episode (the spec's transcript search, 8 December 2026): plays from the moment it's said.
        Podcasts.searchHeard(query).forEach { (e, line) ->
            out += Found("Said in podcast episodes", e.title, Library.clock(line.startMs) + " · \u201C" + line.text.take(80) + "\u201D", Glyph.PLAY, "x:" + e.id) {
                Playing.playEpisodes(listOf(e), 0)
                Playing.seekTo(line.startMs)
                go(Screen.NowPlaying)
            }
        }
        Books.books.filter { Library.matches(query, it.title, it.author) || Library.matches(query, it.narrator.orEmpty(), it.series.orEmpty()) }.take(20)
            .forEach { b -> out += Found("Books", b.title, b.author, Glyph.FOLDER, "b:" + b.id) { go(Screen.BookPage(b.id)) } }
        Relax.sounds.filter { Library.matches(query, it.name, it.note) }
            .forEach { so -> out += Found("Sounds", so.name, so.note.ifBlank { "Sound to relax or sleep to" }, Glyph.NOTE, "r:" + so.key) { go(Screen.Relax("relax")) } }
        Relax.stations.filter { Library.matches(query, it.first, it.second) }
            .forEach { st -> out += Found("Radio", st.first, st.second, Glyph.PLAY, "t:" + st.first) { go(Screen.Relax("relax")) } }
        return out
    }

    @Composable
    private fun SearchResults(r: Library.Results, more: List<Found>, go: (Screen) -> Unit) {
        if (r.artists.isEmpty() && r.albums.isEmpty() && r.songs.isEmpty() && more.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(28.dp)) { Words("Nothing matches that.", 17, K.Soft) }
            return
        }
        // Holding works here too: the same menus as in the lists.
        var heldArtist by remember { mutableStateOf<Artist?>(null) }
        var heldAlbum by remember { mutableStateOf<Album?>(null) }
        var heldSong by remember { mutableStateOf<Track?>(null) }
        heldArtist?.let { a -> ArtistBox(a) { heldArtist = null } }
        heldAlbum?.let { al -> AlbumBox(al, go) { heldAlbum = null } }
        heldSong?.let { t -> SongBox(t, go) { heldSong = null } }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
            if (r.artists.isNotEmpty()) item { Heading("Artists") }
            items(r.artists, key = { "a:" + it.name }) { a -> Row2(a.name, count(a.albums.size, "album"), Glyph.PERSON, onHold = { heldArtist = a },
                picture = { Scanner.artistPicture(a.name) ?: a.albums.firstNotNullOfOrNull { Scanner.artFor(it) } }, round = true) { go(Screen.ArtistPage(a.name)) } }
            if (r.albums.isNotEmpty()) item { Heading("Albums") }
            items(r.albums, key = { "l:" + it.key }) { al -> Row2(al.title, al.artist, Glyph.DISC, onHold = { heldAlbum = al }, picture = { Scanner.artFor(al) }) { go(Screen.AlbumPage(al.key)) } }
            if (r.songs.isNotEmpty()) item { Heading("Songs") }
            itemsIndexed(r.songs, key = { _, t -> "s:" + t.id }) { i, t ->
                Row2(t.title, t.artist + " · " + t.album, Glyph.NOTE, highlight = t.id == Playing.currentId, onHold = { heldSong = t },
                    picture = { Scanner.singleArtFor(t) ?: Scanner.artForTrack(t) }) { Playing.play(r.songs, i); go(Screen.NowPlaying) }
            }
            for ((part, found) in more.groupBy { it.part }) {
                item(key = "h:$part") { Heading(part) }
                items(found, key = { it.key }) { f -> Row2(f.top, f.below, f.glyph) { f.open() } }
            }
        }
    }

    @Composable
    private fun Heading(text: String) {
        Words(text, 19, bold = true, modifier = Modifier.padding(start = 12.dp, top = 14.dp, bottom = 6.dp))
    }

    // ---------------------------------------------------------------------------------------------
    // Album, artist and folder pages

    @Composable
    private fun AlbumPage(al: Album, back: () -> Unit, go: (Screen) -> Unit) {
        // Hold a song: add it to a playlist, or put its name right.
        var held by remember { mutableStateOf<Track?>(null) }
        // An album of one song: no Play row and no menu of its own, as both only said again what the song's row and the
        // song's menu do (Kevin, 16 December 2026, the row circled with an arrow to the song: "Repetition and confusing").
        val one = al.tracks.size == 1
        var fixing by remember { mutableStateOf(false) }
        held?.let { t -> SongBox(t, go, onAlbum = al.key, onFix = if (one && Fixer.canFix(al)) ({ held = null; fixing = true }) else null) { held = null } }
        // Header shrinks as you scroll (motion library no. 55, Kevin 2 December 2026): the big cover eases smaller and
        // fades as it goes up, and a slim bar with the album's name settles in at the top.
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        val still = Motion.still()
        val scrolled by remember { androidx.compose.runtime.derivedStateOf { if (listState.firstVisibleItemIndex > 0) 10_000 else listState.firstVisibleItemScrollOffset } }
        val density = androidx.compose.ui.platform.LocalDensity.current
        val scope = rememberCoroutineScope()
        // The actions arrive one after another as the page opens (the motion library's no. 13).
        val since = remember(al.key) { System.currentTimeMillis() }
        // What the ⋮ menu opened.
        var info by remember { mutableStateOf(false) }
        var picking by remember { mutableStateOf(false) }
        var adding by remember { mutableStateOf(false) }
        var editingAlbum by remember { mutableStateOf(false) }
        var matchingAlbum by remember { mutableStateOf(false) }
        if (info) AlbumInfo(al) { info = false }
        if (picking) CoverPicker(al) { picking = false }
        if (adding) ListUi.AddBox("the album", al.tracks.map { it.id }) { adding = false }
        if (editingAlbum) FixByHandUi.Page(al.tracks, if (al.tracks.size == 1) null else al.title, "") { editingAlbum = false }
        if (matchingAlbum) MatchBox(al.tracks) { matchingAlbum = false }
        // No Back or close: a handle, and pull down to close (Kevin, 5 December 2026, marked screenshots).
        PullPage(back) { handle, listBox ->
        Box(Modifier.fillMaxSize().then(listBox)) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 20.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    handle()
                    val k = if (still) 0f else (scrolled / with(density) { 260.dp.toPx() }).coerceIn(0f, 1f)
                    // Tap the cover to turn it over for the album's details (the motion library's flip card, 2 December 2026).
                    Motion.FlipCard(
                        Modifier.size(220.dp).graphicsLayer { scaleX = 1f - 0.25f * k; scaleY = 1f - 0.25f * k; alpha = 1f - 0.6f * k; translationY = 40f * k },
                        front = { Cover(Scanner.artFor(al), Modifier.fillMaxSize(), corner = 18.dp, glyphSize = 72.dp) },
                        back = {
                            val kinds = remember(al) { al.tracks.map { Library.shownGenre(it, Scanner.data) }.filter { it.isNotBlank() }.distinct() }
                            Column(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(K.Raised).border(1.dp, K.Accent, RoundedCornerShape(18.dp)).padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                // Every line centred, however many rows it takes (Kevin, 16 December 2026: "Centre text").
                                Words(al.title, 16, bold = true, lines = 3, centre = true, name = true)
                                Words(al.artist, 14, K.Soft, lines = 2, centre = true)
                                if (al.year > 0) Words(al.year.toString(), 14, centre = true)
                                Words(count(al.tracks.size, "song") + " · " + BookUi.lengthWords(al.tracks.sumOf { it.durationMs }).ifEmpty { "length not known" }, 13, K.Soft, centre = true)
                                if (kinds.isNotEmpty()) Words(kinds.joinToString(" · "), 13, K.Accent, lines = 2, centre = true)
                                Words("Tap to turn back", 11, K.Soft, centre = true)
                            }
                        },
                    )
                    Spacer(Modifier.height(14.dp))
                    Words(al.title, 22, bold = true, lines = 2, centre = true, name = true)
                    val bits = listOfNotNull(al.artist, al.year.takeIf { it > 0 }?.toString(), count(al.tracks.size, "song"))
                    Words(bits.joinToString(" · "), 15, K.Soft, lines = 2, centre = true, modifier = Modifier.clickable { go(Screen.ArtistPage(al.artist)) })
                    Spacer(Modifier.height(16.dp))
                    // One main button, Shuffle as an icon, the rest in ⋮ over the page (Kevin, 5 December 2026: "big text
                    // buttons should be icons", "drop down menus that you can see over the existing page").
                    val ctx = LocalContext.current
                    val allSaved = al.tracks.all { it.id in Offline.saved }
                    val saving = !allSaved && (Offline.isWaiting(al) || Offline.status.contains(al.tracks.firstOrNull { it.id !in Offline.saved }?.title ?: "\u0000"))
                    if (!one) ActionRow(
                        since, onPlay = { Playing.play(al.tracks, 0); go(Screen.NowPlaying) }, onShuffle = { Playing.play(al.tracks, 0, shuffled = true); go(Screen.NowPlaying) },
                        title = al.title, about = "The whole album · " + count(al.tracks.size, "song"), cover = Scanner.artFor(al),
                    ) {
                        Line("Album info", KueSettings.Icons.INFO) { info = true }
                        Line("Choose the cover", KueSettings.Icons.DISC) { picking = true }
                        Line("Add to a playlist", KueSettings.Icons.PLAYLIST) { adding = true }
                        Line("Edit the files", KueSettings.Icons.EDIT) { editingAlbum = true }
                        // Only this album's songs are listened to (Kevin, 2 December 2026: "every song" read as the whole library).
                        Line("Match these songs by sound", KueSettings.Icons.EQUALISER) { matchingAlbum = true }
                        when {
                            allSaved -> Line("Take off this phone", KueSettings.Icons.BIN, below = "Saved on this phone") { Offline.remove(al.tracks) }
                            saving -> Line("Saving to phone", KueSettings.Icons.PHONE, below = al.tracks.count { it.id in Offline.saved }.toString() + " of " + al.tracks.size, lit = true, keepOpen = true) {}
                            else -> Line("Save to phone", KueSettings.Icons.PHONE) { Offline.save(ctx, al.tracks) }
                        }
                        if (Fixer.canFix(al)) Line("Fix the files", KueSettings.Icons.TICK) { fixing = true }
                    }
                    if (saving) {
                        Spacer(Modifier.height(10.dp))
                        Words("Saving to phone · " + al.tracks.count { it.id in Offline.saved } + " of " + al.tracks.size, 14, K.Accent, centre = true)
                    }
                    val fixRunning = Fixer.running && (Fixer.isWaiting(al) || Fixer.status.contains(al.title))
                    if (fixing || fixRunning) {
                        Spacer(Modifier.height(12.dp))
                        FixFiles(listOf(al), startSure = true) { fixing = false }
                    }
                }
            }
            itemsIndexed(al.tracks, key = { _, t -> t.id }) { i, t ->
                Box(Modifier.padding(horizontal = 12.dp)) {
                    val len = if (t.durationMs > 0) Library.clock(t.durationMs) else ""
                    // The song's own artist shows only when it isn't the album's (a guest, or a compilation).
                    val onPhone = if (t.id in Offline.saved) "On phone" else ""
                    val sub = listOf(t.artist.takeIf { it != al.artist }.orEmpty(), len, onPhone).filter { it.isNotEmpty() }.joinToString(" · ")
                    // The only song on it: a Play sign in place of "1", and "Play" when its name is the album's, already above.
                    val name = if (one && t.title.trim().equals(al.title.trim(), ignoreCase = true)) "Play" else t.title
                    Row2(name, sub, null, highlight = t.id == Playing.currentId, lead = if (t.trackNo > 0) t.trackNo.toString() else (i + 1).toString(), onHold = { held = t }, play = one) {
                        Playing.play(al.tracks, i)
                        go(Screen.NowPlaying)
                    }
                }
            }
        }
        // The slim bar: a small cover and the album's name, fading in once the big header has mostly gone. No Back (Kevin,
        // 5 December 2026); a tap on it goes back to the top, where the handle is.
        val bar = if (still) (if (scrolled > with(density) { 380.dp.toPx() }) 1f else 0f) else ((scrolled - with(density) { 300.dp.toPx() }) / with(density) { 120.dp.toPx() }).coerceIn(0f, 1f)
        if (bar > 0f) Row(
            // Solid from the start, sliding down from the top (Kevin, 2 December 2026: half see-through over the buttons).
            Modifier.fillMaxWidth().graphicsLayer { translationY = -size.height * (1f - bar) }.background(K.Page)
                .drawBehind { drawLine(K.Edge, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height), 1.dp.toPx()) }
                .clickable(onClickLabel = "Back to the top") { scope.launch { listState.animateScrollToItem(0) } }
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(Scanner.artFor(al), Modifier.size(40.dp), corner = 8.dp, glyphSize = 20.dp)
            Spacer(Modifier.width(12.dp))
            Words(al.title, 16, bold = true, lines = 2, modifier = Modifier.weight(1f))
        }
        }
        }
    }

    /**
     * Pick a cover by hand (Kevin, 26 November 2026: for any album not recognised): covers found online by the album's
     * name and artist (changeable), or a picture from the phone. The one tapped is kept and shown at once.
     */
    @Composable
    private fun CoverPicker(al: Album, onClose: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var words by remember { mutableStateOf(listOf(al.artist.takeIf { it != Library.UNKNOWN_ARTIST }.orEmpty(), al.title).filter { it.isNotBlank() }.joinToString(" ")) }
        var found by remember { mutableStateOf<List<Smart.CoverChoice>?>(null) }
        var saying by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var link by remember { mutableStateOf<String?>(null) }
        val search = {
            found = null
            // The same cover from two shops shows once (Kevin, 27 November 2026: three of the same picture).
            scope.launch { found = withContext(Dispatchers.IO) { Smart.findCovers(words) }.distinctBy { Library.sortName(it.artist) + "|" + Library.sortName(it.title) } }
            Unit
        }
        LaunchedEffect(Unit) { search() }
        val keep = { bytes: ByteArray? ->
            val jpeg = bytes?.let { FixByHandUi.asJpeg(it) }
            if (jpeg != null && Scanner.setCover(al, jpeg)) {
                // Into the files straight away, the picture only, everything else in them as it is (Kevin, 27 November
                // 2026: the picture must be saved in the file). Carries on after this closes.
                val app = context.applicationContext
                val songs = al.tracks.filter { Tagger.canFix(Library.realName(it)) }
                val write = {
                    android.widget.Toast.makeText(app, "Cover changed. Writing it into " + count(songs.size, "file") + "…", android.widget.Toast.LENGTH_SHORT).show()
                    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                        val said = Fixer.saveByHand(app, songs, emptyMap(), emptySet(), jpeg)
                        withContext(Dispatchers.Main) { android.widget.Toast.makeText(app, if (said.startsWith("Saved into")) "Cover written into " + count(songs.size, "file") + "." else said, android.widget.Toast.LENGTH_LONG).show() }
                    }
                    Unit
                }
                if (songs.isEmpty()) Unit else if (Google.canEdit) write() else Fixer.askPermission { write() }
                onClose()
            }
            else saying = "That picture couldn't be used. Try another."
        }
        val fetch = { address: String ->
            busy = true
            scope.launch { val b = withContext(Dispatchers.IO) { Covers.pictureFromLink(address) }; busy = false; keep(b) }
            Unit
        }
        // A picture or a page shared from the browser comes straight here while this is open.
        androidx.compose.runtime.DisposableEffect(Unit) { FixByHandUi.opened(); onDispose { FixByHandUi.closed() } }
        LaunchedEffect(FixByHandUi.sharedPicture) {
            val uri = FixByHandUi.sharedPicture ?: return@LaunchedEffect
            FixByHandUi.sharedPicture = null
            keep(withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() })
        }
        LaunchedEffect(FixByHandUi.sharedLink) {
            val l = FixByHandUi.sharedLink ?: return@LaunchedEffect
            FixByHandUi.sharedLink = null
            fetch(l)
        }
        // Any picture file: Downloads, Files and Photos (Kevin, 27 November 2026: "use file").
        val fromFile = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch { keep(withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() }) }
        }
        Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KueSettings.PanelHeader("Choose the cover", look, onClose = onClose)
                Words(al.title + " · " + al.artist, 14, K.Soft, lines = 2, modifier = Modifier.fillMaxWidth(), centre = true)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { EditField(words) { words = it } }
                    Button("Search", modifier = Modifier.height(52.dp), onClick = search)
                }
                // A picture's address, or a page with it (Kevin, 27 November 2026: "can't add an image URL"). What was
                // copied is put in to start with.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button("Picture link", main = false, icon = KueSettings.Icons.OPEN, modifier = Modifier.weight(1f)) {
                        val clip = (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)
                            ?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        link = if (clip.contains("http")) clip.trim() else ""
                    }
                    Button("Picture file", main = false, icon = KueSettings.Icons.PHONE, modifier = Modifier.weight(1f)) { fromFile.launch(arrayOf("image/*")) }
                }
                link?.let { l ->
                    Words("Paste the link to the picture, or to a page with it:", 13, K.Soft)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { EditField(l) { link = it } }
                        Button("Use", modifier = Modifier.height(52.dp)) { val got = l; link = null; if (got.contains("http")) fetch(got) else saying = "That isn't a link." }
                    }
                }
                if (saying.isNotEmpty()) Words(saying, 14, K.Accent, lines = 2)
                if (busy) Working("Fetching the picture…")
                val list = found
                when {
                    list == null -> Working("Looking for covers…")
                    list.isEmpty() -> Words("No covers found for that. Change the words and search again, or use a link or a file.", 15, K.Soft, lines = 2)
                    else -> LazyVerticalGrid(GridCells.Adaptive(110.dp), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(list.distinctBy { it.big }, key = { it.big }) { c ->
                            Column(
                                Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                                    if (busy) return@clickable
                                    busy = true
                                    scope.launch { val b = withContext(Dispatchers.IO) { Smart.download(c.big) }; busy = false; keep(b) }
                                },
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Motion.Picture(c.small, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(K.Panel))
                                Words(c.title, 12, bold = true, lines = 2)
                                Words(c.artist, 11, K.Soft)
                            }
                        }
                    }
                }
                Words("Or in your browser: Share a picture or the page, then pick KueSounds. It comes straight here.", 12, K.Soft)
            }
        } }
    }

    /**
     * The same song held more than once (Kevin, 26 November 2026: a duplicate finder for the whole library): each set of
     * copies with where each is and its quality; Keep this one sends the others to the Drive's bin (kept 30 days).
     */
    @Composable
    private fun DuplicatesBox(go: (Screen) -> Unit, onClose: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val groups = remember(Scanner.data.tracks, Scanner.data.notSame) { Smart.duplicates(Scanner.data.tracks).filterNot { g -> Scanner.keptAsDifferent(g.map { it.id }) } }
        var held by remember { mutableStateOf<Track?>(null) }
        held?.let { t -> SongBox(t, go) { held = null } }
        var editing by remember { mutableStateOf<Track?>(null) }
        editing?.let { t -> FixByHandUi.Page(listOf(t), null, "", onClose = { editing = null }); return }
        var sure by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf("") }
        Dialog(onDismissRequest = { if (busy.isEmpty()) onClose() }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KueSettings.PanelHeader(if (groups.isEmpty()) "No duplicates" else count(groups.size, "song") + " held more than once", look) { if (busy.isEmpty()) onClose() }
                if (busy.isNotEmpty()) Working(busy)
                if (groups.isEmpty()) Words("Every song is in your music once.", 15, K.Soft, modifier = Modifier.fillMaxWidth(), centre = true)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(groups, key = { g -> g.joinToString { it.id } }) { g ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Words(g.first().title + " · " + g.first().artist, 16, bold = true, lines = 2, modifier = Modifier.fillMaxWidth(), centre = true)
                            for (t in g) {
                                val folder = Scanner.data.folders.firstOrNull { it.id == t.folderId }?.name.orEmpty()
                                val kbps = if (t.size > 0 && t.durationMs > 0) ((t.size * 8 / (t.durationMs / 1000.0)) / 1000).toInt().toString() + " kbps" else ""
                                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).nowMark(held == t).clickable { held = t }.padding(10.dp)) {
                                    // Hear each copy before choosing which to keep (Kevin, 27 November 2026: "preview sound").
                                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(K.Panel)) { ReviewUi.Hear(t) }
                                    Words(t.album.ifBlank { "No album" } + (if (folder.isNotEmpty()) " · folder " + folder else ""), 14, lines = 2)
                                    Words(listOf(Library.ending(Library.realName(t)).uppercase(), kbps, if (t.durationMs > 0) Library.clock(t.durationMs) else "", if (t.id in Offline.saved) "on phone" else "").filter { it.isNotEmpty() }.joinToString(" · "), 12, K.Soft)
                                    val key = g.joinToString { it.id } + "|" + t.id
                                    if (sure == key) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                        Button("Yes, delete " + (g.size - 1) + " other" + if (g.size > 2) "s" else "", modifier = Modifier.weight(1f)) {
                                            sure = null
                                            val others = g.filter { it.id != t.id }
                                            val go2 = {
                                                busy = "Sending " + others.size + " to the Drive's bin…"
                                                scope.launch {
                                                    val failed = withContext(Dispatchers.IO) {
                                                        others.count { o ->
                                                            runCatching {
                                                                Drive.trash(o.id, Google.editToken() ?: throw Drive.SignedOut())
                                                                Offline.remove(listOf(o))
                                                                Scanner.removeTracks(setOf(o.id))
                                                                Scanner.note("duplicate deleted (to the Drive's bin): " + o.fileName)
                                                            }.isFailure
                                                        }
                                                    }
                                                    busy = ""
                                                    android.widget.Toast.makeText(context, if (failed == 0) "Done. The others are in your Drive's bin for 30 days." else "$failed couldn't be deleted.", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                                Unit
                                            }
                                            if (Google.canEdit) go2() else Fixer.askPermission { go2() }
                                        }
                                        Button("Cancel", main = false, modifier = Modifier.weight(1f)) { sure = null }
                                    } else Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                        Words("Keep this one", 13, K.Accent, bold = true, modifier = Modifier.clickable { sure = key })
                                        // Its Edit page, to put its details right (Kevin, 6 December 2026, marked on a copy: "edit").
                                        Words("Edit", 13, K.Accent, bold = true, modifier = Modifier.clickable { editing = t })
                                    }
                                }
                            }
                            // Under the copies, once they've been heard (Kevin, 7 December 2026, arrow from the top to the
                            // bottom). Not the same song after all (a live take, a remix): all kept, and the set leaves this list for
                            // good (Kevin, 6 December 2026: "keep both as different").
                            Button(if (g.size == 2) "Keep both, they're different" else "Keep all " + g.size + ", they're different", main = false, icon = KueSettings.Icons.TICK,
                                modifier = Modifier.fillMaxWidth()) { Scanner.keepAsDifferent(g.map { it.id }) }
                        }
                    }
                }
            }
        } }
    }

    /**
     * Everything about an album (Kevin, 25 November 2026): its cover, name and artist, when it first came out and when
     * this release did, its label and catalogue number, country, barcode, kinds of music, songs and length.
     */
    @Composable
    private fun AlbumInfo(al: Album, onClose: () -> Unit) {
        val context = LocalContext.current
        val facts by androidx.compose.runtime.produceState(Scanner.data.facts[al.key], al.key) {
            if (value?.detailed != true) value = withContext(Dispatchers.IO) { runCatching { Scanner.detailsFor(al) }.getOrNull() } ?: value
        }
        val release = Scanner.data.releases[al.key]?.split('|')?.firstOrNull()?.takeIf { it.isNotEmpty() }
        Dialog(onDismissRequest = onClose) { Ui.Grab {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Page).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Cover(Scanner.artFor(al), Modifier.fillMaxWidth().aspectRatio(1f), corner = 16.dp, glyphSize = 72.dp)
                Words(al.title, 22, bold = true, lines = 3)
                Words(al.artist, 17, K.Accent, lines = 2)
                val f = facts
                val kinds = al.tracks.map { Library.shownGenre(it, Scanner.data) }.filter { it.isNotBlank() }.distinct()
                    .ifEmpty { f?.genres.orEmpty().map { Library.family(it) }.distinct() }
                val rows = buildList {
                    if (kinds.isNotEmpty()) add("Genre" to kinds.joinToString(", "))
                    f?.firstOut?.takeIf { it.isNotBlank() }?.let { add("First out" to Library.date(it)) }
                    if (f?.firstOut.isNullOrBlank() && al.year > 0) add("Year" to al.year.toString())
                    f?.released?.takeIf { it.isNotBlank() && it != f.firstOut }?.let { add("This release" to Library.date(it)) }
                    f?.type?.takeIf { it.isNotBlank() }?.let { add("Type" to it) }
                    f?.label?.takeIf { it.isNotBlank() }?.let { add("Record label" to it) }
                    f?.catalogueNo?.takeIf { it.isNotBlank() }?.let { add("Catalogue number" to it) }
                    f?.country?.takeIf { it.isNotBlank() }?.let { add("Released in" to (java.util.Locale("", it).displayCountry.ifBlank { it })) }
                    f?.barcode?.takeIf { it.isNotBlank() }?.let { add("Barcode" to it) }
                    add("Songs" to al.tracks.size.toString())
                    val ms = al.tracks.sumOf { it.durationMs }
                    if (ms > 0) add("Length" to Library.clock(ms))
                    add("On this phone" to if (al.tracks.all { it.id in Offline.saved }) "Yes" else if (al.tracks.any { it.id in Offline.saved }) "Some songs" else "No")
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, value) in rows) Row {
                        Words(label, 14, K.Soft, modifier = Modifier.width(130.dp))
                        Words(value, 14, lines = 3, modifier = Modifier.weight(1f))
                    }
                }
                if (f == null && release != null) Working("Asking the catalogue…")
                Words(if (release != null) "Matched in the MusicBrainz music catalogue." else "Not matched in the music catalogue.", 14, K.Soft, lines = 2)
                if (release != null) Button("Its record in the catalogue", main = false, icon = KueSettings.Icons.OPEN, modifier = Modifier.fillMaxWidth()) {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://musicbrainz.org/release/$release")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                Button("Close", main = false, icon = KueSettings.Icons.CROSS, modifier = Modifier.fillMaxWidth(), onClick = onClose)
            }
        } }
    }

    /** "Save to phone": keeps the album's songs on the phone to play with no internet. */
    @Composable
    private fun SaveToPhone(al: Album) {
        val context = LocalContext.current
        val saved = Offline.saved
        val all = al.tracks.all { it.id in saved }
        when {
            all -> Row(verticalAlignment = Alignment.CenterVertically) {
                Words("Saved on this phone.", 14, K.Soft, modifier = Modifier.weight(1f))
                Button("Remove", main = false, modifier = Modifier.height(44.dp)) { Offline.remove(al.tracks) }
            }
            Offline.isWaiting(al) || Offline.status.contains(al.tracks.firstOrNull { it.id !in saved }?.title ?: "\u0000") ->
                Words(
                    "Saving to phone · " + al.tracks.count { it.id in saved } + " of " + al.tracks.size,
                    14, K.Accent, centre = true,
                )
            else -> Button("Save to phone", main = false, glyph = Glyph.SAVE, modifier = Modifier.fillMaxWidth()) {
                Offline.save(context, al.tracks)
            }
        }
    }

    /**
     * "Fix the files" for one album or many: asks once to be sure, then puts the right cover and album
     * details into the files in the Drive.
     */
    @Composable
    private fun FixFiles(albums: List<Album>, label: String = "Fix the files", main: Boolean = false, startSure: Boolean = false, onDone: () -> Unit = {}) {
        val context = LocalContext.current
        // Started from a ⋮ menu, it opens at "are you sure" (5 December 2026).
        var sure by remember { mutableStateOf(startSure) }
        val todo = albums.filter { Fixer.hasWork(it) }
        val songs = todo.sumOf { al -> Fixer.toDo(al).size }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                // Nothing matched yet: nothing has been fixed either, so it mustn't say so.
                albums.isEmpty() -> Words(if (Scanner.running) "Nothing to fix until the albums are looked up." else "No albums matched yet.", 14, K.Soft, lines = 2)
                todo.isEmpty() -> Words("Fixed.", 14, K.Soft, centre = albums.size == 1)
                Fixer.running && (todo.any { Fixer.isWaiting(it) } || Fixer.status.contains(todo.first().title)) -> Working(if (Fixer.status.contains(todo.first().title)) Fixer.status.removePrefix("Fixing files · ") else "Waiting its turn")
                // Settings shows it as the yellow button (Kevin, 24 Nov 2026: the blue one on a panel looked like text).
                !sure -> Button(label, main = main, modifier = Modifier.fillMaxWidth()) { sure = true }
                else -> {
                    Words(count(songs, "song") + ": the right name, artist, album and cover written into each file in your Drive. Google keeps the old version for 30 days.", 14, K.Soft, lines = 4)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button("Fix them", modifier = Modifier.weight(1f)) {
                            sure = false
                            Fixer.fix(context, todo)
                            onDone()
                        }
                        Button("Cancel", main = false, modifier = Modifier.weight(1f)) { sure = false; onDone() }
                    }
                }
            }
            if (Fixer.permissionProblem.isNotEmpty()) Words(Fixer.permissionProblem, 14, K.Accent, lines = 6)
        }
    }

    /** A spinner and what is being done: shown whenever KueSounds is working on something (Kevin, 25 November 2026). */
    @Composable
    private fun Working(text: String) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(22.dp))
            Words(text, 14, K.Accent, lines = 4, modifier = Modifier.weight(1f))
        }
    }

    /**
     * Step 4, writing to the files (Kevin, 26 November 2026): how many songs are ready, one button, and the bar while it
     * works (shown by the step itself). Then the file names to match their songs.
     */
    @Composable
    private fun FixPanel(view: Scanner.LibraryView) {
        val data = Scanner.data
        val ctx = LocalContext.current
        if (Fixer.running) return
        val waiting = remember(data, view) { view.matched.filter { Fixer.hasWork(it, data) }.flatMap { Fixer.toDo(it, data) } }
        val toWrite = waiting.size
        val names = remember(data) { Fixer.namesToTidy(data).size }
        // Only what there is to do; "done" and the count are on the step itself (Kevin, 27 November 2026: out of line).
        when {
            toWrite > 0 -> {
                // Just a notice here; the songs are at the top of this step's list, to look at first (Kevin, 6 December
                // 2026: "put songs to fix at top, just notify on previous screen").
                Words(count(toWrite, "song") + " ready to write · at the top of the list", 13, K.Soft)
                FixFiles(view.matched, if (toWrite == 1) "Write it to the file" else "Write " + count(toWrite, "song") + " to the files", main = true)
            }
            names > 0 -> {
                Words(if (names == 1) "1 file name doesn't match its song." else String.format("%,d", names) + " file names don't match their songs.", 14)
                Button("Name the files after their songs", icon = KueSettings.Icons.EDIT, modifier = Modifier.fillMaxWidth()) { Fixer.tidyNames(ctx) }
            }
        }
        if (Fixer.permissionProblem.isNotEmpty()) Words(Fixer.permissionProblem, 14, K.Accent)
        // The kind of music into the files that don't hold it (Kevin, 27 November 2026).
    }

    /** Step 4's list: the songs ready to write first, each opening its Edit page, then every song written. */
    @Composable
    private fun WriteList(view: Scanner.LibraryView, onClose: () -> Unit) {
        val data = Scanner.data
        val waiting = remember(data, view) { view.matched.filter { Fixer.hasWork(it, data) }.flatMap { Fixer.toDo(it, data) } }
        val done = remember(data) { data.tracks.filter { (it.fixed && it.fixedFully) || it.settled }.sortedBy { it.title.lowercase() } }
        ReviewUi.SongList("Fixed", done.filter { d -> waiting.none { it.id == d.id } }, "Nothing written yet.", pinned = waiting, onClose = onClose)
    }

    /** The genre check for all the music, in Library tools (Kevin, 27 November 2026). */
    @Composable
    private fun GenreTool() {
        val data = Scanner.data
        val ctx = LocalContext.current
        // The genre check for all the music (Kevin, 27 November 2026): known genres written in, unknown ones looked for
        // online (Apple, then Discogs) and written in when found.
        val known = remember(data) { Scanner.kindsToWrite(data) }
        val unknown = remember(data) { Scanner.kindsUnknown(data) }
        when {
            Kinds.status.isNotEmpty() -> Words(Kinds.status, 14, K.Accent)
            // Shown during a look too (Kevin, 2 December 2026: the line was hidden while the look ran); the button waits.
            (known.size + unknown.size) > 0 ->
                FixRow(KueSettings.Icons.EDIT, "Write the genres", if (Scanner.running) "After the look through your music" else "Songs without one in the file · on Wi-Fi",
                    String.format("%,d", known.size + unknown.size)) { if (!Scanner.running) Kinds.queue(ctx, known + unknown) }
        }
        if (Kinds.lastResult.isNotEmpty() && Kinds.status.isEmpty()) Words(Kinds.lastResult, 14, K.Soft)
        // Genres set by hand are never changed by themselves: flagged here with a suggestion each (Kevin, 2 December 2026).
        val review = remember(data) { Scanner.kindsToReview(data) }
        var reviewing by remember { mutableStateOf<Track?>(null) }
        reviewing?.let { cur ->
            val others = review.filter { it.id != cur.id }
            val why = "Genre set by hand: " + cur.genre.trim() + ". Suggested: " + Library.suggestedGenre(cur, data).ifBlank { "none found" } + ". Tap the yellow suggestion under Genre, then Save."
            androidx.compose.runtime.key(cur.id) {
                FixByHandUi.Page(listOf(cur), null, why, others.size, onNext = others.firstOrNull()?.let { n -> { reviewing = n } }) { reviewing = null }
            }
        }
        // A list to pick from and accept together (Kevin, 6 December 2026: "genre suggestions need a bulk select ... all
        // accepted in one go"); a song tapped opens on its own as before.
        var listing by remember { mutableStateOf(false) }
        if (listing) GenreList(review, onOpen = { reviewing = it }) { listing = false }
        if (review.isNotEmpty()) FixRow(KueSettings.Icons.EDIT, "Genre suggestions", "Set by hand, outside the short list", String.format("%,d", review.size)) { listing = true }
    }

    /** Genre suggestions: each song with its genre now and the one suggested; pick some or all and accept them together. */
    @Composable
    private fun GenreList(songs: List<Track>, onOpen: (Track) -> Unit, onClose: () -> Unit) {
        val ctx = LocalContext.current
        val data = Scanner.data
        val suggested = remember(data, songs) { songs.associate { it.id to Library.suggestedGenre(it, data) } }
        val shown = songs.filter { suggested[it.id].orEmpty().isNotBlank() }
        val picked = remember { androidx.compose.runtime.mutableStateListOf<String>() }
        Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(start = 18.dp, end = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KueSettings.PanelHeader("Genre suggestions", look, onClose = onClose)
                Words(Motion.rolling(count(shown.size, "song")) + " set by hand with a genre outside the short list. Tick to accept the suggestion.", 14, K.Soft, modifier = Modifier.fillMaxWidth(), centre = true)
                if (shown.isEmpty()) DonePop("All done", "No genre suggestions left.", onClose)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(shown, key = { it.id }) { t ->
                        val on = t.id in picked
                        Row(
                            Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable(onClickLabel = "Open it") { onOpen(t) }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = if (on) "Unpick" else "Pick") { if (on) picked.remove(t.id) else picked.add(t.id) }, contentAlignment = Alignment.Center) {
                                KueSettings.Icon(if (on) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX, 24.dp, if (on) K.Accent else K.Soft, 2f)
                            }
                            Column(Modifier.weight(1f)) {
                                Words(t.title + " · " + t.artist, 15, bold = true, lines = 2)
                                Words(t.genre.trim() + "  →  " + suggested[t.id].orEmpty(), 13, K.Accent)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (picked.isEmpty()) Button("Pick all", main = false, icon = KueSettings.Icons.BOX_TICK, modifier = Modifier.weight(1f)) { picked.addAll(shown.map { it.id }) }
                    else {
                        Button("Accept " + String.format("%,d", picked.size), icon = KueSettings.Icons.TICK, modifier = Modifier.weight(1.4f)) {
                            // Each song takes its suggestion, then the genre goes into the files (on Wi-Fi, as the genre check).
                            val ids = picked.toSet()
                            Scanner.changeTracks(ids) { tr -> suggested[tr.id]?.takeIf { it.isNotBlank() }?.let { tr.copy(genre = it) } ?: tr }
                            Scanner.note("genre suggestions accepted: " + ids.size)
                            Kinds.queue(ctx, Scanner.data.tracks.filter { it.id in ids })
                            picked.clear()
                        }
                        Button("Clear", main = false, modifier = Modifier.weight(1f)) { picked.clear() }
                    }
                }
            }
        } }
    }

    /**
     * The final list (Kevin, 26 November 2026: "final list of fixed and not fixed; not fixed should be minimal"). Each
     * song not fixed says why in plain words, and opens all its actions (edit its name, match by sound, delete).
     */
    @Composable
    private fun FinalList(view: Scanner.LibraryView, go: (Screen) -> Unit) {
        val data = Scanner.data
        val left = remember(data, view, Scanner.running) { Scanner.left(view, data) }
        val noCover = left.albums
        val notFixed = left.songs
        // One list for everything not fixed, each opening the same page (Kevin, 27 November 2026: "the options for the 54
        // and 2 not fixed should be the same as all are not fixed still").
        var fixing by remember { mutableStateOf<Triple<List<Track>, String?, String>?>(null) }
        val items = notFixed.map { (t, why) -> Triple(listOf(t), null as String?, why) } + noCover.map { Triple(it.tracks, (if (it.tracks.size == 1) null else it.title) as String?, "No cover found anywhere.") }
        fixing?.let { cur ->
            val others = items.filter { it.first.first().id != cur.first.first().id }
            androidx.compose.runtime.key(cur.first.first().id) {
                FixByHandUi.Page(cur.first, cur.second, cur.third, others.size, onNext = others.firstOrNull()?.let { n -> { fixing = n } }) { fixing = null }
            }
        }
        val total = noCover.size + notFixed.size
        if (total == 0) return
        items.take(200).forEachIndexed { i, x ->
            val t = x.first.first()
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { fixing = x }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Words((i + 1).toString() + ".", 14, K.Soft, modifier = Modifier.width(36.dp))
                Column(Modifier.weight(1f)) {
                    Words(x.second ?: t.title, 15, bold = true)
                    Words(if (x.second == null) t.artist else (t.albumArtist.ifBlank { t.artist }) + " · " + count(x.first.size, "song"), 13, K.Soft)
                    Words(x.third, 13, K.Accent)
                }
                KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
            }
        }
        if (total > 200) Words("And " + String.format("%,d", total - 200) + " more.", 14, K.Soft)
    }

    @Composable
    private fun ArtistPage(a: Artist, back: () -> Unit, go: (Screen) -> Unit) {
        val all = remember(a) { a.albums.flatMap { it.tracks } }
        // Header shrinks as you scroll, as on an album's page (motion library, Kevin 2 December 2026).
        val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
        val still = Motion.still()
        val scrolled by remember { androidx.compose.runtime.derivedStateOf { if (gridState.firstVisibleItemIndex > 0) 10_000 else gridState.firstVisibleItemScrollOffset } }
        val density = androidx.compose.ui.platform.LocalDensity.current
        val photo = Scanner.artistPicture(a.name) ?: a.albums.firstNotNullOfOrNull { Scanner.artFor(it) }
        val scope = rememberCoroutineScope()
        val since = remember(a.name) { System.currentTimeMillis() }
        var adding by remember { mutableStateOf(false) }
        if (adding) ListUi.AddBox(a.name, all.map { it.id }) { adding = false }
        // No Back or close: a handle, and pull down to close (Kevin, 5 December 2026).
        PullPage(back) { handle, listBox ->
        Box(Modifier.fillMaxSize().then(listBox)) {
        AlbumGrid(a.albums, go, state = gridState) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                handle()
                // Their photo when one was found (Kevin, 25 November 2026), round, beside their name.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val k = if (still) 0f else (scrolled / with(density) { 160.dp.toPx() }).coerceIn(0f, 1f)
                    Cover(photo, Modifier.size(96.dp).graphicsLayer { scaleX = 1f - 0.25f * k; scaleY = 1f - 0.25f * k; alpha = 1f - 0.6f * k }, glyphSize = 40.dp, glyph = Glyph.PERSON, round = true)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Words(a.name, 24, bold = true, lines = 2)
                        Words(count(a.albums.size, "album") + " · " + count(a.songCount, "song"), 15, K.Soft)
                    }
                }
                // Play, Shuffle as an icon, the rest in ⋮ (Kevin, 5 December 2026).
                val ctx = LocalContext.current
                ActionRow(since, onPlay = { Playing.play(all, 0); go(Screen.NowPlaying) }, onShuffle = { Playing.play(all, 0, shuffled = true); go(Screen.NowPlaying) },
                    title = a.name, about = "Everything by them · " + count(a.songCount, "song"), cover = photo, round = true, playLabel = "Play all") {
                    Line("Add all to a playlist", KueSettings.Icons.PLAYLIST) { adding = true }
                    val kept = all.isNotEmpty() && all.all { it.id in Offline.saved }
                    if (kept) Line("Take off this phone", KueSettings.Icons.BIN, below = "All saved on this phone") { Offline.remove(all) }
                    else Line("Save all to phone", KueSettings.Icons.PHONE, below = all.count { it.id in Offline.saved }.toString() + " of " + all.size + " on this phone") { Offline.save(ctx, all) }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
        // The slim bar: their small photo and name, once the big header has mostly gone; a tap goes back to the top.
        val bar = if (still) (if (scrolled > with(density) { 240.dp.toPx() }) 1f else 0f) else ((scrolled - with(density) { 180.dp.toPx() }) / with(density) { 100.dp.toPx() }).coerceIn(0f, 1f)
        if (bar > 0f) Row(
            // Solid from the start, sliding down from the top (Kevin, 2 December 2026: half see-through over the buttons).
            Modifier.fillMaxWidth().graphicsLayer { translationY = -size.height * (1f - bar) }.background(K.Page)
                .drawBehind { drawLine(K.Edge, androidx.compose.ui.geometry.Offset(0f, size.height), androidx.compose.ui.geometry.Offset(size.width, size.height), 1.dp.toPx()) }
                .clickable(onClickLabel = "Back to the top") { scope.launch { gridState.animateScrollToItem(0) } }
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(photo, Modifier.size(40.dp), glyphSize = 20.dp, glyph = Glyph.PERSON, round = true)
            Spacer(Modifier.width(12.dp))
            Words(a.name, 16, bold = true, lines = 2, modifier = Modifier.weight(1f))
        }
        }
        }
    }

    @Composable
    private fun FolderPage(s: Screen.FolderPage, data: LibraryData, back: () -> Unit, go: (Screen) -> Unit) {
        // No Back or close: a handle, and pull down to close (Kevin, 5 December 2026).
        PullPage(back) { handle, listBox ->
            Column(Modifier.fillMaxSize()) {
                handle()
                Words(s.name, 20, bold = true, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp))
                Box(Modifier.weight(1f).then(listBox)) { FolderList(s.id, data, go) }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Playing

    @Composable
    private fun MiniPlayer(open: () -> Unit) {
        var miniFraction by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(Unit) {
            while (true) {
                miniFraction = if (Playing.durationMs > 0 && !Playing.isRadio) (Playing.positionMs().toFloat() / Playing.durationMs).coerceIn(0f, 1f) else 0f
                kotlinx.coroutines.delay(1000)
            }
        }
        // Swipe it left or right to stop and close it; swipe up to open the player (Kevin, 26 November 2026).
        val scope = rememberCoroutineScope()
        val slide = remember { androidx.compose.animation.core.Animatable(0f) }
        var rise by remember { mutableFloatStateOf(0f) }
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth()
                .graphicsLayer { translationX = slide.value; alpha = 1f - (kotlin.math.abs(slide.value) / (size.width * 1.2f)).coerceIn(0f, 0.8f) }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (kotlin.math.abs(slide.value) > size.width * 0.35f) {
                                scope.launch { slide.animateTo(if (slide.value > 0) size.width.toFloat() else -size.width.toFloat()); Playing.stopAll(); slide.snapTo(0f) }
                            } else scope.launch { slide.animateTo(0f) }
                        },
                        onDragCancel = { scope.launch { slide.animateTo(0f) } },
                    ) { change, dx -> change.consume(); scope.launch { slide.snapTo(slide.value + dx) } }
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(onDragStart = { rise = 0f }, onDragEnd = { if (rise < -60f) open() }) { change, dy -> change.consume(); rise += dy }
                }
                .then(with(KueSettings) { Modifier.kueBox(look, 16.dp) })
                .drawBehind {
                    // How far through, a thin cyan line along the bottom (Kevin's mock-up, 30 November 2026).
                    val f = miniFraction
                    if (f > 0f) drawRect(K.KueBlue, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - 3.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width * f, 3.dp.toPx()))
                }
                .clickable(onClick = open).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(K.Panel), contentAlignment = Alignment.Center) {
                val art = Playing.cover
                if (art != null) AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Sign(Glyph.NOTE, 22.dp, K.Soft)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(Playing.title, 15, bold = true, slide = true)
                Words(if (Playing.problem.isNotEmpty()) Playing.problem else Playing.artist, 13, if (Playing.problem.isNotEmpty()) K.Accent else K.Soft, slide = Playing.problem.isEmpty())
            }
            // Up next from the mini player too (Kevin, 27 November 2026: "where is this list?").
            var queueOpen by remember { mutableStateOf(false) }
            if (queueOpen) UpNext { queueOpen = false }
            if (!Playing.isRadio) Box(Modifier.size(44.dp).clickable(onClickLabel = "Up next") { queueOpen = true }, contentAlignment = Alignment.Center) {
                KueSettings.Icon(KueSettings.Icons.QUEUE, 22.dp, if (Playing.addedWaiting > 0) K.Accent else K.Soft, 2f)
                // How many songs you put in are still to play, so the list is easy to find (Kevin, 3 December 2026:
                // "where can you even find the list").
                if (Playing.addedWaiting > 0) Box(
                    Modifier.align(Alignment.TopEnd).then(with(Motion) { Modifier.popIn(Playing.addedWaiting.toString()) }).clip(RoundedCornerShape(9.dp)).background(K.Accent)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) { androidx.compose.material3.Text(Playing.addedWaiting.toString(), color = K.Page, fontSize = 10.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1) }
            }
            Box(Modifier.size(48.dp).clickable(onClickLabel = if (Playing.isPlaying) "Pause" else "Play") { Playing.toggle() }, contentAlignment = Alignment.Center) {
                if (Playing.buffering) CircularProgressIndicator(color = K.Accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                else Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 26.dp, K.Ink)
            }
        }
    }

    @Composable
    private fun NowPlaying(close: () -> Unit, go: (Screen) -> Unit) {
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
        // A short line saying what a button just did, for 2 seconds (Kevin, 25 November 2026: "pop up info").
        var said by remember { mutableStateOf("") }
        var saidCount by remember { mutableStateOf(0) }
        val say = { text: String -> said = text; saidCount++ }
        LaunchedEffect(saidCount) { if (said.isNotEmpty()) { delay(2_000); said = "" } }
        // The song whose full Song info was opened from the back of its cover.
        var aboutSong by remember { mutableStateOf<Track?>(null) }
        val scope = rememberCoroutineScope()
        // Pull down anywhere to close the player back to the mini player (Kevin, 26 November 2026).
        var pull by remember { mutableFloatStateOf(0f) }
        // The song playing, as the library has it now.
        val songHere = remember(Playing.currentId, Scanner.data) { Scanner.data.tracks.firstOrNull { it.id == Playing.currentId } }
        // Swipe left for the next song, right for the one before, anywhere above the slider (Kevin, 16 December 2026,
        // marked twice: "make easier to swipe"). Before, only the cover took the swipe, it had to go nearly a quarter of
        // the cover's width, and a quick flick didn't count. Now a short drag or a flick does it: the cover and the name
        // leave the way they were pushed and the next song's come in from the other side.
        val swipes = !Playing.isRadio && !Playing.isPodcast && !Playing.isBook && !Playing.isRelax
        // Karaoke has the page to itself: the words from the top to the slider, with the play buttons under it (Kevin, 16
        // December 2026: "need to create more space in karaoke so the words can be easier read"). The song's name is one
        // small line; the rows of signs come back when karaoke is closed, by the cross on the words.
        @Suppress("UNUSED_VARIABLE") val seenSinging = PlayPrefs.changes
        val singing = swipes && PlayPrefs.lyricsOnCover
        val slide = remember { androidx.compose.animation.core.Animatable(0f) }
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
                    if (!stillSwipe) slide.animateTo(-way * pageWide, androidx.compose.animation.core.tween(130))
                    val was = Playing.currentId
                    if (way > 0) Playing.next() else Playing.previousSong()
                    // The next song's cover and name are there before they slide in.
                    kotlinx.coroutines.withTimeoutOrNull(600) { while (Playing.currentId == was) delay(16) }
                    slide.snapTo(if (stillSwipe) 0f else way * pageWide)
                } finally { turning = false }
                slide.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 500f))
            }
        }
        Box(
            // The pull is read before the page moves, so the page following the finger doesn't cancel the pull out
            // (Kevin, 29 November 2026: "pull down to minimise to bottom mini player" did nothing).
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { pull = 0f },
                    onDragEnd = { if (pull > size.height * 0.15f) close() else pull = 0f },
                    onDragCancel = { pull = 0f },
                ) { change, dy -> change.consume(); pull = (pull + dy).coerceAtLeast(0f) }
            }.pointerInput(swipes) {
                if (!swipes) return@pointerInput
                val far = 28.dp.toPx()
                val flick = 350.dp.toPx()
                val speed = androidx.compose.ui.input.pointer.util.VelocityTracker()
                var mine = false
                detectHorizontalDragGestures(
                    // Below the slider a sideways drag is left alone: the slider and the buttons are there.
                    onDragStart = { at -> mine = !turning && at.y + pageTop < sliderTop; speed.resetTracking() },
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
            }.onGloballyPositioned { pageWide = it.size.width.toFloat(); pageTop = it.positionInRoot().y }
                .graphicsLayer { translationY = pull.coerceAtLeast(0f) },
        ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // A handle in place of the close and stop buttons (Kevin, 5 December 2026, marked screenshot: "pull down to
            // minimise"). Pulling down anywhere already shrinks the player to the mini player; Stop and close is in ⋯.
            Column(Modifier.fillMaxWidth().semantics { contentDescription = "Pull down to make the player small" }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(width = 44.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(K.Soft.copy(alpha = 0.6f)))
            }
            // The player can't show in the pull-down: said here, with the switch to turn on (Kevin, 9 December 2026: no
            // controls in the pull-down while playing in the background).
            if (PlayerNotice.problem.isNotEmpty()) {
                val ctxN = LocalContext.current
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .clickable(onClickLabel = "Turn on") { PlayerNotice.fix(ctxN) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Words("Not in your pull-down", 15, bold = true)
                        Words(
                            if (PlayerNotice.problem == "player") "The phone has \"Now playing\" notifications turned off for KueSounds."
                            else "Notifications are off for KueSounds, so the player can't show when you leave the app.",
                            13, K.Soft, lines = 3,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Words("Turn on", 15, K.Accent, bold = true)
                }
            }
            // On a shorter screen, with a long name and an episode's or book's buttons below, the square cover had no room
            // left and vanished (Kevin, 9 December 2026, marked screenshot: "programme cover photo"). Then the cover goes
            // behind the words at the top instead, stretched and darkened, as on the cards at the top of Home. Worked out
            // each time the screen is laid out, from the room left once the words are in: an earlier try remembered the
            // answer and lost it when the episode moved on, so the cover stayed missing on Kevin's phone (build 355).
            val artNow = Playing.cover
            // Tapped, the cover turns over for what is known about the song (Kevin, 16 December 2026, the cover and name
            // ringed: "provide info on tap, give motion effect"); a new song comes face up.
            var over by remember(Playing.currentId) { mutableStateOf(false) }
            val canGoBehind = artNow != null && !(PlayPrefs.lyricsOnCover && !Playing.isRadio && !Playing.isPodcast && !Playing.isBook && !Playing.isRelax)
            androidx.compose.ui.layout.Layout(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                content = {
            // The cover behind the words, darkened so they read on any cover; laid out only when the square has no room.
            Box(Modifier.clip(RoundedCornerShape(20.dp))) {
                if (artNow != null) AsyncImage(model = artNow, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(
                    Modifier.fillMaxSize().background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f), androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.85f))),
                    ),
                )
            }
            // A book says who wrote it (Kevin, 8 December 2026: "By", not "Playing from"). An episode has ⋮ at the right,
            // with what isn't needed on the screen (Kevin, 13 December 2026, marked screenshot).
            if (Playing.isPodcast) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(44.dp))
                Words(if (Playing.album.isEmpty()) "" else "Playing from " + Playing.album, 14, K.Soft, modifier = Modifier.weight(1f).padding(horizontal = 4.dp), centre = true)
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "More for this episode") { PodUi.playerMenu = true },
                    contentAlignment = Alignment.Center,
                ) { KueSettings.Icon(KueSettings.Icons.MORE, 22.dp, K.Ink, 2f) }
            } else
            if (singing) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Words(Playing.title + " · " + Playing.artist, 14, K.Soft, slide = true) }
            else Words(if (Playing.album.isEmpty()) "" else if (Playing.isBook) "By " + Playing.album else "Playing from " + Playing.album, 14, K.Soft, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), centre = true)
            // The cover as big as the space allows and never bigger, so it can't cover "Playing from" above it or the
            // song's name below (Kevin, 25 November 2026: the square ran over both on a shorter screen). A swipe left
            // or right on it changes song.
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val side = if (maxWidth < maxHeight) maxWidth else maxHeight
                // Karaoke takes the whole space, not just the square, so the words are big enough to read (Kevin, 26 Nov).
                @Suppress("UNUSED_VARIABLE") val seenKaraokeSize = PlayPrefs.changes
                val karaoke = PlayPrefs.lyricsOnCover && swipes
                val turn by androidx.compose.animation.core.animateFloatAsState(
                    if (over && !karaoke) 180f else 0f,
                    if (stillSwipe) androidx.compose.animation.core.snap() else androidx.compose.animation.core.tween(500, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "cover turns",
                )
                val back = turn > 90f
                Box(
                    (if (karaoke) Modifier.fillMaxSize() else Modifier.size(side))
                        // The cover grows into place as Now Playing opens (motion library, Kevin 2 December 2026).
                        .then(with(Motion) { Modifier.growIn() })
                        .graphicsLayer { translationX = slide.value; alpha = 1f - (kotlin.math.abs(slide.value) / (pageWide * 1.2f)).coerceIn(0f, 0.7f); rotationY = turn; cameraDistance = 14f * density }
                        // A soft shadow and the thin Kue edge set the cover and the rolling words apart from the song's
                        // name below (Kevin, 27 November 2026).
                        .shadow(10.dp, RoundedCornerShape(20.dp), ambientColor = androidx.compose.ui.graphics.Color.Black, spotColor = androidx.compose.ui.graphics.Color.Black)
                        .border(1.dp, K.Edge, RoundedCornerShape(20.dp))
                        .clip(RoundedCornerShape(20.dp)).background(K.Panel)
                        .then(if (songHere == null || karaoke) Modifier else Modifier.clickable(onClickLabel = if (over) "Turn back to the cover" else "About this song") { over = !over }),
                    contentAlignment = Alignment.Center,
                ) {
                    val art = artNow
                    if (back && songHere != null) Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) { CoverBack(songHere, art) { aboutSong = songHere } }
                    else if (art != null) AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Sign(Glyph.DISC, 96.dp, K.Soft)
                    // Karaoke: the words move up over the cover, darkened, as the song plays (Kevin, 26 November 2026).
                    if (karaoke) {
                        Scanner.data.tracks.firstOrNull { it.id == Playing.currentId }?.let { CoverLyrics(it) { PlayPrefs.lyricsOnCover = false; say("Karaoke off") } }
                    }
                }
            }
            // Smaller, so the cover and karaoke get the room (Kevin, 27 November 2026: "takes up too much space"): the name
            // and artist, then one row of small icons with no words (sound, up next, sleep, playlist, karaoke,
            // favourite), the slider, and the play controls.
            // The name big and on the left, who it is by under it (the spec's Now Playing picture, 7 December 2026).
            // In the middle (Kevin, 16 December 2026, marked "centre"), and moving with the cover when it is swiped.
            Column(
                Modifier.fillMaxWidth().graphicsLayer { translationX = slide.value; alpha = 1f - (kotlin.math.abs(slide.value) / (pageWide * 1.2f)).coerceIn(0f, 0.7f) }
                    .then(if (songHere == null || (PlayPrefs.lyricsOnCover && swipes)) Modifier else Modifier.clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClickLabel = "About this song") { over = !over }),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // A song's name on one line (Kevin, 16 December 2026, "on the same line"). An episode's or a chapter's keeps
                // the lines it needs.
                if (singing) Unit
                else if (swipes) OneLineName(Playing.title)
                // A very long name gets smaller until it fits, rather than running out of its box and over the buttons
                // below (Kevin, 9 December 2026, marked screenshot: "muddled").
                else androidx.compose.foundation.text.BasicText(
                    Playing.title, modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    style = androidx.compose.ui.text.TextStyle(color = K.Ink, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, lineHeight = 1.15.em, textAlign = TextAlign.Center),
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 26.sp),
                )
                // An episode: the show, the day it came out, and the episode's details (Kevin, 13 December 2026: "date?
                // info?").
                if (!singing) {
                val epNow = if (Playing.isPodcast) Podcasts.find(Playing.currentId.removePrefix("pod:")) else null
                if (epNow != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Words(listOf(Playing.artist, Podcasts.dateWords(epNow.published)).filter { it.isNotBlank() }.joinToString(" · "), 15, K.Soft, modifier = Modifier.weight(1f, fill = false))
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Episode details") { close(); go(Screen.EpisodePage(epNow.id)) },
                        contentAlignment = Alignment.Center,
                    ) { KueSettings.Icon(KueSettings.Icons.INFO, 20.dp, K.Accent, 2f) }
                } else Words(Playing.artist, 15, K.Soft, centre = true)
                }
                if (Playing.problem.isNotEmpty()) Words(Playing.problem, 14, K.Accent, lines = 2, centre = true)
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
                    val back = parts[0].measure(androidx.compose.ui.unit.Constraints.fixed(w, h))
                    val from = parts[1].measure(androidx.compose.ui.unit.Constraints(minWidth = inner, maxWidth = inner))
                    val name = parts[3].measure(androidx.compose.ui.unit.Constraints(minWidth = inner, maxWidth = inner, maxHeight = (h - pad * 2 - from.height - gap).coerceAtLeast(0)))
                    layout(w, h) {
                        back.place(0, 0)
                        from.place(pad, pad)
                        // The name at the foot of the box, or straight under "Playing from" if the box is shorter still.
                        name.place(pad, maxOf(pad + from.height + gap, h - pad - name.height))
                    }
                } else {
                    val from = parts[1].measure(androidx.compose.ui.unit.Constraints(minWidth = w, maxWidth = w))
                    val name = parts[3].measure(androidx.compose.ui.unit.Constraints(minWidth = w, maxWidth = w, maxHeight = (h - from.height - gap * 2).coerceAtLeast(0)))
                    val coverH = (h - from.height - name.height - gap * 2).coerceAtLeast(0)
                    val square = parts[2].measure(androidx.compose.ui.unit.Constraints.fixed(w, coverH))
                    layout(w, h) {
                        from.place(0, 0)
                        square.place(0, from.height + gap)
                        name.place(0, from.height + gap + coverH + gap)
                    }
                }
            }
            var tool by remember { mutableStateOf("") }
            // A song: one row of up next, add to a playlist, karaoke, the heart, and ⋯ with the rest in a list (Kevin, 1
            // December 2026): cast, sound and sleep first ("x3 put to pop up"), then keep on phone, album, artist, mix,
            // song info, ringtone, delete. Podcasts, radio, books and sounds keep cast, sound and up next on the row.
            var action by remember { mutableStateOf("") }
            // The song a box was opened for, held until the box closes. It used to follow whatever was playing: once a
            // deleted song had gone, the next song came on and "Delete this song?" opened again for that one (Kevin, 16
            // December 2026: "after a deletion this comes up"); a song ending while the box was open did the same.
            var actionSong by remember { mutableStateOf<Track?>(null) }
            val act: (String, Track) -> Unit = { what, t -> actionSong = t; action = what }
            actionSong?.let { t ->
                if (action == "tags") ExtrasUi.TagBox(t.id, t.title) { action = ""; actionSong = null }
                else if (action.isNotEmpty()) SongBox(t, go, start = action) { action = ""; actionSong = null }
            }
            aboutSong?.let { t -> SongInfo(t) { aboutSong = null } }
            val songNow = swipes
            val soundOn = Sound.profile(Sound.kindOf(Playing.currentId)).let { it.eqOn || it.bass > 0 || it.surround > 0 || it.louder > 0 }
            // Books and episodes have no row here at all (Kevin, 13 December 2026, "very messy"): Cast went beside the
            // sound drop-down in the player kit, so the picture gets the room.
            if (!(Playing.isBook || Playing.isPodcast || singing)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                val fav = Sync.isFavourite(Playing.currentId)
                var adding by remember { mutableStateOf(false) }
                if (adding) ListUi.AddBox("this song", listOf(Playing.currentId), onAdded = { say("Added to " + it) }) { adding = false }
                // Round buttons with their names under them (the spec's Now Playing picture, 7 December 2026).
                // Books and episodes have Sound and Queue in the player kit under the play buttons now (13 December
                // 2026), so only the radio and relax sounds keep them up here; songs the same, with Queue in the kit.
                val kitHere = Playing.isBook || Playing.isPodcast
                if (!songNow) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CastButton(54.dp, round = true)
                        Spacer(Modifier.height(4.dp))
                        Words("Cast", 12, K.Soft)
                    }
                    if (!kitHere) NamedAction(KueSettings.Icons.EQUALISER, null, "Sound", soundOn) { tool = "sound" }
                    if (!kitHere && !Playing.isRadio) NamedAction(SongIcons.UP_NEXT, null, "Queue", false) { tool = "queue" }
                } else {
                    NamedAction(KueSettings.Icons.PLUS, null, "Add", false) { adding = true }
                    @Suppress("UNUSED_VARIABLE") val seenKaraokeButton = PlayPrefs.changes
                    val on = PlayPrefs.lyricsOnCover
                    NamedAction(SongIcons.KARAOKE, null, "Karaoke", on) {
                        PlayPrefs.lyricsOnCover = !on
                        say(if (!on) "Karaoke on" else "Karaoke off")
                    }
                    // Favourite stays on the row for one tap (Kevin, 1 December 2026); its colours swap over in 0.15s.
                    NamedAction(null, if (fav) Glyph.HEART_FULL else Glyph.HEART, if (fav) "Liked" else "Like", fav) {
                        Sync.flipFavourite(Playing.currentId)
                        say(if (fav) "Taken out of favourites" else "Added to favourites")
                    }
                    val ctxP = LocalContext.current
                    var more by remember { mutableStateOf(false) }
                    // The sheet stays on the song it was opened for, as its boxes do.
                    var moreSong by remember { mutableStateOf<Track?>(null) }
                    Box {
                        NamedAction(KueSettings.Icons.MORE, null, "More", more) { moreSong = songHere; more = true }
                        // The rest for this song, in a sheet up from the bottom.
                        val lines: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
                            val line = @Composable { label: String, icon: String?, glyph: Glyph?, lit: Boolean, keepOpen: Boolean, act: () -> Unit ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Words(label, 15, if (lit) K.Accent else K.Ink) },
                                    leadingIcon = {
                                        val c = if (lit) K.Accent else K.Ink
                                        if (icon != null) KueSettings.Icon(icon, 20.dp, c, SongIcons.lineFor(icon, 2f)) else if (glyph != null) Sign(glyph, 20.dp, c)
                                    },
                                    onClick = { if (!keepOpen) more = false; act() },
                                )
                            }
                            // Cast: the phone's own cast button laid unseen over the whole line, so a tap anywhere on it opens
                            // the list of speakers and TVs.
                            Box {
                                line("Cast to a speaker or TV", KueSettings.Icons.CAST, null, false, true) {}
                                androidx.media3.cast.MediaRouteButton(Modifier.matchParentSize().alpha(0f))
                            }
                            // Sound and Sleep moved to the player kit under the play buttons (13 December 2026).
                            // Was the cross at the top right (Kevin, 5 December 2026: crossed out on the screenshot).
                            line("Stop and close", null, Glyph.CLOSE, false, false) { Playing.stopAll(); close() }
                            val sheetSong = moreSong
                            if (sheetSong != null) {
                                val kept = sheetSong.id in Offline.saved
                                line(if (kept) "Take off device" else "Keep on device", if (kept) KueSettings.Icons.BIN else KueSettings.Icons.PHONE, null, kept, false) {
                                    if (kept) { Offline.remove(listOf(sheetSong)); say("Taken off this device") } else { Offline.save(ctxP, listOf(sheetSong)); say("Keeping on this device") }
                                }
                                Scanner.albumOf(sheetSong)?.let { al -> line("Go to the album", SongIcons.ALBUM, null, false, false) { close(); go(Screen.AlbumPage(al.key)) } }
                                if (Scanner.view.artists.any { it.name == sheetSong.artist }) line("Go to the artist", null, Glyph.PERSON, false, false) { close(); go(Screen.ArtistPage(sheetSong.artist)) }
                                line("Mix like this song", null, Glyph.SHUFFLE, false, false) {
                                    Playing.play(listOf(sheetSong) + Smart.suggest(listOf(sheetSong), Scanner.data.tracks, Scanner.data, 40).shuffled(), 0)
                                    say("Mix: this song, then ones like it")
                                }
                                // Stars 1 to 5, a tap moving one on and round to none; kept in step across devices.
                                val stars = Sync.rating(sheetSong.id)
                                line(if (stars == 0) "Rate this song" else "Rated $stars of 5", KueSettings.Icons.STAR, null, stars > 0, true) {
                                    val n = (stars + 1) % 6
                                    Sync.rate(sheetSong.id, n)
                                    say(if (n == 0) "Rating taken off" else "Rated $n of 5")
                                }
                                // Tags of your own on the song (the spec's collections and tags).
                                val songTags = Tags.of(sheetSong.id)
                                line(if (songTags.isEmpty()) "Tag this song" else "Tags: " + songTags.joinToString(", "), KueSettings.Icons.PLAYLIST, null, songTags.isNotEmpty(), false) { act("tags", sheetSong) }
                                line("Song info and edit", KueSettings.Icons.INFO, null, false, false) { act("info", sheetSong) }
                                line("Ringtone", KueSettings.Icons.RING, null, false, false) { act("ring", sheetSong) }
                                line("Delete file", KueSettings.Icons.BIN, null, false, false) { act("delete", sheetSong) }
                            }
                        }
                        // A sheet up from the bottom (Kevin, 7 December 2026, after trying both: "Bottom up is better").
                        if (more) Sheet({ more = false }) { _ -> lines() }
                    }
                }
            }
            Column(Modifier.onGloballyPositioned { sliderTop = it.positionInRoot().y }) {
                KueSlider(
                    value = if (dragging) dragAt else if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                    onValueChange = { dragging = true; dragAt = it },
                    onValueChangeFinished = {
                        Playing.seekTo((dragAt * duration).toLong())
                        position = (dragAt * duration).toLong()
                        dragging = false
                    },
                    colors = SliderDefaults.colors(thumbColor = K.Accent, activeTrackColor = K.Accent, inactiveTrackColor = K.Raised),
                )
                Row {
                    Words(Library.clock(if (dragging) (dragAt * duration).toLong() else position), 12, K.Soft, modifier = Modifier.weight(1f))
                    Words(Library.clock(duration), 12, K.Soft)
                }
            }
            when (tool) {
                "sound" -> SoundBox(Sound.kindOf(Playing.currentId)) { tool = "" }
                "queue" -> UpNext { tool = "" }
                "info" -> Scanner.data.tracks.firstOrNull { it.id == Playing.currentId }?.let { SongInfo(it) { tool = "" } } ?: run { tool = "" }
                "lyrics" -> Scanner.data.tracks.firstOrNull { it.id == Playing.currentId }?.let { LyricsBox(it) { tool = "" } } ?: run { tool = "" }
            }
            if (Playing.isRadio) OnlineUi.RadioControls() else
            if (Playing.isBook) BookUi.Controls() else
            if (Playing.isRelax) RelaxUi.Controls() else
            if (Playing.isPodcast) PodUi.Controls(go, close) else
            Column(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Control(Glyph.SHUFFLE, "Shuffle", 44.dp, if (Playing.shuffle) K.Accent else K.Soft) {
                    say(if (Playing.shuffle) "Shuffle off: in order" else "Shuffle on: mixed up")
                    Playing.flipShuffle()
                }
                Control(Glyph.PREVIOUS, "Previous", 48.dp, K.Ink) { Playing.previous() }
                Box(
                    Modifier.size(64.dp).clip(CircleShape).clickable(onClickLabel = if (Playing.isPlaying) "Pause" else "Play") { Playing.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (Playing.buffering) CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                    else Sign(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, 39.dp, K.Accent)
                }
                Control(Glyph.NEXT, "Next", 48.dp, K.Ink) { Playing.next() }
                Control(
                    if (Playing.repeat == androidx.media3.common.Player.REPEAT_MODE_ONE) Glyph.REPEAT_ONE else Glyph.REPEAT,
                    "Repeat", 44.dp, if (Playing.repeat != androidx.media3.common.Player.REPEAT_MODE_OFF) K.Accent else K.Soft,
                ) {
                    say(
                        when (Playing.repeat) {
                            androidx.media3.common.Player.REPEAT_MODE_OFF -> "Repeat on: the whole list again"
                            androidx.media3.common.Player.REPEAT_MODE_ALL -> "Repeat this song"
                            else -> "Repeat off"
                        },
                    )
                    Playing.nextRepeat()
                }
            }
            // The player kit (Kevin's player mock-up, 13 December 2026); sleep goes round off, timers and end of song.
            if (!singing) PlayerKit(
                when {
                    Playing.sleepAtEnd -> "Song end"
                    Playing.sleepAt > 0 -> ((Playing.sleepAt - System.currentTimeMillis()) / 60_000 + 1).toString() + " min"
                    else -> "Off"
                },
                Playing.sleepAt > 0 || Playing.sleepAtEnd,
            ) { Playing.nextMusicSleep() }
            }
        }
            if (said.isNotEmpty()) Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 128.dp).clip(RoundedCornerShape(20.dp)).background(K.Raised)
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) { Words(said, 15, K.Ink, bold = true) }
        }
    }

    /**
     * The song's words, line by line as it is sung, for singing along (Kevin, 25 November 2026): the line being sung big
     * and yellow in the middle, the list moving with the song, a tap on a line going to it, and Sing along to turn the
     * singer down.
     */
    @Composable
    private fun LyricsBox(t: Track, onClose: () -> Unit) {
        var loading by remember(t.id) { mutableStateOf(true) }
        var problem by remember(t.id) { mutableStateOf("") }
        val words by androidx.compose.runtime.produceState<Lyrics.Words?>(null, t.id) {
            value = withContext(Dispatchers.IO) {
                runCatching { Lyrics.get(t.id, t.artist, t.title, t.album, t.durationMs / 1000) }
                    .onFailure { problem = "The lyrics library couldn't be reached. Check the internet and try again." }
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
        Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(Glyph.DOWN, "Close", onClick = onClose)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Words(t.title, 18, bold = true)
                        Words(t.artist, 14, K.Soft)
                    }
                }
                @Suppress("UNUSED_VARIABLE") val seenKaraoke = PlayPrefs.changes
                KueSettings.Toggle("Karaoke", "The words move up over the cover as the song plays.", PlayPrefs.lyricsOnCover, look) { PlayPrefs.lyricsOnCover = it }
                KueSettings.Toggle("Sing along", "Turns the singer down so you can sing. Some bass goes with it.", singAlong, look) { on ->
                    singAlong = on
                    SingAlong.on = on
                }
                val w = words
                val timed = w?.timed.orEmpty()
                when {
                    loading -> Working("Finding the words…")
                    problem.isNotEmpty() -> Words(problem, 15, K.Accent, lines = 3)
                    w == null || w.none -> Words("No words found for this song in the lyrics library.", 15, K.Soft, lines = 3)
                    w.instrumental && timed.isEmpty() && w.plain.isBlank() -> Words("This one has no words: it's an instrumental.", 15, K.Soft, lines = 2)
                    timed.isNotEmpty() -> {
                        val now = Lyrics.lineNow(timed, position, Lyrics.shift(t.id))
                        val list = androidx.compose.foundation.lazy.rememberLazyListState()
                        LaunchedEffect(now) { if (now >= 0) runCatching { list.animateScrollToItem((now - 3).coerceAtLeast(0)) } }
                        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 40.dp)) {
                            itemsIndexed(timed) { i, line ->
                                val on = i == now
                                Text(
                                    noEmoji(line.words).ifBlank { "· · ·" },
                                    color = if (on) K.Accent else if (i < now) K.Soft.copy(alpha = 0.6f) else K.Ink,
                                    fontSize = if (on) 26.sp else 20.sp, fontFamily = K.Poppins,
                                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, lineHeight = if (on) 32.sp else 26.sp,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { Playing.seekTo((line.at + Lyrics.shift(t.id)).coerceAtLeast(0)) }.padding(vertical = 4.dp, horizontal = 6.dp),
                                )
                            }
                        }
                    }
                    else -> Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Words("These words don't have their timings, so they don't move with the song.", 13, K.Soft, lines = 2)
                            Words(w.plain, 19, lines = 400)
                        }
                    }
                }
                Words("Words from LRCLIB, the free lyrics library.", 12, K.Soft)
            }
        } }
    }

    /**
     * A song's name on one line, in the middle (Kevin, 16 December 2026): as big as fits, down to 14; a name longer than
     * that slides along to show the rest, or takes two lines where the phone has animations off.
     */
    @Composable
    private fun OneLineName(text: String) {
        val name = noEmoji(text)
        val measure = androidx.compose.ui.text.rememberTextMeasurer()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val wide = with(density) { (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp - 48).dp.toPx() }
        val style = androidx.compose.ui.text.TextStyle(fontFamily = K.Poppins, fontWeight = FontWeight.Bold)
        val size = remember(name, wide, density) {
            (26 downTo 14).firstOrNull { measure.measure(name, style.copy(fontSize = it.sp), softWrap = false, maxLines = 1).size.width <= wide }
        }
        val slides = size == null && !Motion.still()
        Text(
            name, color = K.Ink, fontSize = (size ?: if (slides) 20 else 16).sp, fontFamily = K.Poppins, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            maxLines = if (size == null && !slides) Int.MAX_VALUE else 1, softWrap = size == null && !slides,
            modifier = Modifier.fillMaxWidth().then(if (slides) Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1_500) else Modifier),
        )
    }

    /**
     * The back of the player's cover (Kevin, 16 December 2026: "provide info on tap"): what is known about the song, over
     * its own cover darkened. A tap turns it back; the line at the foot opens everything in the file.
     */
    @Composable
    private fun CoverBack(t: Track, art: Any?, everything: () -> Unit) {
        val album = remember(t.id, Scanner.view) { Scanner.albumOf(t) }
        val facts by androidx.compose.runtime.produceState(album?.let { Scanner.data.facts[it.key] }, t.id) {
            if (album != null && value?.detailed != true) value = withContext(Dispatchers.IO) { runCatching { Scanner.detailsFor(album) }.getOrNull() } ?: value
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
        if (art != null) AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        val scroll = androidx.compose.foundation.rememberScrollState()
        // More than fits moves up slowly by itself (Kevin, 16 December 2026: "Slow vertical auto scroll").
        Motion.SlowScroll(scroll, t.id)
        Column(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.86f)).verticalScroll(scroll, enabled = scroll.maxValue > 0).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            for ((label, value) in rows) Row {
                Words(label, 13, Color.White.copy(alpha = 0.7f), modifier = Modifier.width(78.dp))
                Words(value, 13, Color.White, bold = true, modifier = Modifier.weight(1f))
            }
            Words(
                "Song info and edit", 14, K.Accent, bold = true, centre = true,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Song info and edit", onClick = everything).padding(vertical = 8.dp),
            )
        }
    }

    /** A song's file in a few words: "MP3 · 8.4 MB · 320 kbps". */
    private fun fileWords(t: Track): String = listOfNotNull(
        Library.ending(Library.realName(t)).uppercase().ifBlank { null },
        if (t.size > 0) String.format(java.util.Locale.UK, "%.1f MB", t.size / 1_000_000.0) else null,
        if (t.size > 0 && t.durationMs > 0) ((t.size * 8 / (t.durationMs / 1000.0)) / 1000).toInt().toString() + " kbps" else null,
    ).joinToString(" · ")

    /**
     * Karaoke on the cover: the cover dimmed, the words over it, the line being sung big and yellow in the middle,
     * moving up as the song plays. Words with no timings move down the cover with the song.
     */
    @Composable
    private fun CoverLyrics(t: Track, onOff: () -> Unit) {
        val words by androidx.compose.runtime.produceState<Lyrics.Words?>(null, t.id) {
            value = withContext(Dispatchers.IO) { runCatching { Lyrics.get(t.id, t.artist, t.title, t.album, t.durationMs / 1000) }.getOrNull() ?: Lyrics.Words() }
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
        // The cover almost black behind the words, the words bright (Kevin, 26 November 2026), darker still since 16
        // December so they read easily.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.92f))) {
          val tall = maxHeight
          Box(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
            if (w == null || (timed.isEmpty() && w.plain.isBlank())) {
                // Said while the words are found, and when there are none, so it never just looks broken.
                Words(if (w == null) "Finding the words…" else "No words found for this song", 16, K.Ink, centre = true, modifier = Modifier.align(Alignment.Center))
            } else if (timed.isNotEmpty()) {
                val now = Lyrics.lineNow(timed, position, shift)
                val list = androidx.compose.foundation.lazy.rememberLazyListState()
                // The line being sung stays a third of the way down, with what comes next in view under it.
                LaunchedEffect(now, fixing) { if (now >= 0 && !fixing) runCatching { list.animateScrollToItem(now, -(list.layoutInfo.viewportSize.height * 0.3f).toInt() + list.layoutInfo.beforeContentPadding) } }
                LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(top = 64.dp, bottom = tall * 0.6f)) {
                    itemsIndexed(timed) { i, line ->
                        val on = i == now
                        val text = noEmoji(line.words)
                        Text(
                            text.ifBlank { "· · ·" },
                            color = if (on) K.Accent else if (i < now && !fixing) Color.White.copy(alpha = 0.45f) else Color.White,
                            fontSize = if (on) 32.sp else 24.sp, fontFamily = K.Poppins, textAlign = TextAlign.Center,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, lineHeight = if (on) 40.sp else 32.sp,
                            // The line being sung sharpens out of a blur as it comes up (motion library no. 63, 2 December 2026).
                            modifier = Modifier.fillMaxWidth().then(if (on) with(Motion) { Modifier.sharpenIn(i, from = 0.4f) } else Modifier)
                                .then(if (fixing && text.isNotBlank()) Modifier.clickable(onClickLabel = "This line is being sung now") { Lyrics.setShift(t.id, Lyrics.shiftFor(line.at, Playing.positionMs())) } else Modifier),
                        )
                    }
                }
            } else {
                val scroll = androidx.compose.foundation.rememberScrollState()
                val length = Playing.durationMs.coerceAtLeast(1L)
                LaunchedEffect(position / 2000) { runCatching { scroll.animateScrollTo((scroll.maxValue * (position.toFloat() / length)).toInt()) } }
                Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(top = 64.dp, bottom = 60.dp)) {
                    Text(noEmoji(w.plain), color = Color.White, fontSize = 24.sp, fontFamily = K.Poppins, textAlign = TextAlign.Center, lineHeight = 34.sp, modifier = Modifier.fillMaxWidth())
                }
            }
          }
            // The words fade out at the top and bottom instead of running into the box's edge (Kevin, 27 November 2026).
            val dark = Color.Black.copy(alpha = 0.92f)
            // Dark right down past "Singer down", so a line of the song never runs through it (16 December 2026).
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(72.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black, 0.65f to Color.Black, 1f to Color.Transparent)))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(40.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, dark))))
            // Along the top: Fix timing, Sing along (the singer turned down, which belongs to karaoke) and the cross.
            var singAlong by remember { mutableStateOf(SingAlong.on) }
            Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = 6.dp, start = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val sign = @Composable { text: String, lit: Boolean, label: String, act: () -> Unit ->
                    Text(
                        text, color = if (lit) K.Accent else K.Ink, fontSize = 14.sp, fontFamily = K.Poppins, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = label, onClick = act).padding(horizontal = 10.dp, vertical = 10.dp),
                    )
                }
                if (timed.isNotEmpty()) sign("Fix timing", fixing, "Line the words up with the song") { fixing = !fixing }
                Spacer(Modifier.weight(1f))
                sign(if (singAlong) "Singer down: on" else "Singer down", singAlong, "Turn the singer down") { singAlong = !singAlong; SingAlong.on = singAlong }
                KueSettings.CloseButton(look, "Karaoke off", onClick = onOff)
            }
            if (fixing && timed.isNotEmpty()) Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(K.Panel).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Words("Tap the line you hear now", 16, K.Accent, bold = true, centre = true)
                Words(Lyrics.shiftWords(shift) + ". Kept for this song.", 13, K.Soft, centre = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    Button("Earlier", main = false, icon = KueSettings.Icons.MINUS) { Lyrics.setShift(t.id, shift - 500) }
                    Button("Later", main = false, icon = KueSettings.Icons.PLUS) { Lyrics.setShift(t.id, shift + 500) }
                    if (shift != 0L) Button("Reset", main = false) { Lyrics.setShift(t.id, 0) }
                    Button("Done") { fixing = false }
                }
            }
        }
    }

    /**
     * A round button with its name under it, for the player (the spec's Now Playing picture, 7 December 2026): a yellow
     * ring and a yellow sign when on. Its colours swap over in 0.15s (motion 5 of the samples).
     */
    @Composable
    internal fun NamedAction(icon: String?, glyph: Glyph?, label: String, on: Boolean, onClick: () -> Unit) {
        val still = Motion.still()
        val spec = if (still) androidx.compose.animation.core.snap<Color>() else androidx.compose.animation.core.tween(150)
        val ink by androidx.compose.animation.animateColorAsState(if (on) K.Accent else K.Ink, spec, label = "ink")
        // No ring or fill round it (no box buttons on a phone, 12 December 2026): the sign alone, yellow when on.
        Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = label, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                if (icon != null) KueSettings.Icon(icon, 28.dp, ink, SongIcons.lineFor(icon, 2f)) else if (glyph != null) Sign(glyph, 28.dp, ink)
            }
            Spacer(Modifier.height(4.dp))
            Words(label, 12, if (on) K.Accent else K.Soft)
        }
    }

    /**
     * A box for the player's settings while a book or episode plays (the spec's Now Playing picture): a sign, the
     * setting's value in bold, and its name under it. A cyan edge when it is doing something.
     */
    @Composable
    internal fun PlayTile(icon: String, value: String, label: String, lit: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
        Row(
            // No box (12 December 2026): the sign turns cyan when it is doing something.
            modifier.height(52.dp).clip(RoundedCornerShape(14.dp))
                .clickable(onClickLabel = label, onClick = onClick).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(icon, 26.dp, if (lit) K.KueBlue else K.Accent, SongIcons.lineFor(icon, 2f))
            Spacer(Modifier.width(10.dp))
            Column {
                Words(value, 15, bold = true)
                if (label.isNotEmpty()) Words(label, 11, K.Soft)
            }
        }
    }

    /**
     * Under the play buttons in the music, podcast and book players, all on one line (Kevin, 16 December 2026, the two
     * rows and the sound line ringed: "all on 1 line"): the sound, speed, the sleep timer, the equaliser and the queue,
     * each a drawn sign with a short word under it. Books have Cast at the end (an episode's is in its ⋮ list).
     */
    @Composable
    internal fun PlayerKit(sleepWords: String, sleepLit: Boolean, onSleep: () -> Unit) {
        var open by remember { mutableStateOf("") }
        val kind = Sound.kindOf(Playing.currentId)
        @Suppress("UNUSED_VARIABLE") val seen = Sound.changes
        val all = Sound.profile(kind)
        val song = remember(Playing.currentId, Scanner.data) { if (kind == Sound.Kind.MUSIC) Scanner.data.tracks.firstOrNull { it.id == Playing.currentId } else null }
        // What this song really plays with, so the word under the speaker changes as the songs do.
        val p = if (song != null) Sound.forTrack(all, song) else all
        val eqOn = p.eqOn || p.bass > 0 || p.surround > 0 || p.louder > 0 || p.voiceBoost > 0
        val soundWord = when {
            !p.eqOn -> "Sound"
            song == null && p.followKind -> if (Sound.followingPreset >= 0) Sound.presets[Sound.followingPreset].name else "Adaptive"
            p.parametric || p.preset == Sound.OWN -> "Your own"
            // Always the sound that is playing: a song with no setting said only "Adaptive", which told him nothing
            // (Kevin, 16 December 2026, circled).
            else -> Sound.presets[p.preset].name
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            KitSign(MoreIcons.READ_ALOUD, soundWord, "Sound: $soundWord", p.eqOn, Modifier.weight(1.5f)) { open = "pick" }
            val s = Playing.speed
            KitSign(MoreIcons.SPEED, (if (s % 1f == 0f) s.toInt().toString() else s.toString()) + "×", "Speed", s != 1f, Modifier.weight(1f)) { Playing.nextSpeed() }
            KitSign(KueSettings.Icons.SLEEP, if (sleepLit) sleepWords else "Sleep", "Sleep timer", sleepLit, Modifier.weight(1f), onSleep)
            KitSign(KueSettings.Icons.EQUALISER, "EQ", "EQ", eqOn, Modifier.weight(1f)) { open = "sound" }
            KitSign(SongIcons.UP_NEXT, "Queue", "Queue", false, Modifier.weight(1f)) { open = "queue" }
            if (Playing.isBook) Column(Modifier.weight(1f).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                CastButton(36.dp, round = true, plain = true)
                Words("Cast", 12, K.Soft, centre = true)
            }
        }
        when (open) {
            "pick" -> SoundPick(kind, all, song) { open = "" }
            "sound" -> SoundBox(kind, song) { open = "" }
            "queue" -> UpNext { open = "" }
        }
    }

    /** One of the kit's signs: the drawn sign, cyan when it is doing something, and its word on one line under it. */
    @Composable
    private fun KitSign(icon: String, word: String, label: String, lit: Boolean, modifier: Modifier, onClick: () -> Unit) {
        Column(
            modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = label, onClick = onClick).padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) { KueSettings.Icon(icon, 26.dp, if (lit) K.KueBlue else K.Accent, SongIcons.lineFor(icon, 2f)) }
            // A longer word ("Country and folk", "Episode end") gets smaller to stay on its line.
            androidx.compose.foundation.text.BasicText(
                word, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp), maxLines = 1, softWrap = false,
                style = androidx.compose.ui.text.TextStyle(color = if (lit) K.Ink else K.Soft, fontFamily = K.Poppins, textAlign = TextAlign.Center),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
            )
        }
    }

    /**
     * The list of sounds in the player. For a song, a sound picked here is for that song only and every other song takes
     * the one for its genre (Kevin, 16 December 2026: "needs to adapt per song"); for episodes, books and radio it is for
     * all of them, as before.
     */
    @Composable
    private fun SoundPick(kind: Sound.Kind, p: Sound.Profile, song: Track?, onClose: () -> Unit) {
        val since = remember { System.currentTimeMillis() }
        val mine = if (song != null) Sound.forSong(p, song.id) else null
        val adaptive = mine == null && p.followKind
        val now = mine ?: p
        Sheet(onClose) { close ->
            Words("Sound", 18, bold = true, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            val genre = song?.let { t -> Sound.presetFor(t)?.let { Sound.presets[it].name + " for this one" } }
            SheetLine("Adaptive", 0, since, icon = KueSettings.Icons.EQUALISER, below = "Changes with each " + (if (song != null) "song" else "thing you play") + (genre?.let { ". $it" } ?: ""), lit = adaptive) {
                if (song != null) Sound.adaptive(song.id) else Sound.change(kind) { it.copy(followKind = true, eqOn = true, parametric = false) }
                close()
            }
            if (song != null) Words("Just for this song", 13, K.Soft, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            SheetLine("Off", 1, since, lit = !adaptive && !now.eqOn) {
                if (song != null) Sound.offForSong(song.id) else Sound.change(kind) { it.copy(followKind = false, eqOn = false) }
                close()
            }
            for ((i, pr) in Sound.presets.withIndex()) {
                // "Your own" for a song is made in EQ, by moving its bars.
                if (song != null && i == Sound.OWN && now.preset != Sound.OWN) continue
                SheetLine(pr.name, 2 + i, since, lit = !adaptive && now.eqOn && !now.parametric && now.preset == i) {
                    if (song == null) Sound.change(kind) { it.copy(followKind = false, eqOn = true, parametric = false, preset = i) }
                    else if (i != Sound.OWN) Sound.presetForSong(song.id, i)
                    close()
                }
            }
        }
    }

    /** A drawn sign with a short word under it, no box: the podcast player's row of extras (13 December 2026). */
    @Composable
    internal fun MiniAction(icon: String?, glyph: Glyph?, word: String, lit: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
        Column(
            modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = word, onClick = onClick).padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val c = if (lit) K.KueBlue else K.Accent
            if (icon != null) KueSettings.Icon(icon, 24.dp, c, SongIcons.lineFor(icon, 2f)) else if (glyph != null) Sign(glyph, 24.dp, c)
            Spacer(Modifier.height(4.dp))
            Words(word, 12, K.Soft, centre = true)
        }
    }

    /** A small round icon with no words (its name is read out by the phone's screen reader); yellow when on. */
    @Composable
    private fun SmallIcon(icon: String, label: String, on: Boolean, size: Dp = 44.dp, onClick: () -> Unit) {
        Box(
            Modifier.size(size).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { KueSettings.Icon(icon, 22.dp, if (on) K.Accent else K.Soft, SongIcons.lineFor(icon, 2f)) }
    }

    /** A small button under the song: a drawn icon and a word, yellow when it is on. */
    /**
     * A small square action: a drawn icon, a short word under it, and how many on its corner (Kevin, 29 November 2026:
     * icons, not big text buttons). [main] is the yellow one: the first thing to do.
     */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable
    private fun ActionTile(icon: String, label: String, badge: String, main: Boolean, modifier: Modifier, onClick: () -> Unit) {
        // Icons only, no words under them (Kevin, 29 November 2026: "remove text, just leave icon"); the word is said
        // when held and read out to screen readers.
        val ctx = LocalContext.current
        Box(modifier) {
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(12.dp))
                    .combinedClickable(onClickLabel = label, onLongClick = { android.widget.Toast.makeText(ctx, label, android.widget.Toast.LENGTH_SHORT).show() }, onClick = onClick)
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) { KueSettings.Icon(icon, 26.dp, if (main) K.Accent else K.Ink, SongIcons.lineFor(icon, 2f)) }
            // The number pops in with a small bounce when it changes (motion library no. 74, Kevin 2 December 2026).
            if (badge.isNotEmpty()) Box(
                Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-8).dp).then(with(Motion) { Modifier.popIn(badge) }).clip(RoundedCornerShape(9.dp)).background(K.Accent)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) { androidx.compose.material3.Text(badge, color = K.Page, fontSize = 10.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1) }
        }
    }

    @Composable
    private fun ToolChip(icon: String, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
        Column(
            modifier.clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = label, onClick = onClick).padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KueSettings.Icon(icon, 22.dp, if (on) K.Accent else K.Ink, SongIcons.lineFor(icon, 2f))
            Words(label, 12, if (on) K.Accent else K.Soft)
        }
    }

    /** Under a name in Up next: who it is by, and for an episode the day it came out. */
    private fun queueUnder(q: Playing.Lined): String {
        if (!q.id.startsWith("pod:")) return q.artist
        val e = Podcasts.find(q.id.removePrefix("pod:"))
        return listOf(q.artist, e?.let { Podcasts.dateWords(it.published) }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
    }

    /** A small picture in Up next: a song's cover from the library, otherwise the picture it came with (episode, book). */
    @Composable
    private fun QueueArt(q: Playing.Lined, byId: Map<String, Track>, size: Dp, corner: Dp) {
        val song = byId[q.id]
        val url = if (song != null) "" else q.id.takeIf { it.startsWith("pod:") }?.let { Podcasts.find(it.removePrefix("pod:")) }
            ?.let { e -> e.art.ifEmpty { Podcasts.showOf(e)?.art.orEmpty() } }.orEmpty().ifEmpty { q.art }
        if (song != null || url.isEmpty()) Cover(song?.let { Scanner.singleArtFor(it) ?: Scanner.artForTrack(it) }, Modifier.size(size), corner = corner, glyphSize = size * 0.45f, glyph = Glyph.NOTE)
        else Box(Modifier.size(size).clip(RoundedCornerShape(corner)).background(K.Panel)) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }

    /**
     * What is lined up to play (Kevin, 25 November 2026, CloudPlayer as the least): tap one to play it, drag its handle
     * to move it, the cross to take it out; Save as a playlist and Clear at the bottom.
     */
    @Composable
    private fun UpNext(onClose: () -> Unit) {
        var lined by remember { mutableStateOf(Playing.queue()) }
        val seenInLine = remember { lined.map { it.id + "|" + it.title }.toMutableSet() }
        val lineOpened = remember { System.currentTimeMillis() }
        var saving by remember { mutableStateOf(false) }
        var picking by remember { mutableStateOf(false) }
        var name by remember { mutableStateOf("") }
        var sureClear by remember { mutableStateOf(false) }
        val rowHeight = 72.dp
        val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { rowHeight.toPx() }
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        val byId = remember(Scanner.data) { Scanner.data.tracks.associateBy { it.id } }
        // Kept up to date as songs change (Kevin, 3 December 2026: Up next "does not work or flow properly").
        LaunchedEffect(Playing.currentId, Playing.addedWaiting, Playing.shuffle) { lined = Playing.queue() }
        // The whole screen, the song playing at the top and what plays after it, in the order it plays.
        Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            // A handle and pull down to close, no cross (Kevin, 6 December 2026: "remove X on pages").
            PullPage(onClose) { handle, listBox ->
            Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(start = 18.dp, end = 18.dp, bottom = 18.dp).then(listBox), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                handle()
                // Icons at the top, not buttons at the foot (Kevin, 29 November 2026: "icons not button"): save as a
                // playlist and clear (asked first). Hold an icon to see its name.
                val ctxU = LocalContext.current
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Words("Up next", 19, bold = true)
                        val toCome = lined.count { !it.now }
                        // Episodes called episodes (13 December 2026: "484 songs to come" for a podcast line-up).
                        val rest = lined.filter { !it.now }
                        val noun = when {
                            rest.isNotEmpty() && rest.all { it.id.startsWith("pod:") } -> "episode"
                            rest.isNotEmpty() && rest.all { !it.id.startsWith("pod:") && !it.id.startsWith(Books.PREFIX) && !it.id.startsWith("radio:") } -> "song"
                            else -> ""
                        }
                        Words(if (toCome == 0) "Nothing after this one" else (if (noun.isEmpty()) "$toCome" else count(toCome, noun)) + " to come" + (lined.count { it.added }.takeIf { it > 0 }?.let { ", $it added by you" } ?: ""), 13, K.Soft)
                    }
                    // Queues kept by name, songs, episodes and books together (the spec's "multiple named queues").
                    if (Sync.queueNames().isNotEmpty()) HeadIcon(SongIcons.UP_NEXT, "Your saved queues", picking, ctxU) { picking = !picking }
                    if (lined.isNotEmpty()) {
                        HeadIcon(KueSettings.Icons.PLAYLIST, "Save as a playlist or a queue", saving, ctxU) { saving = !saving }
                        HeadIcon(SongIcons.CLEAR, "Clear Up next", false, ctxU) { sureClear = true }
                    }
                }
                if (sureClear) HoldBox("Clear Up next?", count(lined.size, "song"), { sureClear = false }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button("Clear", icon = SongIcons.CLEAR, modifier = Modifier.weight(1f)) { Playing.clearQueue(); lined = Playing.queue(); sureClear = false }
                        Button("Not now", main = false, modifier = Modifier.weight(1f)) { sureClear = false }
                    }
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
                    // The songs to come; the one playing is the small player at the bottom (Kevin, 3 December 2026).
                    val coming = lined.filter { !it.now }
                    itemsIndexed(coming, key = { _, it -> it.index.toString() + it.title }) { at, q ->
                        // Where each part starts: the songs you put in, then the rest.
                        val before = coming.getOrNull(at - 1)
                        val part = when {
                            q.added && before == null -> "Added by you"
                            !q.added && (before == null || before.added) -> if (Playing.shuffle) "Then, shuffled" else "Then"
                            else -> null
                        }
                        if (part != null) Words(part, 13, K.Accent, bold = true, modifier = Modifier.padding(top = if (at == 0) 0.dp else 10.dp, bottom = 4.dp))
                        var dragged by remember(q.index) { mutableFloatStateOf(0f) }
                        // A song added while Up next is open slides in from the left (motion library no. 70, 2 December 2026).
                        val fresh = remember(q.id, q.title) { (q.id + "|" + q.title) !in seenInLine && System.currentTimeMillis() - lineOpened > 800 }
                        seenInLine.add(q.id + "|" + q.title)
                        // Swipe a song left to take it out (motion library no. 46, Kevin 2 December 2026); the cross stays too.
                        Box(with(Motion) { Modifier.slideFromLeft(fresh) }) {
                        Motion.SwipeRow(enabled = !q.now, label = "Take out", onGone = { Playing.removeAt(q.index); lined = Playing.queue() }) {
                        Row(
                            Modifier.fillMaxWidth().height(rowHeight).graphicsLayer { translationY = dragged }
                                .clip(RoundedCornerShape(10.dp)).background(if (dragged != 0f) K.Raised else Color.Transparent).nowMark(q.now)
                                .clickable { Playing.jumpTo(q.index); lined = Playing.queue() },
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
                                            if (to != q.index) { Playing.move(q.index, to); lined = Playing.queue() }
                                        },
                                        onDragCancel = { dragged = 0f },
                                    ) { change, dy -> change.consume(); dragged += dy }
                                },
                                contentAlignment = Alignment.Center,
                            ) { KueSettings.Icon(KueSettings.Icons.DRAG, 20.dp, K.Soft, 2.2f) }
                            // Each one's small picture: a song's cover, an episode's or book's own picture (Kevin, 13
                            // December 2026: a music note stood for every episode).
                            QueueArt(q, byId, 44.dp, 8.dp)
                            Spacer(Modifier.width(10.dp))
                            // The name in two lines at most, smaller if it needs to be, so rows never run into each other;
                            // an episode's show and the day it came out under it (13 December 2026: "add date").
                            Column(Modifier.weight(1f)) {
                                androidx.compose.foundation.text.BasicText(
                                    noEmoji(q.title), maxLines = 2,
                                    style = androidx.compose.ui.text.TextStyle(color = if (q.now) K.Accent else K.Ink, fontFamily = K.Poppins, fontWeight = if (q.now) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal, lineHeight = 1.2.em),
                                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 15.sp),
                                )
                                val under = queueUnder(q)
                                if (under.isNotEmpty()) androidx.compose.foundation.text.BasicText(
                                    noEmoji(under), maxLines = 1, softWrap = false,
                                    style = androidx.compose.ui.text.TextStyle(color = K.Soft, fontFamily = K.Poppins),
                                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 13.sp),
                                )
                            }
                            if (!q.now) Box(Modifier.size(40.dp).clickable(onClickLabel = "Take it out") { Playing.removeAt(q.index); lined = Playing.queue() }, contentAlignment = Alignment.Center) {
                                KueSettings.Icon(KueSettings.Icons.CROSS, 18.dp, K.Soft, 2.2f)
                            }
                        }
                        }
                        }
                    }
                }
                // The song playing as a small player, fixed at the bottom with its cover and controls (Kevin, 3 December
                // 2026: "mini player on here", then "fix mini player to bottom").
                lined.firstOrNull { it.now }?.let { q ->
                    // The words have the whole width and the controls go under them, so a long episode name isn't squeezed
                    // into a narrow column (Kevin, 7 December 2026: "podcasts this display wrong").
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            QueueArt(q, byId, 56.dp, 10.dp)
                            Column(Modifier.weight(1f)) {
                                Words("Playing now", 12, K.Accent, bold = true)
                                Words(q.title, 15, K.Ink, bold = true)
                                val under = queueUnder(q)
                                if (under.isNotEmpty()) Words(under, 13, K.Soft)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            Control(Glyph.PREVIOUS, "Previous", 44.dp, K.Ink) { Playing.previous() }
                            Control(if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, if (Playing.isPlaying) "Pause" else "Play", 44.dp, K.Ink) { Playing.toggle() }
                            Control(Glyph.NEXT, "Next", 44.dp, K.Ink) { Playing.next() }
                        }
                    }
                }
                if (saving) {
                    Words("Its name", 13, K.Soft)
                    EditField(name) { name = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // A playlist holds songs; a queue holds songs, episodes and books, in this order, from this one on.
                        Button("Playlist", modifier = Modifier.weight(1f)) {
                            val ids = Playing.queueIds()
                            if (name.isNotBlank() && ids.isNotEmpty()) { Playlists.create(name.trim(), ids); saving = false; name = "" }
                        }
                        Button("Queue", modifier = Modifier.weight(1f)) {
                            val ids = Playing.queueForKeeping()
                            if (name.isNotBlank() && ids.isNotEmpty()) {
                                Sync.keepQueue(name, ids)
                                android.widget.Toast.makeText(ctxU, "Kept as the queue \"" + name.trim() + "\"", android.widget.Toast.LENGTH_SHORT).show()
                                saving = false; name = ""
                            }
                        }
                        Button("Cancel", main = false, modifier = Modifier.weight(1f)) { saving = false }
                    }
                }
                if (picking) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Words("Your saved queues", 13, K.Soft)
                    for (q in Sync.queueNames()) Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable(onClickLabel = "Play the queue " + q) {
                                if (Playing.playQueue(q)) { picking = false; lined = Playing.queue() }
                                else android.widget.Toast.makeText(ctxU, "Nothing in that queue can be found now", android.widget.Toast.LENGTH_SHORT).show()
                            }.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Words(q, 15, bold = true)
                            Words(count(Sync.queueIds(q).size, "item"), 12, K.Soft)
                        }
                        Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Forget the queue " + q) { Sync.forgetQueue(q) }, contentAlignment = Alignment.Center) {
                            KueSettings.Icon(KueSettings.Icons.BIN, 18.dp, K.Soft, 2f)
                        }
                    }
                }
            }
            }
        } }
    }

    /**
     * Albums with no cover, each one tap from its Edit page, where a picture can be found on the web, uploaded or linked
     * (Kevin, 3 December 2026: "where fix album covers?"). One given a cover leaves the list.
     */
    /**
     * Better albums found, as a list (Kevin, 6 December 2026: "provide as a list as well"): each song with the album it
     * is on now and the one found (in yellow), with its year and cover. Tap one to check it; or check them one at a time.
     */
    @Composable
    private fun BetterList(items: List<ReviewUi.Item>, onClose: () -> Unit) {
        var open by remember { mutableStateOf<List<ReviewUi.Item>?>(null) }
        open?.let { list -> ReviewUi.Review(list, onResult = { item, _ -> Scanner.betterHomeDone(item.songs.first().id) }) { open = null }; return }
        val left = items.filter { it.songs.first().id in Scanner.data.betterHomes }
        val since = remember { System.currentTimeMillis() }
        Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(start = 18.dp, end = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KueSettings.PanelHeader("Better albums found", look, onClose = onClose)
                // No separate button (Kevin, 6 December 2026: it did the same as a tap on a song): a tap checks that song,
                // then carries on through the rest.
                // Nothing left: the tick pop-up in the middle, then the page closes (Kevin, 6 December 2026: "motion pop up").
                if (left.isEmpty()) DonePop("All checked", "No better albums left to look at.", onClose)
                else Words(count(left.size, "song") + ". Tap one to check it, then the rest follow.", 14, K.Soft, modifier = Modifier.fillMaxWidth(), centre = true)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itemsIndexed(left, key = { _, it -> it.songs.first().id }) { i, item ->
                        val t = item.songs.first()
                        val f = item.ready
                        Row(
                            with(Motion) { Modifier.arriving(i, since) }.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable(onClickLabel = "Check it") { open = left.drop(i) + left.take(i) }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(K.Panel), contentAlignment = Alignment.Center) {
                                // The found cover fades in (the motion library's picture).
                                if (!f?.big.isNullOrBlank()) Motion.Picture(f!!.big, Modifier.fillMaxSize()) else Sign(Glyph.DISC, 22.dp, K.Soft)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Words(t.title, 15, bold = true, lines = 2)
                                Words(t.artist, 13, K.Soft, lines = 1)
                                Words("Now: " + t.album.ifBlank { "no album" }, 13, K.Soft, lines = 2)
                                if (f != null) Words("Found: " + f.album + (if (f.year.isNotBlank()) " · " + f.year else ""), 13, K.Accent, lines = 2)
                            }
                            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
                        }
                    }
                }
            }
        } }
    }

    @Composable
    private fun NoCoverList(albums: List<Album>, onClose: () -> Unit) {
        var open by remember { mutableStateOf<Album?>(null) }
        // Each album is marked off as it gets a cover and the count goes down (Kevin, 6 December 2026: "should count
        // down as marked off"). Looked for under the album its first song is on now, as a save can rename the album.
        val now = remember(Scanner.data) { Library.albums(Scanner.data.tracks).flatMap { al -> al.tracks.map { it.id to al } }.toMap() }
        // Done: given a cover, or left as it is (Kevin, 6 December 2026: "should count down as marked off"; he marks one
        // off with Leave as it is).
        val hasCover = { al: Album -> Scanner.keptBare(al) || Scanner.artFor(al) != null || now[al.tracks.first().id]?.let { Scanner.artFor(it) } != null }
        // Counted against the albums listed when it opened: the list handed in is worked out again after each save and
        // holds only albums still with no cover, so measured against it nothing was ever "done" (0.1.270).
        val start = remember { albums }
        val done = start.filter(hasCover)
        val left = (start + albums.filter { a -> start.none { it.key == a.key } }).filterNot(hasCover)
        // First, each one's song files are looked in: a cover saved by hand before went into the file but not always into
        // KueSounds, so the album was listed with its cover showing on its Edit page (Kevin, 3 December 2026: "Sleigh Ride").
        LaunchedEffect(Unit) { Scanner.lookForFileCovers(albums) }
        // After the look in the files, so opening an album doesn't stop it halfway.
        open?.let { al -> FixByHandUi.Page(al.tracks, if (al.tracks.size == 1) null else al.title, "", onClose = { open = null }); return }
        Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(start = 18.dp, end = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KueSettings.PanelHeader("Albums with no cover", look, onClose = onClose)
                // What the look in the files found is from when the list opened; once an album is done here it no longer
                // matches the count, so it goes (Kevin, 6 December 2026: 21 albums looked in, 18 listed).
                CoverLook(showResult = done.isEmpty())
                // Every one done: the tick pop-up in the middle, then the page closes (Kevin, 6 December 2026: "centre &
                // give motion").
                if (left.isEmpty()) DonePop("Every album has a cover", if (done.isEmpty()) "" else count(done.size, "album") + " done.", onClose)
                if (left.isNotEmpty()) Words(
                    when {
                        left.isEmpty() -> "Every album has a cover."
                        done.isEmpty() -> count(left.size, "album") + ". Tap one to give it a cover: search the web, upload a picture or paste a link."
                        else -> Motion.rolling(left.size.toString() + " left · " + done.size + " done. Tap one to give it a cover.")
                    }, 14, if (done.isNotEmpty()) K.Accent else K.Soft, modifier = Modifier.fillMaxWidth(), centre = true,
                )
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // An album with a cover now leaves the list, sliding out (Kevin, 6 December 2026: "not going from the
                    // list once completed").
                    items(left, key = { it.key }) { al ->
                        Row(
                            Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Give it a cover") { open = al }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Cover(null, Modifier.size(48.dp), corner = 8.dp, glyphSize = 22.dp, glyph = Glyph.DISC)
                            Column(Modifier.weight(1f)) {
                                Words(al.title, 15, bold = true)
                                Words(al.artist + " · " + count(al.tracks.size, "song"), 13, K.Soft)
                            }
                            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
                        }
                    }
                }
            }
        } }
    }

    /**
     * Songs below [Library.LOW_KBPS], worst first. Each shows its type, quality, length and album; tapping one opens its
     * Edit page, where it can be heard. A better copy put in the Drive in its place takes it off the list.
     */
    @Composable
    private fun LowQualityList(all: List<Track>, onClose: () -> Unit) {
        var open by remember { mutableStateOf<Track?>(null) }
        open?.let { t -> FixByHandUi.Page(listOf(t), null, "", onClose = { open = null }); return }
        val n = { x: Int -> String.format("%,d", x) }
        // Pick songs and mark them done: they leave the list and the count goes down (Kevin, 6 December 2026: "select and
        // mark done"). Tap the box to pick; tap the song to open it.
        val songs = all.filter { it.id !in Scanner.data.lowDone }
        val picked = remember { androidx.compose.runtime.mutableStateListOf<String>() }
        Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) { Ui.Grab {
            Column(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding().padding(start = 18.dp, end = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                KueSettings.PanelHeader("Low-quality songs", look, onClose = onClose)
                Words(Motion.rolling(n(songs.size)) + (if (songs.size == 1) " song is" else " songs are") + " below " + Library.LOW_KBPS + " kbps, worst first.", 14, modifier = Modifier.fillMaxWidth(), centre = true)
                if (songs.isEmpty()) DonePop("All done", "No low-quality songs left to look at.", onClose)
                Words("Sound lost when a file was made smaller can't be put back. A better copy (from a CD, or bought as 256 kbps or more, or lossless) put in your Drive in its place is the way to improve one.", 13, K.Soft)
                Words("Worked out from each file's size and length, so a file with a big cover picture inside reads a little higher than it is.", 13, K.Soft)
                // A scroll bar to drag through thousands of songs (Kevin, 4 December 2026: "Need a scroll bar in that,
                // never ending otherwise").
                val listState = androidx.compose.foundation.lazy.rememberLazyListState()
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LazyColumn(Modifier.weight(1f), state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(songs, key = { it.id }) { t ->
                        val on = t.id in picked
                        Row(
                            Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Open it") { open = t }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = if (on) "Unpick" else "Pick") { if (on) picked.remove(t.id) else picked.add(t.id) }, contentAlignment = Alignment.Center) {
                                KueSettings.Icon(if (on) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX, 24.dp, if (on) K.Accent else K.Soft, 2f)
                            }
                            Words(Library.kbps(t).toString(), 18, K.Accent, bold = true)
                            Column(Modifier.weight(1f)) {
                                Words(t.title + " · " + t.artist, 15, bold = true, lines = 2)
                                Words(listOf(Library.ending(Library.realName(t)).uppercase(), Library.kbps(t).toString() + " kbps", if (t.durationMs > 0) Library.clock(t.durationMs) else "", t.album).filter { it.isNotEmpty() }.joinToString(" · "), 13, K.Soft, lines = 2)
                            }
                        }
                    }
                }
                ListScrollBar(listState, songs.size)
                }
                // The picked ones marked done together.
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (picked.isEmpty()) Button("Pick all", main = false, icon = KueSettings.Icons.BOX_TICK, modifier = Modifier.weight(1f)) { picked.addAll(songs.map { it.id }) }
                    else {
                        Button("Mark " + n(picked.size) + " done", icon = KueSettings.Icons.TICK, modifier = Modifier.weight(1.4f)) { Scanner.lowDone(picked.toList()); picked.clear() }
                        Button("Clear", main = false, modifier = Modifier.weight(1f)) { picked.clear() }
                    }
                }
            }
        } }
    }

    /**
     * A scroll bar for a long list: a yellow handle on a track down the right. Drag the handle, or tap or drag anywhere
     * on the track, to go straight to that point in the list. The handle sits where the list is now.
     */
    @Composable
    internal fun ListScrollBar(state: androidx.compose.foundation.lazy.LazyListState, count: Int, modifier: Modifier = Modifier) {
        if (count < 2) return
        val scope = rememberCoroutineScope()
        var dragging by remember { mutableStateOf(false) }
        androidx.compose.foundation.layout.BoxWithConstraints(modifier.width(28.dp).fillMaxHeight()) {
            val trackPx = constraints.maxHeight.toFloat()
            val thumbPx = with(androidx.compose.ui.platform.LocalDensity.current) { 48.dp.toPx() }
            val visible = state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
            val room = (count - visible).coerceAtLeast(1)
            val frac = (state.firstVisibleItemIndex.toFloat() / room).coerceIn(0f, 1f)
            val top = ((trackPx - thumbPx) * frac).coerceAtLeast(0f)
            fun jump(y: Float) {
                val f = if (trackPx > thumbPx) ((y - thumbPx / 2) / (trackPx - thumbPx)).coerceIn(0f, 1f) else 0f
                // The bottom of the track goes to the last song: the list then stops at its own end. Going to the song
                // [room] songs from the end stopped short of it, as rows aren't all one height (Kevin, 4 December 2026:
                // "Slider can't get to the bottom").
                val to = if (f >= 0.98f) count - 1 else kotlin.math.round(f * room).toInt()
                scope.launch { state.scrollToItem(to.coerceIn(0, count - 1)) }
            }
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(count) {
                        detectVerticalDragGestures(
                            onDragStart = { dragging = true; jump(it.y) },
                            onDragEnd = { dragging = false }, onDragCancel = { dragging = false },
                        ) { change, _ -> change.consume(); jump(change.position.y) }
                    }
                    .pointerInput(count) { detectTapGestures { jump(it.y) } },
            )
            Box(Modifier.align(Alignment.TopCenter).width(4.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(K.Raised))
            Box(
                Modifier.align(Alignment.TopCenter).offset { androidx.compose.ui.unit.IntOffset(0, top.toInt()) }
                    .width(if (dragging) 12.dp else 8.dp).height(48.dp).clip(RoundedCornerShape(6.dp)).background(K.Accent),
            )
        }
    }
    /**
     * The look in the files for covers, in yellow with its spinner and bar while it runs (the same as the other work in
     * Fix your music files), then what it found. Shown in Settings and in the list (Kevin, 3 December 2026: "counting
     * down and checking when opened but not highlighted so doesn't look like it").
     */
    @Composable
    private fun CoverLook(showResult: Boolean = true) {
        val now = Scanner.coverLook
        val found = Scanner.coverLookFound
        val n = { x: Int -> String.format("%,d", x) }
        if (now != null) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(K.Raised).border(1.dp, K.Accent, RoundedCornerShape(12.dp)).padding(12.dp)) {
                Doing("Looking in the song files for covers already there: " + n(now.first) + " of " + n(now.second) + " albums", if (now.second > 0) now.first.toFloat() / now.second else -1f)
            }
        } else if (found != null && showResult) {
            Words(if (found.first == 0) "Looked in the files of " + count(found.second, "album") + ": no covers there." else "Found " + count(found.first, "cover") + " in the files of " + count(found.second, "album") + ". Those albums left the list.", 14, K.Accent, modifier = Modifier.fillMaxWidth(), centre = true)
        }
    }

    /** A small square icon at the top of a panel; its name said when held. Yellow when it is on. */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable
    private fun HeadIcon(icon: String, label: String, on: Boolean, ctx: android.content.Context, onClick: () -> Unit) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClickLabel = label, onLongClick = { android.widget.Toast.makeText(ctx, label, android.widget.Toast.LENGTH_SHORT).show() }, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { KueSettings.Icon(icon, 22.dp, if (on) K.Accent else K.Ink, SongIcons.lineFor(icon, 2f)) }
    }

    /** The sound settings for music or for podcasts, in a box over Now playing. */
    @Composable
    private fun SoundBox(kind: Sound.Kind, song: Track? = null, onClose: () -> Unit) {
        Dialog(onDismissRequest = onClose) { Ui.Grab {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Page).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // The standard header, with its handle to pull it closed (Kevin, 7 December 2026: "needs app header with
                // closer").
                KueSettings.PanelHeader(if (song != null) "Sound: this song" else "Sound: " + kind.label.lowercase(), look, onClose = onClose)
                SoundPanel(kind, song)
            }
        } }
    }

    /**
     * The graphic equaliser and the rest, for one profile (Kevin, 25 November 2026): on or off, a ready-made setting or
     * your own, the five bands to set by hand, then deep bass, surround and louder; for podcasts, skipping silences.
     */
    /**
     * Volume inside KueSounds (Kevin, 9 December 2026: "level 1 is too loud and 0 is silent"): turned down here, the
     * phone's lowest step goes quieter still. One setting for everything that plays.
     */
    @Composable
    fun FineVolumeSlider() {
        @Suppress("UNUSED_VARIABLE") val seen = PlayPrefs.changes
        val v = PlayPrefs.fineVolume
        Column {
            Row {
                Words("Volume in KueSounds", 14, K.Soft, modifier = Modifier.weight(1f))
                Words(if (v >= 100) "Full" else "$v%", 14, if (v < 100) K.Accent else K.Soft)
            }
            KueSlider(
                value = v.toFloat(), valueRange = FineVolume.LEAST.toFloat()..100f,
                onValueChange = { PlayPrefs.fineVolume = kotlin.math.round(it).toInt() },
                colors = SliderDefaults.colors(thumbColor = K.Ink, activeTrackColor = K.Accent, inactiveTrackColor = K.Soft.copy(alpha = 0.35f)),
            )
            KueSettings.Note("Turn this down to go quieter than the phone's lowest volume step. Full is as loud as the phone allows.", look)
        }
    }

    /** With a [song] (EQ in the player), the setting and the bars are that song's own; every other song keeps Adaptive. */
    @Composable
    fun SoundPanel(kind: Sound.Kind, song: Track? = null) {
        @Suppress("UNUSED_VARIABLE") val changed = Sound.changes
        val p = Sound.profile(kind)
        var presetsOpen by remember { mutableStateOf(false) }
        FineVolumeSlider()
        val mine = if (song != null) Sound.forSong(p, song.id) else null
        KueSettings.Toggle("Equaliser", "Shapes the sound: more bass, clearer voices, and the rest.", (mine ?: p).eqOn, look) { on ->
            if (song == null) Sound.change(kind) { it.copy(eqOn = on) }
            else if (on) Sound.adaptive(song.id) else Sound.offForSong(song.id)
        }
        // Each song takes its kind's setting as it comes on (Kevin, 26 November 2026).
        if (kind == Sound.Kind.MUSIC) {
            KueSettings.Toggle(
                "Follow the genre", "Each song gets the setting for its genre: Classical, Soul, Jazz, Rock and more. Soundtracks and the like go by the artist.",
                p.followKind && mine == null, look,
            ) { on ->
                if (song == null) Sound.change(kind) { it.copy(followKind = on, eqOn = it.eqOn || on) }
                // Off in the player: what is playing now becomes this song's own, and the others still follow.
                else if (on) Sound.adaptive(song.id)
                else Sound.presetForSong(song.id, Sound.forTrack(p, song).let { f -> if (f.eqOn && f.preset != Sound.OWN) f.preset else 0 })
            }
            if ((p.followKind || mine != null) && Sound.following.isNotEmpty()) Words("Playing now: " + Sound.following, 14, K.Accent)
        }
        // While following the kind of music, the setting and bars shown are the ones playing now, not the one kept for
        // other songs (Kevin, 27 November 2026: "Playing now: Country and folk" above a setting reading Flat). Choosing
        // a setting or moving a bar by hand takes over from following.
        val followed = kind == Sound.kindOf(Playing.currentId) && p.followKind && Sound.followingPreset >= 0
        val shown = if (song != null) Sound.forTrack(p, song) else if (followed) p.copy(eqOn = true, preset = Sound.followingPreset, parametric = false) else p
        val ctxEq = LocalContext.current
        val tookOver = { if (followed && song == null) android.widget.Toast.makeText(ctxEq, "Your choice now: Follow the genre is off.", android.widget.Toast.LENGTH_LONG).show() }
        // Bars, or the parametric equaliser: points you place, each with its pitch, level and width (8 December 2026).
        // The parametric one is for all music, so it is set in Settings › Sound profiles, not for one song.
        if (song == null || shown.parametric) KueSettings.Choices("Kind of equaliser", listOf("Ten bars", "Parametric"), if (shown.parametric) 1 else 0, look) { i ->
            tookOver()
            Sound.change(kind) { it.copy(eqOn = true, parametric = i == 1, followKind = if (i == 1) false else it.followKind) }
        }
        if (shown.parametric) ParametricEq(kind, shown) else {
        KueSettings.FanOut("Setting", Sound.presets.map { it.name }, shown.preset, presetsOpen, look, { presetsOpen = it }) { i ->
            presetsOpen = false
            tookOver()
            // Picking your own starts from the setting in use, so it can be changed a little.
            if (song != null) { if (i == Sound.OWN) Sound.ownForSong(song.id, shown.levels) else Sound.presetForSong(song.id, i) }
            else Sound.change(kind) { it.copy(eqOn = true, followKind = false, preset = i, own = if (i == Sound.OWN && shown.preset != Sound.OWN) shown.levels else it.own) }
        }
        // Ten bands as a graphic equaliser: drag each bar up or down (Kevin, 25 November 2026).
        // The pre-amp above the bars, as in CloudPlayer (Kevin's picture of it, 15 December 2026): for every song alike.
        Column {
            Row {
                Words("Pre-amp", 14, K.Soft, modifier = Modifier.weight(1f))
                Words((if (p.preamp > 0) "+" else "") + String.format(java.util.Locale.UK, "%.0f", p.preamp) + " dB", 14, if (p.preamp != 0f) K.Accent else K.Soft)
            }
            KueSlider(
                value = p.preamp, valueRange = -Sound.RANGE..Sound.RANGE, steps = 23,
                onValueChange = { v -> Sound.change(kind) { it.copy(preamp = Math.round(v).toFloat()) } },
                colors = SliderDefaults.colors(thumbColor = K.Ink, activeTrackColor = K.Accent, inactiveTrackColor = K.Soft.copy(alpha = 0.35f)),
            )
        }
        GraphicEq(shown.levels) { band, v ->
            tookOver()
            if (song != null) Sound.ownForSong(song.id, shown.levels.toMutableList().also { l -> l[band] = v })
            else Sound.change(kind) { it.copy(eqOn = true, followKind = false, preset = Sound.OWN, own = (if (shown.preset == Sound.OWN) it.own else shown.levels).toMutableList().also { l -> l[band] = v }) }
        }
        }
        val extra: @Composable (String, Int, (Int) -> Sound.Profile) -> Unit = { label, value, set ->
            Column {
                Row {
                    Words(label, 14, K.Soft, modifier = Modifier.weight(1f))
                    Words(if (value == 0) "Off" else "$value%", 14, if (value > 0) K.Accent else K.Soft)
                }
                KueSlider(
                    value = value.toFloat(), valueRange = 0f..100f, steps = 9,
                    onValueChange = { v -> Sound.save(kind, set(v.toInt())) },
                    // The empty part of the line a pale grey, so it shows on the Settings panel and on the player's dark
                    // Sound box alike (it matched one or the other and vanished: screen pictures, 9 December 2026).
                    colors = SliderDefaults.colors(thumbColor = K.Ink, activeTrackColor = K.Accent, inactiveTrackColor = K.Soft.copy(alpha = 0.35f)),
                )
            }
        }
        extra("Deep bass", p.bass) { p.copy(bass = it) }
        extra("Surround, for headphones", p.surround) { p.copy(surround = it) }
        extra("Louder", p.louder) { p.copy(louder = it) }
        if (kind == Sound.Kind.MUSIC) {
            @Suppress("UNUSED_VARIABLE") val seen = PlayPrefs.changes
            KueSettings.Toggle("Even loudness", "Quiet songs brought up and loud ones down to the same level, so the volume needn't be touched between them.", PlayPrefs.evenLoudness, look) { PlayPrefs.evenLoudness = it }
        }
        if (kind == Sound.Kind.PODCASTS) {
            // Voice boost (the spec's feature list, 8 December 2026).
            extra("Voice boost", p.voiceBoost) { p.copy(voiceBoost = it) }
            KueSettings.Note("Voices clearer, rumble down, loud and quiet evened out. For episodes, books and radio.", look)
            KueSettings.Toggle("Skip silences", "Gaps in an episode are skipped over, so it takes less time.", p.skipSilence, look) { on -> Sound.change(kind) { it.copy(skipSilence = on) } }
        }
        // 3D sound (the spec's "surround, binaural and 3D sound", 8 December 2026): the phone's own spatial audio.
        if (kind == Sound.Kind.MUSIC) {
            @Suppress("UNUSED_VARIABLE") val seen3d = PlayPrefs.changes
            val ctx3d = LocalContext.current
            val has3d = remember {
                android.os.Build.VERSION.SDK_INT >= 32 && runCatching {
                    ctx3d.getSystemService(android.media.AudioManager::class.java).spatializer.immersiveAudioLevel != android.media.Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
                }.getOrDefault(false)
            }
            KueSettings.Toggle(
                "3D sound in headphones",
                if (has3d) "Places the sound around your head. The phone's own Spatial audio setting must be on too." else "This phone doesn't have 3D sound, so this changes nothing on it.",
                PlayPrefs.spatial, look,
            ) { PlayPrefs.spatial = it }
        }
        Button("Reset", main = false, modifier = Modifier.fillMaxWidth()) { if (song != null) Sound.adaptive(song.id) else Sound.save(kind, Sound.Profile()) }
        if (Sound.missing.isNotEmpty()) KueSettings.Note("This phone doesn't have " + Sound.missing.joinToString(", ") + ", so those don't change anything.", look)
    }

    /** A pitch for the screen: "80 Hz", "1.2 kHz". */
    private fun pitchWords(hz: Int): String = if (hz < 1_000) "$hz Hz" else (if (hz % 1_000 == 0) (hz / 1_000).toString() else String.format(java.util.Locale.UK, "%.1f", hz / 1000f)) + " kHz"

    /**
     * The parametric equaliser (the spec's feature list, 8 December 2026): the shape of the sound drawn across every
     * pitch, and each point under it with its pitch (lower or higher), its level and its width. Up to eight points.
     */
    @Composable
    private fun ParametricEq(kind: Sound.Kind, p: Sound.Profile) {
        val peaks = p.peaks
        val set: (List<Sound.Peak>) -> Unit = { list -> Sound.change(kind) { it.copy(eqOn = true, parametric = true, followKind = false, peaks = list) } }
        // The curve: low pitches on the left, high on the right, the middle line flat.
        Canvas(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(14.dp)).background(K.Page)) {
            val mid = size.height / 2
            val lo = kotlin.math.ln(Sound.LOW_HZ.toDouble())
            val hi = kotlin.math.ln(Sound.HIGH_HZ.toDouble())
            fun xOf(hz: Double) = ((kotlin.math.ln(hz) - lo) / (hi - lo) * size.width).toFloat()
            for (g in listOf(100, 1_000, 10_000)) drawLine(K.Raised, Offset(xOf(g.toDouble()), 0f), Offset(xOf(g.toDouble()), size.height), strokeWidth = 2f)
            drawLine(K.Soft.copy(alpha = 0.4f), Offset(0f, mid), Offset(size.width, mid), strokeWidth = 2f)
            val path = androidx.compose.ui.graphics.Path()
            val steps = 120
            for (i in 0..steps) {
                val hz = kotlin.math.exp(lo + (hi - lo) * i / steps)
                val y = mid - Sound.peaksAt(hz, peaks) / Sound.RANGE * (mid - 8f)
                val x = size.width * i / steps
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, K.Accent, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f, cap = StrokeCap.Round))
            for (k in peaks) drawCircle(K.Ink, 9f, Offset(xOf(k.hz.toDouble()), mid - k.gain / Sound.RANGE * (mid - 8f)))
        }
        Row {
            Words("100 Hz", 11, K.Soft, modifier = Modifier.weight(1f))
            Words("1 kHz", 11, K.Soft, modifier = Modifier.weight(1f))
            Words("10 kHz", 11, K.Soft)
        }
        val sliderLook = SliderDefaults.colors(thumbColor = K.Ink, activeTrackColor = K.Accent, inactiveTrackColor = K.Raised)
        peaks.forEachIndexed { i, k ->
            val change: (Sound.Peak) -> Unit = { n -> set(peaks.toMutableList().also { it[i] = n }) }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Words("Point " + (i + 1) + ": " + pitchWords(k.hz), 15, bold = true, modifier = Modifier.weight(1f))
                    // A sixth of an octave lower or higher a tap.
                    IconCircle("Lower pitch", 36.dp, icon = KueSettings.Icons.MINUS) { change(k.copy(hz = (k.hz / 1.1225).toInt().coerceAtLeast(Sound.LOW_HZ))) }
                    Spacer(Modifier.width(6.dp))
                    IconCircle("Higher pitch", 36.dp, icon = KueSettings.Icons.PLUS) { change(k.copy(hz = (k.hz * 1.1225).toInt().coerceAtMost(Sound.HIGH_HZ))) }
                    if (peaks.size > 1) {
                        Spacer(Modifier.width(6.dp))
                        IconCircle("Take this point out", 36.dp, icon = KueSettings.Icons.BIN) { set(peaks.filterIndexed { j, _ -> j != i }) }
                    }
                }
                Row {
                    Words("Level", 13, K.Soft, modifier = Modifier.weight(1f))
                    Words((if (k.gain > 0) "+" else "") + String.format(java.util.Locale.UK, "%.0f", k.gain) + " dB", 13, if (k.gain != 0f) K.Accent else K.Soft)
                }
                KueSlider(value = k.gain, valueRange = -Sound.RANGE..Sound.RANGE, steps = 23, onValueChange = { v -> change(k.copy(gain = Math.round(v).toFloat())) }, colors = sliderLook)
                Row {
                    Words("Width", 13, K.Soft, modifier = Modifier.weight(1f))
                    Words(String.format(java.util.Locale.UK, "%.1f", k.width) + " octaves" + if (k.width < 0.6f) ", narrow" else if (k.width > 2.5f) ", wide" else "", 13, K.Soft)
                }
                KueSlider(value = k.width, valueRange = 0.2f..4f, steps = 18, onValueChange = { v -> change(k.copy(width = Math.round(v * 5) / 5f)) }, colors = sliderLook)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (peaks.size < 8) Button("Add a point", main = false, modifier = Modifier.weight(1f)) { set(peaks + Sound.Peak(1_000, 0f, 1f)) }
            Button("All flat", main = false, modifier = Modifier.weight(1f)) { set(Sound.startPeaks) }
        }
    }

    /** The ten bars of the graphic equaliser: each shows its level and is set by dragging it up or down. */
    @Composable
    private fun GraphicEq(levels: List<Float>, onSet: (Int, Float) -> Unit) {
        // The bars as they are now, not as they were when the box opened: without this, moving a second bar put the first
        // one back where it started (16 December 2026).
        val setNow by androidx.compose.runtime.rememberUpdatedState(onSet)
        Row(Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(14.dp)).background(K.Page).padding(vertical = 10.dp, horizontal = 4.dp)) {
            levels.forEachIndexed { b, v ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Words((if (v > 0) "+" else "") + String.format("%.0f", v), 11, if (v != 0f) K.Accent else K.Soft)
                    Box(
                        Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp).pointerInput(b) {
                            val set = { y: Float ->
                                val t = (y / size.height).coerceIn(0f, 1f)
                                setNow(b, Math.round(Sound.RANGE - t * 2 * Sound.RANGE).toFloat())
                            }
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume()
                                set(down.position.y)
                                while (true) {
                                    val e = awaitPointerEvent()
                                    val c = e.changes.firstOrNull() ?: break
                                    if (!c.pressed) break
                                    c.consume()
                                    set(c.position.y)
                                }
                            }
                        },
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            val x = size.width / 2
                            val mid = size.height / 2
                            val y = mid - (v / Sound.RANGE) * mid
                            drawLine(K.Raised, Offset(x, 0f), Offset(x, size.height), strokeWidth = 6f, cap = StrokeCap.Round)
                            drawLine(K.Soft.copy(alpha = 0.4f), Offset(x - 10f, mid), Offset(x + 10f, mid), strokeWidth = 2f)
                            drawLine(K.Accent, Offset(x, mid), Offset(x, y), strokeWidth = 6f, cap = StrokeCap.Round)
                            drawCircle(K.Ink, 11f, Offset(x, y))
                        }
                    }
                    Words(Sound.bandNames[b], 11, K.Soft)
                }
            }
        }
    }

    /**
     * Settings › Backup: when KueSounds was last backed up to the Drive, Back up now, and Bring back a backup
     * (asked twice, as it replaces what is on this phone).
     */
    @Composable
    private fun SyncPanel() {
        val ctx = LocalContext.current
        var every by remember { mutableStateOf(KeepUp.every(ctx)) }
        var mirror by remember { mutableStateOf(KeepUp.mirror(ctx)) }
        var wifi by remember { mutableStateOf(KeepUp.wifiOnly(ctx)) }
        val at = Sync.syncedAt
        Words(if (at == 0L) "Not synced yet" else "Last synced " + java.text.SimpleDateFormat("HH:mm, d MMM", java.util.Locale.UK).format(java.util.Date(at)), 15, bold = true)
        Words("Favourites, playlists, stations, podcasts, books, bookmarks and downloads, the same on every device with KueSounds. Also when KueSounds is closed.", 13, K.Soft, lines = 4)
        val options = listOf(15, 60, 360, 0)
        KueSettings.Choices("Sync every", listOf("15 min", "Hour", "6 hours", "Only when open"), options.indexOf(every).coerceAtLeast(0), look) {
            every = options[it]; KeepUp.set(ctx, every = every)
        }
        KueSettings.Toggle("Download what my other devices download", "A song, album, episode or audiobook downloaded on one device comes to this one too, and goes when taken off.", mirror, look) {
            mirror = it; KeepUp.set(ctx, mirror = it)
        }
        KueSettings.Toggle("Download only on Wi-Fi", "Away from Wi-Fi, downloads wait and happen by themselves once you're on Wi-Fi.", wifi, look) {
            wifi = it; KeepUp.set(ctx, wifiOnly = it)
        }
        if (Offline.status.isNotEmpty()) Words(Offline.status, 13, K.KueBlue, lines = 2)
    }

    @Composable
    private fun BackupPanel() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val at = Backup.lastAt
            Words(if (at == 0L) "Not backed up yet" else "Backed up " + java.text.SimpleDateFormat("HH:mm, d MMM", java.util.Locale.UK).format(java.util.Date(at)), 17)
            Words(
                "Every setting, playlists, favourites, podcasts and where you got to, books and bookmarks, your mixes and alarm, plays counted, songs' words, and your music's details as looked up, kept in your Drive as \"" +
                    Backup.FILE_NAME + "\". Done by itself once a day, even with KueSounds closed. Not your sign-in, songs, books or covers.",
                14, K.Soft, lines = 6,
            )
            if (Backup.busy.isNotEmpty()) Words(Backup.busy, 15, K.Accent)
            if (Backup.problem.isNotEmpty()) Words(Backup.problem, 15, K.Accent, lines = 3)
            Spacer(Modifier.height(10.dp))
            if (Backup.busy.isEmpty()) {
                Button("Back up now", modifier = Modifier.fillMaxWidth()) { scope.launch { withContext(Dispatchers.IO) { runCatching { Backup.now() } } } }
                Spacer(Modifier.height(8.dp))
                // Bring back a backup: every copy the Drive still holds, by date and size (Google keeps the earlier ones
                // about 30 days), so a good one can be picked when a later one was made from a half-done library.
                var saved by remember { mutableStateOf<List<Backup.Saved>?>(null) }
                var listing by remember { mutableStateOf("") }
                var pick by remember { mutableStateOf<Backup.Saved?>(null) }
                Button(if (saved == null) "Bring back a backup" else "Hide the backups", main = false, modifier = Modifier.fillMaxWidth()) {
                    if (saved != null) { saved = null; pick = null }
                    else scope.launch {
                        listing = "Finding your backups…"
                        val got = withContext(Dispatchers.IO) { runCatching { Backup.versions() } }
                        listing = got.exceptionOrNull()?.let { "Couldn't list the backups: " + (it.message ?: it.javaClass.simpleName) }
                            ?: if (got.getOrNull().isNullOrEmpty()) "There is no backup in your Drive yet." else ""
                        saved = got.getOrNull()?.takeIf { it.isNotEmpty() }
                    }
                }
                if (listing.isNotEmpty()) Words(listing, 14, K.Accent, lines = 3)
                saved?.let { list ->
                    Words("Pick one. The biggest is usually the most complete.", 14, K.Soft, lines = 2)
                    val day = java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.UK)
                    for (b in list) {
                        val on = pick == b
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).nowMark(on)
                                .clickable { pick = b }.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Words(day.format(java.util.Date(b.at)), 15, if (on) K.Accent else K.Ink, bold = on, modifier = Modifier.weight(1f))
                            Words(String.format(java.util.Locale.UK, "%.1f MB", b.size / 1_048_576.0), 14, K.Soft)
                        }
                    }
                    pick?.let { b ->
                        Words("This puts that backup in place of this phone's settings, shows and music details, then KueSounds starts again.", 14, K.Soft, lines = 4)
                        Button("Yes, bring back " + day.format(java.util.Date(b.at)), modifier = Modifier.fillMaxWidth()) {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { Backup.restore(b.revision) }
                                if (ok) Backup.restart(context)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Control(glyph: Glyph, label: String, size: Dp, colour: Color, onClick: () -> Unit) {
        Box(Modifier.size(size).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
            Sign(glyph, size * 0.55f, colour)
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Settings

    /**
     * Fix your music files (Kevin, 26 November 2026): reading the Drive first, then 1 by name in the music catalogue,
     * 2 by sound, 3 the closest artist, 4 written to the files, and the final list of fixed and not fixed. A bar on
     * whatever is working. Extra details (kinds of music, dates, artist pictures) come after, on their own line.
     */
    @Composable
    private fun MusicSteps(view: Scanner.LibraryView, go: (Screen) -> Unit) {
        val data = Scanner.data
        val songs = data.tracks.size
        val read = data.tracks.count { it.tagged }
        val albums = view.albums.size
        val stage = Scanner.stage
        val running = Scanner.running
        val n = { x: Int -> String.format("%,d", x) }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // First, in one box: working or finished, and what (if anything) is left for you to do (Kevin, 26 November
            // 2026: "not knowing if the process is complete or what to do next").
            val leftNow = remember(data, view, running) { Scanner.left(view, data) }
            var showList by remember { mutableStateOf(false) }
            val notFixedNow = leftNow.songs
            val retrying = notFixedNow.count { (t, _) -> t.id in data.fixProblems && !Fixer.stuck(t, data) }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (running || Fixer.running) K.Raised else K.Page)
                    .border(1.dp, if (running || Fixer.running) K.Accent else K.Raised, RoundedCornerShape(14.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                when {
                    running || Fixer.running -> {
                        Words("Working. It carries on with the screen off.", 15, K.Accent, bold = true)
                    }
                    Scanner.waitingForWifi || Fixer.waitingForWifi -> Words("Paused: carries on when the phone is on Wi-Fi.", 15, K.Accent, bold = true)
                    else -> {
                        // Finished, condensed (Kevin, 6 December 2026: "condense and smarten up library tools ... check for
                        // repetition and duplication"): one heading with the round-again icon on it, then a row only for
                        // what has something in it, each with a count. The fixed count is on step 4, not here as well.
                        val at = Scanner.finishedAt
                        val left = leftNow.total
                        val toReview = remember(data) { Scanner.toReview(data) }
                        val answersWaiting = if (left > 0) remember(leftNow, AiSort.lastResult, AiSort.running) { AiSort.answersFor(ReviewUi.items(leftNow)).count { it.second != null } } else 0
                        val toWrite = remember(data, view) { view.matched.filter { Fixer.hasWork(it, data) }.flatMap { Fixer.toDo(it, data) } }
                        val coverless = remember(data, view) { view.albums.filter { Scanner.artFor(it) == null && !Scanner.keptBare(it) && Library.sortName(it.title) != Library.sortName(Library.UNKNOWN_ALBUM) } }
                        val low = remember(data, view, data.lowDone) { Library.lowQuality(view.songs).filter { it.id !in data.lowDone } }
                        val better = remember(data) { ReviewUi.betterHomeItems(data) }
                        var checking by remember { mutableStateOf(false) }
                        var sorting by remember { mutableStateOf(false) }
                        var looking by remember { mutableStateOf(false) }
                        var reviewing by remember { mutableStateOf(false) }
                        var coverList by remember { mutableStateOf(false) }
                        var lowList by remember { mutableStateOf(false) }
                        var betterOpen by remember { mutableStateOf(false) }
                        var writeList by remember { mutableStateOf(false) }
                        if (checking) ReviewUi.Review(ReviewUi.items(leftNow)) { checking = false }
                        if (sorting) AiSortPanel(ReviewUi.items(leftNow), onByHand = { sorting = false; checking = true }) { sorting = false }
                        if (looking) ReviewUi.AiAnswers(ReviewUi.items(leftNow)) { looking = false }
                        if (reviewing) ReviewUi.ReviewChanges(toReview) { reviewing = false }
                        if (coverList) NoCoverList(coverless) { coverList = false }
                        if (lowList) LowQualityList(low) { lowList = false }
                        if (betterOpen) BetterList(better) { betterOpen = false }
                        if (writeList) WriteList(view) { writeList = false }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Words(
                                Motion.rolling("Finished" + (if (at > 0) " " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK).format(java.util.Date(at)) else "")),
                                16, bold = true, modifier = Modifier.weight(1f),
                            )
                            // Every check run again, keeping what was done by hand (Kevin, 6 December 2026: "how to run all
                            // the checks again?"): an icon on the heading, not a row of its own.
                            IconCircle("Check everything again", 40.dp, icon = KueSettings.Icons.REFRESH) { Scanner.checkAllAgain() }
                        }
                        if (retrying > 0) FixRow(KueSettings.Icons.REFRESH, "Try again", "", n(retrying)) { Scanner.scan() }
                        // One place to fix the files, by hand or with AI (Kevin, 3 December 2026: "combine into 1 fix area").
                        if (left > 0) FixRow(KueSettings.Icons.FIX, "Fix these files", if (answersWaiting > 0) "AI answers to look over" else "By hand or with AI",
                            if (answersWaiting > 0) n(answersWaiting) else n(left), lit = true) { sorting = true }
                        if (left > 0) FixRow(KueSettings.Icons.VIEW_LIST, if (showList) "Hide the songs to fix" else "See the songs to fix", "") { showList = !showList }
                        // Waiting to be written: said here, listed at the top of the list (Kevin, 6 December 2026: "put songs
                        // to fix at top, just notify on previous screen").
                        if (toWrite.isNotEmpty()) FixRow(KueSettings.Icons.EDIT, "Ready to write", "Look first, or write them", n(toWrite.size), lit = true) { writeList = true }
                        if (toReview.isNotEmpty()) FixRow(KueSettings.Icons.BOX_TICK, "Review the changes", "Keep or undo", n(toReview.size)) { reviewing = true }
                        if (better.isNotEmpty()) FixRow(KueSettings.Icons.TICK, "Better albums found", "Before and after", n(better.size)) { betterOpen = true }
                        if (coverless.isNotEmpty()) FixRow(KueSettings.Icons.PHOTO, "Albums with no cover", "", n(coverless.size)) { coverList = true }
                        if (low.isNotEmpty()) FixRow(KueSettings.Icons.EQUALISER, "Below " + Library.LOW_KBPS + " kbps", "Worst first", n(low.size)) { lowList = true }
                        if (left > 0) when {
                            AiSort.running -> Words(AiSort.status, 14, K.Accent)
                            AiSort.lastResult.isNotEmpty() -> Words(AiSort.lastResult, 13, K.Soft)
                        }
                        val nothing = left == 0 && retrying == 0 && toWrite.isEmpty() && toReview.isEmpty() && better.isEmpty() && coverless.isEmpty()
                        if (nothing) {
                            // Said only when it is true: albums kept with no picture are counted, not hidden.
                            val bare = remember(data, view) { view.albums.count { Scanner.artFor(it) == null && it.tracks.all { t -> t.settled } } }
                            Words(if (bare == 0) "All right: names and covers." else "All right · " + count(bare, "album") + " kept with no picture", 14, K.Soft)
                        }
                        // Only while it looks, or when it found some (a "no covers there" line every time was noise).
                        CoverLook(showResult = Scanner.coverLookFound?.first?.let { it > 0 } == true)
                    }
                }
            }
            if (showList && leftNow.total > 0 && !running && !Fixer.running) FinalList(view, go)
            // The song count is on step 1 now; this shows only while the Drive is read.
            if (running && stage in 1..2) Doing(Scanner.status.ifBlank { "Reading your Drive" }, Scanner.progress)

            val singlesChecked = data.tracks.count { it.singleChecked }
            val nameDone = albums > 0 && view.lookedUp >= albums && singlesChecked >= songs
            // Each step's list, in a pop-up (Kevin, 27 November 2026: "need lists of match sound, closest artist etc").
            var listing by remember { mutableStateOf(0) }
            when (listing) {
                1 -> ReviewUi.SongList("Not found by name", remember(view, data) { Scanner.notFound(view, data).flatMap { it.tracks } }, "Every album was found by its name.") { listing = 0 }
                2 -> ReviewUi.SongList("Named by their sound", remember(data) { data.tracks.filter { it.id in data.soundMatched } }, "No songs named by their sound yet.") { listing = 0 }
                3 -> ReviewUi.SongList("Given their closest artist", remember(data) { data.tracks.filter { it.id in data.artistSwept } }, "No songs given their closest artist yet.") { listing = 0 }
                4 -> WriteList(view) { listing = 0 }
            }
            Step(
                1, "Match by name", state = if (stage == 3) NOW else if (nameDone) DONE else WAITING, onTap = { listing = 1 },
                progress = n(songs) + " songs" + (if (read < songs) " (" + n(read) + " read)" else "") + " · " +
                    (if (view.lookedUp >= albums) n(albums) + " albums" else n(view.lookedUp) + " of " + n(albums) + " albums") + " · " + n(view.withCover) + " with a cover" +
                    (if (!running && albums > view.lookedUp) "\nThe music catalogue didn't answer for " + n(albums - view.lookedUp) + ". Asked again at the next look." else "") +
                    (if (!running && Scanner.problem.isNotEmpty()) "\n" + Scanner.problem else ""),
            )

            val missed = remember(view, data) { Scanner.notFound(view, data).flatMap { it.tracks } }
            val soundTodo = remember(missed, data) {
                (missed + data.tracks.filter { Library.sortName(it.artist) == Library.sortName(Library.UNKNOWN_ARTIST) || it.artist.isBlank() }).distinctBy { it.id }
            }
            val listened = soundTodo.count { it.id in data.soundChecked }
            Step(
                2, "Match by sound", state = if (stage == 4) NOW else if (nameDone && listened >= soundTodo.size) DONE else WAITING, onTap = { listing = 2 },
                progress = count(data.soundMatched.size, "song") + " named" +
                    (if (listened < soundTodo.size) " · " + n(listened) + " of " + n(soundTodo.size) + " listened to" else "") +
                    (if (!running && Scanner.waitingForWifi) "\nCarries on when the phone is on Wi-Fi." else ""),
            )

            val artistTodo = missed.count { it.id !in data.artistSwept && it.id in data.soundChecked && Library.sortName(it.artist) != Library.sortName(Library.UNKNOWN_ARTIST) }
            Step(
                3, "Closest artist", state = if (stage == 5) NOW else if (nameDone && listened >= soundTodo.size && artistTodo == 0) DONE else WAITING, onTap = { listing = 3 },
                progress = count(data.artistSwept.size, "song") + " given one" + (if (artistTodo > 0) " · " + n(artistTodo) + " to do" else ""),
            )

            val leftToWrite = view.leftToFix
            Step(
                4, "Write to the files", state = if (Fixer.running) NOW else if (view.matched.isNotEmpty() && leftToWrite == 0) DONE else WAITING, onTap = { listing = 4 },
                progress = n(remember(data) { data.tracks.count { (it.fixed && it.fixedFully) || it.settled } }) + " written",
                working = Fixer.running, doing = Fixer.status, fraction = Fixer.progress,
            )
            Column(Modifier.padding(start = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { FixPanel(view) }

            // Extra details, after the steps.
            val withFacts = view.albums.count { it.key in data.facts }
            val matchedAlbums = view.albums.count { it.key in data.releases }
            if (running && stage == 6) Doing(Scanner.status.ifBlank { "Adding genres, dates and artist pictures" }, Scanner.progress)
            else if (matchedAlbums > 0 && withFacts < matchedAlbums) Words("Genres and dates: " + n(withFacts) + " of " + n(matchedAlbums) + " albums", 14, K.Soft)
            // Said once, in the box at the top (it was said there and again here).
            if (running && !KueApp.mayRunLocked(LocalContext.current)) Words("Carries on in the background once the phone lets it: see Notifications.", 13, K.Soft)
        }
    }

    /** Something working: a spinner, what it is doing, how far as a number and a bar. */
    @Composable
    private fun Doing(text: String, fraction: Float) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(color = K.Accent, strokeWidth = 3.dp, modifier = Modifier.size(22.dp))
                Words(text, 14, K.Accent, modifier = Modifier.weight(1f))
                if (fraction >= 0f) Words((fraction * 100).toInt().toString() + "%", 16, K.Accent, bold = true)
            }
            if (fraction >= 0f) androidx.compose.material3.LinearProgressIndicator(
                progress = { fraction }, color = K.Accent, trackColor = K.Page, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
        }
    }

    /** A list of albums in a box: tapping one opens it. */
    @Composable
    private fun AlbumListBox(title: String, below: String, albums: List<Album>, onClose: () -> Unit, action: Pair<String, () -> Unit>? = null, onPick: (Album) -> Unit) {
        Dialog(onDismissRequest = onClose) { Ui.Grab {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(K.Page).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Words(title, 19, bold = true, lines = 2)
                Words(below, 14, K.Soft, lines = 3)
                if (action != null) Button(action.first, icon = KueSettings.Icons.EQUALISER, modifier = Modifier.fillMaxWidth(), onClick = action.second)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(albums, key = { it.key }) { al ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(al) }.padding(vertical = 8.dp, horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Cover(Scanner.artFor(al), Modifier.size(44.dp), corner = 8.dp, glyphSize = 20.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Words(al.title, 15, bold = true)
                                Words(al.artist + " · " + count(al.tracks.size, "song"), 13, K.Soft)
                            }
                        }
                    }
                }
                Button("Close", main = false, icon = KueSettings.Icons.CROSS, modifier = Modifier.fillMaxWidth(), onClick = onClose)
            }
        } }
    }

    private const val DONE = 2
    private const val NOW = 1
    private const val WAITING = 0

    /**
     * One line in Fix your music files' list, laid out like the steps under it (Kevin, 5 December 2026: "give as a list
     * like"): a round icon, a bold name, a line under it, how many in a yellow tag, and an arrow.
     */
    @Composable
    private fun FixRow(icon: String, name: String, below: String, count: String = "", lit: Boolean = false, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = name, onClick = onClick).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.padding(start = 5.dp).size(28.dp).clip(CircleShape).background(if (lit) K.Accent else K.Raised), contentAlignment = Alignment.Center) {
                KueSettings.Icon(icon, 16.dp, if (lit) K.Page else K.Ink, SongIcons.lineFor(icon, 2f))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Words(name, 16, bold = true)
                if (below.isNotEmpty()) Words(below, 14, K.Soft)
            }
            if (count.isNotEmpty()) Box(Modifier.clip(RoundedCornerShape(10.dp)).background(K.Accent).padding(horizontal = 8.dp, vertical = 2.dp)) { Words(count, 13, K.Page, bold = true) }
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
        }
    }

    /** One step: its number (a tick once done), its name, how far it has got, and the bar while it works. */
    @Composable
    private fun Step(
        number: Int, name: String, state: Int, progress: String,
        working: Boolean = state == NOW && Scanner.running, doing: String = Scanner.status, fraction: Float = Scanner.progress,
        onTap: (() -> Unit)? = null,
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).then(if (onTap != null) Modifier.clickable(onClickLabel = "See the list", onClick = onTap) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The step at work has a ring round its number that fills as it goes (motion 11, Kevin 2 December 2026).
            val ringShare = if (working && fraction >= 0f) Motion.grown(fraction) else -1f
            // Room round the number for the ring, so the row's rounded edge doesn't cut it.
            Box(
                Modifier.padding(5.dp).size(28.dp).drawBehind {
                    if (ringShare >= 0f) {
                        val wide = 3.dp.toPx()
                        val r = size.minDimension / 2f + wide
                        val topLeft = androidx.compose.ui.geometry.Offset(center.x - r, center.y - r)
                        val box = androidx.compose.ui.geometry.Size(r * 2f, r * 2f)
                        drawArc(K.Raised, 0f, 360f, false, topLeft, box, style = androidx.compose.ui.graphics.drawscope.Stroke(wide))
                        drawArc(K.Accent, -90f, 360f * ringShare, false, topLeft, box, style = androidx.compose.ui.graphics.drawscope.Stroke(wide, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                    }
                },
            ) {
                Box(
                    Modifier.size(28.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(if (state == WAITING) K.Page else K.Accent),
                    contentAlignment = Alignment.Center,
                ) {
                    // A finished step's tick draws itself (motion library no. 60, Kevin 2 December 2026).
                    if (state == DONE) Motion.DrawnTick(18.dp, K.Page, 2.6.dp) else Words(number.toString(), 14, if (state == WAITING) K.Soft else K.Page, bold = true)
                }
            }
            Column(Modifier.weight(1f).padding(end = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Words(name + when (state) { DONE -> " · done"; NOW -> " · now"; else -> "" }, 16, if (state == NOW) K.Accent else K.Ink, bold = true)
                if (progress.isNotEmpty()) Words(Motion.rolling(progress), 14, if (state == NOW) K.Accent else K.Ink)
                if (working) Doing(doing.removePrefix("Fixing files · ").ifBlank { "Working…" }, fraction)
            }
            if (onTap != null) KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
        }
    }


    /** Every Kue app's settings in the same eight groups (see KueSettings). One group open at a time. */
    internal val look get() = KueSettings.Look(
        page = K.Page, panel = K.Panel, raised = K.Raised, accent = K.Accent, onAccent = K.Page, ink = K.Ink,
        soft = { K.Soft }, font = K.Poppins,
    )

    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val settingsPlaces = listOf(
        KueSettings.Place("account", "Account", null, "Google account"),
        KueSettings.Place("account", "Account", null, "Sign-in and password"),
        KueSettings.Place("account", "Account", "Where things come from", "Each account, what was found and any problem"),
        KueSettings.Place("account", "Account", "Other Google accounts", "Add another Google account"),
        KueSettings.Place("account", "Account", "Other cloud accounts", "Nextcloud, pCloud, Koofr, storage boxes (WebDAV)"),
        KueSettings.Place("account", "Account", "Dropbox", "Add a Dropbox account"),
        KueSettings.Place("account", "Account", "OneDrive", "Add a OneDrive account"),
        KueSettings.Place("account", "Account", "Spotify", "Spotify Client ID"),
        KueSettings.Place("account", "Account", "AcoustID", "AcoustID key"),
        KueSettings.Place("account", "Account", "Discogs", "Discogs key for covers"),
        KueSettings.Place("account", "Account", "AI key", "AI key for Fix with AI (Google or OpenRouter)"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Match by name"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Match by sound, like Shazam"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Closest artist"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Write to the files"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Covers"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Not fixed"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Look for new music"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Find and write the genres"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Find duplicate songs"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Start the library again"),
        KueSettings.Place("app", "Music and playback", "Playback", "Cast to a TV or speaker"),
        KueSettings.Place("app", "Music and playback", "Sync and downloads", "Sync every"),
        KueSettings.Place("app", "Music and playback", "Sync and downloads", "Download what my other devices download"),
        KueSettings.Place("app", "Music and playback", "Sync and downloads", "Download only on Wi-Fi"),
        KueSettings.Place("privacy", "Privacy and storage", "Space on this phone", "Light downloads"),
        KueSettings.Place("app", "Music and playback", "Playback", "Play over mobile data"),
        KueSettings.Place("app", "Music and playback", "Playback", "Carry on long songs where you left off"),
        KueSettings.Place("app", "Music and playback", "Playback", "Go back on playing again"),
        KueSettings.Place("app", "Music and playback", "Playback", "Sleep timer fades over"),
        KueSettings.Place("app", "Music and playback", "Playback", "Your own sleep time"),
        KueSettings.Place("app", "Music and playback", "Playback", "Karaoke"),
        KueSettings.Place("app", "Music and playback", "Sound profiles", "Follow the genre"),
        KueSettings.Place("app", "Music and playback", "Playback", "Remember shuffle"),
        KueSettings.Place("app", "Music and playback", "Playback", "Pause for other apps and calls"),
        KueSettings.Place("app", "Music and playback", "Playback", "Play when headphones are plugged in"),
        KueSettings.Place("app", "Music and playback", "Playback", "Play when Bluetooth connects"),
        KueSettings.Place("app", "Music and playback", "Playback", "Volume in KueSounds"),
        KueSettings.Place("app", "Music and playback", "Playback", "Even loudness"),
        KueSettings.Place("app", "Music and playback", "Playback", "Songs kept to play again"),
        KueSettings.Place("look", "Look and feel", null, "Black background"),
        KueSettings.Place("look", "Look and feel", null, "Lock to portrait"),
        KueSettings.Place("look", "Look and feel", null, "Glass look"),
        KueSettings.Place("look", "Look and feel", null, "Large covers across"),
        KueSettings.Place("look", "Look and feel", null, "Opens on"),
        KueSettings.Place("look", "Look and feel", null, "Parts shown under Music"),
        KueSettings.Place("app", "Music and playback", "Sound profiles", "Equaliser for music"),
        KueSettings.Place("app", "Music and playback", "Sound profiles", "Bass, surround and louder for music"),
        KueSettings.Place("app", "Music and playback", "Sound profiles", "Equaliser for podcasts and radio"),
        KueSettings.Place("app", "Music and playback", "Sound profiles", "Skip silences in podcasts"),
        KueSettings.Place("look", "Look and feel", null, "Text size"),
        KueSettings.Place("look", "Look and feel", null, "Stronger contrast"),
        KueSettings.Place("notices", "Notifications", null, "Progress in the pull-down"),
        KueSettings.Place("backup", "Backup and sync", "Backup", "Back up now"),
        KueSettings.Place("backup", "Backup and sync", "Backup", "Bring back a backup"),
        KueSettings.Place("backup", "Backup and sync", "Favourites", "Favourites synced with the Drive"),
        KueSettings.Place("backup", "Backup and sync", "Keep on this device", "Keep all my music on this device"),
        KueSettings.Place("backup", "Backup and sync", "Keep on this device", "Keep favourites and playlists on this device"),
        KueSettings.Place("privacy", "Privacy and storage", "Space on this phone", "Songs saved to the phone"),
        KueSettings.Place("privacy", "Privacy and storage", "Space on this phone", "Saved songs kept small"),
        KueSettings.Place("privacy", "Privacy and storage", "Space on this phone", "Room for saved songs"),
        KueSettings.Place("privacy", "Privacy and storage", "What leaves this phone", "What leaves this phone"),
        KueSettings.Place("privacy", "Privacy and storage", null, "Device permissions"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Auto fix files"),
        KueSettings.Place("app", "Music and playback", "Library tools", "Use mobile data"),
        KueSettings.Place("kue", "Your Kue apps", null, "KueTV"),
        KueSettings.Place("kue", "Your Kue apps", null, "KueVault"),
        KueSettings.Place("help", "Help and about", "Version and updates", "Version"),
        KueSettings.Place("help", "Help and about", "Version and updates", "Check for updates"),
        KueSettings.Place("help", "Help and about", "Version and updates", "Show the welcome screen"),
        KueSettings.Place("help", "Help and about", "Report for Claude", "Copy report for Claude"),
    )

    @Composable
    private fun Settings(back: () -> Unit, go: (Screen) -> Unit) {
        val data = Scanner.data
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val askedFor = remember { settingsAt.also { settingsAt = null } }
        // Every group closed when Settings opens (Kevin, 1 December 2026: "closed on start up"), unless a screen sent him
        // to one part of it.
        var open by rememberSaveable { mutableStateOf(askedFor?.substringBefore('|') ?: "") }
        val toggle = { id: String -> open = if (open == id) "" else id }
        val stamp = { at: Long -> java.text.SimpleDateFormat("HH:mm, d MMM", java.util.Locale.UK).format(java.util.Date(at)) }
        // Sections inside a group fold away too (Kevin, 25 November 2026); Search all settings opens the right one.
        var sections by rememberSaveable { mutableStateOf(askedFor?.let { "\n" + it } ?: "") }
        // One open section a line. Not "|" between them: a section's own id has a "|" in it ("app|Library tools"),
        // so split on "|" no section ever counted as open and none could be opened (Kevin, 25 November 2026).
        val sectionOpen = { id: String -> id in sections.split("\n") }
        // One section open at a time: opening one closes the other (Kevin, 27 November 2026).
        val flip = { id: String -> sections = if (sectionOpen(id)) "" else "\n" + id }
        var query by rememberSaveable { mutableStateOf("") }
        // The search box shows only once the search icon is tapped (Kevin, 29 November 2026).
        var searching by rememberSaveable { mutableStateOf(false) }
        val scroll = androidx.compose.foundation.rememberScrollState()
        // The phone's Back goes back one step (Kevin, 27 November 2026): the search, then the last section opened, then
        // the open group, then out of Settings.
        BackHandler(enabled = searching || query.isNotBlank() || sections.isNotBlank() || open.isNotEmpty()) {
            when {
                searching || query.isNotBlank() -> { query = ""; searching = false }
                sections.isNotBlank() -> sections = sections.split("\n").filter { it.isNotBlank() }.dropLast(1).joinToString("\n") { it }.let { if (it.isEmpty()) "" else "\n" + it }
                else -> open = ""
            }
        }
        Column(Modifier.fillMaxSize().pullToClose(back).verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The standard header for every page in every Kue app (Kevin, 6 December 2026: "reduce the height of the header
            // bar in settings ... make that the standard"): the handle strip and one title line, KueSettings.HEADER tall.
            PageTop("Settings", "", back) { KueSettings.SearchButton(searching, look) { searching = !searching; if (!searching) query = "" } }
            if (searching) KueSettings.Search(query, settingsPlaces, look, { query = it }, focus = true) { p ->
                query = ""
                searching = false
                open = p.group
                if (p.section != null && !sectionOpen(p.group + "|" + p.section)) flip(p.group + "|" + p.section)
            }

            // 1. Account
            // Sign-ins and keys for outside services live here, apart from the everyday settings (Kevin, 26 November 2026).
            KueSettings.Group(KueSettings.Icons.ACCOUNT, "Account", Google.email.ifBlank { "Signed in" }, open == "account", look, { toggle("account") }) {
                KueSettings.Fact("Google account", Google.email.ifBlank { "Signed in" }, look)
                KueSettings.Note("Your password and sign-in are kept by Google, not KueSounds.", look)
                // Where everything comes from (Kevin, 8 December 2026: "can't see the accounts it's pulling from and what
                // it's missing"): each account and part, how many were found the last time, when, and any problem.
                KueSettings.Section("Where things come from", sectionOpen("account|Where things come from"), look, { flip("account|Where things come from") }) {
                    val list = Sources.results
                    if (list.isEmpty()) Words("Nothing looked through yet. It fills in after the next look for music, books or podcasts.", 13, K.Soft, lines = 3)
                    val partWords = mapOf("music" to "songs", "books" to "books", "podcasts" to "shows")
                    for ((where, rows) in list.groupBy { it.where }) {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(K.Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Words(where, 14, bold = true)
                            // An account Google wants signed in to again: one tap to do it.
                            val who = where.removePrefix("Google: ")
                            if (where.startsWith("Google: ") && who in Google.otherAccounts() && rows.any { it.problem.isNotEmpty() }) {
                                Button("Sign in to this account again", modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Google.askAgain?.invoke(who) }
                            }
                            for (r in rows) {
                                val whenWords = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.UK).format(java.util.Date(r.at))
                                if (r.problem.isNotEmpty()) Words(r.part.replaceFirstChar { it.uppercase() } + ": couldn't be read (" + r.problem.take(120) + ") · " + whenWords, 12, K.Accent, lines = 3)
                                else Words(r.part.replaceFirstChar { it.uppercase() } + ": " + String.format("%,d", r.found) + " " + (partWords[r.part] ?: "") + " found · " + whenWords, 12, K.Soft)
                            }
                        }
                    }
                    val lookScope = rememberCoroutineScope()
                    Button("Look through every account again", main = false, modifier = Modifier.fillMaxWidth()) {
                        Scanner.scan()
                        lookScope.launch(Dispatchers.IO) { runCatching { Books.findInDrive() }; runCatching { Podcasts.refresh() } }
                    }
                }
                // Other Google accounts, each for the parts ticked for it (Books for now), read only.
                KueSettings.Section("Other Google accounts", sectionOpen("account|Other Google accounts"), look, { flip("account|Other Google accounts") }) {
                    @Suppress("UNUSED_VARIABLE") val seenAccounts = Google.changes
                    Words("Other Google accounts' Drives, each for the parts you tick: Music, Books, Podcasts. KueSounds only reads them.", 13, K.Soft, lines = 3)
                    for (who in Google.otherAccounts()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Words(who, 15, bold = true)
                                val parts = Google.PARTS.filter { it.first in Google.partsOf(who) }.joinToString(", ") { it.second }
                                Words(if (parts.isEmpty()) "Not used for anything" else "Used for " + parts, 12, K.Soft)
                            }
                            IconCircle("Take this account off", 40.dp, icon = KueSettings.Icons.BIN) { Google.removeOther(who) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((key, label) in Google.PARTS) {
                                val on = key in Google.partsOf(who)
                                KueSettings.SubChip(label, on, look) {
                                    Google.setParts(who, if (on) Google.partsOf(who) - key else Google.partsOf(who) + key)
                                    if (on) Google.forgetFiles(who, key)
                                    // That part is looked through again straight away, with the account or without it.
                                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                                        runCatching {
                                            when (key) {
                                                "music" -> Scanner.scan()
                                                "books" -> Books.findInDrive()
                                                else -> { Podcasts.fromDrive() }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Button("Add another Google account", modifier = Modifier.fillMaxWidth()) { Google.askAdd?.invoke("") }
                    if (Google.otherAccounts().isNotEmpty()) Words("Tick what each account is for. Its music, books or podcasts are then found and listed with the rest.", 12, K.Soft, lines = 2)
                    if (Google.otherProblem.isNotEmpty()) Words(Google.otherProblem, 13, K.Accent, lines = 4)
                }
                // OneDrive accounts, home and work or school, for whoever uses KueSounds (8 December 2026).
                KueSettings.Section("OneDrive", sectionOpen("account|OneDrive"), look, { flip("account|OneDrive") }) {
                    @Suppress("UNUSED_VARIABLE") val seenOneDrive = Odr.changes
                    Words("OneDrive accounts, home or work, each for the parts you tick. KueSounds only reads them.", 13, K.Soft, lines = 2)
                    for (a in Odr.accounts()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Words(a.label, 15, bold = true, modifier = Modifier.weight(1f))
                            IconCircle("Take this account off", 40.dp, icon = KueSettings.Icons.BIN) { Odr.remove(a.id) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((key, label) in Google.PARTS) {
                                val on = key in a.parts
                                KueSettings.SubChip(label, on, look) {
                                    Odr.setParts(a.id, if (on) a.parts - key else a.parts + key)
                                    if (on) Odr.forgetPart(a.id, key)
                                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                                        runCatching {
                                            when (key) {
                                                "music" -> Scanner.scan()
                                                "books" -> Books.findInDrive()
                                                else -> { Podcasts.fromDrive() }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val ctxO = LocalContext.current
                    Button("Add a OneDrive account", modifier = Modifier.fillMaxWidth()) { Odr.start(ctxO) }
                    if (Odr.accounts().isNotEmpty()) Words("Tick what each account is for.", 12, K.Soft)
                    if (Odr.problem.isNotEmpty()) Words(Odr.problem, 13, K.Accent, lines = 4)
                }
                // Dropbox accounts, for whoever uses KueSounds (8 December 2026).
                KueSettings.Section("Dropbox", sectionOpen("account|Dropbox"), look, { flip("account|Dropbox") }) {
                    @Suppress("UNUSED_VARIABLE") val seenDropbox = Dbx.changes
                    Words("Dropbox accounts, each for the parts you tick. KueSounds only reads them.", 13, K.Soft, lines = 2)
                    for (a in Dbx.accounts()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Words(a.label, 15, bold = true, modifier = Modifier.weight(1f))
                            IconCircle("Take this account off", 40.dp, icon = KueSettings.Icons.BIN) { Dbx.remove(a.id) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((key, label) in Google.PARTS) {
                                val on = key in a.parts
                                KueSettings.SubChip(label, on, look) {
                                    Dbx.setParts(a.id, if (on) a.parts - key else a.parts + key)
                                    if (on) Dbx.forgetPart(a.id, key)
                                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                                        runCatching {
                                            when (key) {
                                                "music" -> Scanner.scan()
                                                "books" -> Books.findInDrive()
                                                else -> { Podcasts.fromDrive() }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    val ctxD = LocalContext.current
                    Button("Add a Dropbox account", modifier = Modifier.fillMaxWidth()) { Dbx.start(ctxD) }
                    if (Dbx.accounts().isNotEmpty()) Words("Tick what each account is for.", 12, K.Soft)
                    if (Dbx.problem.isNotEmpty()) Words(Dbx.problem, 13, K.Accent, lines = 4)
                }
                // Other cloud accounts reached by WebDAV, for whoever uses KueSounds (8 December 2026).
                KueSettings.Section("Other cloud accounts", sectionOpen("account|Other cloud accounts"), look, { flip("account|Other cloud accounts") }) {
                    @Suppress("UNUSED_VARIABLE") val seenClouds = Dav.changes
                    Words("Nextcloud, ownCloud, pCloud, Koofr, Yandex Disk, a Synology, QNAP or WD storage box, or any other WebDAV address. KueSounds only reads them; the password stays on this phone.", 13, K.Soft, lines = 4)
                    for (a in Dav.accounts()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Words(a.label, 15, bold = true)
                                Words(a.user + " · " + a.base, 12, K.Soft, lines = 2)
                            }
                            IconCircle("Take this account off", 40.dp, icon = KueSettings.Icons.BIN) { Dav.remove(a.id) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((key, label) in Google.PARTS) {
                                val on = key in a.parts
                                KueSettings.SubChip(label, on, look) {
                                    Dav.setParts(a.id, if (on) a.parts - key else a.parts + key)
                                    if (on) Dav.forgetPart(a.id, key)
                                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                                        runCatching {
                                            when (key) {
                                                "music" -> Scanner.scan()
                                                "books" -> Books.findInDrive()
                                                else -> { Podcasts.fromDrive() }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    var davName by remember { mutableStateOf("") }
                    var davAddress by remember { mutableStateOf("") }
                    var davUser by remember { mutableStateOf("") }
                    var davPass by remember { mutableStateOf("") }
                    var davSaid by remember { mutableStateOf("") }
                    var davBusy by remember { mutableStateOf(false) }
                    val davScope = rememberCoroutineScope()
                    Words("Add one: its WebDAV address, from the service's own settings", 13, K.Soft, lines = 2)
                    EditField(davAddress) { davAddress = it }
                    Words("Name", 13, K.Soft)
                    EditField(davUser) { davUser = it }
                    Words("Password (an app password where the service offers one)", 13, K.Soft, lines = 2)
                    EditField(davPass, secret = true) { davPass = it }
                    Words("What to call it (optional)", 13, K.Soft)
                    EditField(davName) { davName = it }
                    Button(if (davBusy) "Checking…" else "Add this account", modifier = Modifier.fillMaxWidth()) {
                        if (davBusy) return@Button
                        davBusy = true
                        davScope.launch {
                            davSaid = withContext(Dispatchers.IO) { Dav.add(davName, davAddress, davUser, davPass) }
                            davBusy = false
                            if (davSaid.isEmpty()) { davSaid = "Added. Now tick what it's for."; davAddress = ""; davUser = ""; davPass = ""; davName = "" }
                        }
                    }
                    if (davSaid.isNotEmpty()) Words(davSaid, 13, K.Accent, lines = 4)
                }
                KueSettings.Section("Spotify", sectionOpen("account|Spotify"), look, { flip("account|Spotify") }) {
                    var spotifyId by remember { mutableStateOf(SpotifyLink.clientId()) }
                    Words("Spotify Client ID", 13, K.Soft)
                    EditField(spotifyId) { spotifyId = it.trim(); SpotifyLink.clientId(spotifyId) }
                    KueSettings.Note(
                        "Made once on developer.spotify.com/dashboard: Create app, tick Android, Redirect URI " + SpotifyLink.REDIRECT +
                            ", Android package art.kquinn.kuesounds, SHA1 17:05:AF:FC:99:35:B9:25:31:9E:4C:10:54:85:A8:99:C9:69:29:2B. " +
                            "Spotify allows 5 people per key, added under User Management. Anyone can use Find in Spotify with no key.",
                        look,
                    )
                }
                KueSettings.Section("AI key", sectionOpen("account|AI key"), look, { flip("account|AI key") }) {
                    var key by remember { mutableStateOf(AiSort.key) }
                    Words("A Google or OpenRouter key, for Fix with AI in Fix your music files. Free. Optional.", 13, K.Soft)
                    EditField(key) { key = it.trim(); AiSort.key = key }
                    Words(
                        when {
                            key.isBlank() -> "No key."
                            AiSort.whose(key).isEmpty() -> "That isn't a Google or OpenRouter key."
                            else -> AiSort.whose(key) + " key saved, on this phone only."
                        }, 13, K.Soft,
                    )
                }
                // Discogs answers 401 without a key (Kevin's report, 2 December 2026): each person's own free key.
                KueSettings.Section("Discogs", sectionOpen("account|Discogs"), look, { flip("account|Discogs") }) {
                    var key by remember { mutableStateOf(PlayPrefs.discogsToken) }
                    val ctxDiscogs = LocalContext.current
                    Words("Discogs key: finds covers and first releases that Apple and Deezer don't have. Free.", 13, K.Soft)
                    EditField(key) { key = it.trim(); PlayPrefs.discogsToken = key }
                    Words(
                        when {
                            key.isNotBlank() -> "Key saved, on this phone only."
                            Covers.discogsNeedsKey -> "Discogs is turning KueSounds away without a key."
                            else -> "No key."
                        }, 13, if (key.isBlank() && Covers.discogsNeedsKey) K.Accent else K.Soft,
                    )
                    KueSettings.Note("Get one: sign in at discogs.com, then Settings › Developers › Generate new token. Copy it and paste it here.", look)
                    if (key.isBlank()) Button("Open Discogs to get a key", main = false, icon = KueSettings.Icons.WEB, modifier = Modifier.fillMaxWidth()) {
                        runCatching { ctxDiscogs.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.discogs.com/settings/developers")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                }
                KueSettings.Section("AcoustID", sectionOpen("account|AcoustID"), look, { flip("account|AcoustID") }) {
                    var key by remember { mutableStateOf(SoundMatch.key) }
                    Words("AcoustID key: a second song database for matching by sound, after Shazam. Optional.", 13, K.Soft)
                    EditField(key) { key = it.trim(); SoundMatch.key = key }
                    Words(if (key.isBlank()) "No key: Shazam only." else "Key saved.", 13, K.Soft)
                }
            }

            // 2. KueSounds itself
            val view = Scanner.view
            // Albums still with no cover count as not fixed, the same albums the "Albums with no cover" button lists
            // (Kevin, 4 December 2026: "All fixed" shown with 31 albums with no cover: "Not all fixed").
            // Counted as the Albums with no cover list counts: albums left as they are by hand are not (Kevin, 6 December
            // 2026: "6 albums with no cover" over "6 albums kept as they are, with no picture").
            val noCoverCount = remember(data, view) { view.albums.count { Scanner.artFor(it) == null && !Scanner.keptBare(it) && Library.sortName(it.title) != Library.sortName(Library.UNKNOWN_ALBUM) } }
            KueSettings.Group(
                // Named for what is in it: fixing the files, library tools, playback, sound profiles, sync (Kevin, 1
                // December 2026: "KueSounds" didn't say what the section does).
                KueSettings.Icons.MUSIC, "Music and playback",
                count(data.tracks.size, "song") + " · " + when {
                    view.leftToFix > 0 || noCoverCount == 0 -> String.format("%,d", view.leftToFix) + " to fix"
                    else -> String.format("%,d", noCoverCount) + " with no cover"
                },
                open == "app", look, { toggle("app") },
            ) {
                // What is happening shows on the closed section (Kevin, 26 November 2026: steps 1 to 4).
                val notFixedCount = remember(data, view, Scanner.running) { Scanner.left(view, data).total }
                val fixNote = when {
                    Scanner.running -> when (Scanner.stage) { 1, 2 -> "Reading your Drive"; 3 -> "Step 1 of 4"; 4 -> "Step 2 of 4"; 5 -> "Step 3 of 4"; 7 -> "Step 4 of 4"; else -> "Extra details" }
                    Fixer.running -> "Step 4 of 4"
                    view.leftToFix > 0 -> String.format("%,d", view.leftToFix) + " albums to write"
                    notFixedCount > 0 -> String.format("%,d", notFixedCount) + " not fixed"
                    noCoverCount > 0 -> String.format("%,d", noCoverCount) + if (noCoverCount == 1) " album with no cover" else " albums with no cover"
                    view.matched.isNotEmpty() -> "All fixed"
                    else -> ""
                }
                // Its counts roll to their new figures (motion 7, Kevin 2 December 2026).
                // Every library tool in one place, fixing the files first (Kevin, 6 December 2026: "all library tools";
                // before, 27 November 2026, Fix your music files was its own section).
                KueSettings.Section("Library tools", sectionOpen("app|Library tools"), look, { flip("app|Library tools") }, note = Motion.rolling(fixNote)) {
                    // The two switches on the page again (Kevin, 6 December 2026, on the sheet behind a gear: "this don't work,
                    // revert").
                    Words("Fix your music files", 16, bold = true, modifier = Modifier.fillMaxWidth(), centre = true)
                            var auto by remember { mutableStateOf(PlayPrefs.autoFix) }
                            // Named by Kevin (5 December 2026, marked on a screenshot: "AUTO FIX FILES").
                            KueSettings.Toggle("Auto fix files", if (auto) "What KueSounds finds is written into your files as it goes." else "Nothing is written until you choose it: Check by hand, or tick the AI's answers.", auto, look) { auto = it; PlayPrefs.autoFix = it }
                            var mobile by remember { mutableStateOf(PlayPrefs.fixOnMobile) }
                            KueSettings.Toggle(
                                "Use mobile data",
                                if (mobile) "Fixing files, matching by sound and finding singles go ahead away from Wi-Fi. Fixing a song moves the whole song down and back up."
                                else "Fixing files, matching by sound and finding singles wait for Wi-Fi.",
                                mobile, look,
                            ) { mobile = it; PlayPrefs.fixOnMobile = it }
                    MusicSteps(view, go)
                    Words("More tools", 16, bold = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), centre = true)
                    if (!Scanner.running) FixRow(KueSettings.Icons.SEARCH, "Look for new music", "") { Scanner.scan() }
                    GenreTool()
                    var dupes by remember { mutableStateOf(false) }
                    FixRow(KueSettings.Icons.VIEW_LIST, "Find duplicate songs", "") { dupes = true }
                    if (dupes) DuplicatesBox(go) { dupes = false }
                    // CloudPlayer's "library cleanup" and "reset": starts the whole library again from the Drive, keeping
                    // favourites, playlists and saved songs.
                    // Can't be taken back, so it is held, not tapped (motion library no. 48, Kevin 2 December 2026).
                    if (!Scanner.running && !Fixer.running) {
                        Motion.HoldButton("Hold to start the library again") { Scanner.startAgain() }
                        Words("Reads everything again from your Drive (hours). Favourites, playlists and downloads stay.", 13, K.Soft)
                    }
                }
                // How songs play (Kevin, 25 November 2026: CloudPlayer's settings as the least).
                @Suppress("UNUSED_VARIABLE") val seenPrefs = PlayPrefs.changes
                KueSettings.Section("Playback", sectionOpen("app|Playback"), look, { flip("app|Playback") }) {
                    // Cast to a TV or speaker (Kevin, 30 November 2026: "the link to cast TV can go in settings").
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(K.Raised).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Words("Cast to a TV or speaker", 15, bold = true)
                            Words("On the same Wi-Fi. Tap the cast button, then pick one. It's on the player too.", 13, K.Soft, lines = 3)
                        }
                        Spacer(Modifier.width(10.dp))
                        CastButton(44.dp)
                    }
                    KueSettings.Toggle("Play over mobile data", "Off: away from Wi-Fi only songs kept on this device play, so no data is used.", PlayPrefs.mobileData, look) { PlayPrefs.mobileData = it }
                    KueSettings.Toggle("Carry on long songs where you left off", "Songs of " + PlayPrefs.keepPlaceMinutes + " minutes or more (mixes, live sets) start where they were left.", PlayPrefs.keepPlace, look) { PlayPrefs.keepPlace = it }
                    if (PlayPrefs.keepPlace) KueSettings.Choices("Long means", listOf("5 min", "10 min", "20 min", "30 min"), listOf(5, 10, 20, 30).indexOf(PlayPrefs.keepPlaceMinutes).coerceAtLeast(0), look) { PlayPrefs.keepPlaceMinutes = listOf(5, 10, 20, 30)[it] }
                    KueSettings.Toggle("Karaoke", "The song's words move up over its cover as it plays.", PlayPrefs.lyricsOnCover, look) { PlayPrefs.lyricsOnCover = it }
                    KueSettings.Toggle("Remember shuffle", "Shuffle stays on or off from one time to the next.", PlayPrefs.rememberShuffle, look) { PlayPrefs.rememberShuffle = it }
                    KueSettings.Toggle("Pause for other apps and calls", "Off: KueSounds keeps playing when another app makes a sound.", PlayPrefs.audioFocus, look) { PlayPrefs.audioFocus = it }
                    KueSettings.Toggle("Play when headphones are plugged in", "Carries on with what was playing.", PlayPrefs.headsetPlay, look) { PlayPrefs.headsetPlay = it }
                    KueSettings.Toggle("Play when Bluetooth connects", "Headphones, a speaker or the car. Carries on with what was playing.", PlayPrefs.bluetoothPlay, look) { PlayPrefs.bluetoothPlay = it }
                    FineVolumeSlider()
                    KueSettings.Toggle("Even loudness", "Quiet songs brought up and loud ones down to the same level.", PlayPrefs.evenLoudness, look) { PlayPrefs.evenLoudness = it }
                    // The spec's "short rewind on resume", "long fade-out" and "custom time" for the sleep timer.
                    // Crossfade (the spec's feature list, 8 December 2026).
                    KueSettings.Choices("Crossfade between songs", listOf("Off", "3 s", "6 s", "9 s", "12 s"), listOf(0, 3, 6, 9, 12).indexOf(PlayPrefs.crossfadeSec).coerceAtLeast(0), look) { PlayPrefs.crossfadeSec = listOf(0, 3, 6, 9, 12)[it] }
                    if (PlayPrefs.crossfadeSec > 0) KueSettings.Toggle("Crossfade within an album too", "Off: an album's songs play straight into each other, as made.", PlayPrefs.crossfadeAlbum, look) { PlayPrefs.crossfadeAlbum = it }
                    KueSettings.Choices("Go back on playing again", listOf("Off", "5 s", "10 s", "30 s"), listOf(0, 5, 10, 30).indexOf(PlayPrefs.rewindSec).coerceAtLeast(0), look) { PlayPrefs.rewindSec = listOf(0, 5, 10, 30)[it] }
                    KueSettings.Note("Podcasts and books go back this much when played again after a pause of half a minute or more.", look)
                    KueSettings.Choices("Sleep timer fades over", listOf("30 s", "2 min", "5 min", "10 min"), listOf(30, 120, 300, 600).indexOf(PlayPrefs.sleepFadeSec).coerceAtLeast(0), look) { PlayPrefs.sleepFadeSec = listOf(30, 120, 300, 600)[it] }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Words("Your own sleep time", 15, bold = true)
                            Words(if (PlayPrefs.ownSleepMin == 0) "Off. Added to the timer's steps when set." else PlayPrefs.ownSleepMin.toString() + " minutes, added to the timer's steps", 13, K.Soft, lines = 2)
                        }
                        IconCircle("Shorter", 40.dp, icon = KueSettings.Icons.MINUS) { PlayPrefs.ownSleepMin = (PlayPrefs.ownSleepMin - 5).coerceAtLeast(0) }
                        Spacer(Modifier.width(8.dp))
                        IconCircle("Longer", 40.dp, icon = KueSettings.Icons.PLUS) { PlayPrefs.ownSleepMin = (PlayPrefs.ownSleepMin + 5).coerceAtMost(480) }
                    }
                    KueSettings.Choices("Songs kept to play again", listOf("200 MB", "500 MB", "1 GB", "2 GB"), listOf(200, 500, 1000, 2000).indexOf(PlayPrefs.cacheMb).coerceAtLeast(1), look) { PlayPrefs.cacheMb = listOf(200, 500, 1000, 2000)[it] }
                    KueSettings.Note("Songs play one into the next with no gap when the files allow it. The space kept changes the next time KueSounds starts.", look)
                }
                // Sync and downloads (Kevin, 30 November 2026: "synced at regular intervals... can downloads be synced too").
                KueSettings.Section("Sync and downloads", sectionOpen("app|Sync and downloads"), look, { flip("app|Sync and downloads") }) { SyncPanel() }
                // One place for both sound profiles (Kevin, 26 November 2026).
                KueSettings.Section("Sound profiles", sectionOpen("app|Sound profiles"), look, { flip("app|Sound profiles") }) {
                    Words("Music", 16, bold = true)
                    SoundPanel(Sound.Kind.MUSIC)
                    Spacer(Modifier.height(6.dp))
                    Words("Podcasts and radio", 16, bold = true)
                    SoundPanel(Sound.Kind.PODCASTS)
                }
            }

            // 3. Look and feel
            KueSettings.Group(
                KueSettings.Icons.LOOK, "Look and feel",
                "Text " + (KueSettings.textStep + 1) + " of 5" + (if (KueSettings.contrast) " · contrast" else "") + (if (PlayPrefs.glass > 0) " · glass" else ""),
                open == "look", look, { toggle("look") },
            ) {
                // Kevin, 5 December 2026: "Add in glass effect", marked at the top of Look and feel. KueTV's three steps.
                @Suppress("UNUSED_VARIABLE") val seenGlass = PlayPrefs.changes
                KueSettings.Choices("Glass look", listOf("Off", "Soft", "Strong"), PlayPrefs.glass, look) { PlayPrefs.glass = it }
                KueSettings.Note("See-through boxes on a soft glow of yellow.", look)
                KueSettings.Scale("Text size", 5, KueSettings.textStep, look) { KueSettings.chooseTextStep(it) }
                KueSettings.Toggle("Stronger contrast", "Grey writing drawn nearly white, easier to read.", KueSettings.contrast, look) { KueSettings.chooseContrast(it) }
                @Suppress("UNUSED_VARIABLE") val seenLook = PlayPrefs.changes
                KueSettings.Toggle("Black background", "Black in place of the dark blue. Saves battery on most phones.", PlayPrefs.black, look) { PlayPrefs.black = it }
                var grab by remember { mutableStateOf(PlayPrefs.textGrab) }
                KueSettings.Toggle("Copy text on screen", "Hold any words to select and copy them. On while KueSounds is being built.", grab, look) { grab = it; PlayPrefs.textGrab = it; textGrabOn = it }
                KueSettings.Toggle("Lock to portrait", "KueSounds stays upright when the phone is turned.", PlayPrefs.portraitLock, look) { on ->
                    PlayPrefs.portraitLock = on
                    (context as? android.app.Activity)?.requestedOrientation = if (on) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
                KueSettings.Choices("Large covers across", listOf("By screen", "2", "3", "4"), listOf(0, 2, 3, 4).indexOf(PlayPrefs.coverColumns).coerceAtLeast(0), look) { PlayPrefs.coverColumns = listOf(0, 2, 3, 4)[it] }
                var startOpen by remember { mutableStateOf(false) }
                KueSettings.FanOut("Opens on", musicViews.map { it.label }, musicViews.indexOfFirst { it.name == PlayPrefs.startPart }.coerceAtLeast(0), startOpen, look, { startOpen = it }) { i ->
                    startOpen = false
                    PlayPrefs.startPart = musicViews[i].name
                }
                KueSettings.Heading("Parts shown under Music", look)
                for (t in musicViews) {
                    val shown = t.name !in PlayPrefs.hiddenParts
                    KueSettings.Toggle(t.label, "", shown, look) { on -> PlayPrefs.hiddenParts = if (on) PlayPrefs.hiddenParts - t.name else PlayPrefs.hiddenParts + t.name }
                }
            }

            // 4. Notifications
            val on = Fixer.noticesOn
            KueSettings.Group(KueSettings.Icons.NOTICES, "Notifications", "Progress: " + if (on) "on" else "off", open == "notices", look, { toggle("notices") }) {
                KueSettings.Toggle(
                    "Progress in the pull-down",
                    "Shows how looking through your music, saving to the phone and fixing the files are going, while KueSounds is closed.",
                    on, look,
                ) {
                    if (on) runCatching {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } else Fixer.askNotices()
                }
                if (on) KueSettings.Note("Turning it off is done in the phone's own settings, which open when you tap it.", look)
                // Long jobs carry on with the phone locked only once the phone stops putting KueSounds to sleep (Kevin,
                // 26 November 2026: the find music flow must carry on in the background).
                val free = KueApp.mayRunLocked(context)
                KueSettings.Toggle("Keep working with the phone locked", "Finding, fixing and saving music carry on in the background.", free, look) { KueApp.askToRunLocked(context) }
            }

            // 5. Backup and sync
            KueSettings.Group(
                KueSettings.Icons.BACKUP, "Backup and sync",
                if (Backup.lastAt == 0L) "Not backed up yet" else "Backed up " + stamp(Backup.lastAt),
                open == "backup", look, { toggle("backup") },
            ) {
                KueSettings.Section("Backup", sectionOpen("backup|Backup"), look, { flip("backup|Backup") }) { BackupPanel() }
                KueSettings.Section("Favourites", sectionOpen("backup|Favourites"), look, { flip("backup|Favourites") }) {
                    val when_ = Sync.syncedAt
                    KueSettings.Note(if (when_ == 0L) "Not synced with the Drive yet." else "Synced with the Drive at " + stamp(when_), look)
                }
                // What is kept on this phone to play with no internet (Kevin, 26 November 2026).
                KueSettings.Section("Keep on this device", sectionOpen("backup|Keep on this device"), look, { flip("backup|Keep on this device") }) {
                    val ctx = LocalContext.current
                    KueSettings.Toggle("All my music", count(Scanner.data.tracks.size, "song") + ". Needs room on the phone; songs can be kept smaller in Privacy and storage.", Offline.keepAll, look) { Offline.setKeepAll(ctx, it) }
                    KueSettings.Toggle("Favourites", "Every song you mark as a favourite, as you mark it.", Offline.keepFavourites, look) { Offline.setKeepFavourites(ctx, it) }
                    val lists = Playlists.all()
                    if (lists.isNotEmpty()) Words("Playlists", 14, K.Soft)
                    for (pl in lists) {
                        KueSettings.Toggle(pl.name, count(pl.ids.size, "song"), pl.id in Offline.keepLists, look) { Offline.setKeepList(ctx, pl.id, it) }
                    }
                    KueSettings.Note("Saved songs play with no internet. New songs that fall under a choice are saved the next time KueSounds looks for music.", look)
                }
            }

            // 6. Privacy and storage
            val saved = Offline.saved
            val bytes = remember(saved) { Offline.bytesUsed() }
            KueSettings.Group(
                KueSettings.Icons.PRIVACY, "Privacy and storage",
                count(saved.size, "song") + " saved · " + String.format("%.1f", bytes / 1_000_000_000.0) + " GB",
                open == "privacy", look, { toggle("privacy") },
            ) {
                KueSettings.Section("Space on this phone", sectionOpen("privacy|Space on this phone"), look, { flip("privacy|Space on this phone") }) {
                    // How full the room for saved songs is, as a glass filling (the motion library's liquid fill, 2 December
                    // 2026): of the limit when one is set, else of the phone's free space plus what is saved.
                    @Suppress("UNUSED_VARIABLE") val seenRoom = PlayPrefs.changes
                    val room = remember(bytes, PlayPrefs.saveLimitMb) {
                        if (PlayPrefs.saveLimitMb > 0) PlayPrefs.saveLimitMb * 1_000_000L
                        else bytes + runCatching { android.os.StatFs(android.os.Environment.getDataDirectory().path).availableBytes }.getOrDefault(0L)
                    }.coerceAtLeast(1L)
                    val share = (bytes.toFloat() / room).coerceIn(0f, 1f)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Motion.LiquidCircle(share, (if (share > 0f && share < 0.01f) "<1" else kotlin.math.round(share * 100).toInt().toString()) + "%")
                        Column(Modifier.weight(1f)) {
                            Words(count(saved.size, "song") + " saved · " + String.format("%.1f", bytes / 1_000_000_000.0) + " GB", 17)
                            Words(if (PlayPrefs.saveLimitMb > 0) "of the " + String.format("%.0f", PlayPrefs.saveLimitMb / 1000.0) + " GB room you set" else "of the room left on this phone", 13, K.Soft)
                        }
                    }
                    // Saved songs kept small (Kevin, 26 November 2026: offline with very little storage).
                    @Suppress("UNUSED_VARIABLE") val seenSave = PlayPrefs.changes
                    KueSettings.Choices("Saved songs kept", listOf("As they are", "Small", "Smallest"), PlayPrefs.saveSize, look) { PlayPrefs.saveSize = it }
                    KueSettings.Note(
                        when (PlayPrefs.saveSize) {
                            1 -> "Small: about a third of the room. Sounds the same to most ears."
                            2 -> "Smallest: about a sixth of the room. Fine on headphones on the move."
                            else -> "Each song's own file, at its full quality."
                        } + " Changes songs saved from now on.", look,
                    )
                    var light by remember { mutableStateOf(PlayPrefs.lightSaves) }
                    KueSettings.Toggle(
                        "Light downloads", "Leaves out the album pictures stored inside each file. A little less room, the same sound; covers still show. Songs, episodes and audiobooks downloaded from now on.",
                        light, look,
                    ) { light = it; PlayPrefs.lightSaves = it }
                    KueSettings.Choices("Room for saved songs", listOf("No limit", "1 GB", "2 GB", "5 GB"), listOf(0, 1000, 2000, 5000).indexOf(PlayPrefs.saveLimitMb).coerceAtLeast(0), look) { PlayPrefs.saveLimitMb = listOf(0, 1000, 2000, 5000)[it] }
                    if (Offline.status.isNotEmpty()) Words(Offline.status, 14, K.Accent, lines = 2)
                }
                KueSettings.Section("What leaves this phone", sectionOpen("privacy|What leaves this phone"), look, { flip("privacy|What leaves this phone") }) {
                    KueSettings.Note(
                        "Your songs stay in your Google Drive. Album and song names go to the MusicBrainz music catalogue and its cover " +
                            "library to look them up. The podcasts, radio stations and videos you choose are fetched from where they are " +
                            "published. KueSounds checks GitHub for new versions. Nothing else.",
                        look,
                    )
                }
                Button("Device permissions", main = false, modifier = Modifier.fillMaxWidth()) { KueSettings.openPermissions(context) }
            }

            // 7. Your Kue apps
            KueSettings.Group(KueSettings.Icons.KUE, "Your Kue apps", KueSettings.appsLine(androidx.compose.ui.platform.LocalContext.current), open == "kue", look, { toggle("kue") }) {
                KueSettings.KueApps(context.packageName, look)
            }

            // 8. Help and about
            KueSettings.Group(KueSettings.Icons.HELP, "Help and about", "Version " + BuildConfig.VERSION_NAME, open == "help", look, { toggle("help") }) {
                var copied by remember { mutableStateOf(false) }
                // Checking by hand, as well as the pop-up: finds a newer version and puts it on now.
                var updateSays by remember { mutableStateOf("") }
                var checking by remember { mutableStateOf(false) }
                KueSettings.Section("Version and updates", sectionOpen("help|Version and updates"), look, { flip("help|Version and updates") }) {
                KueSettings.Fact("Version", BuildConfig.VERSION_NAME, look)
                Button(if (checking) "Checking…" else "Check for updates", main = false, modifier = Modifier.fillMaxWidth()) {
                    if (checking) return@Button
                    checking = true
                    scope.launch {
                        updateSays = Updates.updateByHand(context) { updateSays = it }
                        checking = false
                    }
                }
                if (updateSays.isNotEmpty()) Words(updateSays, 14, K.Accent, lines = 3)
                // Android's switch that lets KueSounds open itself again after an update it was asked to put on.
                if (!Updates.mayReopen(context)) Button("Open again by itself after updating", main = false, modifier = Modifier.fillMaxWidth()) { Updates.openReopenPermission(context) }
                // The first screen again, to look at, signed in or not; Start listening leaves it.
                Button("Show the welcome screen", main = false, modifier = Modifier.fillMaxWidth()) { showWelcome = true }
                }
                KueSettings.Section("Report for Claude", sectionOpen("help|Report for Claude"), look, { flip("help|Report for Claude") }) {
                Button(if (copied) "Copied. Paste it to Claude." else "Copy report for Claude", main = false, modifier = Modifier.fillMaxWidth()) {
                    scope.launch {
                        val text = withContext(Dispatchers.Default) { Scanner.report() }
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.setPrimaryClip(android.content.ClipData.newPlainText("KueSounds report", text))
                        copied = true
                    }
                }
                }
            }
        }
    }

    @Composable
    private fun Panel(content: @Composable () -> Unit) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(K.Panel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            content()
        }
    }
}

/** The small drawn signs used on buttons and rows. */
enum class Glyph { PLAY, PAUSE, NEXT, PREVIOUS, SHUFFLE, REPEAT, REPEAT_ONE, BACK, DOWN, CLOSE, SEARCH, GEAR, NOTE, DISC, FOLDER, PERSON, SAVE, HEART, HEART_FULL }

@Composable
fun Sign(glyph: Glyph, size: Dp, colour: Color) {
    Canvas(Modifier.size(size)) { drawGlyph(glyph, colour) }
}

private fun DrawScope.drawGlyph(g: Glyph, c: Color) {
    val w = size.width
    val u = w / 24f
    val line = Stroke(width = 2f * u, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
    fun p(vararg pts: Float, close: Boolean = false): Path = Path().apply {
        moveTo(pts[0] * u, pts[1] * u)
        var i = 2
        while (i < pts.size) {
            lineTo(pts[i] * u, pts[i + 1] * u)
            i += 2
        }
        if (close) close()
    }
    when (g) {
        Glyph.PLAY -> drawPath(p(7f, 4f, 20f, 12f, 7f, 20f, close = true), c)
        Glyph.PAUSE -> {
            drawRoundRect(c, Offset(6f * u, 4f * u), Size(4f * u, 16f * u), androidx.compose.ui.geometry.CornerRadius(u))
            drawRoundRect(c, Offset(14f * u, 4f * u), Size(4f * u, 16f * u), androidx.compose.ui.geometry.CornerRadius(u))
        }
        Glyph.NEXT -> {
            drawPath(p(5f, 5f, 16f, 12f, 5f, 19f, close = true), c)
            drawRect(c, Offset(16f * u, 5f * u), Size(2.5f * u, 14f * u))
        }
        Glyph.PREVIOUS -> {
            drawPath(p(19f, 5f, 8f, 12f, 19f, 19f, close = true), c)
            drawRect(c, Offset(5.5f * u, 5f * u), Size(2.5f * u, 14f * u))
        }
        Glyph.SHUFFLE -> {
            drawPath(p(3f, 7f, 7f, 7f, 17f, 17f, 21f, 17f), c, style = line)
            drawPath(p(3f, 17f, 7f, 17f, 17f, 7f, 21f, 7f), c, style = line)
            drawPath(p(18f, 4f, 21f, 7f, 18f, 10f), c, style = line)
            drawPath(p(18f, 14f, 21f, 17f, 18f, 20f), c, style = line)
        }
        Glyph.REPEAT, Glyph.REPEAT_ONE -> {
            drawPath(p(4f, 11f, 4f, 7f, 20f, 7f), c, style = line)
            drawPath(p(17f, 4f, 20f, 7f, 17f, 10f), c, style = line)
            drawPath(p(20f, 13f, 20f, 17f, 4f, 17f), c, style = line)
            drawPath(p(7f, 14f, 4f, 17f, 7f, 20f), c, style = line)
            if (g == Glyph.REPEAT_ONE) drawPath(p(11f, 11f, 12.5f, 10f, 12.5f, 14f), c, style = Stroke(1.6f * u, cap = StrokeCap.Round))
        }
        Glyph.BACK -> drawPath(p(15f, 5f, 8f, 12f, 15f, 19f), c, style = line)
        Glyph.DOWN -> drawPath(p(6f, 9f, 12f, 15f, 18f, 9f), c, style = line)
        Glyph.CLOSE -> {
            drawPath(p(6f, 6f, 18f, 18f), c, style = line)
            drawPath(p(18f, 6f, 6f, 18f), c, style = line)
        }
        Glyph.SEARCH -> {
            drawCircle(c, 7f * u, Offset(11f * u, 11f * u), style = line)
            drawPath(p(16f, 16f, 20f, 20f), c, style = line)
        }
        Glyph.GEAR -> {
            drawCircle(c, 3f * u, Offset(12f * u, 12f * u), style = line)
            drawCircle(c, 7.5f * u, Offset(12f * u, 12f * u), style = line)
            for (k in 0 until 8) {
                val a = Math.toRadians(k * 45.0)
                val x1 = 12f + 7.5f * Math.cos(a).toFloat()
                val y1 = 12f + 7.5f * Math.sin(a).toFloat()
                val x2 = 12f + 10f * Math.cos(a).toFloat()
                val y2 = 12f + 10f * Math.sin(a).toFloat()
                drawPath(p(x1, y1, x2, y2), c, style = Stroke(2.6f * u, cap = StrokeCap.Round))
            }
        }
        Glyph.NOTE -> {
            drawPath(p(9f, 18f, 9f, 5f, 20f, 3f, 20f, 16f), c, style = line)
            drawCircle(c, 3f * u, Offset(6.5f * u, 18f * u))
            drawCircle(c, 3f * u, Offset(17.5f * u, 16f * u))
        }
        Glyph.DISC -> {
            drawCircle(c, 9f * u, Offset(12f * u, 12f * u), style = Stroke(1.5f * u))
            drawCircle(c, 2.5f * u, Offset(12f * u, 12f * u), style = Stroke(1.5f * u))
        }
        Glyph.FOLDER -> drawPath(p(3f, 7f, 3f, 19f, 21f, 19f, 21f, 9f, 11f, 9f, 9f, 6f, 3f, 6f, close = true), c, style = line)
        Glyph.SAVE -> {
            drawPath(p(12f, 4f, 12f, 15f), c, style = line)
            drawPath(p(7f, 10f, 12f, 15f, 17f, 10f), c, style = line)
            drawPath(p(5f, 20f, 19f, 20f), c, style = line)
        }
        Glyph.HEART, Glyph.HEART_FULL -> {
            val heart = Path().apply {
                moveTo(12f * u, 20f * u)
                cubicTo(4f * u, 14.5f * u, 3f * u, 10f * u, 4.5f * u, 7f * u)
                cubicTo(6.5f * u, 3.5f * u, 10.5f * u, 4f * u, 12f * u, 7.5f * u)
                cubicTo(13.5f * u, 4f * u, 17.5f * u, 3.5f * u, 19.5f * u, 7f * u)
                cubicTo(21f * u, 10f * u, 20f * u, 14.5f * u, 12f * u, 20f * u)
                close()
            }
            if (g == Glyph.HEART_FULL) drawPath(heart, c) else drawPath(heart, c, style = line)
        }
        Glyph.PERSON -> {
            drawCircle(c, 4f * u, Offset(12f * u, 8f * u), style = line)
            drawPath(p(4f, 21f, 4f, 19f, 8f, 15f, 16f, 15f, 20f, 19f, 20f, 21f), c, style = line)
        }
    }
}

/** Icons drawn for KueSounds only (the shared ones are in KueSettings.Icons). Checked at 24, 48 and 96 px first. */
object SongIcons {
    /**
     * An album: its sleeve with a music note on it and the record half out (Kevin's drawing, 29 November 2026). The note
     * sits in the middle of the sleeve (Kevin, 1 December 2026: "centre note"): the sleeve runs 2.5 to 14.5 across and
     * 4.5 to 19.5 down, its middle 8.5, 12; the note runs 4.7 to 12.3 across and 7.6 to 16.4 down, the same middle. It
     * was 0.8 to the left and 0.4 low.
     */
    const val ALBUM = "M2.5 4.5h12v15h-12zM7.3 15.1V8.6l5-1v6.5M7.3 8.6l5-1M7.3 15.1a1.3 1.3 0 1 1-2.6 0 1.3 1.3 0 0 1 2.6 0zM12.3 14.1a1.3 1.3 0 1 1-2.6 0 1.3 1.3 0 0 1 2.6 0zM14.5 5a7 7 0 0 1 0 14M14.5 9.5a2.5 2.5 0 0 1 0 5"
    /**
     * The album icon has more lines in it, so they are drawn thinner (Kevin, 29 November 2026: "shave down lines"; 30
     * November 2026: still too thick on Home, where it was drawn at the full width). Every place that draws an icon by
     * name goes through this.
     */
    fun lineFor(icon: String, normal: Float): Float = if (icon == ALBUM) normal * 0.6f else normal
    /** A jukebox: its rounded top, the window in it, and the speaker grille below (the Jukebox view). */
    const val JUKEBOX = "M5 21V10a7 7 0 0 1 14 0v11zM8.5 14.5V11a3.5 3.5 0 0 1 7 0v3.5zM8.5 18h7"
    /** A singer's hand microphone: karaoke, the words on the cover. */
    const val KARAOKE = "M15 13a4.5 4.5 0 1 0 0-9 4.5 4.5 0 0 0 0 9zM11.8 9.6L4.3 17.6a1.2 1.2 0 0 0 0 1.7l.4.4a1.2 1.2 0 0 0 1.7 0l8-7.5M12.1 5.5l6.4 6.4"
    /** Sound bars, short to tall and back: Name that song (Kevin's picture, 29 November 2026). */
    const val WAVE = "M3 10.5v3M6 8v8M9 5.5v13M12 3.5v17M15 7v10M18 5v14M21 9.5v5"
    /** Sleep: Zzz, three Zs getting smaller (Kevin, 30 November 2026: the moon read as the wrong icon). */
    const val SLEEP = "M3 11h7l-7 9h7M12.5 5.5h5l-5 6.5h5M19 2h3l-3 4h3"
    /** Relax: a lotus flower, five petals (Kevin's picture, 1 December 2026; the hammock and the person in a chair before it). */
    const val RELAX = "M12 18.5c-2.4-1.8-3.6-4.4-3.6-7.2 0-2.6 1.3-5 3.6-7 2.3 2 3.6 4.4 3.6 7 0 2.8-1.2 5.4-3.6 7.2zM8.6 9.8C7.1 8.9 5.8 8.6 4.7 8.6c-.4 3.6.6 6.6 3 8.4 1.2.9 2.7 1.4 4.3 1.5M15.4 9.8c1.5-.9 2.8-1.2 3.9-1.2.4 3.6-.6 6.6-3 8.4-1.2.9-2.7 1.4-4.3 1.5M4.8 11.7c-1.3 0-2.5.3-3.3.8 1 3.6 4.4 5.8 8.5 6M19.2 11.7c1.3 0 2.5.3 3.3.8-1 3.6-4.4 5.8-8.5 6"
    /** Meditation: three balanced stones, smaller going up (Kevin, 1 December 2026: no people in these icons). */
    const val MEDITATE = "M5 18.3a7 2.4 0 1 0 14 0 7 2.4 0 1 0-14 0zM7 13.2a5 2.1 0 1 0 10 0 5 2.1 0 1 0-10 0zM9 8.4a3 1.8 0 1 0 6 0 3 1.8 0 1 0-6 0z"
    /**
     * Up next on Now playing: a list with a play arrow by its first line. The old sign, lines with a plus, read as "add"
     * (Kevin, 1 December 2026: "does tap add it then?").
     */
    const val UP_NEXT = "M4 5l4 2.5L4 10zM11 7.5h9M4 13h16M4 18.5h16"
    /** Two arrows, down and up: sort. */
    const val SORT_UP_DOWN = "M8 4v16M4.5 16.5L8 20l3.5-3.5M16 20V4M12.5 7.5L16 4l3.5 3.5"
    /** A square inside a square: pick all. */
    const val SELECT_ALL = "M4 4h16v16H4zM8.5 8.5h7v7h-7z"
    /** A list with a cross: clear it. */
    const val CLEAR = "M4 6h12M4 11h12M4 16h6M14 14l6 6M20 14l-6 6"
}
