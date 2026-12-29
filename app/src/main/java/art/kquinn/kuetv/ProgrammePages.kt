// v2026.12.28
package art.kquinn.kuetv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request

@Composable
internal fun Pane.ProgrammePage(
    channel: Channel,
    watch: Playable,
    /** The channel's row in the list behind this page; closing the page lands back on it. */
    rowKey: String,
    catchUp: Boolean,
    account: Account,
    serverAheadSec: Int,
    pick: ChannelPick,
    state: BrowseState,
    resume: FocusRequester,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
) {
    val now = remember(channel.id) { System.currentTimeMillis() }
    val windowMs = channel.catchupDays * DAY_MS
    val dayText = remember { SimpleDateFormat("EEE d MMM", Locale.getDefault()) }
    val timeText = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val day: (Long) -> String = { dayText.format(Date(it)) }
    val time: (Long) -> String = { timeText.format(Date(it)) }
    val step = pick.pickDay
    // Record by time: a start and a length picked here, for a channel with no guide or a time the guide doesn't show.
    var byTime by remember(channel.id) { mutableStateOf(false) }
    var startAt by remember(channel.id) { mutableLongStateOf((now / QUARTER_MS + 1) * QUARTER_MS) }
    var lengthMin by remember(channel.id) { mutableIntStateOf(60) }

    BackHandler {
        when (step) {
            null -> {
                state.resumeKey = rowKey
                pick.justClosed = true
                pick.open = null
            }
            CHOOSING_DAY -> pick.pickDay = null
            else -> pick.pickDay = CHOOSING_DAY
        }
    }
    BackHandler(enabled = byTime) { byTime = false }

    // null while loading; a failure carries the sentence to show.
    val loaded by
        produceState<Result<List<Programme>>?>(pick.loaded[channel.id]?.let { Result.success(it) }, channel.id) {
            if (value != null) return@produceState
            value =
                withContext(Dispatchers.IO) {
                    try {
                        Result.success(Provider.guide(account, channel.id))
                    } catch (e: ProviderProblem) {
                        Result.failure(e)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Result.failure(ProviderProblem("Couldn't load the guide for this channel."))
                    }
                }
            value?.getOrNull()?.let { pick.loaded[channel.id] = it }
        }

    val first = remember { FocusRequester() }
    LaunchedEffect(loaded != null, step) {
        if (loaded == null) return@LaunchedEffect
        withFrameNanos {}
        withFrameNanos {}
        val back =
            step == null &&
                state.resumeKey?.startsWith("prog:") == true &&
                runCatching { resume.requestFocus() }.getOrDefault(false)
        if (!back) runCatching { first.requestFocus() }
    }

    val context = LocalContext.current
    val timed = remember(TimedStore.changes) { TimedStore.all(context) }
    val reminders = remember(Reminders.changes) { Reminders.all(context) }
    val linksNow = SeriesLinks.changes
    var menu by remember { mutableStateOf<Pair<String, List<Pair<String, () -> Unit>>>?>(null) }
    menu?.let { (t, o) -> OptionsBox(t, o) { menu = null } }
    // Catch-up: where a past programme plays. The channel's own app when it can open the programme, and the provider
    // when it keeps it, in the order set in Settings › Watching; failing both, the app on its home page.
    if (catchUp) LaunchedEffect(Unit) { RteCatchUp.load() }
    val appFirst = remember(Choices.changes) { Choices.catchUpAppFirst(context) }
    val app = remember(channel.name) { CatchUpApps.appFor(channel.name) }
    val rteNow = RteCatchUp.list
    val providerHas: (Programme) -> Boolean = { p -> channel.catchupDays > 0 && p.startMs >= now - windowMs }
    // Links and pictures found for this channel's shows (ITVX asks ITV's search), by show; filled in as they arrive.
    val found =
        remember(channel.id) {
            mutableStateMapOf<String, Pair<Pair<String, String>?, String>>()
        }
    val inApp: (Programme) -> Boolean = { p ->
        rteNow.size >= 0 &&
            (found[CatchUpApps.plain(p.title)]?.first ?: CatchUpApps.knownLink(channel.name, p.title)) != null
    }
    val scope = rememberCoroutineScope()
    // The show open on this page (catch-up): its showings, newest first. Back returns to the shows. Kept in [pick], so
    // coming back from watching one lands on the same show.
    val openShow = pick.openShow
    BackHandler(enabled = openShow != null && step == null && !byTime) { pick.openShow = null }
    val whereText: (Programme) -> String = { p ->
        val appName = app?.title?.substringBefore(" (").orEmpty()
        when {
            appFirst && inApp(p) -> "in " + appName
            providerHas(p) -> "from your provider"
            inApp(p) -> "in " + appName
            app != null -> "in " + appName + " (find it there)"
            else -> "not kept anywhere"
        }
    }
    val playPast: (Programme, String) -> Unit = { p, key ->
        scope.launch {
            val link = withContext(Dispatchers.IO) { CatchUpApps.programmeLink(channel.name, p.title) }
            val provider = {
                onPlay(listOf(catchupPlayable(channel.name, account, channel.id, p, serverAheadSec)), 0, false, key)
            }
            when {
                appFirst && link != null && CatchUpApps.open(context, link) -> Unit
                providerHas(p) -> provider()
                link != null && CatchUpApps.open(context, link) -> Unit
                app != null -> {
                    kueToast(
                        context,
                        "Opening " +
                            app.title.substringBefore(" (") +
                            ". Find \"" +
                            p.title.ifBlank { "the programme" } +
                            "\" there.",
                    )
                    withContext(Dispatchers.IO) { CatchUpApps.openApp(context, app) }
                }
                else -> kueToast(context, "Your provider doesn't keep this channel, and it has no app to watch it in.")
            }
        }
    }
    Column(fill()) {
        Heading(
            channel.name +
                when {
                    byTime -> " · record by time"
                    catchUp ->
                        " · catch-up" +
                            if (channel.catchupDays > 0) " · hold OK on one from your provider to save it to Recordings"
                            else ""
                    else -> " · guide"
                }
        )
        val result = loaded
        when {
            result == null ->
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentInk)
                }

            // Record by time: when it starts and how long for, then set.
            byTime -> {
                val earliest = (System.currentTimeMillis() / QUARTER_MS) * QUARTER_MS
                val lengthWords =
                    (if (lengthMin >= 60) (lengthMin / 60).toString() + " h" else "") +
                        (if (lengthMin % 60 != 0) " " + (lengthMin % 60) + " min" else "")
                LazyColumn(Modifier.fillMaxSize()) {
                    item(key = "start") {
                        FocusRow(
                            "Starts: " + day(startAt) + "  " + time(startAt),
                            { startAt += QUARTER_MS },
                            Modifier.focusRequester(first),
                            look = Look.OTHER,
                            onHold = { startAt = (startAt - QUARTER_MS).coerceAtLeast(earliest) },
                            below =
                                if (LocalPhone.current) "Tap 15 min later · press and hold 15 min earlier"
                                else "OK 15 min later · hold OK 15 min earlier",
                        )
                    }
                    item(key = "length") {
                        FocusRow(
                            "Lasts: " + lengthWords.trim(),
                            { lengthMin = (lengthMin + 15).coerceAtMost(6 * 60) },
                            look = Look.OTHER,
                            onHold = { lengthMin = (lengthMin - 15).coerceAtLeast(15) },
                            below =
                                if (LocalPhone.current) "Tap 15 min longer · press and hold 15 min shorter"
                                else "OK 15 min longer · hold OK 15 min shorter",
                        )
                    }
                    item(key = "set") {
                        FocusRow(
                            "● Set to record " + time(startAt) + " to " + time(startAt + lengthMin * 60_000L),
                            {
                                val plan =
                                    Timed.make(
                                        channel.name,
                                        "recorded by time",
                                        channel.url,
                                        startAt,
                                        startAt + lengthMin * 60_000L,
                                    )
                                TimedStore.add(context, plan)
                                kueToast(
                                    context,
                                    "Set to record " +
                                        channel.name +
                                        ", " +
                                        day(startAt) +
                                        " " +
                                        time(startAt) +
                                        " to " +
                                        time(plan.stopMs) +
                                        ". It's in Recordings.",
                                )
                                byTime = false
                            },
                        )
                    }
                }
            }

            // Choosing a day: today back to the oldest day the provider keeps.
            step == CHOOSING_DAY -> {
                val today = startOfDay(now)
                val days =
                    (0..channel.catchupDays)
                        .map { startOfDay(today - it * DAY_MS + DAY_MS / 2) }
                        .filter { it + DAY_MS > now - windowMs }
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(days) { i, start ->
                        val label =
                            when (i) {
                                0 -> "Today"
                                1 -> "Yesterday"
                                else -> day(start)
                            }
                        FocusRow(
                            label,
                            { pick.pickDay = start },
                            if (i == 0) Modifier.focusRequester(first) else Modifier,
                        )
                    }
                }
            }

            // Choosing a time on that day: every half hour that has already gone and is still kept, latest first.
            step != null -> {
                val slots =
                    (47 downTo 0)
                        .map { step + it * 30L * 60 * 1000 }
                        .filter { it < now - 60_000 && it >= now - windowMs }
                if (slots.isEmpty()) Note("Nothing is kept for that day.")
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(slots) { i, at ->
                        FocusRow(
                            day(at) + "  " + time(at),
                            {
                                val minutes = ((now - at) / 60_000).toInt().coerceIn(5, 240)
                                val url = Provider.catchupUrlAt(account, channel.id, at, minutes, serverAheadSec)
                                state.resumeKey = null
                                onPlay(
                                    listOf(Playable(channel.name + " · " + day(at) + " " + time(at), url)),
                                    0,
                                    false,
                                    "time:$at",
                                )
                            },
                            if (i == 0) Modifier.focusRequester(first) else Modifier,
                        )
                    }
                }
            }

            else -> {
                val all = result.getOrNull()
                val rows =
                    when {
                        all == null -> emptyList()
                        // Every past programme in the guide, kept by the provider or not (at most a week back).
                        catchUp ->
                            all.filter { it.startMs < now && it.startMs >= now - maxOf(windowMs, 7 * DAY_MS) }
                                .sortedByDescending { it.startMs }
                        else -> all.filter { it.stopMs > now }
                    }
                // Catch-up shows each show once, newest showing first, with its picture; OK on one with several
                // showings opens them, newest first.
                val groups =
                    remember(rows, catchUp) {
                        if (!catchUp) emptyList()
                        else rows.groupBy { CatchUpApps.plain(it.title).ifEmpty { "-" + it.startMs } }.values.toList()
                    }
                LaunchedEffect(groups) {
                    for (g in groups) {
                        val t = g.first().title
                        val k = CatchUpApps.plain(t)
                        if (t.isBlank() || k in found) continue
                        val link =
                            withContext(Dispatchers.IO) {
                                runCatching { CatchUpApps.programmeLink(channel.name, t) }.getOrNull()
                            }
                        val pic =
                            withContext(Dispatchers.IO) {
                                runCatching { CatchUpApps.picture(channel.name, t) }.getOrDefault("")
                            }
                        found[k] = link to pic
                    }
                }
                val openGroup = openShow?.let { o -> groups.firstOrNull { CatchUpApps.plain(it.first().title) == o } }
                // What the list shows: every programme (the guide), each show once (catch-up), or one show's showings.
                val listed: List<Pair<Programme, List<Programme>?>> =
                    when {
                        !catchUp -> rows.map { it to null }
                        openGroup != null -> openGroup.map { it to null }
                        else -> groups.map { g -> g.first() to g.takeIf { it.size > 1 } }
                    }
                // Opening or closing a show puts the remote on the top row (not when coming back from the player).
                var openedBefore by remember(channel.id) { mutableStateOf(openShow) }
                LaunchedEffect(openShow) {
                    if (openedBefore == openShow) return@LaunchedEffect
                    openedBefore = openShow
                    withFrameNanos {}
                    runCatching { pick.programmeList.scrollToItem(0) }
                    withFrameNanos {}
                    runCatching { first.requestFocus() }
                }
                val pictureOf: (Programme) -> String? = { p ->
                    if (!catchUp) null else found[CatchUpApps.plain(p.title)]?.second.orEmpty()
                }
                val lead =
                    if (catchUp && openGroup == null && channel.catchupDays > 0) 1 else if (openGroup != null) 1 else 0
                LazyColumn(Modifier.fillMaxSize(), state = pick.programmeList) {
                    // One show open: its name, and the show itself in its app when there is a link.
                    if (openGroup != null)
                        item(key = "show") {
                            val t = openGroup.first().title
                            val link = found[CatchUpApps.plain(t)]?.first
                            FocusRow(
                                if (link != null)
                                    "Open " + t + " in " + (app?.title?.substringBefore(" (") ?: "its app")
                                else t + " · " + openGroup.size + " showings",
                                {
                                    if (link != null && !CatchUpApps.open(context, link))
                                        kueToast(context, "Couldn't open " + (app?.title ?: "the app") + ".")
                                },
                                Modifier.focusRequester(first),
                                look = Look.OTHER,
                                below =
                                    if (link != null)
                                        openGroup.size.toString() + " showings below · Back for all the shows"
                                    else "Back for all the shows",
                            )
                        }
                    // Picking a time needs the provider's own catch-up.
                    if (catchUp && openGroup == null && channel.catchupDays > 0)
                        item(key = "pick") {
                            FocusRow(
                                "Pick a date and time",
                                { pick.pickDay = CHOOSING_DAY },
                                Modifier.focusRequester(first),
                            )
                        }
                    if (!catchUp)
                        item(key = "bytime") {
                            FocusRow(
                                "● Record by time",
                                {
                                    startAt = maxOf(startAt, (System.currentTimeMillis() / QUARTER_MS + 1) * QUARTER_MS)
                                    byTime = true
                                },
                                look = Look.OTHER,
                                below = "Pick when it starts and how long it lasts",
                            )
                        }
                    if (all == null)
                        item(key = "problem") {
                            Note(result.exceptionOrNull()?.message ?: "Couldn't load the guide for this channel.")
                        }
                    else if (rows.isEmpty())
                        item(key = "none") {
                            Note(
                                if (!catchUp) "Your provider sent no guide for this channel."
                                else if (channel.catchupDays > 0)
                                    "Your provider sent no past programmes for this channel. Pick a date and time instead."
                                else "The guide has no past programmes for this channel."
                            )
                        }
                    if (!catchUp && rows.isEmpty())
                        item(key = "watch") {
                            FocusRow(
                                "Watch " + channel.name,
                                { onPlay(listOf(watch), 0, true, rowKey) },
                                Modifier.focusRequester(first),
                            )
                        }
                    itemsIndexed(listed, key = { _, (p, _) -> p.startMs }) { i, (programme, group) ->
                        val key = "prog:" + programme.startMs
                        val onNow = programme.startMs <= now && programme.stopMs > now
                        val later = !catchUp && programme.startMs > System.currentTimeMillis()
                        val plan =
                            Timed.make(
                                    channel.name,
                                    programme.title.ifBlank { "Programme" },
                                    channel.url,
                                    programme.startMs,
                                    programme.stopMs,
                                )
                                .copy(about = programme.description.take(600))
                        val set = timed.any { Timed.sameShowing(it, channel.name, programme.startMs) }
                        val remind =
                            Reminder.make(
                                channel.id,
                                channel.name,
                                programme.title.ifBlank { "Programme" },
                                programme.startMs,
                                programme.stopMs,
                            )
                        val reminded = reminders.any { it.id == remind.id }
                        val save = {
                            val p =
                                catchupPlayable(
                                    channel.name,
                                    account,
                                    channel.id,
                                    programme,
                                    serverAheadSec,
                                )
                            TimedStore.add(
                                context,
                                Timed.whole(
                                    channel.name,
                                    programme.title.ifBlank { "Programme" },
                                    p.url,
                                    programme.startMs,
                                    programme.stopMs - programme.startMs,
                                    System.currentTimeMillis(),
                                ),
                            )
                            kueToast(
                                context,
                                "Saving \"" +
                                    programme.title.ifBlank { "this programme" } +
                                    "\" to Recordings. It carries on with the app closed.",
                            )
                        }
                        ProgrammeRow(
                            whenText =
                                if (group != null)
                                    group.size.toString() +
                                        " showings · latest " +
                                        day(programme.startMs) +
                                        " " +
                                        time(programme.startMs) +
                                        " · " +
                                        whereText(programme)
                                else
                                    (if (onNow && recordingNow(channel.name, programme.startMs)) "● Recording now · "
                                    else if (linksNow >= 0 && SeriesLinks.has(context, channel.name, programme.title))
                                        "●● Every showing · "
                                    else if (set) "● Will record · " else "") +
                                        (if (reminded) "◆ Reminder · " else "") +
                                        (if (onNow) "Now · " else day(programme.startMs) + " · ") +
                                        time(programme.startMs) +
                                        " to " +
                                        time(programme.stopMs) +
                                        (if (catchUp) " · " + whereText(programme) else ""),
                            title =
                                (if (
                                    catchUp &&
                                        group == null &&
                                        CloudRecorder.recorded(channel.name, programme.startMs) != null
                                )
                                    "● "
                                else "") + programme.title.ifBlank { "No title" },
                            description = programme.description,
                            picture = pictureOf(programme),
                            playUrl =
                                if (!catchUp || group != null || !providerHas(programme)) ""
                                else
                                    remember(programme.startMs) {
                                        catchupPlayable(channel.name, account, channel.id, programme, serverAheadSec)
                                            .url
                                    },
                            onClick = {
                                if (group != null) {
                                    pick.openShow = CatchUpApps.plain(programme.title)
                                } else if (catchUp) {
                                    playPast(programme, key)
                                } else if (later) {
                                    menu =
                                        programme.title to
                                            laterChoices(
                                                context,
                                                plan,
                                                remind,
                                                day(programme.startMs) + " " + time(programme.startMs),
                                                channel.id,
                                            )
                                } else if (onNow && (set || recordingNow(channel.name, programme.startMs))) {
                                    menu =
                                        programme.title to
                                            nowChoices(
                                                context,
                                                plan,
                                                channel.id,
                                                { onPlay(listOf(watch), 0, true, key) },
                                            ) { u ->
                                                onPlay(listOf(Playable(programme.title, u)), 0, false, key)
                                            }
                                } else {
                                    onPlay(listOf(watch), 0, true, key)
                                }
                            },
                            modifier =
                                (if (i == 0 && lead == 0) Modifier.focusRequester(first) else Modifier).then(
                                    if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier
                                ),
                            // Catch-up: holding OK saves the whole programme to Recordings, without watching it. A
                            // phone offers to share it too.
                            onHold =
                                if (onNow && !catchUp)
                                    ({
                                        menu =
                                            programme.title to
                                                nowChoices(
                                                    context,
                                                    plan,
                                                    channel.id,
                                                    { onPlay(listOf(watch), 0, true, key) },
                                                ) { u ->
                                                    onPlay(listOf(Playable(programme.title, u)), 0, false, key)
                                                }
                                    })
                                else if (!catchUp || group != null) null
                                else if (LocalPhone.current)
                                    ({
                                        menu =
                                            programme.title to
                                                listOfNotNull(
                                                    if (providerHas(programme)) "Save to Recordings" to save else null,
                                                    "Share" to
                                                        {
                                                            Share.programme(
                                                                context,
                                                                channel.name,
                                                                programme.title,
                                                                programme.startMs,
                                                            )
                                                        },
                                                )
                                    })
                                else if (providerHas(programme)) save else null,
                        )
                    }
                }
            }
        }
    }
}

// Series

/**
 * Series: posters by category, like Films. OK on one opens its page in place of the posters: its episodes under a
 * heading for each season. OK plays an episode, and the next one follows when it ends. Back returns to the posters.
 */
@Composable
internal fun Pane.SeriesPane(
    library: Library,
    state: BrowseState,
    favourites: Favourites,
    resume: FocusRequester,
    finder: (String, String, Int?, Int?) -> (suspend () -> Search)?,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    catalogues: List<Catalogue>,
    catCategory: (Catalogue) -> Category,
) {
    val favs = favourites.keys
    val account = library.account
    val opened = state.openShow
    if (opened != null && (account != null || opened.id.startsWith(Catalogue.PREFIX))) {
        // Keyed by the series: Compose's produceState keeps its last value when its keys change, so a page opened from
        // "More like this" would show the words and pictures of the series before. A fresh page for each one.
        key(opened.id) { EpisodePage(opened, account, state, resume, finder, onPlay, library.shows, favourites) }
        return
    }
    if ((account == null || library.shows.isEmpty()) && catalogues.isEmpty()) {
        Column(fill()) {
            Note(
                if (account == null) "Series need a provider login, not just a playlist link."
                else "Your provider listed no series."
            )
        }
        return
    }
    val scope = rememberCoroutineScope()
    Categories(
        library.showCategories + catalogues.map(catCategory),
        state.showCategory,
        state.showCategoryList,
        search =
            "Search series" to
                {
                    state.query = ""
                    state.searchKind = "Series"
                    state.section = Section.SEARCH
                },
    ) {
        if (it != state.showCategory) {
            state.showCategory = it
            scope.launch { state.showGrid.scrollToItem(0) }
        }
    }
    val catalogue = catalogues.firstOrNull { it.key == state.showCategory }
    if (catalogue != null) {
        // A series from a catalogue opens its episodes the same way as one of the provider's.
        CatalogueGrid(
            catalogue,
            state,
            resume,
            { item, key ->
                state.resumeKey = key
                scope.launch { state.episodeList.scrollToItem(0) }
                state.openShow = catShow(item)
            },
            fill(),
        )
        return
    }
    val context = LocalContext.current
    val sort = remember(Listing.changes) { Listing.sort(context) }
    val category = state.showCategory
    KeepListed(
        state.showsListed,
        listOf(library.number, category, if (category == FAVOURITES) favs else null, sort),
        { it.id },
    ) {
        val inCategory =
            when (category) {
                ALL -> library.shows
                FAVOURITES -> library.favouriteShows(favs)
                else -> library.shows.filter { it.categoryId == category }
            }
        // The rating and year read once each, not at every comparison.
        val rated = inCategory.associate { it.id to ratingOf(it.about.rating) }
        val years = inCategory.associate { it.id to (it.about.year.take(4).toIntOrNull() ?: 0) }
        Listing.sorted(inCategory, sort, { it.name }, { it.added }, { rated[it.id] ?: 0f }, { years[it.id] ?: 0 })
    }
    val listed = state.showsListed.value
    val shown = listed?.items.orEmpty()
    // A series with an episode part way through: how far through that episode, as a bar on its poster.
    val partWay =
        remember(Positions.changes) {
            Positions.watching(context)
                .filter { it.lengthMs > 0 }
                .mapNotNull { w ->
                    w.name
                        .substringBefore(" · S", "")
                        .takeIf { it.isNotEmpty() }
                        ?.let { it to (w.positionMs.toFloat() / w.lengthMs).coerceIn(0f, 1f) }
                }
                .distinctBy { it.first }
                .toMap()
        }
    LaunchedEffect(Unit) {
        if (!state.showJustClosed) return@LaunchedEffect
        state.showJustClosed = false
        withFrameNanos {}
        withFrameNanos {}
        runCatching { resume.requestFocus() }
    }
    Column(fill()) {
        Heading((if (listed == null) "Series" else "${shown.size} series") + holdHint())
        val chips = remember { FocusRequester() }
        val posters = remember { FocusRequester() }
        ListingChips(watchedToo = false, chips) { posters.take() }
        // Until the remote is on a series in this list, the first one is told about, so the box is never empty.
        if (!LocalPhone.current) {
            val sh = state.onShow?.takeIf { listed?.has(it.id) == true } ?: shown.firstOrNull()
            StripWithTv(chips) {
                AboutStrip(
                    sh?.name,
                    sh?.about,
                    sh?.poster.orEmpty(),
                    sh?.let {
                        if (it.id.startsWith(Catalogue.PREFIX)) "series" to it.id.removePrefix(Catalogue.PREFIX)
                        else null
                    },
                )
            }
        }
        val steps = rememberGridSteps(state.showGrid, 5, shown.size, chips)
        RowsToTop {
            LazyVerticalGrid(
                columns = if (LocalPhone.current) GridCells.Adaptive(104.dp) else GridCells.Fixed(5),
                state = state.showGrid,
                modifier = Modifier.fillMaxSize().focusRequester(posters).steps(steps).focusRestorer(),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(shown, key = { _, it -> it.id }) { at, show ->
                    val key = "show:" + show.id
                    Poster(
                        show.name,
                        show.poster,
                        {
                            state.resumeKey = key
                            scope.launch { state.episodeList.scrollToItem(0) }
                            state.openShow = show
                        },
                        steps
                            .spot(at, show.id)
                            .then(if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier),
                        favourite = Favourites.key(show) in favs,
                        onHold = { favourites.toggle(Favourites.key(show)) },
                        onFocus = { state.onShow = show },
                        progress = partWay[show.name],
                        rating = ratingOf(show.about.rating),
                        lookup = "series",
                    )
                }
            }
        }
    }
}

@Composable
private fun Pane.EpisodePage(
    show: Show,
    account: Account?,
    state: BrowseState,
    resume: FocusRequester,
    finder: (String, String, Int?, Int?) -> (suspend () -> Search)?,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    /** The provider's series, so another series an actor was in opens the provider's own copy when it has one. */
    shows: List<Show> = emptyList(),
    /** For the star on the series' page. */
    favourites: Favourites? = null,
) {
    BackHandler { closeShowPage(state) }
    // Cast: who is in it (from TVmaze), then the other series one of them was in.
    val castContext = LocalContext.current
    var castAsked by remember(show.id) { mutableStateOf(false) }
    var castList by remember(show.id) { mutableStateOf<List<Credits.Role>?>(null) }
    var castPerson by remember(show.id) { mutableStateOf<Credits.Role?>(null) }
    // The asks are put back to nothing only after the answer comes, as on a film's page. Put back first, they would
    // stop the asking before TVmaze answers.
    LaunchedEffect(castAsked) {
        if (!castAsked) return@LaunchedEffect
        kueToast(castContext, "Asking TVmaze who is in it…", long = false)
        val imdb = if (show.id.startsWith(Catalogue.PREFIX)) show.id.removePrefix(Catalogue.PREFIX) else null
        val cast =
            withContext(Dispatchers.IO) {
                runCatching { Credits.seriesCast(show.name, imdb ?: AddOns.idFor("series", show.name)) }.getOrNull()
            }
        castAsked = false
        when {
            cast == null ->
                kueToast(castContext, "Couldn't reach TVmaze, where the cast is listed. Try again in a minute.")
            cast.isEmpty() -> kueToast(castContext, "TVmaze doesn't list the cast of " + show.name + ".")
            else -> castList = cast
        }
    }
    // The cast on its own sheet, with TVmaze's photos, and each person's other series on theirs.
    val castNow = castList
    val personNow = castPerson
    if (personNow != null) SeriesPersonSheet(personNow, show, shows, state) { castPerson = null }
    else if (castNow != null) SeriesCastSheet(show.name, castNow, onPerson = { castPerson = it }) { castList = null }

    val loaded by
        produceState<Result<List<Episode>>?>(state.loadedEpisodes[show.id]?.let { Result.success(it) }, show.id) {
            if (value != null) return@produceState
            value =
                withContext(Dispatchers.IO) {
                    try {
                        when {
                            // A series from a catalogue: its episodes come from the film index. When your provider has
                            // the same series, each
                            // episode it has plays from your provider; the add-ons are still asked first.
                            show.id.startsWith(Catalogue.PREFIX) -> {
                                val index = AddOns.episodes(show.id.removePrefix(Catalogue.PREFIX)).orEmpty()
                                // The same name and a year within two of it: by name alone, the provider's A Place in
                                // the Sun (the 2000 property
                                // show) was joined to an Italian drama of that name from 1996.
                                val twin =
                                    if (account == null) null
                                    else
                                        shows.firstOrNull {
                                            !it.id.startsWith(Catalogue.PREFIX) &&
                                                Credits.plain(it.name) == Credits.plain(show.name) &&
                                                closeYears(it.about.year, show.about.year)
                                        }
                                val own =
                                    if (twin == null || account == null) emptyList()
                                    else runCatching { Provider.episodes(account, twin.id) }.getOrDefault(emptyList())
                                if (twin != null)
                                    Report.note(
                                        "Series",
                                        show.name + ": your provider has it too, " + own.size + " episodes",
                                    )
                                val byNumber = own.associateBy { it.season to it.number }
                                val joined = index.map { e ->
                                    byNumber[e.season to e.number]?.let { o -> e.copy(url = o.url) } ?: e
                                }
                                val merged =
                                    joined +
                                        own.filter { o ->
                                            index.none { it.season == o.season && it.number == o.number }
                                        }
                                when {
                                    merged.isNotEmpty() ->
                                        Result.success(merged.sortedWith(compareBy({ it.season }, { it.number })))
                                    else ->
                                        Result.failure(
                                            ProviderProblem(
                                                "Couldn't load the episodes for this series. Check the internet and try again."
                                            )
                                        )
                                }
                            }
                            account == null ->
                                Result.failure(ProviderProblem("Couldn't load the episodes for this series."))
                            else -> {
                                // Your provider gives no episodes (some series it lists only point at streams): the
                                // film index's episodes for the same series, played from the add-ons.
                                val own = runCatching { Provider.episodes(account, show.id) }.getOrDefault(emptyList())
                                if (own.isNotEmpty()) Result.success(own)
                                else
                                    AddOns.seriesByName(show.name)
                                        ?.let { AddOns.episodes(it.id) }
                                        ?.takeIf { it.isNotEmpty() }
                                        ?.also {
                                            Report.note(
                                                "Series",
                                                show.name +
                                                    ": no episodes from the provider; " +
                                                    it.size +
                                                    " from the movie index",
                                            )
                                        }
                                        ?.let { Result.success(it) } ?: Result.success(own)
                            }
                        }
                    } catch (e: ProviderProblem) {
                        Result.failure(e)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        Result.failure(ProviderProblem("Couldn't load the episodes for this series."))
                    }
                }
            value?.getOrNull()?.let { state.loadedEpisodes[show.id] = it }
        }
    val first = remember { FocusRequester() }
    LaunchedEffect(loaded != null) {
        if (loaded == null) return@LaunchedEffect
        withFrameNanos {}
        withFrameNanos {}
        val back =
            state.resumeKey?.startsWith("episode:") == true && runCatching { resume.requestFocus() }.getOrDefault(false)
        if (!back) runCatching { first.requestFocus() }
    }

    // The series' own page: its wide picture across the top, its name, rating, what it is about and the buttons; under
    // them a row of episode pictures for each season, then more like it. Order, cast and downloading the next
    // episodes are under the "more" button.
    val context = LocalContext.current
    val result = loaded
    val episodes = result?.getOrNull().orEmpty()
    val watchedNow = Watched.changes
    val placesNow = Positions.changes
    val playables =
        remember(episodes, finder) {
            episodes.map {
                Playable(
                    show.name + " · S" + it.season + " E" + it.number,
                    it.url,
                    find = finder("series", show.name, it.season, it.number),
                    poster = show.poster,
                )
            }
        }
    val seriesPoster by
        produceState(show.poster, show.id) {
            if (value.isBlank()) value = withContext(Dispatchers.IO) { PosterLookup.poster("series", show.name) }
        }
    val indexPictures by
        produceState(emptyMap<Pair<Int, Int>, String>(), show.id, episodes) {
            if (episodes.any { it.image.isBlank() })
                value = withContext(Dispatchers.IO) { PosterLookup.episodePictures(show.name) }
        }
    // When no list has a picture for an episode, the series' own wide picture stands in, before its poster.
    val seriesWide by
        produceState("", show.id) {
            value =
                withContext(Dispatchers.IO) {
                    val url =
                        Backdrops.of(
                            "series",
                            show.name,
                            if (show.id.startsWith(Catalogue.PREFIX)) show.id.removePrefix(Catalogue.PREFIX) else null,
                        )
                    // Only a picture that is really there: an address with nothing behind it leaves a blank.
                    if (url.isBlank()) ""
                    else
                        runCatching {
                                Provider.http.newCall(Request.Builder().url(url).head().build()).execute().use {
                                    if (it.isSuccessful) url else ""
                                }
                            }
                            .getOrDefault("")
                }
        }
    val pictureOf: (Episode) -> String = { e ->
        e.image
            .ifBlank { indexPictures[e.season to e.number].orEmpty() }
            .ifBlank { seriesWide }
            .ifBlank { seriesPoster }
    }
    val newest = remember(Listing.changes, show.id) { EpisodeOrder.newestFirst(context, show.id) }
    // Seasons newest first or oldest first, as chosen for the series; the episodes in each in their own order.
    val seasons =
        remember(episodes, newest) {
            episodes.withIndex().groupBy { it.value.season }.toList().sortedBy { if (newest) -it.first else it.first }
        }
    // Play: the first episode not watched yet, in the series' own order; the first of all when every one is.
    val next =
        remember(episodes, watchedNow) {
            episodes.indexOfFirst { !Watched.isWatched(context, it.url) }.takeIf { it >= 0 } ?: 0
        }
    val isFavourite = favourites?.let { Favourites.key(show) in it.keys } == true
    // What can be done with it, all on the page itself, as on a film's page.
    val toFetch = episodes.filter { it.url.isNotBlank() && !Watched.isWatched(context, it.url) }.take(5)
    val places = state.showPlaces?.takeIf { it.first == show.id }?.second.orEmpty()
    // Play asks how when there is more than one way, as on a film's page: the next episode here, or the other places.
    var seriesChoosing by remember(show.id) { mutableStateOf(false) }
    if (seriesChoosing)
        OptionsBox(
            show.name,
            listOfNotNull(
                episodes.getOrNull(next)?.let { e ->
                    ("Play S" + e.season + " E" + e.number + " here") to
                        {
                            onPlay(playables, next, false, "episode:" + e.id)
                        }
                }
            ) + places.map { placeChoice(it.first) to it.second },
        ) {
            seriesChoosing = false
        }
    val imdb = if (show.id.startsWith(Catalogue.PREFIX)) show.id.removePrefix(Catalogue.PREFIX) else null
    val year = Regex("\\d{4}").find(show.about.year)?.value?.toIntOrNull() ?: yearInName(show.name)
    // Wikipedia's facts for the series, with its ratings first.
    val page =
        rememberFacts(
            show.id,
            imdb,
            show.name,
            year,
            series = true,
            shown = ratingOf(show.about.rating),
        )
    val facts = page.facts
    val alike by
        keyedState(show.id, { emptyList<Show>() }) {
            value =
                withContext(Dispatchers.Default) {
                    shows
                        .filter { it.categoryId == show.categoryId && it.id != show.id }
                        .sortedByDescending { ratingOf(it.about.rating) }
                        .take(24)
                }
        }
    TitlePage(
        name = show.name,
        badge = certificateIn(facts),
        scores = page.scores,
        about = show.about,
        type = "series",
        imdb = imdb,
        poster = seriesPoster,
        catalogue =
            if (show.id.startsWith(Catalogue.PREFIX)) "series" to show.id.removePrefix(Catalogue.PREFIX) else null,
        modifier = fill(),
        first = first,
        buttons = { focusFirst ->
            HeroButton(
                KueSettings.Icons.BACK,
                null,
                { closeShowPage(state) },
                if (episodes.isEmpty()) focusFirst else Modifier,
            )
            if (episodes.isNotEmpty()) {
                val e = episodes[next]
                val playNext = { onPlay(playables, next, false, "episode:" + e.id) }
                HeroButton(
                    KueSettings.Icons.PLAY,
                    "Play S" + e.season + " E" + e.number,
                    { if (places.isEmpty()) playNext() else seriesChoosing = true },
                    focusFirst,
                    main = true,
                )
            } else if (places.isNotEmpty())
                HeroButton(KueSettings.Icons.PLAY, "Play", { seriesChoosing = true }, focusFirst, main = true)
            val trailer = show.about.trailer
            if (!trailer.isNullOrBlank())
                HeroButton(
                    KueSettings.Icons.VIDEO,
                    "Trailer",
                    {
                        if (!openTrailer(context, trailer))
                            kueToast(context, "Nothing on this device can play YouTube trailers.")
                    },
                )
            if (favourites != null)
                HeroButton(
                    KueSettings.Icons.STAR,
                    null,
                    { favourites.toggle(Favourites.key(show)) },
                    filled = isFavourite,
                )
            HeroButton(KueSettings.Icons.ACCOUNT, "Cast", { castAsked = true })
        },
    ) {
        item(key = "actions") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
            ) {
                // Only with more than one season: it orders the seasons, so with one it changed nothing to see.
                if (seasons.size >= 2)
                    item(key = "order") {
                        KindChip("Seasons " + (if (newest) "newest first" else "oldest first"), false) {
                            EpisodeOrder.set(context, show.id, !newest)
                        }
                    }
                if (toFetch.isNotEmpty())
                    item(key = "download") {
                        KindChip(
                            "⬇ Download the next " + (if (toFetch.size == 1) "episode" else toFetch.size.toString()),
                            false,
                        ) {
                            val problems = toFetch.mapNotNull { e ->
                                Downloads.start(context, show.name + " · S" + e.season + " E" + e.number, e.url)
                            }
                            kueToast(
                                context,
                                if (problems.size == toFetch.size) problems.first()
                                else
                                    "Downloading " +
                                        (toFetch.size - problems.size) +
                                        " episodes, one after another. They will be in Recordings.",
                            )
                        }
                    }
                item(key = "share") {
                    KindChip("Share", false) { Share.title(context, show.name, year, imdb, series = true) }
                }
            }
        }
        when {
            result == null ->
                item(key = "loading") {
                    Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentInk)
                    }
                }
            result.getOrNull() == null ->
                item(key = "problem") {
                    Note(result.exceptionOrNull()?.message ?: "Couldn't load the episodes for this series.")
                }
            episodes.isEmpty() ->
                item(key = "none") {
                    Note(
                        if (show.id.startsWith(Catalogue.PREFIX)) "No episodes are listed for this series."
                        else "Your provider listed no episodes for this series."
                    )
                }
        }
        for ((season, list) in seasons) {
            item(key = "season:$season") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Season $season",
                        color = Ink,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                    )
                    val inOrder = if (newest) list.sortedByDescending { it.value.number } else list
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    ) {
                        items(inOrder, key = { it.value.id }) { (i, e) ->
                            val key = "episode:" + e.id
                            val watched = watchedNow >= 0 && Watched.isWatched(context, e.url)
                            EpisodeCard(
                                e,
                                pictureOf(e),
                                watched,
                                if (placesNow >= 0) Positions.progress(context, e.url) else null,
                                { onPlay(playables, i, false, key) },
                                {
                                    Watched.set(context, e.url, !watched)
                                    kueToast(
                                        context,
                                        if (watched) "Marked as not watched." else "Marked as watched.",
                                        long = false,
                                    )
                                },
                                if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                            )
                        }
                    }
                }
            }
        }
        if (alike.isNotEmpty())
            item(key = "alike") {
                AlikeRow(alike.map { Triple(it.name, it.poster, ratingOf(it.about.rating)) }, lookup = "series") { i ->
                    state.openShow = alike[i]
                }
            }
        factsItems(facts, "About the series") { state.personSheet = it }
    }
}

/** What is on a channel now (with the whole description, as far as there is room) and what is on next. */
@Composable
internal fun ProgrammeDetails(group: ChannelGroup, primary: Account?, modifier: Modifier) {
    val id = group.versions[group.start].channel.id
    val account = Combined.accountFor(primary, id)
    val guide by
        keyedState(id, { NowNext.cached(id) }) {
            if (value != null || account == null) return@keyedState
            value =
                try {
                    NowNext.get(account, id, group.guideName)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
        }
    val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val at = System.currentTimeMillis()
    val listing = guide.orEmpty()
    val onNow = listing.firstOrNull { it.startMs <= at && it.stopMs > at }
    val next = listing.firstOrNull { it.startMs >= (onNow?.stopMs ?: at) }
    Column(modifier.background(Panel, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
        // Whose details these are, so they can't be taken for another channel's.
        Text(
            group.shownName,
            color = Soft,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        when {
            account == null ->
                Text(
                    "Programme details need a login: server address, username and password.",
                    color = Soft,
                    fontSize = 18.sp,
                )
            guide == null -> Text("Finding what is on…", color = Soft, fontSize = 18.sp)
            onNow == null && next == null ->
                Text("No programme details for this channel.", color = Soft, fontSize = 18.sp)
        }
        if (onNow != null) {
            Text(
                "Now · " + clock.format(Date(onNow.startMs)) + " to " + clock.format(Date(onNow.stopMs)),
                color = AccentInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                onNow.title.ifBlank { "No title" },
                color = Ink,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (onNow.description.isNotBlank()) {
                // Too long for the space above the next programme: it scrolls up slowly by itself, waits, and starts
                // again.
                val scroll = remember(onNow.description) { ScrollState(0) }
                val density = LocalDensity.current
                LaunchedEffect(onNow.description, scroll.maxValue) {
                    while (scroll.maxValue > 0) {
                        delay(4_000)
                        val ms = (with(density) { scroll.maxValue.toDp().value } * 45).toInt().coerceAtLeast(1_000)
                        scroll.animateScrollTo(
                            scroll.maxValue,
                            tween(
                                ms,
                                easing = LinearEasing,
                            ),
                        )
                        delay(3_000)
                        scroll.scrollTo(0)
                    }
                }
                Box(Modifier.weight(1f, fill = false).padding(top = 4.dp).verticalScroll(scroll, enabled = false)) {
                    Text(onNow.description, color = Soft, fontSize = Sizes.ABOUT, lineHeight = Sizes.ABOUT * 1.3f)
                }
            }
        }
        if (next != null) {
            Text(
                "Next · " + clock.format(Date(next.startMs)) + " · " + next.title.ifBlank { "No title" },
                color = Ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            // A line or two about what is on next.
            if (next.description.isNotBlank())
                Text(
                    next.description,
                    color = Soft,
                    fontSize = 16.sp,
                    lineHeight = 1.25.em,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
        }
    }
}
