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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.text.font.FontWeight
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

/**
 * The bar of Search, Camera and Settings ([id]) as three buttons where it was, each its own to size, move and dress.
 */
fun Layout.splitTools(id: Int, g: GridSize?): Layout {
    val bar = widgets.firstOrNull { it.widgetId == id && panelWidgets[id] == Panels.TOOLS } ?: return this
    var l = removePanelWidget(id)
    for ((i, k) in listOf(Panels.SEARCH, Panels.CAMERA, Panels.SETTINGS).withIndex()) {
        l = l.addPanelWidget(k, bar.page)
        val made = l.panelWidgets.keys.min()
        l =
            l.copy(
                widgets =
                    l.widgets.map { w ->
                        if (w.widgetId != made) w
                        else if (g == null || bar.row < 0) w
                        else
                            w.copy(
                                row = bar.row,
                                col = (i * g.cols / 3).coerceAtMost(g.cols - 1),
                                widthPct = Panels.buttonPct(g.cols),
                                heightDp = Panels.startHeight(k),
                            )
                    }
            )
    }
    return l
}

object Styles {
    val COLOURS =
        listOf(0xFFFFD23F, 0xFF5CCEFF, 0xFFFFFFFF, 0xFF7CE38B, 0xFFFF7B72, 0xFFB79CFF, 0xFFFFA24C).map { Color(it) }
    private val COLOUR_NAMES = listOf("Yellow", "Blue", "White", "Green", "Red", "Purple", "Orange")

    fun colourName(n: Int): String = COLOUR_NAMES[n]

    /** The panel being restyled, or null: its choices show in place of the words at the foot. */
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

    private fun shapeOf(s: PanelStyle, button: Boolean) =
        when {
            !button -> RoundedCornerShape(16.dp)
            s.shape == 1 -> CircleShape
            s.shape == 2 -> RoundedCornerShape(6.dp)
            else -> RoundedCornerShape(16.dp)
        }

    /** The box a panel sits in, as [s] has it. [plain]: the colour it comes with. */
    @Composable
    fun Modifier.dressed(s: PanelStyle, button: Boolean): Modifier {
        val shape = shapeOf(s, button)
        val edge = COLOURS.getOrNull(s.colour) ?: K.KueBlue
        return clip(shape)
            .then(
                when (s.look) {
                    1 -> Modifier
                    2 -> Modifier.background(if (button) COLOURS.getOrElse(s.colour) { K.Accent } else K.Raised)
                    3 -> Modifier.border(2.dp, edge, shape)
                    else ->
                        if (s.colour < 0) Modifier.box(shape)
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

    @Composable
    internal fun Label(text: String, size: Float, colour: Color, bold: Boolean = false) {
        // Sized to its button, not to the phone's own larger text, so it always fits.
        val scale = LocalDensity.current.fontScale
        Text(
            text,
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
    fun ButtonFace(icon: String, word: String, s: PanelStyle, longest: Int = 0) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val w = maxWidth.value
            val h = maxHeight.value
            val aside = w > h * 1.7f
            // [longest]: the letters in the longest word beside it, so a row of them is all one size.
            val letters = maxOf(word.length, longest)
            val beside = minOf(h * 0.5f, 44f, if (longest > 0) w * 0.22f else 44f)
            val text =
                if (aside)
                    minOf(
                        maxOf(beside * 0.62f, 13f),
                        (w - beside * 1.3f - (if (longest > 0) 8f else 16f)) / (letters * 0.6f),
                    )
                else minOf(h * 0.2f, (w - 8f) / (letters * 0.62f)).coerceAtMost(20f)
            // Too small for a word that can be read: the icon alone, filling it.
            val says = s.word && roomForWord(h, aside) && text >= 9f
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
        val own = if (s.look == 2) K.Dark else COLOURS.getOrElse(s.colour) { K.Accent }
        val colour =
            when {
                s.look == 2 -> own
                level in 0..15 && !charging -> KueSettings.Bad
                charging -> KueSettings.Good
                else -> own
            }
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
            // Beside the ring its words need as much width again.
            val word = s.word && roomForWord(h, w > h * 1.7f) && (w <= h * 1.7f || w > h * 2.6f)
            val wide = word && w > h * 1.7f
            val short = if (charging) (if (level >= 100) "Full" else "Charging") else "Battery"
            val under = minOf(h * 0.16f, (w - 8f) / 5.2f).coerceAtMost(18f)
            // The upright one is tall and narrow, so it takes more of the height.
            val upright = s.face == 3
            val size =
                if (wide) minOf(h * 0.74f, 90f)
                else if (upright) minOf(h * (if (word) 0.64f else 0.86f), w * 1.2f)
                else if (word) minOf(w * 0.72f, h * 0.62f) else minOf(w, h) * 0.86f
            // A picture of a battery has its number under or beside it.
            val told = s.face == 1 || upright
            val face: @Composable () -> Unit = {
                when (s.face) {
                    0 -> Ring(level, number.removeSuffix("%"), colour, words(s), size.dp, charging)
                    1 -> Cell(level, charging, colour, words(s), size.dp)
                    3 -> Bars(level, charging, colour, words(s), size.dp)
                    // The number on its own breathes.
                    else -> {
                        val run = flow(charging, level)
                        Box(
                            Modifier.graphicsLayer {
                                if (run != null) alpha = 0.7f + 0.3f * cos(run.value * 2 * Math.PI.toFloat())
                            }
                        ) {
                            Label(
                                number,
                                minOf(size * 0.62f, (w - 8f) / 2.7f),
                                if (charging || level in 0..15) colour else words(s),
                                bold = true,
                            )
                        }
                    }
                }
            }
            if (wide)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    face()
                    Spacer(Modifier.width((h * 0.2f).dp))
                    Column {
                        if (told) Label(number, minOf(h * 0.3f, 30f), words(s), bold = true)
                        Label(
                            says,
                            minOf(
                                if (told) h * 0.2f else h * 0.26f,
                                20f,
                                (w - size * (if (upright) UPRIGHT else 1f) - h * 0.2f - 16f) / (says.length * 0.6f),
                            ),
                            if (s.look == 2) K.Dark else K.Soft,
                        )
                    }
                }
            else
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    face()
                    if (word) {
                        Spacer(Modifier.height((h * 0.04f).dp))
                        Label(if (told) number else short, under, words(s))
                    }
                }
        }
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

    /** The level as a ring round its number. */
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
            Label(number, size.value * if (number.length > 2) 0.3f else 0.38f, ink, bold = true)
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

    /** The ways the battery is drawn, as they are offered. */
    private val FACES = listOf("Ring" to 0, "Battery" to 1, "Bars" to 3, "Number" to 2)

    /** The choices for panel [id], each seen on it at once. */
    @Composable
    fun Choices(id: Int) {
        val key = Store.layout.panelWidgets[id]
        if (key == null) {
            open = null
            return
        }
        val s = Store.layout.styleFor(id)
        val button = key in Panels.BUTTONS
        fun set(change: (PanelStyle) -> PanelStyle) = Store.update { it.withStyle(id, change).levelDock(id) }
        Column(
            Modifier.fillMaxWidth()
                .surface(K.look, RoundedCornerShape(24.dp), K.Sheet)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Functions.behind(key)?.let { b ->
                KueSettings.Go(b.name, b.now, K.look) {
                    open = null
                    Nav.resizing = null
                    Nav.sheet = b.sheet
                }
            }
            val looks =
                if (button) listOf("Panel" to 0, "Clear" to 1, "Filled" to 2, "Outline" to 3)
                else listOf("Panel" to 0, "Clear" to 1, "Solid" to 2, "Outline" to 3)
            Chips(looks.map { it.first }, looks.indexOfFirst { it.second == s.look }) { n ->
                set { it.copy(look = looks[n].second) }
            }
            if (button) Chips(listOf("Rounded", "Round", "Square"), s.shape) { n -> set { it.copy(shape = n) } }
            if (key == Panels.BATTERY)
                Chips(FACES.map { it.first }, FACES.indexOfFirst { it.second == s.face }) { n ->
                    set { it.copy(face = FACES[n].second) }
                }
            // The colours, for a button or a panel's edge.
            if (button || s.look == 0 || s.look == 3)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    val at = if (s.colour >= 0) s.colour else if (button) 0 else 1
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
            Row(Modifier.fillMaxWidth().offset(x = (-10).dp), verticalAlignment = Alignment.CenterVertically) {
                if (button) Home.SizeWord(if (s.word) "Hide word" else "Show word") { set { it.copy(word = !it.word) } }
                Home.SizeWord("Reset") { Store.update { it.copy(panelStyles = it.panelStyles - id) } }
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
