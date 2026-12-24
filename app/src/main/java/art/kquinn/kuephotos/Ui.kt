// v2026.12.24
package art.kquinn.kuephotos

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import art.kquinn.kuephotos.KueSettings.surface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** KuePhotos' colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue. */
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
    /** The name, KuePhotos, only: Unbounded SemiBold, as in every Kue app. Free under the SIL Open Font License. */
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

/** KuePhotos' own drawn icons, in the Kue style (24 by 24, drawn as lines). */
object PhotoIcons {
    const val SHARE =
        "M18 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 22a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM8.6 13.5l6.8 4M15.4 6.5l-6.8 4"
    const val HEART = "M12 20s-7.5-4.6-7.5-10.2A4.3 4.3 0 0 1 12 7.3a4.3 4.3 0 0 1 7.5 2.5C19.5 15.4 12 20 12 20z"
    const val RESTORE = "M4.5 12a7.5 7.5 0 1 0 2.2-5.3M4.5 4.5v4h4"
    const val PIN = "M12 21s-6-5.6-6-11a6 6 0 0 1 12 0c0 5.4-6 11-6 11zM12 12a2 2 0 1 0 0-4 2 2 0 0 0 0 4z"
    const val SCREEN = "M7 3h10v18H7zM10.5 18h3"
    const val CAMERA = "M4 8h3.5l1.5-2.5h6L16.5 8H20v11H4zM12 16.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7z"
    const val WALLPAPER = "M4 4h16v16H4zM4 15l4.5-4.5 4 4 2.5-2.5L20 17"
    const val PICTURES = "M4 6h16v13H4zM8.5 11a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3zM4 16.5l5-4.5 4 3.5 3-2.5 4 3.5"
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

/** The top of every main page: the Kue K and KuePhotos (home), then the gear. */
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
                    withStyle(SpanStyle(color = K.KueBlue)) { append("Photos") }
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
    data object Photos : Screen()

    data object Albums : Screen()

    data object Favourites : Screen()

    data object Search : Screen()

    data object Settings : Screen()

    data object Bin : Screen()

    /** The archive: the photos copied to the person's own place. */
    data object Archive : Screen()

    /** Bringing photos in: a Shutterfly download, or any zip or folder of photos. */
    data object BringIn : Screen()

    /** Copies of the same photo, to delete. */
    data object Copies : Screen()

    /** Choosing where the archive goes; [from] is where to go back to. */
    data class ArchivePlace(val from: Screen) : Screen()

    /** One album: a phone folder ([key] is its id), or "videos" or "screenshots". */
    data class Album(val title: String, val key: String) : Screen()
}

/** What the viewer is showing: [shots] in order, starting at [start]. */
class Viewing(val shots: List<Shot>, val start: Int)

object Ui {
    /** The four main pages, side by side. */
    private val tabs = listOf(Screen.Photos, Screen.Albums, Screen.Favourites, Screen.Search)

    @Composable
    fun App() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var screen by remember { mutableStateOf<Screen>(Screen.Photos) }
        var viewing by remember { mutableStateOf<Viewing?>(null) }
        // Asked again each time Allow is tapped, and read again after the phone's question closes.
        var access by remember { mutableStateOf(Media.access(context)) }
        // Android only shows its question again while it is still willing to; after "Don't allow" twice it answers no
        // by itself, and only the phone's own settings can allow it then.
        var onlyInSettings by remember { mutableStateOf(false) }
        // The "KuePhotos is on" notice after an update needs its own yes (Android 13 on). Asked once, after the photos.
        val askNotices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
                access = Media.access(context)
                val activity = context as? Activity
                val main = Media.permissions().first()
                // No answers means the question never showed (another was showing): that is not a no.
                onlyInSettings =
                    access == Access.NONE &&
                        answers.isNotEmpty() &&
                        activity?.shouldShowRequestPermissionRationale(main) == false
                Report.note(
                    "photos allowed: " +
                        access.name.lowercase() +
                        (if (answers.isEmpty()) " (question didn't show)" else "") +
                        (if (onlyInSettings) " · only in settings now" else "")
                )
                scope.launch { Media.load(context) }
                val prefs = context.getSharedPreferences("notices", Context.MODE_PRIVATE)
                if (
                    answers.isNotEmpty() &&
                        Build.VERSION.SDK_INT >= 33 &&
                        !prefs.getBoolean("asked", false) &&
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                ) {
                    prefs.edit().putBoolean("asked", true).apply()
                    askNotices.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        LaunchedEffect(Unit) { if (access == Access.NONE) ask.launch(Media.permissions()) }
        // Allowed in the phone's own settings while KuePhotos was in the background.
        LaunchedEffect(Media.loaded, Media.loading) { access = Media.access(context) }
        LaunchedEffect(Media.told) {
            if (Media.told.isNotEmpty()) {
                delay(2500)
                Media.told = ""
            }
        }

        BackHandler(enabled = viewing == null && screen != Screen.Photos) {
            screen =
                when (val now = screen) {
                    is Screen.Album,
                    Screen.Bin,
                    Screen.Archive,
                    Screen.BringIn,
                    Screen.Copies -> Screen.Albums
                    is Screen.ArchivePlace -> now.from
                    else -> Screen.Photos
                }
        }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Box(Modifier.weight(1f)) {
                        val open = { list: List<Shot>, i: Int -> viewing = Viewing(list, i) }
                        val home = { screen = Screen.Photos }
                        val settings = { screen = Screen.Settings }
                        if (access == Access.NONE && screen != Screen.Settings) {
                            Allow(onlyInSettings, onAllow = { ask.launch(Media.permissions()) }, onSettings = settings)
                        } else
                            KueMotion.Pages(screen, Screen.Photos, K.Page, tabs = tabs) { s ->
                                when (s) {
                                    Screen.Photos ->
                                        Pages.Photos(
                                            access,
                                            onAllowAll = { ask.launch(Media.permissions()) },
                                            onHome = home,
                                            onSettings = settings,
                                            onOpen = open,
                                        )
                                    Screen.Albums ->
                                        Pages.Albums(onHome = home, onSettings = settings, onOpen = { screen = it })
                                    Screen.Favourites ->
                                        Pages.Favourites(onHome = home, onSettings = settings, onOpen = open)
                                    Screen.Search -> Pages.Search(onHome = home, onSettings = settings, onOpen = open)
                                    Screen.Bin -> Pages.Bin(onBack = { screen = Screen.Albums })
                                    is Screen.Album ->
                                        Pages.Album(s, onBack = { screen = Screen.Albums }, onOpen = open)
                                    Screen.Settings ->
                                        SettingsPage.Show(
                                            onBack = home,
                                            onChoosePlace = { screen = Screen.ArchivePlace(Screen.Settings) },
                                        )
                                    Screen.Archive ->
                                        ArchivePage.Show(
                                            onBack = { screen = Screen.Albums },
                                            onChoose = { screen = Screen.ArchivePlace(Screen.Archive) },
                                            onOpen = open,
                                        )
                                    Screen.BringIn -> TidyPage.BringIn(onBack = { screen = Screen.Albums })
                                    Screen.Copies -> TidyPage.Copies(onBack = { screen = Screen.Albums })
                                    is Screen.ArchivePlace ->
                                        ArchivePage.Choose(onBack = { screen = s.from }, onDone = { screen = s.from })
                                }
                            }
                    }
                    KueMotion.Told(Media.told, K.look)
                    KueMotion.Told(Updates.doing, K.look)
                    KueMotion.Fold(screen in tabs) { Nav(screen) { screen = it } }
                }
                viewing?.let { v -> Viewer.Show(v.shots, v.start, onClose = { viewing = null }) }
            }
        }
    }

    /** The four main pages along the bottom, each with its drawn Kue icon above its name. */
    @Composable
    private fun Nav(now: Screen, go: (Screen) -> Unit) {
        KueSettings.Bar(
            listOf<Triple<Screen, String, String>>(
                Triple(Screen.Photos, "Photos", PhotoIcons.PICTURES),
                Triple(Screen.Albums, "Albums", KueSettings.Icons.VIEW_COVERS),
                Triple(Screen.Favourites, "Favourites", PhotoIcons.HEART),
                Triple(Screen.Search, "Search", KueSettings.Icons.SEARCH),
            ),
            now,
            K.look,
            go,
        )
    }

    /**
     * Before the photos can be shown: one line on why, and one button that says what it does. When Android will no
     * longer ask, the button opens the phone's settings and the line under it says where to tap.
     */
    @Composable
    private fun Allow(onlyInSettings: Boolean, onAllow: () -> Unit, onSettings: () -> Unit) {
        val context = LocalContext.current
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                KueSettings.Icon(PhotoIcons.PICTURES, 72.dp, K.KueBlue, 1.6f)
                Spacer(Modifier.height(16.dp))
                Words("Your photos and videos", 20, bold = true, centre = true)
                Spacer(Modifier.height(8.dp))
                Words(
                    "KuePhotos needs your yes to show the photos and videos on this phone. They stay on this phone.",
                    15,
                    K.Soft,
                    centre = true,
                )
                Spacer(Modifier.height(24.dp))
                if (onlyInSettings) {
                    Button("Open phone settings to allow photos", main = true) { KueSettings.openPermissions(context) }
                    Spacer(Modifier.height(10.dp))
                    Words("Then tap Permissions › Photos and videos › Allow all.", 13, K.Soft, centre = true)
                } else Button("Let KuePhotos see your photos", main = true, onClick = onAllow)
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
