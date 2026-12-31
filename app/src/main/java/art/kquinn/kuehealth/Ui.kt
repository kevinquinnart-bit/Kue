// v2026.12.31.4
package art.kquinn.kuehealth

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.layout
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
import art.kquinn.kuehealth.KueSettings.surface
import java.time.LocalDate
import kotlinx.coroutines.delay

/**
 * KueHealth's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue; or the light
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

/** KueHealth's own drawn icons, in the Kue style (24 by 24, drawn as lines). */
object HealthIcons {
    const val HEART =
        "M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.2a4.3 4.3 0 0 1 7.5 2.6C19.5 15.4 12 20 12 20zM4.5 12h3.5l1.5-2.5 2.5 5 1.5-2.5h6"
    /** A pair of shoe prints. */
    const val LEFT =
        "M5.25 2.78C8.21 2.32 10.09 4.55 10.26 7.56C10.33 9.27 9.35 10.13 9.47 11.53C9.63 12.52 10.21 13.03 10.32 14.33C10.49 16.03 9.64 17.07 8.26 17.29C6.68 17.54 5.63 16.70 5.38 15.12C5.16 13.73 5.25 13.01 4.75 11.77C3.93 9.78 2.82 8.54 2.67 6.33C2.54 4.23 3.57 3.05 5.25 2.78Z"
    const val RIGHT =
        "M18.75 6.78C15.79 6.32 13.91 8.55 13.74 11.56C13.67 13.27 14.65 14.13 14.53 15.53C14.37 16.52 13.79 17.03 13.68 18.33C13.51 20.03 14.36 21.07 15.74 21.29C17.32 21.54 18.37 20.70 18.62 19.12C18.84 17.73 18.75 17.01 19.25 15.77C20.07 13.78 21.18 12.54 21.33 10.33C21.46 8.23 20.43 7.05 18.75 6.78Z"
    const val STEPS = LEFT + RIGHT
    const val FLAME =
        "M12 3c.5 3.5 5 5.5 5 10.5a5 5 0 0 1-10 0c0-2.2 1-3.6 2.2-4.8.3 1.4 1 2.2 1.8 2.5C10.7 8 11 5 12 3z"
    const val RUN =
        "M14.5 5.5a1.7 1.7 0 1 0 0-3.4 1.7 1.7 0 0 0 0 3.4zM6.5 10.5l3.5-3 3.5 1.5-2.5 4.5 3 3v4M13.5 9l2 2.5h3M11 13.5l-2 3.5H5"
    const val CLOCK = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7.5V12l3 2"
    const val DROP = "M12 3.5c3.5 4 5.5 6.8 5.5 10a5.5 5.5 0 0 1-11 0c0-3.2 2-6 5.5-10zM9.5 14a2.5 2.5 0 0 0 2.5 2.5"
    const val DROPS =
        "M9 5c3 3.5 4.5 6 4.5 8.5a4.5 4.5 0 0 1-9 0C4.5 11 6 8.5 9 5zM16.5 11c2 2.3 3 4 3 5.5a3 3 0 0 1-5 2.2"
    const val GLASS = "M6 4h12l-1.5 16h-9zM6.7 11h10.6"
    const val SCALES =
        "M5 4.5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-13a1 1 0 0 1 1-1zM8 11.5a4 4 0 0 1 8 0zM12 11.5l1.5-2.5"
    const val PULSE = "M3 12.5h4l2-6 4 12 2.5-7 1.5 2.5h4"
    const val LUNGS = "M12 4v8M12 12l-3 2M12 12l3 2M9 8c-3 1-5 5-5 9.5 0 2 2 2.5 5 1zM15 8c3 1 5 5 5 9.5 0 2-2 2.5-5 1z"
    const val GAUGE = "M4 17a8 8 0 1 1 16 0M12 17l4-5M4 17h2M18 17h2M12 9v1.5"
    const val BODY = "M12 6.5a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM6 9.5h12M12 9.5V15M9.5 21l2.5-6 2.5 6"
    const val PILL =
        "M8.5 20a4.5 4.5 0 0 1-3.2-7.7l7-7a4.5 4.5 0 0 1 6.4 6.4l-7 7A4.5 4.5 0 0 1 8.5 20zM8.8 8.8l6.4 6.4"
    const val FLASK = "M10 3.5h4M10.5 3.5v6L5.5 18a1.7 1.7 0 0 0 1.5 2.5h10a1.7 1.7 0 0 0 1.5-2.5l-5-8.5v-6M8 14.5h8"
    /** A month going round, with a drop in it. */
    const val CYCLE =
        "M20 12a8 8 0 1 1-2.6-5.9M20 3.5v4h-4M12 8.5c1.7 2 2.6 3.3 2.6 4.6a2.6 2.6 0 0 1-5.2 0c0-1.3.9-2.6 2.6-4.6z"
    const val PHONE =
        "M7.5 4l2.5 4.5-2 1.7a12 12 0 0 0 5.8 5.8l1.7-2L20 16.5v2.7a1.3 1.3 0 0 1-1.4 1.3A15.6 15.6 0 0 1 3.5 5.4 1.3 1.3 0 0 1 4.8 4z"
    const val CARD = "M4 6h16v12H4zM4 10h16M7 14.5h4"
    const val CARE = "M4.5 4.5h15v15h-15zM12 8.5v7M8.5 12h7"
    const val CROSS = "M6.5 6.5l11 11M17.5 6.5l-11 11"
    const val BEFORE = "M14.5 5.5L8 12l6.5 6.5"
    const val AFTER = "M9.5 5.5L16 12l-6.5 6.5"
    const val CAL = "M4.5 6.5h15v13h-15zM4.5 10.5h15M8.5 4v4M15.5 4v4"
    /** Five faces, stressed to relaxed. */
    val FACES =
        listOf(
            "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8 17c1-2 2.5-2.8 4-2.8s3 .8 4 2.8",
            "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8.5 16.2c1-1 2.2-1.4 3.5-1.4s2.5.4 3.5 1.4",
            "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8.5 15.5h7",
            "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8.5 14.8c1 1 2.2 1.4 3.5 1.4s2.5-.4 3.5-1.4",
            "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8 14c1 2 2.5 2.8 4 2.8s3-.8 4-2.8",
        )
    const val FACE =
        "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8.5 14.8c1 1 2.2 1.4 3.5 1.4s2.5-.4 3.5-1.4"
    const val MOON = "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"
    const val CHART = "M4 20h16M7 16.5V11M12 16.5V6M17 16.5v-8"
    const val WATCH =
        "M8 6.5h8a1.5 1.5 0 0 1 1.5 1.5v8a1.5 1.5 0 0 1-1.5 1.5H8A1.5 1.5 0 0 1 6.5 16V8A1.5 1.5 0 0 1 8 6.5zM9 6.5l.5-3h5l.5 3M9 17.5l.5 3h5l.5-3M12 9.5V12l1.5 1.5"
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

/** The top of every main page: the Kue K and KueHealth (home), then the gear. */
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
                contentDescription = "Health",
                modifier = Modifier.height(36.dp),
                colorFilter = ColorFilter.tint(K.Ink),
            )
        }
        IconButton(KueSettings.Icons.GEAR, "Settings", onClick = onSettings)
    }
}

/** The pages, as a person moves between them. */
sealed class Screen {
    data object Today : Screen()

    data object Settings : Screen()

    /** Reading the watch without its own app. */
    data object Watch : Screen()

    data class Day(val date: LocalDate, val part: Part) : Screen()

    data class One(val measure: Measure) : Screen()

    data object Body : Screen()

    data object Plans : Screen()

    data object Women : Screen()

    /** An appointment, a medicine, a test over time, one result (blank: a new one), and the doctor's summary. */
    data class Visit(val id: String) : Screen()

    data class Pill(val id: String) : Screen()

    data class Tests(val name: String) : Screen()

    data class Test(val id: String, val name: String) : Screen()

    data object Doctor : Screen()

    /** Symptoms and what goes with them, checks of oneself, slow breathing, the emergency card, and giving up. */
    data object Feel : Screen()

    data object Self : Screen()

    data object Breathe : Screen()

    data object Card : Screen()

    data object Quit : Screen()

    /** Readings brought in from other places, and one kind of them year by year. */
    data object Past : Screen()

    data class Years(val part: Part) : Screen()

    /** GP, prescriptions and private cover; one contact (blank: a new one). */
    data object Care : Screen()

    data class Carer(val id: String) : Screen()
}

object Ui {
    /** The word KuePhone's card sends with the reading tapped there. */
    const val SHOW = "art.kquinn.kue.SHOW_HEALTH"

    /** A reading KuePhone's card asked for, until its page is open. */
    var asked by mutableStateOf<String?>(null)

    /** The three main pages, along the bottom. */
    private val tabs =
        listOf(
            Triple("today", "Today", HealthIcons.STEPS),
            Triple("readings", "Readings", HealthIcons.CHART),
            Triple("record", "Record", KueSettings.Icons.DOCUMENT),
        )
    private var tab by mutableStateOf("today")

    @Composable
    fun App() {
        KueSettings.Bars()
        // The pages open, the front page first; Back takes the last one off.
        var pages by remember { mutableStateOf(listOf<Screen>(Screen.Today)) }
        val go = { s: Screen -> pages = pages + s }
        val back = { if (pages.size > 1) pages = pages.dropLast(1) }
        // From KuePhone's card: that reading's page over the front page. A day page waits for the day's readings.
        LaunchedEffect(asked, Health.reading) {
            val key = asked ?: return@LaunchedEffect
            val day = Health.reading?.days?.lastOrNull()?.date
            val s: Screen =
                when (key) {
                    "steps",
                    "distance" -> Screen.Day(day ?: return@LaunchedEffect, Part.STEPS)
                    "sleep" -> Screen.Day(day ?: return@LaunchedEffect, Part.SLEEP)
                    "heart" -> Screen.Day(day ?: return@LaunchedEffect, Part.HEART)
                    "calories" -> Screen.One(Measure.CALORIES)
                    "oxygen" -> Screen.One(Measure.OXYGEN)
                    "watch" -> Screen.Watch
                    else -> Screen.Today
                }
            pages = if (s == Screen.Today) listOf(Screen.Today) else listOf(Screen.Today, s)
            asked = null
        }
        LaunchedEffect(Health.told) {
            if (Health.told.isNotEmpty()) {
                delay(3500)
                Health.told = ""
            }
        }
        BackHandler(enabled = pages.size > 1) { back() }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Box(Modifier.weight(1f)) {
                        // Another day in the day page changes it in place; every other page opens over the one it came
                        // from.
                        KueMotion.Stack(
                            pages,
                            K.Page,
                            same = { a, b -> a == b || (a is Screen.Day && b is Screen.Day) },
                        ) { s ->
                            when (s) {
                                Screen.Settings ->
                                    SettingsPage.Show(
                                        onPast = { go(Screen.Past) },
                                        onWatch = { go(Screen.Watch) },
                                        onBack = back,
                                    )
                                Screen.Watch -> WatchPage.Show(back)
                                is Screen.Day ->
                                    Health.reading?.let { r ->
                                        DayPage.Show(
                                            r,
                                            s.date,
                                            s.part,
                                            onMove = { d, p -> pages = pages.dropLast(1) + Screen.Day(d, p) },
                                            onBack = back,
                                        )
                                    }
                                is Screen.One -> OnePage.Show(s.measure, back)
                                Screen.Body -> BodyPage.Show(back)
                                Screen.Plans -> PlansPage.Show(back)
                                Screen.Women -> WomenPage.Show(go, back)
                                is Screen.Visit -> VisitPage.Show(s.id, back)
                                is Screen.Pill -> PillPage.Show(s.id, back)
                                is Screen.Tests -> TestsPage.Show(s.name, go, back)
                                is Screen.Test -> TestPage.Show(s.id, s.name, back)
                                Screen.Doctor -> DoctorPage.Show(back)
                                Screen.Feel -> FeelPage.Show(back)
                                Screen.Self -> SelfPage.Show(back)
                                Screen.Breathe -> BreathePage.Show(back)
                                Screen.Card -> CardPage.Show(back)
                                Screen.Quit -> QuitPage.Show(back)
                                Screen.Past -> PastPage.Show(go, back)
                                Screen.Care -> CarePage.Show(go, back)
                                is Screen.Carer -> CarerPage.Show(s.id, back)
                                is Screen.Years -> YearsPage.Show(s.part, back)
                                Screen.Today ->
                                    TodayPage.Show(
                                        tab,
                                        tabs.map { it.first },
                                        onHome = { tab = "today" },
                                        onSettings = { go(Screen.Settings) },
                                        onGo = go,
                                    )
                            }
                        }
                        // The day's goal, the moment it is reached: one short burst, once a day (library no. 56).
                        var cheering by remember { mutableStateOf(false) }
                        val steps = Health.reading?.days?.lastOrNull()?.steps ?: 0L
                        LaunchedEffect(steps >= Health.stepGoal) {
                            if (steps > 0 && steps >= Health.stepGoal && Health.cheer()) cheering = true
                        }
                        if (cheering) Motion.Confetti { cheering = false }
                    }
                    KueMotion.Told(Health.told, K.look)
                    KueMotion.Told(Updates.doing, K.look)
                    KueMotion.Fold(pages.last() == Screen.Today) { KueSettings.Bar(tabs, tab, K.look) { tab = it } }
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
