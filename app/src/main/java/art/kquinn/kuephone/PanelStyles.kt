// v2027.1.1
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
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import art.kquinn.kuephone.KueSettings.surface
import kotlin.math.abs
import kotlin.math.cos

object Styles {
    /** What is being restyled, or put in a grid ([Grids]), or null: its choices show in place of the foot bar. */
    var open by mutableStateOf<Int?>(null)

    /** Numbers for what has a look of its own without being a thing on a page: the dock, the pages, the search row. */
    const val DOCK = -2
    const val PAGE = -3
    const val SEARCH = -4

    /** Whether [id] is one of those. */
    fun fixed(id: Int?): Boolean = id == DOCK || id == PAGE || id == SEARCH

    /** The choices for how [id] looks, up over the page. */
    fun dress(id: Int) {
        Nav.sheet = null
        Nav.settings = false
        Nav.resizing = id
        open = id
    }

    /** The dock's look with nothing left as it comes: that goes by the look chosen for it before it had these. */
    fun dockStyle(): PanelStyle {
        val s = Store.layout.styleFor(DOCK)
        val own = if (Phone.dockStyle == 1) Paint.NONE else if (Phone.dockStyle == 2) Paint.WALL else Paint.BOX
        val fill = if (s.fill == Paint.OWN) own else s.fill
        return s.copy(
            fill = fill,
            solid = if (s.fill == Paint.OWN && fill == Paint.WALL) s.solid * 3 / 4 else s.solid,
            edge = if (s.edge != Paint.OWN) s.edge else if (fill == Paint.NONE) Paint.NONE else Paint.BOX,
        )
    }

    /** How far the dock's corners bend, in dp. */
    fun dockBend(s: PanelStyle): Float =
        when (s.shape) {
            2 -> 8f
            3 -> 36f
            4 -> 0f
            else -> 24f
        }

    /** The Voice button while it listens: lit and unlit, about once a second; just lit with motion turned down. */
    @Composable
    internal fun Modifier.blinking(s: PanelStyle): Modifier {
        val shape = shapeOf(s)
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

    /** The corners [s] has. [inBox] with others they bend less than the box's, so they fit it. */
    internal fun shapeOf(s: PanelStyle, inBox: Boolean = false): Shape =
        when (s.shape) {
            1 -> CircleShape
            2 -> RoundedCornerShape(6.dp)
            3 -> RoundedCornerShape(24.dp)
            4 -> RectangleShape
            else -> RoundedCornerShape(if (inBox) 12.dp else 16.dp)
        }

    /** The box something sits in, as [s] has it, by what it is ([wear]) and whether it is [inBox] with others. */
    @Composable
    fun Modifier.dressed(
        s: PanelStyle,
        wear: Wear,
        inBox: Boolean = false,
        shape: Shape = shapeOf(s, inBox),
    ): Modifier {
        val w = s.settled(wear, inBox)
        return clip(shape).then(filled(w, LocalInks.current?.shade)).then(edged(w, shape))
    }

    /** The colour of its fill, as strong as it is to be. */
    internal fun shade(w: PanelStyle): Color {
        if (w.fill == Paint.NONE) return Color.Transparent
        val c = if (w.fill == Paint.BOX) boxFill() else Paint.of(w.fill) ?: K.Raised
        return c.copy(alpha = c.alpha * w.solid / 100f)
    }

    /** Its fill. A lighter one in a box that has a colour is a shade of that, [among]. */
    private fun filled(w: PanelStyle, among: Color?): Modifier =
        when {
            w.fill == Paint.NONE -> Modifier
            w.fill == Paint.BOX ->
                Modifier.background(shade(w)).background(KueSettings.glow(K.look), alpha = w.solid / 100f)
            w.fill == Paint.LIGHTER && among != null -> Modifier.background(among)
            else -> Modifier.background(shade(w))
        }

    /** Its border: the fine line every box has, or one in a colour. The finest of those fades towards its foot. */
    internal fun edged(w: PanelStyle, shape: Shape): Modifier {
        if (w.edge == Paint.NONE) return Modifier
        val colour = if (w.edge == Paint.BOX) null else Paint.of(w.edge)
        if (colour == null) return Modifier.border(maxOf(w.wide, 1).dp, KueSettings.hairline(K.look), shape)
        val fine = Brush.verticalGradient(listOf(colour.copy(alpha = 0.75f), colour.copy(alpha = 0.25f)))
        return if (w.wide == 1) Modifier.border(1.dp, fine, shape)
        else Modifier.border((if (w.wide == 0) 2 else w.wide).dp, colour, shape)
    }

    /**
     * What is in that box in the colours it calls for: what can be read on its fill, or else those of the box it is in,
     * and any it has been given itself.
     */
    @Composable
    fun Inked(s: PanelStyle, wear: Wear, inBox: Boolean = false, content: @Composable () -> Unit) {
        val w = s.settled(wear, inBox)
        val on =
            when {
                Paint.bright(w.fill) && w.solid >= 50 ->
                    Paint.of(w.fill)?.let { if (wear == Wear.SMALL) Inks.plain(it) else Inks.on(it) }
                w.fill == Paint.BOX -> null
                else -> LocalInks.current
            }
        // One that is the fill's own colour couldn't be seen.
        fun seen(ink: Long) = if (ink == w.fill && w.solid >= 50) null else Paint.of(ink)
        val words = seen(s.text)
        val signs = seen(s.ink)
        val inks =
            if (words == null && signs == null) on
            else
                (on ?: Inks.own()).let {
                    it.copy(
                        words = words ?: it.words,
                        soft = words?.copy(alpha = 0.78f) ?: it.soft,
                        sign = signs ?: it.sign,
                        cue = signs ?: it.cue,
                        one = signs != null || it.one,
                    )
                }
        CompositionLocalProvider(LocalInks provides inks, content = content)
    }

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
    @Composable internal fun wide(text: String): Float = across(text, bold = false)

    /**
     * [text] on one line in a place [room] dp wide: at [size], smaller where that is too much, and ending in "…" where
     * it still is.
     */
    @Composable
    internal fun Fitted(text: String, size: Float, room: Float, colour: Color) {
        // A hair under the room: letters are set to whole dots, which can come out a little wider than measured.
        val fit = minOf(size, room * 0.97f / wide(text).coerceAtLeast(0.1f)).coerceAtLeast(9f)
        Text(
            text,
            Modifier.widthIn(max = room.dp),
            color = colour,
            fontSize = TextUnit(fit / LocalDensity.current.fontScale, TextUnitType.Sp),
            fontFamily = K.Poppins,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }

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

    /** What a sign with a colour of its own is drawn in: that, unless its box has them all in one. */
    @Composable fun signOr(own: Color): Color = LocalInks.current?.takeIf { it.one }?.sign ?: own

    /**
     * A sign with a number and a word: beside it where there is more width than height, else under it, unless one of
     * those was asked for. All of it grows with its place, a size at a time, and nothing is cut; the word goes first
     * where there isn't room for both.
     */
    @Composable
    fun SignFace(value: String, unit: String, s: PanelStyle, ink: Color, sign: @Composable (Dp) -> Unit) {
        val soft = Pen.soft
        val number = across(value, bold = true)
        val word = across(unit, bold = false)
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val w = maxWidth.value
            val h = maxHeight.value
            // Three lines need the height for them: in a low place its word is under the number, and those beside the
            // sign.
            val beside = if (s.asked && (s.put == 1 || h >= 48f)) s.put == 1 else w > h * 1.25f
            // Air over and under it, more of it the taller the place is.
            val tall = h - ((h - 36f) * (if (beside) 0.4f else 0.25f)).coerceAtLeast(0f)
            val by = s.size / 100f
            val pic = if (beside) minOf(minOf(tall * 0.72f, w * 0.3f, 48f) * by, tall, w * 0.6f) else 0f
            val free = if (beside) w - pic - 6f else w * 0.82f
            fun line(n: Float, says: Boolean) = n * 1.15f + if (says) under(n) * 1.25f else 0f
            // A number by itself is no bigger than most of the height, as with its word it wouldn't be.
            fun fits(n: Float, says: Boolean) =
                n * number <= free &&
                    line(n, says) + (if (beside) 0f else n * 1.1f + 2f) <= (if (says || !beside) tall else tall * 0.7f)
            val both =
                if (!s.word || unit.isEmpty()) null
                else if (s.asked) NUMBERS.firstOrNull { fits(it, true) } ?: 12f
                else NUMBERS.firstOrNull { fits(it, true) && it >= 13f }
            // One whose word is too wide has the number the same size as those with theirs.
            val most = both ?: NUMBERS.firstOrNull { fits(it, false) } ?: 12f
            val size = if (s.letters < 100) letters(most * s.letters / 100f).coerceAtLeast(12f) else most
            val says = both != null && (s.asked || under(both) * word <= free)
            val words: @Composable () -> Unit = {
                Label(value, size, ink, bold = true, line = 1.15f)
                if (says && s.asked) Fitted(unit, under(size), free, soft)
                else if (says) Label(unit, under(size), soft, line = 1.25f)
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
                val room = tall - line(size, says) - 2f
                val over = minOf(minOf(room, w * 0.5f, 72f) * by, room).coerceAtLeast(12f)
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

    /**
     * One button: its icon, and its word under it, or beside it when it is wide, or where it was asked for. Everything
     * grows with the button.
     */
    @Composable
    fun ButtonFace(icon: String, word: String, s: PanelStyle, line: List<String> = emptyList()) {
        // [line]: the words of the ones it stands in line with, so they are all one size.
        val long = (line + word).distinct().map { across(it, bold = false) }.max()
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val w = maxWidth.value
            val h = maxHeight.value
            val aside = if (s.asked) s.put == 1 else w > h * 1.7f
            val by = s.size / 100f
            val said = s.letters / 100f
            val usual = minOf(h * 0.5f, 44f, if (line.isNotEmpty()) w * 0.22f else 44f)
            val beside = minOf(usual * by, h)
            val room = if (aside) w - beside * 1.3f - 6f else w - 4f
            // A bigger icon of its own doesn't make its word smaller than the others in the line, while it fits.
            val shared = if (aside) w - minOf(usual, beside) * 1.3f - 6f else room
            val most = if (aside) maxOf(usual * 0.62f, 13f) else minOf(h * 0.2f, 20f)
            val text =
                if (s.asked) minOf(maxOf(most, 11f) * said, room / long).coerceAtLeast(9f)
                else letters(minOf(most * said, shared / long, room / across(word, bold = false)))
            // Too small for a word that can be read: the icon alone, filling it. In a narrow one always, so that ones
            // beside each other match whatever their names.
            val says = s.asked || s.word && roomForWord(h, aside) && text > 0f && (!aside || w >= 92f)
            val wide = says && aside
            val alone = minOf(w, h) * 0.72f * by
            val size =
                if (wide) beside
                else if (s.asked) minOf(minOf(w * 0.44f, 44f) * by, h * 0.95f - text * 1.6f).coerceAtLeast(10f)
                else if (says) minOf(minOf(w * 0.44f, h * 0.42f) * by, h * 0.95f - text * 1.4f, w)
                else minOf(alone, w, h)
            if (wide)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.Icon(icon, size.dp, Pen.sign, 2f)
                    Spacer(Modifier.width((size * 0.3f).dp))
                    if (s.asked) Fitted(word, text, room, Pen.words) else Label(word, text, Pen.words)
                }
            else
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    KueSettings.Icon(icon, size.dp, Pen.sign, 2f)
                    if (s.asked) Fitted(word, text, room, Pen.words)
                    else if (says) {
                        Spacer(Modifier.height((h * 0.05f).dp))
                        Label(word, text, Pen.words)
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
        val colour = batteryColour(level, charging)
        val ink = Pen.words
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
            val word = s.asked || s.word && roomForWord(h, false)
            val by = s.size / 100f
            val across = minOf((if (word) minOf(w * 0.8f, h * 0.66f) else minOf(w, h) * 0.86f) * by, w, h * 0.94f)
            if (s.face != 2 && (s.face != 0 || across < 40f || s.asked && s.put == 1)) {
                SignFace(number, says.lowercase(), s, ink) { size -> BatterySign(s, level, charging, size) }
                return@BoxWithConstraints
            }
            val under = letters(minOf(minOf(h * 0.16f, 17f) * s.letters / 100f, (w - 8f) / 5.2f)).coerceAtLeast(12f)
            // The number on its own breathes.
            val run = if (s.face == 2) flow(charging, level) else null
            Column(
                Modifier.graphicsLayer {
                    if (run != null) alpha = 0.7f + 0.3f * cos(run.value * 2 * Math.PI.toFloat())
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (s.face == 0) Ring(level, number.removeSuffix("%"), colour, ink, across.dp, charging)
                else
                    Label(
                        number,
                        letters(minOf(h * (if (word) 0.42f else 0.6f), (w - 8f) / 2.7f, 56f) * by.coerceAtMost(1f))
                            .coerceAtLeast(12f),
                        if (charging || level in 0..15) colour else ink,
                        bold = true,
                        line = 1.15f,
                    )
                if (word) {
                    Spacer(Modifier.height((h * 0.04f).dp))
                    Label(short, under, ink, line = 1.25f)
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
        val colour = batteryColour(level, charging)
        when (s.face) {
            0 -> Ring(level, "", colour, Pen.words, size, charging)
            1 -> Cell(level, charging, colour, Pen.words, size)
            else -> Bars(level, charging, colour, Pen.words, size)
        }
    }

    /** Red when it is low and green while it charges, except on a colour, where those might not be seen. */
    @Composable
    private fun batteryColour(level: Int, charging: Boolean): Color =
        when {
            Pen.filled -> Pen.sign
            level in 0..15 && !charging -> K.Bad
            charging -> K.Good
            else -> Pen.sign
        }

    /**
     * While it charges a light runs along the battery, over and over: how far along it is, 0 to 1, or null when it is
     * still (not charging, full, or Reduce motion).
     */
    @Composable
    internal fun flow(charging: Boolean, level: Int): State<Float>? {
        if (!charging || level >= 100 || Phone.reduceMotion) return null
        val run =
            rememberInfiniteTransition(label = "charging")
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
        // It runs for hours: thirty steps a second look the same as the screen's every one, at a half to a quarter of
        // the drawing.
        val steps = KueMotion.LAP * 30 / 1000
        return remember(run) { derivedStateOf { (run.value * steps).toInt() / steps.toFloat() } }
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

    /** What the choices for something on the page are on, over its foot or its top. */
    @Composable
    internal fun Offered(title: String, content: @Composable ColumnScope.() -> Unit) {
        // Pulled up or down it goes with the finger, and away when that is far or fast enough.
        var pulled by remember { mutableFloatStateOf(0f) }
        val far = with(LocalDensity.current) { 56.dp.toPx() }
        Column(
            Modifier.fillMaxWidth()
                .graphicsLayer {
                    translationY = pulled
                    alpha = (1f - abs(pulled) / (far * 4f)).coerceIn(0.4f, 1f)
                }
                .draggable(
                    rememberDraggableState { pulled += it },
                    Orientation.Vertical,
                    onDragStopped = { v -> if (abs(pulled) > far || abs(v) > far * 12f) close() else pulled = 0f },
                )
                .popped()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                Words(title, 15, bold = true, modifier = Modifier.weight(1f).padding(start = 6.dp))
                KueSettings.CloseButton(K.look) { close() }
            }
            content()
        }
    }

    /** The choices for something put away, and what they were for let go. */
    fun close() {
        if (Grids.on) Grids.done()
        open = null
        Nav.resizing = null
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
                    // Only a picture: what it is called is said by the one over it.
                    Column(
                        Modifier.fillMaxWidth().clearAndSetSemantics {},
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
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

    /**
     * A few choices side by side, all in view, each as wide as its word asks for with an even share of what is over:
     * the yellow pill slides to the chosen one (1). None chosen: -1.
     */
    @Composable
    fun Chips(names: List<String>, chosen: Int, onPick: (Int) -> Unit) {
        val last = remember { intArrayOf(0) }
        if (chosen >= 0) last[0] = chosen
        val at by
            animateFloatAsState(last[0].toFloat(), tween(KueMotion.SWITCH, easing = KueMotion.settle), label = "chips")
        val pill = K.Accent
        val words = names.map { across(it, bold = true) }
        BoxWithConstraints(Modifier.fillMaxWidth().height(40.dp)) {
            // One size for all of them, smaller where there are many or the place is narrow.
            val size = ((maxWidth.value - names.size * 12f) / words.sum()).coerceIn(10f, 13f)
            val share = (maxWidth.value - words.sum() * size) / names.size
            val wide = words.map { it * size + share }
            val from = wide.runningFold(0f) { all, w -> all + w }
            Row(
                Modifier.fillMaxSize().drawBehind {
                    if (chosen < 0) return@drawBehind
                    val i = at.toInt().coerceIn(0, names.size - 1)
                    val next = minOf(i + 1, names.size - 1)
                    val x = from[i] + (from[next] - from[i]) * (at - i)
                    val w = wide[i] + (wide[next] - wide[i]) * (at - i)
                    drawRoundRect(
                        pill,
                        Offset(x.dp.toPx(), 0f),
                        Size(w.dp.toPx(), this.size.height),
                        CornerRadius(this.size.height / 2),
                    )
                }
            ) {
                names.forEachIndexed { i, n ->
                    Box(
                        Modifier.width(wide[i].dp).fillMaxHeight().clip(RoundedCornerShape(50)).clickable(
                            role = Role.RadioButton,
                            onClickLabel = n,
                        ) {
                            onPick(i)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Label(n, size, if (i == chosen) K.OnAccent else K.Ink, bold = i == chosen)
                    }
                }
            }
        }
    }
}
