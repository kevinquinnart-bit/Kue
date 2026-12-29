// v2026.12.29
package art.kquinn.kuesounds

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Movement from the Profile Motion Samples, brought to KueSounds. The numbers are the samples' own: 1 the sliding pill,
 * 2 the travelling underline, 3 boxes swapping over, 4 bars growing, 5 the colour-and-glow swap, 6 numbers counting up,
 * 7 numbers rolling to a new value, 11 a ring filling, 13 rows arriving in turn, 14 rows gliding when the order
 * changes. Everything stands still when the phone is set to Remove animations.
 */
object Motion {
    /** A cover turning over to its other side. */
    const val FLIP = 500

    /** The mood buttons' slow glow, and the rings that run out from them. */
    const val BREATHE = 2400
    const val RIPPLE = 7_000

    /**
     * The phone set to stand still (Settings › Accessibility › Remove animations, which sets the animation scale to 0).
     */
    @Composable
    fun still(): Boolean {
        val ctx = LocalContext.current
        return remember {
            runCatching {
                    android.provider.Settings.Global.getFloat(
                        ctx.contentResolver,
                        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f,
                    ) == 0f
                }
                .getOrDefault(false)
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
            if (m.value.contains(',') || v >= 10_000) String.format(Locale.UK, "%,d", v) else v.toString()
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
                from = text
                to = text
                p.snapTo(1f)
                return@LaunchedEffect
            }
            from = shown
            to = text
            p.snapTo(0f)
            p.animateTo(1f, tween(350, easing = easeOutCubic))
        }
        return if (text != to) text else blend(from, to, p.value)
    }

    /**
     * 4: a bar's share (0 to 1) that grows from nothing the first time (0.7s) and slides to a new share after (0.35s).
     */
    @Composable
    fun grown(fraction: Float): Float {
        val still = still()
        val a = remember { Animatable(if (still) fraction else 0f) }
        var first by remember { mutableStateOf(true) }
        LaunchedEffect(fraction, still) {
            if (still) a.snapTo(fraction) else a.animateTo(fraction, tween(if (first) 700 else 350, easing = barEase))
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
        graphicsLayer {
            alpha = a.value
            translationY = (1f - a.value) * lift
        }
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
            if (still) {
                shown = key
                return@LaunchedEffect
            }
            launch { dy.animateTo(-6f, tween(KueMotion.SWAP)) }
            a.animateTo(0f, tween(KueMotion.SWAP))
            shown = key
            dy.snapTo(6f)
            launch { dy.animateTo(0f, tween(KueMotion.SWAP, easing = easeOutCubic)) }
            a.animateTo(1f, tween(KueMotion.SWAP, easing = easeOutCubic))
        }
        val px = with(LocalDensity.current) { 1.dp.toPx() }
        return shown to
            Modifier.graphicsLayer {
                alpha = a.value
                translationY = dy.value * px
            }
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
            val x by
                animateDpAsState(
                    (w + gap) * idx,
                    if (still) snap() else spring(dampingRatio = 0.75f, stiffness = 400f),
                    label = "pill",
                )
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                options.forEach { _ ->
                    Box(Modifier.width(w).height(34.dp).border(1.dp, look.raised, RoundedCornerShape(50)))
                }
            }
            Box(Modifier.offset(x = x).width(w).height(34.dp).clip(RoundedCornerShape(50)).background(look.cue))
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                options.forEachIndexed { i, o ->
                    val ink by
                        animateColorAsState(
                            if (i == idx) look.page else look.soft(),
                            if (still) snap() else tween(KueMotion.SWAP),
                            label = "chipInk",
                        )
                    Box(
                        Modifier.width(w).height(34.dp).clip(RoundedCornerShape(50)).clickable(
                            role = Role.Tab,
                            onClickLabel = o,
                        ) {
                            onPick(o)
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Ui.Words(o, 15, ink, bold = i == idx)
                    }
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
            if (!placed || still) {
                x.snapTo(toX)
                w.snapTo(toW)
                placed = true
                return@LaunchedEffect
            }
            launch { w.animateTo(toW, spring(dampingRatio = 0.8f, stiffness = 400f)) }
            x.animateTo(toX, spring(dampingRatio = 0.8f, stiffness = 400f))
        }
        val density = LocalDensity.current
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Row {
                options.forEachIndexed { i, o ->
                    Box(
                        Modifier.onGloballyPositioned { spots[i] = it.positionInParent().x to it.size.width.toFloat() }
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Tab, onClickLabel = o) { onPick(i) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Ui.Words(o, 15, if (i == picked) K.Ink else K.Soft, bold = i == picked)
                    }
                }
            }
            if (placed)
                Box(
                    Modifier.align(Alignment.BottomStart)
                        .offset { IntOffset(x.value.roundToInt(), 0) }
                        .width(with(density) { w.value.toDp() })
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(K.Accent)
                )
        }
    }

    // From the motion library

    /**
     * Library no. 63, "Thinking, then the answer": three dots that bounce in turn while KueSounds works something out
     * (each 1s, 0.15s apart, up 6 dp). Still dots when the phone stands still.
     */
    @Composable
    fun ThinkingDots(colour: Color = K.Accent, dot: Dp = 7.dp) {
        val still = still()
        val loop = rememberInfiniteTransition(label = "dots")
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(dot * 3),
        ) {
            for (i in 0 until 3) {
                val k by
                    loop.animateFloat(
                        0f,
                        1f,
                        infiniteRepeatable(
                            keyframes {
                                durationMillis = 1000
                                0f at 0
                                1f at 300
                                0f at 600
                                0f at 1000
                            },
                            RepeatMode.Restart,
                            StartOffset(150 * i),
                        ),
                        label = "dot$i",
                    )
                val lift = if (still) 0f else k
                val px = with(LocalDensity.current) { 6.dp.toPx() }
                Box(
                    Modifier.graphicsLayer {
                            translationY = -lift * px
                            alpha = 0.4f + 0.6f * (if (still) 1f else k)
                        }
                        .size(dot)
                        .clip(CircleShape)
                        .background(colour)
                )
            }
        }
    }

    /**
     * A tick that draws itself (library no. 60, "Button that confirms": 0.35s draw after a 0.2s pause, with a small
     * pop).
     */
    @Composable
    fun DrawnTick(size: Dp, colour: Color, width: Dp = 3.dp) {
        val still = still()
        val draw = remember { Animatable(if (still) 1f else 0f) }
        val pop = remember { Animatable(if (still) 1f else 0.6f) }
        LaunchedEffect(Unit) {
            if (still) return@LaunchedEffect
            launch {
                pop.animateTo(1.18f, tween(270))
                pop.animateTo(1f, tween(KueMotion.SWAP))
            }
            delay(200)
            draw.animateTo(1f, tween(350, easing = easeOutCubic))
        }
        Canvas(
            Modifier.size(size).graphicsLayer {
                scaleX = pop.value
                scaleY = pop.value
            }
        ) {
            val u = this.size.minDimension / 24f
            val whole =
                Path().apply {
                    moveTo(5f * u, 12.5f * u)
                    lineTo(10f * u, 17.5f * u)
                    lineTo(19f * u, 7.5f * u)
                }
            val m = PathMeasure().apply { setPath(whole, false) }
            val part = Path()
            m.getSegment(0f, m.length * draw.value, part, true)
            drawPath(part, colour, style = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    /**
     * Library no. 60, "Button that confirms": while it saves, the yellow button closes up round three bouncing dots;
     * when it is done, a tick draws itself in it. [done] false while saving.
     */
    @Composable
    fun SavingButton(label: String, done: Boolean) {
        val still = still()
        BoxWithConstraints(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
            val full = maxWidth
            var shrink by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { shrink = true }
            val w by
                animateDpAsState(
                    if (shrink && !still) 52.dp else full,
                    if (still) snap() else tween(260, easing = easeOutCubic),
                    label = "saveW",
                )
            // No filled button: the words close into yellow dots, then a tick.
            Box(Modifier.width(w).height(52.dp), contentAlignment = Alignment.Center) {
                when {
                    done -> DrawnTick(30.dp, K.Accent)
                    still -> Ui.Words(label, 15, K.Accent, bold = true)
                    else -> ThinkingDots(K.Accent, 6.dp)
                }
            }
        }
    }

    /**
     * Library no. 48, "Hold to confirm", for what can't be taken back: hold the button and it fills (0.9s); let go
     * early and it drains back (0.3s); full, and [onDone] runs.
     */
    @Composable
    fun HoldButton(label: String, onDone: () -> Unit) {
        val still = still()
        val fill = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        Box(
            // No box: yellow words, and a yellow line under them fills while held.
            Modifier.fillMaxWidth().height(52.dp).pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    val going = scope.launch {
                        fill.animateTo(1f, tween(900, easing = LinearEasing))
                        onDone()
                        fill.snapTo(0f)
                    }
                    waitForUpOrCancellation()
                    if (fill.value < 1f) {
                        going.cancel()
                        scope.launch { fill.animateTo(0f, tween(300)) }
                    }
                }
            },
            contentAlignment = if (KueSettings.LocalLeft.current) Alignment.CenterStart else Alignment.Center,
        ) {
            Box(
                Modifier.align(Alignment.BottomStart)
                    .height(3.dp)
                    .fillMaxWidth(fill.value.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(2.dp))
                    .background(K.Accent)
            )
            Ui.Words(label, 15, K.Accent, bold = true)
        }
    }

    /**
     * Library no. 46, "Swipe a row to act": drag the row left; past a third of the way it slides off and [onGone] runs,
     * short of that it springs back. What it will do shows underneath as it moves.
     */
    @Composable
    fun SwipeRow(enabled: Boolean, label: String, onGone: () -> Unit, content: @Composable () -> Unit) {
        val still = still()
        val x = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            if (x.value < -1f)
                Row(
                    Modifier.matchParentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(K.Accent.copy(alpha = 0.22f))
                        .padding(end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(KueSettings.Icons.CROSS, 18.dp, K.Accent, 2.2f)
                    Ui.Words(label, 15, K.Accent, bold = true)
                }
            Box(
                Modifier.offset { IntOffset(x.value.roundToInt(), 0) }
                    .pointerInput(enabled) {
                        if (!enabled) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    if (x.value < -widthPx / 3f) {
                                        if (!still) x.animateTo(-widthPx, tween(KueMotion.SWAP, easing = easeOutCubic))
                                        onGone()
                                        x.snapTo(0f)
                                    } else
                                        x.animateTo(
                                            0f,
                                            if (still) snap() else spring(dampingRatio = 0.75f, stiffness = 400f),
                                        )
                                }
                            },
                            onDragCancel = { scope.launch { x.animateTo(0f) } },
                        ) { change, dx ->
                            change.consume()
                            scope.launch { x.snapTo((x.value + dx).coerceIn(-widthPx, 0f)) }
                        }
                    }
            ) {
                content()
            }
        }
    }

    /** One way of [SwipeBothWays]: the words and icon shown underneath, their colour, and what it does. */
    class SwipeAct(val label: String, val icon: String, val colour: Color, val run: () -> Unit)

    /**
     * Swipe a row either way to act: drag it right for [right], left for [left]. Past a third of the way it slides off
     * and that one runs; short of that it springs back. What each will do shows underneath as it moves, stronger once
     * far enough.
     */
    @Composable
    fun SwipeBothWays(right: SwipeAct, left: SwipeAct, content: @Composable () -> Unit) {
        val still = still()
        // The newest of each, as the drag is set up once.
        val toRight by rememberUpdatedState(right)
        val toLeft by rememberUpdatedState(left)
        val x = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val far = abs(x.value) > widthPx / 3f
            val act = if (x.value > 0f) toRight else toLeft
            if (abs(x.value) > 1f)
                Row(
                    Modifier.matchParentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(act.colour.copy(alpha = if (far) 0.4f else 0.2f))
                        .padding(horizontal = 16.dp),
                    horizontalArrangement =
                        Arrangement.spacedBy(8.dp, if (x.value > 0f) Alignment.Start else Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(act.icon, 20.dp, act.colour, 2.2f)
                    Ui.Words(act.label, 15, act.colour, bold = true)
                }
            Box(
                Modifier.offset { IntOffset(x.value.roundToInt(), 0) }
                    // The row covers what is underneath only while it moves.
                    .then(if (x.value != 0f) Modifier.clip(RoundedCornerShape(12.dp)).background(K.Page) else Modifier)
                    .pointerInput(widthPx) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    val at = x.value
                                    if (abs(at) > widthPx / 3f) {
                                        val going = if (at > 0f) toRight else toLeft
                                        if (!still)
                                            x.animateTo(
                                                if (at > 0f) widthPx else -widthPx,
                                                tween(KueMotion.SWAP, easing = easeOutCubic),
                                            )
                                        going.run()
                                        x.snapTo(0f)
                                    } else
                                        x.animateTo(
                                            0f,
                                            if (still) snap() else spring(dampingRatio = 0.75f, stiffness = 400f),
                                        )
                                }
                            },
                            onDragCancel = { scope.launch { x.animateTo(0f) } },
                        ) { change, dx ->
                            change.consume()
                            scope.launch { x.snapTo((x.value + dx).coerceIn(-widthPx, widthPx)) }
                        }
                    }
            ) {
                content()
            }
        }
    }

    /**
     * Library no. 64, "Skeleton to content": a soft light passes across the picture's place until it has loaded, then
     * the picture covers it. Plain grey when the phone stands still.
     */
    @Composable
    fun Picture(model: Any?, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop) {
        val still = still()
        var loaded by remember(model) { mutableStateOf(false) }
        Box(modifier) {
            if (!loaded && model != null) {
                val light =
                    if (still) null
                    else
                        rememberInfiniteTransition(label = "shimmer")
                            .animateFloat(
                                -1f,
                                2f,
                                infiniteRepeatable(tween(1200, easing = LinearEasing)),
                                label = "sweep",
                            )
                Box(
                    Modifier.matchParentSize().drawBehind {
                        val w = size.width
                        val sweep = light?.value ?: 0f
                        drawRect(
                            Brush.linearGradient(
                                listOf(K.Panel, K.Raised, K.Panel),
                                start = Offset(w * sweep - w * 0.5f, 0f),
                                end = Offset(w * sweep + w * 0.5f, size.height),
                            )
                        )
                    }
                )
            }
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.matchParentSize(),
                onSuccess = { loaded = true },
                onError = { loaded = true },
            )
        }
    }

    /**
     * Library no. 63, the answer half: words sharpen out of a blur and lift 8 dp into place (0.5s), when first shown or
     * when [key] changes. [from] is how see-through they start (0 for an answer arriving, more for a karaoke line).
     */
    fun Modifier.sharpenIn(key: Any?, delayMs: Int = 0, from: Float = 0f): Modifier = composed {
        val still = still()
        val a = remember(key) { Animatable(if (still) 1f else 0f) }
        LaunchedEffect(key) {
            if (!still) {
                delay(delayMs.toLong())
                a.animateTo(1f, tween(500, easing = easeOutCubic))
            }
        }
        val lift = with(LocalDensity.current) { 8.dp.toPx() }
        blur(((1f - a.value) * 8f).dp, BlurredEdgeTreatment.Unbounded).graphicsLayer {
            alpha = from + (1f - from) * a.value
            translationY = (1f - a.value) * lift
        }
    }

    private val overshoot = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

    /**
     * Library no. 74, "Pop in with a bounce": grows from small, overshoots a touch and settles (0.55s), when [key]
     * changes.
     */
    fun Modifier.popIn(key: Any?, delayMs: Int = 0): Modifier = composed {
        val still = still()
        val a = remember(key) { Animatable(if (still) 1f else 0f) }
        LaunchedEffect(key) {
            if (!still) {
                delay(delayMs.toLong())
                a.animateTo(1f, tween(550, easing = overshoot))
            }
        }
        graphicsLayer {
            val k = 0.3f + 0.7f * a.value
            scaleX = k
            scaleY = k
            alpha = (a.value * 2.5f).coerceIn(0f, 1f)
        }
    }

    /**
     * The library's live pulse: a ring grows out from behind and fades, again and again (1.6s), while [on]. For
     * something new to look at, like an update ready.
     */
    fun Modifier.pingRing(on: Boolean, colour: Color = K.Accent, corner: Dp = 12.dp): Modifier = composed {
        if (!on || still()) return@composed Modifier
        val t by
            rememberInfiniteTransition(label = "ping")
                .animateFloat(0f, 1f, infiniteRepeatable(tween(KueMotion.RING, easing = easeOutCubic)), label = "pingT")
        drawBehind {
            val grow = 9.dp.toPx() * t
            drawRoundRect(
                colour.copy(alpha = (1f - t) * 0.7f),
                topLeft = Offset(-grow, -grow),
                size = Size(size.width + grow * 2f, size.height + grow * 2f),
                cornerRadius = CornerRadius(corner.toPx() + grow),
                style = Stroke(2.dp.toPx()),
            )
        }
    }

    /** Library no. 66, "Shake on a wrong move": side to side, settling, over about 0.4s, each time [times] goes up. */
    fun Modifier.shake(times: Int): Modifier = composed {
        val still = still()
        val x = remember { Animatable(0f) }
        LaunchedEffect(times) {
            if (times > 0 && !still) for (v in listOf(-9f, 8f, -6f, 4f, -2f, 0f)) x.animateTo(v, tween(70))
        }
        graphicsLayer { translationX = x.value.dp.toPx() }
    }

    /** The library's shine: a band of light passes over once (0.9s) each time [key] changes after it is first shown. */
    fun Modifier.shine(key: Any?): Modifier = composed {
        val still = still()
        var last by remember { mutableStateOf(key) }
        val t = remember { Animatable(1f) }
        LaunchedEffect(key) {
            if (key == last) return@LaunchedEffect
            last = key
            if (still) return@LaunchedEffect
            t.snapTo(0f)
            t.animateTo(1f, tween(900, easing = easeOutCubic))
        }
        drawWithContent {
            drawContent()
            if (t.value < 1f) {
                val w = size.width
                val x = -w * 0.6f + w * 2.2f * t.value
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.38f), Color.Transparent),
                        start = Offset(x, 0f),
                        end = Offset(x + w * 0.45f, size.height),
                    )
                )
            }
        }
    }

    /** Library no. 70, "Rows slide in from the left": in from 18 dp to the left, crisply (0.5s), when [play]. */
    fun Modifier.slideFromLeft(play: Boolean): Modifier = composed {
        val still = still()
        val a = remember { Animatable(if (play && !still) 0f else 1f) }
        LaunchedEffect(Unit) {
            if (play && !still) a.animateTo(1f, tween(500, easing = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f)))
        }
        val far = with(LocalDensity.current) { 18.dp.toPx() }
        graphicsLayer {
            alpha = a.value
            translationX = -(1f - a.value) * far
        }
    }

    /**
     * Library "Liquid fill": a round gauge that fills like a glass to [fraction] (1.6s), with a moving surface, and the
     * share in the middle.
     */
    @Composable
    fun LiquidCircle(fraction: Float, middle: String, size: Dp = 96.dp) {
        val still = still()
        val level = remember { Animatable(if (still) fraction else 0f) }
        LaunchedEffect(fraction) {
            if (still) level.snapTo(fraction)
            else level.animateTo(fraction.coerceIn(0f, 1f), tween(1600, easing = CubicBezierEasing(0.3f, 1f, 0.4f, 1f)))
        }
        val roll =
            if (still) null
            else
                rememberInfiniteTransition(label = "wave")
                    .animateFloat(
                        0f,
                        1f,
                        infiniteRepeatable(tween(2200, easing = LinearEasing)),
                        label = "waveT",
                    )
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize().clip(CircleShape)) {
                drawRect(K.Raised)
                val top = this.size.height * (1f - level.value)
                val amp = 4.dp.toPx()
                val w = this.size.width
                val wave = roll?.value ?: 0f
                val path =
                    Path().apply {
                        moveTo(0f, this@Canvas.size.height)
                        var x = 0f
                        lineTo(0f, top)
                        while (x <= w) {
                            lineTo(x, top + amp * sin(((x / w) * 2f + wave * 2f) * Math.PI.toFloat()))
                            x += 4f
                        }
                        lineTo(w, this@Canvas.size.height)
                        close()
                    }
                drawPath(path, K.KueBlue)
            }
            Box(Modifier.matchParentSize().border(3.dp, K.KueBlue, CircleShape))
            Ui.Words(middle, 17, K.Ink, bold = true)
        }
    }

    /**
     * Library "Podium rising": the top three as columns rising in turn (first in the middle, tallest), each with its
     * name and count under it. [top] is name and count, best first.
     */
    @Composable
    fun Podium(top: List<Pair<String, Int>>) {
        if (top.isEmpty()) return
        val order = listOf(1, 0, 2).filter { it < top.size }
        val heights = mapOf(0 to 96.dp, 1 to 70.dp, 2 to 52.dp)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            order.forEachIndexed { turn, place ->
                val (name, plays) = top[place]
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    // Centred over its block, on two lines as well as one.
                    Ui.Words(name, 13, bold = true, centre = true)
                    Ui.Words(String.format(Locale.UK, "%,d", counted(plays)) + " plays", 12, K.Soft)
                    Spacer(Modifier.height(6.dp))
                    val still = still()
                    val rise = remember { Animatable(if (still) 1f else 0f) }
                    LaunchedEffect(Unit) {
                        if (!still) {
                            delay(120L * turn)
                            rise.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 300f))
                        }
                    }
                    val h = heights.getValue(place)
                    Box(Modifier.fillMaxWidth().height(h), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier.fillMaxWidth()
                                .fillMaxHeight(rise.value.coerceIn(0f, 1.1f).coerceAtMost(1f))
                                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                                .background(if (place == 0) K.Accent else K.Raised),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Ui.Words(
                                (place + 1).toString(),
                                17,
                                if (place == 0) K.Page else K.Ink,
                                bold = true,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    /** Grows into place as its page opens: from a little smaller and paler, with a spring (about 0.4s). */
    fun Modifier.growIn(): Modifier = composed {
        val still = still()
        val a = remember { Animatable(if (still) 1f else 0f) }
        LaunchedEffect(Unit) { if (!still) a.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 300f)) }
        graphicsLayer {
            val k = 0.6f + 0.4f * a.value
            scaleX = k
            scaleY = k
            alpha = 0.3f + 0.7f * a.value.coerceIn(0f, 1f)
        }
    }

    /**
     * Moves [scroll] up slowly from top to bottom, waits, goes back to the top and starts again, so everything is seen
     * without touching it. A finger on it takes over; it carries on from there 4 seconds after. Nothing moves when it
     * all fits, or with the phone's animations off (it can still be pulled).
     */
    @Composable
    fun SlowScroll(scroll: ScrollState, key: Any?) {
        val still = still()
        val perSecond = with(LocalDensity.current) { SLOW_SCROLL_DP.dp.toPx() }
        LaunchedEffect(key, scroll.maxValue, still) {
            val end = scroll.maxValue
            if (still || end <= 0 || end == Int.MAX_VALUE) return@LaunchedEffect
            delay(2_000)
            while (true) {
                try {
                    val ms = ((end - scroll.value) / perSecond * 1000).toInt().coerceAtLeast(1)
                    scroll.animateScrollTo(
                        end,
                        tween(
                            ms,
                            easing = LinearEasing,
                        ),
                    )
                    delay(3_000)
                    scroll.animateScrollTo(0, tween(900))
                    delay(2_500)
                } catch (e: CancellationException) {
                    // Taken over by a finger, or the card gone: only the first goes on.
                    coroutineContext[Job]?.let { if (!it.isActive) throw e }
                    delay(4_000)
                }
            }
        }
    }

    /** How far SlowScroll goes in a second: about a line of words. */
    private const val SLOW_SCROLL_DP = 16

    /** Library "Flip card": tap to turn it over (0.5s) and see what is on the back; tap again to turn it back. */
    @Composable
    fun FlipCard(modifier: Modifier, front: @Composable () -> Unit, back: @Composable () -> Unit) {
        val still = still()
        var over by remember { mutableStateOf(false) }
        val turn by
            animateFloatAsState(
                if (over) 180f else 0f,
                if (still) snap() else tween(FLIP, easing = easeOutCubic),
                label = "flip",
            )
        Box(
            modifier
                .graphicsLayer {
                    rotationY = turn
                    cameraDistance = 12f * density
                }
                .clickable(onClickLabel = if (over) "Turn back to the cover" else "Turn over for details") {
                    over = !over
                },
            contentAlignment = Alignment.Center,
        ) {
            if (turn <= 90f) front() else Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) { back() }
        }
    }

    /**
     * Swipe the page left or right to move to the next or the previous of [count] choices. Only a clear sideways swipe
     * counts; scrolling up and down is left alone.
     */
    fun Modifier.swipeBetween(count: Int, current: Int, onPick: (Int) -> Unit): Modifier = composed {
        val now by rememberUpdatedState(current)
        val pick by rememberUpdatedState(onPick)
        val far = with(LocalDensity.current) { 72.dp.toPx() }
        pointerInput(count) {
            var moved = 0f
            detectHorizontalDragGestures(
                onDragStart = { moved = 0f },
                onDragEnd = {
                    when {
                        moved < -far && now < count - 1 -> pick(now + 1)
                        moved > far && now > 0 -> pick(now - 1)
                    }
                },
            ) { _, dx ->
                moved += dx
            }
        }
    }
}
