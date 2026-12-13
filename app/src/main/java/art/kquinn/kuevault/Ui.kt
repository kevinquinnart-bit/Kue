package art.kquinn.kuevault

// v2026.12.12: no box buttons on a phone (Kevin, 12 December 2026).

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.draggable
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import kotlinx.coroutines.launch

/** KueVault's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue. */
/**
 * The row that is chosen gets a short cyan bar at its left instead of a box round it (Kevin, 12 December 2026: no boxes
 * round list or choice rows on a phone; cyan marks where you are, the same as KueSounds).
 */
internal fun Modifier.nowMark(on: Boolean): Modifier = if (!on) this else this.drawBehind {
    val w = 3.dp.toPx()
    val h = size.height * 0.6f
    drawRoundRect(K.KueBlue, topLeft = androidx.compose.ui.geometry.Offset(0f, (size.height - h) / 2f), size = androidx.compose.ui.geometry.Size(w, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2f))
}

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
    val Warn = Color(0xFFF28C38)
    /** The light blue of the Kue K: the second word of every Kue app's name. */
    val KueBlue = Color(0xFF5CCEFF)
    /** The name, KueVault, only: Unbounded SemiBold, as in every Kue app. Free under the SIL Open Font License. */
    val Unbounded = FontFamily(androidx.compose.ui.text.font.Font(R.font.unbounded_semibold, FontWeight.SemiBold))
    val Poppins = FontFamily(
        Font(R.font.poppins_regular, FontWeight.Normal),
        Font(R.font.poppins_bold, FontWeight.Bold),
        Font(R.font.poppins_bold, FontWeight.SemiBold),
    )
}

/** The screens, as a person moves between them. */
sealed class Screen {
    data object Hub : Screen()
    /** Everything in every place, with search. */
    data object Library : Screen()
    data object Places : Screen()
    data object Settings : Screen()
    /** One section's files. */
    data class Files(val section: Section) : Screen()
    /** Choosing which place [section] lives in. */
    data class ChooseHome(val section: Section) : Screen()
    /** Choosing where [section] keeps its backup copy ([archive] false) or its archive ([archive] true). */
    data class ChooseKeep(val section: Section, val archive: Boolean) : Screen()
    /** Choosing what kind of place to connect; [forSection] lives there once it's connected. */
    data class AddPlace(val forSection: Section?) : Screen()
    /** Typing in a home computer's details; [again]: a place already connected whose password is wanted again. */
    data class HomeForm(val forSection: Section?, val again: Place? = null) : Screen()
    /** Moving to a new phone: what comes back by itself, and the phone's photos and videos. */
    data object NewPhone : Screen()
    /** Everything the person owns. */
    data object Things : Screen()
    data class ThingView(val id: String) : Screen()
    /** The ways of adding a thing: scanning a receipt, a photo of the label, a file, Amazon orders, or typing. */
    data object AddThing : Screen()
    /** The form for a thing; [brought]: a paper waiting to go with it once it's kept, as [kind]. */
    data class EditThing(val draft: Thing, val isNew: Boolean, val brought: Work.Brought? = null, val kind: Paper = Paper.RECEIPT) : Screen()
    /** Choosing which Amazon orders become things. */
    data class Amazon(val orders: List<Reader.Order>) : Screen()
    /** Asking the manuals: one thing's ([thingId]) or everything's (null). */
    data class Ask(val thingId: String?) : Screen()
    /** Something shared into KueVault from another app. */
    data object Shared : Screen()
    /** Mail: the archive out of Gmail, and one archived email. */
    data object Mail : Screen()
    data class MailOpen(val hit: MailHit) : Screen()
}

/** What the screens ask the app to do that only the app can: the phone's own pickers and Google's page. */
class Asks(
    /** Connects a Google account; the section, when given, then lives in it. */
    val addGoogle: (Section?) -> Unit,
    val signInAgain: (String) -> Unit,
    /** The phone's file picker; what is picked goes into the section's place. */
    val pickFiles: (Section) -> Unit,
)

/**
 * Words, never cut short with "…" (Kevin, 26 November 2026: nothing truncated at the normal text size, in every Kue
 * app). [lines] is kept for older callers and no longer limits; the words take the lines they need.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
internal fun Words(text: String, size: Int = 15, colour: Color = K.Ink, bold: Boolean = false, lines: Int = 2, modifier: Modifier = Modifier) {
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
        // A drawn Kue icon, never an emoji.
        if (icon != null) { KueSettings.Icon(icon, 20.dp, if (main) K.Accent else K.Ink); Spacer(Modifier.width(10.dp)) }
        Words(text, 15, if (main) K.Accent else K.Ink, bold = main, modifier = Modifier.weight(1f, fill = false))
    }
}

@Composable
internal fun Meter(fraction: Float, colour: Color, height: Int = 6) {
    Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(height.dp)).background(K.Raised)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height.dp).clip(RoundedCornerShape(height.dp)).background(colour))
    }
}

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

/** Each section's drawn Kue icon, drawn in the section's own colour. */
internal fun iconOf(s: Section): String = when (s) {
    Section.PHOTOS -> KueSettings.Icons.PHOTO
    Section.MUSIC -> KueSettings.Icons.MUSIC
    Section.FILMS -> KueSettings.Icons.FILM
    Section.DOCUMENTS -> KueSettings.Icons.DOCUMENT
    Section.THINGS -> KueSettings.Icons.THINGS
    Section.BACKUPS -> KueSettings.Icons.BACKUP
    Section.MAIL -> MailIcons.MAIL
}

/** Where KueVault Shrink, the Windows program, is downloaded. */
const val SHRINK = "https://github.com/kevinquinnart-bit/Kue/releases/download/kueshrink/KueVaultShrink.exe"

object Ui {
    @Composable
    fun App(asks: Asks) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var screen by remember { mutableStateOf<Screen>(Screen.Hub) }
        BackHandler(enabled = screen != Screen.Hub) {
            screen = when (val s = screen) {
                is Screen.HomeForm -> if (s.again != null) Screen.Places else Screen.AddPlace(s.forSection)
                Screen.NewPhone -> Screen.Settings
                is Screen.ThingView, Screen.AddThing, is Screen.Amazon -> Screen.Things
                is Screen.EditThing -> if (s.isNew) Screen.Things else Screen.ThingView(s.draft.id)
                is Screen.Ask -> s.thingId?.let { Screen.ThingView(it) } ?: Screen.Things
                is Screen.AddPlace -> s.forSection?.let { Screen.ChooseHome(it) } ?: Screen.Places
                is Screen.MailOpen -> Screen.Mail
                is Screen.ChooseHome -> if (s.section == Section.MAIL) Screen.Mail else Screen.Hub
                else -> Screen.Hub
            }
        }
        LaunchedEffect(Incoming.count) { if (Incoming.waiting()) screen = Screen.Shared }
        LaunchedEffect(Vault.places.size) { if (Vault.places.isNotEmpty()) { Work.readSpace(context); Work.readLibrary(context); Work.keepUp(context) } }

        // Settings › Look and feel › Text size: every word in the app drawn bigger or smaller.
        val dens = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density, dens.fontScale * KueSettings.textScale),
        ) {
        Column(Modifier.fillMaxSize().background(K.Page).safeDrawingPadding()) {
            Box(Modifier.weight(1f)) {
                when (val s = screen) {
                    Screen.Hub -> Hub(
                        onOpen = { section ->
                            screen = when {
                                section == Section.THINGS -> Screen.Things
                                section == Section.MAIL -> Screen.Mail
                                Vault.homeOf(section) == null && Library.of(section).isEmpty() -> Screen.ChooseHome(section)
                                else -> Screen.Files(section)
                            }
                        },
                        onSettings = { screen = Screen.Settings },
                        onHome = { screen = Screen.Hub },
                    )
                    Screen.Library -> LibraryScreen()
                    Screen.Places -> Places(asks, onAdd = { screen = Screen.AddPlace(null) }, onChoose = { screen = Screen.ChooseHome(it) }, onPassword = { screen = Screen.HomeForm(null, it) })
                    Screen.Settings -> Settings(onNewPhone = { screen = Screen.NewPhone }, onPlaces = { screen = Screen.Places }) { screen = Screen.Hub }
                    Screen.NewPhone -> NewPhone { screen = Screen.Settings }
                    Screen.Things, is Screen.ThingView, Screen.AddThing, is Screen.EditThing, is Screen.Amazon, is Screen.Ask, Screen.Shared ->
                        ThingsUi.Show(s) { screen = it }
                    Screen.Mail -> MailUi.Show(onBack = { screen = Screen.Hub }, onChoosePlace = { screen = Screen.ChooseHome(Section.MAIL) }, onOpen = { screen = Screen.MailOpen(it) })
                    is Screen.MailOpen -> MailUi.Open(s.hit) { screen = Screen.Mail }
                    is Screen.Files -> Files(s.section, asks, onBack = { screen = Screen.Hub }, onMove = { screen = Screen.ChooseHome(s.section) }, onKeep = { archive -> screen = Screen.ChooseKeep(s.section, archive) })
                    is Screen.ChooseKeep -> ChooseKeep(s.section, s.archive, onDone = { screen = Screen.Files(s.section) })
                    is Screen.ChooseHome -> ChooseHome(
                        s.section,
                        onPick = pick@{ id, move ->
                            // Mail's backup copy goes to a home computer only: copying mail out of one Google account
                            // into another to stay under the free space is what Google's rules forbid.
                            if (s.section == Section.MAIL && Vault.place(id)?.kind != PlaceKind.HOME) {
                                Work.problem = "Mail's backup copy goes on your home computer. Google's rules don't allow moving mail into another Google account to save space."
                                return@pick
                            }
                            if (s.section == Section.MAIL) { Vault.setHome(s.section, id); Work.told = "Mail's backup copy goes to " + (Vault.place(id)?.label ?: "") + "."; screen = Screen.Mail; return@pick }
                            val before = Vault.homeOf(s.section)
                            Vault.setHome(s.section, id)
                            val to = Vault.place(id)
                            Work.told = s.section.title + " now lives in " + (to?.label ?: "") + "."
                            if (move && before != null && to != null && before.id != to.id) scope.launch { Work.told = Work.moveSection(context, s.section, before, to) }
                            screen = if (s.section == Section.THINGS) Screen.Things else Screen.Files(s.section)
                        },
                        onAdd = { screen = Screen.AddPlace(s.section) },
                        onBack = { screen = Screen.Hub },
                    )
                    is Screen.AddPlace -> AddPlace(
                        s.forSection,
                        onGoogle = { screen = s.forSection?.let { Screen.Hub } ?: Screen.Places; asks.addGoogle(s.forSection) },
                        onHome = { screen = Screen.HomeForm(s.forSection) },
                        onBack = { screen = s.forSection?.let { Screen.ChooseHome(it) } ?: Screen.Places },
                    )
                    is Screen.HomeForm -> HomeForm(s.forSection, s.again, onDone = { screen = if (s.forSection != null) Screen.Hub else Screen.Places }, onBack = { screen = if (s.again != null) Screen.Places else Screen.AddPlace(s.forSection) })
                }
            }
            if (Work.doing.isNotEmpty()) Box(Modifier.fillMaxWidth().background(K.Raised).padding(horizontal = 20.dp, vertical = 10.dp)) { Words(Work.doing, 14) }
            if (Work.told.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().background(K.Raised).clickable { Work.told = "" }.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Words(Work.told + "  ·  tap to close", 14, lines = 4)
                }
            }
            if (Work.problem.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().background(Color(0xFF5A2A1A)).clickable { Work.problem = "" }.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Words(Work.problem + "  ·  tap to close", 14, lines = 4)
                }
            }
            Updates.offer?.let { latest ->
                // The same offer in every Kue app (Kevin, 10 December 2026: "Have them perform all the same way").
                var updating by remember { mutableStateOf("") }
                var reopenNote by remember { mutableStateOf("") }
                Row(Modifier.fillMaxWidth().background(K.Panel).padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val quietNow = Updates.quiet(context)
                    Words(
                        if (updating.isNotEmpty()) updating
                        else if (reopenNote.isNotEmpty()) reopenNote
                        else "KueVault " + latest.name + " is ready." + if (quietNow) " Update now, or it goes on when you leave KueVault." else "",
                        14, modifier = Modifier.weight(1f),
                    )
                    if (updating.isEmpty()) Button("Update", main = true) {
                        if (!Updates.mayInstall(context)) {
                            Updates.openInstallPermission(context)
                        } else if (!Updates.mayReopen(context) && !Updates.askedReopen(context)) {
                            // Once: Android's switch that lets KueVault open itself again after the update. Turned down, the
                            // update still goes on next tap, with a notice to open it.
                            Updates.markAskedReopen(context)
                            reopenNote = "Turn on \"Allow display over other apps\" so KueVault opens again by itself after updating, then come back and tap Update."
                            Updates.openReopenPermission(context)
                        } else {
                            updating = "Putting version " + latest.name + " on…"
                            scope.launch {
                                val word = Updates.updateByHand(context) { updating = it }
                                if (Updates.offer == null) Updates.offer = latest.takeIf { !word.startsWith("Putting") }
                                updating = ""
                                if (!word.startsWith("Putting")) Work.told = word
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    if (updating.isEmpty()) Button("Not now") { Updates.putOff = latest.code; Updates.offer = null }
                }
            }
            Nav(screen) { screen = it }
        }
        }
    }

    @Composable
    private fun Nav(now: Screen, go: (Screen) -> Unit) {
        Row(Modifier.fillMaxWidth().background(K.Panel).padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceAround) {
            // Each with its drawn Kue icon above its name (Kevin, 24 November 2026).
            val items = listOf(
                Triple("Hub", Screen.Hub, KueSettings.Icons.HUB), Triple("My things", Screen.Things, KueSettings.Icons.THINGS),
                Triple("Search", Screen.Library, KueSettings.Icons.SEARCH), Triple("Places", Screen.Places, KueSettings.Icons.PLACES),
            )
            for ((label, target, icon) in items) {
                val on = now == target
                Column(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable { go(target) }.padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    KueSettings.Icon(icon, 22.dp, if (on) K.Accent else K.Soft)
                    Spacer(Modifier.height(3.dp))
                    Words(label, 12, if (on) K.Accent else K.Soft, bold = on, lines = 1)
                }
            }
        }
    }

    @Composable
    private fun Hub(onOpen: (Section) -> Unit, onSettings: () -> Unit, onHome: () -> Unit = {}) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp).height(KueSettings.TITLE_ROW), verticalAlignment = Alignment.CenterVertically) {
                // The K and the name: home, the same in every Kue app (Kevin, 25 November 2026).
                Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Home", onClick = onHome), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.kue_mark), contentDescription = null, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        buildAnnotatedString { append("Kue"); withStyle(SpanStyle(color = K.KueBlue)) { append("Vault") } },
                        // Unbounded, as every Kue app's name (Kevin, 1 December 2026); 20 is the width 24 was in Poppins.
                        color = K.Ink, fontSize = 20.sp, fontFamily = K.Unbounded, fontWeight = FontWeight.SemiBold,
                    )
                }
                Box(Modifier.size(KueSettings.TITLE_ROW).clip(RoundedCornerShape(12.dp)).clickable(onClick = onSettings), contentAlignment = Alignment.Center) { KueSettings.Icon(KueSettings.Icons.GEAR, 24.dp, K.Ink) }
            }
            val known = Vault.places.mapNotNull { Vault.quotas[it.id] }
            val used = known.sumOf { it.used }
            val total = known.sumOf { it.limit ?: 0L }
            Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(K.Panel).padding(16.dp)) {
                val n = Vault.places.size
                Words(if (n == 0) "Nothing connected yet" else "Your $n place" + (if (n == 1) "" else "s"), 13, K.Soft)
                Words(if (total > 0) Vault.size(used) + " of " + Vault.size(total) + " used" else "Choose a section to give it a place", 20, bold = true)
                Spacer(Modifier.height(10.dp))
                Meter(if (total > 0) used.toFloat() / total else 0f, K.Accent, 10)
                if (total > 0) { Spacer(Modifier.height(8.dp)); Words(Vault.size((total - used).coerceAtLeast(0)) + " free", 13, K.Soft) }
            }
            Spacer(Modifier.height(14.dp))
            LazyVerticalGrid(GridCells.Fixed(2), Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(Section.entries.toList()) { section -> Tile(section) { onOpen(section) } }
            }
        }
    }

    @Composable
    private fun Tile(section: Section, onClick: () -> Unit) {
        val home = Vault.homeOf(section)
        val q = home?.let { Vault.quotas[it.id] }
        val room = Vault.room(section, 0)
        val warn = room == Room.NEARLY_FULL || room == Room.FULL
        val colour = Color(section.colour)
        Column(
            // The Kue box: a fade from the raised shade down to the panel, with the thin edge (Kevin, 30 November 2026: the
            // same in every Kue app). A section with no place yet stays plain; one nearly full keeps its warning edge.
            Modifier.fillMaxWidth()
                .then(if (home == null) Modifier.clip(RoundedCornerShape(18.dp)).background(K.Page).border(2.dp, K.Raised, RoundedCornerShape(18.dp)) else with(KueSettings) { Modifier.kueBox(look) })
                .then(if (warn) Modifier.border(2.dp, K.Warn, RoundedCornerShape(18.dp)) else Modifier)
                .clickable(onClick = onClick).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            KueSettings.Icon(iconOf(section), 28.dp, colour)
            Words(section.title, 17, bold = true, lines = 1)
            if (home == null) Row(verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(KueSettings.Icons.PLUS, 14.dp, K.Accent, 2.4f)
                Spacer(Modifier.width(4.dp))
                Words("Choose its place", 13, K.Accent, bold = true)
            }
            else {
                Words(if (warn) (q!!.fraction * 100).toInt().toString() + "% full · " + home.label else home.label, 12, if (warn) K.Warn else K.Soft, lines = 1)
                if (q?.limit != null) Meter(q.fraction, if (warn) K.Warn else colour)
            }
        }
    }

    /** One section's files, from every place, newest first; new ones go to the section's own place. */
    @Composable
    private fun Files(section: Section, asks: Asks, onBack: () -> Unit, onMove: () -> Unit, onKeep: (Boolean) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val home = Vault.homeOf(section)
        val files = Library.of(section)
        val copyPlace = Vault.copyOf(section)
        val archivePlace = Vault.archiveOf(section)
        Column(Modifier.fillMaxSize()) {
            Title(section.title, onBack)
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable(onClick = onMove)) {
                    Words(home?.let { "Lives in " + it.label } ?: "No place yet", 13, K.Soft, lines = 1)
                    Words("Change", 12, K.Accent, bold = true, lines = 1)
                }
                if (home != null) Button("Add files", main = true, icon = KueSettings.Icons.PLUS) { asks.pickFiles(section) }
            }
            if (home != null) Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth().clickable { onKeep(false) }, verticalAlignment = Alignment.CenterVertically) {
                    Words("Backup copy", 13, K.Soft, lines = 1, modifier = Modifier.weight(1f))
                    Words(copyPlace?.label ?: "None · set one", 13, if (copyPlace == null) K.Accent else K.Ink, bold = copyPlace == null, lines = 1)
                }
                Row(Modifier.fillMaxWidth().clickable { if (copyPlace == null) Work.problem = "Set a backup copy first: archived files are always kept in two places." else onKeep(true) }, verticalAlignment = Alignment.CenterVertically) {
                    Words("Archive for older files", 13, K.Soft, lines = 1, modifier = Modifier.weight(1f))
                    Words(archivePlace?.label ?: if (copyPlace == null) "Needs a backup copy" else "None · set one", 13, if (archivePlace == null) K.Accent else K.Ink, bold = archivePlace == null, lines = 1)
                }
                if (copyPlace != null && Work.doing.isEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button("Copy now") { scope.launch { val n = Work.backupNow(context, section); if (n != null) Work.told = if (n == 0) "The backup copy is up to date." else "$n files copied to " + copyPlace.label + "."; if (n == null) Work.problem = Work.unreachable[copyPlace.id] ?: "The backup copy couldn't be reached." } }
                    if (archivePlace != null) Button("Archive now") { scope.launch { Work.told = Work.archiveNow(context, section, force = true) } }
                }
            }
            if (section.coming.isNotEmpty()) Words(section.coming + ".", 12, K.Soft, lines = 2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
            Spacer(Modifier.height(8.dp))
            when {
                files.isEmpty() && Work.reading -> Words("Reading your places…", 15, K.Soft, modifier = Modifier.padding(horizontal = 20.dp))
                files.isEmpty() -> Words(if (home == null) "Choose a place first." else "Nothing here yet. Tap Add files to put some in.", 15, K.Soft, modifier = Modifier.padding(horizontal = 20.dp))
                else -> ItemList(files, showSection = false)
            }
        }
    }

    /** Everything in every place: search as you type, narrow to one section, put in order. */
    @Composable
    private fun LibraryScreen() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var query by remember { mutableStateOf("") }
        var section by remember { mutableStateOf<Section?>(null) }
        var order by remember { mutableStateOf(Library.Order.NEWEST) }
        val labels = Vault.places.associate { it.id to it.label }
        val found = Library.search(Library.items.toList(), query, section, labels, order)
        Column(Modifier.fillMaxSize()) {
            Title("Search everything")
            Column(Modifier.padding(horizontal = 20.dp)) {
                Field("", query, "Name, kind of file or place: \"tax pdf\"") { query = it }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("All", section == null) { section = null }
                    for (s in Section.entries) Chip(s.title, section == s) { section = if (section == s) null else s }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Words(found.size.toString() + " file" + (if (found.size == 1) "" else "s") + if (Work.reading) " · reading your places…" else "", 12, K.Soft, lines = 1, modifier = Modifier.weight(1f))
                    // The second row of choices, in the Kue standard (Kevin, 25 November 2026).
                    for (o in Library.Order.entries) {
                        Spacer(Modifier.width(6.dp))
                        KueSettings.SubChip(o.title, o == order, look) { order = o }
                    }
                }
                if (!Work.reading) Words("Read again", 12, K.Accent, bold = true, lines = 1, modifier = Modifier.clickable { scope.launch { Work.readLibrary(context) } }.padding(vertical = 6.dp))
            }
            Spacer(Modifier.height(6.dp))
            if (Vault.places.isEmpty()) Words("Connect a place first, in Places.", 15, K.Soft, modifier = Modifier.padding(horizontal = 20.dp))
            else if (found.isEmpty() && !Work.reading) Words(if (query.isBlank()) "Nothing in your places yet." else "Nothing matches.", 15, K.Soft, modifier = Modifier.padding(horizontal = 20.dp))
            else ItemList(found, showSection = true)
        }
    }

    @Composable
    internal fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
        Box(Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(if (on) K.Accent else K.Panel).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Words(text, 13, if (on) Color(0xFF111111) else K.Ink, bold = on, lines = 1)
        }
    }

    /** Files, each opening with a tap; ⋯ shows Open and Move to the bin. */
    @Composable
    private fun ItemList(files: List<Store.Item>, showSection: Boolean) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var holding by remember { mutableStateOf<Store.Item?>(null) }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(files, key = { it.placeId + "|" + it.id }) { item ->
                val date = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.UK).format(java.util.Date(item.modifiedMs))
                val where = Vault.place(item.placeId)?.label ?: ""
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).nowMark(holding == item)
                        .clickable { if (holding == item) holding = null else scope.launch { Work.open(context, item) } }
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (showSection) { KueSettings.Icon(iconOf(item.section), 18.dp, Color(item.section.colour)); Spacer(Modifier.width(8.dp)) }
                        Words(item.name, 15, bold = true, modifier = Modifier.weight(1f))
                        Box(Modifier.clickable { holding = if (holding == item) null else item }.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) { KueSettings.Icon(KueSettings.Icons.MORE, 22.dp, K.Soft, filled = true) }
                    }
                    Words(Vault.size(item.size) + " · " + date + " · " + (if (showSection) item.section.title + " · " else "") + "in " + where, 12, K.Soft, lines = 1)
                    if (holding == item) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button("Open", main = true, icon = KueSettings.Icons.OPEN) { holding = null; scope.launch { Work.open(context, item) } }
                            Button("Move to the bin", icon = KueSettings.Icons.BIN) { holding = null; scope.launch { Work.bin(context, item) } }
                        }
                    }
                }
            }
        }
    }

    /** Every place connected: how full, what lives there, and anything it needs. */
    @Composable
    private fun Places(asks: Asks, onAdd: () -> Unit, onChoose: (Section) -> Unit, onPassword: (Place) -> Unit) {
        var confirm by remember { mutableStateOf<String?>(null) }
        Column(Modifier.fillMaxSize()) {
            Title("Places")
            Words("The storage you own and connected. Each section lives in one of them.", 13, K.Soft, lines = 2, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(10.dp))
            LazyColumn(Modifier.weight(1f).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Vault.places.toList(), key = { it.id }) { p ->
                    val q = Vault.quotas[p.id]
                    val sections = Vault.sectionsIn(p.id)
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).nowMark(confirm == p.id).clickable { confirm = if (confirm == p.id) null else p.id }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Words(p.kind.title, 12, K.Soft, lines = 1)
                        Row {
                            Words(p.label, 15, bold = true, lines = 1, modifier = Modifier.weight(1f))
                            if (q?.limit != null) Words(Vault.size(q.used) + " of " + Vault.size(q.limit), 13, K.Soft, lines = 1)
                        }
                        Words(if (sections.isEmpty()) "No section lives here" else sections.joinToString { it.title } + " live" + (if (sections.size == 1) "s" else "") + " here", 12, K.Soft)
                        if (q?.limit != null) Meter(q.fraction, if (q.fraction >= Vault.NEARLY) K.Warn else K.KueBlue)
                        if (p.id in Work.signInAgain) Button("Sign in again", main = true) { asks.signInAgain(p.email) }
                        Work.unreachable[p.id]?.let { Words(it, 12, K.Warn, lines = 3) }
                        if (p.kind == PlaceKind.HOME && Secrets.read(LocalContext.current, p.id) == null) Button("Type the password again", main = true) { onPassword(p) }
                        if (confirm == p.id) {
                            Words("Taking it out of KueVault leaves its files where they are." + if (sections.isNotEmpty()) " The sections living here will need a new place." else "", 12, K.Soft, lines = 3)
                            Button("Take this place out") { confirm = null; Vault.disconnect(p.id) }
                        }
                    }
                }
                item {
                    val homeless = Section.entries.filter { Vault.homeOf(it) == null }
                    if (homeless.isNotEmpty() && Vault.places.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Words("Still to give a place", 13, K.Soft)
                        for (s in homeless) Row(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(14.dp)).clickable { onChoose(s) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).clip(RoundedCornerShape(6.dp)).background(Color(s.colour)))
                            Spacer(Modifier.width(12.dp))
                            Words(s.title, 15, bold = true, modifier = Modifier.weight(1f))
                            Words("Choose", 13, K.Accent, bold = true)
                        }
                    }
                }
            }
            Column(Modifier.padding(20.dp)) { Button("Connect a place", main = true, modifier = Modifier.fillMaxWidth(), icon = KueSettings.Icons.PLUS, onClick = onAdd) }
        }
    }

    /**
     * Which place a section lives in: one of the places already connected, or a new one. When the section
     * already has files somewhere, the person is asked whether they move too.
     */
    @Composable
    private fun ChooseHome(section: Section, onPick: (String, Boolean) -> Unit, onAdd: () -> Unit, onBack: () -> Unit) {
        var asking by remember { mutableStateOf<String?>(null) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Title("Where should " + section.title + " live?", onBack)
            Words("New " + section.title.lowercase() + " go there.", 14, K.Soft, lines = 3, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(12.dp))
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val now = Vault.homes[section]
                val already = now?.let { id -> Library.of(section).filter { it.placeId == id } }.orEmpty()
                for (p in Vault.places) {
                    val q = Vault.quotas[p.id]
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).nowMark(p.id == now)
                        .clickable { if (p.id == now) onPick(p.id, false) else if (already.isEmpty()) onPick(p.id, false) else asking = p.id }.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Words(p.kind.title + if (p.id == now) " · now" else "", 12, K.Soft, lines = 1)
                        Words(p.label, 15, bold = true, lines = 1)
                        if (q?.limit != null) Words(Vault.size(q.free) + " free", 12, K.Soft, lines = 1)
                        if (asking == p.id) {
                            Words("Move the " + already.size + " " + section.title.lowercase() + " files (" + Vault.size(already.sumOf { it.size }) + ") already in " + (Vault.place(now)?.label ?: "") + " here too? Each original goes to its bin once its copy is safely in.", 13, K.Ink, lines = 5)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button("Move them too", main = true) { onPick(p.id, true) }
                                Button("Leave them") { onPick(p.id, false) }
                            }
                        }
                    }
                }
                Button("Connect a new place", main = true, modifier = Modifier.fillMaxWidth(), icon = KueSettings.Icons.PLUS, onClick = onAdd)
            }
        }
    }

    /** Where a section keeps its backup copy, or its archive. The archive needs a backup copy elsewhere. */
    @Composable
    private fun ChooseKeep(section: Section, archive: Boolean, onDone: () -> Unit) {
        BackHandler { onDone() }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Title(if (archive) section.title + ": archive" else section.title + ": backup copy", onDone)
            Words(
                if (archive) "When " + (Vault.homeOf(section)?.label ?: "its place") + " is 80% full, the oldest " + section.title.lowercase() + " go here until it is back to 70%. Each one leaves only once it is safely here and in the backup copy, so it is always in two places."
                else "A full second copy of everything in " + section.title + ", kept up to date whenever KueVault opens on Wi-Fi.",
                14, K.Soft, lines = 5, modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(12.dp))
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val now = if (archive) Vault.archives[section] else Vault.copies[section]
                val taken = setOfNotNull(Vault.homes[section], if (archive) Vault.copies[section] else null)
                // Never into a Google account: Google's Drive rules need its written permission for apps that back
                // up into Drive, and an archive there would only get round its storage limit (checked 24 Nov 2026).
                val choices = Vault.places.filter { it.id !in taken && it.kind != PlaceKind.GOOGLE }
                if (choices.isEmpty()) Words("Connect your own drive first: Places › Connect a place › Home computer or network drive. Backup copies and archives go to your own drives (and later OneDrive or Dropbox), not to Google accounts.", 14, K.Soft, lines = 5)
                for (p in choices) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).nowMark(p.id == now)
                        .clickable {
                            if (archive) { if (!Vault.setArchive(section, p.id)) Work.problem = "Set a backup copy in another place first." } else Vault.setCopy(section, p.id)
                            onDone()
                        }.padding(14.dp)) {
                        Words(p.kind.title + if (p.id == now) " · now" else "", 12, K.Soft, lines = 1)
                        Words(p.label, 15, bold = true, lines = 1)
                    }
                }
                if (now != null) Button(if (archive) "No archive" else "No backup copy", modifier = Modifier.fillMaxWidth()) {
                    if (archive) Vault.setArchive(section, null) else Vault.setCopy(section, null)
                    onDone()
                }
            }
        }
    }

    /** What kind of place to connect. */
    @Composable
    private fun AddPlace(forSection: Section?, onGoogle: () -> Unit, onHome: () -> Unit, onBack: () -> Unit) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Title("Connect a place", onBack)
            Words("Storage you own. More than one Google account is fine: each is its own place.", 14, K.Soft, lines = 3, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(12.dp))
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (kind in PlaceKind.entries) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp))
                            .then(if (kind.ready) Modifier.clickable { if (kind == PlaceKind.GOOGLE) onGoogle() else onHome() } else Modifier)
                            .padding(14.dp),
                    ) {
                        Words(kind.title, 16, if (kind.ready) K.Ink else K.Soft, bold = true)
                        Words(
                            when (kind) {
                                PlaceKind.GOOGLE -> "The phone asks which Google account"
                                PlaceKind.HOME -> "A shared folder on your computer or network drive, over the home Wi-Fi"
                                else -> kind.coming
                            },
                            12, K.Soft, lines = 2,
                        )
                    }
                }
            }
        }
    }

    /** A home computer's details: its name, the shared folder, and the computer's own sign-in. */
    @Composable
    private fun HomeForm(forSection: Section?, again: Place?, onDone: () -> Unit, onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var host by remember { mutableStateOf(again?.host.orEmpty()) }
        var share by remember { mutableStateOf(again?.share.orEmpty()) }
        var user by remember { mutableStateOf(again?.user.orEmpty()) }
        var password by remember { mutableStateOf("") }
        var saying by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Title("Home computer or network drive", onBack)
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Words("Share a folder first. On Windows: right-click the folder › Properties › Sharing › Share. On a network drive: its own settings page, under shared folders. Then type in:", 13, K.Soft, lines = 4)
                Field("Computer's name or address", host, "DESKTOP-KQ or 192.168.1.20") { host = it }
                Field("Shared folder's name", share, "Vault") { share = it }
                Field("The computer's sign-in name", user, "kevin") { user = it }
                Field("The computer's password", password, "", secret = true) { password = it }
                Words("The password stays on this phone, locked by the phone itself.", 12, K.Soft, lines = 2)
                if (saying.isNotEmpty()) Words(saying, 14, K.Warn, lines = 4)
                Button(if (busy) "Trying…" else "Connect", main = true, modifier = Modifier.fillMaxWidth()) {
                    if (busy) return@Button
                    busy = true
                    saying = ""
                    scope.launch {
                        val said = Work.connectHome(context, host, share, user, password)
                        busy = false
                        if (said == "Connected") {
                            val place = Vault.places.lastOrNull { it.kind == PlaceKind.HOME && it.host.equals(host.trim().removePrefix("\\\\").removePrefix("smb://").trimEnd('/', '\\'), true) }
                            if (forSection != null && place != null) Vault.setHome(forSection, place.id)
                            Work.told = (place?.label ?: "The computer") + " connected." + (forSection?.let { " " + it.title + " lives there now." } ?: "")
                            onDone()
                        } else saying = said
                    }
                }
            }
        }
    }

    @Composable
    internal fun Field(label: String, value: String, example: String, secret: Boolean = false, onChange: (String) -> Unit) {
        if (label.isNotEmpty()) Words(label, 13, K.Soft, lines = 1)
        Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 14.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty() && example.isNotEmpty()) Words(example, 15, K.Soft.copy(alpha = 0.5f), lines = 1)
            androidx.compose.foundation.text.BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(K.Accent),
                visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    /** Every Kue app's settings in the same eight groups (see KueSettings). One group open at a time. */
    private val look = KueSettings.Look(
        page = K.Page, panel = K.Panel, raised = K.Raised, accent = K.Accent, onAccent = Color(0xFF111111), ink = K.Ink,
        soft = { K.Soft }, font = K.Poppins,
    )

    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val settingsPlaces = listOf(
        KueSettings.Place("account", "Account", null, "Places and Google accounts"),
        KueSettings.Place("account", "Account", null, "Passwords"),
        KueSettings.Place("app", "KueVault", null, "Make films smaller first"),
        KueSettings.Place("app", "KueVault", null, "Copy the PC download link"),
        KueSettings.Place("look", "Look and feel", null, "Text size"),
        KueSettings.Place("look", "Look and feel", null, "Stronger contrast"),
        KueSettings.Place("notices", "Notifications", null, "Warranty reminders"),
        KueSettings.Place("backup", "Backup and sync", null, "Android's own backup"),
        KueSettings.Place("backup", "Backup and sync", null, "Moving to a new phone"),
        KueSettings.Place("privacy", "Privacy and storage", "What leaves this phone", "What leaves this phone"),
        KueSettings.Place("privacy", "Privacy and storage", null, "Permissions"),
        KueSettings.Place("privacy", "Privacy and storage", "Forget", "Forget everything on this phone"),
        KueSettings.Place("kue", "Your Kue apps", null, "KueTV"),
        KueSettings.Place("kue", "Your Kue apps", null, "KueSounds"),
        KueSettings.Place("help", "Help and about", "Version and updates", "Version"),
        KueSettings.Place("help", "Help and about", "Version and updates", "Check for updates"),
        KueSettings.Place("help", "Help and about", "Report for Claude", "Copy report for Claude"),
    )

    @Composable
    private fun Settings(onNewPhone: () -> Unit, onPlaces: () -> Unit, onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var forget by remember { mutableStateOf(false) }
        var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("app") }
        val toggle = { id: String -> open = if (open == id) "" else id }
        // Sections inside a group fold away too (Kevin, 25 November 2026); Search all settings opens the right one.
        var sections by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        // One open section a line. Not "|" between them: a section's own id has a "|" in it ("app|Fix the files"),
        // so split on "|" no section ever counted as open and none could be opened (Kevin, 25 November 2026).
        val sectionOpen = { id: String -> id in sections.split("\n") }
        // One section open at a time, as in every Kue app (Kevin, 27 November 2026).
        val flip = { id: String -> sections = if (sectionOpen(id)) "" else "\n" + id }
        var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        // Search all settings as an icon at the top right; the box shows once it is tapped (Kevin, 29 November 2026).
        var searching by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        androidx.activity.compose.BackHandler(enabled = searching) { searching = false; query = "" }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Title("Settings", onBack) { KueSettings.SearchButton(searching, look) { searching = !searching; if (!searching) query = "" } }
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (searching) KueSettings.Search(query, settingsPlaces, look, { query = it }, focus = true) { p ->
                    query = ""
                    searching = false
                    open = p.group
                    if (p.section != null && !sectionOpen(p.group + "|" + p.section)) flip(p.group + "|" + p.section)
                }
                // 1. Account: the Google accounts and other places KueVault keeps things in
                val googles = Vault.places.filter { it.kind == PlaceKind.GOOGLE }
                KueSettings.Group(
                    KueSettings.Icons.ACCOUNT, "Account",
                    if (Vault.places.isEmpty()) "Nothing connected yet" else Vault.places.size.let { "$it place" + if (it == 1) "" else "s" } + if (googles.isNotEmpty()) " · " + googles.first().label else "",
                    open == "account", look, { toggle("account") },
                ) {
                    if (Vault.places.isEmpty()) KueSettings.Note("No places connected yet.", look)
                    Vault.places.forEach { KueSettings.Fact(it.label, it.kind.title, look) }
                    Button("Places", modifier = Modifier.fillMaxWidth(), onClick = onPlaces)
                    KueSettings.Note("Passwords for Google accounts are kept by Google, not KueVault.", look)
                }

                // 2. KueVault itself
                KueSettings.Group(KueSettings.Icons.APP, "KueVault", "Make films smaller first", open == "app", look, { toggle("app") }) {
                    KueSettings.Heading("Make films smaller first", look)
                    Words("KueVault Shrink, on your Windows PC, makes films about half the size before they go in, looking the same and still playing on phones, Fire TV and KueTV. Download it on the PC from: " + SHRINK, 13, K.Soft, lines = 6)
                    Button("Copy the PC download link", modifier = Modifier.fillMaxWidth()) {
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.setPrimaryClip(android.content.ClipData.newPlainText("KueVault Shrink", SHRINK))
                        Work.told = "Link copied. Send it to yourself and open it on the PC."
                    }
                }

                // 3. Look and feel
                KueSettings.Group(
                    KueSettings.Icons.LOOK, "Look and feel",
                    "Text size " + (KueSettings.textStep + 1) + " of 5" + if (KueSettings.contrast) " · stronger contrast" else "",
                    open == "look", look, { toggle("look") },
                ) {
                    KueSettings.Scale("Text size", 5, KueSettings.textStep, look) { KueSettings.chooseTextStep(it) }
                    KueSettings.Toggle("Stronger contrast", "Grey writing drawn nearly white, easier to read.", KueSettings.contrast, look) { KueSettings.chooseContrast(it) }
                }

                // 4. Notifications: the warranty reminders
                val allowed = Reminders.allowed(context)
                KueSettings.Group(KueSettings.Icons.NOTICES, "Notifications", "Warranty reminders: " + if (allowed) "on" else "off", open == "notices", look, { toggle("notices") }) {
                    KueSettings.Toggle("Warranty reminders", "30 days and 7 days before a warranty in My things ends.", allowed, look) {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                    KueSettings.Note("Turned on and off in the phone's own settings, which open when you tap it.", look)
                }

                // 5. Backup and sync
                KueSettings.Group(KueSettings.Icons.BACKUP, "Backup and sync", "Kept by Android's own backup", open == "backup", look, { toggle("backup") }) {
                    KueSettings.Note("Android's own backup keeps KueVault's set-up: your places, where each section lives, and your things. Home computer passwords stay on this phone.", look)
                    Button("Moving to a new phone", modifier = Modifier.fillMaxWidth(), onClick = onNewPhone)
                }

                // 6. Privacy and storage
                KueSettings.Group(KueSettings.Icons.PRIVACY, "Privacy and storage", "No KueVault server", open == "privacy", look, { toggle("privacy") }) {
                    KueSettings.Section("What leaves this phone", sectionOpen("privacy|What leaves this phone"), look, { flip("privacy|What leaves this phone") }) {
                    Words("In each place, KueVault can only see the files it puts in its own KueVault folder. Your files go straight between this phone and your own places. There is no KueVault server. Receipts, labels and manuals are read on this phone; the only thing sent anywhere else is a product's barcode number, to Open Products Facts, when you scan one. Home computer passwords stay on this phone, locked.", 13, K.Soft, lines = 10)
                    }
                    Button("Permissions", modifier = Modifier.fillMaxWidth()) { KueSettings.openPermissions(context) }
                    KueSettings.Section("Forget", sectionOpen("privacy|Forget"), look, { flip("privacy|Forget") }) {
                    Button(if (forget) "Tap again to forget everything on this phone" else "Forget everything on this phone", modifier = Modifier.fillMaxWidth()) {
                        if (!forget) forget = true else { forget = false; Vault.forgetAll(); Library.forgetAll(); Things.forgetAll(); Work.told = "Forgotten. Your files are still in your places." }
                    }
                    Words("Takes every place and the list of your things out of KueVault on this phone. The files, papers included, stay where they are.", 12, K.Soft, lines = 3)
                    }
                }

                // 7. Your Kue apps
                KueSettings.Group(KueSettings.Icons.KUE, "Your Kue apps", "KueTV, KueSounds", open == "kue", look, { toggle("kue") }) {
                    KueSettings.KueApps(context.packageName, look)
                }

                // 8. Help and about
                KueSettings.Group(KueSettings.Icons.HELP, "Help and about", "Version " + BuildConfig.VERSION_NAME, open == "help", look, { toggle("help") }) {
                    KueSettings.Section("Version and updates", sectionOpen("help|Version and updates"), look, { flip("help|Version and updates") }) {
                    KueSettings.Fact("Version", BuildConfig.VERSION_NAME, look)
                    if (!BuildConfig.STORE) Button("Check for updates", modifier = Modifier.fillMaxWidth()) { scope.launch { Work.told = Updates.updateByHand(context) { Work.doing = it }; Work.doing = "" } }
                    if (!BuildConfig.STORE) {
                        KueSettings.Note("New versions are found each time KueVault opens, downloaded out of sight and put on when you leave it. A notice says when it's on.", look)
                        if (!Updates.mayReopen(context)) Button("Open again by itself after updating", modifier = Modifier.fillMaxWidth()) { Updates.openReopenPermission(context) }
                    }
                    }
                    KueSettings.Section("Report for Claude", sectionOpen("help|Report for Claude"), look, { flip("help|Report for Claude") }) {
                    Button("Copy report for Claude", modifier = Modifier.fillMaxWidth()) {
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.setPrimaryClip(android.content.ClipData.newPlainText("KueVault report", Report.text(context)))
                        Work.told = "Report copied. Paste it into the chat."
                    }
                    }
                }
            }
        }
    }

    /** Moving to a new phone: the set-up comes back by itself; the phone's photos and videos go to Backups and back. */
    @Composable
    private fun NewPhone(onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var then by remember { mutableStateOf<(() -> Unit)?>(null) }
        val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted.values.any { it }) then?.invoke() else Work.problem = "KueVault needs to see your photos and videos for this. Allow it, then try again."
            then = null
        }
        fun withMedia(work: () -> Unit) { if (PhoneMedia.permissions.isEmpty()) work() else { then = work; ask.launch(PhoneMedia.permissions) } }
        // The Play store version picks which photos and videos to back up (Google Play allows seeing them all only to some apps).
        val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(PhoneMedia.PICK_MOST)) { uris ->
            if (uris.isNotEmpty()) scope.launch { Work.told = PhoneMedia.backUp(context, PhoneMedia.describe(context, uris)) }
        }
        BackHandler { onBack() }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Title("Moving to a new phone", onBack)
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Words("Your set-up comes back by itself", 16, bold = true)
                Words("Android's own backup keeps KueVault's set-up: your places, where each section lives, its copies and archive. When you set up the new phone and restore from your Google account, then put KueVault on, it's all there. Sign in to each Google place again with one tap, and type home computer passwords again: they never leave this phone.", 13, K.Soft, lines = 10)
                Spacer(Modifier.height(6.dp))
                Words("This phone's photos and videos", 16, bold = true)
                val blocked = PhoneMedia.blocked()
                Words(blocked ?: ("They go to Backups, in " + (Vault.homeOf(Section.BACKUPS)?.label ?: "") + ". Only ones not already there are copied."), 13, if (blocked == null) K.Soft else K.Warn, lines = 4)
                if (blocked == null && Work.doing.isEmpty()) {
                    if (PhoneMedia.picking) {
                        Button("Choose photos and videos to back up", main = true, modifier = Modifier.fillMaxWidth()) {
                            pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        }
                        Words("Up to " + PhoneMedia.PICK_MOST + " at a time. Ones already in Backups are skipped.", 12, K.Soft, lines = 2)
                    } else Button("Back up this phone's photos and videos", main = true, modifier = Modifier.fillMaxWidth()) {
                        withMedia { scope.launch { Work.told = PhoneMedia.backUp(context) } }
                    }
                    Button("Bring them back to this phone", modifier = Modifier.fillMaxWidth()) {
                        withMedia { scope.launch { Work.told = PhoneMedia.bringBack(context) } }
                    }
                }
            }
        }
    }
}
