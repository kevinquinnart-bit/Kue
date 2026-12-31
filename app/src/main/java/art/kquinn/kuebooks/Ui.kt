// v2026.12.31.3
package art.kquinn.kuebooks

import android.Manifest
import android.app.Activity
import android.graphics.drawable.ColorDrawable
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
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
import art.kquinn.kuebooks.KueSettings.surface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * KueBooks's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue; or the light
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

/** KueBooks's own drawn icons, in the Kue style (24 by 24, drawn as lines). Drawn for Kue, never stock emoji. */
object BookIcons {
    const val BOOK =
        "M5 4.5A1.5 1.5 0 0 1 6.5 3H19v15H6.5A1.5 1.5 0 0 0 5 19.5zM5 19.5A1.5 1.5 0 0 0 6.5 21H19v-3M9 7h6"
    const val CONTENTS = "M9 6h11M9 12h11M9 18h11M4.5 6h.01M4.5 12h.01M4.5 18h.01"
    const val TEXT = "M3 19l5-13 5 13M4.8 14.5h6.4M15 19l3-8 3 8M16 16.5h4"
    const val ALOUD = "M4 9.5v5h3.5L12 18V6L7.5 9.5zM15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11"
    const val HEADPHONES = "M4 15v-3a8 8 0 0 1 16 0v3M4 15h3.5v5H4zM16.5 15H20v5h-3.5z"
    const val BOOKMARK = "M7 3.5h10V21l-5-3.5L7 21z"
    const val RIBBON = "M7 0h10v20l-5-4-5 4z"
    const val SENTENCE_BACK = "M18 6l-8 6 8 6zM6 6v12"
    const val SENTENCE_ON = "M6 6l8 6-8 6zM18 6v12"
    const val PAUSE = "M7 5h3.5v14H7zM13.5 5H17v14h-3.5z"
    const val VOICES =
        "M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7M3 20c0-3.5 2.7-6 6-6s6 2.5 6 6M17 8a4 4 0 0 1 0 6M19.5 5.5a8 8 0 0 1 0 11"
    const val COPY = "M9 8h11v12H9zM5 16H4V4h11v1"
    const val SHARE = "M12 15V4M8 7.5L12 3.5l4 4M6 11H5v9.5h14V11h-1"
    const val RETURN = "M8 7l-4 4 4 4M4 11h10a5 5 0 0 1 0 10h-3"
    const val PREVIOUS = "M15 5l-7 7 7 7"
    const val NEXT = "M9 5l7 7-7 7"
    const val FOLDER =
        "M3.5 6.5A1.5 1.5 0 0 1 5 5h4.5l2 2.5H19A1.5 1.5 0 0 1 20.5 9v8.5A1.5 1.5 0 0 1 19 19H5a1.5 1.5 0 0 1-1.5-1.5z"
    const val CLOUD = "M7 18a4.5 4.5 0 0 1-.5-9A6 6 0 0 1 18 8.5a4.5 4.5 0 0 1-.5 9.5z"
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

/** The top of every main page: the Kue K and KueBooks (home), then the gear. */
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
                contentDescription = "Books",
                modifier = Modifier.height(36.dp),
                colorFilter = ColorFilter.tint(K.Ink),
            )
        }
        IconButton(KueSettings.Icons.GEAR, "Settings", onClick = onSettings)
    }
}

/** The pages, as a person moves between them. */
sealed class Screen {
    data object Shelf : Screen()

    data object Settings : Screen()

    data object Add : Screen()

    data object Free : Screen()

    /** Libraries added by their address. */
    data object Libraries : Screen()

    /** The words looked up, to go over. */
    data object Words : Screen()

    data class Read(val id: String) : Screen()
}

object Ui {
    /** A book handed over by another app ("Open with KueBooks"), to open as soon as it is added. */
    var opening by mutableStateOf("")

    /** The colour of the whole screen, to its very edges, while only a page shows; else null. */
    var behind by mutableStateOf<Color?>(null)

    /**
     * Turns a page of the open book for a volume button: on (1) or back (-1). Null when those are for loudness alone.
     */
    var onVolume: ((Int) -> Unit)? = null

    /** The same for the keys of a keyboard or a page-turner; null while they are for writing. */
    var onKeys: ((Int) -> Unit)? = null

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun App() {
        KueSettings.Bars(clear = true)
        // The strips along the top and foot are the app's to draw, and the signs on them show on what is under them.
        val view = LocalView.current
        val under = behind ?: K.Page
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val bright = under.luminance() > 0.4f
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightStatusBars = bright
                isAppearanceLightNavigationBars = bright
            }
            window.setBackgroundDrawable(ColorDrawable(under.toArgb()))
        }
        // The "KueBooks … is on" notice needs Android's yes (13 on). Asked once, the first time it opens.
        val noticeContext = LocalContext.current
        val askNotices =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                Report.note("notices allowed: $ok")
                if (ok) Reopen.catchUp(noticeContext)
            }
        LaunchedEffect(Unit) {
            if (Reopen.mayAsk(noticeContext)) askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        var screen by remember { mutableStateOf<Screen>(Screen.Shelf) }
        LaunchedEffect(Shelf.told) {
            if (Shelf.told.isNotEmpty()) {
                delay(3500)
                Shelf.told = ""
            }
        }
        LaunchedEffect(opening) {
            if (opening.isNotEmpty()) {
                val b = Shelf.get(opening)
                if (b != null && Amazon.shopOf(b.kind) != null) Amazon.open(noticeContext, b)
                else screen = Screen.Read(opening)
                opening = ""
            }
        }
        LaunchedEffect(Amazon.shared) { if (Amazon.shared != null) screen = Screen.Add }
        BackHandler(enabled = screen != Screen.Shelf) { screen = Screen.Shelf }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Box(Modifier.fillMaxSize().background(behind ?: K.Page)) {
                // As much room whether the phone's own bars are there or away, so that a page stays as it was cut.
                val edges = WindowInsets.safeDrawing.union(WindowInsets.systemBarsIgnoringVisibility)
                Column(Modifier.fillMaxSize().windowInsetsPadding(edges)) {
                    val told =
                        @Composable {
                            KueMotion.Told(Shelf.told, K.look)
                            KueMotion.Told(Updates.doing, K.look)
                        }
                    Box(Modifier.weight(1f)) {
                        val home = { screen = Screen.Shelf }
                        KueMotion.Pages(
                            screen,
                            Screen.Shelf,
                            K.Page,
                            comes = { (it as? Screen.Read)?.let { s -> Motion.opening(s.id) } },
                        ) { s ->
                            when (s) {
                                Screen.Shelf ->
                                    ShelfPage.Show(
                                        onSettings = { screen = Screen.Settings },
                                        onAdd = { screen = Screen.Add },
                                        onFree = { screen = Screen.Free },
                                        onOpen = { screen = Screen.Read(it) },
                                        onWords = { screen = Screen.Words },
                                    )
                                Screen.Libraries ->
                                    art.kquinn.kuebooks.Libraries.Show(onBack = { screen = Screen.Add }) {
                                        screen = Screen.Read(it)
                                    }
                                Screen.Words -> KnowPages.WordsPage(home)
                                Screen.Add ->
                                    AddPage.Show(
                                        onBack = home,
                                        onFree = { screen = Screen.Free },
                                        onOpened = { screen = Screen.Read(it) },
                                        onLibraries = { screen = Screen.Libraries },
                                    )
                                Screen.Free -> FreeBooks.Show(onBack = home, onOpen = { screen = Screen.Read(it) })
                                is Screen.Read -> ReaderUi.Reader(s.id, back = home)
                                Screen.Settings -> SettingsPage.Show(onBack = home, onAdd = { screen = Screen.Add })
                            }
                        }
                        // Over an open book, whose pages would be cut elsewhere if they were given less room.
                        if (screen is Screen.Read) Column(Modifier.align(Alignment.BottomCenter)) { told() }
                    }
                    if (screen !is Screen.Read) told()
                }
            }
        }
    }
}
