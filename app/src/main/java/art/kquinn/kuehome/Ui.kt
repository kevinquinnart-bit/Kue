// v2026.12.31
package art.kquinn.kuehome

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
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
import art.kquinn.kuehome.KueSettings.surface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * KueHome's colours: the Kue apps' dark blue page, deeper blue boxes, yellow, and the K's light blue; or the light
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

/** KueHome's own drawn icons, in the Kue style (24 by 24, drawn as lines). Drawn for Kue, never stock emoji. */
object HomeIcons {
    const val WIFI = "M3 9.5a13 13 0 0 1 18 0M6 13a8.5 8.5 0 0 1 12 0M9 16.3a4.3 4.3 0 0 1 6 0M12 19.5v.3"
    const val PLUG = "M8 3v5M16 3v5M5.5 8h13v3a6.5 6.5 0 0 1-13 0zM12 17.5V21"
    const val MOON = "M19.5 14.5A8 8 0 0 1 9.5 4.5a8 8 0 1 0 10 10z"
    const val BULB =
        "M9.5 18h5M10.5 21h3M12 3a6 6 0 0 0-3.6 10.8c.7.6 1.1 1.3 1.1 2.1v.1h5v-.1c0-.8.4-1.5 1.1-2.1A6 6 0 0 0 12 3z"
    const val POWER = "M12 3v8M7.1 6.4a7 7 0 1 0 9.8 0"
    const val ALL =
        "M3.5 9a3 3 0 1 1 6 0c0 1.1-.6 1.7-1 2.5V13h-4v-1.5c-.4-.8-1-1.4-1-2.5zM14.5 9a3 3 0 1 1 6 0c0 1.1-.6 1.7-1 2.5V13h-4v-1.5c-.4-.8-1-1.4-1-2.5zM5 16h3M16 16h3"
    const val TIMER = "M12 21a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM12 9v4l2.5 2.5M10 2.5h4"
    const val SUN =
        "M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"
    const val SPARKLE =
        "M11 3l1.8 5.2L18 10l-5.2 1.8L11 17l-1.8-5.2L4 10l5.2-1.8zM18.5 15l.8 2.2 2.2.8-2.2.8-.8 2.2-.8-2.2-2.2-.8 2.2-.8z"
    const val BLUETOOTH = "M7 7.5l10 9-5 4.5V3l5 4.5-10 9"
    const val STAR = "M12 3.5l2.6 5.3 5.9.9-4.3 4.1 1 5.8-5.2-2.7-5.2 2.7 1-5.8-4.3-4.1 5.9-.9z"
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

/** The top of every main page: the Kue K and KueHome (home), then the gear. */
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
                contentDescription = "Home",
                modifier = Modifier.height(36.dp),
                colorFilter = ColorFilter.tint(K.Ink),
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

    /** The sunrise, fading to sleep, following the sun, somebody home, colours from a photo, and music. */
    data object Moods : Screen()
}

object Ui {
    @Composable
    fun App() {
        KueSettings.Bars()
        val context = LocalContext.current
        var screen by remember { mutableStateOf<Screen>(Screen.Lights) }
        var allowed by remember { mutableStateOf(Ble.allowed(context)) }
        var onlyInSettings by remember { mutableStateOf(false) }
        var btOn by remember { mutableStateOf(Ble.on(context)) }
        // The "KueHome is on" notice after an update needs its own yes (Android 13 on). Asked once, after Bluetooth:
        // Android takes one question at a time and answers a second one asked at the same moment as "no" unseen.
        val askNotices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
                allowed = Ble.allowed(context)
                val activity = context as? Activity
                onlyInSettings =
                    !allowed &&
                        answers.isNotEmpty() &&
                        Ble.permissions().any {
                            activity?.shouldShowRequestPermissionRationale(it) == false &&
                                context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                        }
                Report.note(
                    "nearby devices allowed: $allowed" +
                        (if (answers.isEmpty()) " (question didn't show)" else "") +
                        (if (onlyInSettings) " · only in settings now" else "")
                )
                if (allowed && Lights.connectOnOpen) Ble.connectAll(context)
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
        val turnOn =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                btOn = Ble.on(context)
                if (btOn && allowed && Lights.connectOnOpen) Ble.connectAll(context)
            }
        LaunchedEffect(Unit) { if (!allowed && !Lights.wifiOnly) ask.launch(Ble.permissions()) }
        // Bluetooth turned on or off, or allowed in the phone's own settings, while KueHome is open.
        Every(1500) {
            val nowOn = Ble.on(context)
            val nowAllowed = Ble.allowed(context)
            if (nowOn && !btOn && nowAllowed && Lights.connectOnOpen) Ble.connectAll(context)
            btOn = nowOn
            allowed = nowAllowed
        }
        LaunchedEffect(Lights.told) {
            if (Lights.told.isNotEmpty()) {
                delay(3000)
                Lights.told = ""
            }
        }

        BackHandler(enabled = screen != Screen.Lights) { screen = Screen.Lights }

        // Settings › Look and feel › Text size: every word drawn bigger or smaller.
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Box(Modifier.weight(1f)) {
                        val home = { screen = Screen.Lights }
                        val settings = { screen = Screen.Settings }
                        if (!allowed && !Lights.wifiOnly && screen != Screen.Settings) {
                            Allow(onlyInSettings, onAllow = { ask.launch(Ble.permissions()) }, onSettings = settings)
                        } else
                            KueMotion.Pages(screen, Screen.Lights, K.Page) { s ->
                                when (s) {
                                    Screen.Lights ->
                                        HomePage.Show(
                                            btOn = btOn,
                                            onTurnOn = {
                                                runCatching {
                                                    turnOn.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                                                }
                                            },
                                            onSettings = settings,
                                            onOpen = { screen = Screen.Light(it) },
                                            onPreset = { screen = Screen.Preset(it) },
                                            onMoods = { screen = Screen.Moods },
                                        )
                                    Screen.Moods -> MoodPage.Show(onBack = home)
                                    is Screen.Light ->
                                        LightPage.Show(
                                            s.address,
                                            onBack = home,
                                            onPreset = { screen = Screen.Preset(it) },
                                        )
                                    is Screen.Preset -> PresetPage.Show(s.id, onBack = home)
                                    Screen.Settings -> SettingsPage.Show(onBack = home)
                                }
                            }
                    }
                    KueMotion.Told(Lights.told, K.look)
                    KueMotion.Told(Updates.doing, K.look)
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
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                KueSettings.Icon(HomeIcons.BULB, 72.dp, K.KueBlue, 1.6f)
                Spacer(Modifier.height(16.dp))
                Words("Your lights", 20, bold = true, centre = true)
                Spacer(Modifier.height(8.dp))
                Words(
                    "Bluetooth lights are found through nearby devices, which Android asks you to allow first. Wi-Fi lights and plugs don't need it.",
                    15,
                    K.Soft,
                    centre = true,
                )
                Spacer(Modifier.height(24.dp))
                if (onlyInSettings) {
                    Button("Open phone settings to allow nearby devices", main = true) {
                        KueSettings.openPermissions(context)
                    }
                    Spacer(Modifier.height(10.dp))
                    Words("Then tap Permissions › Nearby devices › Allow.", 13, K.Soft, centre = true)
                } else Button("Let KueHome find your lights", main = true, onClick = onAllow)
                Spacer(Modifier.height(10.dp))
                Button("Mine are all on Wi-Fi") { Lights.chooseWifiOnly(true) }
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
