package art.kquinn.kuesounds

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Movement from Kevin's Profile Motion Samples (Point Poacher, 17 October 2026), brought to KueSounds (Kevin, 2 December
 * 2026: "All 4"). The numbers are the samples' own: 1 the sliding pill, 2 the travelling underline, 3 boxes swapping
 * over, 4 bars growing, 5 the colour-and-glow swap, 6 numbers counting up, 7 numbers rolling to a new value, 11 a ring
 * filling, 13 rows arriving in turn, 14 rows gliding when the order changes. Everything stands still when the phone is
 * set to Remove animations.
 */
object Motion {
    /** The phone set to stand still (Settings › Accessibility › Remove animations, which sets the animation scale to 0). */
    @Composable
    fun still(): Boolean {
        val ctx = LocalContext.current
        return remember {
            runCatching {
                android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            }.getOrDefault(false)
        }
    }

    /** Fast start, gentle finish (the samples' count-up). */
    val easeOutCubic = Easing { t -> 1f - (1f - t) * (1f - t) * (1f - t) }

    /** The samples' glide, for rows finding their new place. */
    val glide = CubicBezierEasing(0.2f, 0.8f, 0.3f, 1f)

    /** The samples' bar growth: quick at first, easing to a stop. */
    private val barEase = CubicBezierEasing(0f, 0f, 0.58f, 1f)

    /**
     * 6 and 7: a whole number that counts up from 0 the first time it is shown (0.6s) and after that rolls from its old
     * value to its new one (0.35s), so you see which way it moved.
     */
    @Composable
    fun counted(target: Int): Int {
        val still = still()
        val a = remember { Animatable(if (still) target.toFloat() else 0f) }
        var first by remember { mutableStateOf(true) }
        LaunchedEffect(target, still) {
            if (still) a.snapTo(target.toFloat())
            else a.animateTo(target.toFloat(), tween(if (first) 600 else 350, easing = easeOutCubic))
            first = false
        }
        return a.value.roundToInt()
    }

    // A number in a line of words: digits, with commas between thousands. Times ("11:19") are left alone.
    private val NUM = Regex("(?<![\\d:.])\\d[\\d,]*(?![\\d:])")
    private fun skeleton(t: String) = NUM.replace(t, "#")
    private fun numbers(t: String) = NUM.findAll(t).map { it.value.replace(",", "").toLongOrNull() ?: 0L }.toList()

    /** [b] with each of its numbers part of the way (k, 0 to 1) from the same number in [a]. */
    internal fun blend(a: String, b: String, k: Float): String {
        if (k >= 1f || a == b || skeleton(a) != skeleton(b)) return b
        val x = numbers(a)
        val y = numbers(b)
        if (x.size != y.size) return b
        var i = 0
        return NUM.replace(b) { m ->
            val v = (x[i] + (y[i] - x[i]) * k.toDouble()).roundToLong()
            i++
            if (m.value.contains(',') || v >= 10_000) String.format(java.util.Locale.UK, "%,d", v) else v.toString()
        }
    }

    /**
     * 7 for a line of words: when the line changes only in its numbers ("36 of 329" to "40 of 329"), each number rolls
     * from what it said to what it says now (0.35s). Any other change shows at once.
     */
    @Composable
    fun rolling(text: String): String {
        val still = still()
        var from by remember { mutableStateOf(text) }
        var to by remember { mutableStateOf(text) }
        val p = remember { Animatable(1f) }
        LaunchedEffect(text) {
            if (text == to) return@LaunchedEffect
            val shown = blend(from, to, p.value)
            if (still || skeleton(shown) != skeleton(text)) {
                from = text; to = text; p.snapTo(1f)
                return@LaunchedEffect
            }
            from = shown; to = text; p.snapTo(0f)
            p.animateTo(1f, tween(350, easing = easeOutCubic))
        }
        return if (text != to) text else blend(from, to, p.value)
    }

    /** 4: a bar's share (0 to 1) that grows from nothing the first time (0.7s) and slides to a new share after (0.35s). */
    @Composable
    fun grown(fraction: Float): Float {
        val still = still()
        val a = remember { Animatable(if (still) fraction else 0f) }
        var first by remember { mutableStateOf(true) }
        LaunchedEffect(fraction, still) {
            if (still) a.snapTo(fraction)
            else a.animateTo(fraction, tween(if (first) 700 else 350, easing = barEase))
            first = false
        }
        return a.value.coerceIn(0f, 1f)
    }

    /**
     * 13: a row that fades in and lifts 8 dp into place just after the one above (0.25s each, 0.035s apart). Only rows
     * that come in within the first moment after [since] move; rows scrolled to later simply appear.
     */
    fun Modifier.arriving(index: Int, since: Long): Modifier = composed {
        val still = still()
        val moving = !still && index < 16 && System.currentTimeMillis() - since < 1_000
        val a = remember { Animatable(if (moving) 0f else 1f) }
        LaunchedEffect(Unit) {
            if (moving) {
                delay(35L * index)
                a.animateTo(1f, tween(250, easing = easeOutCubic))
            }
        }
        val lift = with(LocalDensity.current) { 8.dp.toPx() }
        graphicsLayer { alpha = a.value; translationY = (1f - a.value) * lift }
    }

    /**
     * 3: the boxes swap over: the old ones fade and lift 6 dp (0.18s), then the new ones fade in and drop into place
     * (0.18s), one after the other. [key] is what is being shown; [content] is given the key to show at the moment.
     */
    @Composable
    fun <T> swapping(key: T): Pair<T, Modifier> {
        val still = still()
        var shown by remember { mutableStateOf(key) }
        val a = remember { Animatable(1f) }
        val dy = remember { Animatable(0f) }
        LaunchedEffect(key) {
            if (key == shown) return@LaunchedEffect
            if (still) { shown = key; return@LaunchedEffect }
            launch { dy.animateTo(-6f, tween(180)) }
            a.animateTo(0f, tween(180))
            shown = key
            dy.snapTo(6f)
            launch { dy.animateTo(0f, tween(180, easing = easeOutCubic)) }
            a.animateTo(1f, tween(180, easing = easeOutCubic))
        }
        val px = with(LocalDensity.current) { 1.dp.toPx() }
        return shown to Modifier.graphicsLayer { alpha = a.value; translationY = dy.value * px }
    }

    /**
     * 1: choices side by side, the lit pill sliding behind the one picked (a spring, stiffness 400, damping 30, as the
     * samples' switch; settles in about a quarter of a second). Same size and colours as KueSettings' choice chips.
     */
    @Composable
    fun SlidingChips(options: List<String>, picked: String, look: KueSettings.Look, onPick: (String) -> Unit) {
        val still = still()
        val idx = options.indexOf(picked).coerceAtLeast(0)
        BoxWithConstraints(Modifier.fillMaxWidth().height(34.dp)) {
            val gap = 8.dp
            val w = (maxWidth - gap * (options.size - 1)) / options.size
            val x by animateDpAsState((w + gap) * idx, if (still) snap() else spring(dampingRatio = 0.75f, stiffness = 400f), label = "pill")
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                options.forEach { _ -> Box(Modifier.width(w).height(34.dp).border(1.dp, look.raised, RoundedCornerShape(17.dp))) }
            }
            Box(Modifier.offset(x = x).width(w).height(34.dp).clip(RoundedCornerShape(17.dp)).background(look.cue))
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                options.forEachIndexed { i, o ->
                    val ink by animateColorAsState(if (i == idx) look.page else look.soft(), if (still) snap() else tween(150), label = "chipInk")
                    Box(
                        Modifier.width(w).height(34.dp).clip(RoundedCornerShape(17.dp)).clickable(role = Role.Tab, onClickLabel = o) { onPick(o) },
                        contentAlignment = Alignment.Center,
                    ) { Ui.Words(o, 14, ink, bold = i == idx) }
                }
            }
        }
    }

    /**
     * 2: names in a row that scrolls sideways, with a line under the picked one that travels to the next one tapped (a
     * spring, stiffness 400, damping 32, a touch firmer than the pill).
     */
    @Composable
    fun UnderlineTabs(options: List<String>, picked: Int, onPick: (Int) -> Unit) {
        val still = still()
        val spots = remember(options) { mutableStateMapOf<Int, Pair<Float, Float>>() }
        val x = remember { Animatable(0f) }
        val w = remember { Animatable(0f) }
        var placed by remember { mutableStateOf(false) }
        val spot = spots[picked]
        LaunchedEffect(picked, spot) {
            val s = spot ?: return@LaunchedEffect
            val toX = s.first + s.second * 0.15f
            val toW = s.second * 0.7f
            if (!placed || still) { x.snapTo(toX); w.snapTo(toW); placed = true; return@LaunchedEffect }
            launch { w.animateTo(toW, spring(dampingRatio = 0.8f, stiffness = 400f)) }
            x.animateTo(toX, spring(dampingRatio = 0.8f, stiffness = 400f))
        }
        val density = LocalDensity.current
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Row {
                options.forEachIndexed { i, o ->
                    Box(
                        Modifier.onGloballyPositioned { spots[i] = it.positionInParent().x to it.size.width.toFloat() }
                            .clip(RoundedCornerShape(8.dp)).clickable(role = Role.Tab, onClickLabel = o) { onPick(i) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) { Ui.Words(o, 15, if (i == picked) K.Ink else K.Soft, bold = i == picked) }
                }
            }
            if (placed) Box(
                Modifier.align(Alignment.BottomStart).offset { IntOffset(x.value.roundToInt(), 0) }
                    .width(with(density) { w.value.toDp() }).height(3.dp).clip(RoundedCornerShape(2.dp)).background(K.Accent),
            )
        }
    }
}
