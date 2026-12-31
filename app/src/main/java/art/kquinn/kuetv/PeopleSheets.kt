// v2026.12.31
package art.kquinn.kuetv

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import art.kquinn.kuetv.TrText as Text
import coil3.compose.AsyncImage
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A person's photo, the size of a search result's poster. */
@Composable
internal fun PersonPhoto(photo: String, width: Dp = 52.dp, height: Dp = 78.dp) {
    val context = LocalContext.current
    Box(
        Modifier.size(width = width, height = height).clip(RoundedCornerShape(6.dp)).background(Looks.faint),
        contentAlignment = Alignment.Center,
    ) {
        if (photo.isNotBlank())
            AsyncImage(
                model = wikiPicture(context, photo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        else KueSettings.Icon(KueSettings.Icons.ACCOUNT, 26.dp, Soft, 1.8f)
    }
}

/**
 * A sheet over the screen, the app's page colour, with a handle at the top: pulled down, it closes. Back closes it too.
 * On the TV the remote moves through it as through any list; an OK still held from the press that opened it doesn't
 * count.
 */
@Composable
private fun Sheet(
    onClose: () -> Unit,
    header: @Composable ColumnScope.() -> Unit,
    body: LazyListScope.() -> Unit,
) {
    val phone = LocalPhone.current
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Grab {
            val armed = remember { booleanArrayOf(false) }
            var pulled by remember { mutableStateOf(0f) }
            val density = LocalDensity.current
            val far = with(density) { 110.dp.toPx() }
            Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.BottomCenter) {
                Column(
                    Modifier.then(
                            if (phone) Modifier.fillMaxWidth().fillMaxHeight(0.94f)
                            else Modifier.fillMaxHeight(0.92f).width(720.dp)
                        )
                        .graphicsLayer { translationY = pulled }
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(Page)
                        .onPreviewKeyEvent { e ->
                            if (armed[0]) return@onPreviewKeyEvent false
                            if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                                armed[0] = true
                                false
                            } else true
                        }
                ) {
                    // The top: the handle and the header. A drag down here moves the sheet; far enough, it closes.
                    Column(
                        Modifier.fillMaxWidth()
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragEnd = { if (pulled >= far) onClose() else pulled = 0f },
                                    onDragCancel = { pulled = 0f },
                                ) { _, by ->
                                    pulled = (pulled + by).coerceAtLeast(0f)
                                }
                            }
                            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp)
                    ) {
                        Box(
                            Modifier.align(Alignment.CenterHorizontally)
                                .size(width = 44.dp, height = 5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Soft.copy(alpha = 0.6f))
                        )
                        Spacer(Modifier.height(12.dp))
                        header()
                    }
                    LazyColumn(
                        Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        content = body,
                    )
                }
            }
        }
    }
}

/** A film's cast and director: each with their photo and what they are; OK opens their sheet. */
@Composable
internal fun CastSheet(title: String, people: AddOns.People, onPerson: (Credits.Person) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    val rows = remember(people) { people.cast.map { it to "Actor" } + people.directors.map { it to "Director" } }
    // Every one looked up at once, not one after another.
    val found by
        produceState<Map<String, Credits.Person?>>(emptyMap(), people) {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    rows
                        .map { (name, _) -> async { name to runCatching { Credits.findPerson(name) }.getOrNull() } }
                        .forEach { job ->
                            val (name, p) = job.await()
                            value = value + (name to p)
                        }
                }
            }
        }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
    // Asked for together, once everyone has been looked up.
    val photos =
        if (rows.any { it.first !in found }) emptyList() else rows.mapNotNull { found[it.first]?.photo }.distinct()
    val credits = PhotoCredits.shown(photos)
    Sheet(
        onClose,
        header = {
            Text("Cast and director", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Soft, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
    ) {
        itemsIndexed(rows, key = { _, r -> r.second + ":" + r.first }) { i, (name, role) ->
            val p = found[name]
            val looked = name in found
            FocusRow(
                name,
                {
                    when {
                        p != null -> onPerson(p)
                        looked -> kueToast(context, "Wikidata has no page for $name, so their movies can't be listed.")
                        else ->
                            scope.launch {
                                val now =
                                    withContext(Dispatchers.IO) { runCatching { Credits.findPerson(name) }.getOrNull() }
                                if (now != null) onPerson(now)
                                else
                                    kueToast(
                                        context,
                                        "Wikidata has no page for $name, so their movies can't be listed.",
                                    )
                            }
                    }
                },
                if (i == 0) Modifier.focusRequester(first) else Modifier,
                leading = { PersonPhoto(p?.photo.orEmpty()) },
                below =
                    role +
                        (p?.about
                            ?.takeIf { it.isNotBlank() }
                            ?.let { " · " + it.replaceFirstChar { c -> c.uppercase() } } ?: ""),
                credit = credits[p?.photo]?.line,
            )
        }
    }
}

/**
 * A media server's folders, one at a time: OK on a folder opens it, Back goes up one, and from the top closes. OK on a
 * video plays it here; on a phone it can go to the TV instead, played there straight from the server.
 */
@Composable
internal fun NetworkSheet(
    server: Dlna.Server,
    stack: SnapshotStateList<Pair<String, String>>,
    onPlay: (List<Dlna.Entry>, Int) -> Unit,
    onToTv: (Dlna.Entry) -> Unit,
    onClose: () -> Unit,
) {
    val phone = LocalPhone.current
    if (stack.isEmpty()) stack.add("0" to server.name)
    val here = stack.last()
    val got by
        produceState<Result<List<Dlna.Entry>>?>(null, server.control, here.first) {
            value = null
            value = withContext(Dispatchers.IO) { runCatching { Dlna.browse(server, here.first) } }
        }
    val first = remember { FocusRequester() }
    LaunchedEffect(got) {
        if (got != null) {
            withFrameNanos {}
            withFrameNanos {}
            runCatching { first.requestFocus() }
        }
    }
    var choose by remember { mutableStateOf<Dlna.Entry?>(null) }
    val entries = got?.getOrNull().orEmpty()
    val videos = entries.filter { !it.folder }
    choose?.let { v ->
        OptionsBox(
            v.title,
            listOf(
                "Play on this phone" to { onPlay(videos, videos.indexOf(v).coerceAtLeast(0)) },
                "Play on the TV" to { onToTv(v) },
            ),
        ) {
            choose = null
        }
    }
    Sheet(
        { if (stack.size > 1) stack.removeAt(stack.size - 1) else onClose() },
        header = {
            Text(
                here.second,
                color = Ink,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (stack.size > 1) server.name + " · Back goes up a folder" else server.name,
                color = Soft,
                fontSize = 16.sp,
                maxLines = 1,
            )
        },
    ) {
        val now = got
        when {
            now == null -> item(key = "wait") { Note("Asking " + server.name + "…") }
            now.isFailure ->
                item(key = "fail") {
                    Note(server.name + " didn't answer: " + (now.exceptionOrNull()?.message ?: "try again"))
                }
            entries.isEmpty() -> item(key = "empty") { Note("Nothing here to play.") }
            else ->
                itemsIndexed(entries, key = { _, e -> (if (e.folder) "f:" else "v:") + e.id }) { i, e ->
                    FocusRow(
                        (if (e.folder) "▸ " else "") + e.title,
                        {
                            if (e.folder) stack.add(e.id to e.title)
                            else if (phone) choose = e else onPlay(videos, videos.indexOf(e))
                        },
                        if (i == 0) Modifier.focusRequester(first) else Modifier,
                        below =
                            if (e.folder) "Folder"
                            else
                                listOf(
                                        if (e.minutes > 0) "${e.minutes} min" else "",
                                        if (e.bytes > 0) String.format(Locale.UK, "%.1f GB", e.bytes / 1e9) else "",
                                    )
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · ")
                                    .ifBlank { "Video" },
                    )
                }
        }
    }
}

/** A film's director, writers and cast from its facts, each with their photo and part; OK opens their films. */
@Composable
internal fun FactsCastSheet(
    title: String,
    people: List<Pair<Credits.Person, String>>,
    onPerson: (Credits.Person) -> Unit,
    onClose: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
    val credits = PhotoCredits.shown(remember(people) { people.map { it.first.photo } })
    Sheet(
        onClose,
        header = {
            Text("Cast and director", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Soft, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
    ) {
        itemsIndexed(people, key = { _, (p, part) -> part + ":" + p.id }) { i, (p, part) ->
            FocusRow(
                p.name,
                { onPerson(p) },
                if (i == 0) Modifier.focusRequester(first) else Modifier,
                leading = { PersonPhoto(p.photo) },
                below =
                    part.removeSuffix(" by").let {
                        if (it == "Starring") "Actor" else if (it == "Directed") "Director" else "Writer"
                    } + " · OK for their films",
                credit = credits[p.photo]?.line,
            )
        }
    }
}

/** Who took each photo on a film's or series' page, and under what licence; OK opens the photo's own page. */
@Composable
internal fun PhotoCreditsSheet(people: List<Credits.Person>, onClose: () -> Unit) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
    val credits = PhotoCredits.shown(remember(people) { people.map { it.photo } })
    Sheet(
        onClose,
        header = {
            Text("Photo credits", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text("From Wikimedia Commons, shown smaller and cropped", color = Soft, fontSize = 16.sp)
        },
    ) {
        itemsIndexed(people, key = { _, p -> p.photo }) { i, p ->
            val c = credits[p.photo]
            FocusRow(
                p.name,
                { if (c != null) PhotoCredits.open(context, c) },
                if (i == 0) Modifier.focusRequester(first) else Modifier,
                look = Look.OTHER,
                leading = { PersonPhoto(p.photo) },
                credit = c?.line,
            )
        }
    }
}

/**
 * Someone in films, on their own sheet: their photo, what they are, the star to keep them, and their films, each with
 * its poster and a line of what it's about. OK on a film opens its own page (Play is there), not straight to playing.
 */
@Composable
internal fun PersonSheet(person: Credits.Person, films: List<Film>, state: BrowseState, onClose: () -> Unit) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    val star = remember { FocusRequester() }
    val kept = remember(FavouritePeople.changes, person.id) { FavouritePeople.has(context, person.id) }
    val mine = remember(films) { films.groupBy { Credits.plain(it.name) } }
    // Their films: null while being asked, and an empty pair when Wikidata couldn't be reached.
    val lists by
        produceState<Pair<List<Credits.Film>, List<Credits.Film>>?>(null, person.id) {
            val began = System.currentTimeMillis()
            val got = withContext(Dispatchers.IO) { runCatching { Credits.filmsOf(person.id) } }
            Report.note(
                "People",
                person.name +
                    ": films from Wikidata in " +
                    (System.currentTimeMillis() - began) +
                    " ms" +
                    (got.exceptionOrNull()?.let { " (failed: " + it.message + ")" } ?: ""),
            )
            val films = got.getOrNull() ?: (emptyList<Credits.Film>() to emptyList())
            value = films
            // Their kinds after, so the films show first; the kind buttons come once they are known.
            if (films.first.isEmpty() && films.second.isEmpty()) return@produceState
            val kinds = withContext(Dispatchers.IO) { runCatching { Credits.withGenres(person.id, films) } }
            Report.note(
                "People",
                person.name +
                    ": kinds " +
                    (kinds.exceptionOrNull()?.let { "failed: " + it.message }
                        ?: "in " + (System.currentTimeMillis() - began) + " ms"),
            )
            kinds.getOrNull()?.let { value = it }
        }
    var failed by remember(person.id) { mutableStateOf(false) }
    // The kind of film picked, so their serious films can be had apart from their comedies.
    var kind by remember(person.id) { mutableStateOf<String?>(null) }
    // The remote is put on the first film once, when they arrive; their kinds coming after don't move it.
    var placed by remember(person.id) { mutableStateOf(false) }
    LaunchedEffect(lists) {
        withFrameNanos {}
        withFrameNanos {}
        val l = lists
        if (l != null && !placed) {
            placed = true
            runCatching {
                if (l.first.isNotEmpty() || l.second.isNotEmpty()) first.requestFocus() else star.requestFocus()
            }
        }
        failed = l != null && l.first.isEmpty() && l.second.isEmpty()
    }
    Sheet(
        onClose,
        header = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PersonPhoto(person.photo, 84.dp, 112.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        person.name,
                        color = Ink,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (person.about.isNotBlank())
                        androidx.compose.material3.Text(
                            person.about.replaceFirstChar { it.uppercase() },
                            color = Soft,
                            fontSize = Sizes.here(16.sp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroButton(
                            KueSettings.Icons.STAR,
                            if (kept) "Favourite" else "Add as favourite",
                            {
                                val now = FavouritePeople.toggle(context, person)
                                kueToast(
                                    context,
                                    if (now) person.name + " is in your people, at the top of Search."
                                    else person.name + " taken out of your people.",
                                    long = false,
                                )
                            },
                            Modifier.focusRequester(star),
                            main = kept,
                            filled = kept,
                        )
                        HeroButton(KueSettings.Icons.CROSS, "Close", onClose)
                    }
                    PhotoCredits.Line(person.photo)
                }
            }
        },
    ) {
        val l = lists
        when {
            l == null -> item(key = "wait") { Note("Finding " + person.name + "'s movies…") }
            failed ->
                item(key = "none") {
                    Note(
                        "No movies listed for " +
                            person.name +
                            ", or Wikidata couldn't be reached. Try again in a minute."
                    )
                }
            else -> {
                val kinds = Credits.kindsIn((l.first + l.second).distinctBy { it.imdb }.map { it.genres })
                if (kinds.isNotEmpty()) item(key = "kinds") { KindChips(kinds, kind) { kind = it } }
                val acted = l.first.filter { Credits.fitsKind(it.genres, kind) }
                val made = l.second.filter { Credits.fitsKind(it.genres, kind) }
                if (acted.isEmpty() && made.isEmpty())
                    item(key = "nokind") {
                        Note("None of " + person.name + "'s movies are listed as " + kind.orEmpty().lowercase() + ".")
                    }
                for ((heading, list) in listOf("Films" to acted, "Directed" to made)) {
                    if (list.isEmpty()) continue
                    item(key = "h:$heading") {
                        Box(Modifier.padding(top = 8.dp)) { Heading(heading + " · " + list.size) }
                    }
                    itemsIndexed(list, key = { _, c -> heading + ":" + c.imdb }) { i, c ->
                        val ours = mine[Credits.plain(c.title)]?.firstOrNull()
                        val year = c.year?.let { " ($it)" } ?: ""
                        val meta by
                            produceState<CatItem?>(null, c.imdb) {
                                value =
                                    withContext(Dispatchers.IO) {
                                        runCatching { AddOns.meta("movie", c.imdb) }.getOrNull()
                                    }
                            }
                        val plot =
                            meta?.about?.plot.orEmpty().trim().let {
                                if (it.length > 110) it.take(110).substringBeforeLast(' ') + "…" else it
                            }
                        FocusRow(
                            c.title + year,
                            {
                                if (ours != null) openFromSheet(state, ours, null)
                                else
                                    openFromSheet(
                                        state,
                                        null,
                                        meta
                                            ?: CatItem(
                                                c.imdb,
                                                "movie",
                                                c.title,
                                                "",
                                                About(year = c.year?.toString().orEmpty()),
                                            ),
                                    )
                            },
                            if (heading == "Films" && i == 0 || heading == "Directed" && i == 0 && acted.isEmpty())
                                Modifier.focusRequester(first)
                            else Modifier,
                            // Its poster straight away by its IMDb number, the same picture store the add-ons use.
                            leading = {
                                SearchPoster(
                                    meta?.poster?.takeIf { it.isNotBlank() }
                                        ?: ours?.poster?.takeIf { it.isNotBlank() }
                                        ?: imdbPoster(c.imdb),
                                    c.title,
                                    "movie",
                                )
                            },
                            below =
                                listOf(
                                        c.genres.take(3).joinToString(", "),
                                        if (ours != null) "In your movies" else "",
                                        plot,
                                    )
                                    .filter { it.isNotBlank() }
                                    .joinToString(" · ")
                                    .ifBlank { "From the add-ons" },
                        )
                    }
                }
            }
        }
    }
}

/** A series' cast, with TVmaze's photos and who they play; OK opens their other series. */
@Composable
internal fun SeriesCastSheet(
    title: String,
    cast: List<Credits.Role>,
    onPerson: (Credits.Role) -> Unit,
    onClose: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
    Sheet(
        onClose,
        header = {
            Text("Cast", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(title, color = Soft, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
    ) {
        itemsIndexed(cast, key = { _, r -> r.personId }) { i, r ->
            FocusRow(
                r.person,
                { onPerson(r) },
                if (i == 0) Modifier.focusRequester(first) else Modifier,
                leading = { PersonPhoto(r.photo) },
                below = (if (r.character.isBlank()) "" else "As " + r.character + " · ") + "OK for their other series",
            )
        }
    }
}

/** Someone in a series: their photo and their other series, each with its poster; OK opens that series' page. */
@Composable
internal fun SeriesPersonSheet(
    who: Credits.Role,
    show: Show,
    shows: List<Show>,
    state: BrowseState,
    onClose: () -> Unit,
) {
    val first = remember { FocusRequester() }
    val list by
        produceState<List<Credits.Series>?>(null, who.personId) {
            value =
                withContext(Dispatchers.IO) { runCatching { Credits.seriesOf(who.personId) }.getOrDefault(emptyList()) }
                    .filter { Credits.plain(it.name) != Credits.plain(show.name) }
        }
    val mine = remember(shows) { shows.groupBy { Credits.plain(it.name) } }
    // The kind of series picked.
    var kind by remember(who.personId) { mutableStateOf<String?>(null) }
    LaunchedEffect(list) {
        withFrameNanos {}
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
    Sheet(
        onClose,
        header = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PersonPhoto(who.photo, 84.dp, 112.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        who.person,
                        color = Ink,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (who.character.isNotBlank())
                        Text(
                            "As " + who.character + " in " + show.name,
                            color = Soft,
                            fontSize = 16.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    HeroButton(KueSettings.Icons.CROSS, "Close", onClose)
                }
            }
        },
    ) {
        val l = list
        when {
            l == null -> item(key = "wait") { Note("Finding " + who.person + "'s other series…") }
            l.isEmpty() -> item(key = "none") { Note("No other series of " + who.person + "'s are listed.") }
            else -> {
                val kinds = Credits.kindsIn(l.map { it.genres })
                if (kinds.isNotEmpty()) item(key = "kinds") { KindChips(kinds, kind) { kind = it } }
                val shown = l.filter { Credits.fitsKind(it.genres, kind) }
                if (shown.isEmpty())
                    item(key = "nokind") {
                        Note(
                            "None of " +
                                who.person +
                                "'s other series are listed as " +
                                kind.orEmpty().lowercase() +
                                "."
                        )
                    }
                else item(key = "h") { Box(Modifier.padding(top = 8.dp)) { Heading("Series · " + shown.size) } }
                itemsIndexed(shown, key = { _, s -> s.name + s.year }) { i, s ->
                    val ours = mine[Credits.plain(s.name)]?.firstOrNull()
                    FocusRow(
                        s.name + (s.year?.let { " ($it)" } ?: ""),
                        {
                            when {
                                ours != null -> {
                                    onClose()
                                    state.openShow = ours
                                }
                                s.imdb.startsWith("tt") -> {
                                    onClose()
                                    state.openShow = Show(Catalogue.PREFIX + s.imdb, s.name, s.poster, "")
                                }
                                else -> Unit
                            }
                        },
                        if (i == 0) Modifier.focusRequester(first) else Modifier,
                        leading = {
                            SearchPoster(
                                s.poster.replace("http://", "https://").ifBlank {
                                    if (s.imdb.startsWith("tt")) imdbPoster(s.imdb) else ""
                                },
                                s.name,
                                "series",
                            )
                        },
                        below =
                            listOf(
                                    s.genres.take(3).joinToString(", "),
                                    when {
                                        ours != null -> "In your series"
                                        s.imdb.startsWith("tt") -> "From the add-ons"
                                        else -> "Not in the lists KueTV can play from"
                                    },
                                )
                                .filter { it.isNotBlank() }
                                .joinToString(" · "),
                    )
                }
            }
        }
    }
}

/** A film's or series' poster by its IMDb number, from the picture store the add-ons use. */
internal fun imdbPoster(imdb: String): String = "https://images.metahub.space/poster/small/$imdb/img"

/**
 * Two years, as the lists write them ("2000", "1996–", "2002-2024"), within two of each other. False when either is
 * missing.
 */
internal fun closeYears(a: String, b: String): Boolean {
    val x = Regex("\\d{4}").find(a)?.value?.toIntOrNull() ?: return false
    val y = Regex("\\d{4}").find(b)?.value?.toIntOrNull() ?: return false
    return abs(x - y) <= 2
}
