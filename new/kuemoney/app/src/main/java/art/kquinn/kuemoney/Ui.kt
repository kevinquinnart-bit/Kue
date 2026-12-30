// v2026.12.30
package art.kquinn.kuemoney

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.fragment.app.FragmentActivity
import art.kquinn.kuemoney.KueSettings.surface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * KueMoney's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue; or the light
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

/** KueMoney's own drawn icons, in the Kue style (24 by 24, drawn as lines). Drawn for Kue, never stock emoji. */
object MoneyIcons {
    const val REPEAT = "M17 3.5l3 3-3 3M4 11.5v-1a4 4 0 0 1 4-4h12M7 20.5l-3-3 3-3M20 12.5v1a4 4 0 0 1-4 4H4"
    const val BILL = "M6 3h12v18l-3-2-3 2-3-2-3 2zM9 8h6M9 12h6M9 16h3"
    const val SHIELD = "M12 3l7.5 3v5.5c0 4.5-3.2 8.2-7.5 9.5-4.3-1.3-7.5-5-7.5-9.5V6z"
    const val BANK = "M3.5 9.5L12 4l8.5 5.5zM5.5 10v7M10 10v7M14 10v7M18.5 10v7M3.5 20h17"
    const val COINS =
        "M9 10.5c3.6 0 6.5-1.3 6.5-3s-2.9-3-6.5-3-6.5 1.3-6.5 3 2.9 3 6.5 3zM2.5 7.5v4.5c0 1.7 2.9 3 6.5 3M2.5 12v4.5c0 1.7 2.9 3 6.5 3M15 13.5c3.6 0 6.5-1.3 6.5-3M21.5 10.5V17c0 1.7-2.9 3-6.5 3s-6.5-1.3-6.5-3v-6.5"
    const val CAL = "M4.5 6.5h15v13h-15zM4.5 10.5h15M8.5 4v4M15.5 4v4"
    const val TICK = "M5 12.5l4.5 4.5L19 7.5"
    const val STOP = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM5.6 5.6l12.8 12.8"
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

/** The top of every main page: the Kue K and KueMoney (home), then the gear. */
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
                contentDescription = "Money",
                modifier = Modifier.height(36.dp),
                colorFilter = ColorFilter.tint(K.Ink),
            )
        }
        IconButton(KueSettings.Icons.GEAR, "Settings", onClick = onSettings)
    }
}

/** The pages, as a person moves between them. */
sealed class Screen {
    /** The five tabs. */
    data object Home : Screen()

    data object Settings : Screen()

    /** One payment; a blank id for a new one. */
    data class Payment(val id: String) : Screen()

    /** One budget line; a blank id for a new one, started from a section, name, category and who. */
    data class LineEdit(
        val id: String,
        val section: String,
        val name: String,
        val category: String,
        val who: String = "",
    ) : Screen()

    data class TxnEdit(val id: String) : Screen()

    data object Import : Screen()

    /** The banks on this phone and the rest of the country's. */
    data object Banks : Screen()

    /** One bank, by its name and country; [app]: the one on this phone. */
    data class Account(val name: String, val app: String?, val area: String?) : Screen()

    /** Any app on the phone, for a bank that isn't listed. */
    data object Apps : Screen()

    data class DebtEdit(val id: String) : Screen()

    data class ScoreEdit(val id: String) : Screen()

    data class WatchEdit(val id: String, val shared: String) : Screen()
}

object Ui {
    /** The tab showing: budget, payments, spending, credit, deals. */
    var tab by mutableStateOf("budget")
    /** A link shared to KueMoney from another app, to watch its price. */
    var shared by mutableStateOf("")
    /** Statements shared to KueMoney from a bank's app, and that bank's name when it is known. */
    var statements by mutableStateOf<List<Uri>>(emptyList())
    var whose = ""

    private val tabs =
        listOf(
            Triple("budget", "Budget", MoreIcons.WALLET),
            Triple("payments", "Payments", MoneyIcons.REPEAT),
            Triple("spending", "Spending", MoreIcons.BARS),
            Triple("credit", "Credit", MoreIcons.GAUGE),
            Triple("deals", "Deals", MoreIcons.TAG),
        )

    @Composable
    fun App() {
        KueSettings.Bars()
        val context = LocalContext.current
        var screen by remember { mutableStateOf<Screen>(Screen.Home) }
        // Reminders need the "notifications" yes (Android 13 on). Asked once, the first time KueMoney opens.
        val askNotices =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                Report.note("notifications allowed: $it")
            }
        LaunchedEffect(Unit) {
            val prefs = context.getSharedPreferences("notices", Context.MODE_PRIVATE)
            if (
                Build.VERSION.SDK_INT >= 33 &&
                    !prefs.getBoolean("asked", false) &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED
            ) {
                prefs.edit().putBoolean("asked", true).apply()
                askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        LaunchedEffect(Money.told) {
            if (Money.told.isNotEmpty()) {
                delay(3500)
                Money.told = ""
            }
        }
        // A link shared in opens the price watch, once unlocked.
        LaunchedEffect(shared, Lock.locked) {
            if (shared.isNotEmpty() && !Lock.locked) {
                screen = Screen.WatchEdit("", shared)
                shared = ""
            }
        }
        // Statements shared in are read, and shown to be checked, once unlocked.
        LaunchedEffect(statements, Lock.locked) {
            if (statements.isNotEmpty() && !Lock.locked) {
                screen = Screen.Import
                val why = Importing.read(context, statements, whose)
                if (why.isNotEmpty()) {
                    Money.told = why
                    if (screen == Screen.Import) screen = Screen.Home
                }
                // Last, as this starts the effect again and stops whatever it is still doing.
                statements = emptyList()
            }
        }
        BackHandler(enabled = screen != Screen.Home) {
            screen = if (screen is Screen.Account || screen == Screen.Apps) Screen.Banks else Screen.Home
        }
        BackHandler(enabled = screen == Screen.Home && tab != "budget") { tab = "budget" }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                if (Lock.locked) {
                    Locked()
                    return@Box
                }
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Box(Modifier.weight(1f)) {
                        val home = { screen = Screen.Home }
                        val go = { s: Screen -> screen = s }
                        KueMotion.Pages(screen, Screen.Home, K.Page) { s ->
                            when (s) {
                                Screen.Home ->
                                    Column(Modifier.fillMaxSize()) {
                                        TopBar(onHome = { tab = "budget" }, onSettings = { screen = Screen.Settings })
                                        // A newer KueMoney: under the title, as KueSounds shows it.
                                        UpdateOffer(
                                            Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
                                        )
                                        Box(Modifier.weight(1f)) {
                                            KueMotion.Side(tab, tabs.map { it.first }) { t ->
                                                when (t) {
                                                    "payments" ->
                                                        MoneyPage.Show(onOpen = { screen = Screen.Payment(it) })
                                                    "spending" -> SpendingPage.Show(go)
                                                    "credit" -> CreditPage.Show(go)
                                                    "deals" -> DealsPage.Show(go)
                                                    else -> BudgetPage.Show(go)
                                                }
                                            }
                                        }
                                    }
                                is Screen.Payment -> key(s.id) { PaymentPage.Show(s.id, onBack = home) }
                                is Screen.LineEdit ->
                                    key(s) {
                                        LinePage.Show(s.id, s.section, s.name, s.category, s.who, onBack = home)
                                    }
                                is Screen.TxnEdit -> key(s.id) { TxnPage.Show(s.id, onBack = home) }
                                Screen.Import -> ImportPage.Show(onBack = home)
                                Screen.Banks -> BanksPage.Show(go, onBack = home)
                                is Screen.Account ->
                                    key(s) {
                                        AccountPage.Show(s.name, s.app, s.area, go, onBack = { screen = Screen.Banks })
                                    }
                                Screen.Apps -> AppsPage.Show(onBack = { screen = Screen.Banks })
                                is Screen.DebtEdit -> key(s.id) { DebtPage.Show(s.id, onBack = home) }
                                is Screen.ScoreEdit -> key(s.id) { ScorePage.Show(s.id, onBack = home) }
                                is Screen.WatchEdit ->
                                    key(s.id + s.shared) {
                                        WatchPage.Show(s.id, s.shared, onBack = home)
                                    }
                                Screen.Settings -> SettingsPage.Show(go, onBack = home)
                            }
                        }
                    }
                    KueMotion.Told(Money.told, K.look)
                    KueMotion.Told(Updates.doing, K.look)
                    KueMotion.Fold(screen == Screen.Home) { Tabs() }
                }
            }
        }
    }

    /** The five main pages, along the bottom. */
    @Composable
    private fun Tabs() {
        KueSettings.Bar(tabs, tab, K.look) { tab = it }
    }

    /** Locked: the Kue mark, and the phone's own check asked for straight away. */
    @Composable
    private fun Locked() {
        val activity = LocalContext.current as? FragmentActivity
        LaunchedEffect(Unit) { activity?.let { Lock.unlock(it) } }
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(painterResource(R.drawable.kue_mark), contentDescription = null, modifier = Modifier.size(72.dp))
            Spacer(Modifier.height(16.dp))
            KueSettings.Icon(KueSettings.Icons.LOCK, 28.dp, K.KueBlue)
            Spacer(Modifier.height(10.dp))
            Words("KueMoney is locked", 20, bold = true, centre = true)
            Spacer(Modifier.height(16.dp))
            Button("Unlock", main = true, icon = KueSettings.Icons.LOCK) { activity?.let { Lock.unlock(it) } }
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
