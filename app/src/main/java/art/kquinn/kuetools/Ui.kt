// v2026.12.31
package art.kquinn.kuetools

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import art.kquinn.kuetools.KueSettings.surface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * KueTools's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue; or the light
 * theme.
 */
object K {
    val Page: Color
        get() = KueSettings.colours.page

    val Panel: Color
        get() = KueSettings.colours.panel

    val Raised: Color
        get() = KueSettings.colours.raised

    /** The thin edge on fields, drop-downs and second-choice buttons, the same in every Kue app. */
    val Edge: Color
        get() = KueSettings.edgeColour(look)

    val Accent: Color
        get() = KueSettings.colours.accent

    val Ink: Color
        get() = KueSettings.colours.ink

    /** Softer text; nearly as strong as the rest with Stronger contrast on (Settings › Look and feel). */
    val Soft: Color
        get() = look.soft()

    /** The blue of the Kue K: "where you are". */
    val KueBlue: Color
        get() = KueSettings.colours.cue

    /** What is drawn on something filled with [Accent]. */
    val Dark: Color
        get() = KueSettings.colours.onAccent

    val Poppins =
        FontFamily(
            Font(R.font.poppins_regular, FontWeight.Normal),
            Font(R.font.poppins_bold, FontWeight.Bold),
            Font(R.font.poppins_bold, FontWeight.SemiBold),
        )

    private val darkLook = KueSettings.Dark.look(Poppins)
    private val lightLook = KueSettings.Light.look(Poppins)

    val look: KueSettings.Look
        get() = if (KueSettings.light) lightLook else darkLook
}

/** KueTools's own drawn icons, in the Kue style (24 by 24, drawn as lines). Drawn for Kue, never stock emoji. */
object ToolIcons {
    const val CALC =
        "M6.5 3h11A1.5 1.5 0 0 1 19 4.5v15a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 5 19.5v-15A1.5 1.5 0 0 1 6.5 3zM8 6.5h8v3H8zM8.5 13h.01M12 13h.01M15.5 13h.01M8.5 17h.01M12 17h.01M15.5 17h.01"
    const val LEVEL = "M3 9h18v6H3zM10 9v6M14 9v6M12 12h.01"
    const val SOUND = "M4 12h1.5M7 9v6M10 6v12M13 8.5v7M16 4.5v15M19 10v4M21 12h.01"
    const val COMPASS = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM15.5 8.5l-2 5-5 2 2-5z"
    const val TORCH = "M8 3h8v4l-2 3v10.5a1 1 0 0 1-1 1h-2a1 1 0 0 1-1-1V10L8 7zM8 7h8M12 13v2"
    const val CONVERT = "M4 8h13l-3-3M20 16H7l3 3"
    const val RULER = "M7 3h5v18H7zM7 6.5h2.5M7 10h3.5M7 13.5h2.5M7 17h3.5"
    const val SUMS = "M5 6h6M8 3v6M14 6h5M5.8 15.8l4.4 4.4M10.2 15.8l-4.4 4.4M14 16.5h5M14 20h5"
    const val DATES = "M4 6h16v14H4zM4 10.5h16M8.5 3.5v5M15.5 3.5v5M8 14h3M13 17h3"
    const val TALL = "M6 3v18M3.5 5.5L6 3l2.5 2.5M3.5 18.5L6 21l2.5-2.5M13 21v-9l4-4 4 4v9zM16 21v-4h2v4"
    const val SPEED = "M4 18a9 9 0 1 1 16 0M12 14l4-5.5M12 15.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3zM6 14h.01M8 9h.01M18 14h.01"
    const val LIGHT = "M9 17h6M10 20h4M12 3a6 6 0 0 0-3.5 10.9c.4.3.5.8.5 1.1v2h6v-2c0-.3.1-.8.5-1.1A6 6 0 0 0 12 3z"
    const val SHAKE = "M6 4h12v16H6zM12 16.5a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM8.5 6.2h.01M3 9v6M21 9v6M10 11.5c1.3 1.3 2.7 1.3 4 0"
    const val CHIRP = "M12 14a5 5 0 1 0 0-10 5 5 0 0 0 0 10zM12 10h.01M5 17c2 2 4.4 3 7 3s5-1 7-3M8 17.2c1.2.7 2.5 1 4 1s2.8-.3 4-1"
    const val HUM = "M3 12c1.5-6 3-6 4.5 0s3 6 4.5 0 3-6 4.5 0 3 6 4.5 0"
    const val TUNER = "M8 3v7a4 4 0 0 0 8 0V3M12 14v7M4 8v3M20 8v3"
    const val BEAT = "M9 4h6l3.5 16h-13zM7 15h10M12 15l5.5-8"
    const val MAGNIFY = "M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13zM15.2 15.2L20 20M8 10.5h5M10.5 8v5"
    const val CODES = "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2.5v2.5H14zM17.5 17.5H20V20h-2.5zM19.5 14v.01M14 19.5v.01"
    const val METAL = "M5 4h4v8a3 3 0 0 0 6 0V4h4v8a7 7 0 0 1-14 0zM5 8h4M15 8h4"
    const val TIMER = "M7 4h10M7 20h10M8 4v3.5l4 4.5 4-4.5V4M8 20v-3.5l4-4.5 4 4.5V20"
    const val WATCH = "M12 21a7.5 7.5 0 1 0 0-15 7.5 7.5 0 0 0 0 15zM12 9.5v4M10 3h4M12 3v3M18 6l1.5 1.5"
    const val COUNT = "M5 5v14M9 5v14M13 5v14M17 5v14M3 16L19 8"
    const val DICE = "M5 5h14v14H5zM8.5 8.5h.01M15.5 8.5h.01M12 12h.01M8.5 15.5h.01M15.5 15.5h.01"
    const val WIFI = "M3 9.5c5-4.7 13-4.7 18 0M6 13c3.4-3.2 8.6-3.2 12 0M9 16.5c1.7-1.6 4.3-1.6 6 0M12 19.5h.01"
    const val CHECK = "M7 3h10v18H7zM9.5 12l2 2 3.5-4M11 18.5h2"
    const val DRIP = "M12 4c3.5 4.5 5.5 7.5 5.5 10.5a5.5 5.5 0 0 1-11 0C6.5 11.5 8.5 8.5 12 4z"
    const val STOP = "M7 7h10v10H7z"
    const val BACKSPACE = "M9 5.5h10.5A1.5 1.5 0 0 1 21 7v10a1.5 1.5 0 0 1-1.5 1.5H9L3 12zM12 9.5l5 5M17 9.5l-5 5"
    const val REFRESH = "M19 12a7 7 0 1 1-2.05-4.95M19 4.5v3.5h-3.5"
    const val SOS =
        "M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"
    const val SCREEN =
        "M7 3h10a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 17 21H7a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 7 3zM11 18h2"
}

/** Words, never cut short with "…" (every Kue app). */
@Composable
internal fun Words(
    text: String,
    size: Int = 15,
    colour: Color = K.Ink,
    bold: Boolean = false,
    modifier: Modifier = Modifier,
    centre: Boolean = false,
) {
    Text(
        text,
        color = colour,
        fontSize = size.sp,
        fontFamily = K.Poppins,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        lineHeight = (size * 1.3f).sp,
        textAlign = if (centre) TextAlign.Center else null,
        modifier = modifier,
    )
}

/**
 * Something to press: its icon and words, with no fill and no edge (only the TV draws boxes, for the remote); the main
 * one is yellow words. Its words can't be selected, or a quick second tap would pick out the word in place of pressing.
 */
@Composable
internal fun Button(
    text: String,
    main: Boolean = false,
    modifier: Modifier = Modifier,
    icon: String? = null,
    onClick: () -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    DisableSelection {
        Row(
            with(KueMotion) { modifier.dips(touch).flush() }
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(touch, LocalIndication.current, role = Role.Button, onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                KueSettings.Icon(icon, 20.dp, if (main) K.Accent else K.Ink)
                Spacer(Modifier.width(10.dp))
            }
            Words(text, 15, if (main) K.Accent else K.Ink, bold = main, modifier = Modifier.weight(1f, fill = false))
        }
    }
}

/**
 * The space round an action's words is for the finger only: on the page, its words start on the same edge as the rest.
 */
private fun Modifier.flush() = layout { m, room ->
    val out = 12.dp.roundToPx()
    val p = m.measure(room.offset(horizontal = out))
    layout((p.width - out).coerceAtLeast(0), p.height) { p.place(-out / 2, 0) }
}

/** A drawn icon to press, with its name read out; yellow when on. */
@Composable
internal fun IconButton(
    icon: String,
    label: String,
    on: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val touch = remember { MutableInteractionSource() }
    Box(
        with(KueMotion) { modifier.dips(touch, 0.9f) }
            .size(KueSettings.TITLE_ROW)
            .clip(RoundedCornerShape(12.dp))
            .clickable(touch, LocalIndication.current, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        KueSettings.Icon(icon, 22.dp, if (on) K.Accent else K.Ink)
    }
}

/**
 * A page's header, the same on every Kue page: the handle, the name in the middle and any button at the right, in one
 * box. The whole of it is the pull area: pull it down and the page follows the finger and closes; a tap on the handle
 * closes it too. A [form] closes only from here, not by a pull on the page under it.
 */
@Composable
internal fun Title(
    text: String,
    onBack: (() -> Unit)? = null,
    form: Boolean = false,
    end: (@Composable () -> Unit)? = null,
) {
    val page = KueMotion.page(onBack, form)
    val drag =
        if (onBack == null || page == null) Modifier
        else
            Modifier.draggable(
                rememberDraggableState { page.drag(it) },
                Orientation.Vertical,
                onDragStopped = { page.letGo(it) },
            )
    Box(
        Modifier.fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
            .surface(K.look)
            .then(drag)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier.fillMaxWidth()
                    .height(KueSettings.HEAD_STRIP)
                    .then(
                        if (onBack != null) Modifier.clickable(onClickLabel = "Back", onClick = onBack) else Modifier
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (onBack != null) KueSettings.Handle(page?.stretch ?: 0f, K.look)
            }
            Box(
                Modifier.fillMaxWidth().heightIn(min = KueSettings.HEAD_ROW).padding(bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text,
                    modifier = Modifier.padding(horizontal = 56.dp),
                    color = K.Ink,
                    fontSize = KueSettings.TITLE_SP.sp,
                    fontFamily = K.Poppins,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        // In the middle of the whole box, so a button keeps its full size in the shorter header.
        if (end != null)
            Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) { end() }
    }
}

/** The top of every main page: the Kue K and KueTools (home), then the gear. */
@Composable
internal fun TopBar(onHome: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp)
            .height(KueSettings.TITLE_ROW),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Home", onClick = onHome),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(R.drawable.kue_mark), contentDescription = null, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(8.dp))
            Image(
                painterResource(R.drawable.kue_word),
                contentDescription = "Tools",
                modifier = Modifier.height(36.dp),
                colorFilter = ColorFilter.tint(K.Ink),
            )
        }
        IconButton(KueSettings.Icons.GEAR, "Settings", onClick = onSettings)
    }
}

/** The pages, as a person moves between them. */
sealed class Screen {
    data object Hub : Screen()

    data object Settings : Screen()

    data class Tool(val key: String) : Screen()
}

object Ui {
    @Composable
    fun App() {
        KueSettings.Bars()
        // The "KueTools … is on" notice needs Android's yes (13 on). Asked once, the first time it opens.
        val noticeContext = LocalContext.current
        val askNotices =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                Report.note("notices allowed: $ok")
                if (ok) Reopen.catchUp(noticeContext)
            }
        LaunchedEffect(Unit) {
            if (Reopen.mayAsk(noticeContext)) askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        var screen by remember { mutableStateOf<Screen>(Screen.Hub) }
        LaunchedEffect(Tools.told) {
            if (Tools.told.isNotEmpty()) {
                delay(3500)
                Tools.told = ""
            }
        }
        BackHandler(enabled = screen != Screen.Hub) { screen = Screen.Hub }
        // A tool tapped on KueTools' panel on KuePhone's home screen.
        LaunchedEffect(KuePanels.asked) {
            KuePanels.asked?.let {
                screen = Screen.Tool(it)
                KuePanels.asked = null
            }
        }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Box(Modifier.weight(1f)) {
                        val home = { screen = Screen.Hub }
                        KueMotion.Pages(screen, Screen.Hub, K.Page) { s ->
                            when (s) {
                                Screen.Hub ->
                                    HubPage.Show(
                                        onSettings = { screen = Screen.Settings },
                                        onOpen = {
                                            Tools.use(it)
                                            screen = Screen.Tool(it)
                                        },
                                    )
                                Screen.Settings -> SettingsPage.Show(onBack = home)
                                is Screen.Tool ->
                                    when (s.key) {
                                        "calc" -> CalcPage.Show(home)
                                        "level" -> LevelPage.Show(home)
                                        "sound" -> SoundPage.Show(home)
                                        "compass" -> CompassPage.Show(home)
                                        "torch" -> TorchPage.Show(home)
                                        "convert" -> ConvertPage.Show(home)
                                        "sums" -> EverydayPage.Show(home)
                                        "dates" -> DatesPage.Show(home)
                                        "tall" -> TallPage.Show(home)
                                        "speed" -> SpeedPage.Show(home)
                                        "light" -> LightPage.Show(home)
                                        "shake" -> ShakePage.Show(home)
                                        "chirp" -> ChirpPage.Show(home)
                                        "hum" -> HumPage.Show(home)
                                        "tuner" -> TunerPage.Show(home)
                                        "beat" -> BeatPage.Show(home)
                                        "magnify" -> MagnifyPage.Show(home)
                                        "codes" -> CodesPage.Show(home)
                                        "metal" -> MetalPage.Show(home)
                                        "timer" -> TimerPage.Show(home)
                                        "watch" -> StopwatchPage.Show(home)
                                        "count" -> CountPage.Show(home)
                                        "decide" -> DecidePage.Show(home)
                                        "wifi" -> WifiPage.Show(home)
                                        "check" -> CheckPage.Show(home)
                                        else -> RulerPage.Show(home)
                                    }
                            }
                        }
                    }
                    KueMotion.Told(Tools.told, K.look)
                    KueMotion.Told(Updates.doing, K.look)
                }
            }
        }
    }
}
