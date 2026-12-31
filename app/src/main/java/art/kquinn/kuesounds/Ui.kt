// v2026.12.31.3
package art.kquinn.kuesounds

import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import art.kquinn.kuesounds.KueSettings.surface
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The row that is playing, open or chosen gets a short cyan bar at its left instead of a box round it. */
internal fun Modifier.nowMark(on: Boolean): Modifier =
    if (!on) this
    else
        this.drawBehind {
            val w = 3.dp.toPx()
            val h = size.height * 0.6f
            drawRoundRect(
                K.KueBlue,
                topLeft = Offset(0f, (size.height - h) / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2f),
            )
        }

/** Room under something that isn't always there: none while it is empty. */
internal fun Modifier.gapBelow(gap: Dp) = layout { m, room ->
    val p = m.measure(room)
    layout(p.width, if (p.height == 0) 0 else p.height + gap.roundToPx()) { p.place(0, 0) }
}

/** A country by its two letters, in words; as it is when it isn't one ("Europe"). */
internal fun countryName(code: String): String = runCatching {
    Locale.Builder().setRegion(code).build().displayCountry
}
    .getOrDefault("")
    .ifBlank { code }

/** KueSounds' colours: KueTV's dark blue page, deeper blue boxes, and its yellow; or the light theme. */
object K {
    /** The page: the theme's, or on the dark one black when chosen in Settings › Look and feel. */
    val Page: Color
        get() =
            if (PlayPrefs.changes >= 0 && PlayPrefs.black && !KueSettings.light) Color.Black
            else KueSettings.colours.page

    /** Boxes on the page; see-through with the glass look (Settings › Look and feel), as in KueTV. */
    val Panel: Color
        get() = glassy(KueSettings.colours.panel, 0.62f, 0.4f)

    val Raised: Color
        get() = glassy(KueSettings.colours.raised, 0.7f, 0.5f)

    private val glassStep: Int
        get() = if (PlayPrefs.changes >= 0) PlayPrefs.glass else 0

    private fun glassy(solid: Color, soft: Float, strong: Float): Color =
        when (glassStep) {
            1 -> solid.copy(alpha = soft)
            2 -> solid.copy(alpha = strong)
            else -> solid
        }

    /**
     * Behind a whole screen: the page colour, or with the glass look a soft glow of the yellow from the top left fading
     * to a deeper page at the far corner, as KueTV's (Looks.backdrop), so the see-through boxes have something to show.
     */
    val Back: Brush
        get() =
            when (val g = glassStep) {
                0 -> SolidColor(Page)
                else ->
                    Brush.radialGradient(
                        listOf(
                            lerp(Page, KueSettings.Dark.accent, if (g == 2) 0.28f else 0.16f),
                            Page,
                            lerp(Page, Color.Black, if (KueSettings.light) 0.05f else 0.35f),
                        ),
                        center = Offset(0f, 0f),
                        radius = 2400f,
                    )
            }

    /** The thin edge on fields, drop-downs and second-choice buttons, the same in every Kue app. */
    val Edge: Color
        get() = KueSettings.edgeColour(Ui.look)

    val Accent: Color
        get() = KueSettings.colours.accent

    val Ink: Color
        get() = KueSettings.colours.ink

    /** Softer text; nearly as strong as the rest with Stronger contrast on (Settings › Look and feel). */
    val Soft: Color
        get() = KueSettings.colours.let { if (KueSettings.contrast) it.strong else it.soft }

    /** The blue of the Kue K: "where you are". */
    val KueBlue: Color
        get() = KueSettings.colours.cue

    val Poppins =
        FontFamily(
            Font(R.font.poppins_regular, FontWeight.Normal),
            Font(R.font.poppins_bold, FontWeight.Bold),
            Font(R.font.poppins_bold, FontWeight.SemiBold),
        )
}

/** Words and signs over a picture or a black screen: bright, whatever the theme. */
object Bright {
    val Ink = KueSettings.Dark.ink
    val Accent = KueSettings.Dark.accent
}

/**
 * KueSounds' slider: a round thumb on a thin rounded track, filled up to the thumb, with no gap and no end dot. Used
 * for every slider in the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KueSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        colors = colors,
        thumb = {
            Box(
                Modifier.size(18.dp)
                    .clip(CircleShape)
                    .background(if (enabled) colors.thumbColor else colors.disabledThumbColor)
            )
        },
        track = { state ->
            SliderDefaults.Track(
                sliderState = state,
                modifier = Modifier.height(5.dp),
                enabled = enabled,
                colors = colors,
                drawStopIndicator = null,
                drawTick = { _, _ -> },
                thumbTrackGapSize = 0.dp,
            )
        },
    )
}

/** The screens a person can be on, newest last. */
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

    /** Name that song: the microphone, or what another app on the phone is playing. */
    data object NameSong : Screen()

    data class ShowPage(val feed: String) : Screen()

    data class EpisodePage(val id: String) : Screen()

    data class PlaylistPage(val id: String) : Screen()

    /** A podcast playlist of your own. */
    data class EpisodeListPage(val id: String) : Screen()

    /** YouTube's player. [tries]: found videos for a song, tried in turn when one can't play inside KueSounds. */
    data class YouTubePlayer(val url: String, val tries: List<String> = emptyList(), val name: String = "") : Screen()

    /** Books: Continue, Library and Browse. */
    data object Books : Screen()

    data class BookPage(val id: String) : Screen()

    /** Audible's audiobooks, played by Audible and worked from here. */
    data object AudiblePage : Screen()

    data object AudiblePlayer : Screen()

    data object AudibleCar : Screen()

    /** An ebook open for reading; [aloud]: start reading it aloud. */
    data class Reader(val id: String, val aloud: Boolean = false) : Screen()

    /** Most played songs, artists and genres. */
    data object Stats : Screen()

    /** Music to someone's own steps; a quiz of their songs; learning one; the songs of their years; their headphones. */
    data object Step : Screen()

    data object Tunes : Screen()

    data object Practice : Screen()

    data object Young : Screen()

    data object Headphones : Screen()

    /** Everything played lately, from Home's Recently played See all. */
    data object Recent : Screen()

    /** How do you feel?: three questions that make a mix. */
    data object Mood : Screen()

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

/** The parts of the music, shown under Music. */
// Singles are shown among the songs, each with its single's cover. The parts of Music in their first order; their own
// order, set by holding and dragging a part, is PlayPrefs.musicOrder.
val musicViews =
    listOf(
        Tab.SONGS,
        Tab.ALBUMS,
        Tab.ARTISTS,
        Tab.PLAYLISTS,
        Tab.MORE,
        Tab.FAVOURITES,
        Tab.GENRES,
        Tab.COMPOSERS,
        Tab.ON_PHONE,
        Tab.FOLDERS,
    )

/**
 * Music's bar along the bottom, in its order, which swiping the list follows too: Songs, Albums, Artists, Playlists and
 * More.
 */
val barMusic = listOf(Tab.SONGS, Tab.ALBUMS, Tab.ARTISTS, Tab.PLAYLISTS, Tab.MORE)

/** The parts in More, in its order. */
val moreParts = listOf(Tab.FAVOURITES, Tab.GENRES, Tab.COMPOSERS, Tab.ON_PHONE, Tab.FOLDERS)

enum class Tab(val label: String) {
    // The music first, then everything else, in the order it was before.
    ALBUMS("Albums"),
    SONGS("Songs"),
    ARTISTS("Artists"),
    GENRES("Genres"),
    COMPOSERS("Composers"),
    PLAYLISTS("Playlists"),
    FAVOURITES("Favourites"),
    ON_PHONE("On phone"),
    PODCASTS("Podcasts"),
    RADIO("Radio"),
    SPOTIFY("Spotify"),
    YOUTUBE("YouTube"),
    FOLDERS("Folders"),
    /** The fifth place on Music's bar: the parts that don't fit on it. */
    MORE("More"),
}

object Ui {
    /**
     * Where Settings opens next: a group and section ("app|Library tools"), set by tapping the message on the main
     * screen.
     */
    var settingsAt by mutableStateOf<String?>(null)

    /** A link shared to KueSounds from another app, to open. */
    var sharedLink by mutableStateOf<String?>(null)

    /** Voice: ask what to play now, and what was done with the last thing said. */
    var askVoice by mutableStateOf(false)
    var voiceSaid by mutableStateOf("")

    /** The player's notice was tapped: open Now Playing. */
    var openPlayer by mutableStateOf(false)

    /** A sleep sounds part asked for by the sounds widget ("sleep", "relax", "focus", "meditate"); "" when none. */
    var openRelax by mutableStateOf("")

    /** A book opened with KueSounds from another app, to open. */
    var openBook by mutableStateOf<String?>(null)

    /** An audiobook chosen in KueBooks, to play from where it was left. */
    var listenTo by mutableStateOf<String?>(null)

    /** A song's video found by Watch it on YouTube, to open in KueSounds' own YouTube player. */
    var watch by mutableStateOf<Screen.YouTubePlayer?>(null)

    /** Signed in to Google Drive, and how to start signing in, for the screens that offer it. */
    var signedIn by mutableStateOf(false)
        private set

    internal var signingInNow by mutableStateOf(false)
    internal var signInTrouble by mutableStateOf("")
    internal var startSignIn: () -> Unit = {}

    /** Settings › Help and about › Version and updates › Show the welcome screen. */
    internal var showWelcome by mutableStateOf(false)

    @Composable
    fun App(signedIn: Boolean, signingIn: Boolean, signInProblem: String, onSignIn: () -> Unit) {
        KueSettings.Bars()
        Ui.signedIn = signedIn
        signingInNow = signingIn
        signInTrouble = signInProblem
        startSignIn = onSignIn
        // Settings › Look and feel › Text size: every word in the app drawn bigger or smaller.
        val d = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * KueSettings.textScale)) {
            Box(Modifier.fillMaxSize().background(K.Back).safeDrawingPadding()) {
                // Opens without signing in: the welcome screen the first time, then Home, where Add your music picks
                // where the music is.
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
        modifier: Modifier = Modifier,
        centre: Boolean = false,
        /**
         * One line that slides sideways to show the rest when it doesn't fit. With animations off it takes a second
         * line, and no more.
         */
        slide: Boolean = false,
        /**
         * A name: when it doesn't fit on one line, what is in brackets goes on a line of its own, not broken in the
         * middle.
         */
        name: Boolean = false,
    ) {
        var apart by remember(text) { mutableStateOf(false) }
        val sliding = slide && !Motion.still()
        Text(
            if (apart) Plain.bracketsBelow(noEmoji(text)) else noEmoji(text),
            modifier =
                if (sliding) modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1_500)
                else modifier,
            maxLines = if (sliding) 1 else if (slide) 2 else Int.MAX_VALUE,
            overflow = if (slide && !sliding) TextOverflow.Ellipsis else TextOverflow.Clip,
            softWrap = !sliding,
            color = colour,
            fontSize = size.sp,
            fontFamily = K.Poppins,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = if (centre) TextAlign.Center else null,
            lineHeight = (size * 1.3f).sp,
            onTextLayout = { if (name && !apart && it.lineCount > 1) apart = true },
        )
    }

    /** Words with any emoji taken out. Signs such as © and ® stay. */
    fun noEmoji(text: String): String = Plain.noEmoji(text)

    /**
     * The word Sounds, as tall as the K when it is given the K's [size]. Where there is less room it shrinks to fit.
     */
    @Composable
    internal fun Brand(size: Dp, modifier: Modifier = Modifier) {
        Image(
            painterResource(R.drawable.kue_word),
            contentDescription = "Sounds",
            modifier = modifier.height(size),
            alignment = Alignment.CenterStart,
            colorFilter = ColorFilter.tint(K.Ink),
        )
    }

    /** The Kue K, the same mark as KueTV's. */
    @Composable
    internal fun Mark(size: Dp) {
        Image(
            painter = painterResource(R.drawable.kue_mark),
            contentDescription = null,
            modifier = Modifier.size(size),
        )
    }

    /** Whether buttons are drawn as boxes: in Settings, where bare words among the lines look like one more line. */
    internal val LocalBoxed = staticCompositionLocalOf { false }

    /**
     * A button: its drawn icon and its words, the main one in yellow. In Settings it is a box with its words in the
     * middle; elsewhere it has no fill and no edge.
     */
    @Composable
    internal fun Button(
        label: String,
        main: Boolean = true,
        glyph: Glyph? = null,
        modifier: Modifier = Modifier,
        icon: String? = null,
        onClick: () -> Unit,
    ) {
        val ink = if (main) K.Accent else K.Ink
        val boxed = LocalBoxed.current
        val left = KueSettings.LocalLeft.current && !boxed
        val shape = RoundedCornerShape(12.dp)
        val touch = remember { MutableInteractionSource() }
        DisableSelection {
            Row(
                with(KueMotion) { modifier.dips(touch) }
                    .heightIn(min = 48.dp)
                    .then(if (boxed) Modifier.surface(look, shape, K.Raised) else Modifier.clip(shape))
                    .clickable(touch, LocalIndication.current, onClick = onClick)
                    .padding(horizontal = if (left) 0.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (left) Arrangement.Start else Arrangement.Center,
            ) {
                if (glyph != null) {
                    Sign(glyph, 20.dp, ink)
                    Spacer(Modifier.width(10.dp))
                } else if (icon != null) {
                    KueSettings.Icon(
                        icon,
                        20.dp,
                        ink,
                        SongIcons.lineFor(icon, 2f),
                        filled = icon == KueSettings.Icons.PLAY,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Words(label, 15, ink, bold = main, centre = true, modifier = Modifier.padding(vertical = 8.dp))
            }
        }
    }

    @Composable
    internal fun RoundButton(glyph: Glyph, label: String, size: Dp = 44.dp, onClick: () -> Unit) {
        Box(
            // Every close and back button: the drawn cross or arrow alone, no box.
            Modifier.size(size).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = label, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Sign(glyph, size * 0.5f, K.Ink)
        }
    }

    // Phone-first page

    // parts.

    /** A page opened over another, with no Back or close button: [content] puts the handle where it wants it. */
    @Composable
    internal fun PullPage(back: () -> Unit, content: @Composable (handle: @Composable () -> Unit) -> Unit) = content {
        PullHandle(back)
    }

    /** A round icon button that dips a little while pressed (a spring), lit yellow when [lit]. */
    @Composable
    internal fun IconCircle(
        label: String,
        size: Dp = 52.dp,
        glyph: Glyph? = null,
        icon: String? = null,
        lit: Boolean = false,
        onClick: () -> Unit,
    ) {
        val press = remember { MutableInteractionSource() }
        // No circle round it: the icon, yellow when lit.
        val ink = if (lit) K.Accent else K.Ink
        Box(
            with(KueMotion) { Modifier.dips(press, 0.9f) }
                .size(size)
                .clip(CircleShape)
                .clickable(
                    interactionSource = press,
                    indication = ripple(),
                    onClickLabel = label,
                    onClick = onClick,
                )
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) KueSettings.Icon(icon, size * 0.44f, ink, SongIcons.lineFor(icon, 2f))
            else if (glyph != null) Sign(glyph, size * 0.44f, ink)
        }
    }

    /** The lines of a ⋮ menu; each arrives just after the one above as the menu drops (the motion library's no. 13). */
    class MenuLines(val since: Long, val sheet: Boolean = false, val close: () -> Unit) {
        private var n = 0

        @Composable
        fun Line(
            label: String,
            icon: String? = null,
            glyph: Glyph? = null,
            below: String = "",
            lit: Boolean = false,
            keepOpen: Boolean = false,
            danger: Boolean = false,
            act: () -> Unit,
        ) {
            val c = if (danger) Grouped.Danger else if (lit) K.Accent else K.Ink
            val at = n++
            if (sheet)
                SheetLine(label, at, since, icon, glyph, below, lit, danger) {
                    if (!keepOpen) close()
                    act()
                }
            else
                DropdownMenuItem(
                    modifier = with(Motion) { Modifier.arriving(at, since) },
                    text = {
                        Column {
                            Words(label, 15, c, bold = lit)
                            if (below.isNotEmpty()) Words(below, 12, K.Soft)
                        }
                    },
                    leadingIcon = {
                        if (icon != null) KueSettings.Icon(icon, 20.dp, c, SongIcons.lineFor(icon, 2f))
                        else if (glyph != null) Sign(glyph, 20.dp, c)
                    },
                    onClick = {
                        if (!keepOpen) close()
                        act()
                    },
                )
        }

        /** A small grey heading between groups of lines. */
        @Composable
        fun Heading(text: String) {
            Words(text, 13, K.Soft, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 2.dp))
        }

        /** A group of lines in a box under a yellow heading, as on the player's More. */
        @Composable
        fun Group(title: String, icon: String, content: @Composable () -> Unit) {
            if (sheet) Grouped.Group(title, icon) { content() }
            else {
                Heading(title)
                content()
            }
        }
    }

    /**
     * The ⋮ at the top right of an album's, artist's or playlist's page: everything that can be done with the whole of
     * it, Shuffle first, in a sheet up from the bottom like a song's own. It starts with the [cover], [title] and
     * [about] of what it is for.
     */
    @Composable
    internal fun PageMenu(
        since: Long,
        title: String,
        about: String,
        modifier: Modifier = Modifier,
        cover: File? = null,
        round: Boolean = false,
        menu: @Composable MenuLines.() -> Unit,
    ) {
        var open by remember { mutableStateOf(false) }
        Box(with(Motion) { modifier.arriving(1, since) }) {
            IconCircle("More", 44.dp, icon = KueSettings.Icons.MORE, lit = open) { open = true }
            if (open)
                Sheet({ open = false }) { _ ->
                    val opened = remember { System.currentTimeMillis() }
                    Grouped.Header(cover, title, about, round = round)
                    MenuLines(opened, sheet = true) { open = false }.menu()
                }
        }
    }

    /**
     * A play sign on a song's row, as on an episode's: plays from that song and stays on the page; a pause on the one
     * playing.
     */
    @Composable
    internal fun RowPlay(id: String, onPlay: () -> Unit) {
        val playingThis = Playing.currentId == id
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(
                onClickLabel = if (playingThis && Playing.isPlaying) "Pause" else "Play"
            ) {
                if (playingThis) Playing.toggle() else onPlay()
            },
            contentAlignment = Alignment.Center,
        ) {
            Sign(
                if (playingThis && Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY,
                24.dp,
                if (playingThis) K.Accent else K.Ink,
            )
        }
    }

    /**
     * A still row of sound-meter bars in the Kue blue, tallest near the middle, fading out to both sides, on a soft
     * glow.
     */
    internal fun DrawScope.soundBars() {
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
            val fromMiddle = abs(i - (columns - 1) / 2f) / ((columns - 1) / 2f)
            val fade = (1f - fromMiddle).coerceIn(0f, 1f)
            val tall =
                (0.25f + 0.75f * abs(sin(i * 1.37f + 0.6f)) * (0.45f + 0.55f * fade)).coerceIn(
                    0.15f,
                    1f,
                )
            val segments = ((floor * tall) / (seg + gap)).toInt().coerceAtLeast(1)
            for (k in 0 until segments) {
                val top = floor - (k + 1) * (seg + gap) + gap
                val a = (0.25f + 0.75f * fade) * (1f - 0.5f * k / segments.toFloat())
                drawRect(K.KueBlue.copy(alpha = a.coerceIn(0.06f, 1f)), Offset(x, top), Size(barW, seg))
            }
        }
        // A soft light rising from under the bars, as in the draft.
        drawRect(
            Brush.radialGradient(
                listOf(K.KueBlue.copy(alpha = 0.28f), Color.Transparent),
                center = Offset(w / 2f, floor),
                radius = w * 0.45f,
            ),
            Offset(0f, h * 0.35f),
            Size(w, h * 0.65f),
        )
        // The glow along the bottom.
        drawRect(
            Brush.horizontalGradient(listOf(Color.Transparent, K.KueBlue.copy(alpha = 0.55f), Color.Transparent)),
            Offset(0f, floor + 1.dp.toPx()),
            Size(w, 2.dp.toPx()),
        )
    }

    // The library

    /** How long a book chosen in KueBooks waits for the player before its own page is shown instead. */
    private const val PLAYER_WAIT = 15_000L

    /** The pages to open on instead of Home; set only by the screen pictures made in each build (ScreensTest). */
    internal var startStack: List<Screen>? = null

    @Composable
    internal fun Main() {
        var stack by remember { mutableStateOf(startStack ?: listOf<Screen>(Screen.Home)) }
        val go: (Screen) -> Unit = { stack = stack + it }
        val back: () -> Unit = {
            if (stack.size > 1) stack = stack.dropLast(1)
        }
        // A link shared to KueSounds from Audible, YouTube, YouTube Music or Spotify.
        val shared = sharedLink
        val ctxShared = LocalContext.current
        LaunchedEffect(shared) {
            if (shared == null) return@LaunchedEffect
            sharedLink = null
            if (Audible.shared(ctxShared, shared)) go(Screen.AudiblePage)
            else if (YouTube.read(shared) != null) go(Screen.YouTubePlayer(shared))
            else if (!SpotifyLink.playLink(shared)) Unit
        }
        BackHandler(enabled = stack.size > 1, onBack = back)
        // Say what to play: Android's speech screen, then the music (KueSounds' microphone, or the shortcut).
        val ctxVoice = LocalContext.current
        val listen =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
                val words = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
                if (words.isNotBlank()) Voice.playWhenReady(ctxVoice, words) { voiceSaid = it }
            }
        LaunchedEffect(askVoice) {
            if (!askVoice) return@LaunchedEffect
            askVoice = false
            runCatching { listen.launch(Voice.askIntent()) }
                .onFailure { voiceSaid = "This phone has no speech service." }
        }
        LaunchedEffect(voiceSaid) {
            if (voiceSaid.isEmpty()) return@LaunchedEffect
            Toast.makeText(ctxVoice, voiceSaid, Toast.LENGTH_LONG).show()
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
        // Listen pressed in KueBooks: the book plays, with its player full size.
        val listenAsked = listenTo
        LaunchedEffect(listenAsked) {
            if (listenAsked == null) return@LaunchedEffect
            val b = Books.get(listenAsked)
            if (b == null) go(Screen.Books)
            else {
                Playing.listen(ctxVoice, b)
                val plays =
                    withTimeoutOrNull(PLAYER_WAIT) { snapshotFlow { Playing.bookId == b.id }.first { it } } ?: false
                if (!plays) go(Screen.BookPage(b.id)) else if (stack.last() != Screen.NowPlaying) go(Screen.NowPlaying)
            }
            listenTo = null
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

        // These have the whole screen: no small player and no bar under them.
        val top = stack.last()
        // The quiz too: the small player would give the answer away.
        val whole = top == Screen.NowPlaying || top == Screen.Tunes || top is Screen.Reader || top == Screen.Car || top == Screen.AudibleCar
        Column(Modifier.fillMaxSize().imePadding()) {
            KueMotion.Stack(stack, K.Page, Modifier.weight(1f), paint = K.Back) { s ->
                when (s) {
                    Screen.Home -> Home(albums, artists, songs, go)
                    is Screen.AlbumPage ->
                        (view.byKey[s.key]
                                ?: Scanner.renamed[s.key]?.let { id ->
                                    albums.firstOrNull { al -> al.tracks.any { it.id == id } }
                                })
                            ?.let { AlbumPage(it, back, go) } ?: Gone(back)
                    is Screen.ArtistPage ->
                        artists.firstOrNull { it.name == s.name }?.let { ArtistPage(it, back, go) } ?: Gone(back)
                    is Screen.FolderPage -> FolderPage(s, data, back, go)
                    is Screen.GenrePage -> GenrePage(s.name, albums, back, go)
                    is Screen.ComposerPage -> ComposerPage(s.name, back, go)
                    Screen.NowPlaying -> NowPlaying(back, go)
                    Screen.Settings -> CompositionLocalProvider(LocalBoxed provides true) { Settings(back, go) }
                    Screen.PodcastFind -> PodUi.Find(back, go)
                    Screen.NameSong -> NameUi.Page(back)
                    is Screen.ShowPage -> PodUi.ShowPage(s.feed, back, go)
                    is Screen.EpisodePage -> PodUi.EpisodePage(s.id, back, go)
                    is Screen.PlaylistPage -> ListUi.Page(s.id, back, go)
                    is Screen.EpisodeListPage -> EpisodeUi.ListPage(s.id, back, go)
                    is Screen.YouTubePlayer -> OnlineUi.YouTubePlayer(s.url, back, s.tries, s.name)
                    Screen.Books -> BookUi.Home(back, go)
                    is Screen.BookPage -> BookUi.Page(s.id, back, go)
                    Screen.AudiblePage -> AudibleUi.Page(back, go)
                    Screen.AudiblePlayer -> AudiblePlayer.Page(back, go)
                    Screen.AudibleCar -> AudiblePlayer.Car(back)
                    is Screen.Reader -> BookUi.Reader(s.id, s.aloud, back)
                    Screen.Stats -> StatsUi.Page(back, go)
                    Screen.Step -> FunUi.Step(back)
                    Screen.Tunes -> FunUi.Tunes(back)
                    Screen.Practice -> FunUi.Practice(back)
                    Screen.Young -> FunUi.Young(back, go)
                    Screen.Headphones -> FunUi.Headphones(back)
                    Screen.Mood -> MoodUi.Page(back, go)
                    Screen.Recent -> {
                        val all =
                            remember(Scanner.data, Podcasts.episodes, Books.changes) {
                                recentCards(Scanner.data, go, 300, 60, 30, 400)
                            }
                        Front.RecentPage(all, back)
                    }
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
            // Home, Library, Search and Favourites along the bottom, under the small player.
            Front.Nav.bar = top == Screen.Home && Front.Nav.area.isNotEmpty() || top == Screen.Books
            if (!whole) {
                KueMotion.Fold(Playing.active) { MiniPlayer { go(Screen.NowPlaying) } }
                KueMotion.Fold(top == Screen.Home) { Front.BottomBar() }
                KueMotion.Fold(top == Screen.Books) { BookUi.BottomBar() }
            }
        }
    }

    /** Whether words on screen can be held to select and copy; read by [Grab]. */
    var textGrabOn by mutableStateOf(true)

    /**
     * Every page and pop-up's words can be held to select and copy. A pop-up is a window of its own, so each one is
     * wrapped as well as the app.
     */
    @Composable
    internal fun Grab(content: @Composable () -> Unit) {
        if (textGrabOn) SelectionContainer { content() } else content()
    }

    /** A page's top with only the handle, for one that starts with its own picture and name. */
    @Composable internal fun TopBack(back: () -> Unit) = PullHandle(back)

    /**
     * The handle at the top of a page, in place of a Back button. Pulled down, the page follows the finger and goes
     * back, or springs up again if let go early; a tap on it goes back too, for anyone who can't drag. A [form] closes
     * only from here, not by a pull on the page under it.
     */
    @Composable
    internal fun PullHandle(back: () -> Unit, modifier: Modifier = Modifier, form: Boolean = false) {
        val page = KueMotion.page(back, form)
        Box(
            modifier
                .fillMaxWidth()
                .height(KueSettings.HANDLE_STRIP)
                .draggable(
                    rememberDraggableState { page?.drag(it) },
                    Orientation.Vertical,
                    onDragStopped = { page?.letGo(it) ?: back() },
                )
                .clickable(interactionSource = null, indication = null, onClickLabel = "Back", onClick = back)
                .semantics { contentDescription = "Pull down to go back" },
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Handle(page?.stretch ?: 0f, look)
        }
    }

    /**
     * What goes beside a page's name on its one line, or null when the line under it is empty or too long to: just the
     * number when it counts what the page is called ("Playlists", "6 playlists" is "6"), else the line itself. [wide]
     * is the room there is: more where no button stands at the right.
     */
    internal fun headTail(title: String, line: String, wide: Int = 215): String? {
        if (line.isBlank()) return null
        val counted = Regex("^([\\d,.]+) (\\p{L}+)$").find(line)
        val tail =
            if (
                counted != null &&
                    counted.groupValues[2].lowercase().removeSuffix("s") == title.lowercase().removeSuffix("s")
            )
                counted.groupValues[1]
            else line
        return tail.takeIf { title.length * 11.5 + (it.length + 3) * 7.5 <= wide }
    }

    /**
     * THE page header, the same on every page of KueSounds and every Kue app: the handle strip, then the name in the
     * middle with one line under it, and at most a button or two on the right. The whole of it is the pull area: pull
     * anywhere on it and the page follows the finger; past the line it closes, else it springs back. A tap on the
     * handle goes back too. Same sizes as the pop-ups' header (KueSettings.PanelHeader), so a page and a pop-up look
     * alike.
     */
    @Composable
    internal fun PageTop(
        title: String,
        line: String = "",
        back: () -> Unit,
        form: Boolean = false,
        room: Dp = 56.dp,
        right: (@Composable () -> Unit)? = null,
    ) {
        val page = KueMotion.page(back, form)
        // With no button to keep clear of, the name has the whole width.
        val side = if (right == null) 16.dp else room
        val tail = headTail(title, line, if (right == null) 295 else 215)
        // In the same box as the bar along the bottom: its colour and its edge.
        Column(
            Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
                .surface(Ui.look)
                .draggable(
                    rememberDraggableState { page?.drag(it) },
                    Orientation.Vertical,
                    onDragStopped = { page?.letGo(it) ?: back() },
                )
                .semantics { contentDescription = "$title. Pull down to go back" }
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.fillMaxWidth()
                            .height(KueSettings.HEAD_STRIP)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClickLabel = "Back",
                                onClick = back,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        KueSettings.Handle(page?.stretch ?: 0f, look)
                    }
                    Column(
                        Modifier.heightIn(min = KueSettings.HEAD_ROW).padding(bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        // The name and how many on one line, "Playlists · 6"; a longer line stays under the name. A
                        // long name gets smaller to keep to its line.
                        BasicText(
                            buildAnnotatedString {
                                append(noEmoji(title))
                                if (tail != null) {
                                    pushStyle(
                                        SpanStyle(
                                            color = K.Soft,
                                            fontSize = 0.72.em,
                                            fontWeight = FontWeight.Normal,
                                        )
                                    )
                                    append(" · $tail")
                                    pop()
                                }
                            },
                            Modifier.padding(horizontal = side),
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
                                    minFontSize = 12.sp,
                                    maxFontSize = KueSettings.TITLE_SP.sp,
                                    stepSize = 0.5.sp,
                                ),
                        )
                        if (tail == null && line.isNotEmpty())
                            Words(
                                line,
                                13,
                                K.Soft,
                                centre = true,
                                modifier = Modifier.padding(horizontal = side),
                            )
                    }
                }
                // In the middle of the whole box, so a button keeps its full size in the shorter header.
                if (right != null)
                    Row(
                        Modifier.align(Alignment.CenterEnd)
                            .padding(
                                end = 8.dp,
                                top = if (tail != null || line.isEmpty()) 8.dp else 0.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        right()
                    }
            }
        }
    }

    @Composable
    internal fun Cover(
        file: File?,
        modifier: Modifier,
        corner: Dp = 12.dp,
        glyphSize: Dp = 40.dp,
        glyph: Glyph = Glyph.DISC,
        round: Boolean = false,
    ) {
        Box(
            modifier.clip(if (round) CircleShape else RoundedCornerShape(corner)).background(K.Panel),
            contentAlignment = Alignment.Center,
        ) {
            if (file != null) {
                // A soft light passes over it until it has loaded.
                Motion.Picture(file, Modifier.fillMaxSize())
            } else {
                Sign(glyph, glyphSize, K.Soft)
            }
        }
    }

    /** One thing in a list: its name, the line under it, its picture, and what a tap, a hold and its ⋮ do. */
    internal class Item(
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

    /** What the header's Shuffle plays: the list showing, set by it. */
    internal var shuffleHere by mutableStateOf<(() -> Unit)?>(null)

    /** Select songs, asked from the header's ⋯, for the part named, which picks it up. */
    internal var selectAskedFor by mutableStateOf<Tab?>(null)

    /**
     * One square on a hold menu: a drawn icon (or one of the app's own signs) with its short name under it; the full
     * name said when held.
     */
    private class Tile(
        val label: String,
        val icon: String? = null,
        val glyph: Glyph? = null,
        val main: Boolean = false,
        val on: Boolean = false,
        val short: String = label,
        val onClick: () -> Unit,
    )

    internal val deleteWork = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Whether songs are being deleted now. */
    val isDeleting: Boolean
        get() = deleteWork.coroutineContext.job.children.any()

    /** One thing found outside the music: its part of the list, its name, the line under it, and where it goes. */
    internal class Found(
        val part: String,
        val top: String,
        val below: String,
        val glyph: Glyph,
        val key: String,
        val open: () -> Unit,
    )

    /**
     * What is happening to a cover chosen by hand, shown under it on Song info: saving, saved, or why not. Empty when
     * there is nothing to say.
     */
    internal var coverNote by mutableStateOf("")

    /**
     * How the cover chosen last is getting on: "" nothing yet, "saving", "set" once it is in the files, or "failed".
     */
    internal var coverState by mutableStateOf("")

    /** Whether the chooser is still open and waiting, so the end is told there and not by a passing note as well. */
    internal var coverWatched = false

    /** The full picture chosen for an album, kept until it is in the files, so Save the cover can try again. */
    internal val chosenCovers = ConcurrentHashMap<String, ByteArray>()

    internal const val DONE = 2
    internal const val NOW = 1
    internal const val WAITING = 0

    /** Every Kue app's settings in the same eight groups (see KueSettings). One group open at a time. */
    internal val look
        get() =
            KueSettings.Look(
                page = K.Page,
                panel = K.Panel,
                raised = K.Raised,
                accent = K.Accent,
                onAccent = K.Page,
                ink = K.Ink,
                soft = { K.Soft },
                font = K.Poppins,
                cue = K.KueBlue,
            )

    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    internal val settingsPlaces =
        listOf(
            KueSettings.Place("account", "Accounts and sources", null, "Google account"),
            KueSettings.Place("account", "Accounts and sources", null, "Sign-in and password"),
            KueSettings.Place(
                "account",
                "Accounts and sources",
                "Where things come from",
                "Each account, what was found and any problem",
            ),
            KueSettings.Place("account", "Accounts and sources", "Other Google accounts", "Add another Google account"),
            KueSettings.Place(
                "account",
                "Accounts and sources",
                "Other cloud accounts",
                "Nextcloud, pCloud, Koofr, storage boxes (WebDAV)",
            ),
            KueSettings.Place("account", "Accounts and sources", "Dropbox", "Add a Dropbox account"),
            KueSettings.Place("account", "Accounts and sources", "OneDrive", "Add a OneDrive account"),
            KueSettings.Place("account", "Accounts and sources", "Spotify", "Spotify Client ID"),
            KueSettings.Place("account", "Accounts and sources", "AcoustID", "AcoustID key"),
            KueSettings.Place("account", "Accounts and sources", "ListenBrainz", "ListenBrainz key"),
            KueSettings.Place("account", "Accounts and sources", "Discogs", "Discogs key for covers"),
            KueSettings.Place(
                "account",
                "Accounts and sources",
                "AI key",
                "AI key for Fix with AI (Google or OpenRouter)",
            ),
            KueSettings.Place("app", "Library and playback", "Library tools", "Match by name"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Match by sound, like Shazam"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Closest artist"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Write to the files"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Covers"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Not fixed"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Look for new music"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Find and write the genres"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Find duplicate songs"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Start the library again"),
            KueSettings.Place("app", "Library and playback", "Playback", "Cast to a TV or speaker"),
            KueSettings.Place("app", "Library and playback", "Sync and downloads", "Sync every"),
            KueSettings.Place(
                "app",
                "Library and playback",
                "Sync and downloads",
                "Download what my other devices download",
            ),
            KueSettings.Place("app", "Library and playback", "Sync and downloads", "Download only on Wi-Fi"),
            KueSettings.Place("privacy", "Privacy and storage", "Space on this phone", "Light downloads"),
            KueSettings.Place("app", "Library and playback", "Playback", "Play over mobile data"),
            KueSettings.Place("app", "Library and playback", "Playback", "Carry on long songs where you left off"),
            KueSettings.Place("app", "Library and playback", "Playback", "Go back on playing again"),
            KueSettings.Place("app", "Library and playback", "Playback", "Sleep timer fades over"),
            KueSettings.Place("app", "Library and playback", "Playback", "Your own sleep time"),
            KueSettings.Place("app", "Library and playback", "Playback", "Karaoke"),
            KueSettings.Place("app", "Library and playback", "Sound profiles", "Follow the genre"),
            KueSettings.Place("app", "Library and playback", "Playback", "Remember shuffle"),
            KueSettings.Place("app", "Library and playback", "Playback", "Pause for other apps and calls"),
            KueSettings.Place("app", "Library and playback", "Playback", "Play when headphones are plugged in"),
            KueSettings.Place("app", "Library and playback", "Playback", "Play when Bluetooth connects"),
            KueSettings.Place("app", "Library and playback", "Playback", "Volume in KueSounds"),
            KueSettings.Place("app", "Library and playback", "Playback", "Even loudness"),
            KueSettings.Place("app", "Library and playback", "Playback", "Songs kept to play again"),
            KueSettings.Place("look", "Look and feel", null, "Black background"),
            KueSettings.Place("look", "Look and feel", null, "Lock to portrait"),
            KueSettings.Place("look", "Look and feel", null, "Glass look"),
            KueSettings.Place("look", "Look and feel", null, "Large covers across"),
            KueSettings.Place("look", "Look and feel", null, "Opens on"),
            KueSettings.Place("look", "Look and feel", null, "Parts shown under Music"),
            KueSettings.Place("app", "Library and playback", "Sound profiles", "Equaliser for music"),
            KueSettings.Place("app", "Library and playback", "Sound profiles", "Bass, surround and louder for music"),
            KueSettings.Place("app", "Library and playback", "Sound profiles", "Equaliser for podcasts and radio"),
            KueSettings.Place("app", "Library and playback", "Sound profiles", "Skip silences in podcasts"),
            KueSettings.Place("look", "Look and feel", null, "Theme"),
            KueSettings.Place("look", "Look and feel", null, "Text size"),
            KueSettings.Place("look", "Look and feel", null, "Stronger contrast"),
            KueSettings.Place("notices", "Notifications", null, "Progress in the pull-down"),
            KueSettings.Place("backup", "Backup and sync", "Backup", "Back up now"),
            KueSettings.Place("backup", "Backup and sync", "Backup", "Bring back a backup"),
            KueSettings.Place("backup", "Backup and sync", "Favourites", "Favourites synced with the Drive"),
            KueSettings.Place("backup", "Backup and sync", "Keep on this device", "Keep all my music on this device"),
            KueSettings.Place(
                "backup",
                "Backup and sync",
                "Keep on this device",
                "Keep favourites and playlists on this device",
            ),
            KueSettings.Place("privacy", "Privacy and storage", "Space on this phone", "Songs saved to the phone"),
            KueSettings.Place("privacy", "Privacy and storage", "Space on this phone", "Saved songs kept small"),
            KueSettings.Place("privacy", "Privacy and storage", "Space on this phone", "Room for saved songs"),
            KueSettings.Place("privacy", "Privacy and storage", "What leaves this phone", "What leaves this phone"),
            KueSettings.Place("privacy", "Privacy and storage", null, "Device permissions"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Auto fix files"),
            KueSettings.Place("app", "Library and playback", "Library tools", "Use mobile data"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueTV"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueVault"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Version"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Check for updates"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Auto update"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Show the welcome screen"),
            KueSettings.Place("help", "Help and about", "Problem report", "Copy problem report"),
        )
}

/** The small drawn signs used on buttons and rows. */
enum class Glyph {
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS,
    SHUFFLE,
    REPEAT,
    REPEAT_ONE,
    BACK,
    DOWN,
    CLOSE,
    SEARCH,
    GEAR,
    NOTE,
    DISC,
    FOLDER,
    PERSON,
    SAVE,
    HEART,
    HEART_FULL,
}

@Composable
fun Sign(glyph: Glyph, size: Dp, colour: Color) {
    Canvas(Modifier.size(size)) { drawGlyph(glyph, colour) }
}

private fun DrawScope.drawGlyph(g: Glyph, c: Color) {
    val w = size.width
    val u = w / 24f
    val line = Stroke(width = 2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(vararg pts: Float, close: Boolean = false): Path =
        Path().apply {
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
            drawRoundRect(
                c,
                Offset(6f * u, 4f * u),
                Size(4f * u, 16f * u),
                CornerRadius(u),
            )
            drawRoundRect(
                c,
                Offset(14f * u, 4f * u),
                Size(4f * u, 16f * u),
                CornerRadius(u),
            )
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
        Glyph.REPEAT,
        Glyph.REPEAT_ONE -> {
            drawPath(p(4f, 11f, 4f, 7f, 20f, 7f), c, style = line)
            drawPath(p(17f, 4f, 20f, 7f, 17f, 10f), c, style = line)
            drawPath(p(20f, 13f, 20f, 17f, 4f, 17f), c, style = line)
            drawPath(p(7f, 14f, 4f, 17f, 7f, 20f), c, style = line)
            if (g == Glyph.REPEAT_ONE)
                drawPath(p(11f, 11f, 12.5f, 10f, 12.5f, 14f), c, style = Stroke(1.6f * u, cap = StrokeCap.Round))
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
        Glyph.FOLDER ->
            drawPath(p(3f, 7f, 3f, 19f, 21f, 19f, 21f, 9f, 11f, 9f, 9f, 6f, 3f, 6f, close = true), c, style = line)
        Glyph.SAVE -> {
            drawPath(p(12f, 4f, 12f, 15f), c, style = line)
            drawPath(p(7f, 10f, 12f, 15f, 17f, 10f), c, style = line)
            drawPath(p(5f, 20f, 19f, 20f), c, style = line)
        }
        Glyph.HEART,
        Glyph.HEART_FULL -> {
            val heart =
                Path().apply {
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
     * An album: its sleeve with a music note on it and the record half out. The note sits in the middle of the sleeve:
     * the sleeve runs 2.5 to 14.5 across and 4.5 to 19.5 down, its middle 8.5, 12; the note runs 4.7 to 12.3 across and
     * 7.6 to 16.4 down, the same middle.
     */
    const val ALBUM =
        "M2.5 4.5h12v15h-12zM7.3 15.1V8.6l5-1v6.5M7.3 8.6l5-1M7.3 15.1a1.3 1.3 0 1 1-2.6 0 1.3 1.3 0 0 1 2.6 0zM12.3 14.1a1.3 1.3 0 1 1-2.6 0 1.3 1.3 0 0 1 2.6 0zM14.5 5a7 7 0 0 1 0 14M14.5 9.5a2.5 2.5 0 0 1 0 5"

    /**
     * The album icon has more lines in it, so they are drawn thinner. Every place that draws an icon by name goes
     * through this.
     */
    fun lineFor(icon: String, normal: Float): Float = if (icon == ALBUM) normal * 0.6f else normal

    /** A jukebox: its rounded top, the window in it, and the speaker grille below (the Jukebox view). */
    const val JUKEBOX = "M5 21V10a7 7 0 0 1 14 0v11zM8.5 14.5V11a3.5 3.5 0 0 1 7 0v3.5zM8.5 18h7"
    /** A singer's hand microphone: karaoke, the words on the cover. */
    const val KARAOKE =
        "M15 13a4.5 4.5 0 1 0 0-9 4.5 4.5 0 0 0 0 9zM11.8 9.6L4.3 17.6a1.2 1.2 0 0 0 0 1.7l.4.4a1.2 1.2 0 0 0 1.7 0l8-7.5M12.1 5.5l6.4 6.4"
    /** Sound bars, short to tall and back: Name that song. */
    const val WAVE = "M3 10.5v3M6 8v8M9 5.5v13M12 3.5v17M15 7v10M18 5v14M21 9.5v5"
    /** Relax: a lotus flower, five petals. */
    const val RELAX =
        "M12 18.5c-2.4-1.8-3.6-4.4-3.6-7.2 0-2.6 1.3-5 3.6-7 2.3 2 3.6 4.4 3.6 7 0 2.8-1.2 5.4-3.6 7.2zM8.6 9.8C7.1 8.9 5.8 8.6 4.7 8.6c-.4 3.6.6 6.6 3 8.4 1.2.9 2.7 1.4 4.3 1.5M15.4 9.8c1.5-.9 2.8-1.2 3.9-1.2.4 3.6-.6 6.6-3 8.4-1.2.9-2.7 1.4-4.3 1.5M4.8 11.7c-1.3 0-2.5.3-3.3.8 1 3.6 4.4 5.8 8.5 6M19.2 11.7c1.3 0 2.5.3 3.3.8-1 3.6-4.4 5.8-8.5 6"
    /** Meditation: three balanced stones, smaller going up. */
    const val MEDITATE =
        "M5 18.3a7 2.4 0 1 0 14 0 7 2.4 0 1 0-14 0zM7 13.2a5 2.1 0 1 0 10 0 5 2.1 0 1 0-10 0zM9 8.4a3 1.8 0 1 0 6 0 3 1.8 0 1 0-6 0z"
    /** Up next on Now playing: a list with a play arrow by its first line. Lines with a plus would read as "add". */
    const val UP_NEXT = "M4 5l4 2.5L4 10zM11 7.5h9M4 13h16M4 18.5h16"
    /** A square inside a square: pick all. */
    const val SELECT_ALL = "M4 4h16v16H4zM8.5 8.5h7v7h-7z"
    /** A list with a cross: clear it. */
    const val CLEAR = "M4 6h12M4 11h12M4 16h6M14 14l6 6M20 14l-6 6"
}
