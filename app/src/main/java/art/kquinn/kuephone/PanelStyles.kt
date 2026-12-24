// v2026.12.24
package art.kquinn.kuephone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import art.kquinn.kuephone.KueSettings.surface
import kotlin.math.cos
import org.json.JSONObject

/**
 * How one panel on a page is dressed. [look]: 0 the Kue panel, 1 clear, 2 filled, 3 an outline; [colour] one of
 * [Styles.COLOURS] (-1: as it comes); [shape]: 0 rounded, 1 round, 2 square; [word] whether a button says its name;
 * [face]: how the battery is drawn, 0 a ring, 1 a battery, 2 just the number, 3 an upright battery with bars in it.
 */
data class PanelStyle(
    val look: Int = 0,
    val colour: Int = -1,
    val shape: Int = 0,
    val word: Boolean = true,
    val face: Int = 0,
) {
    fun toJson(): JSONObject =
        JSONObject().put("l", look).put("c", colour).put("s", shape).put("w", word).put("f", face)

    companion object {
        fun fromJson(o: JSONObject): PanelStyle =
            PanelStyle(
                o.optInt("l").coerceIn(0, 3),
                o.optInt("c", -1).coerceIn(-1, 6),
                o.optInt("s").coerceIn(0, 2),
                o.optBoolean("w", true),
                o.optInt("f").coerceIn(0, 3),
            )
    }
}

/** How panel [id] is dressed. */
fun Layout.styleFor(id: Int): PanelStyle =
    panelStyles[id]
        ?: if (People.idOf(panelWidgets[id]) != null) PanelStyle(look = 1, shape = 1)
        else if (panelWidgets[id] == Sos.KEY) PanelStyle(look = 2, colour = 4) else PanelStyle()

fun Layout.withStyle(id: Int, change: (PanelStyle) -> PanelStyle): Layout =
    copy(panelStyles = panelStyles + (id to change(styleFor(id))))

/**
 * How far the corners of box [w], [tall] dp high, really bend, as [Styles.dressed] draws it: never more than half its
 * height.
 */
fun Layout.bendOf(w: WidgetSlot, tall: Float): Float {
    val key = panelWidgets[w.widgetId]
    val shape = if (key in Panels.BUTTONS && People.idOf(key) == null) styleFor(w.widgetId).shape else 0
    return minOf(if (shape == 1) tall / 2 else if (shape == 2) 6f else 18f, tall / 2)
}

/**
 * The bend of the box at each corner of the dock: top left, top right, bottom right, bottom left. Under 0 where an
 * app's row is at that corner, not a box ([only]: there are none).
 */
fun Layout.dockBends(only: Boolean, tall: (WidgetSlot) -> Float = { it.heightDp.toFloat() }): List<Float> {
    val lines =
        widgets
            .filter { it.page == Layout.DOCK_PAGE }
            .let { d -> if (dockAllButtons()) d.chunked(DOCK_LINE) else listOf(d) }
    if (lines.isEmpty() || lines[0].isEmpty()) return List(4) { -1f }
    fun at(w: WidgetSlot) = bendOf(w, tall(w))
    return listOf(at(lines[0].first()), at(lines[0].last())) +
        if (only) listOf(at(lines.last().last()), at(lines.last().first())) else listOf(-1f, -1f)
}

object Styles {
    val COLOURS =
        listOf(0xFFFFD23F, 0xFF5CCEFF, 0xFFFFFFFF, 0xFF7CE38B, 0xFFFF7B72, 0xFFB79CFF, 0xFFFFA24C).map { Color(it) }
    private val COLOUR_NAMES = listOf("Yellow", "Blue", "White", "Green", "Red", "Purple", "Orange")

    fun colourName(n: Int): String = COLOUR_NAMES[n]

    /** What is being restyled, or put in a grid ([Grids]), or null: its choices show in place of the foot bar. */
    var open by mutableStateOf<Int?>(null)

    /** The Voice button while it listens: lit and unlit, about once a second; just lit with motion turned down. */
    @Composable
    internal fun Modifier.blinking(s: PanelStyle): Modifier {
        val shape = shapeOf(s, true)
        val beat = blink()
        return background(K.Accent.copy(alpha = 0.06f + 0.3f * beat), shape)
            .border(2.5.dp, K.Accent.copy(alpha = 0.3f + 0.7f * beat), shape)
    }

    /** From 0 to 1 and back. */
    @Composable
    internal fun blink(): Float =
        if (Phone.reduceMotion) 1f
        else
            rememberInfiniteTransition(label = "listening")
                .animateFloat(
                    0f,
                    1f,
                    infiniteRepeatable(
                        tween(KueMotion.BLINK),
                        RepeatMode.Reverse,
                    ),
                    label = "blink",
                )
                .value

    /** A box's shade on the home screen, where a wallpaper may show through it. */
    internal fun boxFill(): Color = K.Panel.copy(alpha = maxOf(Phone.panelAlpha, 0.88f))

    /** The one box of the home screen: every panel, the bar, the rows of apps. */
    internal fun Modifier.box(shape: Shape = RoundedCornerShape(16.dp)): Modifier = surface(K.look, shape, boxFill())

    private fun shapeOf(s: PanelStyle, button: Boolean, inBox: Boolean = false) =
        when {
            // In a box with others its corners bend less than the box's, so they fit it.
            !button || s.shape == 0 -> RoundedCornerShape(if (inBox) 12.dp else 16.dp)
            s.shape == 1 -> CircleShape
            else -> RoundedCornerShape(6.dp)
        }

    /**
     * The box a panel sits in, as [s] has it. [inBox] with others, a small one has a shade of its own, and anything
     * bigger none: the box round them all is enough.
     */
    @Composable
    fun Modifier.dressed(s: PanelStyle, button: Boolean, inBox: Boolean = false): Modifier {
        val shape = shapeOf(s, button, inBox)
        val edge = COLOURS.getOrNull(s.colour) ?: K.KueBlue
        return clip(shape)
            .then(
                when (s.look) {
                    1 -> Modifier
                    2 -> Modifier.background(if (button) COLOURS.getOrElse(s.colour) { K.Accent } else K.Raised)
                    3 -> Modifier.border(2.dp, edge, shape)
                    else ->
                        if (inBox) (if (button) Modifier.background(K.Raised.copy(alpha = 0.5f)) else Modifier)
                        else if (s.colour < 0) Modifier.box(shape)
                        // A colour of its own: its edge says so.
                        else
                            Modifier.background(boxFill())
                                .border(
                                    1.dp,
                                    Brush.verticalGradient(listOf(edge.copy(alpha = 0.75f), edge.copy(alpha = 0.25f))),
                                    shape,
                                )
                }
            )
    }

    /** What a button is drawn in: dark on a filled one, else its colour. */
    private fun ink(s: PanelStyle): Color = if (s.look == 2) K.Dark else COLOURS.getOrElse(s.colour) { K.Accent }

    private fun words(s: PanelStyle): Color = if (s.look == 2) K.Dark else K.Ink

    /** The sizes a number in a small one comes in, so ones beside each other match; and the word under it. */
    private val NUMBERS = listOf(56f, 40f, 32f, 24f, 20f, 17f, 15f, 13f, 12f)

    private fun under(number: Float): Float =
        when {
            number > 39f -> 17f
            number > 31f -> 15f
            number > 23f -> 13f
            else -> 12f
        }

    /** The biggest letter size, of those, that is no more than [most]; 0 when that is too small to read. */
    private fun letters(most: Float): Float = NUMBERS.firstOrNull { it <= most } ?: 0f

    /** How wide [text] is, in times its letter size. */
    @Composable
    private fun across(text: String, bold: Boolean): Float {
        val measurer = rememberTextMeasurer(1)
        val density = LocalDensity.current
        return remember(text, bold, density) {
            val style =
                TextStyle(
                    fontFamily = K.Poppins,
                    fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = with(density) { 100.dp.toSp() },
                )
            with(density) { measurer.measure(text, style, maxLines = 1).size.width.toDp().value } / 100f
        }
    }

    /** What a sign with a colour of its own is drawn in: that, unless another has been chosen. */
    fun signColour(s: PanelStyle, own: Color): Color =
        if (s.look == 2) K.Dark else COLOURS.getOrNull(s.colour) ?: own

    /**
     * A sign with a number and a word: beside it where there is more width than height, else under it. All of it grows
     * with its place, a size at a time, and nothing is cut; the word goes first where there isn't room for both.
     */
    @Composable
    fun SignFace(value: String, unit: String, s: PanelStyle, ink: Color, sign: @Composable (Dp) -> Unit) {
        val colour = if (s.look == 2) K.Dark else ink
        val soft = if (s.look == 2) K.Dark.copy(alpha = 0.75f) else K.Soft
        val number = across(value, bold = true)
        val word = across(unit, bold = false)
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val w = maxWidth.value
            val h = maxHeight.value
            val beside = w > h * 1.25f
            // Air over and under it, more of it the taller the place is.
            val tall = h - ((h - 36f) * (if (beside) 0.4f else 0.25f)).coerceAtLeast(0f)
            val pic = if (beside) minOf(tall * 0.72f, w * 0.3f, 48f) else 0f
            val free = if (beside) w - pic - 6f else w * 0.82f
            fun line(n: Float, says: Boolean) = n * 1.15f + if (says) under(n) * 1.25f else 0f
            // A number by itself is no bigger than most of the height, as with its word it wouldn't be.
            fun fits(n: Float, says: Boolean) =
                n * number <= free &&
                    line(n, says) + (if (beside) 0f else n * 1.1f + 2f) <= (if (says || !beside) tall else tall * 0.7f)
            val both = if (s.word && unit.isNotEmpty()) NUMBERS.firstOrNull { fits(it, true) && it >= 13f } else null
            // One whose word is too wide has the number the same size as those with theirs.
            val size = both ?: NUMBERS.firstOrNull { fits(it, false) } ?: 12f
            val says = both != null && under(both) * word <= free
            val words: @Composable () -> Unit = {
                Label(value, size, colour, bold = true, line = 1.15f)
                if (says) Label(unit, under(size), soft, line = 1.25f)
            }
            if (beside)
                // In line with the ones over and under it while it is narrow; in the middle of a wide place.
                Row(
                    if (w < 116f) Modifier.fillMaxWidth() else Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(pic.dp), contentAlignment = Alignment.Center) { sign(pic.dp) }
                    Spacer(Modifier.width(6.dp))
                    Column { words() }
                }
            else {
                val over = minOf(tall - line(size, says) - 2f, w * 0.5f, 72f).coerceAtLeast(12f)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(over.dp), contentAlignment = Alignment.Center) { sign(over.dp) }
                    Spacer(Modifier.height(2.dp))
                    words()
                }
            }
        }
    }

    /** [text] at one size, whatever the phone's own; with [line], in a line that many times as tall as its letters. */
    @Composable
    internal fun Label(text: String, size: Float, colour: Color, bold: Boolean = false, line: Float = 0f) {
        // Sized to its button, not to the phone's own larger text, so it always fits. By itself a line has all the room
        // its letters could want, so it is let out over its own edges.
        val scale = LocalDensity.current.fontScale
        val close = Modifier.height((size * line).dp).wrapContentHeight(Alignment.CenterVertically, unbounded = true)
        Text(
            text,
            if (line > 0f) close else Modifier,
            color = colour,
            fontSize = (size / scale).let { TextUnit(it, TextUnitType.Sp) },
            fontFamily = K.Poppins,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
        )
    }

    /**
     * Whether a button [h] dp tall inside has room for its word: under the icon it needs more height than beside it.
     */
    internal fun roomForWord(h: Float, aside: Boolean): Boolean = h >= if (aside) 26f else 60f

    /** One button: its icon, and its word under it, or beside it when it is wide. Everything grows with the button. */
    @Composable
    fun ButtonFace(icon: String, word: String, s: PanelStyle, line: List<String> = emptyList()) {
        // [line]: the words of the ones it stands in line with, so they are all one size.
        val long = (line + word).distinct().map { across(it, bold = false) }.max()
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val w = maxWidth.value
            val h = maxHeight.value
            val aside = w > h * 1.7f
            val beside = minOf(h * 0.5f, 44f, if (line.isNotEmpty()) w * 0.22f else 44f)
            val text =
                letters(
                    if (aside) minOf(maxOf(beside * 0.62f, 13f), (w - beside * 1.3f - 6f) / long)
                    else minOf(h * 0.2f, (w - 4f) / long, 20f)
                )
            // Too small for a word that can be read: the icon alone, filling it. In a narrow one always, so that ones
            // beside each other match whatever their names.
            val says = s.word && roomForWord(h, aside) && text > 0f && (!aside || w >= 92f)
            val wide = says && aside
            val size = if (wide) beside else if (says) minOf(w * 0.44f, h * 0.42f) else minOf(w, h) * 0.72f
            if (wide)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.Icon(icon, size.dp, ink(s), 2f)
                    Spacer(Modifier.width((size * 0.3f).dp))
                    Label(word, text, words(s))
                }
            else
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    KueSettings.Icon(icon, size.dp, ink(s), 2f)
                    if (says) {
                        Spacer(Modifier.height((h * 0.05f).dp))
                        Label(word, text, words(s))
                    }
                }
        }
    }

    /**
     * The battery now: how full, whether charging, and minutes to full while charging (-1: not known). Follows every
     * change.
     */
    @Composable
    private fun battery(): Triple<Int, Boolean, Int> {
        val context = LocalContext.current
        fun read(i: Intent?): Triple<Int, Boolean, Int> {
            val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val of = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
            val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val charging =
                status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            val left =
                if (charging && Build.VERSION.SDK_INT >= 28)
                    runCatching { context.getSystemService(BatteryManager::class.java).computeChargeTimeRemaining() }
                        .getOrDefault(-1L)
                else -1L
            return Triple(
                if (level < 0) -1 else level * 100 / of,
                charging,
                if (left > 0) (left / 60_000L).toInt() else -1,
            )
        }
        var now by remember { mutableStateOf(Triple(-1, false, -1)) }
        DisposableEffect(Unit) {
            val r =
                object : BroadcastReceiver() {
                    override fun onReceive(c: Context?, i: Intent?) {
                        now = read(i)
                    }
                }
            val at = runCatching {
                ContextCompat.registerReceiver(
                    context,
                    r,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            }
                .getOrNull()
            if (at != null) now = read(at)
            onDispose { runCatching { context.unregisterReceiver(r) } }
        }
        return now
    }

    @Composable
    fun BatteryFace(s: PanelStyle) {
        val (level, charging, left) = battery()
        val colour = batteryColour(s, level, charging)
        val short = if (charging) (if (level >= 100) "Full" else "Charging") else "Battery"
        val number = if (level < 0) "–" else "$level%"
        val says =
            when {
                !charging -> "Battery"
                level >= 100 -> "Full"
                left > 0 -> if (left >= 60) "Full in ${left / 60}h ${left % 60}m" else "Full in ${left}m"
                else -> "Charging"
            }
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val w = maxWidth.value
            val h = maxHeight.value
            // A circle has its number in it where that can be read; any other sign has it, and its word, as the
            // readings have theirs.
            val word = s.word && roomForWord(h, false)
            val across = if (word) minOf(w * 0.8f, h * 0.66f) else minOf(w, h) * 0.86f
            if (s.face != 2 && (s.face != 0 || across < 40f)) {
                SignFace(number, says.lowercase(), s, words(s)) { size -> BatterySign(s, level, charging, size) }
                return@BoxWithConstraints
            }
            val under = letters(minOf(h * 0.16f, (w - 8f) / 5.2f, 17f)).coerceAtLeast(12f)
            // The number on its own breathes.
            val run = if (s.face == 2) flow(charging, level) else null
            Column(
                Modifier.graphicsLayer {
                    if (run != null) alpha = 0.7f + 0.3f * cos(run.value * 2 * Math.PI.toFloat())
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (s.face == 0) Ring(level, number.removeSuffix("%"), colour, words(s), across.dp, charging)
                else
                    Label(
                        number,
                        letters(minOf(h * (if (word) 0.42f else 0.6f), (w - 8f) / 2.7f, 56f)).coerceAtLeast(12f),
                        if (charging || level in 0..15) colour else words(s),
                        bold = true,
                        line = 1.15f,
                    )
                if (word) {
                    Spacer(Modifier.height((h * 0.04f).dp))
                    Label(short, under, words(s), line = 1.25f)
                }
            }
        }
    }

    /** The battery's own sign as [s] has it, [size] big, now. */
    @Composable
    fun BatterySign(s: PanelStyle, size: Dp) {
        val (level, charging) = battery()
        BatterySign(s, level, charging, size)
    }

    @Composable
    private fun BatterySign(s: PanelStyle, level: Int, charging: Boolean, size: Dp) {
        val colour = batteryColour(s, level, charging)
        when (s.face) {
            0 -> Ring(level, "", colour, words(s), size, charging)
            1 -> Cell(level, charging, colour, words(s), size)
            else -> Bars(level, charging, colour, words(s), size)
        }
    }

    private fun batteryColour(s: PanelStyle, level: Int, charging: Boolean): Color =
        when {
            s.look == 2 -> K.Dark
            level in 0..15 && !charging -> KueSettings.Bad
            charging -> KueSettings.Good
            else -> COLOURS.getOrElse(s.colour) { K.Accent }
        }

    /**
     * While it charges a light runs along the battery, over and over: how far along it is, 0 to 1, or null when it is
     * still (not charging, full, or Reduce motion).
     */
    @Composable
    internal fun flow(charging: Boolean, level: Int): State<Float>? {
        if (!charging || level >= 100 || Phone.reduceMotion) return null
        return rememberInfiniteTransition(label = "charging")
            .animateFloat(
                0f,
                1f,
                infiniteRepeatable(
                    tween(
                        KueMotion.LAP,
                        easing = LinearEasing,
                    )
                ),
                label = "flow",
            )
    }

    /** The level as a ring, round its number when that is in it. */
    @Composable
    private fun Ring(level: Int, number: String, colour: Color, ink: Color, size: Dp, charging: Boolean) {
        val run = flow(charging, level)
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val t = this.size.minDimension * 0.1f
                val box = Size(this.size.width - t, this.size.height - t)
                drawArc(ink.copy(alpha = 0.18f), -90f, 360f, false, Offset(t / 2, t / 2), box, style = Stroke(t))
                if (level > 0)
                    drawArc(
                        colour,
                        -90f,
                        3.6f * level,
                        false,
                        Offset(t / 2, t / 2),
                        box,
                        style = Stroke(t, cap = StrokeCap.Round),
                    )
                // A light going round it, brightest in front.
                if (run != null)
                    for (n in 0..4) drawArc(
                        Color.White.copy(alpha = 0.85f - n * 0.17f),
                        run.value * 360f - 90f - n * 9f,
                        9f,
                        false,
                        Offset(t / 2, t / 2),
                        box,
                        style = Stroke(t),
                    )
            }
            if (number.isNotEmpty())
                Label(number, letters(size.value * if (number.length > 2) 0.3f else 0.38f), ink, bold = true)
            else if (charging) KueSettings.Icon(BOLT, size * 0.55f, colour, 1f, filled = true)
        }
    }

    /** The level as a battery lying down, filled as far as it is full, with a bolt while it charges. */
    @Composable
    private fun Cell(level: Int, charging: Boolean, colour: Color, ink: Color, size: Dp) {
        val run = flow(charging, level)
        Box(Modifier.width(size).height(size * 0.56f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val t = this.size.height * 0.09f
                val nub = this.size.width * 0.07f
                val body = Size(this.size.width - nub - t, this.size.height - t)
                val r = CornerRadius(this.size.height * 0.24f)
                drawRoundRect(ink, Offset(t / 2, t / 2), body, r, style = Stroke(t))
                drawRoundRect(
                    ink,
                    Offset(this.size.width - nub, this.size.height * 0.32f),
                    Size(nub, this.size.height * 0.36f),
                    CornerRadius(nub / 2),
                )
                val pad = t * 1.7f
                val full = body.width - pad * 2 + t
                if (level > 0)
                    drawRoundRect(
                        colour,
                        Offset(pad, pad),
                        Size(full * level / 100f, body.height - pad * 2 + t),
                        CornerRadius(this.size.height * 0.13f),
                    )
                // It fills up from where it is to the end, fading as it goes.
                if (run != null) {
                    val from = full * level / 100f
                    val to = from + (full - from) * run.value
                    drawRoundRect(
                        colour.copy(alpha = 0.55f * (1f - run.value * 0.75f)),
                        Offset(pad, pad),
                        Size(to, body.height - pad * 2 + t),
                        CornerRadius(this.size.height * 0.13f),
                    )
                    // And a light runs through what is there.
                    val band = full * 0.16f
                    val x = pad + (from + band) * run.value - band
                    val l = maxOf(x, pad)
                    val r2 = minOf(x + band, pad + from)
                    if (r2 > l)
                        drawRect(
                            Color.White.copy(alpha = 0.45f),
                            Offset(l, pad),
                            Size(r2 - l, body.height - pad * 2 + t),
                        )
                }
            }
            if (charging) KueSettings.Icon(BOLT, size * 0.36f, K.Dark, 1f, filled = true)
        }
    }

    /** A flash of lightning: charging. */
    private const val BOLT = "M13 3L5 13.5h5.5L10 21l8.5-11H13z"

    /** How wide the upright battery is for its height, and its bars. */
    private const val UPRIGHT = 0.58f
    private const val BARS = 5

    /** How many bars are lit at [level]: one for every fifth, the last of them while there is anything left. */
    internal fun barsAt(level: Int): Int = if (level <= 0) 0 else ((level + 19) / 20).coerceAtMost(BARS)

    /**
     * The level as a battery standing up with bars in it, lit from the foot. While it charges the rest light one after
     * another, up to the top and over again.
     */
    @Composable
    private fun Bars(level: Int, charging: Boolean, colour: Color, ink: Color, size: Dp) {
        val run = flow(charging, level)
        Box(Modifier.width(size * UPRIGHT).height(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                val t = h * 0.055f
                val nub = h * 0.07f
                drawRoundRect(ink, Offset(w * 0.31f, 0f), Size(w * 0.38f, nub + t), CornerRadius(nub * 0.4f))
                drawRoundRect(
                    ink,
                    Offset(t / 2, nub + t / 2),
                    Size(w - t, h - nub - t),
                    CornerRadius(w * 0.17f),
                    style = Stroke(t),
                )
                val pad = t * 1.9f
                val gap = t * 0.85f
                val each = (h - nub - pad * 2 - gap * (BARS - 1)) / BARS
                val on = barsAt(level)
                val to = if (run == null) on else on + (run.value * (BARS - on + 1)).toInt()
                for (n in 0 until BARS) drawRoundRect(
                    if (n < on) colour else if (n < to) colour.copy(alpha = 0.55f) else ink.copy(alpha = 0.13f),
                    Offset(pad, h - pad - each * (n + 1) - gap * n),
                    Size(w - pad * 2, each),
                    CornerRadius(each * 0.24f),
                )
            }
            // Charging and nothing moving to say so (full, or Reduce motion): the flash, edged so it shows on any bar.
            if (charging && run == null) {
                KueSettings.Icon(BOLT, size * 0.5f, K.Dark, 6f, filled = true)
                KueSettings.Icon(BOLT, size * 0.5f, Color.White, 0.5f, filled = true)
            }
        }
    }

    /** Which of its two ways [key] is, for what can be another way altogether; 0 as it came. */
    fun way(key: String): Int =
        when (key) {
            Panels.TOOLS -> if (Phone.searchBar) 0 else 1
            Panels.DIARY -> if (Phone.diaryList) 1 else 0
            Panels.TIME -> if (Phone.clockAlarm) 0 else 1
            else -> 0
        }

    private val LOOKS = listOf("Plain" to 0, "No box" to 1, "Filled" to 2, "Outline" to 3)

    /** The ways the battery is drawn, as they are offered. */
    private val FACES = listOf("Circle" to 0, "Bars" to 3, "Battery" to 1, "Number" to 2)

    /** What the choices for something on the page are on, over its foot or its top. */
    @Composable
    internal fun Offered(content: @Composable ColumnScope.() -> Unit) =
        Column(
            Modifier.fillMaxWidth()
                .surface(K.look, RoundedCornerShape(24.dp), K.Sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )

    /** How [id] can look: every choice drawn as it would be, and seen on it at once as it is picked. */
    @Composable
    fun Choices(id: Int) {
        val layout = Store.layout
        val key = layout.panelWidgets[id]
        if (key == null) {
            open = null
            return
        }
        val s = layout.styleFor(id)
        val button = key in Panels.BUTTONS
        val inBox = layout.boxOf(id) != null
        val has = layout.roomOf(id, Store.wide)
        fun set(change: (PanelStyle) -> PanelStyle) = Store.update { it.withStyle(id, change).levelDock(id) }
        val drawn: @Composable (PanelStyle) -> Unit = { Mini(key, id, it, inBox, has) }
        Offered {
            Functions.behind(key)?.let { b ->
                KueSettings.Go(b.name, b.now, K.look) {
                    open = null
                    Nav.resizing = null
                    Nav.sheet = b.sheet
                }
            }
            when (key) {
                Panels.TOOLS ->
                    Pictures(listOf("One bar", "Three buttons"), way(key), { Phone.chooseSearchBar(it == 0) }) { n ->
                        KueCard.BarPicture(n == 0)
                    }
                Panels.DIARY ->
                    Pictures(listOf("The week", "What is on"), way(key), { Phone.chooseDiaryList(it == 1) }) { n ->
                        Mini(key, id, s, inBox, has, way = n)
                    }
                Panels.TIME ->
                    Pictures(listOf("Alarm clock", "None"), way(key), { Phone.chooseClockAlarm(it == 0) }) { n ->
                        Mini(key, id, s, inBox, has, way = n)
                    }
            }
            if (key != Panels.TOOLS) {
                // In a box with others something plain has no box of its own already.
                val looks = LOOKS.filter { (_, look) -> look != 1 || button || !inBox }
                Pictures(
                    looks.map { it.first },
                    looks.indexOfFirst { it.second == s.look }.coerceAtLeast(0),
                    { n -> set { it.copy(look = looks[n].second) } },
                ) { n ->
                    drawn(s.copy(look = looks[n].second))
                }
            }
            if (key == Panels.BATTERY)
                Pictures(
                    FACES.map { it.first },
                    FACES.indexOfFirst { it.second == s.face },
                    { n -> set { it.copy(face = FACES[n].second) } },
                ) { n ->
                    drawn(s.copy(face = FACES[n].second))
                }
            if (button)
                Pictures(
                    listOf("Rounded", "Round", "Square", "Word", "No word"),
                    -1,
                    { n -> set { if (n < 3) it.copy(shape = n) else it.copy(word = n == 3) } },
                    { n -> if (n < 3) s.shape == n else s.word == (n == 3) },
                    tall = 80,
                ) { n ->
                    // The shape is seen on a box, so it is drawn with one.
                    if (n < 3) drawn(s.copy(shape = n, look = if (s.look == 1) 0 else s.look, word = false))
                    else drawn(s.copy(word = n == 3))
                }
            // The colours, for a button or a panel's edge.
            if (button || key != Panels.TOOLS && (s.look == 3 || s.look == 0 && !inBox))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    val at =
                        if (s.colour >= 0) s.colour else if (Panels.reading(key) != null) -1 else if (button) 0 else 1
                    COLOURS.forEachIndexed { i, c ->
                        Box(
                            Modifier.size(40.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.RadioButton, onClickLabel = COLOUR_NAMES[i]) {
                                    set { it.copy(colour = i) }
                                }
                                .then(if (i == at) Modifier.border(2.dp, K.Ink, CircleShape) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(26.dp).clip(CircleShape).background(c))
                        }
                    }
                }
            if (id in layout.panelStyles)
                KueSettings.Do("As it came", K.look, PhoneIcons.UNDO) {
                    Store.update { it.copy(panelStyles = it.panelStyles - id) }
                }
        }
    }

    /**
     * [key] as it would look in style [s]: something small in the size of the picture, anything else at the size it
     * [has] now, drawn down to fit.
     */
    @Composable
    private fun Mini(key: String, id: Int, s: PanelStyle, inBox: Boolean, has: Room, way: Int = way(key)) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (key in Panels.BUTTONS) {
                val wide = maxWidth.value.toInt()
                KueCard.Standalone(key, wide, Modifier, id = id, inBox = inBox, still = true, style = s)
                return@BoxWithConstraints
            }
            val by = minOf(maxWidth.value / has.w, maxHeight.value / has.h, 1f)
            Box(
                Modifier.requiredSize(has.w.dp, has.h.dp).graphicsLayer {
                    scaleX = by
                    scaleY = by
                }
            ) {
                KueCard.Standalone(
                    key,
                    has.w.toInt(),
                    Modifier,
                    id = id,
                    inBox = inBox,
                    still = true,
                    style = s,
                    way = way,
                )
            }
        }
    }

    /**
     * Choices side by side, each a [picture] of itself, [tall] dp high, over its name; the chosen one ringed. [on]:
     * which are chosen, where more than one can be.
     */
    @Composable
    fun Pictures(
        names: List<String>,
        chosen: Int,
        onPick: (Int) -> Unit,
        on: (Int) -> Boolean = { it == chosen },
        tall: Int = 60,
        picture: @Composable (Int) -> Unit,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            names.forEachIndexed { i, n ->
                Box(Modifier.weight(1f)) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.fillMaxWidth()
                                .height(tall.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(K.Page.copy(alpha = 0.5f))
                                .then(
                                    if (on(i)) Modifier.border(2.dp, K.Accent, RoundedCornerShape(12.dp)) else Modifier
                                )
                                .padding(5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            picture(i)
                        }
                        Spacer(Modifier.height(2.dp))
                        Label(n, 12f, if (on(i)) K.Accent else K.Soft, line = 1.3f)
                    }
                    // Over it, so a tap picks it and doesn't press what is in the picture.
                    Box(
                        Modifier.matchParentSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.RadioButton,
                                onClickLabel = n,
                            ) {
                                onPick(i)
                            }
                            .semantics {
                                contentDescription = n
                                selected = on(i)
                            }
                    )
                }
            }
        }
    }

    /** A few choices side by side, all in view: the yellow pill slides to the chosen one (1). None chosen: -1. */
    @Composable
    fun Chips(names: List<String>, chosen: Int, onPick: (Int) -> Unit) {
        val last = remember { intArrayOf(0) }
        if (chosen >= 0) last[0] = chosen
        val at by
            animateFloatAsState(last[0].toFloat(), tween(KueMotion.SWITCH, easing = KueMotion.settle), label = "chips")
        val pill = K.Accent
        Row(
            Modifier.fillMaxWidth().height(40.dp).drawBehind {
                val each = size.width / names.size
                if (chosen >= 0)
                    drawRoundRect(pill, Offset(each * at, 0f), Size(each, size.height), CornerRadius(size.height / 2))
            }
        ) {
            names.forEachIndexed { i, n ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50)).clickable(
                        role = Role.RadioButton,
                        onClickLabel = n,
                    ) {
                        onPick(i)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Label(n, 13f, if (i == chosen) K.Dark else K.Ink, bold = i == chosen)
                }
            }
        }
    }
}
