package art.kquinn.kuephotos

// v2026.12.12: no box buttons on a phone (Kevin, 12 December 2026).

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

/** KuePhotos' colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue. */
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
    /** The name, KuePhotos, only: Unbounded SemiBold, as in every Kue app. Free under the SIL Open Font License. */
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

/** KuePhotos' own drawn icons, in the Kue style (24 by 24, drawn as lines). */
object PhotoIcons {
    const val SHARE = "M18 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 22a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM8.6 13.5l6.8 4M15.4 6.5l-6.8 4"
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

/** The top of every main page: the Kue K and KuePhotos (home), then the gear. */
@Composable
internal fun TopBar(onHome: () -> Unit, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp).height(KueSettings.TITLE_ROW), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Home", onClick = onHome), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.kue_mark), contentDescription = null, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                buildAnnotatedString { append("Kue"); withStyle(SpanStyle(color = K.KueBlue)) { append("Photos") } },
                color = K.Ink, fontSize = 20.sp, fontFamily = K.Unbounded, fontWeight = FontWeight.SemiBold,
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
        val askNotices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
            access = Media.access(context)
            val activity = context as? android.app.Activity
            val main = Media.permissions().first()
            // No answers means the question never showed (another was showing): that is not a no.
            onlyInSettings = access == Access.NONE && answers.isNotEmpty() && activity?.shouldShowRequestPermissionRationale(main) == false
            Report.note("photos allowed: " + access.name.lowercase() + (if (answers.isEmpty()) " (question didn't show)" else "") + (if (onlyInSettings) " · only in settings now" else ""))
            scope.launch { Media.load(context) }
            val prefs = context.getSharedPreferences("notices", android.content.Context.MODE_PRIVATE)
            if (answers.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked", false) &&
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                prefs.edit().putBoolean("asked", true).apply()
                askNotices.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        LaunchedEffect(Unit) { if (access == Access.NONE) ask.launch(Media.permissions()) }
        // Allowed in the phone's own settings while KuePhotos was in the background.
        LaunchedEffect(Media.loaded, Media.loading) { access = Media.access(context) }
        LaunchedEffect(Media.told) { if (Media.told.isNotEmpty()) { delay(2500); Media.told = "" } }

        BackHandler(enabled = viewing == null && screen != Screen.Photos) {
            screen = when (val now = screen) {
                is Screen.Album, Screen.Bin, Screen.Archive, Screen.BringIn, Screen.Copies -> Screen.Albums
                is Screen.ArchivePlace -> now.from
                else -> Screen.Photos
            }
        }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density, dens.fontScale * KueSettings.textScale),
        ) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Box(Modifier.weight(1f)) {
                        val open = { list: List<Shot>, i: Int -> viewing = Viewing(list, i) }
                        val home = { screen = Screen.Photos }
                        val settings = { screen = Screen.Settings }
                        if (access == Access.NONE && screen != Screen.Settings) {
                            Allow(onlyInSettings, onAllow = { ask.launch(Media.permissions()) }, onSettings = settings)
                        } else when (val s = screen) {
                            Screen.Photos -> Pages.Photos(access, onAllowAll = { ask.launch(Media.permissions()) }, onHome = home, onSettings = settings, onOpen = open)
                            Screen.Albums -> Pages.Albums(onHome = home, onSettings = settings, onOpen = { screen = it })
                            Screen.Favourites -> Pages.Favourites(onHome = home, onSettings = settings, onOpen = open)
                            Screen.Search -> Pages.Search(onHome = home, onSettings = settings, onOpen = open)
                            Screen.Bin -> Pages.Bin(onBack = { screen = Screen.Albums })
                            is Screen.Album -> Pages.Album(s, onBack = { screen = Screen.Albums }, onOpen = open)
                            Screen.Settings -> SettingsPage.Show(onBack = home, onChoosePlace = { screen = Screen.ArchivePlace(Screen.Settings) })
                            Screen.Archive -> ArchivePage.Show(onBack = { screen = Screen.Albums }, onChoose = { screen = Screen.ArchivePlace(Screen.Archive) }, onOpen = open)
                            Screen.BringIn -> TidyPage.BringIn(onBack = { screen = Screen.Albums })
                            Screen.Copies -> TidyPage.Copies(onBack = { screen = Screen.Albums })
                            is Screen.ArchivePlace -> ArchivePage.Choose(onBack = { screen = s.from }, onDone = { screen = s.from })
                        }
                    }
                    if (Media.told.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().background(K.Raised).padding(horizontal = 20.dp, vertical = 10.dp)) { Words(Media.told, 14) }
                    }
                    if (Updates.doing.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().background(K.Raised).padding(horizontal = 20.dp, vertical = 10.dp)) { Words(Updates.doing, 14) }
                    }
                    Updates.offer?.let { latest ->
                        // The same offer in every Kue app (Kevin, 10 December 2026: "Have them perform all the same way").
                        var updating by remember { mutableStateOf("") }
                        var reopenNote by remember { mutableStateOf("") }
                        Row(Modifier.fillMaxWidth().background(K.Panel).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val quietNow = Updates.quiet(context)
                            Words(
                                if (updating.isNotEmpty()) updating
                                else if (reopenNote.isNotEmpty()) reopenNote
                                else "KuePhotos " + latest.name + " is ready." + if (quietNow) " Update now, or it goes on when you leave KuePhotos." else "",
                                14, modifier = Modifier.weight(1f),
                            )
                            if (updating.isEmpty()) Button("Update", main = true) {
                                if (!Updates.mayInstall(context)) {
                                    Updates.openInstallPermission(context)
                                } else if (!Updates.mayReopen(context) && !Updates.askedReopen(context)) {
                                    // Once: Android's switch that lets KuePhotos open itself again after the update. Turned down, the
                                    // update still goes on next tap, with a notice to open it.
                                    Updates.markAskedReopen(context)
                                    reopenNote = "Turn on \"Allow display over other apps\" so KuePhotos opens again by itself after updating, then come back and tap Update."
                                    Updates.openReopenPermission(context)
                                } else {
                                    updating = "Putting version " + latest.name + " on…"
                                    scope.launch {
                                        val word = Updates.updateByHand(context) { updating = it }
                                        if (Updates.offer == null) Updates.offer = latest.takeIf { !word.startsWith("Putting") }
                                        updating = ""
                                        if (!word.startsWith("Putting")) Media.told = word
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            if (updating.isEmpty()) Button("Not now") { Updates.putOff = latest.code; Updates.offer = null }
                        }
                    }
                    if (screen in listOf(Screen.Photos, Screen.Albums, Screen.Favourites, Screen.Search)) Nav(screen) { screen = it }
                }
                viewing?.let { v -> Viewer.Show(v.shots, v.start, onClose = { viewing = null }) }
            }
        }
    }

    /** The four main pages along the bottom, each with its drawn Kue icon above its name. */
    @Composable
    private fun Nav(now: Screen, go: (Screen) -> Unit) {
        Row(Modifier.fillMaxWidth().background(K.Panel).padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceAround) {
            val items = listOf(
                Triple("Photos", Screen.Photos, PhotoIcons.PICTURES),
                Triple("Albums", Screen.Albums, KueSettings.Icons.VIEW_COVERS),
                Triple("Favourites", Screen.Favourites, PhotoIcons.HEART),
                Triple("Search", Screen.Search, KueSettings.Icons.SEARCH),
            )
            for ((label, target, icon) in items) {
                val on = now == target
                Column(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Tab, onClickLabel = label) { go(target) }.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    KueSettings.Icon(icon, 22.dp, if (on) K.Accent else K.Soft)
                    Spacer(Modifier.height(3.dp))
                    Words(label, 12, if (on) K.Accent else K.Soft, bold = on)
                }
            }
        }
    }

    /**
     * Before the photos can be shown: one line on why, and one button that says what it does (Kevin, 1 December 2026:
     * "Allow what?", "Ask what?"). When Android will no longer ask, the button opens the phone's settings and the line
     * under it says where to tap.
     */
    @Composable
    private fun Allow(onlyInSettings: Boolean, onAllow: () -> Unit, onSettings: () -> Unit) {
        val context = LocalContext.current
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                KueSettings.Icon(PhotoIcons.PICTURES, 72.dp, K.KueBlue, 1.6f)
                Spacer(Modifier.height(18.dp))
                Words("Your photos and videos", 22, bold = true)
                Spacer(Modifier.height(8.dp))
                Words("KuePhotos needs your yes to show the photos and videos on this phone. They stay on this phone.", 15, K.Soft)
                Spacer(Modifier.height(24.dp))
                if (onlyInSettings) {
                    Button("Open phone settings to allow photos", main = true, modifier = Modifier.fillMaxWidth()) { KueSettings.openPermissions(context) }
                    Spacer(Modifier.height(10.dp))
                    Words("Then tap Permissions › Photos and videos › Allow all.", 14, K.Soft)
                } else Button("Let KuePhotos see your photos", main = true, modifier = Modifier.fillMaxWidth(), onClick = onAllow)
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
