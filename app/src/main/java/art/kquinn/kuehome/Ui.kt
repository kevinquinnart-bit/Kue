package art.kquinn.kuehome

// v0.2 (12 December 2026): presets. No box buttons on a phone (Kevin, 12 December 2026).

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

/** KueHome's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue. */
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
    /** The name, KueHome, only: Unbounded SemiBold, as in every Kue app. Free under the SIL Open Font License. */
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

/** KueHome's own drawn icons, in the Kue style (24 by 24, drawn as lines). Drawn for Kue, never stock emoji. */
object HomeIcons {
    const val BULB = "M9.5 18h5M10.5 21h3M12 3a6 6 0 0 0-3.6 10.8c.7.6 1.1 1.3 1.1 2.1v.1h5v-.1c0-.8.4-1.5 1.1-2.1A6 6 0 0 0 12 3z"
    const val POWER = "M12 3v8M7.1 6.4a7 7 0 1 0 9.8 0"
    const val ALL = "M3.5 9a3 3 0 1 1 6 0c0 1.1-.6 1.7-1 2.5V13h-4v-1.5c-.4-.8-1-1.4-1-2.5zM14.5 9a3 3 0 1 1 6 0c0 1.1-.6 1.7-1 2.5V13h-4v-1.5c-.4-.8-1-1.4-1-2.5zM5 16h3M16 16h3"
    const val TIMER = "M12 21a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM12 9v4l2.5 2.5M10 2.5h4"
    const val SUN = "M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"
    const val SPARKLE = "M11 3l1.8 5.2L18 10l-5.2 1.8L11 17l-1.8-5.2L4 10l5.2-1.8zM18.5 15l.8 2.2 2.2.8-2.2.8-.8 2.2-.8-2.2-2.2-.8 2.2-.8z"
    const val BLUETOOTH = "M7 7.5l10 9-5 4.5V3l5 4.5-10 9"
    const val STAR = "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8-5.2-2.7-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z"
    const val WHEEL = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM12 3v6M12 15v6M3 12h6M15 12h6"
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

/** The top of every main page: the Kue K and KueHome (home), then the gear. */
@Composable
internal fun TopBar(onHome: () -> Unit, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp).height(KueSettings.TITLE_ROW), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Home", onClick = onHome), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.kue_mark), contentDescription = null, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                buildAnnotatedString { append("Kue"); withStyle(SpanStyle(color = K.KueBlue)) { append("Home") } },
                color = K.Ink, fontSize = 20.sp, fontFamily = K.Unbounded, fontWeight = FontWeight.SemiBold,
            )
        }
        IconButton(KueSettings.Icons.GEAR, "Settings", onClick = onSettings)
    }
}

/** The pages, as a person moves between them. */
sealed class Screen {
    data object Lights : Screen()
    data object Settings : Screen()
    /** One light, or every light at once ([address] is null). */
    data class Light(val address: String?) : Screen()
    data class Preset(val id: String) : Screen()
}

object Ui {
    @Composable
    fun App() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var screen by remember { mutableStateOf<Screen>(Screen.Lights) }
        var allowed by remember { mutableStateOf(Ble.allowed(context)) }
        var onlyInSettings by remember { mutableStateOf(false) }
        var btOn by remember { mutableStateOf(Ble.on(context)) }
        // The "KueHome is on" notice after an update needs its own yes (Android 13 on). Asked once, after Bluetooth:
        // Android takes one question at a time and answers a second one asked at the same moment as "no" unseen.
        val askNotices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
            allowed = Ble.allowed(context)
            val activity = context as? android.app.Activity
            onlyInSettings = !allowed && answers.isNotEmpty() && Ble.permissions().any { activity?.shouldShowRequestPermissionRationale(it) == false && context.checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
            Report.note("nearby devices allowed: $allowed" + (if (answers.isEmpty()) " (question didn't show)" else "") + (if (onlyInSettings) " · only in settings now" else ""))
            if (allowed && Lights.connectOnOpen) Ble.connectAll(context)
            val prefs = context.getSharedPreferences("notices", android.content.Context.MODE_PRIVATE)
            if (answers.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked", false) &&
                context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                prefs.edit().putBoolean("asked", true).apply()
                askNotices.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        val turnOn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            btOn = Ble.on(context)
            if (btOn && allowed && Lights.connectOnOpen) Ble.connectAll(context)
        }
        LaunchedEffect(Unit) { if (!allowed) ask.launch(Ble.permissions()) }
        // Bluetooth turned on or off, or allowed in the phone's own settings, while KueHome is open.
        LaunchedEffect(Unit) {
            while (true) {
                delay(1500)
                val nowOn = Ble.on(context)
                val nowAllowed = Ble.allowed(context)
                if (nowOn && !btOn && nowAllowed && Lights.connectOnOpen) Ble.connectAll(context)
                btOn = nowOn
                allowed = nowAllowed
            }
        }
        LaunchedEffect(Lights.told) { if (Lights.told.isNotEmpty()) { delay(3000); Lights.told = "" } }

        BackHandler(enabled = screen != Screen.Lights) { screen = Screen.Lights }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dens.density, dens.fontScale * KueSettings.textScale),
        ) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Box(Modifier.weight(1f)) {
                        val home = { screen = Screen.Lights }
                        val settings = { screen = Screen.Settings }
                        if (!allowed && screen != Screen.Settings) {
                            Allow(onlyInSettings, onAllow = { ask.launch(Ble.permissions()) }, onSettings = settings)
                        } else when (val s = screen) {
                            Screen.Lights -> HomePage.Show(
                                btOn = btOn,
                                onTurnOn = { runCatching { turnOn.launch(android.content.Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)) } },
                                onSettings = settings,
                                onOpen = { screen = Screen.Light(it) },
                                onPreset = { screen = Screen.Preset(it) },
                            )
                            is Screen.Light -> LightPage.Show(s.address, onBack = home, onPreset = { screen = Screen.Preset(it) })
                            is Screen.Preset -> PresetPage.Show(s.id, onBack = home)
                            Screen.Settings -> SettingsPage.Show(onBack = home)
                        }
                    }
                    if (Lights.told.isNotEmpty()) {
                        Box(Modifier.fillMaxWidth().background(K.Raised).padding(horizontal = 20.dp, vertical = 10.dp)) { Words(Lights.told, 14) }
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
                                else "KueHome " + latest.name + " is ready." + if (quietNow) " Update now, or it goes on when you leave KueHome." else "",
                                14, modifier = Modifier.weight(1f),
                            )
                            if (updating.isEmpty()) Button("Update", main = true) {
                                if (!Updates.mayInstall(context)) {
                                    Updates.openInstallPermission(context)
                                } else if (!Updates.mayReopen(context) && !Updates.askedReopen(context)) {
                                    Updates.markAskedReopen(context)
                                    reopenNote = "Turn on \"Allow display over other apps\" so KueHome opens again by itself after updating, then come back and tap Update."
                                    Updates.openReopenPermission(context)
                                } else {
                                    updating = "Putting version " + latest.name + " on…"
                                    scope.launch {
                                        val word = Updates.updateByHand(context) { updating = it }
                                        if (Updates.offer == null) Updates.offer = latest.takeIf { !word.startsWith("Putting") }
                                        updating = ""
                                        if (!word.startsWith("Putting")) Lights.told = word
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            if (updating.isEmpty()) Button("Not now") { Updates.putOff = latest.code; Updates.offer = null }
                        }
                    }
                }
            }
        }
    }

    /**
     * Before the lights can be found: one line on why, and one button that says what it does. When Android will no
     * longer ask, the button opens the phone's settings and the line under it says where to tap.
     */
    @Composable
    private fun Allow(onlyInSettings: Boolean, onAllow: () -> Unit, onSettings: () -> Unit) {
        val context = LocalContext.current
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                KueSettings.Icon(HomeIcons.BULB, 72.dp, K.KueBlue, 1.6f)
                Spacer(Modifier.height(18.dp))
                Words("Your lights", 22, bold = true)
                Spacer(Modifier.height(8.dp))
                Words("KueHome talks to your lights over Bluetooth. Android asks you to allow nearby devices first.", 15, K.Soft)
                Spacer(Modifier.height(24.dp))
                if (onlyInSettings) {
                    Button("Open phone settings to allow nearby devices", main = true, modifier = Modifier.fillMaxWidth()) { KueSettings.openPermissions(context) }
                    Spacer(Modifier.height(10.dp))
                    Words("Then tap Permissions › Nearby devices › Allow.", 14, K.Soft)
                } else Button("Let KueHome find your lights", main = true, modifier = Modifier.fillMaxWidth(), onClick = onAllow)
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
