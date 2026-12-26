// v2026.12.26
package art.kquinn.kuephone

import android.os.SystemClock
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import art.kquinn.kuephone.KueCard.cardTap
import kotlinx.coroutines.delay

/**
 * The rows of apps and folders, in a box of their own. Each row swipes sideways. One dragged along them moves the
 * others aside, and a folder there takes an app held on its middle. Their icons are as big as they are asked to be, and
 * get smaller where the box has been pulled in ([sizeIn]).
 */
object RowsView {
    /** The size its icons show at now, in hundredths of as they come, and how many places a row has. */
    var sizeNow by mutableIntStateOf(100)
        private set

    /** And how big they could be, that many side by side. */
    var sizeMost by mutableIntStateOf(MOST_SIZE)
        private set

    var across by mutableIntStateOf(CardRows.ACROSS)
        private set

    /** How many apps the Most used folder holds. */
    const val MOST_USED = 12

    /** The one just let go in the rows: its row slides so it is seen where it was put. */
    var reveal by mutableStateOf<String?>(null)

    /** The one being dragged along the rows and the place the others have made for it; null when none is. */
    var moving by mutableStateOf<CardMove?>(null)

    /**
     * The folder in the rows that takes the app being dragged if it is let go now (outlined in yellow); null when none.
     */
    var into by mutableStateOf<String?>(null)

    /** The row the finger came over last, and when. */
    private var cameOver: Pair<Int, Long>? = null

    /** How long an app waits over the other row before that row makes room, so a folder there can be reached first. */
    private const val SETTLE_MS = 300L

    /** Nothing is being dragged along the rows (any more). */
    fun stopMoving() {
        moving = null
        into = null
        cameOver = null
    }

    /** Each row's sliding state (0 the first), and how many places at its start aren't apps (the Most used folder). */
    private val sliding = HashMap<Int, Pair<LazyListState, Int>>()

    /**
     * What one place in a row shows: the app itself; the one being dragged, gone to the other row; or its place there.
     */
    private enum class Place {
        HERE,
        AWAY,
        GAP,
    }

    private const val GAP = "gap:"

    /**
     * The finger holding [id] is over row [row], [x] from its left edge: it gets the place there and the others move
     * along. An [app] held on the middle of a folder is going in it, so that folder keeps still. Goes by where each
     * place in the row ends up, not by icons still on their way there.
     */
    fun makeRoom(id: String, row: Int, x: Float, app: Boolean, letGo: Boolean = false) {
        val (state, lead) = sliding[row] ?: return
        val clock = SystemClock.uptimeMillis()
        if (cameOver?.first != row) cameOver = row to clock
        val from = shownRows.indexOfFirst { id in it }
        val rest = shownRows.getOrNull(row)?.filter { it != id } ?: return
        if (from < 0) return
        val was = moving?.takeIf { it.id == id } ?: CardMove(id, from, shownRows[from].indexOf(id))
        val info = state.layoutInfo
        val seen =
            info.visibleItemsInfo.filter {
                it.size > 0 && it.offset < info.viewportEndOffset && it.offset + it.size > info.viewportStartOffset
            }
        if (seen.isEmpty()) {
            if (rest.isEmpty() && was.row != row) moving = CardMove(id, row, 0)
            return
        }
        // The row hasn't been laid out since the last move yet: looked at again in a moment.
        val now = was.index.takeIf { was.row == row }
        val at = seen.firstOrNull { it.key == id || it.key == GAP + id }?.index?.minus(lead)
        if (now != null && at != null && at != now || now == null && at != null) return
        val inside = x.coerceIn(info.viewportStartOffset + 1f, info.viewportEndOffset - 1f)
        val under = seen.firstOrNull { inside >= it.offset && inside < it.offset + it.size }
        val key = under?.key
        val wait = app && now == null && !letGo && clock - (cameOver?.second ?: 0L) < SETTLE_MS
        // At the very end of a row with more to come, the row slides on and no folder going by takes the app.
        val slides =
            under != null &&
                (state.canScrollForward && inside > info.viewportEndOffset - under.size * CardMove.SIDE ||
                    state.canScrollBackward && inside < info.viewportStartOffset + under.size * CardMove.SIDE)
        if (app && !slides && key is String && Store.layout.item(key) is FolderItem) {
            val (beside, takes) = CardMove.byFolder(rest, key, now, (inside - under.offset) / under.size)
            into = if (takes) key else null
            if (wait) return
            move(was, beside?.let { CardMove(id, row, it) } ?: was)
            return
        }
        into = null
        if (wait) return
        val place =
            when (key) {
                null -> if (inside < seen.first().offset) 0 else rest.size
                id,
                GAP + id -> now ?: return
                "most-used" -> 0
                else -> CardMove.place(rest, key as String, now) ?: return
            }
        move(was, CardMove(id, row, place))
    }

    private fun move(was: CardMove, next: CardMove) {
        if (next == was) {
            if (moving == null) moving = was
            return
        }
        // The rows stay where they are slid to: left alone, a row follows its first icon when that one moves.
        for ((s, _) in sliding.values) s.requestScrollToItem(s.firstVisibleItemIndex, s.firstVisibleItemScrollOffset)
        moving = next
    }

    /** The card's rows as they show now, by id: what "My own order" starts from when something is moved by hand. */
    var shownRows: List<List<String>> = emptyList()
        private set

    /**
     * A swipe that moved a row stays in the row (what is left at the row's end isn't passed on, so the page doesn't
     * half turn); a swipe on a row that can't move that way (all its apps showing, or already at its end) turns the
     * page.
     */
    private val keepSideways =
        object : NestedScrollConnection {
            var rowMoved = false

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.x != 0f) rowMoved = true
                return if (rowMoved) Offset(available.x, 0f) else Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                val kept = if (rowMoved) Velocity(available.x, 0f) else Velocity.Zero
                rowMoved = false
                return kept
            }
        }

    /** Those rows, in the box they have: they share out its height. */
    @Composable
    fun Rows() {
        DisposableEffect(Unit) {
            onDispose { Drags.cardArea = Rect.Zero }
        }
        // Another row, or longer names in one: the page is shared out again, so they all show.
        val need = rowsDp(Store.layout.styleFor(KueCard.ID))
        LaunchedEffect(need) { Store.update { it } }
        Box(
            // All of it takes a dropped app or folder; outlined only while one is dragged.
            Modifier.fillMaxSize()
                .then(if (Drags.now != null) Modifier.border(2.dp, K.Accent, RoundedCornerShape(16.dp)) else Modifier)
                .onGloballyPositioned { Drags.cardArea = it.boundsInRoot() }
        ) {
            AppRows(Modifier.fillMaxHeight())
        }
    }

    /**
     * The "Most used" folder: looks like their other folders and opens like one, but KuePhone fills it with the apps
     * opened most. The apps stay in their own folders too.
     */
    @Composable
    private fun MostUsedTile(modifier: Modifier, icon: Int, names: Int, by: Float, room: Dp) {
        // Counted again each time home is come back to, after the app just used.
        val apps = remember(Nav.resumes, Apps.all, Phone.hidden) { Phone.mostUsed(MOST_USED) }
        val like = Store.layout.home.filterIsInstance<FolderItem>().firstOrNull()
        Column(
            modifier
                .clip(RoundedCornerShape(12.dp))
                .cardTap("Most used apps") { Nav.sheet = Sheet.MostUsed }
                .padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FolderIcon(
                FolderItem(
                    "most-used",
                    "Most used",
                    apps,
                    colour = like?.colour ?: 0L,
                    look = (like?.look ?: 2).let { if (it == 3) 2 else it },
                    edge = like?.edge ?: 0L,
                    shape = like?.shape ?: 0,
                ),
                icon.dp,
            )
            if (names > 0) {
                Spacer(Modifier.height(2.dp))
                Home.Label("Most used", names, by, room = room)
            }
        }
    }

    /**
     * The apps and folders in the card, in rows that each swipe sideways, as the rows in KueSounds do. They are shared
     * out over the rows in order.
     */
    @Composable
    private fun AppRows(modifier: Modifier) {
        val layout = Store.layout
        val placed = layout.cardItems.mapNotNull { id -> layout.home.firstOrNull { it.id == id } }
        val style = layout.styleFor(KueCard.ID)
        val letters = LocalDensity.current.fontScale
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val tall = maxHeight.value
            val fit =
                remember(style, tall, letters, Phone.twoLined, Phone.cardAppRows, KueCard.iconDp, Phone.labels) {
                    sizeIn(style, tall)
                }
            // Five places to a row, in line with the dock's under them, or as many as were asked for; fewer in a
            // narrower box, and the rest swipe along.
            val gap = Phone.widgetGapDp.toFloat()
            val (per, icon) = style.acrossIn(maxWidth.value, iconAt(fit), CardRows.ACROSS, iconAt(100))
            val most = widest(maxWidth.value, per)
            SideEffect {
                sizeNow = minOf(fit, most)
                sizeMost = most
                across = per
            }
            val inset = sideOf(Home.iconsIn(maxWidth.value + gap, per, icon) - gap / 2f, fit).dp
            val cellW = (maxWidth - inset * 2) / per
            val named = Phone.labels && style.word
            val by = style.nameBy(fit)
            Column(
                // At most two rows, so no scrolling up and down; each row swipes sideways.
                Modifier.fillMaxSize(),
                verticalArrangement =
                    rowsOverlap(style, fit, tall).let {
                        if (it > 0f) Arrangement.spacedBy((-it).dp, Alignment.CenterVertically)
                        else Arrangement.SpaceEvenly
                    },
            ) {
                // Shown once there is something to put in it.
                val mostUsed = Phone.mostUsedFolder && Phone.mostUsed(1).isNotEmpty()
                if (placed.isEmpty() && !mostUsed) {
                    Words(
                        "Drag apps and folders in here",
                        13,
                        Pen.soft,
                        centre = true,
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                    )
                    return@Column
                }
                val most = Phone.cardAppRows
                // Five across, the dock's sizes and places; more in a row swipe along. The Most used folder takes the
                // first place of the first row; the rest follow on as placed.
                val extra = if (mostUsed) 1 else 0
                // Any number in each row, sorted as chosen in Settings. Worked out again when home is come back to, not
                // while an app is being opened, so nothing jumps under the finger.
                val rows =
                    remember(
                        placed,
                        Phone.cardOrder,
                        Phone.cardFoldersAbove,
                        most,
                        extra,
                        layout.cardSplit,
                        Nav.resumes,
                        Apps.all,
                        Phone.hidden,
                        Phone.renames,
                    ) {
                        CardRows.arrange(
                            placed,
                            Phone.cardOrder,
                            Phone.cardFoldersAbove,
                            most,
                            extra,
                            layout.cardSplit,
                            rowFacts(),
                        )
                    }
                SideEffect { shownRows = rows.map { r -> r.map { it.id } } }
                for (r in rows.indices) {
                    val lead = if (r == 0) extra else 0
                    val row = rows[r]
                    // While one is dragged: the others with its place among them. Gone to the other row, it stays here
                    // with no width, since the finger is still on it.
                    val move = moving
                    val places: List<Pair<Item, Place>> =
                        remember(row, move) {
                            val own = move?.let { m -> row.indexOfFirst { it.id == m.id } } ?: -1
                            val one = move?.let { m -> rows.flatten().firstOrNull { it.id == m.id } }
                            if (move == null || one == null) row.map { it to Place.HERE }
                            else {
                                val rest = row.filter { it.id != move.id }.map { it to Place.HERE }.toMutableList()
                                if (move.row == r)
                                    rest.add(
                                        move.index.coerceIn(0, rest.size),
                                        one to if (own >= 0) Place.HERE else Place.GAP,
                                    )
                                else if (own >= 0) rest.add(own.coerceAtMost(rest.size), one to Place.AWAY)
                                rest
                            }
                        }
                    if (row.isEmpty() && lead == 0) continue
                    // A sideways swipe stays in its row: what the row doesn't use isn't passed on to the pages, so only
                    // a deliberate swipe outside the rows turns the page. Back to the start after KuePhone is left and
                    // come back to, or its page is swiped away and back.
                    val state = rememberLazyListState()
                    LaunchedEffect(Nav.resumes, Nav.page, Nav.homePresses) { state.scrollToItem(0) }
                    // The one just let go here is brought into view (a row keeps showing what it showed, so one put
                    // first would be just off its start).
                    LaunchedEffect(reveal, row) {
                        val at = row.indexOfFirst { it.id == reveal }
                        if (at < 0) return@LaunchedEffect
                        withFrameNanos {}
                        val info = state.layoutInfo
                        val there = info.visibleItemsInfo.firstOrNull { it.key == reveal }
                        if (there == null || there.offset < 0 || there.offset + there.size > info.viewportEndOffset)
                            state.animateScrollToItem(if (at == 0) 0 else at + lead)
                        reveal = null
                    }
                    // While an app or folder is dragged over this row near either end, the row slides that way, so it
                    // can be let go first or last.
                    var rowArea by remember { mutableStateOf(Rect.Zero) }
                    DisposableEffect(r, lead, state) {
                        sliding[r] = state to lead
                        onDispose {
                            Drags.cardRows.remove(r)
                            sliding.remove(r)
                        }
                    }
                    val dragging = Drags.now != null
                    val edgePx = with(LocalDensity.current) { 44.dp.toPx() }
                    LaunchedEffect(dragging) {
                        while (dragging) {
                            val d = Drags.now ?: break
                            val a = rowArea
                            // For an app only the very end, as wide as a folder's side, so the last folder in view can
                            // take it.
                            val edge = if (d.item is AppItem) a.width / per * CardMove.SIDE else edgePx
                            if (d.at.y in a.top..a.bottom) {
                                if (d.at.x > a.right - edge && state.canScrollForward) state.dispatchRawDelta(14f)
                                else if (d.at.x < a.left + edge && state.canScrollBackward) state.dispatchRawDelta(-14f)
                            }
                            if (r == 0) Drags.lookAtRows()
                            delay(16)
                        }
                    }
                    // One line for the names, so the rows sit close like the dock's ("squeeze"), or two for all of a
                    // row with one too long for that.
                    val said = (if (lead > 0) listOf("Most used") else emptyList()) + row.map { nameOf(it) }
                    // By their usual size, so names that get smaller with the icons don't go from two to one and back.
                    val names = if (!named) 0 else if (Home.twoLines("c$r", said, cellW, style.letters / 100f)) 2 else 1
                    val nameH = nameDp(names, by, letters)
                    // The row's ends fade out where an icon there is cut. With only whole ones showing nothing fades,
                    // so the count on the last is as clear as the others.
                    LazyRow(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = inset)
                            .nestedScroll(keepSideways)
                            .onGloballyPositioned {
                                rowArea = it.boundsInRoot()
                                Drags.cardRows[r] = rowArea
                            }
                            .graphicsLayer {
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                val edge = 12.dp.toPx()
                                // Whether the one at an end is part in the row and part out of it; by a hair is only
                                // rounding.
                                val info = state.layoutInfo
                                val hair = 3.dp.toPx()
                                fun cut(size: Int, out: Int) = out > hair && size - out > hair
                                val first = info.visibleItemsInfo.firstOrNull()
                                val last = info.visibleItemsInfo.lastOrNull()
                                if (last != null && cut(last.size, last.offset + last.size - info.viewportEndOffset))
                                    drawRect(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color.Black,
                                                Color.Transparent,
                                            ),
                                            startX = size.width - edge,
                                            endX = size.width,
                                        ),
                                        topLeft = Offset(size.width - edge, 0f),
                                        size = Size(edge, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                                if (first != null && cut(first.size, info.viewportStartOffset - first.offset))
                                    drawRect(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color.Transparent,
                                                Color.Black,
                                            ),
                                            startX = 0f,
                                            endX = edge,
                                        ),
                                        size = Size(edge, size.height),
                                        blendMode = BlendMode.DstIn,
                                    )
                            },
                        state = state,
                        // Room above each row for the count badges, which sit out on the icons' corners.
                        // And under a second line, for the tails of its letters: the row is cut at its edges.
                        contentPadding =
                            PaddingValues(
                                top = overIcons(fit).dp,
                                bottom = if (names == 2) Home.tails(letters).dp else 0.dp,
                            ),
                    ) {
                        if (lead > 0)
                            item(key = "most-used") { MostUsedTile(Modifier.width(cellW), icon, names, by, cellW) }
                        items(
                            places.size,
                            key = {
                                places[it].let { (item, place) -> if (place == Place.GAP) GAP + item.id else item.id }
                            },
                        ) { i ->
                            val (item, place) = places[i]
                            // The others glide along while one is dragged; at any other time a row changes at once.
                            val glide =
                                Modifier.animateItem(
                                    fadeInSpec = null,
                                    fadeOutSpec = null,
                                    placementSpec =
                                        if (!dragging) null
                                        else
                                            spring(
                                                stiffness = Spring.StiffnessMediumLow,
                                                visibilityThreshold = IntOffset(1, 1),
                                            ),
                                )
                            if (place == Place.GAP) {
                                Held(item, glide.width(cellW), icon, names, by)
                                return@items
                            }
                            DisposableEffect(item.id) {
                                onDispose { Drags.cardCells.remove(item.id) }
                            }
                            Home.Cell(
                                item,
                                null,
                                layout.home.indexOf(item),
                                named,
                                glide
                                    .then(
                                        if (place == Place.AWAY) Modifier.graphicsLayer { alpha = 0f }.width(0.dp)
                                        else Modifier.width(cellW)
                                    )
                                    .onGloballyPositioned { Drags.cardCells[item.id] = it.boundsInRoot() },
                                iconDp = icon,
                                fitHeight = (icon + 8f + nameH).dp,
                                place = cellW,
                                names = names,
                                letters = by,
                            )
                        }
                    }
                }
            }
        }
    }

    /** The first of each row as they are now, only to look at. */
    @Composable
    fun Picture() {
        val home = Store.layout.home.associateBy { it.id }
        val style = Store.layout.styleFor(KueCard.ID)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val fit = sizeIn(style, maxHeight.value)
            val (n, icon) = style.acrossIn(maxWidth.value, iconAt(fit), CardRows.ACROSS, iconAt(100))
            Column(Modifier.fillMaxSize().padding(horizontal = 6.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                shownRows.forEachIndexed { r, ids ->
                    Row(Modifier.fillMaxWidth()) {
                        val names = if (!Phone.labels || !style.word) 0 else if ("c$r" in Phone.twoLined) 2 else 1
                        val row = ids.take(n).mapNotNull { home[it] }
                        for (item in row) Plain(item, Modifier.weight(1f), icon, names, style.nameBy(fit))
                        if (row.size < n) Spacer(Modifier.weight((n - row.size).toFloat()))
                    }
                }
            }
        }
    }

    /** The place made for one dragged over from the other row: the same faint icon it leaves in its own. */
    @Composable
    private fun Held(item: Item, modifier: Modifier, icon: Int, names: Int, by: Float) =
        Plain(item, modifier.graphicsLayer { alpha = 0.25f }, icon, names, by)

    /** An app or folder of the rows, its icon and its name. */
    @Composable
    private fun Plain(item: Item, modifier: Modifier, icon: Int, names: Int, by: Float) {
        Column(modifier.padding(vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (item is FolderItem) FolderIcon(item, icon.dp) else if (item is AppItem) AppIcon(item.key, icon.dp)
            if (names > 0) {
                Spacer(Modifier.height(2.dp))
                Home.Label(nameOf(item), names, by)
            }
        }
    }

    private fun nameOf(item: Item): String = if (item is FolderItem) item.name else Apps.labelOf((item as AppItem).key)

    /** What the rows are sorted by: how often, how lately, when put on, and the name. */
    private fun rowFacts(): CardRows.Facts {
        val lately = Phone.recent().withIndex().associate { (i, k) -> k to i }
        return CardRows.Facts(
            uses = { i -> i.keysIn().sumOf { Phone.usesOf(it) } },
            recent = { i -> i.keysIn().minOfOrNull { lately[it] ?: Int.MAX_VALUE } ?: Int.MAX_VALUE },
            installed = { i -> i.keysIn().maxOfOrNull { Apps.byKey[it]?.installedAt ?: 0L } ?: 0L },
            label = { i -> if (i is FolderItem) i.name else Apps.labelOf((i as AppItem).key) },
            fresh = { i -> i is AppItem && Apps.byKey[i.key]?.let { Phone.isNew(it) } == true },
        )
    }
}
