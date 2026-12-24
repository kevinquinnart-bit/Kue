// v2026.12.24
package art.kquinn.kuetv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text

// Categories to show

/**
 * One kind of thing with categories (live channels, films, series): its categories and how much is filed under each.
 */
internal class Kind(val key: String, val title: String, val categories: List<Category>, val counts: Map<String, Int>)

/**
 * The categories, in one place: which show, and the order they come in. One list: Live TV's categories, then Films',
 * then Series'. OK on a category hides it or shows it again. "Put in order" turns that kind's list into one where OK
 * picks a category up, ▲ ▼ moves it, and OK puts it down; Live TV, the guide, Films and Series then list them in that
 * order. Nothing is deleted: a hidden category shown again brings it all back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CategoriesScreen(library: Library, onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    val changes = Choices.changes
    // The kind being put in order, and the category picked up to move (null when none is).
    var sorting by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    BackHandler {
        when {
            picked != null -> picked = null
            sorting != null -> sorting = null
            else -> onDone()
        }
    }
    val kinds =
        remember(library, changes) {
            listOf(
                    Kind(
                        "live",
                        "Live TV",
                        Library.ordered(library.liveCategories, Choices.order(context, "live")),
                        library.channels.groupingBy { it.categoryId }.eachCount(),
                    ),
                    Kind(
                        "film",
                        "Movies",
                        Library.ordered(library.filmCategories, Choices.order(context, "film")),
                        library.films.groupingBy { it.categoryId }.eachCount(),
                    ),
                    Kind(
                        "show",
                        "Series",
                        Library.ordered(library.showCategories, Choices.order(context, "show")),
                        library.shows.groupingBy { it.categoryId }.eachCount(),
                    ),
                )
                .filter { it.categories.isNotEmpty() }
        }
    val hidden =
        remember(changes, HiddenChannels.changes) { kinds.associate { it.key to Choices.hidden(context, it.key) } }
    val list = remember { LazyListState() }
    /** Moves the picked category to [to] within its kind, and keeps that order. */
    val moveTo: (Kind, Int) -> Unit = { kind, to ->
        val from = kind.categories.indexOfFirst { it.id == picked }
        if (from >= 0 && to in kind.categories.indices && to != from) {
            val ids = kind.categories.map { it.id }.toMutableList()
            ids.add(to, ids.removeAt(from))
            Choices.order(context, kind.key, ids)
        }
    }
    val first = remember { FocusRequester() }
    val firstOfSort = remember { FocusRequester() }
    LaunchedEffect(sorting) {
        withFrameNanos {}
        withFrameNanos {}
        if (!phone) runCatching { if (sorting != null) firstOfSort.requestFocus() else first.requestFocus() }
    }
    val status =
        when {
            sorting != null && picked != null ->
                Status(
                    "Moving. " + if (phone) "Tap where it should go." else "▲ ▼ to move it, OK to put it down.",
                    Status.INFO,
                )
            sorting != null ->
                Status((if (phone) "Tap" else "OK on") + " a category to pick it up. Back when done.", Status.INFO)
            else -> null
        }
    Column(
        Modifier.fillMaxSize()
            .padding(horizontal = if (phone) 12.dp else 160.dp, vertical = if (phone) 12.dp else 24.dp)
    ) {
        Text(
            "Categories",
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp),
        )
        Text(
            "Which show, and their order. " +
                (if (phone) "Tap" else "OK on") +
                " a category to hide it or show it again.",
            color = Soft,
            fontSize = 18.sp,
            modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
        )
        if (status != null) StatusBox(status)
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).focusRestorer().onPreviewKeyEvent { e ->
                // A picked-up category moves with ▲ ▼, and the remote stays on it.
                val kind = kinds.firstOrNull { it.key == sorting }
                if (kind == null || picked == null || (e.key != Key.DirectionUp && e.key != Key.DirectionDown))
                    return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    val from = kind.categories.indexOfFirst { it.id == picked }
                    moveTo(kind, from + if (e.key == Key.DirectionUp) -1 else 1)
                }
                true
            },
            state = list,
            verticalArrangement = if (phone) Arrangement.spacedBy(6.dp) else Arrangement.Top,
        ) {
            item(key = "done") {
                FocusRow(
                    if (sorting != null) "Done putting in order" else "Done",
                    {
                        if (sorting != null) {
                            sorting = null
                            picked = null
                        } else onDone()
                    },
                    Modifier.focusRequester(first),
                    look = Look.MAIN,
                )
            }
            kinds.forEach { kind ->
                // While one kind is being put in order, the others are out of the way.
                if (sorting != null && sorting != kind.key) return@forEach
                val off = hidden[kind.key].orEmpty()
                // Each kind folds away; open while its categories are being put in order.
                val foldId = "Categories|" + kind.key
                val kindOpen = sorting == kind.key || Folds.isOpen(foldId)
                item(key = "h:" + kind.key) {
                    FocusRow(
                        kind.title,
                        { if (sorting == null) Folds.flip(foldId) },
                        look = Look.OTHER,
                        arrow = kindOpen,
                        bold = true,
                        fill = Looks.faint2,
                        below =
                            (kind.categories.size - kind.categories.count { it.id in off }).toString() +
                                " of " +
                                kind.categories.size +
                                " showing" +
                                if (kindOpen && sorting == null) " · OK to close" else "",
                    )
                }
                if (!kindOpen) return@forEach
                if (sorting == null && kind.key == "live") {
                    item(key = "group:live") {
                        val on = Choices.groupedLive(context)
                        FocusRow(
                            "Group by topic: " + if (on) "On" else "Off",
                            { Choices.groupedLive(context, !on) },
                            look = Look.OTHER,
                            below = null,
                        )
                    }
                }
                if (sorting == null) {
                    item(key = "sort:" + kind.key) {
                        FocusRow(
                            "Put " + kind.title + "'s categories in order",
                            {
                                sorting = kind.key
                                picked = null
                            },
                            look = Look.OTHER,
                            below =
                                if (Choices.order(context, kind.key).isEmpty()) "In the order your provider sends them"
                                else "In your own order",
                        )
                    }
                    item(key = "all:" + kind.key) {
                        FocusRow(
                            "Show all of " + kind.title,
                            { Choices.hidden(context, kind.key, emptySet()) },
                            look = Look.OTHER,
                        )
                    }
                    item(key = "none:" + kind.key) {
                        FocusRow(
                            "Hide all of " + kind.title,
                            { Choices.hidden(context, kind.key, kind.categories.mapTo(HashSet()) { it.id }) },
                            look = Look.OTHER,
                        )
                    }
                } else {
                    item(key = "reset:" + kind.key) {
                        FocusRow(
                            "Back to the order your provider sends",
                            {
                                Choices.order(context, kind.key, emptyList())
                                picked = null
                            },
                            look = Look.OTHER,
                        )
                    }
                }
                itemsIndexed(kind.categories, key = { _, c -> kind.key + ":" + c.id }) { i, category ->
                    val isOff = category.id in off
                    if (sorting == kind.key) {
                        val isPicked = picked == category.id
                        FocusRow(
                            (if (isPicked) "↕  " else "") + category.name,
                            {
                                when {
                                    picked == null -> picked = category.id
                                    picked == category.id -> picked = null
                                    // Phone: tapping another category puts the picked one there.
                                    else -> {
                                        moveTo(kind, i)
                                        picked = null
                                    }
                                }
                            },
                            if (i == 0) Modifier.focusRequester(firstOfSort) else Modifier,
                            chosen = isPicked,
                        )
                    } else {
                        FocusRow(
                            (if (isOff) "✗  " else "✓  ") +
                                category.name +
                                " · " +
                                (kind.counts[category.id] ?: 0) +
                                if (isOff) " · hidden" else "",
                            { Choices.hidden(context, kind.key, if (isOff) off - category.id else off + category.id) },
                        )
                    }
                }
            }
            // Channels hidden one by one in Live TV: each can be brought back, or all at once.
            if (sorting == null) {
                val hiddenIds = HiddenChannels.all(context)
                val hiddenNames = library.channels.filter { it.id in hiddenIds }.groupBy { it.name }
                val hiddenOpen = Folds.isOpen("Categories|hidden")
                item(key = "h:channels") {
                    FocusRow(
                        "Hidden channels",
                        { Folds.flip("Categories|hidden") },
                        look = Look.OTHER,
                        arrow = hiddenOpen,
                        bold = true,
                        fill = Looks.faint2,
                        below = hiddenNames.size.toString() + " hidden" + if (hiddenOpen) " · OK to close" else "",
                    )
                }
                if (!hiddenOpen) Unit
                else if (hiddenNames.isEmpty()) {
                    item(key = "none:channels") {
                        Note(
                            if (phone) "None. Press and hold a channel in Live TV to hide it."
                            else "None. Hold OK on a channel in Live TV to hide it."
                        )
                    }
                } else {
                    item(key = "all:channels") {
                        FocusRow(
                            "Show all hidden channels again",
                            { HiddenChannels.show(context, hiddenIds) },
                            look = Look.OTHER,
                        )
                    }
                    hiddenNames.entries
                        .sortedBy { it.key.lowercase() }
                        .forEach { (name, list) ->
                            item(key = "ch:" + name) {
                                FocusRow(
                                    "✗  " + name + " · hidden",
                                    { HiddenChannels.show(context, list.map { it.id }) },
                                )
                            }
                        }
                }
            }
        }
    }
}
