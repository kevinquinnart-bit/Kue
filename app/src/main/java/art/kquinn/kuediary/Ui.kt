// v2026.12.31
package art.kquinn.kuediary

import android.Manifest
import android.app.Activity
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.platform.LocalView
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
import androidx.core.view.WindowCompat
import art.kquinn.kuediary.KueSettings.surface
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * KueDiary's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue; or, on the light
 * theme, KuePhone's pale page and white boxes, with the yellow and the blue deepened so words in them can be read.
 */
object K {
    private class Inks(
        val page: Color,
        val panel: Color,
        val raised: Color,
        val accent: Color,
        val onAccent: Color,
        val ink: Color,
        val soft: Color,
        val strong: Color,
        val cue: Color,
        val pen: Color,
        val sun: Color,
    )

    private val dark =
        Inks(
            page = Color(0xFF0E1626),
            panel = Color(0xFF16213A),
            raised = Color(0xFF263A63),
            accent = Color(0xFFFFD23F),
            onAccent = Color(0xFF111111),
            ink = Color.White,
            soft = Color(0xFFB9C2D3),
            strong = Color(0xFFE8EDF5),
            cue = Color(0xFF5CCEFF),
            pen = Color(0xFFD6E9FF),
            sun = Color(0xFFFFD23F),
        )
    private val light =
        Inks(
            page = Color(0xFFF2F5FA),
            panel = Color(0xFFFFFFFF),
            raised = Color(0xFFE2E8F2),
            accent = Color(0xFF946300),
            onAccent = Color.White,
            ink = Color(0xFF101828),
            soft = Color(0xFF4B5563),
            strong = Color(0xFF1F2937),
            cue = Color(0xFF0A6FB0),
            pen = Color(0xFF1B2F5E),
            sun = Color(0xFFFFC61A),
        )
    private val now: Inks
        get() = if (Book.light) light else dark

    val Page: Color
        get() = now.page

    val Panel: Color
        get() = now.panel

    val Raised: Color
        get() = now.raised

    /** The thin edge on fields, drop-downs and second-choice buttons, the same in every Kue app. */
    val Edge: Color
        get() = KueSettings.edgeColour(look)

    val Accent: Color
        get() = now.accent

    val Ink: Color
        get() = now.ink

    /** Softer text; nearly as strong as the rest with Stronger contrast on (Settings › Look and feel). */
    val Soft: Color
        get() = if (KueSettings.contrast) now.strong else now.soft

    /** The blue of the Kue K: "where you are". */
    val KueBlue: Color
        get() = now.cue

    /** What the person writes, and the ruling they write on. */
    val Pen: Color
        get() = now.pen

    val Feint: Color
        get() = now.cue.copy(alpha = 0.2f)

    /** Kue yellow as a shape and not as words, bright on either theme: the Sun, and the button that listens. */
    val Sun: Color
        get() = now.sun

    /** What is drawn on [Sun]. */
    val OnSun = Color(0xFF111111)

    val Poppins =
        FontFamily(
            Font(R.font.poppins_regular, FontWeight.Normal),
            Font(R.font.poppins_bold, FontWeight.Bold),
            Font(R.font.poppins_bold, FontWeight.SemiBold),
        )

    private fun lookOf(i: Inks) =
        KueSettings.Look(
            page = i.page,
            panel = i.panel,
            raised = i.raised,
            accent = i.accent,
            onAccent = i.onAccent,
            ink = i.ink,
            soft = { Soft },
            font = Poppins,
            cue = i.cue,
        )

    private val darkLook = lookOf(dark)
    private val lightLook = lookOf(light)

    val look: KueSettings.Look
        get() = if (Book.light) lightLook else darkLook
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

/** The top of every main page: the Kue K and KueDiary (home), then the gear. */
@Composable
internal fun TopBar(onHome: () -> Unit, onSettings: () -> Unit, extra: @Composable () -> Unit = {}) {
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
                contentDescription = "Diary",
                modifier = Modifier.height(36.dp),
                colorFilter = ColorFilter.tint(K.Ink),
            )
        }
        extra()
        IconButton(KueSettings.Icons.GEAR, "Settings", onClick = onSettings)
    }
}

/** The pages, as a person moves between them. */
sealed class Screen {
    /** The front: whichever tab is on. */
    data object Diary : Screen()

    data object Settings : Screen()

    /**
     * Adding ([uid] null) or changing an entry; [occurrence]: the start of the one time tapped, for a repeating one.
     */
    data class Edit(
        val uid: String?,
        val day: String,
        val occurrence: Long? = null,
        /** Listens straight away. */
        val speak: Boolean = false,
        /** The day and time tapped, for a new one. */
        val at: String = "",
        val task: Boolean = false,
    ) : Screen()

    /** Looking for something in the diary. */
    data object Seek : Screen()

    /** The free times of the days ahead, to send to someone. */
    data object Free : Screen()

    /** What was taken off lately, to put back. */
    data object Gone : Screen()

    /** Bringing entries in from Google and the phone's other calendars, or a file. */
    data object Import : Screen()

    /** Looking for words in the journal. */
    data object Find : Screen()

    /** One sitting of Mindfulness. */
    data class Sitting(val id: String) : Screen()

    /** Choosing what Daily has on it. */
    data object Extras : Screen()
}

object Ui {
    /** The tab showing: diary, journal, mindful or daily. */
    var tab by mutableStateOf("diary")

    /** Daily has a tab only once something has been chosen for it. */
    private val tabs: List<Triple<String, String, String>>
        get() =
            listOf(
                Triple("diary", "Diary", KueSettings.Icons.CALENDAR),
                Triple("journal", "Journal", KueSettings.Icons.COMPOSER),
                Triple("mindful", "Mindfulness", MindfulPage.ICON),
            ) + if (Daily.any) listOf(Triple("daily", "Daily", DailyPage.PRINTED)) else emptyList()

    @Composable
    fun App() {
        // Dark signs along the top of the phone on the light theme; light ones on the cover, whatever is under it.
        val view = LocalView.current
        val light = Book.light && !Book.shut
        SideEffect {
            (view.context as? Activity)?.window?.let { w ->
                WindowCompat.getInsetsController(w, view).run {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
        }
        LaunchedEffect(Daily.any) { if (!Daily.any && tab == "daily") tab = "diary" }
        // The "KueDiary … is on" notice needs Android's yes (13 on). Asked once, the first time it opens.
        val noticeContext = LocalContext.current
        val askNotices =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                Report.note("notices allowed: $ok")
                if (ok) Reopen.catchUp(noticeContext)
            }
        LaunchedEffect(Unit) {
            if (Reopen.mayAsk(noticeContext)) askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        var screen by remember { mutableStateOf<Screen>(Screen.Diary) }
        LaunchedEffect(Diary.told) {
            if (Diary.told.isNotEmpty()) {
                delay(3500)
                Diary.told = ""
            }
        }
        BackHandler(enabled = screen != Screen.Diary && Diary.invite == null) { screen = Screen.Diary }
        BackHandler(enabled = screen == Screen.Diary && tab != "diary" && Diary.invite == null) { tab = "diary" }
        // Asked for from KuePhone's panel: add, or a day.
        LaunchedEffect(Diary.asked) {
            val a = Diary.asked ?: return@LaunchedEffect
            Diary.asked = null
            screen =
                when {
                    a == "add" -> Screen.Edit(null, LocalDate.now().toString())
                    a == "task" -> Screen.Edit(null, LocalDate.now().toString(), task = true)
                    a == "speak" -> Screen.Edit(null, LocalDate.now().toString(), speak = true)
                    a.startsWith("edit:") -> Screen.Edit(a.removePrefix("edit:"), LocalDate.now().toString())
                    a.startsWith("day:") -> {
                        runCatching { LocalDate.parse(a.removePrefix("day:")) }.getOrNull()?.let { Diary.show(it) }
                        tab = "diary"
                        Screen.Diary
                    }
                    a == "daily" -> {
                        Diary.show(LocalDate.now())
                        if (Daily.any) {
                            tab = "daily"
                            Screen.Diary
                        } else Screen.Extras
                    }
                    else -> Screen.Diary
                }
        }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Cover.Over {
                Box(Modifier.fillMaxSize().background(K.Page)) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                        Box(Modifier.weight(1f)) {
                            val home = { screen = Screen.Diary }
                            val invite = Diary.invite
                            if (invite != null) InvitePage.Show(invite) { Diary.invite = null }
                            // Every page of the journal and Mindfulness waits for the lock.
                            else if (
                                Lock.locked &&
                                    ((screen == Screen.Diary && (tab == "journal" || tab == "mindful")) ||
                                        screen == Screen.Find ||
                                        screen is Screen.Sitting)
                            ) {
                                JournalPage.Locked(
                                    onHome = {
                                        tab = "diary"
                                        screen = Screen.Diary
                                    },
                                    onSettings = { screen = Screen.Settings },
                                )
                            } else
                                KueMotion.Pages(screen, Screen.Diary, K.Page) { s ->
                                    when (s) {
                                        Screen.Diary ->
                                            KueMotion.Side(tab, tabs.map { it.first }) { t ->
                                                when (t) {
                                                    "journal" ->
                                                        JournalPage.Show(
                                                            onHome = { tab = "diary" },
                                                            onSettings = { screen = Screen.Settings },
                                                            onFind = { screen = Screen.Find },
                                                            onSitting = { screen = Screen.Sitting(it) },
                                                            onExtras = { screen = Screen.Extras },
                                                        )
                                                    "mindful" ->
                                                        MindfulPage.Show(
                                                            onHome = { tab = "diary" },
                                                            onSettings = { screen = Screen.Settings },
                                                            onOpen = { screen = Screen.Sitting(it) },
                                                        )
                                                    "daily" ->
                                                        DailyPage.Show(
                                                            onHome = { tab = "diary" },
                                                            onSettings = { screen = Screen.Settings },
                                                            onExtras = { screen = Screen.Extras },
                                                        )
                                                    else ->
                                                        DiaryPage.Show(
                                                            onSettings = { screen = Screen.Settings },
                                                            onImport = { screen = Screen.Import },
                                                            onAdd = { screen = Screen.Edit(null, it.toString()) },
                                                            onAddAt = {
                                                                screen =
                                                                    Screen.Edit(
                                                                        null,
                                                                        it.toLocalDate().toString(),
                                                                        at = it.toString(),
                                                                    )
                                                            },
                                                            onTask = {
                                                                screen =
                                                                    Screen.Edit(
                                                                        null,
                                                                        LocalDate.now().toString(),
                                                                        task = true,
                                                                    )
                                                            },
                                                            onFind = { screen = Screen.Seek },
                                                            onFree = { screen = Screen.Free },
                                                            onSpeak = {
                                                                screen = Screen.Edit(null, it.toString(), speak = true)
                                                            },
                                                            onOpen = { uid, at ->
                                                                screen =
                                                                    Screen.Edit(uid, LocalDate.now().toString(), at)
                                                            },
                                                        )
                                                }
                                            }
                                        Screen.Find -> JournalPage.Find(home)
                                        is Screen.Sitting -> MindfulPage.One(s.id, home)
                                        Screen.Extras -> DailyPage.Extras(home)
                                        Screen.Settings ->
                                            SettingsPage.Show(
                                                onBack = home,
                                                onImport = { screen = Screen.Import },
                                                onGone = { screen = Screen.Gone },
                                            )
                                        Screen.Seek ->
                                            Finding.Show(home) { uid, at ->
                                                screen = Screen.Edit(uid, LocalDate.now().toString(), at)
                                            }
                                        Screen.Free -> Finding.Free(home)
                                        Screen.Gone -> Finding.Gone(home)
                                        Screen.Import -> ImportPage.Show(home)
                                        is Screen.Edit ->
                                            EditPage.Show(
                                                s.uid,
                                                LocalDate.parse(s.day),
                                                s.occurrence,
                                                s.speak,
                                                s.at.takeIf { it.isNotEmpty() }?.let { LocalDateTime.parse(it) },
                                                s.task,
                                                home,
                                            )
                                    }
                                }
                        }
                        KueMotion.Told(Diary.told, K.look)
                        KueMotion.Told(Updates.doing, K.look)
                        KueMotion.Fold(screen == Screen.Diary && Diary.invite == null) { Tabs() }
                    }
                }
            }
        }
    }

    /**
     * The tabs along the bottom, as in KueMoney: icon and name, the one showing in the Kue blue. Out of the way while
     * typing.
     */
    @Composable
    private fun Tabs() {
        val keyboard = WindowInsets.ime
        val density = LocalDensity.current
        val typing by remember(density) { derivedStateOf { keyboard.getBottom(density) > 0 } }
        if (typing) return
        KueSettings.Bar(tabs, tab, K.look) { tab = it }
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
