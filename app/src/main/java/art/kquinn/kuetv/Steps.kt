// v2026.12.26.3
package art.kquinn.kuetv

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs

// Where the remote's arrows go. Left to itself, Compose takes them to whatever lies nearest on the screen. Where things
// are not in one straight line that passed over some of them, and in a grid it depended on how fast the button was
// pressed. Here the next place is worked out from the order of things.

/**
 * Where an arrow goes in a grid of [count] things, [across] to a row, from the one at [from]: that place, the same one
 * for "stay", or null for "out of the grid" (▲ from the top row, ◀ from the first column).
 */
internal fun gridStep(key: Key, from: Int, across: Int, count: Int): Int? {
    if (from !in 0 until count || across < 1) return null
    return when (key) {
        Key.DirectionUp -> (from - across).takeIf { it >= 0 }
        // Into a short last row from beyond its end: its last thing.
        Key.DirectionDown -> if (from / across == (count - 1) / across) from else minOf(from + across, count - 1)
        Key.DirectionLeft -> if (from % across == 0) null else from - 1
        Key.DirectionRight -> if (from % across == across - 1 || from == count - 1) from else from + 1
        else -> null
    }
}

/** The remote's way round a grid of posters or apps: ▲ ▼ keep to the column, at any speed; ▶ stops at a row's end. */
internal class GridSteps(private val grid: LazyGridState) {
    var across = 1
    var count = 0
    var mirrored = false
    /** What ▲ from the top row goes to, where that isn't simply the nearest thing. */
    var above: FocusRequester? = null
    private val spots = HashMap<Int, FocusRequester>()
    private var on: Any? = null
    private var last = -1

    /** On the thing at [place] in the grid, whose key in it is [key]. */
    fun spot(place: Int, key: Any): Modifier =
        Modifier.focusRequester(spots.getOrPut(place) { FocusRequester() }).onFocusChanged {
            if (it.hasFocus) {
                on = key
                last = place
            }
        }

    /** The arrow [key] pressed with the remote in the grid. False: not for the grid to do. */
    fun press(key: Key): Boolean {
        val arrow =
            if (!mirrored) key
            else
                when (key) {
                    Key.DirectionLeft -> Key.DirectionRight
                    Key.DirectionRight -> Key.DirectionLeft
                    else -> key
                }
        // The list may have been put in another order since: where the one the remote is on stands now.
        val from = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == on }?.index ?: last
        val to = gridStep(arrow, from, across, count) ?: return key == Key.DirectionUp && above?.take() == true
        return to == from || reach(to)
    }

    /**
     * Onto the thing at [to]. The next row is out of sight when the grid is still sliding, so a little is shown first.
     */
    private fun reach(to: Int): Boolean {
        repeat(3) {
            val info = grid.layoutInfo
            val seen = info.visibleItemsInfo
            if (seen.isEmpty()) return false
            if (seen.any { it.index == to })
                return runCatching { spots[to]?.requestFocus() == true }.getOrDefault(false)
            val by =
                if (to < seen.first().index)
                    seen.minOf { it.offset.y } - info.mainAxisItemSpacing - info.viewportStartOffset - PEEK
                else
                    seen.maxOf { it.offset.y + it.size.height } + info.mainAxisItemSpacing - info.viewportEndOffset +
                        PEEK
            if (grid.dispatchRawDelta(by.toFloat()) == 0f) return false
        }
        return false
    }

    private companion object {
        const val PEEK = 4
    }
}

@Composable
internal fun rememberGridSteps(
    grid: LazyGridState,
    across: Int,
    count: Int,
    above: FocusRequester? = null,
): GridSteps {
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    return remember(grid) { GridSteps(grid) }
        .also {
            it.across = across
            it.count = count
            it.mirrored = mirrored
            it.above = above
        }
}

/** On the grid itself: its arrows go by [steps]. */
internal fun Modifier.steps(steps: GridSteps): Modifier = onPreviewKeyEvent {
    it.type == KeyEventType.KeyDown && steps.press(it.key)
}

/** ▼ or ▲ on this does [go], which says whether the remote went anywhere; if not the arrow does its usual. */
internal fun Modifier.onArrow(arrow: Key, go: () -> Boolean): Modifier = onPreviewKeyEvent {
    it.type == KeyEventType.KeyDown && it.key == arrow && go()
}

/** Puts the remote here, coming [from] that way. False when there is nothing here for it. */
internal fun FocusRequester.take(from: FocusDirection = FocusDirection.Enter): Boolean = runCatching {
    requestFocus(from)
}
    .getOrDefault(false)

/**
 * The remote's way round the TV Guide. ▲ ▼ keep to a moment, so going down the channels shows what each has on then; by
 * what lay nearest, a long film handed the remote on to whatever was beside its middle, an hour on. ▶ from a channel's
 * name goes to what is on now.
 */
internal class GuideSteps(private val list: LazyListState) {
    class Cell(val from: Long, val to: Long) {
        val focus = FocusRequester()
    }

    class Row {
        val name = FocusRequester()
        var cells: List<Cell> = emptyList()
            private set

        private var made = HashMap<Pair<Long, Long>, Cell>()

        /** The row's programmes as now drawn, each from when to when. */
        fun show(times: List<Pair<Long, Long>>): List<Cell> {
            cells = times.map { made[it] ?: Cell(it.first, it.second) }
            made = cells.associateByTo(HashMap()) { it.from to it.to }
            return cells
        }

        /** What is on at [moment]; where there is a gap, the next thing, else the last. */
        fun at(moment: Long): Cell? =
            cells.firstOrNull { moment >= it.from && moment < it.to }
                ?: cells.firstOrNull { it.from > moment }
                ?: cells.lastOrNull()
    }

    /** The channels in order. */
    var ids: List<String> = emptyList()
    private val rows = HashMap<String, Row>()
    private var on: String? = null
    private var onName = false
    private var moment: Long? = null
    private var aim: Any? = null

    fun row(id: String): Row = rows.getOrPut(id) { Row() }

    fun landedOnName(id: String) {
        // Sent to a name because the channel has no guide: the moment is kept for the channels after it.
        if (aim !== row(id)) moment = null
        aim = null
        on = id
        onName = true
    }

    fun landedOn(id: String, cell: Cell) {
        if (aim !== cell)
            moment = System.currentTimeMillis().let { if (it >= cell.from && it < cell.to) it else cell.from }
        aim = null
        on = id
        onName = false
    }

    /** [usual]: the moment ▶ from a name goes to when the remote hasn't been along the guide yet. */
    fun press(key: Key, usual: Long): Boolean {
        val at = ids.indexOf(on)
        if (at < 0) return false
        return when (key) {
            Key.DirectionUp -> at > 0 && go(at - 1)
            Key.DirectionDown -> at == ids.lastIndex || go(at + 1)
            Key.DirectionRight -> {
                if (!onName || row(ids[at]).cells.isEmpty()) return false
                if (moment == null) moment = usual
                go(at)
            }
            else -> false
        }
    }

    private fun go(to: Int): Boolean {
        repeat(3) {
            val info = list.layoutInfo
            val seen = info.visibleItemsInfo
            if (seen.isEmpty()) return false
            if (seen.any { it.index == to }) return land(ids[to])
            val by =
                if (to < seen.first().index)
                    seen.first().offset - info.mainAxisItemSpacing - info.viewportStartOffset - PEEK
                else seen.last().let { it.offset + it.size } + info.mainAxisItemSpacing - info.viewportEndOffset + PEEK
            if (list.dispatchRawDelta(by.toFloat()) == 0f) return false
        }
        return false
    }

    private fun land(id: String): Boolean {
        val row = row(id)
        val cell = moment?.let { row.at(it) }
        if (cell != null) {
            aim = cell
            if (cell.focus.take()) return true
        }
        aim = row
        return row.name.take()
    }

    private companion object {
        const val PEEK = 4
    }
}

/**
 * Along the TV Guide: a programme with a fair part in sight stays where it is, so ▲ ▼ don't slide the whole guide
 * about.
 */
@OptIn(ExperimentalFoundationApi::class)
internal object GuideStays : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val end = offset + size
        val seen = minOf(end, containerSize) - maxOf(offset, 0f)
        return when {
            seen >= minOf(size, containerSize / 3) -> 0f
            abs(offset) < abs(end - containerSize) -> offset
            else -> end - containerSize
        }
    }
}

/** A box of settings among the others on its page, as [SectionFlow] last laid them out. */
internal class FlowSpot {
    val focus = FocusRequester()
    /** The box read after this one, though that is at the top of the other column. */
    var next: FlowSpot? = null
    /** The box read before it. */
    var prior: FlowSpot? = null
    /** At the top of a column: ▲ from its first line leaves the boxes. */
    var heads = false
    var end: FlowEnd? = null

    /** Out of this box, down or up. A box with nothing in it for the remote (words only) is passed over. */
    fun go(way: FocusDirection): Boolean =
        when (way) {
            FocusDirection.Down ->
                generateSequence(next) { it.next }.any { it.focus.take(way) } || end?.focus?.take(way) == true
            FocusDirection.Up ->
                generateSequence(takeUnless { heads }?.prior) { s -> s.takeUnless { it.heads }?.prior }
                    .any { it.focus.take(way) }
            else -> false
        }
}

/** What is under a page's boxes ("Back to Settings"), and the last box, for ▲ from there. */
internal class FlowEnd {
    val focus = FocusRequester()
    var last: FlowSpot? = null

    fun up(): Boolean = generateSequence(last) { it.prior }.any { it.focus.take(FocusDirection.Up) }
}

/** Joins the boxes up in the order they are read: down the first column, then down the second. */
internal fun joinUp(spots: List<Pair<FlowSpot, Int>>, end: FlowEnd?) {
    spots.forEachIndexed { i, (spot, column) ->
        spot.next = spots.getOrNull(i + 1)?.first
        spot.prior = spots.getOrNull(i - 1)?.first
        spot.heads = spots.getOrNull(i - 1)?.second != column
        spot.end = end
    }
    end?.last = spots.lastOrNull()?.first
}

/** On a box of settings: ▲ ▼ go through its own lines, then on to the box before or after it. */
internal fun Modifier.flowSpot(spot: FlowSpot): Modifier = composed {
    val manager = LocalFocusManager.current
    layoutId(spot)
        .focusRequester(spot.focus)
        // Also where nothing lies that way on the screen, so there is no "leaving" for the box to be told of.
        .onKeyEvent {
            val way =
                when (it.key) {
                    Key.DirectionDown -> FocusDirection.Down
                    Key.DirectionUp -> FocusDirection.Up
                    else -> null
                }
            way != null && it.type == KeyEventType.KeyDown && (manager.moveFocus(way) || spot.go(way))
        }
        .focusProperties { onExit = { spot.go(requestedFocusDirection) } }
        .focusGroup()
}
