// v2026.12.25
package art.kquinn.kuego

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import art.kquinn.kuego.KueSettings.surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** KueGo's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue. */
object K {
    val Page = Color(0xFF0E1626)
    val Panel = Color(0xFF16213A)
    val Raised = Color(0xFF263A63)
    /** The thin edge on fields, drop-downs and second-choice buttons, the same in every Kue app. */
    val Edge: Color
        get() = KueSettings.edgeColour(look)

    val Accent = Color(0xFFFFD23F)
    val Ink = Color.White
    /** Soft grey text; nearly white with Stronger contrast on (Settings › Look and feel). */
    val Soft: Color
        get() = if (KueSettings.contrast) Color(0xFFE8EDF5) else Color(0xFFB9C2D3)

    /** The light blue of the Kue K: the second word of every Kue app's name, and "where you are". */
    val KueBlue = Color(0xFF5CCEFF)
    val Dark = Color(0xFF111111)
    /** The name, KueGo, only: Unbounded SemiBold, as in every Kue app. Free under the SIL Open Font License. */
    val Unbounded = FontFamily(Font(R.font.unbounded_semibold, FontWeight.SemiBold))
    val Poppins =
        FontFamily(
            Font(R.font.poppins_regular, FontWeight.Normal),
            Font(R.font.poppins_bold, FontWeight.Bold),
            Font(R.font.poppins_bold, FontWeight.SemiBold),
        )

    val look =
        KueSettings.Look(
            page = Page,
            panel = Panel,
            raised = Raised,
            accent = Accent,
            onAccent = Dark,
            ink = Ink,
            soft = { Soft },
            font = Poppins,
        )
}

/** KueGo's own drawn icons, in the Kue style (24 by 24, drawn as lines). Drawn for Kue, never stock emoji. */
object GoIcons {
    /** A map pin. */
    const val PIN =
        "M12 21s-6.5-6.2-6.5-11a6.5 6.5 0 0 1 13 0c0 4.8-6.5 11-6.5 11zM12 12.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z"
    /** A journey: two ends joined by a winding way. */
    const val ROUTE =
        "M6 21a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM18 7a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM8 19h8a3 3 0 0 0 0-6H8a3 3 0 0 1 0-6h8"
    /** Where you are: a ring with a dot and four ticks. */
    const val NEAR =
        "M12 19a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM12 14.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5zM12 2v3M12 19v3M2 12h3M19 12h3"
    /** A folded map. */
    const val MAP = "M3 6.5l6-2.5 6 2.5 6-2.5v13.5l-6 2.5-6-2.5-6 2.5zM9 4v13.5M15 6.5V20"
    /** Line status: three lines, the last with a tick. */
    const val STATUS = "M4 6h16M4 11h16M4 16h8M14.5 16.5l2 2 3.5-4"
    /** A cab: a car with the sign on its roof. */
    const val CAB =
        "M5 17v-4.5L7 8h10l2 4.5V17zM3.5 17h17v2.5h-17zM7 19.5V21M17 19.5V21M10 5h4v3h-4zM8 14h.01M16 14h.01"
    /** A coach: a long bus with its windows. */
    const val COACH =
        "M4 5.5A1.5 1.5 0 0 1 5.5 4h13A1.5 1.5 0 0 1 20 5.5V17H4zM4 11h16M9 4v7M15 4v7M5.5 17v2.5h3V17M15.5 17v2.5h3V17M7.5 14h.01M16.5 14h.01"
    /** A bus from the front. */
    const val BUS =
        "M6.5 3h11A1.5 1.5 0 0 1 19 4.5V17H5V4.5A1.5 1.5 0 0 1 6.5 3zM5 7h14M5 12h14M8 14.5h.01M16 14.5h.01M6.5 17v3h2.5v-3M15 17v3h2.5v-3"
    /** A train from the front. */
    const val TRAIN =
        "M7.5 3h9A2.5 2.5 0 0 1 19 5.5V14a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V5.5A2.5 2.5 0 0 1 7.5 3zM5 10h14M12 3v7M8.5 13.5h.01M15.5 13.5h.01M8 17l-2.5 4M16 17l2.5 4"
    /** A person walking. */
    const val WALK =
        "M13.5 5a1.6 1.6 0 1 0 0-3.2 1.6 1.6 0 0 0 0 3.2zM10 21l2.2-6.5 2.8 2.8V21M8 12l2-4.5 3.5 1.2 2 3.3M10 7.5l2.2 7"
    /** A bicycle. */
    const val CYCLE =
        "M6 18.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM18 18.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM6 15l3.5-6h6L18 15M9.5 9L8 6.5H6.5M15.5 9l-1-3h2"
    /** A boat, for river buses. */
    const val BOAT = "M3 15l2 4h14l2-4zM6 15V9h12v6M12 9V4M9 6.5h6"
    /** Swap from and to. */
    const val SWAP = "M8 4v15M4.5 7.5L8 4l3.5 3.5M16 20V5M12.5 16.5L16 20l3.5-3.5"
    /** A clock: recent places, times. */
    const val CLOCK = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3.5 2"
    /** A house: home. */
    const val HOME = "M4 11l8-7 8 7M6 9.5V20h12V9.5M10 20v-5h4v5"
    /** Line maps: two lines crossing, with stops. */
    const val LINES = "M3 7h7.5a3 3 0 0 1 3 3v4a3 3 0 0 0 3 3H21M3 17h4a3 3 0 0 0 3-3V7M6 7h.01M18 17h.01M10 11h.01"
    /** Look again. */
    const val REFRESH = "M19 12a7 7 0 1 1-2.05-4.95M19 4.5v3.5h-3.5"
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

/** The start of a longer text: whole words, nothing loose at its end, and how to see the rest. */
internal fun begin(text: String, most: Int): String =
    if (text.length <= most) text
    else text.take(most).substringBeforeLast(' ').trimEnd(' ', ',', ';', ':', '.', '(', '-') + " · tap for more"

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

/** The top of every main page: the Kue K and KueGo (home), then the gear. */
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
            Spacer(Modifier.width(10.dp))
            Text(
                buildAnnotatedString {
                    append("Kue")
                    withStyle(SpanStyle(color = K.KueBlue)) { append("Go") }
                },
                color = K.Ink,
                fontSize = 20.sp,
                fontFamily = K.Unbounded,
                fontWeight = FontWeight.SemiBold,
            )
        }
        IconButton(KueSettings.Icons.GEAR, "Settings", onClick = onSettings)
    }
}

/** The pages, as a person moves between them. */
sealed class Screen {
    data object Hub : Screen()

    data object Settings : Screen()

    /** The journey planner, set to [how], going to [to] if known; [pick] opens the place search first. */
    data class Plan(val how: How, val to: Place?, val pick: Boolean = false) : Screen()

    data object Near : Screen()

    data object Map : Screen()

    data object Status : Screen()

    data object Coaches : Screen()

    data object Lines : Screen()
}

object Ui {
    @Composable
    fun App() {
        // The "KueGo … is on" notice needs Android's yes (13 on). Asked once, the first time it opens.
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
        LaunchedEffect(Go.told) {
            if (Go.told.isNotEmpty()) {
                delay(3500)
                Go.told = ""
            }
        }
        // Another app's place: the drive to it. Sent as words only, it is looked for by name first.
        LaunchedEffect(Go.asked) {
            val to = Go.asked ?: return@LaunchedEffect
            val found =
                if (to.pt != null) to
                else
                    withContext(Dispatchers.IO) {
                        runCatching { Find.places(to.name, Where.last).firstOrNull() }.getOrNull()
                    }
            if (found == null) Go.told = "Couldn't find " + to.name + "."
            else screen = Screen.Plan(How.DRIVE, found)
            Go.asked = null
        }
        BackHandler(enabled = screen != Screen.Hub) { screen = Screen.Hub }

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
                                    HubPage.Show(onSettings = { screen = Screen.Settings }, onGo = { screen = it })
                                Screen.Settings -> SettingsPage.Show(onBack = home)
                                // A new key each time, so a new journey starts fresh.
                                is Screen.Plan -> key(s) { PlanPage.Show(s.how, s.to, s.pick, home) }
                                Screen.Near -> NearPage.Show(home) { screen = Screen.Plan(How.TRANSPORT, it) }
                                Screen.Map -> MapPage.Show(home) { screen = Screen.Plan(How.TRANSPORT, it) }
                                Screen.Status -> StatusPage.Show(home)
                                Screen.Coaches -> CoachPage.Show(home)
                                Screen.Lines ->
                                    LinesPage.Show(null, false, home) { screen = Screen.Plan(How.TRANSPORT, it) }
                            }
                        }
                    }
                    KueMotion.Told(Go.told, K.look)
                    KueMotion.Told(Updates.doing, K.look)
                }
            }
        }
    }
}

/** A spinner and what is being done, for anything that takes time. */
@Composable
internal fun Working(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), color = K.KueBlue, strokeWidth = 2.5.dp)
        Spacer(Modifier.width(12.dp))
        Words(text, 13, K.Soft)
    }
}
