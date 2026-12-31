// v2026.12.31
package art.kquinn.kuetv

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import coil3.compose.AsyncImage
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A catalogue film's own page, opened from Search; Back on it comes back to Search. */
internal fun openCatFilm(state: BrowseState, item: CatItem) {
    state.openFilmCat = item
    state.openFilm =
        Film(Catalogue.PREFIX + item.id, item.name, item.poster, "", "", rating = ratingOf(item.about.rating))
    state.backToSearch = true
    state.section = Section.FILMS
}

/** A film's page, opened from a person's sheet: the page or section open before is kept, to come back to. */
internal fun openFromSheet(state: BrowseState, film: Film?, cat: CatItem?) {
    if (!state.sheetFilm) {
        state.beforeSheetFilm = state.openFilm to state.openFilmCat
        state.beforeSheetSection = state.section
    }
    state.sheetFilm = true
    state.openFilmCat = cat
    state.openFilm =
        film
            ?: cat?.let {
                Film(Catalogue.PREFIX + it.id, it.name, it.poster, "", "", rating = ratingOf(it.about.rating))
            }
    state.section = Section.FILMS
}

/** A film's page closing (Back, or its back button): to the sheet it came from, Search, or the films. */
private fun closeFilmPage(state: BrowseState) {
    state.filmJustClosed = true
    if (state.sheetFilm) {
        state.sheetFilm = false
        val (film, cat) = state.beforeSheetFilm ?: (null to null)
        state.openFilm = film
        state.openFilmCat = cat
        state.beforeSheetFilm = null
        state.beforeSheetSection?.let {
            if (it == Section.SEARCH) state.keepSearch = true
            state.section = it
        }
        state.beforeSheetSection = null
        return
    }
    state.openFilm = null
    state.openFilmCat = null
    if (state.backToSearch) {
        state.backToSearch = false
        state.keepSearch = true
        state.section = Section.SEARCH
    }
}

/** Closes a series' page: back to Search when it was opened from there, as a film's page does. */
internal fun closeShowPage(state: BrowseState) {
    state.showJustClosed = true
    state.openShow = null
    if (state.backToSearch) {
        state.backToSearch = false
        state.keepSearch = true
        state.section = Section.SEARCH
    }
}

// Catalogues

/** A series from a catalogue, as the series screens know one. */
internal fun catShow(item: CatItem) = Show(Catalogue.PREFIX + item.id, item.name, item.poster, "", item.about)

/**
 * One catalogue's films or series as posters. The first page is fetched when it is opened, and the next each time the
 * remote nears the end of what has been fetched so far.
 */
@Composable
internal fun CatalogueGrid(
    catalogue: Catalogue,
    state: BrowseState,
    resume: FocusRequester,
    onOk: (CatItem, String) -> Unit,
    modifier: Modifier,
) {
    val phone = LocalPhone.current
    val items = remember(catalogue.key) { state.catItems.getOrPut(catalogue.key) { mutableStateListOf() } }
    val grid = remember(catalogue.key) { state.catGrids.getOrPut(catalogue.key) { LazyGridState() } }
    var wanted by remember(catalogue.key) { mutableIntStateOf(0) }
    var problem by remember(catalogue.key) { mutableStateOf(false) }
    var busy by remember(catalogue.key) { mutableStateOf(false) }
    var on by remember(catalogue.key) { mutableStateOf<CatItem?>(null) }
    LaunchedEffect(catalogue.key, wanted) {
        if (catalogue.key in state.catDone) return@LaunchedEffect
        if (wanted == 0 && items.isNotEmpty()) return@LaunchedEffect
        busy = true
        try {
            val page = withContext(Dispatchers.IO) { runCatching { AddOns.page(catalogue, items.size) }.getOrNull() }
            if (page == null) {
                problem = items.isEmpty()
            } else {
                problem = false
                val have = items.mapTo(HashSet()) { it.id }
                val fresh = page.filter { have.add(it.id) }
                // A page with nothing new is the end of the catalogue.
                if (fresh.isEmpty()) state.catDone += catalogue.key else items.addAll(fresh)
            }
        } finally {
            busy = false
        }
    }
    Column(modifier) {
        Heading(
            catalogue.name +
                " · " +
                items.size +
                (if (catalogue.key in state.catDone) "" else "+") +
                (if (catalogue.type == "movie") " movies" else " series") +
                " from the catalogue"
        )
        // Like Movies' and Series' own lists: the small TV beside the strip, 5 posters across.
        if (!phone) StripWithTv { AboutStrip(on?.name, on?.about) }
        when {
            problem -> Note("This catalogue didn't answer.")
            items.isEmpty() && busy ->
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentInk)
                }
            items.isEmpty() -> Note("This catalogue is empty.")
            else -> {
                val steps = rememberGridSteps(grid, 5, items.size)
                RowsToTop {
                    LazyVerticalGrid(
                        columns = if (phone) GridCells.Adaptive(104.dp) else GridCells.Fixed(5),
                        state = grid,
                        modifier = Modifier.fillMaxSize().steps(steps).focusRestorer(),
                        contentPadding = PaddingValues(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(items, key = { _, f -> f.id }) { i, item ->
                            val key = Catalogue.PREFIX + item.id
                            // On a phone nothing takes focus, so the next page is asked for as the end scrolls into
                            // view.
                            if (phone && i >= items.size - 6) LaunchedEffect(items.size) { wanted = items.size }
                            Poster(
                                item.name,
                                item.poster,
                                { onOk(item, key) },
                                steps
                                    .spot(i, item.id)
                                    .then(if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier),
                                onFocus = {
                                    on = item
                                    if (i >= items.size - 8) wanted = items.size
                                },
                                rating = ratingOf(item.about.rating),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The rating out of 10 as five of KueTV's own stars, halves included. */
@Composable
private fun Stars(rating: Float) {
    val five = (rating / 2f).coerceIn(0f, 5f)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 5) {
            val part = (five - i).coerceIn(0f, 1f)
            Box(Modifier.size(24.dp)) {
                KueSettings.Icon(KueSettings.Icons.STAR, 24.dp, Ink.copy(alpha = 0.45f), 1.8f)
                if (part >= 0.75f) KueSettings.Icon(KueSettings.Icons.STAR, 24.dp, Ink, 1.8f, filled = true)
                else if (part >= 0.25f)
                    Box(Modifier.width(12.dp).height(24.dp).clipToBounds()) {
                        Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true)) {
                            KueSettings.Icon(KueSettings.Icons.STAR, 24.dp, Ink, 1.8f, filled = true)
                        }
                    }
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(String.format(Locale.UK, "%.1f", rating), color = Soft, fontSize = 16.sp)
    }
}

/**
 * A film's or series' own page: its wide picture across the whole page, its name, what kind it is, its stars and what
 * it is about, then the buttons; under them [rows] (a series' seasons, more like it). The picture dims once the remote
 * goes down to the rows.
 */
@Composable
internal fun TitlePage(
    name: String,
    about: About?,
    type: String,
    imdb: String?,
    poster: String,
    catalogue: Pair<String, String>?,
    modifier: Modifier,
    first: FocusRequester,
    rating: Float = ratingOf(about?.rating.orEmpty()),
    /** Its certificate ("12A", "PG-13"), in the top right; empty for none. */
    badge: String = "",
    /** Other sites' scores (Rotten Tomatoes, TMDB…), under its line. */
    scores: List<Ratings.Score> = emptyList(),
    buttons: @Composable RowScope.(Modifier) -> Unit,
    rows: LazyListScope.() -> Unit,
) {
    val phone = LocalPhone.current
    val fetched by
        produceState<CatItem?>(null, name, catalogue) {
            val (kind, id) = catalogue ?: return@produceState
            if (about != null && about.plot.isNotBlank()) return@produceState
            value = withContext(Dispatchers.IO) { runCatching { AddOns.meta(kind, id) }.getOrNull() }
        }
    val shown = if (about == null || about.plot.isBlank()) fetched?.about ?: about else about
    val picture = poster.ifBlank { fetched?.poster.orEmpty() }
    val wide by
        produceState(about?.backdrop.orEmpty(), name) {
            if (value.isBlank()) value = withContext(Dispatchers.IO) { Backdrops.of(type, name, imdb) }
        }
    var heroFocused by remember { mutableStateOf(true) }
    // With the remote on the first row of buttons, the page sits at its top, so the name is never cut off above.
    val pageList = rememberLazyListState()
    LaunchedEffect(heroFocused) { if (heroFocused) runCatching { pageList.animateScrollToItem(0) } }
    val shade by animateFloatAsState(if (heroFocused) 1f else 0.35f, label = "hero")
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Page)) {
        // The poster first, then the wide picture over it: a wide picture that isn't found leaves the poster showing.
        if (picture.isNotBlank())
            AsyncImage(
                model = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shade * 0.6f },
            )
        if (wide.isNotBlank())
            AsyncImage(
                model = wide,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shade },
            )
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Page.copy(alpha = 0.94f),
                        0.5f to Page.copy(alpha = 0.6f),
                        1f to Page.copy(alpha = 0.1f),
                    )
                )
        )
        Box(
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.45f to Color.Transparent,
                        1f to Page.copy(alpha = 0.95f),
                    )
                )
        )
        LazyColumn(
            Modifier.fillMaxSize(),
            state = pageList,
            contentPadding =
                PaddingValues(
                    start = if (phone) 14.dp else 32.dp,
                    end = if (phone) 14.dp else 20.dp,
                    top = if (phone) 12.dp else 24.dp,
                    bottom = 24.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 14.dp),
        ) {
            item(key = "hero") {
                Column(
                    Modifier.fillMaxWidth(if (phone) 1f else 0.66f).onFocusChanged { heroFocused = it.hasFocus },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Phone: smaller, and the stars left out (the line has the rating), so the buttons and "More like
                    // this" fit on the screen without scrolling. Clear of the certificate in the corner on a phone,
                    // where the name runs the width of the screen.
                    Text(
                        name,
                        color = Ink,
                        fontSize = if (phone) 20.sp else 34.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = if (phone && badge.isNotBlank()) 64.dp else 0.dp),
                    )
                    val line =
                        listOf(
                                shown?.line.orEmpty(),
                                if (type != "movie") "" else Together.ends(shown?.minutes ?: 0, System.currentTimeMillis()),
                            )
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                    if (line.isNotBlank())
                        Text(
                            line,
                            color = AccentInk,
                            fontSize = if (phone) 15.sp else 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    if (rating > 0f && !phone) Stars(rating)
                    if (scores.isNotEmpty())
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            scores.forEach { sc ->
                                Row(
                                    Modifier.background(Panel.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        sc.site + " ",
                                        color = Soft,
                                        fontSize = if (phone) 13.sp else 16.sp,
                                        maxLines = 1,
                                    )
                                    Text(
                                        sc.score,
                                        color = Ink,
                                        fontSize = if (phone) 13.sp else 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    val plot = shown?.plot.orEmpty()
                    if (plot.isNotBlank())
                        Box(Modifier.padding(top = 2.dp)) {
                            AutoScrollText(plot, Ink, if (phone) 15.sp else 18.sp, if (phone) 3 else 4, msPerDot = 45)
                        }
                    if (!phone) Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        buttons(Modifier.focusRequester(first))
                    }
                }
            }
            rows()
        }
        // The certificate, top right over the picture.
        if (badge.isNotBlank())
            Text(
                badge,
                color = Color.Black,
                fontSize = if (phone) 15.sp else 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .padding(if (phone) 10.dp else 16.dp)
                        .background(Accent, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
            )
    }
}

/** One episode: its picture with "Episode 3" across the bottom, a tick when watched, a bar when part way through. */
@Composable
internal fun EpisodeCard(
    e: Episode,
    picture: String,
    watched: Boolean,
    progress: Float?,
    onPlay: () -> Unit,
    onHold: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val wide = if (LocalPhone.current) 168.dp else 208.dp
    Column(Modifier.width(wide), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .border(
                    (3 + Looks.outlineWidth).dp,
                    if (focused) Accent else Color.Transparent,
                    RoundedCornerShape(12.dp),
                )
                .background(Looks.faint)
                .onFocusChanged { focused = it.isFocused }
                .press(onPlay, onHold)
        ) {
            if (picture.isNotBlank())
                AsyncImage(
                    model = picture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            Box(
                Modifier.fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.5f to Color.Transparent,
                            1f to Color(0xCC000000),
                        )
                    )
            )
            Text(
                "Episode " + e.number,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier =
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = if (progress != null && !watched) 12.dp else 8.dp),
            )
            val p = Played(watched, progress)
            PlayedMark(p, Modifier.align(Alignment.TopEnd).padding(6.dp))
            PlayedBar(p)
        }
        val plain = "Episode " + e.number
        if (e.title.isNotBlank() && !e.title.equals(plain, ignoreCase = true)) {
            Text(
                e.title,
                color = if (focused) AccentInk else Soft,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** More like it: a row of posters; OK on one opens its own page. */
@Composable
internal fun AlikeRow(items: List<Triple<String, String, Float>>, lookup: String = "movie", onOpen: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val phone = LocalPhone.current
        Text(
            "More like this",
            color = Ink,
            fontSize = if (phone) 20.sp else 21.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp, top = if (phone) 4.dp else 8.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(if (phone) 6.dp else 10.dp),
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) {
            itemsIndexed(items) { i, (name, poster, rating) ->
                Box(Modifier.width(if (phone) 100.dp else 150.dp)) {
                    Poster(name, poster, { onOpen(i) }, rating = rating, lookup = lookup)
                }
            }
        }
    }
}

/** A film's own page: Play, the trailer, the star, everything else under "more", and more films like it. */
@Composable
internal fun FilmPage(
    film: Film,
    about: About?,
    account: Account?,
    state: BrowseState,
    favourite: Boolean,
    alike: List<Film>,
    onPlay: () -> Unit,
    onFavourite: () -> Unit,
    /** Opens who is in it and who directed it. */
    onPeople: () -> Unit,
    /** Other places it can be watched, when opened from Search: a streaming app, the catalogues. */
    places: List<Pair<String, () -> Unit>>,
    onOpen: (Film) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    BackHandler { closeFilmPage(state) }
    val watched = remember(Watched.changes, film.url) { film.url.isNotBlank() && Watched.isWatched(context, film.url) }
    // Play asks how, when there is more than one way: here first, then the other places.
    var choosing by remember(film.id) { mutableStateOf(false) }
    if (choosing)
        OptionsBox(
            film.name,
            listOf(
                (if (film.id.startsWith(Catalogue.PREFIX)) "Play from the catalogues" else "Play from your provider") to
                    onPlay
            ) + places.map { placeChoice(it.first) to it.second },
        ) {
            choosing = false
        }
    val told by
        produceState(about, film.id) {
            if (value != null || account == null || film.id.startsWith(Catalogue.PREFIX)) return@produceState
            value =
                withContext(Dispatchers.IO) {
                        runCatching { Provider.filmAbout(account, film.id) }.getOrDefault(About())
                    }
                    .also { state.filmAbout[film.id] = it }
        }
    val poster by
        produceState(film.poster, film.id) {
            if (value.isBlank()) value = withContext(Dispatchers.IO) { PosterLookup.poster("movie", film.name) }
        }
    val first = remember { FocusRequester() }
    LaunchedEffect(film.id) {
        withFrameNanos {}
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
    val imdb = if (film.id.startsWith(Catalogue.PREFIX)) film.id.removePrefix(Catalogue.PREFIX) else null
    // Wikipedia's facts for it: by its IMDb number when known, else by its name and year; its ratings first.
    val heroRating = if (film.rating > 0f) film.rating else ratingOf(told?.rating.orEmpty())
    val page =
        rememberFacts(
            film.id,
            imdb,
            film.name,
            film.year.takeIf { it > 0 } ?: yearInName(film.name),
            series = false,
            shown = heroRating,
        )
    val facts = page.facts
    TitlePage(
        name = film.name,
        about = told,
        type = "movie",
        imdb = imdb,
        poster = poster,
        badge = certificateIn(facts),
        scores = page.scores,
        catalogue = imdb?.let { "movie" to it },
        modifier = modifier,
        first = first,
        rating = if (film.rating > 0f) film.rating else ratingOf(told?.rating.orEmpty()),
        buttons = { focusFirst ->
            HeroButton(KueSettings.Icons.BACK, null, { closeFilmPage(state) })
            HeroButton(
                KueSettings.Icons.PLAY,
                "Play",
                { if (places.isEmpty()) onPlay() else choosing = true },
                focusFirst,
                main = true,
            )
            val trailer = told?.trailer
            if (!trailer.isNullOrBlank())
                HeroButton(
                    KueSettings.Icons.VIDEO,
                    "Trailer",
                    {
                        if (!openTrailer(context, trailer))
                            kueToast(context, "Nothing on this device can play YouTube trailers.")
                    },
                )
            HeroButton(KueSettings.Icons.STAR, null, onFavourite, filled = favourite)
            // Cast and director beside the star, on the page's first row.
            HeroButton(
                KueSettings.Icons.ACCOUNT,
                "Cast",
                {
                    // From the film's facts when they are in, with photos, at once; else the movie index is asked.
                    val crew =
                        facts
                            .filter {
                                it.people.isNotEmpty() && it.label in listOf("Directed by", "Starring", "Written by")
                            }
                            .flatMap { f -> f.people.map { it to f.label } }
                    if (crew.isNotEmpty()) state.factsCast = film.name to crew else onPeople()
                },
            )
        },
    ) {
        // What can be done with it, all on the page itself.
        item(key = "actions") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
            ) {
                if (film.url.isNotBlank() && !film.id.startsWith(Catalogue.PREFIX)) {
                    item(key = "played") {
                        Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                            PlayedMark(playedOf(film.url))
                        }
                    }
                    item(key = "watched") {
                        KindChip(if (watched) "Mark as not watched" else "✓ Mark as watched", false) {
                            Watched.set(context, film.url, !watched)
                        }
                    }
                    item(key = "download") {
                        KindChip("⬇ Download", false) {
                            kueToast(
                                context,
                                Downloads.start(context, film.name, film.url)
                                    ?: ("Downloading " +
                                        film.name +
                                        ". It will be in Recordings, and carries on with the app closed."),
                            )
                        }
                    }
                    item(key = "elsewhere") {
                        KindChip("Another player", false) {
                            if (!openElsewhere(context, film.url, film.name))
                                kueToast(context, "No other video player here. Get VLC from the app store.")
                        }
                    }
                }
                item(key = "share") {
                    KindChip("Share", false) {
                        Share.title(
                            context,
                            film.name,
                            film.year.takeIf { it > 0 } ?: yearInName(film.name),
                            imdb,
                            series = false,
                        )
                    }
                }
            }
        }
        if (alike.isNotEmpty())
            item(key = "alike") {
                AlikeRow(alike.map { Triple(it.name, it.poster, it.rating) }) { i -> onOpen(alike[i]) }
            }
        // Wikipedia's facts for the film, under it, its ratings first.
        factsItems(facts, "About the film") { state.personSheet = it }
    }
}

/** A film's or series' facts and its scores from the rating sites, for its page. */
internal class PageFacts(val facts: List<FilmFacts.Fact> = emptyList(), val scores: List<Ratings.Score> = emptyList())

/**
 * A film's or series' facts for its page, looked up once: Wikipedia's (from Wikidata), and the review sites' scores
 * (Rotten Tomatoes, Metacritic and others from Wikidata; a series' own from TVmaze), shown at the top beside its own
 * rating. IMDb's only when the page shows no rating of its own ([shown]).
 */
@Composable
internal fun rememberFacts(
    key: String,
    imdb: String?,
    name: String,
    year: Int,
    series: Boolean,
    shown: Float,
): PageFacts {
    val page by
        produceState(PageFacts(), key) {
            val began = System.currentTimeMillis()
            val got = withContext(Dispatchers.IO) { runCatching { FilmFacts.of(imdb, name, year, series) } }
            Report.note(
                if (series) "Series facts" else "Film facts",
                name +
                    ": " +
                    (got.exceptionOrNull()?.let { "failed: " + it.message }
                        ?: (got.getOrNull()?.facts?.size.toString() +
                            " facts in " +
                            (System.currentTimeMillis() - began) +
                            " ms")),
            )
            val found = got.getOrNull() ?: FilmFacts.Found(emptyList())
            // Wikidata's review sites ("Metacritic 70/100"), read back from its line.
            val fromWiki =
                found.facts
                    .firstOrNull { it.label == "Ratings" }
                    ?.value
                    .orEmpty()
                    .split(" · ")
                    .filter { it.contains(' ') }
                    .map { Ratings.Score(it.substringBeforeLast(' '), it.substringAfterLast(' ')) }
            value = PageFacts(found.facts.filter { it.label != "Ratings" }, fromWiki)
            val number = imdb?.takeIf { it.startsWith("tt") } ?: found.imdb.takeIf { it.startsWith("tt") }
            val sites = withContext(Dispatchers.IO) { runCatching { Ratings.of(name, year, series, number) } }
            Report.note(
                "Ratings",
                name +
                    ": " +
                    (sites.exceptionOrNull()?.let { "failed: " + it.message }
                        ?: sites.getOrNull()?.joinToString { it.site }),
            )
            val all =
                (sites.getOrDefault(emptyList()) + fromWiki)
                    .distinctBy { it.site }
                    .filter { shown <= 0f || it.site != "IMDb" }
            value = PageFacts(found.facts.filter { it.label != "Ratings" }, all.take(5))
        }
    return page
}

/** What a place to watch is called in the Play choices: "Watch on Netflix (installed)", "Play from the catalogues". */
internal fun placeChoice(label: String): String =
    if (label == "The catalogues") "Play from the catalogues"
    else if (label.startsWith("Your provider")) label.replace(" · ", ": ")
    else if (label.startsWith("Maybe ")) "Look on " + label.removePrefix("Maybe ") else "Watch on $label"

/** The certificate among the facts ("12A"), for the corner of the page; empty when there is none. */
internal fun certificateIn(facts: List<FilmFacts.Fact>): String =
    facts
        .firstOrNull { it.label == "Certificate" }
        ?.value
        ?.substringBefore(",")
        ?.trim()
        ?.removePrefix("BBFC ")
        ?.removePrefix("MPA ")
        .orEmpty()

/**
 * A film's or series' facts on its page: across the page in two columns on a TV, larger; then each kind of people
 * (directed by, starring…) as a row of photos, OK on one opening their films.
 */
internal fun LazyListScope.factsItems(
    facts: List<FilmFacts.Fact>,
    title: String,
    onPerson: (Credits.Person) -> Unit,
) {
    if (facts.isEmpty()) return
    val words = facts.filter { it.people.isEmpty() }
    item(key = "facts") { FactsWords(title, words) }
    facts
        .filter { it.people.isNotEmpty() }
        .forEach { f ->
            item(key = "people:" + f.label) { PeopleRow(f.label, f.people, onPerson) }
        }
    item(key = "photocredits") { PhotoCredits.Row(remember(facts) { facts.flatMap { it.people } }) }
}

/**
 * The facts that are words (ratings, dates, money…), label over answer; two columns on a TV. The remote can stop on it.
 */
@Composable
private fun FactsWords(title: String, facts: List<FilmFacts.Fact>) {
    val phone = LocalPhone.current
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(if (focused) 3.dp else 0.dp, if (focused) Accent else Color.Transparent, RoundedCornerShape(16.dp))
            .background(Panel.copy(alpha = 0.88f))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .padding(horizontal = if (phone) 16.dp else 24.dp, vertical = if (phone) 14.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (phone) 10.dp else 14.dp),
    ) {
        Text(title, color = Ink, fontSize = if (phone) 20.sp else 26.sp, fontWeight = FontWeight.Bold)
        val cell: @Composable (FilmFacts.Fact, Modifier) -> Unit = { f, m ->
            Column(m) {
                Text(f.label, color = AccentInk, fontSize = if (phone) 13.sp else 16.sp, fontWeight = FontWeight.Bold)
                Text(f.value, color = Ink, fontSize = if (phone) 17.sp else 21.sp)
            }
        }
        if (phone) facts.forEach { cell(it, Modifier.fillMaxWidth()) }
        else
            facts.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    cell(pair[0], Modifier.weight(1f))
                    if (pair.size > 1) cell(pair[1], Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                }
            }
        Text("From Wikidata, as on Wikipedia", color = Soft, fontSize = 12.sp)
    }
}

/**
 * One kind of people in a film or series ("Starring"): their photos and names in a row; OK on one opens their films.
 */
@Composable
private fun PeopleRow(label: String, people: List<Credits.Person>, onPerson: (Credits.Person) -> Unit) {
    val phone = LocalPhone.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            label,
            color = Ink,
            fontSize = if (phone) 20.sp else 21.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 8.dp, top = 4.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 12.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        ) {
            items(people, key = { it.id }) { p ->
                var focused by remember { mutableStateOf(false) }
                Column(
                    Modifier.width(if (phone) 92.dp else 120.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(
                            if (focused) 3.dp else 0.dp,
                            if (focused) Accent else Color.Transparent,
                            RoundedCornerShape(12.dp),
                        )
                        .onFocusChanged { focused = it.isFocused }
                        .clickable(onClickLabel = "Their films") { onPerson(p) }
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PersonPhoto(p.photo, if (phone) 84.dp else 108.dp, if (phone) 112.dp else 144.dp)
                    Text(
                        p.name,
                        color = if (focused) AccentInk else Ink,
                        fontSize = if (phone) 13.sp else 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
