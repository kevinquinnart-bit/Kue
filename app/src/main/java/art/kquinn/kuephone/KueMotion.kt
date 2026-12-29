// v2026.12.29
package art.kquinn.kuephone

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * How things move in the Kue apps; this file is the same in every one of them, bar what KuePhone's home screen adds at
 * its end. The movements and their timings are the Motion & effects library's (v7), named here by its numbers. One kind
 * of action has one movement everywhere. With Android's Remove animations on, or Reduce motion in Settings, everything
 * still changes, without the movement.
 */
object KueMotion {
    /** Coming to rest: pages and sheets rising, blocks arriving (39, 45). */
    val glide = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

    /** A row gliding to its new place (24). */
    val row = CubicBezierEasing(0.3f, 1f, 0.4f, 1f)

    /** In from the side: a tab's page (160). */
    val side = CubicBezierEasing(0.2f, 0.9f, 0.2f, 1f)

    /** A little past and back: a switch, a sliding pill (1, 30). */
    val settle = CubicBezierEasing(0.34f, 1.3f, 0.5f, 1f)

    /** A spring: a message arriving, a sign lifting (28, 104). */
    val spring = CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)

    /** Leaving: starts slowly and goes. */
    val away = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    private fun lasts(ms: Int): Int = if (Phone.reduceMotion) 0 else ms

    /** A page or sheet rising (45). */
    val OPEN: Int
        get() = lasts(450)

    /** A page or sheet going back down (45). */
    val CLOSE: Int
        get() = lasts(300)

    /** A tab's page coming in (160). */
    val SLIDE: Int
        get() = lasts(350)

    /** A switch, and its colour (30). */
    val SWITCH: Int
        get() = lasts(400)

    /** A press springing back (29). */
    val PRESS: Int
        get() = lasts(350)

    /** A row gliding to its new place (24). */
    val MOVE: Int
        get() = lasts(280)

    /** Something opening out or folding up, and its arrow (25). */
    val FOLD: Int
        get() = lasts(220)

    /** One thing fading into another (3). */
    val SWAP: Int
        get() = lasts(180)

    /** The ring that grows out from the yellow Update and fades, again and again (38). */
    const val RING = 1600
    /** Half of a blink that wants to be seen: a button that is listening (84). */
    const val BLINK = 500
    /** A light going once round, or along, what is charging. */
    const val LAP = 2400
    /** A ring sweeping round to where it has got to (11). */
    val SWEEP: Int
        get() = lasts(600)

    /** A line dropping in from the top edge (157). */
    val DROP: Int
        get() = lasts(500)

    /** One picture or word melting into the next (162). */
    val BLEND: Int
        get() = lasts(400)

    /** A page on the screen: how far down it is, and its own way back, which its header hands over. */
    class Page
    internal constructor(
        internal val y: Animatable<Float, AnimationVector1D>,
        private val scope: CoroutineScope,
        internal val closeAt: Float,
        internal val window: View,
    ) {
        internal var back: (() -> Unit)? by mutableStateOf(null)
        internal var anywhere by mutableStateOf(false)

        /** How near the pull is to closing it, 0 to 1. */
        val stretch: Float
            get() = (y.value / closeAt).coerceIn(0f, 1f)

        fun drag(by: Float) {
            scope.launch { y.snapTo((y.value + by).coerceAtLeast(0f)) }
        }

        /**
         * Let go: far enough, or flicked, it closes from where it is; else, or if the page chose to stay, it goes back
         * up.
         */
        fun letGo(speed: Float) {
            val far = y.value > closeAt || (speed > FLICK && y.value > 0f)
            scope.launch {
                if (far) {
                    back?.invoke()
                    delay(STAYED)
                }
                if (!going) y.animateTo(0f, tween(CLOSE, easing = glide))
            }
        }

        internal var going = false

        /** Waits until the page has come to rest in its place. */
        suspend fun arrived() {
            snapshotFlow { y.value < 1f }.first { it }
        }
    }

    /**
     * A page's own way in and out, in place of rising and dropping: [time] in and [back] out. [look] draws the page,
     * handed how much of the way in it is, 0 to 1, and the page itself, to be given its place.
     */
    class Entrance(
        internal val time: Int,
        internal val back: Int,
        internal val easing: Easing,
        internal val look: @Composable (at: () -> Float, page: @Composable (Modifier) -> Unit) -> Unit,
    )

    private const val FLICK = 1_500f
    private const val STAYED = 120L

    /** The page this is drawn in, for its header to move and close; null in a pop-up. */
    val LocalPage = staticCompositionLocalOf<Page?> { null }

    private class Leaf<T>(page: T, val key: Int, val held: Page, val own: Entrance?) {
        var page by mutableStateOf(page)
    }

    /**
     * The app's pages, from the one that shows alone: [page]. Which way it goes comes from the pages passed through, so
     * going to one that is underneath goes back to it. [home] never closes. The rest is as [Stack].
     */
    @Composable
    fun <T : Any> Pages(
        page: T,
        home: T,
        colour: Color,
        tabs: List<T> = listOf(home),
        same: (T, T) -> Boolean = { a, b -> a == b },
        comes: (T) -> Entrance? = { null },
        content: @Composable (T) -> Unit,
    ) {
        val trail = remember { mutableListOf(home) }
        val stack =
            remember(page) {
                val at = if (page in tabs) 0 else trail.indexOfLast { same(it, page) }
                if (at >= 0) {
                    while (trail.size > at + 1) trail.removeAt(trail.lastIndex)
                    trail[at] = page
                } else trail += page
                trail.toList()
            }
        Stack(stack, colour, Modifier, tabs, same, comes = comes, content = content)
    }

    /**
     * The app's pages, one over another, the last of [stack] on top. A page opened rises over the one it came from;
     * going back, it drops away and that one is there underneath, scrolled as it was left (45). Pulled down by its
     * header, or from anywhere once it is at its top, it follows the finger. [colour] is the page's own, as each covers
     * the one under it, or [paint] when it isn't one flat colour. [tabs]: pages side by side at the bottom of the
     * stack, which come in from their own side instead. [same]: when two are one page showing something else, such as
     * another day, so it changes in place. [comes]: a page's own way in, where it has one, asked as it is opened.
     */
    @Composable
    fun <T : Any> Stack(
        stack: List<T>,
        colour: Color,
        modifier: Modifier = Modifier,
        tabs: List<T> = emptyList(),
        same: (T, T) -> Boolean = { a, b -> a == b },
        paint: Brush = SolidColor(colour),
        comes: (T) -> Entrance? = { null },
        content: @Composable (T) -> Unit,
    ) {
        val scope = rememberCoroutineScope()
        val closeAt = with(LocalDensity.current) { 110.dp.toPx() }
        val kept = rememberSaveableStateHolder()
        val count = remember { intArrayOf(0, 0) }
        val window = LocalView.current
        fun leaf(of: T, from: Float) =
            Leaf(of, count[0]++, Page(Animatable(from), scope, closeAt, window), if (from > 0f) comes(of) else null)
        val trail = remember { mutableStateListOf<Leaf<T>>().apply { stack.forEach { add(leaf(it, 0f)) } } }
        val leaving = remember { mutableStateListOf<Leaf<T>>() }
        LaunchedEffect(stack) {
            var at = 0
            while (
                at < trail.size && at < stack.size && (same(trail[at].page, stack[at]) || (at == 0 && stack[0] in tabs))
            ) {
                trail[at].page = stack[at]
                at++
            }
            val tall = if (count[1] > 0) count[1].toFloat() else 2_400f
            if (at < stack.size) {
                // Those between, if any, are put in without being seen; the one on top rises.
                val under = trail.drop(at)
                val fresh = stack.drop(at).mapIndexed { i, p -> leaf(p, if (at + i == stack.lastIndex) tall else 0f) }
                trail.addAll(fresh)
                scope.launch {
                    val own = fresh.last().own
                    fresh.last().held.y.animateTo(0f, tween(own?.time ?: OPEN, easing = own?.easing ?: glide))
                    trail.removeAll(under)
                    under.forEach { kept.removeState(it.key) }
                }
            } else if (at < trail.size) {
                val top = trail.last()
                for (between in trail.subList(at, trail.lastIndex)) kept.removeState(between.key)
                trail.removeRange(at, trail.size)
                top.held.going = true
                leaving.add(top)
                scope.launch {
                    top.held.y.animateTo(tall, tween(top.own?.back ?: CLOSE, easing = top.own?.easing ?: away))
                    leaving.remove(top)
                    kept.removeState(top.key)
                }
            }
        }
        val showing by remember {
            derivedStateOf {
                val top = trail.last()
                (if (trail.size > 1 && top.held.y.value > 0.5f) listOf(trail[trail.size - 2], top) else listOf(top)) +
                    leaving
            }
        }
        BackHandler(enabled = trail.last().held.back != null) { trail.last().held.back?.invoke() }
        Box(modifier.fillMaxSize().clipToBounds().onSizeChanged { count[1] = it.height }) {
            for (l in showing) key(l.key) {
                kept.SaveableStateProvider(l.key) {
                    val on = l === trail.last()
                    val leaf: @Composable (Modifier) -> Unit = { place ->
                        Box(
                            place
                                .fillMaxSize()
                                .then(if (on) Modifier else Modifier.clearAndSetSemantics {})
                                .background(paint)
                                // A page under or leaving never takes the touches meant for the one that shows.
                                .pointerInput(Unit) {}
                                .pulled(l.held)
                        ) {
                            CompositionLocalProvider(LocalPage provides l.held) {
                                if (tabs.size > 1 && l.page in tabs) Side(l.page, tabs, Modifier.fillMaxSize(), content)
                                else content(l.page)
                            }
                        }
                    }
                    if (l.own == null) leaf(Modifier.graphicsLayer { translationY = l.held.y.value })
                    else l.own.look({ 1f - (l.held.y.value / count[1].coerceAtLeast(1)).coerceIn(0f, 1f) }, leaf)
                }
            }
        }
    }

    /**
     * A page of its own in a window over the one it was opened from: it rises, follows the finger and drops away as the
     * app's own pages do, and only then is it gone ([onClose]). What is in it closes it with the way it is handed. Not
     * while [stay]: something in it is still being done.
     */
    @Composable
    fun Over(
        onClose: () -> Unit,
        colour: Color,
        stay: Boolean = false,
        paint: Brush = SolidColor(colour),
        content: @Composable (close: () -> Unit) -> Unit,
    ) {
        val closing = remember { mutableStateOf<() -> Unit>({}) }
        Dialog({ closing.value() }, DialogProperties(usePlatformDefaultWidth = false)) {
            val scope = rememberCoroutineScope()
            val window = LocalView.current
            val density = LocalDensity.current
            val tall = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
            val page = remember { Page(Animatable(tall), scope, with(density) { 110.dp.toPx() }, window) }
            val gone by rememberUpdatedState(onClose)
            val staying by rememberUpdatedState(stay)
            val close: () -> Unit = remember {
                {
                    if (!page.going && !staying) {
                        page.going = true
                        scope.launch {
                            page.y.animateTo(tall, tween(CLOSE, easing = away))
                            gone()
                        }
                    }
                }
            }
            SideEffect {
                closing.value = close
                if (page.back == null) {
                    page.back = close
                    page.anywhere = true
                }
            }
            LaunchedEffect(Unit) { page.y.animateTo(0f, tween(OPEN, easing = glide)) }
            Box(Modifier.fillMaxSize().graphicsLayer { translationY = page.y.value }.background(paint).pulled(page)) {
                CompositionLocalProvider(LocalPage provides page) { content(close) }
            }
        }
    }

    /** The page follows a pull on any part of it that has no use for one itself. */
    @Composable
    private fun Modifier.pulled(page: Page): Modifier =
        nestedScroll(remember(page) { Pull(page) })
            .draggable(
                rememberDraggableState { page.drag(it) },
                Orientation.Vertical,
                enabled = page.anywhere && page.back != null,
                onDragStopped = { page.letGo(it) },
            )

    /** What a page's list can't use, a pull down once it is at its top, moves the page itself. */
    private class Pull(val page: Page) : NestedScrollConnection {
        private var at = 0f

        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y >= 0f || at <= 0f) return Offset.Zero
            val use = maxOf(available.y, -at)
            at += use
            page.drag(use)
            return Offset(0f, use)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y <= 0f || source != NestedScrollSource.UserInput || !page.anywhere || page.back == null)
                return Offset.Zero
            at += available.y
            page.drag(available.y)
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (at <= 0f) return Velocity.Zero
            at = 0f
            page.letGo(available.y)
            return available
        }
    }

    /**
     * For a page's header: gives the page its way back and hands the page over to be moved. A [form] closes only by its
     * header, so scrolling up through what has been typed never loses it.
     */
    @Composable
    fun page(back: (() -> Unit)?, form: Boolean = false): Page? {
        // A pop-up over the page is a window of its own, not the page.
        val page = LocalPage.current?.takeIf { it.window === LocalView.current } ?: return null
        val mine = remember { arrayOf(back) }
        SideEffect {
            mine[0] = back
            page.back = back
            page.anywhere = !form
        }
        DisposableEffect(page) { onDispose { if (page.back === mine[0]) page.back = null } }
        return page
    }

    /** What shows for [tab]: it comes in from the side its tab is on, and keeps its place in its list (160). */
    @Composable
    fun <T : Any> Side(tab: T, order: List<T>, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
        val kept = rememberSaveableStateHolder()
        val step = with(LocalDensity.current) { 12.dp.roundToPx() }
        AnimatedContent(
            tab,
            modifier,
            label = "side",
            transitionSpec = {
                val way = if (order.indexOf(targetState) >= order.indexOf(initialState)) step else -step
                (slideInHorizontally(tween(SLIDE, easing = side)) { way } + fadeIn(tween(SWAP))) togetherWith
                    fadeOut(tween(SWAP / 2)) using
                    null
            },
        ) { t ->
            kept.SaveableStateProvider(t.toString()) { content(t) }
        }
    }

    /** Something that opens out in place and folds up again (25). */
    @Composable
    fun Fold(open: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        AnimatedVisibility(
            open,
            modifier,
            enter = expandVertically(tween(FOLD, easing = side)) + fadeIn(tween(FOLD)),
            exit = shrinkVertically(tween(FOLD, easing = side)) + fadeOut(tween(SWAP)),
        ) {
            content()
        }
    }

    /**
     * What the app did, in a line along the bottom that rises, stays a moment and goes (28). Nothing for no words. One
     * that waits to be read has [onClose], a cross at its end; [colour] for one that says something went wrong.
     */
    @Composable
    fun Told(text: String, look: KueSettings.Look, colour: Color = look.raised, onClose: (() -> Unit)? = null) {
        val last = remember { arrayOf(text) }
        if (text.isNotEmpty()) last[0] = text
        AnimatedVisibility(
            text.isNotEmpty(),
            enter =
                expandVertically(tween(FOLD, easing = side)) +
                    slideInVertically(tween(OPEN, easing = spring)) { it / 2 } +
                    fadeIn(tween(SWAP)),
            exit = shrinkVertically(tween(FOLD, easing = side)) + fadeOut(tween(SWAP)),
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .background(colour)
                    .padding(start = 16.dp, end = if (onClose != null) 8.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    last[0],
                    Modifier.weight(1f).padding(vertical = 10.dp),
                    color = look.ink,
                    fontSize = 15.sp,
                    fontFamily = look.font,
                    lineHeight = 19.5.sp,
                )
                if (onClose != null) KueSettings.CloseButton(look, onClick = onClose)
            }
        }
    }

    /** Gives a little under the finger and springs back (29). */
    @Composable
    fun Modifier.dips(source: InteractionSource, to: Float = 0.94f): Modifier {
        val down by source.collectIsPressedAsState()
        val size by
            animateFloatAsState(
                if (down) to else 1f,
                tween(if (down) SWAP / 2 else PRESS, easing = if (down) side else spring),
                label = "press",
            )
        return this.graphicsLayer {
            scaleX = size
            scaleY = size
        }
    }

    /** A row in a list with keys: fades in and out, and glides when the order changes (24, 43). */
    fun LazyItemScope.glides(): Modifier = Modifier.animateItem(tween(SWAP), tween(MOVE, easing = row), tween(SWAP))

    /** The same for a grid. */
    fun LazyGridItemScope.glides(): Modifier = Modifier.animateItem(tween(SWAP), tween(MOVE, easing = row), tween(SWAP))

    // The home screen's own: what opens over it is drawn in its window, so an icon can be dragged from one to the

    // other.

    private const val AWAY = 100_000f

    /**
     * Something that rises over the home screen from its foot while [open], follows the finger down and drops away: its
     * pop-ups, All apps, Settings (45). Pulled far enough, [onClose] is asked to close it. [behind] is drawn under it,
     * and told how far up it is, 0 to 1. Not [pulls]: it closes only from inside itself. [still]: there and gone at
     * once.
     */
    @Composable
    fun Rise(
        open: Boolean,
        onClose: () -> Unit,
        modifier: Modifier = Modifier,
        pulls: Boolean = true,
        still: Boolean = false,
        behind: @Composable (up: () -> Float) -> Unit = {},
        content: @Composable () -> Unit,
    ) {
        var there by remember { mutableStateOf(false) }
        var tall by remember { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()
        val window = LocalView.current
        val closeAt = with(LocalDensity.current) { 110.dp.toPx() }
        val page = remember { Page(Animatable(AWAY), scope, closeAt, window) }
        val close by rememberUpdatedState(onClose)
        val now by rememberUpdatedState(still)
        LaunchedEffect(open) {
            if (open) {
                there = true
                page.going = false
                // Out of sight until it is known how tall it is.
                if (page.y.value == AWAY) page.y.snapTo(snapshotFlow { tall }.first { it > 0 }.toFloat())
                if (now) page.y.snapTo(0f) else page.y.animateTo(0f, tween(OPEN, easing = glide))
            } else if (there) {
                page.going = true
                if (!now) page.y.animateTo(tall.toFloat(), tween(CLOSE, easing = away))
                page.y.snapTo(AWAY)
                there = false
                tall = 0
            }
        }
        if (!open && !there) return
        SideEffect {
            if (pulls && page.back == null) {
                page.back = { close() }
                page.anywhere = true
            }
        }
        behind { if (tall == 0) 0f else (1f - page.y.value / tall).coerceIn(0f, 1f) }
        Box(
            modifier
                .onSizeChanged { tall = it.height }
                .offset { IntOffset(0, page.y.value.roundToInt()) }
                .pulled(page)
                // On its way out it takes no more touches.
                .then(
                    if (open) Modifier
                    else
                        Modifier.pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach {
                                    it.consume()
                                }
                            }
                        }
                )
        ) {
            CompositionLocalProvider(LocalPage provides page) { content() }
        }
    }

    /** Fades in as it comes: a page that takes the whole screen at once, or a pop-up giving way to another (3). */
    @Composable
    fun Modifier.fadesIn(): Modifier {
        val shown = remember { Animatable(0f) }
        LaunchedEffect(Unit) { shown.animateTo(1f, tween(SWAP)) }
        return this.graphicsLayer { alpha = shown.value }
    }

    /** A bar coming up from the foot of the screen, or down from its [top], as it is first seen (45). */
    @Composable
    fun Modifier.arrives(top: Boolean = false): Modifier {
        val up = remember { Animatable(0f) }
        LaunchedEffect(Unit) { up.animateTo(1f, tween(OPEN, easing = glide)) }
        return this.graphicsLayer { translationY = (1f - up.value) * size.height * (if (top) -1.5f else 1.5f) }
    }
}
