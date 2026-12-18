package art.kquinn.kuehealth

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
    // edge; the main one is yellow words.
    Row(
        modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { KueSettings.Icon(icon, 20.dp, if (main) K.Accent else K.Ink); Spacer(Modifier.width(10.dp)) }
        Words(text, 15, if (main) K.Accent else K.Ink, bold = main, modifier = Modifier.weight(1f, fill = false))
    }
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
}

object Ui {
    @Composable
    fun App() {
        var screen by remember { mutableStateOf<Screen>(Screen.Today) }
        LaunchedEffect(Health.told) { if (Health.told.isNotEmpty()) { delay(3500); Health.told = "" } }
        BackHandler(enabled = screen != Screen.Today) { screen = Screen.Today }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density, dens.fontScale * KueSettings.textScale),
        ) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Box(Modifier.weight(1f)) {
                        // The front page stays where it was; the others glide up over it (library no. 45).
                        TodayPage.Show(onSettings = { screen = Screen.Settings }, onDay = { d, p -> screen = Screen.Day(d, p) })
                        val still = Motion.still()
                        AnimatedContent(
                            screen, contentKey = { it::class }, label = "page",
                            transitionSpec = {
                                when {
                                    still -> EnterTransition.None togetherWith ExitTransition.None
                                    targetState == Screen.Today -> EnterTransition.None togetherWith (slideOutVertically(tween(300, easing = Motion.glide)) { it } + fadeOut(tween(300)))
                                    else -> (slideInVertically(tween(450, easing = Motion.glide)) { it } + fadeIn(tween(200))) togetherWith ExitTransition.None
                                }.using(null)
                            },
                        ) { s ->
                            val home = { screen = Screen.Today }
                            if (s == Screen.Today) Box(Modifier.fillMaxSize())
                            // Taps stop at the page on top.
                            else Box(Modifier.fillMaxSize().background(K.Page).pointerInput(Unit) {}) {
                                when (s) {
                                    Screen.Settings -> SettingsPage.Show(onBack = home)
                                    is Screen.Day -> Health.reading?.let { r -> DayPage.Show(r, s.date, s.part, onMove = { d, p -> screen = Screen.Day(d, p) }, onBack = home) }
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
