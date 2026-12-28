// v2026.12.26.3
package art.kquinn.kuetv

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Guide and catch-up

internal const val DAY_MS = 24L * 60 * 60 * 1000

internal const val CHOOSING_DAY = -1L

/**
 * TV Guide and Catch-up share one screen. Pick a channel (OK) and its page opens in place of the lists: the guide shows
 * what is on now and next, and OK watches the channel; catch-up shows what has been on, newest first, under "Pick a
 * date and time", and OK plays from the start. Back returns to the channels.
 */
@Composable
internal fun Pane.ChannelGuide(
    library: Library,
    catchUp: Boolean,
    pick: ChannelPick,
    state: BrowseState,
    favs: Set<String>,
    resume: FocusRequester,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    favourites: Favourites? = null,
) {
    val account = library.account
    if (account == null) {
        Column(fill()) { Note("The guide and catch-up need a provider login, not just a playlist link.") }
        return
    }
    // One row for each channel, as in Live TV. Catch-up has every channel too: past programmes are shown from the
    // guide, and play in the channel's own app or from the provider, whichever has them.
    val channels = library.groups
    if (channels.isEmpty()) {
        Column(fill()) {
            Note(
                if (catchUp) "Your provider marks no channel as having catch-up."
                else "Your provider listed no channels."
            )
        }
        return
    }
    val opened = pick.open
    if (opened != null) {
        // Watching from here plays the channel the same way Live TV does: best version first, moving down if it must.
        val watch =
            remember(opened.id) {
                library.groupOf[opened.id]?.let { livePlayable(it, account, library.serverAheadSec) }
                    ?: Playable(opened.name, opened.url)
            }
        val rowKey = "pick:" + (library.groupOf[opened.id]?.id ?: opened.id)
        ProgrammePage(opened, watch, rowKey, catchUp, account, library.serverAheadSec, pick, state, resume, onPlay)
        return
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Catch-up's categories are Live TV's: its topics (Sport, News, …) when Live TV is grouped, otherwise the
    // provider's own.
    val grouped = remember(Choices.changes) { Choices.groupedLive(context) }
    val index = library.liveIndex
    val categories =
        remember(library, channels, catchUp, grouped) {
            if (catchUp && grouped) index.topicCats
            else {
                val used = channels.flatMapTo(HashSet()) { g -> g.versions.map { it.channel.categoryId } }
                library.liveCategories.filter { it.id in used }
            }
        }
    // The guide's own Search, above its categories as in Live TV.
    val search =
        (if (catchUp) "Search catch-up" else "Search the guide") to
            {
                state.query = ""
                state.searchKind = "Live TV"
                state.section = Section.SEARCH
            }
    Categories(categories, pick.category, pick.categoryList, search = search) {
        if (it != pick.category) {
            pick.category = it
            scope.launch { pick.channelList.scrollToItem(0) }
        }
    }
    val shown =
        remember(channels, pick.category, favs, favourites?.order, ChannelOrder.changes) {
            val isFav: (ChannelGroup) -> Boolean = { g -> g.versions.any { Favourites.key(it.channel, true) in favs } }
            // In the order set in Live TV's Favourites.
            val rank: (ChannelGroup) -> Int = { g ->
                favourites?.rank(g.versions.map { Favourites.key(it.channel, true) }) ?: 0
            }
            when {
                pick.category == ALL -> channels
                pick.category == FAVOURITES -> channels.filter(isFav)
                pick.category.startsWith(Topics.PREFIX) ->
                    index.byTopic[pick.category.removePrefix(Topics.PREFIX)].orEmpty()
                else -> channels.filter { g -> g.versions.any { it.channel.categoryId == pick.category } }
            }.let { list ->
                // Favourites first, in that order, in every category; the rest as listed. Then as moved by hand, as in
                // Live TV.
                list
                    .partition(isFav)
                    .let { (fav, rest) -> fav.sortedBy(rank) + rest }
                    .let { l ->
                        if (pick.category == FAVOURITES) l
                        else ChannelOrder.apply(l, ChannelOrder.of(context, pick.category)) { it.id }
                    }
            }
        }
    LaunchedEffect(Unit) {
        if (!pick.justClosed) return@LaunchedEffect
        pick.justClosed = false
        withFrameNanos {}
        withFrameNanos {}
        runCatching { resume.requestFocus() }
    }
    /** Hold a channel's name, then ▲ ▼: moved in the guide and in Live TV alike. */
    var picked by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = picked != null) { picked = null }
    val moveTo: (Int) -> Unit = { to ->
        val from = shown.indexOfFirst { it.id == picked }
        if (from >= 0 && to in shown.indices && to != from) {
            if (pick.category == FAVOURITES)
                favourites?.putInOrder(
                    shown
                        .toMutableList()
                        .also { l -> l.add(to, l.removeAt(from)) }
                        .map { Favourites.key(it.versions[0].channel, true) }
                )
            else ChannelOrder.move(context, pick.category, shown.map { it.id }, from, to)
        }
    }
    /** Opens a channel's own page: its programmes one under another. */
    val openPage: (ChannelGroup) -> Unit = { channel ->
        state.resumeKey = "pick:" + channel.id
        pick.pickDay = null
        pick.openShow = null
        scope.launch { pick.programmeList.scrollToItem(0) }
        // The version asked about: for catch-up the best one the provider keeps, else the one that plays first.
        val version =
            (if (catchUp) channel.kept() ?: channel.versions.firstOrNull { it.channel.catchupDays > 0 }?.channel
            else null) ?: channel.versions[channel.start].channel
        pick.open = version.copy(name = channel.name)
    }
    if (!catchUp && !LocalPhone.current) {
        // On a TV the guide is a grid: channels down the side, the day running across.
        GuideGrid(library, account, shown, pick, state, favs, resume, onPlay, openPage, picked, { picked = it }, moveTo)
        return
    }
    Column(fill()) {
        Heading(
            if (picked != null)
                (if (LocalPhone.current) "Tap where it should go." else "▲ ▼ to move it, OK to put it down.")
            else if (catchUp) "Pick a channel to catch up on" else "Pick a channel to see its guide"
        )
        LazyColumn(
            Modifier.fillMaxSize().focusRestorer().movesPicked(picked, shown, pick.channelList, scope, moveTo),
            state = pick.channelList,
        ) {
            itemsIndexed(shown, key = { _, c -> c.id }) { i, channel ->
                val key = "pick:" + channel.id
                FocusRow(
                    (if (picked == channel.id) "↕ "
                    else if (channel.versions.any { Favourites.key(it.channel, true) in favs }) "★ " else "") +
                        channel.name,
                    {
                        if (picked == null) openPage(channel)
                        else {
                            if (picked != channel.id) moveTo(i)
                            picked = null
                        }
                    },
                    if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                    chosen = picked == channel.id,
                    onHold = if (picked == null) ({ picked = channel.id }) else null,
                    leading = { Logo(channel.logo) },
                    tag = channel.place,
                    below =
                        if (catchUp) null
                        else nowLine(account, channel.versions[channel.start].channel.id, channel.guideName),
                )
            }
        }
    }
}

/** A quarter of an hour, the step for record by time. */
internal const val QUARTER_MS = 15 * 60_000L

internal fun startOfDay(ms: Long): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = ms
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

/** A programme: when it is on, its title, and its description while the row is focused. */
@Composable
internal fun ProgrammeRow(
    whenText: String,
    title: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHold: (() -> Unit)? = null,
    /** Catch-up: the show's picture on the left (empty while it is being found). Null for none. */
    picture: String? = null,
    /** What it plays from, for its watched mark; empty for none. */
    playUrl: String = "",
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .focusRing(focused)
            .background(if (focused) Accent else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .press(onClick, onHold)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picture != null) {
            Box(Modifier.size(width = 128.dp, height = 72.dp).clip(RoundedCornerShape(8.dp)).background(Looks.faint)) {
                if (picture.isNotBlank())
                    AsyncImage(
                        model = picture,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                whenText,
                color = if (focused) Color.Black else Soft,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                title,
                color = if (focused) Color.Black else Ink,
                fontSize = Sizes.ROW,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (focused && description.isNotBlank()) {
                Text(
                    description,
                    color = Color.Black,
                    fontSize = 18.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (playUrl.isNotEmpty()) PlayedMark(playedOf(playUrl), Modifier.padding(start = 10.dp))
    }
}

/**
 * A channel ready for the player: every version behind it, the one to start on, where to ask what is on, and, when the
 * provider keeps one of its versions for catch-up, how to play the programme on now from its start.
 */
internal fun livePlayable(group: ChannelGroup, account: Account?, serverAheadSec: Int = 0): Playable {
    val first = group.versions[group.start].channel
    // An add-on's TV channel: played through the add-ons.
    if (first.url.startsWith(AddOns.TV)) return AddOns.tvPlayable(group.name, first.url, AddOns.lang)
    // From the start of the programme on now, from the copy the provider keeps of that country's version.
    val fromStart: (String) -> ((Programme) -> Playable)? = { place ->
        group
            .kept(place)
            ?.let { k -> Combined.accountFor(account, k.id)?.let { a -> k to a } }
            ?.let { (k, a) -> { programme -> catchupPlayable(group.name, a, k.id, programme, serverAheadSec) } }
    }
    return Playable(
        group.name,
        first.url,
        group.versions.map { v ->
            Stream(
                v.label,
                v.channel.url,
                place = v.place,
                from = v.channel.name + ", " + ChannelLists.byChannel[v.channel.id].orEmpty(),
                elsewhere =
                    if (v.place == group.place || v.place.isEmpty()) null
                    else
                        Elsewhere(
                            Combined.accountFor(account, v.channel.id)?.let { a ->
                                { NowNext.get(a, v.channel.id, group.guideName(v)) }
                            },
                            fromStart(v.place),
                        ),
            )
        },
        group.start,
        guide = Combined.accountFor(account, first.id)?.let { a -> { NowNext.get(a, first.id, group.guideName) } },
        fromStart = fromStart(group.place),
        kind = ChannelLists.byChannel[group.id].orEmpty(),
    )
}

/**
 * A programme played through catch-up. Once it ends, the programme that followed it on the channel plays on, if that
 * one has finished airing too; one still on air is left, as the provider can't give all of it yet.
 */
internal fun catchupPlayable(
    channelName: String,
    account: Account,
    channelId: String,
    programme: Programme,
    serverAheadSec: Int,
): Playable =
    Playable(
        channelName + " · " + programme.title.ifBlank { "No title" },
        // The provider's archive goes by its own times, before any move made to the guide in Settings.
        Provider.catchupUrl(
            account,
            channelId,
            GuideOffset.ms.let { off ->
                if (off == 0L) programme
                else programme.copy(startMs = programme.startMs - off, stopMs = programme.stopMs - off)
            },
            serverAheadSec,
        ),
        airedFromMs = programme.startMs,
        kind = ChannelLists.byChannel[channelId].orEmpty(),
        then = {
            val listing = NowNext.get(account, channelId)
            val next =
                listing
                    .filter { it.startMs >= programme.stopMs - 60_000 && it.startMs > programme.startMs }
                    .minByOrNull { it.startMs }
            if (next == null || next.stopMs > System.currentTimeMillis()) null
            else catchupPlayable(channelName, account, channelId, next, serverAheadSec)
        },
    )

/**
 * What is on a channel now and next, for the line under its name in a list; null until it is known, and when the
 * provider has no guide for it. A row has to stay on screen for half a second before it asks, so rows that are only
 * passing by while the list is scrolled don't.
 */
@Composable
internal fun nowLine(primary: Account?, channelId: String, name: String = ""): String? {
    val account = Combined.accountFor(primary, channelId)
    // With no provider login, only the free guides can say what is on.
    if (account == null)
        return remember(channelId, FreeGuides.changes) {
            NowNext.line(FreeGuides.lookup(name), System.currentTimeMillis())
        }
    val line by
        keyedState(channelId, { NowNext.cached(channelId)?.let { NowNext.line(it, System.currentTimeMillis()) } }) {
            if (value != null) return@keyedState
            delay(500)
            value =
                try {
                    NowNext.line(NowNext.get(account, channelId, name), System.currentTimeMillis())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
        }
    return line
}

// The guide as a grid

private const val GRID_DP_PER_MIN = 6

private const val GRID_EARLIER_MIN = 120

private const val GRID_SPAN_MIN = 26 * 60

/**
 * The TV Guide on a TV: channels down the left, the day running across, from two hours ago to a day ahead. Every row
 * moves sideways together, so a column is one moment on every channel. OK on what is on now watches it; on a later
 * programme sets it to record (and again takes that off); on an earlier one plays it from catch-up, where the provider
 * keeps it. OK on a channel's name opens its own page. The programme the remote is on is described underneath.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Pane.GuideGrid(
    library: Library,
    account: Account,
    shown: List<ChannelGroup>,
    pick: ChannelPick,
    state: BrowseState,
    favs: Set<String>,
    resume: FocusRequester,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    onOpen: (ChannelGroup) -> Unit,
    /** The channel picked up to move, picking one up or putting it down, and moving it to a place in the list. */
    picked: String? = null,
    onPick: (String?) -> Unit = {},
    moveTo: (Int) -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scale = LocalTextScale.current
    val opened = remember { System.currentTimeMillis() }
    // The day shown: 0 today, from two hours ago; another day from its midnight. Up to a week ahead.
    var day by remember { mutableIntStateOf(pick.guideDay) }
    var toNow by remember { mutableIntStateOf(0) }
    val start = remember(day) { guideStart(opened, day) }
    val end = start + GRID_SPAN_MIN * 60_000L
    val total = (GRID_SPAN_MIN * GRID_DP_PER_MIN).dp
    val across: (Long) -> Dp = { ms -> (ms / 60_000f * GRID_DP_PER_MIN).dp }
    val strip = rememberScrollState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(day, toNow) {
        pick.guideDay = day
        // Once the grid has been laid out (until then it can't be moved along): today opens on now, with a little
        // of what came before showing; another day at the same time of day.
        withFrameNanos {}
        withFrameNanos {}
        val target = if (day == 0) opened - start - 20 * 60_000L else (opened - midnightOf(opened, 0)) - 20 * 60_000L
        strip.scrollTo(with(density) { across(target.coerceAtLeast(0L)).roundToPx() })
    }
    val timed = remember(TimedStore.changes) { TimedStore.all(context) }
    val reminders = remember(Reminders.changes) { Reminders.all(context) }
    val linksNow = SeriesLinks.changes
    val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val time: (Long) -> String = { clock.format(Date(it)) }
    var about by remember { mutableStateOf<Pair<String, Programme>?>(null) }
    var menu by remember { mutableStateOf<Pair<String, List<Pair<String, () -> Unit>>>?>(null) }
    menu?.let { (t, o) -> OptionsBox(t, o) { menu = null } }
    // The channel row the remote is on: its picture plays in the top right corner.
    var onChannel by remember { mutableStateOf<ChannelGroup?>(null) }
    val playedNow = Watched.changes + Positions.changes
    val nameWidth = 230.dp * scale
    // The channel playing now: first in the guide, edged in yellow as in Live TV's list. Until the remote moves onto
    // something, the box along the top tells what is on it.
    val playingItem = LastLive.item
    val isPlaying: (ChannelGroup) -> Boolean = { g ->
        playingItem != null && (g.versions.any { it.channel.url == playingItem.url } || g.name == playingItem.name)
    }
    val rows =
        remember(shown, playingItem?.url, playingItem?.name, picked != null) {
            val at = shown.indexOfFirst(isPlaying)
            // While moving, the channels stand in their own order.
            if (at <= 0 || picked != null) shown else listOf(shown[at]) + shown.filterIndexed { i, _ -> i != at }
        }
    val playingGroup = rows.firstOrNull()?.takeIf(isPlaying)
    // On opening, and when another channel starts playing, the list starts at the top, where that channel now is.
    LaunchedEffect(playingItem?.url) { if (playingGroup != null) runCatching { pick.channelList.scrollToItem(0) } }
    val tell: (String) -> Unit = { kueToast(context, it) }

    Column(fill()) {
        // The standard guide layout: what the remote is on, described along the top, with the channel's picture in
        // the top right corner. The grid runs the full width of the screen underneath.
        Row(
            Modifier.fillMaxWidth().height(GUIDE_PICTURE_WIDTH * 9f / 16f + 41.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GuideDetails(
                about,
                onChannel ?: playingGroup ?: rows.firstOrNull(),
                account,
                time,
                Modifier.weight(1f).fillMaxHeight(),
            )
            // ▼ from the bar along the top is to the days, never onto the picture.
            val panels = LocalPanels.current
            PreviewPicture(
                onChannel,
                Modifier.width(GUIDE_PICTURE_WIDTH)
                    .focusProperties { canFocus = panels?.bar?.inside != true }
                    .testTag("guide picture"),
            )
        }
        Spacer(Modifier.height(8.dp))
        // Jump to now, and the days: yesterday (for catch-up) to six days ahead. Coming to them lands on the day shown.
        val dayShown = remember { FocusRequester() }
        Row(
            Modifier.focusProperties {
                    onEnter = { if (requestedFocusDirection != FocusDirection.Left) dayShown.take() }
                }
                .focusGroup()
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GuideChip("Jump to now", false) {
                day = 0
                toNow++
            }
            for (d in GUIDE_DAYS) Box(if (d == day) Modifier.focusRequester(dayShown) else Modifier) {
                GuideChip(dayName(opened, d), d == day) { day = d }
            }
        }
        Row {
            // The day at the left edge of the grid, as it moves sideways: Today, Tomorrow, or the day's name.
            val leftMs = start + (with(density) { strip.value.toDp() }.value / GRID_DP_PER_MIN * 60_000L).toLong()
            val dayOf: (Long) -> Long = { ms -> (ms + TimeZone.getDefault().getOffset(ms)) / DAY_MS }
            val day =
                when (dayOf(leftMs) - dayOf(opened)) {
                    0L -> "Today"
                    1L -> "Tomorrow"
                    -1L -> "Yesterday"
                    else -> SimpleDateFormat("EEEE", Locale.UK).format(Date(leftMs))
                }
            Text(
                day,
                color = Soft,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.width(nameWidth).padding(start = 8.dp),
            )
            Box(Modifier.weight(1f).horizontalScroll(strip, enabled = false)) {
                Row(Modifier.width(total)) {
                    for (i in 0 until GRID_SPAN_MIN / 30) {
                        Text(
                            time(start + i * 30 * 60_000L),
                            color = Soft,
                            fontSize = 16.sp,
                            maxLines = 1,
                            modifier = Modifier.width((30 * GRID_DP_PER_MIN).dp).padding(start = 8.dp),
                        )
                    }
                }
            }
        }
        val steps = remember(pick.channelList) { GuideSteps(pick.channelList) }
        steps.ids = remember(rows) { rows.map { it.id } }
        LazyColumn(
            Modifier.weight(1f)
                .fillMaxWidth()
                .testTag("guide grid")
                .movesPicked(picked, rows, pick.channelList, scope, moveTo)
                .onPreviewKeyEvent { e ->
                    // What is on now, or on another day whatever is at the left of the guide.
                    val left = start + (with(density) { strip.value.toDp() }.value / GRID_DP_PER_MIN * 60_000L).toLong()
                    picked == null &&
                        e.type == KeyEventType.KeyDown &&
                        steps.press(e.key, if (day == 0) maxOf(left, System.currentTimeMillis()) else left)
                },
            state = pick.channelList,
        ) {
            itemsIndexed(rows, key = { _, c -> c.id }) { _, channel ->
                val first = channel.versions[channel.start].channel
                // null while it is being asked for. A row asks only after staying on screen for half a second.
                val guide by
                    keyedState(first.id, { NowNext.cached(first.id) }) {
                        if (value != null) return@keyedState
                        delay(500)
                        value =
                            try {
                                NowNext.get(account, first.id, channel.guideName)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                emptyList()
                            }
                    }
                Row(Modifier.fillMaxWidth().height(62.dp * scale)) {
                    val nameKey = "pick:" + channel.id
                    val spot = steps.row(channel.id)
                    GridCell(
                        (if (picked == channel.id) "↕ "
                        else if (channel.versions.any { Favourites.key(it.channel, true) in favs }) "★ " else "") +
                            channel.name,
                        "",
                        nameWidth,
                        false,
                        { if (picked != null) onPick(null) else onOpen(channel) },
                        {
                            about = null
                            onChannel = channel
                            steps.landedOnName(channel.id)
                        },
                        Modifier.focusRequester(spot.name)
                            .then(if (nameKey == state.resumeKey) Modifier.focusRequester(resume) else Modifier),
                        logo = channel.logo,
                        tag = channel.place,
                        playing = isPlaying(channel) || picked == channel.id,
                        onHold =
                            if (picked == null)
                                ({
                                    onPick(channel.id)
                                    tell("▲ ▼ to move it, OK to put it down.")
                                })
                            else null,
                    )
                    CompositionLocalProvider(LocalBringIntoViewSpec provides GuideStays) {
                        Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(strip)) {
                            Row(Modifier.width(total).fillMaxHeight()) {
                                val listing = guide?.filter { it.stopMs > start && it.startMs < end }
                                if (listing == null || listing.isEmpty()) {
                                    Text(
                                        if (listing == null) "…" else "No guide for this channel",
                                        color = Soft,
                                        fontSize = 16.sp,
                                        modifier =
                                            Modifier.padding(
                                                start = across(opened - start - 15 * 60_000L),
                                                top = 16.dp,
                                            ),
                                    )
                                } else {
                                    // Each programme with a place in the row, and from when to when it is drawn.
                                    val drawn = ArrayList<Triple<Programme, Long, Long>>()
                                    var upTo = start
                                    for (programme in listing) {
                                        val from = maxOf(programme.startMs, upTo)
                                        val to = minOf(programme.stopMs, end)
                                        if (to <= from) continue
                                        drawn += Triple(programme, from, to)
                                        upTo = to
                                    }
                                    val cells = spot.show(drawn.map { it.second to it.third })
                                    var at = start
                                    drawn.forEachIndexed { n, (programme, from, to) ->
                                        if (from > at) Spacer(Modifier.width(across(from - at)))
                                        at = to
                                        val key = "cell:" + channel.id + ":" + programme.startMs
                                        val plan =
                                            Timed.make(
                                                    channel.name,
                                                    programme.title.ifBlank { "Programme" },
                                                    first.url,
                                                    programme.startMs,
                                                    programme.stopMs,
                                                )
                                                .copy(about = programme.description.take(600))
                                        val set = timed.any { Timed.sameShowing(it, channel.name, programme.startMs) }
                                        val onNow = programme.startMs <= opened && programme.stopMs > opened
                                        val recording = onNow && recordingNow(channel.name, programme.startMs)
                                        val watchNow = {
                                            onPlay(
                                                listOf(livePlayable(channel, account, library.serverAheadSec)),
                                                0,
                                                true,
                                                key,
                                            )
                                        }
                                        val nowMenu = {
                                            menu =
                                                programme.title to
                                                    nowChoices(context, plan, first.id, watchNow) { u ->
                                                        onPlay(listOf(Playable(programme.title, u)), 0, false, key)
                                                    }
                                        }
                                        val remind =
                                            Reminder.make(
                                                first.id,
                                                channel.name,
                                                programme.title.ifBlank { "Programme" },
                                                programme.startMs,
                                                programme.stopMs,
                                            )
                                        val reminded = reminders.any { it.id == remind.id }
                                        val every =
                                            linksNow >= 0 && SeriesLinks.has(context, channel.name, programme.title)
                                        GridCell(
                                            (if (every) "●● " else if (set || recording) "● " else "") +
                                                (if (reminded) "◆ " else "") +
                                                programme.title.ifBlank { "No title" },
                                            time(programme.startMs) +
                                                (if (recording) " · ● Recording" else "") +
                                                pastMark(
                                                    context,
                                                    channel,
                                                    programme,
                                                    account,
                                                    library.serverAheadSec,
                                                    playedNow,
                                                ),
                                            across(to - from),
                                            programme.startMs <= opened && programme.stopMs > opened,
                                            {
                                                val now = System.currentTimeMillis()
                                                val kept = channel.kept()
                                                when {
                                                    programme.startMs <= now && programme.stopMs > now ->
                                                        if (set || recording) nowMenu() else watchNow()
                                                    programme.startMs > now ->
                                                        menu =
                                                            programme.title to
                                                                laterChoices(
                                                                    context,
                                                                    plan,
                                                                    remind,
                                                                    time(programme.startMs),
                                                                    first.id,
                                                                )
                                                    // Recorded by KueTV: that plays, not the provider's copy.
                                                    CloudRecorder.recorded(channel.name, programme.startMs) != null ->
                                                        onPlay(
                                                            listOf(
                                                                Playable(
                                                                    programme.title,
                                                                    CloudRecorder.videoUrl(
                                                                        context,
                                                                        CloudRecorder.recorded(
                                                                            channel.name,
                                                                            programme.startMs,
                                                                        )!!,
                                                                    ),
                                                                )
                                                            ),
                                                            0,
                                                            false,
                                                            key,
                                                        )
                                                    kept == null ||
                                                        programme.startMs < now - kept.catchupDays * DAY_MS ->
                                                        tell("Your provider keeps no catch-up for this.")
                                                    else ->
                                                        onPlay(
                                                            listOf(
                                                                catchupPlayable(
                                                                    channel.name,
                                                                    account,
                                                                    kept.id,
                                                                    programme,
                                                                    library.serverAheadSec,
                                                                )
                                                            ),
                                                            0,
                                                            false,
                                                            key,
                                                        )
                                                }
                                            },
                                            {
                                                about = channel.name to programme
                                                onChannel = channel
                                                steps.landedOn(channel.id, cells[n])
                                            },
                                            Modifier.focusRequester(cells[n].focus)
                                                .then(
                                                    if (key == state.resumeKey) Modifier.focusRequester(resume)
                                                    else Modifier
                                                ),
                                            strip = strip,
                                            startsAt = with(density) { across(from - start).roundToPx() },
                                            onHold = if (onNow) nowMenu else null,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Beside a past programme's time: "● Recorded" by KueTV, or "↺ Provider" when the provider keeps it. */
private fun pastMark(
    context: Context,
    channel: ChannelGroup,
    p: Programme,
    account: Account,
    aheadSec: Int,
    /** Goes up as marks change, so the cells are drawn again. */
    @Suppress("UNUSED_PARAMETER") marks: Int,
): String {
    val now = System.currentTimeMillis()
    if (p.stopMs > now) return ""
    val seen: (String) -> String = { url ->
        Played.of(context, url).let {
            if (it.watched || it.part != null) " · " + (if (it.watched) "✓ " else "") + it.words else ""
        }
    }
    CloudRecorder.recorded(channel.name, p.startMs)?.let {
        return " · ● Recorded" + seen(CloudRecorder.videoUrl(context, it))
    }
    val kept = channel.kept() ?: return ""
    return if (p.startMs >= now - kept.catchupDays * DAY_MS)
        " · ↺ Provider" + seen(catchupPlayable(channel.name, account, kept.id, p, aheadSec).url)
    else ""
}

/** While a channel is picked up, ▲ ▼ move it and the list keeps it in view. */
private fun Modifier.movesPicked(
    picked: String?,
    rows: List<ChannelGroup>,
    list: LazyListState,
    scope: CoroutineScope,
    moveTo: (Int) -> Unit,
): Modifier =
    if (picked == null) this
    else
        onPreviewKeyEvent { e ->
            if (e.key == Key.DirectionLeft || e.key == Key.DirectionRight) return@onPreviewKeyEvent true
            if (e.key != Key.DirectionUp && e.key != Key.DirectionDown) return@onPreviewKeyEvent false
            if (e.type == KeyEventType.KeyDown) {
                val to = rows.indexOfFirst { it.id == picked } + if (e.key == Key.DirectionUp) -1 else 1
                if (to in rows.indices) {
                    moveTo(to)
                    val seen = list.layoutInfo.visibleItemsInfo
                    if ((seen.firstOrNull()?.index ?: 0) >= to || (seen.lastOrNull()?.index ?: 0) <= to)
                        scope.launch { list.scrollToItem((to - 2).coerceAtLeast(0)) }
                }
            }
            true
        }

/** The days the TV Guide offers, from today: yesterday, for catch-up, to six days ahead. */
private val GUIDE_DAYS = -1..6

/**
 * Where the TV Guide's grid starts for [day] (0 today): today two hours before now, on the half hour; another day at
 * its midnight.
 */
internal fun guideStart(now: Long, day: Int): Long =
    if (day == 0) now - now % (30 * 60_000L) - GRID_EARLIER_MIN * 60_000L else midnightOf(now, day)

/** Midnight at the start of the day [day] days from the one [now] is in, on this device's clock. */
internal fun midnightOf(now: Long, day: Int): Long {
    return Calendar.getInstance()
        .apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, day)
        }
        .timeInMillis
}

/** "Yesterday", "Today", "Tomorrow", or "Fri 20". */
internal fun dayName(now: Long, day: Int): String =
    when (day) {
        -1 -> "Yesterday"
        0 -> "Today"
        1 -> "Tomorrow"
        else -> SimpleDateFormat("EEE d", Locale.UK).format(Date(midnightOf(now, day)))
    }

/** A small button above the TV Guide's grid: a day, or Jump to now. */
@Composable
internal fun GuideChip(text: String, chosen: Boolean, onClick: () -> Unit) {
    val phone = LocalPhone.current
    var focused by remember { mutableStateOf(false) }
    // The Kue second row: chosen is dark with yellow words, the rest an outline; the one the remote is on is yellow
    // with black words.
    val raised = if (Looks.theme == 0) Color(0xFF263A63) else Panel
    Text(
        text,
        color = if (focused) Color.Black else if (chosen) AccentInk else Soft,
        fontSize = if (phone) 13.sp else 16.sp,
        fontWeight = if (focused || chosen) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        modifier =
            Modifier.clip(RoundedCornerShape(16.dp))
                .focusRing(focused, RoundedCornerShape(16.dp))
                .then(if (!focused && !chosen) Modifier.border(1.dp, raised, RoundedCornerShape(16.dp)) else Modifier)
                .background(if (focused) Accent else if (chosen) raised else Color.Transparent)
                .onFocusChanged { focused = it.isFocused }
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = if (phone) 6.dp else 4.dp),
    )
}

/** The width of the picture in the TV Guide's top right corner. */
private val GUIDE_PICTURE_WIDTH = 256.dp

/**
 * Along the top of the TV Guide: the programme the remote is on, in full. On a channel's name: what is on that channel
 * now and next. The keys' meanings sit underneath, on one line.
 */
@Composable
private fun GuideDetails(
    about: Pair<String, Programme>?,
    channel: ChannelGroup?,
    account: Account,
    time: (Long) -> String,
    modifier: Modifier,
) {
    Column(modifier) {
        val panel = Modifier.fillMaxWidth().weight(1f)
        when {
            about != null -> {
                val (name, programme) = about
                Column(
                    panel.background(Panel, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        name,
                        color = Soft,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        time(programme.startMs) + " to " + time(programme.stopMs),
                        color = AccentInk,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        programme.title.ifBlank { "No title" },
                        color = Ink,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (programme.description.isNotBlank()) {
                        Text(
                            programme.description,
                            color = Soft,
                            fontSize = 16.sp,
                            lineHeight = 1.25.em,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(top = 2.dp),
                        )
                    }
                }
            }
            channel != null -> ProgrammeDetails(channel, account, panel)
            else ->
                Box(panel.background(Panel, RoundedCornerShape(12.dp)).padding(16.dp)) {
                    Text("Move onto a programme to see what it is about.", color = Soft, fontSize = 18.sp)
                }
        }
        Text(
            "OK to watch, or to record what is on later",
            color = Soft,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp, top = 4.dp),
        )
    }
}

/** One box in the guide's grid: a channel's name, or a programme as wide as it is long. */
@Composable
private fun GridCell(
    title: String,
    sub: String,
    width: Dp,
    onNow: Boolean,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    logo: String? = null,
    strip: ScrollState? = null,
    startsAt: Int = 0,
    /** A channel's name, for the channel playing now: edged and named in yellow, as in Live TV's list. */
    playing: Boolean = false,
    /** Holding OK on a channel's name. */
    onHold: (() -> Unit)? = null,
    /** Whose version of the channel it is ("IRE"), after its name. */
    tag: String = "",
) {
    var focused by remember { mutableStateOf(false) }
    // A channel's name: its logo beside it.
    if (logo != null) {
        Row(
            modifier
                .width(width)
                .fillMaxHeight()
                .padding(1.dp)
                .clip(RoundedCornerShape(8.dp))
                .focusRing(focused, RoundedCornerShape(8.dp))
                .then(if (playing && !focused) Modifier.border(2.dp, Accent, RoundedCornerShape(8.dp)) else Modifier)
                .background(if (focused) Accent else if (playing) Accent.copy(alpha = 0.16f) else Panel)
                .onFocusChanged {
                    if (it.isFocused && !focused) onFocus()
                    focused = it.isFocused
                }
                .press(onClick, onHold)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Logo(logo)
            Text(
                title,
                color = if (focused) Color.Black else if (playing) Accent else Ink,
                fontSize = 16.sp,
                fontWeight = if (focused || playing) FontWeight.Bold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            PlaceTag(tag, focused, 12.sp)
        }
        return
    }
    Column(
        modifier
            .width(width)
            .fillMaxHeight()
            .padding(1.dp)
            .clip(RoundedCornerShape(8.dp))
            .focusRing(focused, RoundedCornerShape(8.dp))
            .background(
                if (focused) Brush.linearGradient(listOf(Accent, Accent))
                else if (onNow) LocalTone.current.now else Brush.linearGradient(listOf(Panel, Panel))
            )
            .onFocusChanged {
                if (it.isFocused && !focused) onFocus()
                focused = it.isFocused
            }
            .then(if (onHold == null) Modifier.clickable(onClick = onClick) else Modifier.press(onClick, onHold))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        // A programme that began before the left edge of the guide: its name slides along to stay in view.
        val keep = with(LocalDensity.current) { 70.dp.roundToPx() }
        Column(
            Modifier.layout { m, c ->
                val shift =
                    if (strip == null) 0 else (strip.value - startsAt).coerceIn(0, (c.maxWidth - keep).coerceAtLeast(0))
                val p = m.measure(c.copy(minWidth = 0, maxWidth = (c.maxWidth - shift).coerceAtLeast(0)))
                layout(c.maxWidth, p.height) { p.place(shift, 0) }
            }
        ) {
            Text(
                title,
                color = if (focused) Color.Black else Ink,
                fontSize = 18.sp,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (sub.isNotEmpty()) Text(sub, color = if (focused) Color.Black else Soft, fontSize = 14.sp, maxLines = 1)
        }
    }
}

/**
 * What is on a channel, as far as is known: the provider's guide, or with no login the free guides. Null while it is
 * being found.
 */
@Composable
internal fun guideFor(primary: Account?, channelId: String, name: String): List<Programme>? {
    val account = Combined.accountFor(primary, channelId)
    if (account == null) return remember(channelId, FreeGuides.changes) { FreeGuides.lookup(name) }
    val guide by
        keyedState(channelId, { NowNext.cached(channelId) }) {
            if (value != null) return@keyedState
            delay(500)
            value =
                try {
                    NowNext.get(account, channelId, name)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
        }
    return guide
}
