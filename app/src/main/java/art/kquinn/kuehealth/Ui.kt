package art.kquinn.kuehealth

// v0.6 (19 December 2026): opens on the page for a reading tapped in KuePhone's card.
// v0.5 (18 December 2026): women's health and units.
// v0.4 (18 December 2026): pages for readings, body age, plans and the record; Back goes back one page.
// v0.3 (18 December 2026): the day page, and pages that glide up over the front page and back down.
// v0.1 (13 December 2026): the first KueHealth. No box buttons on a phone (Kevin, 12 December 2026).

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.draggable
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** KueHealth's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue. */
object K {
    val Page = Color(0xFF0E1626)
    val Panel = Color(0xFF16213A)
    val Raised = Color(0xFF263A63)
    /** The thin edge on fields, drop-downs and second-choice buttons, the same in every Kue app. */
    val Edge: Color get() = Soft.copy(alpha = 0.45f)
    val Accent = Color(0xFFFFD23F)
    val Ink = Color.White
    /** Soft grey text; nearly white with Stronger contrast on (Settings › Look and feel). */
    val Soft: Color get() = if (KueSettings.contrast) Color(0xFFE8EDF5) else Color(0xFFB9C2D3)
    /** The light blue of the Kue K: the second word of every Kue app's name, and "where you are". */
    val KueBlue = Color(0xFF5CCEFF)
    val Dark = Color(0xFF111111)
    /** The name, KueHealth, only: Unbounded SemiBold, as in every Kue app. Free under the SIL Open Font License. */
    val Unbounded = FontFamily(Font(R.font.unbounded_semibold, FontWeight.SemiBold))
    val Poppins = FontFamily(
        Font(R.font.poppins_regular, FontWeight.Normal),
        Font(R.font.poppins_bold, FontWeight.Bold),
        Font(R.font.poppins_bold, FontWeight.SemiBold),
    )

    val look = KueSettings.Look(
        page = Page, panel = Panel, raised = Raised, accent = Accent, onAccent = Dark, ink = Ink,
        soft = { Soft }, font = Poppins,
    )
}

/** KueHealth's own drawn icons, in the Kue style (24 by 24, drawn as lines). Drawn for Kue, never stock emoji. */
object HealthIcons {
    const val HEART = "M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.2a4.3 4.3 0 0 1 7.5 2.6C19.5 15.4 12 20 12 20zM4.5 12h3.5l1.5-2.5 2.5 5 1.5-2.5h6"
    const val STEPS = "M8 3.5c1.7 0 2.5 1.8 2.5 4s-.8 4.5-2.5 4.5S5.5 9.7 5.5 7.5 6.3 3.5 8 3.5zM6 14.5h4l-.3 2.2a1.8 1.8 0 0 1-3.4 0zM16 8.5c1.7 0 2.5 1.8 2.5 4s-.8 4.5-2.5 4.5-2.5-2.3-2.5-4.5.8-4 2.5-4zM14 19.5h4"
    const val FLAME = "M12 3c.5 3.5 5 5.5 5 10.5a5 5 0 0 1-10 0c0-2.2 1-3.6 2.2-4.8.3 1.4 1 2.2 1.8 2.5C10.7 8 11 5 12 3z"
    const val RUN = "M14.5 5.5a1.7 1.7 0 1 0 0-3.4 1.7 1.7 0 0 0 0 3.4zM6.5 10.5l3.5-3 3.5 1.5-2.5 4.5 3 3v4M13.5 9l2 2.5h3M11 13.5l-2 3.5H5"
    const val CLOCK = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7.5V12l3 2"
    const val DROP = "M12 3.5c3.5 4 5.5 6.8 5.5 10a5.5 5.5 0 0 1-11 0c0-3.2 2-6 5.5-10zM9.5 14a2.5 2.5 0 0 0 2.5 2.5"
    const val DROPS = "M9 5c3 3.5 4.5 6 4.5 8.5a4.5 4.5 0 0 1-9 0C4.5 11 6 8.5 9 5zM16.5 11c2 2.3 3 4 3 5.5a3 3 0 0 1-5 2.2"
    const val GLASS = "M6 4h12l-1.5 16h-9zM6.7 11h10.6"
    const val SCALES = "M5 4.5h14a1 1 0 0 1 1 1v13a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-13a1 1 0 0 1 1-1zM8 11.5a4 4 0 0 1 8 0zM12 11.5l1.5-2.5"
    const val PULSE = "M3 12.5h4l2-6 4 12 2.5-7 1.5 2.5h4"
    const val LUNGS = "M12 4v8M12 12l-3 2M12 12l3 2M9 8c-3 1-5 5-5 9.5 0 2 2 2.5 5 1zM15 8c3 1 5 5 5 9.5 0 2-2 2.5-5 1z"
    const val GAUGE = "M4 17a8 8 0 1 1 16 0M12 17l4-5M4 17h2M18 17h2M12 9v1.5"
    const val BODY = "M12 6.5a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM6 9.5h12M12 9.5V15M9.5 21l2.5-6 2.5 6"
    const val PILL = "M8.5 20a4.5 4.5 0 0 1-3.2-7.7l7-7a4.5 4.5 0 0 1 6.4 6.4l-7 7A4.5 4.5 0 0 1 8.5 20zM8.8 8.8l6.4 6.4"
    const val FLASK = "M10 3.5h4M10.5 3.5v6L5.5 18a1.7 1.7 0 0 0 1.5 2.5h10a1.7 1.7 0 0 0 1.5-2.5l-5-8.5v-6M8 14.5h8"
    /** A month going round, with a drop in it. */
    const val CYCLE = "M20 12a8 8 0 1 1-2.6-5.9M20 3.5v4h-4M12 8.5c1.7 2 2.6 3.3 2.6 4.6a2.6 2.6 0 0 1-5.2 0c0-1.3.9-2.6 2.6-4.6z"
    const val CROSS = "M6.5 6.5l11 11M17.5 6.5l-11 11"
    const val BEFORE = "M14.5 5.5L8 12l6.5 6.5"
    const val AFTER = "M9.5 5.5L16 12l-6.5 6.5"
    const val CAL = "M4.5 6.5h15v13h-15zM4.5 10.5h15M8.5 4v4M15.5 4v4"
    /** Five faces, stressed to relaxed. */
    val FACES = listOf(
        "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8 17c1-2 2.5-2.8 4-2.8s3 .8 4 2.8",
        "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8.5 16.2c1-1 2.2-1.4 3.5-1.4s2.5.4 3.5 1.4",
        "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8.5 15.5h7",
        "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8.5 14.8c1 1 2.2 1.4 3.5 1.4s2.5-.4 3.5-1.4",
        "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8 14c1 2 2.5 2.8 4 2.8s3-.8 4-2.8",
    )
    const val FACE = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9 9.5v.8M15 9.5v.8M8.5 14.8c1 1 2.2 1.4 3.5 1.4s2.5-.4 3.5-1.4"
    const val MOON = "M20 14.5A8 8 0 1 1 9.5 4a6.5 6.5 0 0 0 10.5 10.5z"
    const val CHART = "M4 20h16M7 16.5V11M12 16.5V6M17 16.5v-8"
    const val WATCH = "M8 6.5h8a1.5 1.5 0 0 1 1.5 1.5v8a1.5 1.5 0 0 1-1.5 1.5H8A1.5 1.5 0 0 1 6.5 16V8A1.5 1.5 0 0 1 8 6.5zM9 6.5l.5-3h5l.5 3M9 17.5l.5 3h5l.5-3M12 9.5V12l1.5 1.5"
}

/** Words, never cut short with "…" (every Kue app). */
@Composable
internal fun Words(text: String, size: Int = 15, colour: Color = K.Ink, bold: Boolean = false, modifier: Modifier = Modifier) {
    Text(text, color = colour, fontSize = size.sp, fontFamily = K.Poppins, fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, lineHeight = (size * 1.3f).sp, modifier = modifier)
}

@Composable
internal fun Button(text: String, main: Boolean = false, modifier: Modifier = Modifier, icon: String? = null, onClick: () -> Unit) {
    // NO BOX BUTTONS ON A PHONE (Kevin, 12 December 2026: "Don't want loads of pop ups with clunky box buttons, it looks
    // dreadful and the only app of all the Kue range that needs that in places is the TV"). Icon and words, no fill, no
    // edge; the main one is yellow words. Its words can't be selected: a quick second tap was taken as picking out the
    // word, and the press was lost.
    androidx.compose.foundation.text.selection.DisableSelection { Row(
        modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { KueSettings.Icon(icon, 20.dp, if (main) K.Accent else K.Ink); Spacer(Modifier.width(10.dp)) }
        Words(text, 15, if (main) K.Accent else K.Ink, bold = main, modifier = Modifier.weight(1f, fill = false))
    } }
}

/** A square icon button, 44 by 44, with its name read out and shown when held. */
@Composable
internal fun IconButton(icon: String, label: String, on: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        // No box (see Button): the icon alone, yellow when on.
        modifier.size(KueSettings.TITLE_ROW).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { KueSettings.Icon(icon, 22.dp, if (on) K.Accent else K.Ink) }
}

/** A page's title row: the back square on the left, the name, and anything else on the right. */
@Composable
internal fun Title(text: String, onBack: (() -> Unit)? = null, end: (@Composable () -> Unit)? = null) {
    // THE Kue page header, as in KueSounds (Kevin, 6 December 2026: "a consistent approach ... one big pullable area"):
    // the handle strip, the name in the middle, buttons on the right; no Back button. The whole of it is the pull area:
    // pull it down past the line and the page goes back, else it springs back; a tap on the handle goes back too.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val pull = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    val closeAt = with(androidx.compose.ui.platform.LocalDensity.current) { 110.dp.toPx() }
    val drag = if (onBack == null) Modifier else Modifier.draggable(
        orientation = androidx.compose.foundation.gestures.Orientation.Vertical,
        state = androidx.compose.foundation.gestures.rememberDraggableState { d -> scope.launch { pull.snapTo((pull.value + d).coerceAtLeast(0f)) } },
        onDragStopped = { v ->
            if (pull.value > closeAt || v > 1_500f) { pull.snapTo(0f); onBack() }
            else pull.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f))
        },
    )
    // In one box, the same on every Kue page (Kevin, 7 December 2026: "match box style").
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp).graphicsLayer { translationY = pull.value * 0.5f }
            .clip(RoundedCornerShape(16.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(16.dp)).then(drag).padding(horizontal = 8.dp, vertical = 0.dp),
    ) {
        val stretch = (pull.value / closeAt).coerceIn(0f, 1f)
        Box(
            Modifier.fillMaxWidth().height(KueSettings.HANDLE_STRIP)
                .then(if (onBack != null) Modifier.clickable(onClickLabel = "Back", onClick = onBack) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (onBack != null) Box(Modifier.size(width = (44 + 20 * stretch).dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(if (stretch >= 1f) K.Accent else K.Soft.copy(alpha = 0.6f)))
        }
        Box(Modifier.fillMaxWidth().height(KueSettings.TITLE_ROW).padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Text(
                text, modifier = Modifier.padding(horizontal = 56.dp), color = K.Ink, fontSize = KueSettings.TITLE_SP.sp, fontFamily = K.Poppins,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            if (end != null) Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) { end() }
        }
    }
}

/** The top of every main page: the Kue K and KueHealth (home), then the gear. */
@Composable
internal fun TopBar(onHome: () -> Unit, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp).height(KueSettings.TITLE_ROW), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Home", onClick = onHome), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.kue_mark), contentDescription = null, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                buildAnnotatedString { append("Kue"); withStyle(SpanStyle(color = K.KueBlue)) { append("Health") } },
                color = K.Ink, fontSize = 20.sp, fontFamily = K.Unbounded, fontWeight = FontWeight.SemiBold,
            )
        }
        IconButton(KueSettings.Icons.GEAR, "Settings", onClick = onSettings)
    }
}

/** The pages, as a person moves between them. */
sealed class Screen {
    data object Today : Screen()
    data object Settings : Screen()
    data class Day(val date: java.time.LocalDate, val part: Part) : Screen()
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
}

object Ui {
    /** The word KuePhone's card sends with the reading tapped there. */
    const val SHOW = "art.kquinn.kue.SHOW_HEALTH"

    /** A reading KuePhone's card asked for, until its page is open. */
    var asked by mutableStateOf<String?>(null)

    @Composable
    fun App() {
        // The pages open, the front page first; Back takes the last one off.
        var pages by remember { mutableStateOf(listOf<Screen>(Screen.Today)) }
        val go = { s: Screen -> pages = pages + s }
        val back = { if (pages.size > 1) pages = pages.dropLast(1) }
        // From KuePhone's card: that reading's page over the front page. A day page waits for the day's readings.
        LaunchedEffect(asked, Health.reading) {
            val key = asked ?: return@LaunchedEffect
            val day = Health.reading?.days?.lastOrNull()?.date
            val s: Screen = when (key) {
                "steps", "distance" -> Screen.Day(day ?: return@LaunchedEffect, Part.STEPS)
                "sleep" -> Screen.Day(day ?: return@LaunchedEffect, Part.SLEEP)
                "heart" -> Screen.Day(day ?: return@LaunchedEffect, Part.HEART)
                "calories" -> Screen.One(Measure.CALORIES)
                "oxygen" -> Screen.One(Measure.OXYGEN)
                else -> Screen.Today
            }
            pages = if (s == Screen.Today) listOf(Screen.Today) else listOf(Screen.Today, s)
            asked = null
        }
        LaunchedEffect(Health.told) { if (Health.told.isNotEmpty()) { delay(3500); Health.told = "" } }
        BackHandler(enabled = pages.size > 1) { back() }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density, dens.fontScale * KueSettings.textScale),
        ) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Box(Modifier.weight(1f)) {
                        // The front page stays where it was; the others glide up over it (library no. 45).
                        // Covered, it is out of sight for a screen reader too.
                        Box(if (pages.size > 1) Modifier.clearAndSetSemantics {} else Modifier) { TodayPage.Show(onSettings = { go(Screen.Settings) }, onGo = go) }
                        val still = Motion.still()
                        AnimatedContent(
                            pages, contentKey = { l -> l.last().let { if (it is Screen.Day) Screen.Day::class else it } }, label = "page",
                            transitionSpec = {
                                when {
                                    still -> EnterTransition.None togetherWith ExitTransition.None
                                    // Going back: the page on top glides down off the one under it.
                                    targetState.size < initialState.size -> EnterTransition.None togetherWith (slideOutVertically(tween(300, easing = Motion.glide)) { it } + fadeOut(tween(300)))
                                    else -> (slideInVertically(tween(450, easing = Motion.glide)) { it } + fadeIn(tween(200))) togetherWith ExitTransition.None
                                }.using(null).apply { targetContentZIndex = targetState.size.toFloat() }
                            },
                        ) { l ->
                            val s = l.last()
                            if (s == Screen.Today) Box(Modifier.fillMaxSize())
                            // Taps stop at the page on top.
                            else Box(Modifier.fillMaxSize().background(K.Page).pointerInput(Unit) {}) {
                                when (s) {
                                    Screen.Settings -> SettingsPage.Show(onBack = back)
                                    is Screen.Day -> Health.reading?.let { r -> DayPage.Show(r, s.date, s.part, onMove = { d, p -> pages = pages.dropLast(1) + Screen.Day(d, p) }, onBack = back) }
                                    is Screen.One -> OnePage.Show(s.measure, back)
                                    Screen.Body -> BodyPage.Show(back)
                                    Screen.Plans -> PlansPage.Show(back)
                                    Screen.Women -> WomenPage.Show(go, back)
                                    is Screen.Visit -> VisitPage.Show(s.id, back)
                                    is Screen.Pill -> PillPage.Show(s.id, back)
                                    is Screen.Tests -> TestsPage.Show(s.name, go, back)
                                    is Screen.Test -> TestPage.Show(s.id, s.name, back)
                                    Screen.Doctor -> DoctorPage.Show(back)
                                    Screen.Today -> {}
                                }
                            }
                        }
                        // The day's goal, the moment it is reached: one short burst, once a day (library no. 56).
                        var cheering by remember { mutableStateOf(false) }
                        val steps = Health.reading?.days?.lastOrNull()?.steps ?: 0L
                        LaunchedEffect(steps >= Health.stepGoal) { if (steps > 0 && steps >= Health.stepGoal && Health.cheer()) cheering = true }
                        if (cheering) Motion.Confetti { cheering = false }
                    }
                    if (Health.told.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().background(K.Raised).padding(horizontal = 20.dp, vertical = 10.dp)) { Words(Health.told, 14) }
                    }
                    if (Updates.doing.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().background(K.Raised).padding(horizontal = 20.dp, vertical = 10.dp)) { Words(Updates.doing, 14) }
                    }
                }
            }
        }
    }
}

/** A spinner and what is being done, for anything that takes time. */
@Composable
internal fun Working(text: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), color = K.KueBlue, strokeWidth = 2.5.dp)
        Spacer(Modifier.width(12.dp))
        Words(text, 14, K.Soft)
    }
}
