// v2026.12.31
package art.kquinn.kuetv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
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

/**
 * Search: one box, and under it what matches in channels, films and series, in that order. OK on a channel or film
 * plays it; OK on a series opens its episodes.
 */
@Composable
internal fun Pane.SearchPane(
    library: Library,
    state: BrowseState,
    resume: FocusRequester,
    finder: (String, String, Int?, Int?) -> (suspend () -> Search)?,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    onCat: (CatItem, String) -> Unit,
    favourites: Favourites,
    onOpenShow: (Show) -> Unit,
) {
    val login = library.account != null
    val favs = favourites.keys
    // Hold OK on a result: what can be done with it (favourites among them).
    var menuChannel by remember { mutableStateOf<ChannelGroup?>(null) }
    var menu by remember { mutableStateOf<Pair<String, List<Pair<String, () -> Unit>>>?>(null) }
    // What has been set for programmes to come, so their rows show it.
    val setContext = LocalContext.current
    val reminded = remember(Reminders.changes) { Reminders.all(setContext).map { it.id }.toSet() }
    val recorded =
        remember(TimedStore.changes) {
            TimedStore.all(setContext).map { SeriesLinks.skipKey(it.channel, it.startMs) }.toSet()
        }
    val linksNow = SeriesLinks.changes
    val searchContext = LocalContext.current
    val mine = remember(MyCategories.changes) { MyCategories.all(searchContext) }
    menuChannel?.let { ch -> ChannelMenu(ch, login, favourites, mine, onClose = { menuChannel = null }) }
    menu?.let { (title, options) -> OptionsBox(title, options) { menu = null } }
    // Leaving Search: nothing of it stays at the side.
    DisposableEffect(Unit) {
        onDispose {
            state.searchInfo = null
            state.searchKind = SEARCH_ALL
        }
    }
    // A finished search doesn't wait in the box for the next one; it is kept in Recent searches. Coming back from a
    // film or a person opened from the results keeps them.
    LaunchedEffect(Unit) {
        if (!state.keepSearch && state.query.isNotEmpty()) state.query = ""
        state.keepSearch = false
    }
    val kind = state.searchKind
    // The words as someone in films, asked of Wikidata once typing stops. Only who they are is waited for here (two
    // quick look-ups); their films are found on their own sheet. People whose name fits what is typed so far, narrowing
    // as each letter goes in: those that don't fit go at once, and Wikidata is asked again once the typing pauses.
    val people by
        produceState(emptyList<Credits.Person>(), state.query) {
            val q = state.query.trim()
            if (q.length < 3) {
                value = emptyList()
                return@produceState
            }
            val words = Credits.nameWords(q)
            value = value.filter { p -> words.all { w -> Credits.nameWords(p.name).any { it.startsWith(w) } } }
            delay(450)
            val began = System.currentTimeMillis()
            val got = withContext(Dispatchers.IO) { runCatching { Credits.findPeople(q) } }
            got.getOrNull()?.let { value = it }
            Report.note(
                "Search",
                "people for \"" +
                    q +
                    "\": " +
                    (got.getOrNull()?.size ?: "failed") +
                    " in " +
                    (System.currentTimeMillis() - began) +
                    " ms",
            )
        }
    // Who took their photos, named under each.
    val peopleCredits = PhotoCredits.shown(remember(people) { people.map { it.photo } })
    val personFound = people.isNotEmpty() && (kind == SEARCH_ALL || kind == "Movies")
    val wantLive = kind == SEARCH_ALL || kind == "Live TV"
    val wantFilms = kind == SEARCH_ALL || kind == "Movies"
    val wantShows = kind == SEARCH_ALL || kind == "Series"
    // Looked for once the typing pauses, away from the screen's own work: searching thousands of channels, films,
    // series and guide entries at each letter held the screen up while typing, and the TV could close KueTV.
    var settled by remember { mutableStateOf(state.query) }
    LaunchedEffect(state.query) {
        if (state.query.trim().length >= 2) delay(350)
        settled = state.query
    }
    // The names are made ready as Search opens, so the first letters typed don't wait for them.
    LaunchedEffect(library) { withContext(Dispatchers.Default) { library.names } }
    val found by
        produceState(Found(emptyList(), emptyList(), emptyList()), library, settled, state.searchSort) {
            value =
                withContext(Dispatchers.Default) {
                    runCatching { Finder.search(library, settled, state.searchSort) }
                        .getOrDefault(Found(emptyList(), emptyList(), emptyList()))
                }
        }
    val asked = settled.trim()
    // The catalogues are asked too, once the typing has stopped for a moment. Null while they are being asked.
    val more by
        produceState<Pair<List<CatItem>, List<CatItem>>?>(null, asked) {
            value = null
            if (asked.length < 3) {
                value = emptyList<CatItem>() to emptyList()
                return@produceState
            }
            delay(700)
            value =
                withContext(Dispatchers.IO) {
                    runCatching { AddOns.search("movie", asked).take(20) to AddOns.search("series", asked).take(20) }
                        .getOrDefault(emptyList<CatItem>() to emptyList())
                }
        }
    // The streaming apps too: which of them has it, or may have it.
    val appContext = LocalContext.current.applicationContext
    val streaming by
        produceState(emptyList<StreamingSearch.Offer>(), asked) {
            value = emptyList()
            if (asked.length < 3) return@produceState
            delay(700)
            value =
                withContext(Dispatchers.IO) {
                    runCatching { StreamingSearch.search(appContext, asked) }.getOrDefault(emptyList())
                }
        }
    // In the free players, whichever country's, so there is no waiting for it to be on TV.
    val players by
        produceState(emptyList<LocalPlayers.Place>(), asked, Weather.country) {
            value = emptyList()
            if (asked.trim().length < 3) return@produceState
            delay(700)
            value =
                withContext(Dispatchers.IO) {
                    runCatching { LocalPlayers.find(appContext, asked.trim()) }.getOrDefault(emptyList())
                }
        }
    // The same title from two catalogues shows once (twice, it would crash the list).
    val moreFilms = remember(more) { more?.first.orEmpty().distinctBy { it.id } }
    val moreShows = remember(more) { more?.second.orEmpty().distinctBy { it.id } }
    // One row for each channel found, as in Live TV, whichever of its versions matched.
    val channelsFound = remember(found) { found.channels.mapNotNull { library.groupOf[it.id] }.distinctBy { it.id } }
    // Programmes on TV by their title: in the guides read so far (your provider's, and the free ones). The same
    // programme in two guides shows once.
    val onTv by
        produceState(emptyList<Pair<ChannelGroup, Programme>>(), library, asked, FreeGuides.changes) {
            value =
                withContext(Dispatchers.Default) {
                    runCatching {
                            searchGuides(library, asked, System.currentTimeMillis()).distinctBy { (g, p) ->
                                g.id + ":" + p.startMs
                            }
                        }
                        .getOrDefault(emptyList())
                }
            // Then again with the favourite channels' guides for the week ahead read too.
            if (asked.trim().length < 3) return@produceState
            delay(600)
            readFavouriteGuides(library, favourites)
            value =
                withContext(Dispatchers.Default) {
                    runCatching { searchGuides(library, asked, System.currentTimeMillis()) }.getOrDefault(value)
                }
        }
    // Cam copies left out unless asked for.
    val filmsAll = remember(found) { found.films.distinctBy { it.id } }
    val showsAll = remember(found) { found.shows.distinctBy { it.id } }
    val filmsFound =
        remember(filmsAll, state.searchCam) { if (state.searchCam) filmsAll else filmsAll.filterNot { isCam(it.name) } }
    val showsFound =
        remember(showsAll, state.searchCam) { if (state.searchCam) showsAll else showsAll.filterNot { isCam(it.name) } }
    val camsLeftOut = (filmsAll.size - filmsFound.size) + (showsAll.size - showsFound.size)
    val context = LocalContext.current
    // People go above everything when the words are someone's name, unless a channel, film or series is called exactly
    // that.
    val peopleFirst =
        remember(people, asked, found, more) {
            val wanted = Credits.plain(asked)
            val titled =
                channelsFound.any { Credits.plain(it.name) == wanted } ||
                    filmsFound.any { Credits.plain(it.name) == wanted } ||
                    showsFound.any { Credits.plain(it.name) == wanted } ||
                    moreFilms.any { Credits.plain(it.name) == wanted } ||
                    moreShows.any { Credits.plain(it.name) == wanted }
            wantFilms && people.isNotEmpty() && Credits.namesAll(people[0].name, asked) && !titled
        }
    // The best guess's films are found while the results are looked at, so their sheet opens with them at once.
    LaunchedEffect(people.firstOrNull()?.id) {
        val id = people.firstOrNull()?.id ?: return@LaunchedEffect
        delay(400)
        withContext(Dispatchers.IO) { runCatching { Credits.filmsOf(id) } }
    }
    val firstResult = remember { FocusRequester() }
    val goScope = rememberCoroutineScope()
    // Go: look now, without waiting for the typing to pause, and take the remote to the first result once there is one.
    val go: () -> Unit = {
        val q = state.query.trim()
        if (q.length >= 2) {
            settled = state.query
            SearchHistory.add(context, state.query)
            goScope.launch {
                runCatching { state.searchList.scrollToItem(0) }
                // The results may still be on their way: tried for a few seconds.
                var landed = false
                for (n in 0 until 40) {
                    withFrameNanos {}
                    if (firstResult.take()) {
                        landed = true
                        break
                    }
                    delay(100)
                }
                if (!landed) kueToast(context, "Nothing found yet for \"" + q + "\".")
            }
        }
    }
    // A new search starts at the top of its results; while typing, results arriving keep it there.
    LaunchedEffect(asked) { runCatching { state.searchList.scrollToItem(0) } }
    // Kept in Search's history once the typing has stopped for a couple of seconds.
    LaunchedEffect(settled) {
        if (settled.trim().length < 2) return@LaunchedEffect
        delay(2_500)
        SearchHistory.add(context, settled)
    }
    val clockFmt = remember { SimpleDateFormat("HH:mm", Locale.UK) }
    val dayFmt = remember { SimpleDateFormat("EEE", Locale.UK) }
    // TV: KueTV's own keyboard beside the results, so a letter goes in the moment OK is pressed. The TV's keyboard was
    // slow to come up and took the OK that opened it as an "a". The phone keeps its own.
    val phone = LocalPhone.current
    val phoneFocus = LocalFocusManager.current
    // The mic, where this device listens for apps (a phone, a Google TV); Fire TV keeps its mic for Alexa.
    val listen = rememberVoice { state.query = it }
    // TV: the keyboard folds away to a narrow strip once the remote goes into the results, so they and their details
    // have the screen. Left from the results lands on the strip, which opens the keyboard again on its first key.
    var typing by remember { mutableStateOf(true) }
    LaunchedEffect(people, found, more, streaming) {
        if (typing || phone) runCatching { state.searchList.scrollToItem(0) }
    }
    val firstKey = remember { FocusRequester() }
    var reopen by remember { mutableStateOf(false) }
    LaunchedEffect(typing, reopen) {
        if (!typing || !reopen) return@LaunchedEffect
        withFrameNanos {}
        withFrameNanos {}
        runCatching { firstKey.requestFocus() }
        withFrameNanos {}
        reopen = false
    }
    Row(fill()) {
        if (!phone) {
            if (typing)
                TvKeyboard(
                    state.query,
                    { state.query = it },
                    Modifier.width(236.dp).fillMaxHeight().padding(end = 14.dp),
                    firstKey,
                    onGo = go,
                )
            else {
                var onStrip by remember { mutableStateOf(false) }
                Column(
                    Modifier.width(64.dp)
                        .fillMaxHeight()
                        .padding(end = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (onStrip) Accent else Panel)
                        .onFocusChanged {
                            onStrip = it.isFocused
                            if (it.isFocused) {
                                typing = true
                                reopen = true
                            }
                        }
                        .clickable(onClickLabel = "Type") {
                            typing = true
                            reopen = true
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                ) {
                    SectionIcon(Section.SEARCH, if (onStrip) Color.Black else AccentInk, Modifier.size(26.dp))
                    Text(
                        "Type",
                        color = if (onStrip) Color.Black else Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        // While the keyboard is opening, the results don't fold it away again. The strip goes as the keyboard comes,
        // and the TV handed the remote's place to the results in between, which folded the keyboard straight back into
        // the strip.
        Column(
            Modifier.weight(1f).fillMaxHeight().onFocusChanged { if (it.hasFocus && !phone && !reopen) typing = false }
        ) {
            // What to look for: everything, or only movies, series or live TV (each section's own Search starts on its
            // kind).
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (k in SEARCH_KINDS) KindChip(k, k == kind) { state.searchKind = k }
                // The order of the movies and series found.
                Text("Sort", color = Soft, fontSize = 16.sp, modifier = Modifier.padding(start = 10.dp))
                for (o in SEARCH_SORTS) KindChip(o, o == state.searchSort) { state.searchSort = o }
            }
            if (phone)
                OutlinedTextField(
                    value = state.query,
                    onValueChange = { state.query = it },
                    label = { Text("A channel, film, series or person", fontSize = if (phone) 15.sp else 16.sp) },
                    trailingIcon =
                        if (listen != null) {
                            {
                                IconButton(onClick = listen) {
                                    KueIcon(Glyph.MIC, Ink, Modifier.size(26.dp))
                                }
                            }
                        } else null,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(fontSize = Sizes.here(21.sp)),
                    shape = RoundedCornerShape(12.dp),
                    colors = fieldColours(),
                    // The phone keyboard's own Search key: looks now and puts the keyboard away.
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions =
                        KeyboardActions(
                            onSearch = {
                                phoneFocus.clearFocus()
                                go()
                            }
                        ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                )
            when {
                state.query.trim().length < 2 ->
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Search finds people too, by name.
                        if (!phone) {
                            if (listen != null)
                                FocusRow(
                                    "Search by voice",
                                    listen,
                                    look = Look.OTHER,
                                    below = "Say a channel, film or series",
                                )
                            Note("A channel, film, series or person.")
                        }
                        // Favourite people: OK opens their sheet.
                        val people = remember(FavouritePeople.changes) { FavouritePeople.all(context) }
                        if (people.isNotEmpty()) {
                            Box(Modifier.padding(top = 14.dp)) { Heading("Your people") }
                            val credits = PhotoCredits.shown(remember(people) { people.map { it.photo } })
                            people.forEach { p ->
                                FocusRow(
                                    p.name,
                                    { state.personSheet = p },
                                    leading = { PersonPhoto(p.photo) },
                                    below = p.about.replaceFirstChar { it.uppercase() }.ifBlank { null },
                                    credit = credits[p.photo]?.line,
                                )
                            }
                        }
                        // The searches made lately: OK searches again; the cross clears one, Clear all clears them all.
                        val history = remember(SearchHistory.changes) { SearchHistory.all(context) }
                        if (history.isNotEmpty()) {
                            Box(Modifier.padding(top = 14.dp)) { Heading("Recent searches") }
                            history.forEach { q ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FocusRow(q, { state.query = q }, Modifier.weight(1f), look = Look.OTHER)
                                    Spacer(Modifier.width(6.dp))
                                    var onCross by remember(q) { mutableStateOf(false) }
                                    Box(
                                        Modifier.size(48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .focusRing(onCross)
                                            .background(if (onCross) Accent else Color.Transparent)
                                            .onFocusChanged { onCross = it.isFocused }
                                            .clickable(onClickLabel = "Clear") { SearchHistory.remove(context, q) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        KueSettings.Icon(
                                            KueSettings.Icons.CROSS,
                                            18.dp,
                                            if (onCross) Color.Black else Soft,
                                            2.2f,
                                        )
                                    }
                                }
                            }
                            FocusRow("Clear all", { SearchHistory.clear(context) }, look = Look.OTHER)
                        }
                    }
                !personFound && found.isEmpty && onTv.isEmpty() && more == null ->
                    Note("Nothing in your provider's lists matches. Looking in the catalogues…")
                !personFound &&
                    found.isEmpty &&
                    onTv.isEmpty() &&
                    moreFilms.isEmpty() &&
                    moreShows.isEmpty() &&
                    streaming.orEmpty().isEmpty() &&
                    players.isEmpty() ->
                    Column {
                        Note("Nothing matches \"" + state.query.trim() + "\".")
                        WishRow(state.query.trim())
                    }
                kind == "Live TV" && channelsFound.isEmpty() && onTv.isEmpty() && players.isEmpty() ->
                    Note("No channels or programmes match \"" + state.query.trim() + "\". Try All.")
                !personFound &&
                    kind == "Movies" &&
                    filmsFound.isEmpty() &&
                    more != null &&
                    moreFilms.isEmpty() &&
                    streaming != null &&
                    streaming.orEmpty().none { !it.show } ->
                    Note("No movies match \"" + state.query.trim() + "\". Try All.")
                kind == "Series" &&
                    showsFound.isEmpty() &&
                    more != null &&
                    moreShows.isEmpty() &&
                    streaming != null &&
                    streaming.orEmpty().none { it.show } &&
                    players.isEmpty() -> Note("No series match \"" + state.query.trim() + "\". Try All.")
                else ->
                    LazyColumn(Modifier.fillMaxSize(), state = state.searchList) {
                        // One row for each title, wherever it is: your provider, the catalogues and the streaming apps
                        // together, its places under it, and OK choosing among them when there is more than one.
                        val filmHits = LinkedHashMap<String, SearchHit>()
                        val showHits = LinkedHashMap<String, SearchHit>()
                        // The same title and year is one row; a title with no year joins the one row of that title that
                        // has.
                        fun hit(
                            into: LinkedHashMap<String, SearchHit>,
                            name: String,
                            year: String,
                            info: InfoCard,
                        ): SearchHit {
                            val t = StreamingSearch.titleKey(name)
                            // A series is one row when the years are within two of each other: the lists date a series
                            // differently.
                            if (into === showHits && year.isNotBlank())
                                into.entries
                                    .firstOrNull { (key, h) ->
                                        key.substringBeforeLast('|') == t &&
                                            h.year.isNotBlank() &&
                                            closeYears(h.year, year)
                                    }
                                    ?.let {
                                        return it.value
                                    }
                            // Matched on the year the row has now, not the one it started with, so a row that has taken
                            // 1952 from one catalogue doesn't take in another film of that name from 1958.
                            val k =
                                "$t|$year".takeIf { it in into }
                                    ?: into.entries
                                        .firstOrNull { (key, h) ->
                                            key.substringBeforeLast('|') == t &&
                                                (year.isBlank() || h.year.isBlank() || h.year == year)
                                        }
                                        ?.key
                                    ?: "$t|$year"
                            return into
                                .getOrPut(k) { SearchHit(StreamingSearch.bareTitle(name), year, info) }
                                .also { if (it.year.isBlank()) it.year = year }
                        }
                        filmsFound.forEach { film ->
                            val key = "film:" + film.id
                            val favKey = Favourites.key(film, login)
                            val h =
                                hit(
                                    filmHits,
                                    film.name,
                                    if (film.year > 0) film.year.toString() else "",
                                    InfoCard(film.name, film.poster, state.filmAbout[film.id] ?: About()),
                                )
                            // The add-ons are asked for the film of the row's year, when it has one: the name alone can
                            // find another film of that name.
                            val play = {
                                val asked =
                                    if (h.year.isNotBlank() && !Regex("\\(\\d{4}\\)").containsMatchIn(film.name))
                                        film.name + " (" + h.year + ")"
                                    else film.name
                                onPlay(
                                    listOf(
                                        Playable(
                                            film.name,
                                            film.url,
                                            find = finder("movie", asked, null, null),
                                            poster = film.poster,
                                        )
                                    ),
                                    0,
                                    false,
                                    key,
                                )
                            }
                            // A second copy from your provider (another quality or language) is named, not "Your
                            // provider" again.
                            h.places +=
                                (if (h.places.any { it.first.startsWith("Your provider") })
                                    "Your provider · " + film.name
                                else "Your provider") to play
                            h.details =
                                h.details
                                    ?: {
                                        state.resumeKey = key
                                        state.openFilmCat = null
                                        state.openFilm = film
                                        state.backToSearch = true
                                        state.section = Section.FILMS
                                    }
                            h.favourite = h.favourite || favKey in favs
                            h.resumeKey = h.resumeKey ?: key
                            h.hold =
                                listOf(
                                    "▶ Play" to play,
                                    (if (favKey in favs) "★ Remove from favourites" else "★ Add to favourites") to
                                        {
                                            favourites.toggle(favKey)
                                        },
                                )
                        }
                        showsFound.forEach { show ->
                            val favKey = Favourites.key(show)
                            val open = {
                                state.resumeKey = "show:" + show.id
                                onOpenShow(show)
                            }
                            val h =
                                hit(showHits, show.name, show.about.year, InfoCard(show.name, show.poster, show.about))
                            h.places +=
                                (if (h.places.any { it.first.startsWith("Your provider") })
                                    "Your provider · " + show.name
                                else "Your provider") to open
                            h.favourite = h.favourite || favKey in favs
                            h.hold =
                                listOf(
                                    "Episodes" to open,
                                    (if (favKey in favs) "★ Remove from favourites" else "★ Add to favourites") to
                                        {
                                            favourites.toggle(favKey)
                                        },
                                )
                        }
                        moreFilms.forEach { film ->
                            val key = Catalogue.PREFIX + film.id
                            val h =
                                hit(
                                    filmHits,
                                    film.name,
                                    film.about.year,
                                    InfoCard(film.name, film.poster, film.about, "movie" to film.id),
                                )
                            if (h.places.none { it.first == "The catalogues" })
                                h.places += "The catalogues" to { onCat(film, key) }
                            // The page opens on the film itself.
                            h.details =
                                h.details
                                    ?: {
                                        state.resumeKey = key
                                        openCatFilm(state, film)
                                    }
                            h.resumeKey = h.resumeKey ?: key
                        }
                        moreShows.forEach { show ->
                            val h =
                                hit(
                                    showHits,
                                    show.name,
                                    show.about.year,
                                    InfoCard(show.name, show.poster, show.about, "series" to show.id),
                                )
                            if (h.places.none { it.first == "The catalogues" })
                                h.places +=
                                    "The catalogues" to
                                        {
                                            state.resumeKey = Catalogue.PREFIX + show.id
                                            onOpenShow(catShow(show))
                                        }
                        }
                        streaming.forEach { o ->
                            val h =
                                hit(
                                    if (o.show) showHits else filmHits,
                                    o.title,
                                    o.year,
                                    InfoCard(o.title, o.poster, About(year = o.year)),
                                )
                            val service = StreamingSearch.serviceBase(o.service)
                            // Each app says whether it is on this device.
                            if (h.places.none { it.first.removePrefix("Maybe ").startsWith(service) })
                                h.places += StreamingSearch.label(o) to { StreamingSearch.open(context, o) }
                        }
                        // A series the catalogues also list as a film, with no year or picture of its own as one, is
                        // the series: its film row goes, so it shows once.
                        val seriesTitles = showHits.entries.associate { (k, h) -> k.substringBeforeLast('|') to h.year }
                        filmHits.entries.removeAll { (k, h) ->
                            val seriesYear = seriesTitles[k.substringBeforeLast('|')] ?: return@removeAll false
                            h.places.all { it.first == "The catalogues" } &&
                                (h.year.isBlank() || seriesYear.isBlank() || closeYears(h.year, seriesYear))
                        }
                        // Where Go puts the remote: the first row shown.
                        val firstBlock =
                            when {
                                peopleFirst -> "people"
                                (wantLive || wantShows) && players.isNotEmpty() -> "players"
                                wantLive && channelsFound.isNotEmpty() -> "live"
                                wantLive && onTv.isNotEmpty() -> "tv"
                                wantFilms && people.isNotEmpty() -> "people"
                                wantFilms && filmHits.isNotEmpty() -> "Movies"
                                wantShows && showHits.isNotEmpty() -> "Series"
                                else -> ""
                            }
                        // Someone in films, when the words name them: their photo, what they are, and their films to
                        // pick from. At the top when the words are someone's name.
                        val peopleRows: () -> Unit = {
                            item(key = "h:people") {
                                Box(Modifier.padding(top = if (peopleFirst) 0.dp else 14.dp)) { Heading("People") }
                            }
                            itemsIndexed(people, key = { _, p -> "person:" + p.id }) { i, p ->
                                FocusRow(
                                    p.name,
                                    { state.personSheet = p },
                                    if (i == 0 && firstBlock == "people") Modifier.focusRequester(firstResult)
                                    else Modifier,
                                    leading = { PersonPhoto(p.photo) },
                                    below =
                                        listOf(p.about.replaceFirstChar { it.uppercase() }, "OK for their films")
                                            .filter { it.isNotBlank() }
                                            .joinToString(" · "),
                                    credit = peopleCredits[p.photo]?.line,
                                )
                            }
                        }
                        // Only close to what was typed: said so, and a title that is exactly it, in the catalogues or
                        // an app, goes before them.
                        val plainAsked = CatchUpApps.plain(asked)
                        val isAsked: (SearchHit) -> Boolean = { CatchUpApps.plain(it.title) == plainAsked }
                        if (
                            found.near &&
                                (wantLive && channelsFound.isNotEmpty() ||
                                    wantFilms && filmsFound.isNotEmpty() ||
                                    wantShows && showsFound.isNotEmpty()) &&
                                filmHits.values.none(isAsked) &&
                                showHits.values.none(isAsked)
                        )
                            item(key = "near") {
                                Box(Modifier.padding(bottom = 8.dp)) {
                                    Note("Nothing is called \"$asked\". These are close:")
                                }
                            }
                        if (peopleFirst && wantFilms) peopleRows()
                        if ((wantLive || wantShows) && players.isNotEmpty()) {
                            item(key = "h:players") { Heading("Watch now") }
                            itemsIndexed(players, key = { _, p -> "player:" + p.app.title }) { i, p ->
                                // With its photo and what it is, as the other results have; what is missing comes from
                                // the same title in the catalogues.
                                val name = p.app.title.substringBefore(" (")
                                val same =
                                    showHits.values
                                        .firstOrNull { CatchUpApps.plain(it.title) == CatchUpApps.plain(p.title) }
                                        ?.info
                                val about =
                                    p.about.copy(
                                        plot = p.about.plot.ifBlank { same?.about?.plot.orEmpty() },
                                        genre = p.about.genre.ifBlank { same?.about?.genre.orEmpty() },
                                        year = p.about.year.ifBlank { same?.about?.year.orEmpty() },
                                        backdrop = p.about.backdrop.ifBlank { same?.about?.backdrop.orEmpty() },
                                    )
                                val poster = p.poster.ifBlank { same?.poster.orEmpty() }
                                val place =
                                    (if (p.sure) "On " else "Look on ") +
                                        name +
                                        (if (p.note.isEmpty()) "" else " · " + p.note) +
                                        if (p.installed) "" else " · not installed, OK to get it"
                                val info =
                                    if (!LocalPhone.current) ""
                                    else
                                        listOf(
                                                about.line,
                                                about.plot.let {
                                                    if (it.length > 140) it.take(140).substringBeforeLast(' ') + "…"
                                                    else it
                                                },
                                            )
                                            .filter { it.isNotBlank() }
                                            .joinToString("\n")
                                FocusRow(
                                    p.title,
                                    { LocalPlayers.open(context, p) },
                                    if (i == 0 && firstBlock == "players") Modifier.focusRequester(firstResult)
                                    else Modifier,
                                    onFocus = {
                                        state.searchInfo =
                                            InfoCard(p.title, poster, about, null, "series", listOf(name))
                                    },
                                    look = Look.OTHER,
                                    bold = true,
                                    leading = { SearchPoster(poster, p.title, "series") },
                                    below = if (info.isEmpty()) place else place + "\n" + info,
                                )
                            }
                        }
                        if (wantLive && channelsFound.isNotEmpty()) item(key = "h:live") { Heading("Channels") }
                        itemsIndexed(if (wantLive) channelsFound else emptyList(), key = { _, c -> "live:" + c.id }) {
                            i,
                            channel ->
                            val key = "live:" + channel.id
                            FocusRow(
                                (if (channel.versions.any { Favourites.key(it.channel, login) in favs }) "★ " else "") +
                                    channel.name,
                                {
                                    onPlay(
                                        listOf(livePlayable(channel, library.account, library.serverAheadSec)),
                                        0,
                                        true,
                                        key,
                                    )
                                },
                                (if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier).then(
                                    if (i == 0 && firstBlock == "live") Modifier.focusRequester(firstResult)
                                    else Modifier
                                ),
                                onFocus = { state.searchInfo = null },
                                onHold = { menuChannel = channel },
                                tag = channel.place,
                                leading = { Logo(channel.logo) },
                            )
                        }
                        if (wantLive && onTv.isNotEmpty())
                            item(key = "h:tv") { Box(Modifier.padding(top = 14.dp)) { Heading("On TV and coming up") } }
                        itemsIndexed(
                            if (wantLive) onTv else emptyList(),
                            key = { _, (g, p) -> "tv:" + g.id + ":" + p.startMs },
                        ) { i, (group, programme) ->
                            val now = System.currentTimeMillis()
                            val key = "tv:" + group.id + ":" + programme.startMs
                            val first = group.versions[group.start].channel
                            val onNow = programme.startMs <= now && programme.stopMs > now
                            val plan =
                                Timed.make(
                                        group.name,
                                        programme.title.ifBlank { "Programme" },
                                        first.url,
                                        programme.startMs,
                                        programme.stopMs,
                                    )
                                    .copy(about = programme.description.take(600))
                            val remind =
                                Reminder.make(
                                    first.id,
                                    group.name,
                                    programme.title.ifBlank { "Programme" },
                                    programme.startMs,
                                    programme.stopMs,
                                )
                            val setTo =
                                when {
                                    programme.startMs <= now -> ""
                                    linksNow >= 0 && SeriesLinks.has(context, plan.channel, plan.title) ->
                                        "● Records every showing"
                                    SeriesLinks.skipKey(plan.channel, plan.startMs) in recorded -> "● Set to record"
                                    remind.id in reminded -> "● Reminder set"
                                    else -> ""
                                }
                            val whenText =
                                when {
                                    onNow -> "On now"
                                    dayName(
                                            now,
                                            ((midnightOf(programme.startMs, 0) - midnightOf(now, 0)) / DAY_MS).toInt(),
                                        )
                                        .let { it == "Today" || it == "Tomorrow" || it == "Yesterday" } ->
                                        dayName(
                                            now,
                                            ((midnightOf(programme.startMs, 0) - midnightOf(now, 0)) / DAY_MS).toInt(),
                                        ) + " " + clockFmt.format(Date(programme.startMs))
                                    else ->
                                        dayFmt.format(Date(programme.startMs)) +
                                            " " +
                                            clockFmt.format(Date(programme.startMs))
                                }
                            FocusRow(
                                programme.title,
                                {
                                    val account = library.account
                                    val kept = group.kept()
                                    when {
                                        onNow ->
                                            onPlay(
                                                listOf(livePlayable(group, account, library.serverAheadSec)),
                                                0,
                                                true,
                                                key,
                                            )
                                        // Programmes to come: OK (or holding it) shows the choices, each saying whether
                                        // it is set.
                                        programme.startMs > now ->
                                            menu =
                                                programme.title to
                                                    laterChoices(
                                                        context,
                                                        plan,
                                                        remind,
                                                        clockFmt.format(Date(programme.startMs)),
                                                        first.id,
                                                    )
                                        account != null &&
                                            kept != null &&
                                            programme.startMs >= now - kept.catchupDays * DAY_MS ->
                                            onPlay(
                                                listOf(
                                                    catchupPlayable(
                                                        group.name,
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
                                        else -> kueToast(context, "Your provider keeps no catch-up for this.")
                                    }
                                },
                                (if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier).then(
                                    if (i == 0 && firstBlock == "tv") Modifier.focusRequester(firstResult) else Modifier
                                ),
                                chosen = setTo.isNotEmpty(),
                                onHold =
                                    if (programme.startMs > now)
                                        ({
                                            menu =
                                                programme.title to
                                                    laterChoices(
                                                        context,
                                                        plan,
                                                        remind,
                                                        clockFmt.format(Date(programme.startMs)),
                                                        first.id,
                                                    )
                                        })
                                    else null,
                                leading = { Logo(group.logo) },
                                below =
                                    (if (setTo.isNotEmpty()) "$setTo · " else "") +
                                        group.name +
                                        " · " +
                                        whenText +
                                        if (onNow) ""
                                        else if (programme.startMs > now)
                                            (if (setTo.isEmpty()) " · OK to set a reminder or record"
                                            else " · OK to change")
                                        else " · OK for catch-up",
                            )
                        }
                        // Not listed yet: set to record as soon as it is, on any channel.
                        if (!peopleFirst && (wantLive || wantShows) && asked.trim().length >= 3)
                            item(key = "wish") {
                                val plain = CatchUpApps.plain(asked)
                                val named =
                                    showHits.values.firstOrNull { CatchUpApps.plain(it.title) == plain }?.title
                                        ?: onTv
                                            .firstOrNull { CatchUpApps.plain(it.second.title) == plain }
                                            ?.second
                                            ?.title
                                WishRow(named ?: asked.trim())
                            }
                        if (!peopleFirst && wantFilms && people.isNotEmpty()) peopleRows()
                        val sorted: (LinkedHashMap<String, SearchHit>) -> List<Map.Entry<String, SearchHit>> = { m ->
                            val all = m.entries.toList()
                            sortHits(
                                if (found.near) all.sortedBy { !isAsked(it.value) } else all,
                                state.searchSort,
                                { it.value.title },
                                { it.value.year },
                            )
                        }
                        for ((heading, hits) in
                            listOf(
                                "Movies" to (if (wantFilms) sorted(filmHits) else emptyList()),
                                "Series" to (if (wantShows) sorted(showHits) else emptyList()),
                            )) {
                            if (hits.isNotEmpty())
                                item(key = "h:" + heading) { Box(Modifier.padding(top = 14.dp)) { Heading(heading) } }
                            itemsIndexed(hits, key = { _, e -> heading + ":" + e.key }) { i, e ->
                                val h = e.value
                                val resumeHere = h.resumeKey
                                val places =
                                    h.places.map { it.first.substringBefore(" · ") }.distinct().joinToString(" · ") +
                                        if (h.places.size > 1) " · OK to choose" else ""
                                // Each result with its poster, and on a phone what it is too. The TV shows the rest
                                // beside the list.
                                val about = h.info.about
                                val info =
                                    if (!LocalPhone.current) ""
                                    else
                                        listOf(
                                                about.line.ifBlank { h.year },
                                                about.plot.trim().let {
                                                    if (it.length > 140) it.take(140).substringBeforeLast(' ') + "…"
                                                    else it
                                                },
                                            )
                                            .filter { it.isNotBlank() }
                                            .joinToString("\n")
                                FocusRow(
                                    (if (h.favourite) "★ " else "") +
                                        h.title +
                                        if (h.year.isBlank()) "" else " (" + h.year + ")",
                                    {
                                        val details = h.details
                                        if (heading == "Movies" && details != null) {
                                            // The film's own page first, with everything about it; Play there looks for
                                            // the streams. The other places it can be watched go on the page.
                                            details()
                                            val id = state.openFilm?.id
                                            if (id != null) {
                                                val playsHere =
                                                    if (id.startsWith(Catalogue.PREFIX)) "The catalogues"
                                                    else "Your provider"
                                                state.filmPlaces = id to h.places.filter { it.first != playsHere }
                                            }
                                        } else if (
                                            heading == "Series" &&
                                                h.places.any {
                                                    it.first == "Your provider" || it.first == "The catalogues"
                                                }
                                        ) {
                                            // A series likewise: its own page first, your provider's copy before the
                                            // catalogues', the other places on the page.
                                            val here =
                                                h.places.firstOrNull { it.first == "Your provider" }
                                                    ?: h.places.first { it.first == "The catalogues" }
                                            here.second()
                                            state.backToSearch = true
                                            state.openShow?.id?.let { id ->
                                                state.showPlaces = id to h.places.filter { it !== here }
                                            }
                                        } else if (h.places.size == 1) h.places[0].second()
                                        else
                                            menu =
                                                h.title to
                                                    (h.places.toList() +
                                                        listOfNotNull(
                                                            details?.let { "Details, cast and director" to it }
                                                        ))
                                    },
                                    (if (resumeHere != null && resumeHere == state.resumeKey)
                                            Modifier.focusRequester(resume)
                                        else Modifier)
                                        .then(
                                            if (i == 0 && firstBlock == heading) Modifier.focusRequester(firstResult)
                                            else Modifier
                                        ),
                                    onFocus = {
                                        state.searchInfo =
                                            InfoCard(
                                                h.title,
                                                h.info.poster,
                                                h.info.about,
                                                h.info.catalogue,
                                                if (heading == "Movies") "movie" else "series",
                                                h.places.map { it.first },
                                            )
                                    },
                                    onHold = h.hold?.let { list -> { menu = h.title to list } },
                                    leading = {
                                        val open =
                                            h.details
                                                ?: if (heading == "Series")
                                                    h.places
                                                        .firstOrNull {
                                                            it.first == "Your provider" || it.first == "The catalogues"
                                                        }
                                                        ?.second
                                                else null
                                        Box(
                                            if (open != null)
                                                Modifier.clip(RoundedCornerShape(6.dp))
                                                    .clickable(onClickLabel = "Details", onClick = open)
                                            else Modifier
                                        ) {
                                            SearchPoster(
                                                h.info.poster,
                                                h.title,
                                                if (heading == "Movies") "movie" else "series",
                                            )
                                        }
                                    },
                                    below = if (info.isEmpty()) places else info + "\n" + places,
                                )
                            }
                        }
                        if ((wantFilms || wantShows) && (camsLeftOut > 0 || state.searchCam))
                            item(key = "cam") {
                                Box(Modifier.padding(top = 14.dp)) {
                                    FocusRow(
                                        if (state.searchCam) "Leave out cam copies"
                                        else if (camsLeftOut == 1) "1 cam copy left out"
                                        else "$camsLeftOut cam copies left out",
                                        { state.searchCam = !state.searchCam },
                                        look = Look.OTHER,
                                        below =
                                            if (state.searchCam) "Cam copies are filmed in a cinema"
                                            else "Filmed in a cinema. OK to show them",
                                    )
                                }
                            }
                        if ((wantFilms || wantShows) && (more == null || streaming == null))
                            item(key = "h:looking") {
                                Box(Modifier.padding(top = 14.dp)) {
                                    Heading("Looking in the catalogues and streaming apps…")
                                }
                            }
                    }
            }
        }
    }
}

/** One of Search's kinds (All, Movies, Series, Live TV): yellow while the remote is on it, outlined while chosen. */
@Composable
internal fun KindChip(text: String, chosen: Boolean, onClick: () -> Unit) {
    val phone = LocalPhone.current
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.clip(RoundedCornerShape(16.dp))
            .background(if (focused) Accent else if (chosen) Looks.nowCell else Panel)
            .border(
                if (chosen && !focused) 2.dp else 0.dp,
                if (chosen && !focused) Accent else Color.Transparent,
                RoundedCornerShape(16.dp),
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (focused) Color.Black else Ink,
            fontSize = if (phone) 15.sp else 16.sp,
            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

/** "Record Hardy Bucks when it's on": set before any guide lists it, or taken off. */
@Composable
private fun WishRow(title: String) {
    val context = LocalContext.current
    val on = remember(title, Wishes.changes) { Wishes.has(context, title) }
    val name =
        if (title.any { it.isUpperCase() }) title
        else title.split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    FocusRow(
        "Record " + name + " when it's on",
        {
            if (on) {
                Wishes.remove(context, title)
                kueToast(context, "Taken off: $name")
            } else {
                Wishes.add(context, name)
                kueToast(context, "Will record $name as soon as a guide lists it")
            }
        },
        look = Look.OTHER,
        below = if (on) "On · any channel" else "Any channel, as soon as a guide lists it",
        switch = on,
        drawn = SettingIcons.forLabel("Recording"),
    )
}

/** One title in Search's results, with every place it was found: your provider, the catalogues, the streaming apps. */
internal class SearchHit(val title: String, var year: String, val info: InfoCard) {
    val places = ArrayList<Pair<String, () -> Unit>>()
    var favourite = false
    /** Its own page: the details, the cast and the director. */
    var details: (() -> Unit)? = null
    var hold: List<Pair<String, () -> Unit>>? = null
    var resumeKey: String? = null
}

/**
 * Programmes whose title has [asked] in it, in the guides read so far: the provider's, and the free UK and Irish ones.
 * From the start of yesterday to a week ahead, soonest first, each channel's showing once; at most 40.
 */
internal fun searchGuides(
    library: Library,
    asked: String,
    now: Long,
    most: Int = 40,
): List<Pair<ChannelGroup, Programme>> {
    if (asked.trim().length < 3) return emptyList()
    val word = CatchUpApps.plain(asked)
    if (word.isEmpty()) return emptyList()
    val from = midnightOf(now, -1)
    val out = ArrayList<Pair<ChannelGroup, Programme>>()
    for ((id, list) in NowNext.everyKept()) {
        val group = library.groupOf[id] ?: continue
        list.filter { it.stopMs > from && CatchUpApps.plain(it.title).contains(word) }.forEach { out += group to it }
    }
    val byKey = library.groups.groupBy { FreeGuides.key(it.guideName) }
    for ((key, list) in FreeGuides.everything()) {
        val group = byKey[key]?.firstOrNull() ?: continue
        list.filter { it.stopMs > from && CatchUpApps.plain(it.title).contains(word) }.forEach { out += group to it }
    }
    // Showings now and later first, then those already gone (for catch-up).
    return out.distinctBy { it.first.id + ":" + it.second.startMs }
        .sortedWith(
            compareBy(
                { it.second.stopMs <= now },
                { if (it.second.stopMs <= now) -it.second.startMs else it.second.startMs },
            )
        )
        .take(most)
}

/**
 * Your provider's guides for the favourite channels, read where they aren't yet, so searching finds what is coming up
 * on them.
 */
internal suspend fun readFavouriteGuides(library: Library, favourites: Favourites) {
    val account = library.account ?: return
    val read = NowNext.everyKept().keys
    for (g in library.liveIndex.favourites(favourites.keys).take(60)) {
        val c = g.versions[g.start].channel
        if (c.id !in read)
            runCatching { NowNext.get(account, c.id, g.guideName) }
                .onFailure { if (it is CancellationException) throw it }
    }
}

internal const val SEARCH_ALL = "All"

internal const val SORT_BEST = "Best match"

private val cam = Regex("(^|[^A-Za-z])(HD)?CAM(RIP|Rip)?([^A-Za-z]|$)")

/**
 * A copy filmed in a cinema, by its name: "CAM Focker In-Law", "Film (2026) HDCAM", "[CAMRip] Film". Capitals only, so
 * "Cam" the film isn't one.
 */
internal fun isCam(name: String): Boolean = cam.containsMatchIn(name)

internal val SEARCH_SORTS = listOf(SORT_BEST, "Newest", "Oldest", "A–Z")

/**
 * Search's movies or series in the order picked: as found (best match), by year newest or oldest first (those without a
 * year last), or by title A to Z with a leading "The" or "A" not counted. Plain Kotlin, so it can be checked.
 */
internal fun <T> sortHits(list: List<T>, sort: String, title: (T) -> String, year: (T) -> String): List<T> {
    val yearOf: (T) -> Int? = { Regex("\\d{4}").find(year(it))?.value?.toIntOrNull() }
    return when (sort) {
        "Newest" -> list.sortedWith(compareBy<T> { yearOf(it) == null }.thenByDescending { yearOf(it) ?: 0 })
        "Oldest" -> list.sortedWith(compareBy<T> { yearOf(it) == null }.thenBy { yearOf(it) ?: 0 })
        "A–Z" -> list.sortedBy { title(it).lowercase().removePrefix("the ").removePrefix("a ").trim() }
        else -> list
    }
}

internal val SEARCH_KINDS = listOf(SEARCH_ALL, "Movies", "Series", "Live TV")

/**
 * The kinds of a person's films or series to pick from, in a row: All, then each kind with how many it has. OK on one
 * shows only those; OK on All shows them all again.
 */
@Composable
internal fun KindChips(kinds: List<Pair<String, Int>>, picked: String?, onPick: (String?) -> Unit) {
    LazyRow(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "all") { KindChip("All", picked == null) { onPick(null) } }
        items(kinds, key = { it.first }) { (k, n) ->
            KindChip("$k · $n", picked == k) { onPick(if (picked == k) null else k) }
        }
    }
}
