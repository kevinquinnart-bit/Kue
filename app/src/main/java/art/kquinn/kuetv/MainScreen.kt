// v2026.12.31.2
package art.kquinn.kuetv

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val ALL = "\u0000all"

internal const val FAVOURITES = "\u0000favourites"

/** Live TV's "Recently watched": the channels watched lately, newest first. */
internal const val RECENT = "\u0000recent"

/** Live TV's "Aerial TV": the TV's own aerial channels (Freely, Freeview, Saorview), each opening on the aerial. */
internal const val AERIAL = "\u0000aerial"

// "All" and "Favourites" are known inside the app by marks that can't be written to the device's
// storage as they are, so they are kept under these plain words instead.
private fun keptAs(category: String) =
    when (category) {
        ALL -> "*all"
        FAVOURITES -> "*favourites"
        AERIAL -> "*aerial"
        else -> category
    }

private fun fromKept(kept: String?) =
    when (kept) {
        null,
        "*all" -> ALL
        "*favourites" -> FAVOURITES
        "*aerial" -> AERIAL
        else -> kept
    }

/** Where the browsing screen is: the section, the category in each, how far each list is scrolled. */
internal class BrowseState(saved: Map<String, String> = emptyMap()) {
    // The app opens on Home. Each section still opens on the category it was last left on.
    var section by mutableStateOf(Section.HOME)

    /** The section last opened from Home; going back to Home lands on its tile. */
    var cameFrom by mutableStateOf(Section.LIVE)
    var liveCategory by mutableStateOf(fromKept(saved["live"]))
    var filmCategory by mutableStateOf(fromKept(saved["film"]))
    val liveCategoryList = LazyListState()
    val filmCategoryList = LazyListState()
    val channelList = LazyListState()
    val filmGrid = LazyGridState()

    /** Films being chosen by everybody in the room ([Together]). */
    var together by mutableStateOf(false)
    var round = Together.Round()

    val guide = ChannelPick()
    val catchUp = ChannelPick()

    var query by mutableStateOf("")
    val searchList = LazyListState()

    var showCategory by mutableStateOf(fromKept(saved["show"]))
    val showCategoryList = LazyListState()
    val showGrid = LazyGridState()
    var openShow by mutableStateOf<Show?>(null)

    /** A film's own page, open; with the catalogue's item when it came from one. */
    var openFilm by mutableStateOf<Film?>(null)
    var openFilmCat by mutableStateOf<CatItem?>(null)
    var filmJustClosed by mutableStateOf(false)

    /** Movies' and Series' posters as last listed. */
    val filmsListed = mutableStateOf<Listed<Film>?>(null)
    val showsListed = mutableStateOf<Listed<Show>?>(null)

    /** The film and the series the remote is on, for the lines above the posters saying what they are about. */
    var onFilm by mutableStateOf<Film?>(null)
    var onShow by mutableStateOf<Show?>(null)

    /** In Search, the film or series the remote is on, for its poster and details at the side. */
    var searchInfo by mutableStateOf<InfoCard?>(null)

    /** Recordings: the one the remote is on, told about at the side. */
    var recShown by mutableStateOf<Rec?>(null)

    /** What Search looks for: everything, or only movies, series or live TV (each section's own Search sets it). */
    var searchKind by mutableStateOf(SEARCH_ALL)
    /** How Search's movies and series are put in order: best match, newest, oldest or A to Z. */
    var searchSort by mutableStateOf(SORT_BEST)
    /** Cam copies (filmed in a cinema) shown in Search: left out unless asked for. */
    var searchCam by mutableStateOf(false)
    /**
     * The other places a film opened from Search can be watched (a streaming app, the catalogues), by the film's id.
     */
    var filmPlaces: Pair<String, List<Pair<String, () -> Unit>>>? = null
    /** The same for a series opened from Search, by the series' id. */
    var showPlaces: Pair<String, List<Pair<String, () -> Unit>>>? = null

    /** Someone in films, open on their own sheet (from Search, a film's cast, or favourite people). */
    var personSheet by mutableStateOf<Credits.Person?>(null)

    /** A film's cast and director, open on their sheet: the film's name and who is in it. */
    var castSheet by mutableStateOf<Pair<String, AddOns.People>?>(null)
    /** A film's cast and director from its facts, with their photos and parts: its name and them. */
    var factsCast by mutableStateOf<Pair<String, List<Pair<Credits.Person, String>>>?>(null)

    /** A film page opened from a person's sheet: closing it goes back to the sheet, over what was open before. */
    var sheetFilm by mutableStateOf(false)
    var beforeSheetFilm: Pair<Film?, CatItem?>? = null
    var beforeSheetSection: Section? = null

    /** A film page opened from Search: Back on it goes back to Search. */
    var backToSearch = false

    /** Coming back to Search from something opened from it: its words stay. Any other way in, the box starts empty. */
    var keepSearch = false
    // Watched by the screen, so the panel under the small TV fills in when a film's details arrive.
    val filmAbout = mutableStateMapOf<String, About>()
    val episodeList = LazyListState()
    var showJustClosed by mutableStateOf(false)
    val loadedEpisodes = HashMap<String, List<Episode>>()

    /** The row or poster that was sent to the player; focus returns to it. */
    var resumeKey by mutableStateOf<String?>(null)

    /** Set when ◀ in the player comes back to the Live TV list: it is scrolled to the channel that was playing. */
    var jumpLive = false

    /**
     * What has been fetched of each catalogue so far, where each one's grid is scrolled to, and the ones fetched to the
     * end.
     */
    val catItems = HashMap<String, SnapshotStateList<CatItem>>()
    val catGrids = HashMap<String, LazyGridState>()
    val catDone = HashSet<String>()

    /** Putting the favourite channels in order: on, and the channel picked up to move (null when none is). */
    var sorting by mutableStateOf(false)
    var picked by mutableStateOf<String?>(null)

    /** The part of Settings open: null for the list of parts. */
    var settingsPage by mutableStateOf<String?>(null)
    /** Picking channels to hide in Live TV: the rows picked so far; null when not picking. */
    var hiding by mutableStateOf<Set<String>?>(null)

    /** The channel the remote is on in Live TV, for the picture and programme details beside the list. */
    var liveOn by mutableStateOf<ChannelGroup?>(null)
}

/** The width of the picture column on the right of a TV screen: the same on every section, and on Home. */
internal val SIDE_WIDTH = 300.dp

/** The small TV's way into full screen: what OK on it does, and where the remote lands on it after Back. */
class SmallTvLink(val open: (() -> Unit)?, val back: FocusRequester?)

val LocalSmallTv = staticCompositionLocalOf { SmallTvLink(null, null) }

/**
 * The small TV, drawn by Movies and Series themselves beside the strip about the poster the remote is on, so the rows
 * of posters run the full width under it. Null when it is turned off or nothing has played.
 */
internal val LocalSideTv = staticCompositionLocalOf<(@Composable (Modifier) -> Unit)?> { null }

/** The key the player is opened with from the small TV, so Back lands on the small TV again. */
private const val SMALL_TV_KEY = "smalltv"
/** Where the TV is isn't asked until this long after the bar shows. */
private const val ASK_TOWN_MS = 4_000L

/**
 * The bar along the top of a TV screen, as on Freely: KueTV's mark, then the sections by name, with Search and Settings
 * as pictures at the end. The section shown is lit; coming up into the bar lands on it. OK opens one.
 */
@Composable
private fun TopBar(
    section: Section,
    focus: FocusRequester,
    bar: BarReach,
    /** ▼ from the bar: onto the first thing in the section, whichever name the remote is on. */
    onDown: () -> Boolean,
    exit: FocusRequester,
    onPick: (Section) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // A tap on it (phone, or a touch screen) goes Home, as in every Kue app; the remote doesn't stop on it.
        KueLogo(26.dp, Modifier.pointerInput(Unit) { detectTapGestures { onPick(Section.HOME) } })
        Spacer(Modifier.width(10.dp))
        val pictures = listOf(Section.SEARCH, Section.SETTINGS)
        val sections = Section.entries.filter { it !in pictures } + pictures
        BoxWithConstraints(Modifier.weight(1f)) {
            // The whole bar shows, Settings included, so nothing runs off the end. Where the names and their pictures
            // don't both fit, the pictures go; after that the names get a little smaller.
            val usual = LocalTextStyle.current.merge(TextStyle(fontSize = BAR_NAME, fontWeight = FontWeight.Bold))
            val measurer = rememberTextMeasurer(cacheSize = 16)
            val named = sections.filter { it != Section.SETTINGS }
            val density = LocalDensity.current
            val names =
                with(density) {
                    (named.map { it.label } + Exit.NAME)
                        .sumOf { measurer.measure(UiLang.tr(it), usual, softWrap = false, maxLines = 1).size.width }
                        .toDp()
                }
            // The gaps, Settings' picture and Exit's, which it always has.
            val rest = (BAR_SIDE * 2 + 2.dp) * (sections.size + 1) + 22.dp + 6.dp + BAR_PICTURE + 8.dp
            // Larger text gives way first: names never get smaller than they may with the text at its standard size.
            val least = minOf(0.75f, 0.75f * Choices.textSizeScales[0] / LocalTextScale.current)
            val pictured = names + rest + BAR_PICTURE * named.size <= maxWidth
            val shrink = if (pictured) 1f else ((maxWidth - rest) / names * 0.99f).coerceIn(least, 1f)
            Row(
                Modifier.focusProperties { onEnter = { runCatching { focus.requestFocus() } } }
                    .focusGroup()
                    .onArrow(Key.DirectionDown, onDown)
                    .onFocusChanged { bar.inside = it.hasFocus },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    sections.forEach { s ->
                        if (s == Section.SEARCH) Spacer(Modifier.width(4.dp))
                        // Search by its name, so it is easy to find; Settings is always a picture.
                        BarItem(
                            s,
                            s == section,
                            s == Section.SETTINGS,
                            if (s == section) Modifier.focusRequester(focus) else Modifier,
                            bar,
                            pictured,
                            BAR_NAME * shrink,
                        ) {
                            onPick(s)
                        }
                    }
                }
                // Outside the scrolling, so it is always in sight, however large the names.
                Spacer(Modifier.width(8.dp))
                BarExit(Modifier.focusRequester(exit), bar, BAR_NAME * shrink)
            }
        }
        // The time and the weather, at the right of the bar.
        val time by
            produceState(barClock()) {
                while (true) {
                    value = barClock()
                    delay(60_000L - System.currentTimeMillis() % 60_000L)
                }
            }
        val barContext = LocalContext.current
        LaunchedEffect(time, Towns.changes) { Weather.refresh(barContext) }
        // Asked once in each home, when KueTV has settled.
        LaunchedEffect(Unit) {
            delay(ASK_TOWN_MS)
            if (withContext(Dispatchers.IO) { Towns.asking(barContext) }) Towns.open = true
        }
        if (Towns.open) Towns.Box { Towns.open = false }
        // Where the TV is decides its aerial list (a TV moved to Ireland gets Saorview's numbers).
        LaunchedEffect(Weather.country) {
            if (Weather.country != null) withContext(Dispatchers.IO) { runCatching { AerialLists.repick(barContext) } }
        }
        Weather.now?.let {
            // KueTV's own weather picture, then the temperature.
            KueIcon(Weather.sky, Soft, Modifier.padding(start = 10.dp).size(18.dp))
            Text(
                it,
                color = Soft,
                fontSize = 16.sp,
                maxLines = 1,
                modifier = Modifier.padding(start = 4.dp, end = 10.dp),
            )
        }
        Text(
            time,
            color = Ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(start = 10.dp),
        )
    }
}

/** The top bar: a name's usual size, the room at each side of it, and the room its picture takes. */
private val BAR_NAME = 14.sp
private val BAR_SIDE = 8.dp
private val BAR_PICTURE = 20.dp

/** Where a strip [wide] across, scrolled to [now], goes to show [from] to [to] of it; [now] when it does already. */
internal fun stripScroll(now: Int, wide: Int, from: Int, to: Int): Int =
    when {
        from < now -> from.coerceAtLeast(0)
        to > now + wide -> to - wide
        else -> now
    }

/** When the top bar can take the remote: plain values, read at the moment the remote moves. */
internal class BarReach {
    var inside = false
    var up = false
    var placing = false
}

/** One section in the top bar: yellow with the remote on it, a dark pill when it is the one shown. */
@Composable
private fun BarItem(
    section: Section,
    chosen: Boolean,
    picture: Boolean,
    modifier: Modifier,
    bar: BarReach,
    /** Whether there is room for the section's picture in front of its name. */
    pictured: Boolean,
    nameSize: TextUnit,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val ink =
        when {
            focused -> Color.Black
            chosen -> Tones.section(section.label).hereInk
            else -> Ink
        }
    val name = UiLang.tr(section.label)
    Row(
        // Asked each time the remote moves: reachable from inside the bar, with ▲, or when KueTV puts the remote there.
        modifier
            .focusProperties { canFocus = bar.inside || bar.up || bar.placing }
            .clip(shape)
            .focusRing(focused, shape)
            .background(
                if (focused) Brush.linearGradient(listOf(Accent, Accent))
                else if (chosen) Tones.section(section.label).here
                else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)),
                shape,
            )
            .onFocusChanged { focused = it.isFocused }
            .press(onClick, null)
            .then(if (picture) Modifier.semantics { contentDescription = name } else Modifier)
            .padding(horizontal = BAR_SIDE, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picture) SectionIcon(section, ink, Modifier.size(22.dp))
        else {
            // Each section's own drawn picture in front of its name, as on Home's tiles.
            if (pictured) {
                SectionIcon(
                    section,
                    if (focused || chosen) ink else Tones.section(section.label).ink,
                    Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                section.label,
                color = ink,
                fontSize = nameSize,
                fontWeight = if (chosen || focused) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}

/** Exit, last in the top bar with an edge of its own: to the TV's own home screen. */
@Composable
private fun BarExit(modifier: Modifier, bar: BarReach, nameSize: TextUnit) {
    val context = LocalContext.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val ink = if (focused) Color.Black else Ink
    Row(
        modifier
            .focusProperties { canFocus = bar.inside || bar.up || bar.placing }
            .clip(shape)
            .focusRing(focused, shape)
            .background(if (focused) Accent else Color.Transparent, shape)
            .border(1.dp, if (focused) Accent else Soft, shape)
            .onFocusChanged { focused = it.isFocused }
            .press({ Exit.press(context) }, null)
            .padding(horizontal = BAR_SIDE, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KueSettings.Icon(Exit.ICON, 16.dp, ink, width = 2.2f)
        Spacer(Modifier.width(4.dp))
        Text(Exit.NAME, color = ink, fontSize = nameSize, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Where the TV Guide (or Catch-up) is: the category, the channel opened, and any date-and-time step. */
internal class ChannelPick {
    var category by mutableStateOf(ALL)

    /** The TV Guide's day: 0 today, 1 tomorrow, -1 yesterday. */
    var guideDay = 0
    val categoryList = LazyListState()
    val channelList = LazyListState()
    val programmeList = LazyListState()
    var open by mutableStateOf<Channel?>(null)

    /**
     * Catch-up: the show open on a channel's page (its name as [CatchUpApps.plain] writes it), or null for all its
     * shows.
     */
    var openShow by mutableStateOf<String?>(null)

    /** Null: the programme list. -1: choosing a day. Otherwise: choosing a time on the day that starts then. */
    var pickDay by mutableStateOf<Long?>(null)

    /** Set when a channel's page has just been closed, so focus goes back to that channel's row. */
    var justClosed by mutableStateOf(false)
    val loaded = HashMap<String, List<Programme>>()
}

@Composable
internal fun MainScreen(
    library: Library,
    state: BrowseState,
    favourites: Favourites,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    onEdit: () -> Unit,
    onReload: () -> Unit,
    onDriveSignIn: () -> Unit,
    onAddOns: () -> Unit,
    onReport: () -> Unit,
    onCategories: () -> Unit,
    onAbout: () -> Unit,
    onHealth: () -> Unit,
    onFree: () -> Unit,
    onAccount: (AddOnAccount) -> Unit,
    onAddLink: () -> Unit,
    extras: SettingsExtras = SettingsExtras(),
) {
    val context = LocalContext.current
    // The category in each section, kept for the next time the app opens.
    LaunchedEffect(state.liveCategory, state.filmCategory, state.showCategory) {
        Place.keep(
            context,
            mapOf(
                "live" to keptAs(state.liveCategory),
                "film" to keptAs(state.filmCategory),
                "show" to keptAs(state.showCategory),
            ),
        )
    }
    // A category that has just been hidden can't stay the one being shown.
    LaunchedEffect(library) {
        // Posters listed from the lists before these are let go of, or both would be in memory.
        if (state.section != Section.FILMS) state.filmsListed.value = null
        if (state.section != Section.SERIES) state.showsListed.value = null
        // (A topic such as Sport, and all the free channels, aren't the provider's categories either: they stay, or
        // coming back from a channel in Sport, or the lists changing, put Live TV back on All.)
        if (
            state.liveCategory != ALL &&
                state.liveCategory != FAVOURITES &&
                state.liveCategory != RECENT &&
                !state.liveCategory.startsWith(MyCategories.PREFIX) &&
                !state.liveCategory.startsWith(Topics.PREFIX) &&
                state.liveCategory != Library.FREE_ALL &&
                state.liveCategory != AERIAL &&
                library.liveCategories.none { it.id == state.liveCategory }
        )
            state.liveCategory = ALL
        // A catalogue isn't one of the provider's categories, and is left alone.
        if (
            state.filmCategory != ALL &&
                state.filmCategory != FAVOURITES &&
                !state.filmCategory.startsWith(Catalogue.PREFIX) &&
                library.filmCategories.none { it.id == state.filmCategory }
        )
            state.filmCategory = ALL
        if (
            state.showCategory != ALL &&
                state.showCategory != FAVOURITES &&
                !state.showCategory.startsWith(Catalogue.PREFIX) &&
                library.showCategories.none { it.id == state.showCategory }
        )
            state.showCategory = ALL
        for (pick in listOf(state.guide, state.catchUp)) {
            if (
                pick.category != ALL &&
                    pick.category != FAVOURITES &&
                    library.liveCategories.none { it.id == pick.category }
            )
                pick.category = ALL
        }
    }
    // With add-ons added, a film or episode asks them for streams first. With none, nothing changes.
    val addOns = remember(AddOnStore.changes) { AddOnStore.all(context) }
    val subtitleLang = remember(Choices.changes) { Langs.of(Choices.subtitleLang(context)) }
    val finder: (String, String, Int?, Int?) -> (suspend () -> Search)? =
        remember(addOns, subtitleLang) {
            { type, name, season, episode -> streamFinder(addOns, type, name, season, episode, subtitleLang) }
        }
    // The lists of films and series to browse beyond the provider's own: the film index's, and each add-on's.
    val catalogues by
        produceState(AddOns.lastCatalogues, addOns) {
            value =
                withContext(Dispatchers.IO) {
                    runCatching { AddOns.catalogues(addOns) }.getOrDefault(AddOns.lastCatalogues)
                }
        }
    val catCategory: (Catalogue) -> Category = { c ->
        Category(c.key, "More: " + c.name + if (c.from.isBlank()) "" else " · " + c.from)
    }
    val filmCatalogues = remember(catalogues) { catalogues.filter { it.type == "movie" } }
    val showCatalogues = remember(catalogues) { catalogues.filter { it.type == "series" } }
    // The provider's films by their plain titles, to tell whether it has a copy of a film found in a catalogue. Worked
    // out when Movies or Search is first opened, not as KueTV opens: it is one more long job at its busiest moment.
    var titlesWanted by remember { mutableStateOf(false) }
    if (state.section == Section.FILMS || state.section == Section.SEARCH) SideEffect { titlesWanted = true }
    val providerByTitle by
        produceState<Map<String, List<Film>>>(emptyMap(), library, titlesWanted) {
            if (titlesWanted)
                value = withContext(Dispatchers.Default) { library.films.groupBy { AddOns.titleKey(it.name) } }
        }
    /**
     * OK on a film from a catalogue: with a copy at the provider too, the user gets the choice; otherwise the add-ons
     * play it.
     */
    val playCat: (CatItem, String) -> Unit = { item, key ->
        val year = item.about.year.take(4).toIntOrNull()
        val mine =
            providerByTitle[AddOns.titleKey(item.name)]?.firstOrNull { f ->
                val theirs = AddOns.titleYear(f.name)
                theirs == null || year == null || abs(theirs - year) <= 1
            }
        // Asked for by name and the catalogue's year, so a newer film of the same name isn't taken for it.
        val asked =
            if (year != null && AddOns.titleYear(item.name) == null) item.name + " (" + year + ")" else item.name
        onPlay(
            listOf(
                Playable(
                    item.name,
                    mine?.url.orEmpty(),
                    find = finder("movie", asked, null, null),
                    poster = item.poster,
                )
            ),
            0,
            false,
            key,
        )
    }
    var section by state::section
    val liveCategory = state.liveCategory
    val filmCategory = state.filmCategory
    val login = library.account != null
    val favs = favourites.keys
    val resumeKey = state.resumeKey
    val scope = rememberCoroutineScope()
    val menuFocus = remember { FocusRequester() }
    val homeFocus = remember { FocusRequester() }
    val panels = remember { Panels() }
    val bar = remember { BarReach() }
    panels.bar = bar
    // Settings' first page: its search, beside the page's name.
    val settingsTop = remember { FocusRequester() }
    val resume = remember { FocusRequester() }
    // The section shown before this one; null until the screen has been shown once.
    val before = remember { arrayOfNulls<Section>(1) }
    val shownOnce = remember { booleanArrayOf(false) }
    // The small TV, before anything has been played since KueTV opened: the channel watched last time.
    LaunchedEffect(library) {
        if (LastLive.item != null) return@LaunchedEffect
        library.liveIndex
            .at(Recent.all(context))
            .firstOrNull()
            ?.takeIf { AddOns.showable(it.lightest.url) }
            ?.let { LastLive.item = Playable(it.name, it.lightest.url) }
    }
    // Films and Series always open on Favourites (All when there are none), each list from its top. Live TV opens on
    // the category it was last in. Coming back from the player isn't opening a section, so it stays where it was.
    LaunchedEffect(section) {
        if (before[0] != section && !(!shownOnce[0] && state.resumeKey != null)) {
            // Each section opens on Favourites when there are any. Worked out away from the screen: done on it, it held
            // the TV up for 9 seconds at switch-on.
            val favGroups = withContext(Dispatchers.Default) { library.liveIndex.favourites(favs) }
            val liveFavs = favGroups.isNotEmpty()
            // Catch-up only when a favourite has catch-up, so it never opens on an empty list.
            val catchUpFavs = liveFavs
            when (section) {
                Section.LIVE ->
                    if (liveFavs && state.liveCategory != FAVOURITES) {
                        state.liveCategory = FAVOURITES
                        launch { runCatching { state.liveCategoryList.scrollToItem(0) } }
                        launch { runCatching { state.channelList.scrollToItem(0) } }
                    }
                Section.GUIDE,
                Section.CATCHUP -> {
                    val pick = if (section == Section.GUIDE) state.guide else state.catchUp
                    if (
                        (if (section == Section.GUIDE) liveFavs else catchUpFavs) &&
                            pick.open == null &&
                            pick.category != FAVOURITES
                    ) {
                        pick.category = FAVOURITES
                        launch { runCatching { pick.categoryList.scrollToItem(0) } }
                        launch { runCatching { pick.channelList.scrollToItem(0) } }
                    }
                }
                Section.FILMS -> {
                    // Films and Series open on All; Favourites is a press away.
                    state.filmCategory = ALL
                    launch { runCatching { state.filmCategoryList.scrollToItem(0) } }
                    launch { runCatching { state.filmGrid.scrollToItem(0) } }
                }
                Section.SERIES ->
                    if (state.openShow == null) {
                        state.showCategory = ALL
                        launch { runCatching { state.showCategoryList.scrollToItem(0) } }
                        launch { runCatching { state.showGrid.scrollToItem(0) } }
                    }
                else -> Unit
            }
        }
        withFrameNanos {}
        withFrameNanos {}
        val first = !shownOnce[0]
        shownOnce[0] = true
        val previous = before[0]
        before[0] = section
        // Back from the player: onto what was playing. Otherwise (or if that row has gone): Home's tile,
        // or the menu when a section has just been opened from Home.
        if (first && state.resumeKey != null && runCatching { resume.requestFocus() }.getOrDefault(false))
            return@LaunchedEffect
        when {
            section == Section.HOME -> runCatching { homeFocus.requestFocus() }
            first || previous == Section.HOME -> {
                // Onto the section's name in the bar along the top.
                panels.zone = Zone.MENU
                withFrameNanos {}
                withFrameNanos {}
                bar.placing = true
                runCatching { menuFocus.requestFocus() }
                bar.placing = false
            }
        }
    }
    // Which column the remote is in, worked out once each move has settled. While a folded edge
    // opens, nothing has focus for a moment; that leaves the column as it was.
    LaunchedEffect(panels.menuHas, panels.catsHas, panels.anyHas) {
        withFrameNanos {}
        panels.zone =
            when {
                panels.menuHas -> Zone.MENU
                panels.catsHas -> Zone.CATEGORIES
                panels.anyHas -> Zone.CONTENT
                else -> panels.zone
            }
    }
    // Landed on the menu's folded edge: once it has opened, onto the section being shown.
    LaunchedEffect(panels.menuWanted) {
        if (!panels.menuWanted) return@LaunchedEffect
        withFrameNanos {}
        withFrameNanos {}
        runCatching { menuFocus.requestFocus() }
        // The remote is in the menu now: say so before the "opening" mark goes, or for a moment the menu
        // counts as shut, is taken away with the remote on it, and the remote is lost.
        panels.zone = Zone.MENU
        panels.menuWanted = false
    }
    // Back from any section goes to Home. A page open inside a section (a channel's guide, a series) closes first.
    // As the TV's home screen, Back on Home has nowhere to go: it lands on Exit, the way to the TV's own.
    val onTv = !LocalPhone.current
    val isHome by
        produceState(false, TvHome.changes) {
            value = onTv && withContext(Dispatchers.Default) { Exit.homeIsKueTv(context) }
        }
    val exitFocus = remember { FocusRequester() }
    BackHandler(enabled = section == Section.HOME && isHome) {
        // From the rows below, the first only goes back among the tiles, to the one last used.
        repeat(2) { runCatching { exitFocus.requestFocus() } }
    }
    // Staying after all: the remote goes back to Exit.
    val asked = remember { BooleanArray(1) }
    LaunchedEffect(Exit.asking) {
        if (!Exit.asking && asked[0]) {
            withFrameNanos {}
            bar.placing = true
            repeat(2) { runCatching { exitFocus.requestFocus() } }
            bar.placing = false
        }
        asked[0] = Exit.asking
    }
    BackHandler(enabled = section != Section.HOME) {
        state.cameFrom = section
        section = Section.HOME
    }
    // A film or episode from "Carry on watching": a film is found again in the lists, so its add-ons can be asked.
    val carryOn: (Positions.Watching) -> Unit = { w ->
        val film = library.films.firstOrNull { it.url == w.url }
        val episode = Regex("^(.*) · S(\\d+) E(\\d+)$").find(w.name)
        val item =
            when {
                film != null ->
                    Playable(film.name, film.url, find = finder("movie", film.name, null, null), poster = film.poster)
                // An episode: the add-ons are asked by its name, as on the series' own page, with your provider's copy
                // (when there is one) among the streams. Before, one from your provider was played from there alone, so
                // when the provider was down nothing else was tried.
                episode != null ->
                    Playable(
                        w.name,
                        if (w.url.startsWith(Playable.NO_ADDRESS)) "" else w.url,
                        find =
                            finder(
                                "series",
                                episode.groupValues[1],
                                episode.groupValues[2].toIntOrNull(),
                                episode.groupValues[3].toIntOrNull(),
                            ),
                        poster = w.poster,
                    )
                w.url.startsWith(Playable.NO_ADDRESS) ->
                    Playable(w.name, "", find = finder("movie", w.name, null, null), poster = w.poster)
                else -> Playable(w.name, w.url, poster = w.poster)
            }
        onPlay(listOf(item), 0, false, "carry:" + w.url)
    }
    // A film or episode tapped on KueTV's panel on KuePhone's home screen.
    LaunchedEffect(KuePanels.carry) {
        val url = KuePanels.carry ?: return@LaunchedEffect
        KuePanels.carry = null
        Positions.watching(context, Int.MAX_VALUE).firstOrNull { it.url == url }?.let { carryOn(it) }
    }
    val openFromHome: (Section) -> Unit = { s ->
        state.cameFrom = s
        section = s
    }

    val phone = LocalPhone.current
    // The chosen section's screen. Where it sits is decided underneath, by TV or phone.
    // A spare button on the remote asked for a part of KueTV.
    LaunchedEffect(SpareKeys.asked) {
        val asked = SpareKeys.asked ?: return@LaunchedEffect
        SpareKeys.asked = null
        Section.entries.firstOrNull { it.label == asked }?.let { section = it }
    }
    // A film's cast, and a person's films, on sheets over whatever is open. Hidden while a film opened from a person's
    // sheet is on screen; closing that film brings the sheet back.
    val sheetPerson = state.personSheet
    val sheetCast = state.castSheet
    // A cast asked for on a film's page shows even over a film opened from a person's sheet; choosing someone there
    // opens their sheet.
    val sheetFactsCast = state.factsCast
    val fromCast: (Credits.Person) -> Unit = {
        state.castSheet = null
        state.factsCast = null
        state.sheetFilm = false
        state.personSheet = it
    }
    if (sheetFactsCast != null)
        FactsCastSheet(sheetFactsCast.first, sheetFactsCast.second, fromCast) { state.factsCast = null }
    else if (sheetCast != null)
        CastSheet(sheetCast.first, sheetCast.second, onPerson = fromCast) { state.castSheet = null }
    else if (!state.sheetFilm && sheetPerson != null)
        PersonSheet(sheetPerson, library.films, state) { state.personSheet = null }
    val body: @Composable Pane.() -> Unit = {
        when (section) {
            Section.HOME ->
                HomeScreen(
                    library,
                    state,
                    favourites,
                    homeFocus,
                    resume,
                    onPlay,
                    openFromHome,
                    carryOn,
                    fill(),
                    onFilm = { film ->
                        onPlay(
                            listOf(
                                Playable(
                                    film.name,
                                    film.url,
                                    find = finder("movie", film.name, null, null),
                                    poster = film.poster,
                                )
                            ),
                            0,
                            false,
                            "homefilm:" + film.id,
                        )
                    },
                    onShow = { show ->
                        state.openShow = show
                        section = Section.SERIES
                    },
                    exit = exitFocus,
                )
            Section.LIVE -> {
                var menuChannel by remember { mutableStateOf<ChannelGroup?>(null) }
                var focusNext by remember { mutableStateOf<String?>(null) }
                val nextFocus = remember { FocusRequester() }
                val profileNow = Profiles.changes
                val mine = remember(MyCategories.changes, profileNow) { MyCategories.all(context) }
                // Grouped (the usual): a handful of topics, free channels in with the rest. Otherwise the provider's
                // own list.
                val grouped = remember(Choices.changes) { Choices.groupedLive(context) }
                val index = library.liveIndex
                val categoryTopic = index.categoryTopic
                val topicCats = index.topicCats
                // A topic opened with OK shows the provider's (and free lists') own sections filed under it, each with
                // how many channels it has: "UK | Premier League Hub" under Sport. Hold OK on a section hides it.
                var openTopic by
                    remember(grouped) {
                        mutableStateOf(
                            if (!grouped) null
                            else if (liveCategory.startsWith(Topics.PREFIX)) null else categoryTopic[liveCategory]
                        )
                    }
                val sectionCounts = index.sectionCounts
                val sections =
                    remember(library, categoryTopic, openTopic) {
                        val topic = openTopic ?: return@remember emptyList()
                        library.liveCategories
                            .filter { categoryTopic[it.id] == topic && (sectionCounts[it.id] ?: 0) > 0 }
                            .map { Category(it.id, "   › " + it.name + " · " + sectionCounts[it.id]) }
                    }
                val sectionIds = remember(sections) { sections.mapTo(HashSet()) { it.id } }
                // A section hidden from here, kept a while so it can be brought straight back (id to name).
                var justHidden by remember { mutableStateOf<Pair<String, String>?>(null) }
                /** Hides one of the provider's sections, and shows its topic instead. */
                val hideSection: (String) -> Unit = { id ->
                    val name = library.liveCategories.firstOrNull { it.id == id }?.name ?: id
                    Choices.hidden(context, "live", Choices.hidden(context, "live") + id)
                    if (state.liveCategory == id) state.liveCategory = Topics.PREFIX + (openTopic ?: "")
                    justHidden = id to name
                    Report.note("Lists", "section hidden from Live TV: $name")
                }
                // Holding on a section asks first: it is easy to hold by mistake.
                var askHide by remember { mutableStateOf<String?>(null) }
                askHide?.let { id ->
                    val name = library.liveCategories.firstOrNull { it.id == id }?.name ?: id
                    AskBox(
                        "Hide the section \"$name\"?",
                        "All its channels go from Live TV. Settings › Channels and guide › Categories brings it back.",
                        yes = "Hide it",
                        no = "Keep it",
                        onYes = {
                            askHide = null
                            hideSection(id)
                        },
                        onNo = { askHide = null },
                    )
                }
                val columnCats =
                    if (grouped)
                        topicCats.flatMap { t ->
                            val open = t.id == Topics.PREFIX + openTopic
                            listOf(Category(t.id, t.name + if (open) "  ▾" else "  ▸")) +
                                if (open) sections else emptyList()
                        }
                    else library.liveCategories
                // For checking the topics from a computer: each category's name, its topic and how many channels it
                // has.
                LaunchedEffect(library) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val counts = library.channels.groupingBy { it.categoryId }.eachCount()
                            val text =
                                library.liveCategories.joinToString("\n") { c ->
                                    (counts[c.id] ?: 0).toString() +
                                        "\t" +
                                        categoryTopic[c.id] +
                                        "\t" +
                                        c.id +
                                        "\t" +
                                        c.name
                                }
                            File(context.getExternalFilesDir(null), "live-categories.txt").writeText(text)
                        }
                    }
                }
                // TV with an aerial: the aerial's channels are a category of their own, after Recently watched.
                val aerialHere by
                    produceState(false) {
                        value =
                            withContext(Dispatchers.Default) {
                                runCatching { Aerial.available(context) }.getOrDefault(false)
                            }
                    }
                Categories(
                    listOf(Category(RECENT, "Recently watched")) +
                        (if (aerialHere && !phone) listOf(Category(AERIAL, "Aerial TV · free to air"))
                        else emptyList()) +
                        mine.map { Category(it.id, it.name) } +
                        columnCats,
                    liveCategory,
                    state.liveCategoryList,
                    // OK on a topic opens or closes its sections, and shows the whole topic.
                    onPress = { id ->
                        if (grouped && id.startsWith(Topics.PREFIX)) {
                            val topic = id.removePrefix(Topics.PREFIX)
                            openTopic = if (openTopic == topic) null else topic
                        }
                        if (id != state.liveCategory) {
                            state.liveCategory = id
                            scope.launch { state.channelList.scrollToItem(0) }
                        }
                    },
                    onHold = { id -> if (id in sectionIds) askHide = id },
                    search =
                        "Search channels" to
                            {
                                state.query = ""
                                state.searchKind = "Live TV"
                                section = Section.SEARCH
                            },
                ) {
                    if (it != state.liveCategory) {
                        state.liveCategory = it
                        scope.launch { state.channelList.scrollToItem(0) }
                    }
                }
                // One row for each channel: its 4K, FHD, HD and SD versions are kept together behind it.
                val recentNow = if (liveCategory == RECENT) Recent.changes else -1
                val shown =
                    remember(
                        library,
                        liveCategory,
                        favs,
                        favourites.order,
                        recentNow,
                        mine,
                        categoryTopic,
                        ChannelOrder.changes,
                    ) {
                        val favSet = index.favourites(favs)
                        val isFav: (ChannelGroup) -> Boolean = { g -> g in favSet }
                        val favRank: (ChannelGroup) -> Int = { g ->
                            favourites.rank(g.versions.map { Favourites.key(it.channel, login) })
                        }
                        when {
                            // One of the user's own categories: its channels in the order they were added.
                            liveCategory.startsWith(MyCategories.PREFIX) ->
                                mine
                                    .firstOrNull { it.id == liveCategory }
                                    ?.channels
                                    .orEmpty()
                                    .mapNotNull { id -> index.byId[id] }
                            // A topic: every channel filed under a category of that topic, the provider's first, then
                            // free ones.
                            liveCategory.startsWith(Topics.PREFIX) ->
                                index.byTopic[liveCategory.removePrefix(Topics.PREFIX)].orEmpty()
                            else ->
                                when (liveCategory) {
                                    ALL -> library.groups
                                    RECENT -> index.at(Recent.all(context))
                                    // Favourites in the user's own order.
                                    FAVOURITES -> index.favouritesInOrder(favs, favourites::rank)
                                    Library.FREE_ALL -> index.free
                                    else -> index.byCategory[liveCategory].orEmpty()
                                }
                        }.let { list ->
                            val order =
                                if (liveCategory == FAVOURITES || liveCategory == RECENT) emptyList()
                                else ChannelOrder.of(context, liveCategory)
                            if (order.isNotEmpty())
                                return@let ChannelOrder.apply(
                                    list.partition(isFav).let { (fav, rest) -> fav.sortedBy(favRank) + rest },
                                    order,
                                ) {
                                    it.id
                                }
                            // Every other category: its favourite channels first, in the order set in Favourites, then
                            // the rest.
                            if (
                                liveCategory == FAVOURITES ||
                                    liveCategory == RECENT ||
                                    liveCategory.startsWith(MyCategories.PREFIX)
                            )
                                list
                            else list.partition(isFav).let { (fav, rest) -> fav.sortedBy(favRank) + rest }
                        }
                    }
                // Made only when a channel is chosen: making one for every channel in the category (thousands in All)
                // each time the category changed held the screen up, so the list was slow to follow the categories.
                val playables =
                    remember(shown) { lazy { shown.map { livePlayable(it, library.account, library.serverAheadSec) } } }
                // Come from the player with ◀: the list moves to the channel that was playing, and the remote lands on
                // it.
                LaunchedEffect(shown) {
                    if (!state.jumpLive) return@LaunchedEffect
                    state.jumpLive = false
                    val at = shown.indexOfFirst { "live:" + it.id == state.resumeKey }
                    if (at < 0) return@LaunchedEffect
                    runCatching { state.channelList.scrollToItem((at - 3).coerceAtLeast(0)) }
                    withFrameNanos {}
                    withFrameNanos {}
                    runCatching { resume.requestFocus() }
                }
                val channelsList: @Composable (Modifier) -> Unit = { m ->
                    // Favourites can be put in the user's own order: pick one up, move it, put it down.
                    val sortable = liveCategory != RECENT && shown.size > 1
                    val sorting = sortable && state.sorting
                    BackHandler(enabled = sorting) {
                        state.sorting = false
                        state.picked = null
                    }
                    // Picking channels to hide: Back stops picking, hiding nothing.
                    val hiding = state.hiding
                    BackHandler(enabled = hiding != null) { state.hiding = null }
                    val hideNow: () -> Unit = {
                        val picked = state.hiding.orEmpty()
                        val ids = picked.mapNotNull { index.byId[it] }.flatMap { g -> g.versions.map { it.channel.id } }
                        HiddenChannels.hide(context, ids)
                        state.hiding = null
                        kueToast(
                            context,
                            "Hidden " +
                                picked.size +
                                (if (picked.size == 1) " channel" else " channels") +
                                ". Settings › Categories › Hidden channels brings them back.",
                        )
                    }
                    /** Moves the picked channel to [to] in the list, and keeps that as the order. */
                    val moveTo: (Int) -> Unit = { to ->
                        val from = shown.indexOfFirst { it.id == state.picked }
                        if (from >= 0 && liveCategory != FAVOURITES)
                            ChannelOrder.move(context, liveCategory, shown.map { it.id }, from, to)
                        else if (from >= 0 && to in shown.indices && to != from) {
                            val list = shown.toMutableList()
                            list.add(to, list.removeAt(from))
                            favourites.putInOrder(list.map { Favourites.key(it.versions[0].channel, login) })
                        }
                    }
                    // Hold OK on a channel: what can be done with it, in a short list.
                    menuChannel?.let { ch ->
                        ChannelMenu(
                            ch,
                            login,
                            favourites,
                            mine,
                            onClose = { menuChannel = null },
                            onPickToHide = { state.hiding = setOf(ch.id) },
                            // Hold OK on a favourite: Move picks it up straight away, in place of a Sort button at the
                            // top of the list.
                            onMove =
                                if (sortable)
                                    ({
                                        state.sorting = true
                                        state.picked = ch.id
                                    })
                                else null,
                            // Starred (or taken off): the remote moves on to the channel that was under it, wherever
                            // the list now puts it.
                            onFavourite = {
                                focusNext = shown.getOrNull(shown.indexOfFirst { it.id == ch.id } + 1)?.id
                            },
                        )
                    }
                    // The channel the remote should move to next, after starring one.
                    LaunchedEffect(focusNext, shown) {
                        val id = focusNext ?: return@LaunchedEffect
                        val at = shown.indexOfFirst { it.id == id }
                        if (at < 0) {
                            focusNext = null
                            return@LaunchedEffect
                        }
                        val seen = state.channelList.layoutInfo.visibleItemsInfo.map { it.index }
                        if (at !in seen.drop(1).dropLast(1)) state.channelList.scrollToItem((at - 2).coerceAtLeast(0))
                        withFrameNanos {}
                        withFrameNanos {}
                        runCatching { nextFocus.requestFocus() }
                        focusNext = null
                    }
                    // A channel number typed on the remote's number keys: a moment after the last key, the remote goes
                    // to that row.
                    var typed by remember { mutableStateOf("") }
                    var jumpTo by remember { mutableIntStateOf(-1) }
                    val jumpFocus = remember { FocusRequester() }
                    LaunchedEffect(typed) {
                        if (typed.isEmpty()) return@LaunchedEffect
                        delay(1_500)
                        val n = typed.toIntOrNull() ?: 0
                        typed = ""
                        if (n in 1..shown.size) {
                            state.channelList.scrollToItem((n - 3).coerceAtLeast(0))
                            jumpTo = n - 1
                            withFrameNanos {}
                            withFrameNanos {}
                            runCatching { jumpFocus.requestFocus() }
                        } else {
                            kueToast(
                                context,
                                "There is no channel $n in this list. It has ${shown.size}.",
                                long = false,
                            )
                        }
                    }
                    Column(m) {
                        Heading(
                            when {
                                typed.isNotEmpty() -> "Channel $typed…"
                                hiding != null ->
                                    hiding.size.toString() +
                                        " picked. " +
                                        (if (phone) "Tap" else "OK on") +
                                        " a channel to pick it or not. Back to stop."
                                sorting && state.picked != null ->
                                    "Moving. " +
                                        if (phone) "Tap where it should go." else "▲ ▼ to move it, OK to put it down."
                                sorting ->
                                    (if (phone) "Tap a channel to pick it up." else "OK on a channel to pick it up.") +
                                        " Back when done."
                                else -> (if (shown.size == 1) "1 channel" else "${shown.size} channels") + menuHint()
                            }
                        )
                        if (hiding != null) {
                            FocusRow("Hide the " + hiding.size + " picked", hideNow, look = Look.MAIN)
                        }
                        // On one of a topic's sections: a plain button to hide it (as well as holding on the section).
                        if (liveCategory in sectionIds && hiding == null) {
                            val name = library.liveCategories.firstOrNull { it.id == liveCategory }?.name ?: ""
                            FocusRow(
                                "Hide the section \"$name\"",
                                { askHide = liveCategory },
                                look = Look.OTHER,
                                below = "Settings › Categories brings it back",
                            )
                        }
                        // Just hidden: one press brings it back.
                        justHidden?.let { (id, name) ->
                            if (hiding == null && id in Choices.hidden(context, "live"))
                                FocusRow(
                                    "Bring back \"$name\"",
                                    {
                                        Choices.hidden(context, "live", Choices.hidden(context, "live") - id)
                                        justHidden = null
                                        Report.note("Lists", "section brought back: $name")
                                    },
                                    look = Look.MAIN,
                                    below = "Hidden just now",
                                )
                        }
                        // A new category starts its list afresh: ▶ from the categories lands on its first channel, not
                        // on the place the remote was in the last list.
                        androidx.compose.runtime.key(liveCategory) {
                            LazyColumn(
                                Modifier.fillMaxSize().focusRestorer().onPreviewKeyEvent { e ->
                                    // The number keys: a channel by its place in the list.
                                    val digit = digitOf(e.nativeKeyEvent.keyCode)
                                    if (digit >= 0 && !sorting) {
                                        if (e.type == KeyEventType.KeyDown && typed.length < 4) typed += digit
                                        return@onPreviewKeyEvent true
                                    }
                                    // A picked-up channel moves with ▲ ▼, and the remote stays on it.
                                    if (!sorting || state.picked == null) return@onPreviewKeyEvent false
                                    if (e.key != Key.DirectionUp && e.key != Key.DirectionDown)
                                        return@onPreviewKeyEvent false
                                    if (e.type == KeyEventType.KeyDown) {
                                        val from = shown.indexOfFirst { it.id == state.picked }
                                        val to = from + if (e.key == Key.DirectionUp) -1 else 1
                                        moveTo(to)
                                        if (
                                            to in shown.indices &&
                                                state.channelList.layoutInfo.visibleItemsInfo.let { v ->
                                                    v.firstOrNull()?.index ?: 0 >= to ||
                                                        (v.lastOrNull()?.index ?: 0) <= to
                                                }
                                        ) {
                                            scope.launch { state.channelList.scrollToItem((to - 2).coerceAtLeast(0)) }
                                        }
                                    }
                                    true
                                },
                                state = state.channelList,
                            ) {
                                itemsIndexed(shown, key = { _, c -> c.id }) { i, channel ->
                                    val key = "live:" + channel.id
                                    val favKeys = channel.versions.map { Favourites.key(it.channel, login) }
                                    val isPicked = sorting && state.picked == channel.id
                                    val toHide = hiding != null && channel.id in hiding
                                    FocusRow(
                                        (if (hiding != null) (if (toHide) "☑ " else "☐ ")
                                        else if (isPicked) "↕ " else if (favKeys.any { it in favs }) "★ " else "") +
                                            channel.name,
                                        {
                                            when {
                                                hiding != null ->
                                                    state.hiding =
                                                        if (toHide) hiding - channel.id else hiding + channel.id
                                                !sorting -> onPlay(playables.value, i, true, key)
                                                state.picked == null -> state.picked = channel.id
                                                // Put down: moving is over.
                                                state.picked == channel.id -> {
                                                    state.picked = null
                                                    state.sorting = false
                                                }
                                                // Phone: tapping another channel puts the picked one there.
                                                else -> {
                                                    moveTo(i)
                                                    state.picked = null
                                                    state.sorting = false
                                                }
                                            }
                                        },
                                        (if (key == resumeKey) Modifier.focusRequester(resume) else Modifier)
                                            .then(if (i == jumpTo) Modifier.focusRequester(jumpFocus) else Modifier)
                                            .then(
                                                if (channel.id == focusNext) Modifier.focusRequester(nextFocus)
                                                else Modifier
                                            ),
                                        chosen = isPicked || toHide,
                                        onFocus = { state.liveOn = channel },
                                        onHold = if (sorting || hiding != null) null else ({ menuChannel = channel }),
                                        tag = channel.place,
                                        leading = { Logo(channel.logo) },
                                        below =
                                            nowLine(
                                                library.account,
                                                channel.versions[channel.start].channel.id,
                                                channel.guideName,
                                            ),
                                        bar =
                                            NowNext.cached(channel.versions[channel.start].channel.id)
                                                ?.let { g ->
                                                    val at = System.currentTimeMillis()
                                                    g.firstOrNull { it.startMs <= at && it.stopMs > at }
                                                }
                                                ?.let {
                                                    (System.currentTimeMillis() - it.startMs).toFloat() /
                                                        (it.stopMs - it.startMs).coerceAtLeast(1)
                                                },
                                        playing =
                                            LastLive.item.let { l ->
                                                l != null &&
                                                    (channel.versions.any { it.channel.url == l.url } ||
                                                        channel.name == l.name)
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
                // Aerial TV: the aerial's own channels in place of the provider's.
                val list: @Composable (Modifier) -> Unit = { m ->
                    if (liveCategory == AERIAL)
                        AerialChannels(
                            m,
                            library,
                            resume,
                            resumeKey,
                            onFocus = { state.liveOn = it },
                            onPlayed = { state.resumeKey = it },
                        )
                    else channelsList(m)
                }
                if (phone) {
                    list(fill())
                } else {
                    // TV: the list takes the left half; the channel the remote is on plays top right, what is on it
                    // below.
                    Row(fill(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        list(Modifier.weight(1f).fillMaxHeight())
                        // With the remote off the list (in the categories), the details are of the channel playing.
                        val playingGroup = remember(LastLive.item, library) { LastLive.item?.let { index.playing(it) } }
                        LivePreview(
                            state.liveOn ?: playingGroup,
                            library.account,
                            Modifier.width(SIDE_WIDTH).fillMaxHeight(),
                        )
                    }
                }
            }
            Section.FILMS -> {
                // A film's own page fills the width; the categories come back with it closed.
                val openFilm = state.openFilm
                if (openFilm == null)
                    Categories(
                        library.filmCategories + filmCatalogues.map(catCategory),
                        filmCategory,
                        state.filmCategoryList,
                        search =
                            "Search movies" to
                                {
                                    state.query = ""
                                    state.searchKind = "Movies"
                                    section = Section.SEARCH
                                },
                    ) {
                        if (it != state.filmCategory) {
                            state.filmCategory = it
                            scope.launch { state.filmGrid.scrollToItem(0) }
                        }
                    }
                val filmCatalogue = filmCatalogues.firstOrNull { it.key == filmCategory }
                if (openFilm == null && filmCatalogue != null)
                    CatalogueGrid(
                        filmCatalogue,
                        state,
                        resume,
                        { item, key ->
                            // A film from a catalogue opens its own page too.
                            state.resumeKey = key
                            state.openFilmCat = item
                            state.openFilm =
                                Film(
                                    Catalogue.PREFIX + item.id,
                                    item.name,
                                    item.poster,
                                    filmCatalogue.key,
                                    "",
                                    rating = ratingOf(item.about.rating),
                                )
                        },
                        fill(),
                    )
                else {
                    val sort = remember(Listing.changes) { Listing.sort(context) }
                    val hideWatched = remember(Listing.changes) { Listing.hideWatched(context) }
                    val watchedNow = Watched.changes
                    KeepListed(
                        state.filmsListed,
                        listOf(
                            library.number,
                            filmCategory,
                            if (filmCategory == FAVOURITES) favs else null,
                            sort,
                            if (hideWatched) watchedNow else null,
                        ),
                        { it.id },
                    ) {
                        val inCategory =
                            when (filmCategory) {
                                ALL -> library.films
                                FAVOURITES -> library.favouriteFilms(favs)
                                else -> library.films.filter { it.categoryId == filmCategory }
                            }
                        Listing.sorted(
                            if (hideWatched) inCategory.filter { !Watched.isWatched(context, it.url) } else inCategory,
                            sort,
                            { it.name },
                            { it.added },
                            { it.rating },
                            { it.year },
                        )
                    }
                    val listed = state.filmsListed.value
                    val shown = listed?.items.orEmpty()
                    // Hold OK on a film: a short list of what can be done with it.
                    var menuFilm by remember { mutableStateOf<Film?>(null) }
                    // Cast and director: whose films to list (with true for a director), and the lists once found.
                    var peopleOf by remember { mutableStateOf<Film?>(null) }
                    LaunchedEffect(peopleOf) {
                        val film = peopleOf ?: return@LaunchedEffect
                        kueToast(context, "Asking the movie index who is in it…", long = false)
                        val found =
                            withContext(Dispatchers.IO) {
                                runCatching { AddOns.people("movie", film.name) }.getOrNull()
                            }
                        peopleOf = null
                        if (found == null) {
                            kueToast(context, "The movie index doesn't know who is in " + film.name + ".")
                            return@LaunchedEffect
                        }
                        // On their own sheet, with photos.
                        state.castSheet = film.name to found
                    }
                    menuFilm?.let { film ->
                        val favKey = Favourites.key(film, login)
                        TitleMenu(
                            film.name,
                            favourite = favKey in favs,
                            watched = Watched.isWatched(context, film.url),
                            trailer = state.filmAbout[film.id]?.trailer,
                            askTrailer =
                                library.account?.let { account ->
                                    suspend {
                                        Provider.filmAbout(account, film.id)
                                            .also { state.filmAbout[film.id] = it }
                                            .trailer
                                    }
                                },
                            playUrl = film.url,
                            onPlay = {
                                onPlay(
                                    listOf(
                                        Playable(
                                            film.name,
                                            film.url,
                                            find = finder("movie", film.name, null, null),
                                            poster = film.poster,
                                        )
                                    ),
                                    0,
                                    false,
                                    "film:" + film.id,
                                )
                            },
                            onFavourite = { favourites.toggle(favKey) },
                            onWatched = { Watched.set(context, film.url, !Watched.isWatched(context, film.url)) },
                            onClose = { menuFilm = null },
                            onPeople = { peopleOf = film },
                        )
                    }
                    if (openFilm != null) {
                        val cat = state.openFilmCat
                        val playIt = {
                            if (cat != null) playCat(cat, "film:" + openFilm.id)
                            else
                                onPlay(
                                    listOf(
                                        Playable(
                                            openFilm.name,
                                            openFilm.url,
                                            find = finder("movie", openFilm.name, null, null),
                                            poster = openFilm.poster,
                                        )
                                    ),
                                    0,
                                    false,
                                    "film:" + openFilm.id,
                                )
                        }
                        // Like it: the provider's films in the same category, the most like it first by rating.
                        val alike by
                            keyedState(openFilm.id to library.number, { emptyList<Film>() }) {
                                value =
                                    withContext(Dispatchers.Default) {
                                        library.films
                                            .filter { it.categoryId == openFilm.categoryId && it.id != openFilm.id }
                                            .sortedByDescending { it.rating }
                                            .take(24)
                                    }
                            }
                        // A fresh page for each film: produceState doesn't start again from its first value when its
                        // keys change, so it would keep the film before's.
                        key(openFilm.id) {
                            FilmPage(
                                openFilm,
                                cat?.about ?: state.filmAbout[openFilm.id],
                                library.account,
                                state,
                                favourite = Favourites.key(openFilm, login) in favs,
                                alike = alike,
                                onPlay = playIt,
                                onFavourite = { favourites.toggle(Favourites.key(openFilm, login)) },
                                onPeople = { peopleOf = openFilm },
                                places = state.filmPlaces?.takeIf { it.first == openFilm.id }?.second.orEmpty(),
                                onOpen = { other ->
                                    state.openFilmCat = null
                                    state.openFilm = other
                                },
                                modifier = fill(),
                            )
                        }
                    } else if (state.together)
                        Together.Page(
                            shown,
                            state,
                            library.account,
                            context,
                            fill(),
                            onOpen = {
                                state.openFilmCat = null
                                state.openFilm = it
                            },
                            onClose = {
                                state.together = false
                                state.round = Together.Round()
                            },
                        )
                    else
                        Column(fill()) {
                            LaunchedEffect(Unit) {
                                if (!state.filmJustClosed) return@LaunchedEffect
                                state.filmJustClosed = false
                                withFrameNanos {}
                                withFrameNanos {}
                                runCatching { resume.requestFocus() }
                            }
                            Heading(
                                when {
                                    listed == null -> "Movies"
                                    shown.size == 1 -> "1 movie"
                                    else -> "${shown.size} movies"
                                } + menuHint()
                            )
                            // ▼ from the chips is to the posters and ▲ from the posters back, not to the small TV off
                            // to the side; ▶ goes to that.
                            val chips = remember { FocusRequester() }
                            val posters = remember { FocusRequester() }
                            ListingChips(watchedToo = true, chips, "Choose together" to { state.together = true }) {
                                posters.take()
                            }
                            // Until the remote is on a film in this list, the first one is told about, so the box is
                            // never empty.
                            val onFilm = state.onFilm?.takeIf { listed?.has(it.id) == true } ?: shown.firstOrNull()
                            val account = library.account
                            if (!phone) {
                                // What the film the remote is on is about, asked for once it has been stayed on for a
                                // moment.
                                val about by
                                    keyedState(onFilm?.id, { onFilm?.let { state.filmAbout[it.id] } }) {
                                        if (value != null || onFilm == null || account == null) return@keyedState
                                        delay(600)
                                        value =
                                            withContext(Dispatchers.IO) {
                                                    runCatching { Provider.filmAbout(account, onFilm.id) }
                                                        .getOrDefault(About())
                                                }
                                                .also { state.filmAbout[onFilm.id] = it }
                                    }
                                StripWithTv(chips) {
                                    AboutStrip(
                                        onFilm?.name,
                                        about,
                                        onFilm?.poster.orEmpty(),
                                        onFilm?.let { f ->
                                            if (f.id.startsWith(Catalogue.PREFIX))
                                                "movie" to f.id.removePrefix(Catalogue.PREFIX)
                                            else null
                                        },
                                    )
                                }
                            }
                            val steps = rememberGridSteps(state.filmGrid, 5, shown.size, chips)
                            RowsToTop {
                                LazyVerticalGrid(
                                    columns =
                                        if (LocalPhone.current) GridCells.Adaptive(104.dp) else GridCells.Fixed(5),
                                    state = state.filmGrid,
                                    modifier =
                                        Modifier.fillMaxSize().focusRequester(posters).steps(steps).focusRestorer(),
                                    contentPadding = PaddingValues(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    itemsIndexed(shown, key = { _, it -> it.id }) { at, film ->
                                        val key = "film:" + film.id
                                        val favKey = Favourites.key(film, login)
                                        Poster(
                                            film.name,
                                            film.poster,
                                            // OK opens the film's own page; Play is there.
                                            {
                                                state.resumeKey = key
                                                state.openFilmCat = null
                                                state.openFilm = film
                                            },
                                            steps
                                                .spot(at, film.id)
                                                .then(
                                                    if (key == resumeKey) Modifier.focusRequester(resume) else Modifier
                                                ),
                                            favourite = favKey in favs,
                                            onHold = { menuFilm = film },
                                            onFocus = { state.onFilm = film },
                                            rating = film.rating,
                                            lookup = "movie",
                                            watched = watchedNow >= 0 && Watched.isWatched(context, film.url),
                                            progress = Positions.changes.let { Positions.progress(context, film.url) },
                                        )
                                    }
                                }
                            }
                        }
                }
            }
            Section.SERIES ->
                SeriesPane(library, state, favourites, resume, finder, onPlay, showCatalogues, catCategory)
            Section.GUIDE -> ChannelGuide(library, false, state.guide, state, favs, resume, onPlay, favourites)
            Section.CATCHUP -> ChannelGuide(library, true, state.catchUp, state, favs, resume, onPlay, favourites)
            Section.SEARCH ->
                SearchPane(library, state, resume, finder, onPlay, playCat, favourites) { show ->
                    state.openShow = show
                    section = Section.SERIES
                }
            Section.RECORDINGS -> RecordingsPane(library, state, resume, onPlay)
            Section.APPS -> TvAppsPane()
            Section.SETTINGS ->
                CompositionLocalProvider(LocalSettingIcons provides true) {
                    // Settings is split into parts. The first page lists the parts; OK opens one; Back returns to the
                    // list.
                    val page = state.settingsPage
                    val pageFirst = remember { FocusRequester() }
                    val backTo = remember { FocusRequester() }
                    val leftFrom = remember { arrayOfNulls<String>(1) }
                    LaunchedEffect(page) {
                        if (phone) return@LaunchedEffect
                        withFrameNanos {}
                        withFrameNanos {}
                        if (page != null) runCatching { pageFirst.requestFocus() }
                        else if (leftFrom[0] != null) runCatching { backTo.requestFocus() }
                    }
                    val close: () -> Unit = {
                        leftFrom[0] = state.settingsPage
                        state.settingsPage = null
                    }
                    BackHandler(enabled = page != null) { close() }
                    val drive = remember(Recordings.changes) { Recordings.drive(context) }
                    val notWorking = Health.results.count { it.state == Check.DEAD }
                    val freeCount = remember(FreeStore.changes) { FreeStore.all(context).size }
                    val paired = remember(Sync.changes) { Sync.key(context).isNotEmpty() }
                    val savedProviders = remember(Providers.changes) { Providers.all(context) }
                    val profile = remember(Profiles.changes) { Profiles.current(context) }
                    // What each page holds, and how it is set now.
                    val recordOnNow = remember(Choices.changes) { RecordOn.choice(context) }
                    val subtitlesNow = remember(Choices.changes) { Choices.subtitles(context) }
                    val summaries =
                        mapOf(
                            SettingsPlan.WATCHING to "Subtitles " + if (subtitlesNow) "on" else "off",
                            SettingsPlan.CHANNELS to "Favourites · Categories",
                            SettingsPlan.PROVIDER to if (savedProviders.isEmpty()) "Not set up" else "Signed in",
                            SettingsPlan.RECORDING to
                                "Records " + RecordOn.words(RecordOn.resolve(recordOnNow, RecordOn.kind(context))),
                            SettingsPlan.MOVIES to
                                when (addOns.size) {
                                    0 -> "No add-ons yet"
                                    1 -> "1 add-on"
                                    else -> addOns.size.toString() + " add-ons"
                                },
                            SettingsPlan.PHONE_TV to
                                "Sync " +
                                    if (!paired) "off"
                                    else
                                        when (Sync.direction(context)) {
                                            Sync.SEND -> "to the " + (if (phone) "TV" else "phone")
                                            Sync.TAKE -> "from the " + (if (phone) "TV" else "phone")
                                            else -> "both ways"
                                        },
                            SettingsPlan.THIS_TV to "The TV's settings",
                            SettingsPlan.LOOK to
                                (if (UiLang.code == "en") "" else UiLang.name(UiLang.code) + " · ") +
                                    Looks.schemes[Looks.scheme].name +
                                    " · " +
                                    Looks.themes[Looks.theme],
                            SettingsPlan.YOURS to "Profile: " + profile.name + if (profile.kids) " (kids)" else "",
                            SettingsPlan.BACKUP to
                                when {
                                    !drive.isSetUp -> "Not set up"
                                    drive.signedIn -> "Signed in"
                                    else -> "Not signed in"
                                },
                            SettingsPlan.VPN to
                                remember(Vpn.changes, Vpn.level, PhoneLink.changes) { vpnLine(context) },
                            SettingsPlan.HELP to
                                if (notWorking == 0) "Version " + BuildConfig.VERSION_NAME
                                else "$notWorking not working",
                        )
                    Column(
                        // The rows can run past the bottom of a TV screen, so the list scrolls as the remote moves down
                        // it.
                        fill().verticalScroll(rememberScrollState()),
                        // A gap between the cards and rows on the TV too, as in KueSounds and KueVault.
                        verticalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 6.dp),
                    ) {
                        if (page == null) {
                            // Search all settings: type a word, and every setting it is in is listed with where it
                            // lives; OK goes straight there, with its section open.
                            var settingsQuery by remember { mutableStateOf<String?>(null) }
                            // Between the search and the boxes: ▼ to the first box, ▲ from any in the top row back.
                            val firstBox = remember { FocusRequester() }
                            val typedQuery = settingsQuery
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) { Heading("Settings") }
                                // Beside the page's name, as in KueSounds, so the boxes have the screen.
                                if (typedQuery == null)
                                    HeroButton(
                                        KueSettings.Icons.SEARCH,
                                        "Search all settings",
                                        { settingsQuery = "" },
                                        Modifier.focusRequester(settingsTop),
                                    )
                            }
                            if (typedQuery != null) {
                                Field("Search all settings", typedQuery) { settingsQuery = it }
                                val hits =
                                    remember(typedQuery) {
                                        SettingsIndex.find(typedQuery).filter {
                                            when (it.label) {
                                                SettingsIndex.IRISH -> library.hasIrish
                                                UpdateSwitch.LABEL -> UpdateSwitch.suits(context)
                                                else -> true
                                            }
                                        }
                                    }
                                if (typedQuery.isNotBlank() && hits.isEmpty()) Note("Nothing found.")
                                for (e in hits) {
                                    FocusRow(
                                        e.label,
                                        {
                                            settingsQuery = null
                                            if (e.page == SettingsPlan.VPN) Vpn.screenOpen = true
                                            else {
                                                leftFrom[0] = null
                                                state.settingsPage = e.page
                                            }
                                        },
                                        look = Look.OTHER,
                                        below = "Settings › " + e.trail.ifBlank { e.label },
                                    )
                                }
                                FocusRow("Close the search", { settingsQuery = null }, look = Look.OTHER)
                            }
                            // The subjects, a box each, the most used first.
                            val subjects =
                                SettingsPlan.pages.filterNot { (it.tvOnly && phone) || (it.phoneOnly && !phone) }
                            val across = if (phone) 2 else 3
                            Column(
                                Modifier.focusProperties {
                                        onEnter = {
                                            if (requestedFocusDirection == FocusDirection.Down) firstBox.take()
                                        }
                                        onExit = {
                                            when (requestedFocusDirection) {
                                                FocusDirection.Up -> settingsTop.take()
                                                // A row's end is its end, but for the small TV beside it.
                                                FocusDirection.Left -> cancelFocusChange()
                                                FocusDirection.Right ->
                                                    if (LastLive.item == null || !Choices.smallTv(context))
                                                        cancelFocusChange()
                                            }
                                        }
                                    }
                                    .focusGroup()
                                    .padding(if (phone) 0.dp else 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                subjects.chunked(across).forEach { line ->
                                    Row(
                                        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                        horizontalArrangement = Arrangement.spacedBy(if (phone) 10.dp else 12.dp),
                                    ) {
                                        // As tall as the wordiest box in the row needs.
                                        line.forEach { p ->
                                            SubjectTile(
                                                p.name,
                                                p.icon,
                                                summaries[p.name].orEmpty(),
                                                Tones.settings(p.name),
                                                {
                                                    if (p.name == SettingsPlan.VPN) Vpn.screenOpen = true
                                                    else {
                                                        leftFrom[0] = null
                                                        state.settingsPage = p.name
                                                    }
                                                },
                                                Modifier.weight(1f)
                                                    .fillMaxHeight()
                                                    .heightIn(min = if (phone) 100.dp else 74.dp)
                                                    .then(
                                                        if (p.name == leftFrom[0]) Modifier.focusRequester(backTo)
                                                        else Modifier
                                                    )
                                                    .then(
                                                        if (p === subjects.first()) Modifier.focusRequester(firstBox)
                                                        else Modifier
                                                    ),
                                            )
                                        }
                                        repeat(across - line.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        } else {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Tones.settings(page).fill)
                                    .padding(horizontal = 16.dp, vertical = if (phone) 12.dp else 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                SettingsPlan.pages
                                    .firstOrNull { it.name == page }
                                    ?.let { KueSettings.Icon(it.icon, 30.dp, Tones.settings(page).sign, 2f) }
                                Text(
                                    UiLang.tr(page),
                                    color = Tones.settings(page).words,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                            // The remote lands on the page's first row.
                            val first: () -> Modifier = { Modifier }
                            val sub: @Composable (String) -> Unit = {
                                Box(Modifier.padding(top = 14.dp)) { Heading(it) }
                            }
                            // Each part's sections fold away: OK on a section's name opens it in place, OK again closes
                            // it. A section opened from Search all settings is open already. Each section a panel,
                            // always open, on the page the plan puts it.
                            val from = remember { arrayOf("") }
                            val fold: @Composable (String, @Composable () -> Unit) -> Unit = { title, content ->
                                if (SettingsPlan.place(from[0], title) == page) SettingsPanel(title, content)
                            }
                            // ▼ goes through every section in turn, then to the button under them.
                            val pageEnd = remember { FlowEnd() }
                            // The remote lands on the page's first row, whichever section it is in.
                            SectionFlow(12.dp, Modifier.focusRequester(pageFirst).focusGroup(), pageEnd) {
                                for (old in SettingsPlan.sources(page, phone)) androidx.compose.runtime.key(old) {
                                    from[0] = old
                                    when (old) {
                                        SettingsPlan.START ->
                                            fold(if (phone) "The TV from this phone" else "Opening with the TV") {
                                                // On the phone: its buttons, and the TV to standby, over the Wi-Fi.
                                                if (phone) {
                                                    FocusRow(
                                                        RemotePage.NAME,
                                                        { RemotePage.open = true },
                                                        look = Look.OTHER,
                                                    )
                                                    var asleep by remember { mutableStateOf(false) }
                                                    FocusRow(
                                                        if (asleep) "Finding the TV…" else "Put the TV to sleep",
                                                        {
                                                            if (!asleep) {
                                                                asleep = true
                                                                scope.launch {
                                                                    val said =
                                                                        withContext(Dispatchers.IO) {
                                                                            TvRemote.sleepFromPhone(context)
                                                                        }
                                                                    asleep = false
                                                                    kueToast(context, said)
                                                                }
                                                            }
                                                        },
                                                        look = Look.OTHER,
                                                    )
                                                    // Voice search for the TV: said here, searched there.
                                                    val searchTv = rememberVoice { words ->
                                                        scope.launch {
                                                            kueToast(
                                                                context,
                                                                withContext(Dispatchers.IO) {
                                                                    TvRemote.searchFromPhone(context, words)
                                                                },
                                                            )
                                                        }
                                                    }
                                                    if (searchTv != null)
                                                        FocusRow("Search the TV by voice", searchTv, look = Look.OTHER)
                                                    // The TV opening KueTV when it comes on, switched on from here. The
                                                    // steps are shown in place, so whoever does it knows what to do.
                                                    var guide by remember { mutableStateOf(false) }
                                                    var starting by remember { mutableStateOf("") }
                                                    var outcome by remember { mutableStateOf("") }
                                                    FocusRow(
                                                        "Make the TV open KueTV",
                                                        { guide = !guide },
                                                        look = Look.OTHER,
                                                    )
                                                    if (guide) {
                                                        for (line in TvStart.stepsOnPhone) Note(line)
                                                        FocusRow(
                                                            starting.ifEmpty { "Start" },
                                                            {
                                                                if (starting.isEmpty()) {
                                                                    starting = "Finding the TV…"
                                                                    outcome = ""
                                                                    scope.launch {
                                                                        outcome =
                                                                            withContext(Dispatchers.IO) {
                                                                                TvStart.fromPhone(context) { step ->
                                                                                    scope.launch { starting = step }
                                                                                }
                                                                            }
                                                                        starting = ""
                                                                    }
                                                                }
                                                            },
                                                            look = Look.MAIN,
                                                        )
                                                        if (outcome.isNotEmpty()) Note(outcome)
                                                    }
                                                } else {
                                                    // On the TV: whether it opens KueTV when it comes on, and the steps
                                                    // to switch it on, in place.
                                                    var homeOn by remember { mutableStateOf(Launcher.isHome(context)) }
                                                    var guide by remember { mutableStateOf(false) }
                                                    // Looked at again while the steps are open: it turns on as soon as
                                                    // the phone has done it.
                                                    if (guide && !homeOn)
                                                        LaunchedEffect(Unit) {
                                                            while (!homeOn) {
                                                                delay(2_000)
                                                                homeOn = Launcher.isHome(context)
                                                            }
                                                        }
                                                    FocusRow(
                                                        "Opens with the TV",
                                                        { if (!homeOn) guide = !guide },
                                                        look = Look.OTHER,
                                                        switch = homeOn,
                                                    )
                                                    if (guide && !homeOn) {
                                                        for (line in TvStart.stepsOnTv(isFire(context))) Note(line)
                                                        FocusRow(
                                                            "Open Developer options",
                                                            {
                                                                if (!Launcher.openTvSettings(context, developer = true))
                                                                    kueToast(
                                                                        context,
                                                                        TvStart.revealDeveloper(isFire(context)),
                                                                    )
                                                            },
                                                            look = Look.OTHER,
                                                        )
                                                        // Switched on from the TV itself.
                                                        var switching by remember { mutableStateOf("") }
                                                        var switched by remember { mutableStateOf("") }
                                                        val tvScope = rememberCoroutineScope()
                                                        FocusRow(
                                                            switching.ifEmpty { "Switch on" },
                                                            {
                                                                if (switching.isEmpty()) {
                                                                    switching = "Asking the TV…"
                                                                    switched = ""
                                                                    tvScope.launch {
                                                                        switched =
                                                                            withContext(Dispatchers.IO) {
                                                                                TvStart.onTv(context) { step ->
                                                                                    tvScope.launch { switching = step }
                                                                                }
                                                                            }
                                                                        switching = ""
                                                                        homeOn = Launcher.isHome(context)
                                                                    }
                                                                }
                                                            },
                                                            look = Look.MAIN,
                                                        )
                                                        if (switched.isNotEmpty()) Note(switched)
                                                    }
                                                    // KueTV as the TV's own home screen: the TV opens it whenever it
                                                    // starts, with nothing of KueTV's needing to run
                                                    // first. Any Android TV or Google TV; not Fire TV.
                                                    if (!isFire(context)) TvHomeRows(context)
                                                }
                                            }
                                        SettingsPlan.REMINDERS ->
                                            fold("Programme reminders") {
                                                val reminders = remember(Reminders.changes) { Reminders.all(context) }
                                                if (reminders.isEmpty()) Note("None set.")
                                                val clock = SimpleDateFormat("EEE d MMM, HH:mm", Locale.UK)
                                                for (r in reminders) {
                                                    FocusRow(
                                                        r.title,
                                                        {},
                                                        look = Look.OTHER,
                                                        below = r.channel + " · " + clock.format(Date(r.startMs)),
                                                        onHold = { Reminders.remove(context, r) },
                                                    )
                                                }
                                            }
                                        SettingsPlan.ABOUT -> {
                                            fold("Privacy") {
                                                Note(
                                                    "No KueTV server. It talks to what you set up. The weather needs your town: only where that is goes to Norway's weather service, to about a kilometre."
                                                )
                                                Note(
                                                    "What you search for, and the titles you open, are looked up on TVmaze and Wikidata, and in your add-ons."
                                                )
                                                Note(
                                                    "With a VPN or your phone's internet, KueTV asks country.is which country you appear to be in. It sees your internet address, as every site does, and says it keeps no record."
                                                )
                                                Note("Weather: " + Norway.CREDIT)
                                                Note("Series, their casts and photos, and what's new: " + Maze.CREDIT)
                                                Note(
                                                    "Films and people: Wikidata. Photos of people: Wikimedia Commons, each photographer named with the photo or under Photo credits."
                                                )
                                                if (!phone) Note("Towns: GeoNames (geonames.org), CC BY 4.0")
                                                FocusRow(
                                                    "Permissions",
                                                    { KueSettings.openPermissions(context) },
                                                    look = Look.OTHER,
                                                )
                                            }
                                            fold("Your Kue apps") {
                                                for (app in KueSettings.others(phone)) {
                                                    val launch =
                                                        context.packageManager.getLeanbackLaunchIntentForPackage(
                                                            app.pkg
                                                        ) ?: context.packageManager.getLaunchIntentForPackage(app.pkg)
                                                    FocusRow(
                                                        app.name,
                                                        {
                                                            val opened = runCatching {
                                                                context.startActivity(
                                                                    (launch
                                                                            ?: Intent(
                                                                                Intent.ACTION_VIEW,
                                                                                Uri.parse(app.download),
                                                                            ))
                                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                )
                                                            }
                                                                .isSuccess
                                                            if (!opened)
                                                                kueToast(
                                                                    context,
                                                                    "Get " + app.name + " from " + app.download,
                                                                )
                                                        },
                                                        look = Look.OTHER,
                                                        logo = app.logo,
                                                        boxed = true,
                                                        bold = true,
                                                        arrow = false,
                                                        fill = Looks.faint2,
                                                        below = if (launch != null) "Installed" else "Not installed",
                                                    )
                                                }
                                            }
                                        }
                                        "Your things" ->
                                            YourThingsPage(fold) { e ->
                                                when (e.kind) {
                                                    History.LIVE -> {
                                                        val group = library.liveIndex.at(listOf(e.key)).firstOrNull()
                                                        if (group != null)
                                                            onPlay(
                                                                listOf(
                                                                    livePlayable(
                                                                        group,
                                                                        library.account,
                                                                        library.serverAheadSec,
                                                                    )
                                                                ),
                                                                0,
                                                                true,
                                                                "history:" + e.key,
                                                            )
                                                        else
                                                            kueToast(
                                                                context,
                                                                "That channel isn't in your provider's list any more.",
                                                            )
                                                    }
                                                    History.FILM ->
                                                        carryOn(
                                                            Positions.Watching(e.key, e.name, e.poster, 0, 0, e.atMs)
                                                        )
                                                    else ->
                                                        onPlay(
                                                            listOf(Playable(e.name, e.key)),
                                                            0,
                                                            false,
                                                            "history:" + e.key,
                                                        )
                                                }
                                            }
                                        "Your channels" -> {
                                            // Other providers used before: OK switches the whole app to one.
                                            val inUse = library.account ?: AccountStore.load(context)
                                            if (savedProviders.size > 1) {
                                                fold("Switch provider") {
                                                    for (a in savedProviders) {
                                                        val using = a == inUse
                                                        FocusRow(
                                                            (if (using) "● " else "") + Providers.label(a),
                                                            { if (!using) extras.switchProvider(a) },
                                                            look = Look.OTHER,
                                                            below = if (using) "In use" else null,
                                                            onHold =
                                                                if (using) null else ({ Providers.remove(context, a) }),
                                                        )
                                                    }
                                                }
                                                fold("Also in your lists") {
                                                    for (a in savedProviders) {
                                                        if (a == inUse) continue
                                                        val on =
                                                            remember(Combined.changes) { Combined.isOn(context, a) }
                                                        FocusRow(
                                                            Providers.label(a),
                                                            { Combined.setOn(context, a, !on) },
                                                            look = Look.OTHER,
                                                            switch = on,
                                                        )
                                                    }
                                                }
                                            }
                                            fold("This provider") {
                                                FocusRow("Change provider details", onEdit, look = Look.OTHER)
                                                FocusRow("Add another provider", extras.addProvider, look = Look.OTHER)
                                                FocusRow("Reload channels and movies", onReload, look = Look.OTHER)
                                                if (inUse.isLogin) {
                                                    var askAgain by remember { mutableIntStateOf(0) }
                                                    val plan by
                                                        produceState<Provider.Subscription?>(null, inUse, askAgain) {
                                                            value =
                                                                withContext(Dispatchers.IO) {
                                                                    runCatching { Provider.subscription(inUse) }
                                                                        .getOrNull()
                                                                }
                                                        }
                                                    FocusRow(
                                                        "Subscription",
                                                        { askAgain++ },
                                                        look = Look.OTHER,
                                                        value =
                                                            (plan?.words(System.currentTimeMillis())
                                                                ?: "asking your provider…"),
                                                    )
                                                }
                                                val dns = remember(Choices.changes) { KueDns.chosen }
                                                FocusRow(
                                                    "DNS server",
                                                    { KueDns.set(context, (dns + 1) % KueDns.names.size) },
                                                    look = Look.OTHER,
                                                    value = KueDns.names[dns],
                                                )
                                            }
                                            fold("Channel names and categories") {
                                                // Shown to those whose lists have channels in both.
                                                if (library.hasIrish) {
                                                    val irish =
                                                        remember(Choices.changes) { Choices.irishFirst(context) }
                                                    FocusRow(
                                                        SettingsIndex.IRISH,
                                                        { Choices.irishFirst(context, !irish) },
                                                        look = Look.OTHER,
                                                        switch = irish,
                                                    )
                                                }
                                                // Tidy names: the same words taken off the front, middle or end of
                                                // every channel's name at once.
                                                var tidyWords by remember { mutableStateOf<String?>(null) }
                                                val tidyTyped = tidyWords
                                                val renamesNow = remember(Renames.changes) { Renames.all(context) }
                                                if (tidyTyped == null) {
                                                    FocusRow(
                                                        "Tidy channel names",
                                                        { tidyWords = "" },
                                                        look = Look.OTHER,
                                                        below =
                                                            if (renamesNow.isEmpty()) null
                                                            else renamesNow.size.toString() + " renamed",
                                                    )
                                                } else {
                                                    val cut = tidyTyped.trim()
                                                    val hits =
                                                        remember(cut, library, renamesNow) {
                                                            if (cut.isEmpty()) emptyList()
                                                            else
                                                                library.channels
                                                                    .mapNotNull { c ->
                                                                        val now = renamesNow[c.id] ?: c.name
                                                                        if (!now.contains(cut, ignoreCase = true)) null
                                                                        else
                                                                            c.id to
                                                                                now.replace(cut, " ", ignoreCase = true)
                                                                                    .replace(Regex("\\s+"), " ")
                                                                                    .trim()
                                                                    }
                                                                    .filter { it.second.isNotEmpty() }
                                                        }
                                                    Field("Words to take off every channel name", tidyTyped) {
                                                        tidyWords = it
                                                    }
                                                    FocusRow(
                                                        if (hits.isEmpty()) "Type the words to take off"
                                                        else
                                                            "Take them off " +
                                                                hits.size +
                                                                " channel" +
                                                                (if (hits.size == 1) "" else "s"),
                                                        {
                                                            if (hits.isNotEmpty()) {
                                                                for ((id, name) in hits) Renames.set(
                                                                    context,
                                                                    listOf(id),
                                                                    name,
                                                                )
                                                                kueToast(
                                                                    context,
                                                                    "Tidied " + hits.size + " channel names.",
                                                                )
                                                                tidyWords = null
                                                            }
                                                        },
                                                        look = Look.MAIN,
                                                        below =
                                                            hits.firstOrNull()?.let { "For example: " + it.second }
                                                                ?: "",
                                                    )
                                                    if (renamesNow.isNotEmpty())
                                                        FocusRow(
                                                            "Put back all your provider's names",
                                                            {
                                                                Renames.set(context, renamesNow.keys.toList(), "")
                                                                kueToast(context, "Your provider's names are back.")
                                                                tidyWords = null
                                                            },
                                                            look = Look.OTHER,
                                                        )
                                                    FocusRow("Cancel", { tidyWords = null }, look = Look.OTHER)
                                                }
                                                val hiddenCount =
                                                    remember(Choices.changes) {
                                                        listOf("live", "film", "show").sumOf {
                                                            Choices.hidden(context, it).size
                                                        }
                                                    }
                                                FocusRow(
                                                    "Categories: show, hide and order",
                                                    onCategories,
                                                    look = Look.OTHER,
                                                    value = if (hiddenCount == 0) null else "$hiddenCount hidden",
                                                )
                                            }
                                            fold("Free channels") {
                                                FocusRow(
                                                    "Free channel lists",
                                                    onFree,
                                                    look = Look.OTHER,
                                                    value = freeCount.toString(),
                                                )
                                            }
                                            fold("TV guide") {
                                                val offset = remember(Choices.changes) { GuideOffset.minutes(context) }
                                                FocusRow(
                                                    "Guide times",
                                                    {
                                                        val i = GuideOffset.choices.indexOf(offset)
                                                        GuideOffset.set(
                                                            context,
                                                            GuideOffset.choices[(i + 1) % GuideOffset.choices.size],
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = GuideOffset.words(offset),
                                                )
                                            }
                                            fold("Recording") {
                                                // Which device records: the TV unless chosen otherwise.
                                                val recordOn = remember(Choices.changes) { RecordOn.choice(context) }
                                                val kind = remember { RecordOn.kind(context) }
                                                ChoiceRow(
                                                    "Record on",
                                                    RecordOn.choices.map { RecordOn.shortWords(it, kind) },
                                                    RecordOn.choices.indexOf(RecordOn.resolve(recordOn, kind)),
                                                ) {
                                                    RecordOn.set(context, RecordOn.choices[it])
                                                }
                                                // The cloud recorder's link, pasted once (on the phone); kept in step
                                                // with the TV. Kept as soon as a whole link is pasted or typed, so it
                                                // never hangs on the keyboard's tick.
                                                var cloudLink by
                                                    remember(CloudRecorder.changes) {
                                                        mutableStateOf(CloudRecorder.link(context))
                                                    }
                                                val keepCloud: () -> Unit = {
                                                    if (CloudRecorder.setLink(context, cloudLink))
                                                        kueToast(
                                                            context,
                                                            if (cloudLink.isBlank()) "Cloud recorder taken off."
                                                            else "Cloud recorder set.",
                                                        )
                                                    else
                                                        kueToast(
                                                            context,
                                                            "That isn't a cloud recorder link. It looks like http://1.2.3.4:8090/?key=…",
                                                        )
                                                }
                                                Field("Cloud recorder link", cloudLink, onDone = keepCloud) { typed ->
                                                    cloudLink = typed
                                                    val got = CloudRecorder.parse(typed.trim())
                                                    if (
                                                        got != null &&
                                                            (got.first != CloudRecorder.address(context) ||
                                                                got.second != CloudRecorder.key(context))
                                                    ) {
                                                        CloudRecorder.set(context, got.first, got.second)
                                                        kueToast(context, "Cloud recorder set.")
                                                    }
                                                }
                                                if (CloudRecorder.isSet(context)) {
                                                    var asked by remember { mutableIntStateOf(0) }
                                                    val answer by
                                                        produceState<String?>(null, CloudRecorder.changes, asked) {
                                                            value = null
                                                            value =
                                                                withContext(Dispatchers.IO) {
                                                                    runCatching { CloudRecorder.status(context) }
                                                                        .fold(
                                                                            {
                                                                                "Working · %.0f GB free · %d to record"
                                                                                    .format(it.freeGb, it.plans)
                                                                            },
                                                                            { "Not answering · OK to try again" },
                                                                        )
                                                                }
                                                        }
                                                    FocusRow(
                                                        "Cloud recorder",
                                                        { asked++ },
                                                        look = Look.OTHER,
                                                        below =
                                                            (answer ?: "Asking…") +
                                                                if (recordOn != RecordOn.CLOUD) " · not chosen above"
                                                                else "",
                                                    )
                                                }
                                            }
                                            fold("Free TV guides") {
                                                val guidesNow = FreeGuides.changes
                                                for (g in FreeGuides.all(context)) {
                                                    val on = guidesNow >= 0 && FreeGuides.isOn(context, g.id)
                                                    val added = g.id.startsWith("own-")
                                                    FocusRow(
                                                        g.name,
                                                        { FreeGuides.setOn(context, g.id, !on) },
                                                        look = Look.OTHER,
                                                        switch = on,
                                                        onHold =
                                                            if (added)
                                                                ({
                                                                    FreeGuides.removeOwn(context, g.id)
                                                                    kueToast(context, g.name + " taken out.")
                                                                })
                                                            else null,
                                                        below = if (added) g.url else null,
                                                    )
                                                }
                                                var guideAddress by remember { mutableStateOf<String?>(null) }
                                                val typedAddress = guideAddress
                                                if (typedAddress == null) {
                                                    FocusRow(
                                                        "Add a guide by its web address",
                                                        { guideAddress = "" },
                                                        look = Look.OTHER,
                                                    )
                                                } else {
                                                    Field("The guide's web address", typedAddress, onDone = null) {
                                                        guideAddress = it
                                                    }
                                                    FocusRow(
                                                        "Add this guide",
                                                        {
                                                            if (typedAddress.isNotBlank()) {
                                                                val made = FreeGuides.addOwn(context, typedAddress)
                                                                kueToast(
                                                                    context,
                                                                    made.name +
                                                                        " added. Its programmes follow in a minute or so.",
                                                                )
                                                            }
                                                            guideAddress = null
                                                        },
                                                        look = Look.MAIN,
                                                    )
                                                    FocusRow("Cancel", { guideAddress = null }, look = Look.OTHER)
                                                }
                                                Note(
                                                    if (FreeGuides.lastFetchedMs(context) == 0L) "Not read yet."
                                                    else FreeGuides.matched.toString() + " channels matched."
                                                )
                                            }
                                            fold("Favourites") {
                                                val favChannels =
                                                    remember(library, favs, favourites.order) {
                                                        library.liveIndex.favouritesInOrder(favs, favourites::rank)
                                                    }
                                                val favFilms = remember(library, favs) { library.favouriteFilms(favs) }
                                                val favShows = remember(library, favs) { library.favouriteShows(favs) }
                                                if (favChannels.isEmpty() && favFilms.isEmpty() && favShows.isEmpty())
                                                    Note("Nothing starred yet.")
                                                var given = false
                                                val firstOne: () -> Modifier = {
                                                    if (given) Modifier
                                                    else {
                                                        given = true
                                                        first()
                                                    }
                                                }
                                                val livePlayables =
                                                    remember(favChannels) {
                                                        favChannels.map {
                                                            livePlayable(it, library.account, library.serverAheadSec)
                                                        }
                                                    }
                                                if (favChannels.isNotEmpty())
                                                    Fold(
                                                        "Your channels|Favourite channels",
                                                        "Favourite channels",
                                                        below = favChannels.size.toString(),
                                                    ) {
                                                        favChannels.forEachIndexed { i, g ->
                                                            FocusRow(
                                                                g.name,
                                                                { onPlay(livePlayables, i, true, "fav:" + g.id) },
                                                                firstOne(),
                                                                look = Look.OTHER,
                                                                leading = { Logo(g.logo) },
                                                                onHold = {
                                                                    favourites.toggleAll(
                                                                        g.versions.map {
                                                                            Favourites.key(it.channel, login)
                                                                        }
                                                                    )
                                                                },
                                                            )
                                                        }
                                                    }
                                                if (favFilms.isNotEmpty())
                                                    Fold(
                                                        "Your channels|Favourite movies",
                                                        "Favourite movies",
                                                        below = favFilms.size.toString(),
                                                    ) {
                                                        for (f in favFilms) {
                                                            FocusRow(
                                                                f.name,
                                                                {
                                                                    onPlay(
                                                                        listOf(
                                                                            Playable(
                                                                                f.name,
                                                                                f.url,
                                                                                find =
                                                                                    finder("movie", f.name, null, null),
                                                                                poster = f.poster,
                                                                            )
                                                                        ),
                                                                        0,
                                                                        false,
                                                                        "fav:" + f.id,
                                                                    )
                                                                },
                                                                firstOne(),
                                                                look = Look.OTHER,
                                                                onHold = {
                                                                    favourites.toggle(Favourites.key(f, login))
                                                                },
                                                            )
                                                        }
                                                    }
                                                if (favShows.isNotEmpty())
                                                    Fold(
                                                        "Your channels|Favourite series",
                                                        "Favourite series",
                                                        below = favShows.size.toString(),
                                                    ) {
                                                        for (sh in favShows) {
                                                            FocusRow(
                                                                sh.name,
                                                                {
                                                                    state.openShow = sh
                                                                    section = Section.SERIES
                                                                },
                                                                firstOne(),
                                                                look = Look.OTHER,
                                                                onHold = { favourites.toggle(Favourites.key(sh)) },
                                                            )
                                                        }
                                                    }
                                            }
                                        }
                                        "Backup and sync" -> {
                                            fold("Google Drive") {
                                                when {
                                                    !drive.isSetUp ->
                                                        Note("Google Drive isn't set up in this copy of the app.")
                                                    drive.signedIn ->
                                                        FocusRow(
                                                            "Sign out of Google Drive",
                                                            {
                                                                drive.signOut()
                                                                Recordings.changed()
                                                            },
                                                            first(),
                                                            look = Look.OTHER,
                                                            below = drive.email.ifBlank { null },
                                                        )
                                                    else ->
                                                        FocusRow(
                                                            "Sign in to Google Drive",
                                                            onDriveSignIn,
                                                            first(),
                                                            look = Look.OTHER,
                                                        )
                                                }
                                            }
                                            if (drive.signedIn) {
                                                fold("Recordings in Drive") {
                                                    val keep = remember(Recordings.changes) { Recordings.keep(context) }
                                                    FocusRow(
                                                        "Keep recordings for",
                                                        {
                                                            Recordings.keep(context, (keep + 1) % Recordings.keeps.size)
                                                            Recordings.wake(context)
                                                        },
                                                        look = Look.OTHER,
                                                        value = Recordings.keeps[keep],
                                                    )
                                                }
                                                fold("Backup") {
                                                    val last = remember(Backup.changes) { Backup.lastMs(context) }
                                                    val how = remember(Backup.changes) { Backup.how(context) }
                                                    if (extras.driveNote.isNotEmpty())
                                                        StatusBox(
                                                            Status(
                                                                extras.driveNote,
                                                                when {
                                                                    extras.driveNote.endsWith("…") -> Status.BUSY
                                                                    extras.driveNote.startsWith("Couldn't") ||
                                                                        extras.driveNote.startsWith("There is no") ||
                                                                        extras.driveNote.startsWith("Sign in") ->
                                                                        Status.FAIL
                                                                    else -> Status.OK
                                                                },
                                                            )
                                                        )
                                                    FocusRow(
                                                        "Back up now",
                                                        extras.backUp,
                                                        look = Look.OTHER,
                                                        below =
                                                            if (last == 0L) "Not backed up yet"
                                                            else
                                                                "Last backed up " +
                                                                    SimpleDateFormat(
                                                                            "EEE d MMM, HH:mm",
                                                                            Locale.UK,
                                                                        )
                                                                        .format(Date(last)),
                                                    )
                                                    FocusRow(
                                                        "Back up by itself",
                                                        { Backup.how(context, (how + 1) % Backup.hows.size) },
                                                        look = Look.OTHER,
                                                        value = Backup.hows[how],
                                                    )
                                                    var sure by remember { mutableStateOf(false) }
                                                    if (!sure) {
                                                        FocusRow(
                                                            "Restore from Google Drive",
                                                            { sure = true },
                                                            look = Look.OTHER,
                                                        )
                                                    } else {
                                                        FocusRow(
                                                            "Yes, restore (replaces what's here)",
                                                            {
                                                                sure = false
                                                                extras.restore()
                                                            },
                                                            look = Look.OTHER,
                                                        )
                                                        FocusRow(
                                                            "No, keep what is here",
                                                            { sure = false },
                                                            look = Look.OTHER,
                                                        )
                                                    }
                                                }
                                            }
                                            // Devices sync: three choices, each saying what it does.
                                            val here = if (phone) "phone" else "TV"
                                            val other = if (phone) "TV" else "phone"
                                            fold("Sync with other device") {
                                                val met = Sync.lastMetMs
                                                // Which way, or off. No code.
                                                val way =
                                                    remember(Sync.changes) {
                                                        if (!paired) "off" else Sync.direction(context)
                                                    }
                                                val Here = here.replaceFirstChar { it.uppercase() }
                                                val There = other.replaceFirstChar { it.uppercase() }
                                                val ways = listOf(Sync.BOTH, Sync.SEND, Sync.TAKE, "off")
                                                ChoiceRow(
                                                    "Sync",
                                                    listOf("Both ways", "$Here to $There", "$There to $Here", "Off"),
                                                    ways.indexOf(way),
                                                ) { i ->
                                                    if (ways[i] == "off") {
                                                        Sync.turnOff(context)
                                                        kueToast(context, "Sync is off.")
                                                    } else {
                                                        if (!paired) Sync.turnOn(context)
                                                        Sync.direction(context, ways[i])
                                                    }
                                                }
                                                if (paired)
                                                    Note(
                                                        if (Sync.otherIsOld) "Update KueTV on the $other first."
                                                        else if (met == 0L) "Looking for the $other…"
                                                        else
                                                            "Last synced " +
                                                                SimpleDateFormat("HH:mm", Locale.UK).format(Date(met))
                                                    )
                                                if (paired && Sync.lastTook.isNotEmpty()) Note(Sync.lastTook)
                                            }
                                        }
                                        "Movies and series" -> {
                                            // Three jobs, three screens. "Accounts", the account known by its own name
                                            // with a tick.
                                            fold("Accounts") {
                                                // Stremio and Nuvio, each known by its email with a tick once signed
                                                // in.
                                                for (a in AddOnAccounts.all) {
                                                    val signedAs =
                                                        remember(a.changes) {
                                                            if (a.key(context).isEmpty()) "" else a.email(context)
                                                        }
                                                    FocusRow(
                                                        if (signedAs.isEmpty()) "Add your " + a.label + " account"
                                                        else "✓ $signedAs",
                                                        { onAccount(a) },
                                                        look = Look.OTHER,
                                                        below = if (signedAs.isEmpty()) null else a.label,
                                                    )
                                                }
                                            }
                                            fold("Add-ons") {
                                                FocusRow(
                                                    "My add-ons",
                                                    onAddOns,
                                                    look = Look.OTHER,
                                                    value = addOns.size.takeIf { it > 0 }?.toString(),
                                                    below = addOnsSummary(addOns),
                                                )
                                                FocusRow(
                                                    "Add an add-on or channel list by its link",
                                                    onAddLink,
                                                    look = Look.OTHER,
                                                )
                                            }
                                        }
                                        "Watching" -> {
                                            fold("Subtitles") {
                                                val subtitlesOn =
                                                    remember(Choices.changes) { Choices.subtitles(context) }
                                                FocusRow(
                                                    "Subtitles",
                                                    { Choices.subtitles(context, !subtitlesOn) },
                                                    first(),
                                                    look = Look.OTHER,
                                                    switch = subtitlesOn,
                                                )
                                                MadeSubtitlesRows()
                                                FocusRow(
                                                    "Subtitle language",
                                                    { Choices.subtitleLang(context, Langs.after(subtitleLang).code) },
                                                    look = Look.OTHER,
                                                    value = subtitleLang.name,
                                                )
                                                val look = Choices.changes
                                                val sSize = if (look >= 0) SubtitleLook.size(context) else 0
                                                val sColour = SubtitleLook.colour(context)
                                                val sBack = SubtitleLook.background(context)
                                                val sHeight = SubtitleLook.height(context)
                                                FocusRow(
                                                    "Subtitle size",
                                                    {
                                                        SubtitleLook.set(
                                                            context,
                                                            "size2",
                                                            (sSize + 1) % SubtitleLook.sizes.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = SubtitleLook.sizes[sSize],
                                                )
                                                FocusRow(
                                                    "Subtitle colour",
                                                    {
                                                        SubtitleLook.set(
                                                            context,
                                                            "colour",
                                                            (sColour + 1) % SubtitleLook.colours.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = SubtitleLook.colours[sColour],
                                                )
                                                FocusRow(
                                                    "Subtitle background",
                                                    {
                                                        SubtitleLook.set(
                                                            context,
                                                            "background",
                                                            (sBack + 1) % SubtitleLook.backgrounds.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = SubtitleLook.backgrounds[sBack],
                                                )
                                                FocusRow(
                                                    "Subtitle position",
                                                    {
                                                        SubtitleLook.set(
                                                            context,
                                                            "height2",
                                                            (sHeight + 1) % SubtitleLook.heights.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = SubtitleLook.heights[sHeight],
                                                )
                                            }
                                            fold("Live TV") {
                                                // When KueTV opens: Home, the channel watched last, or one of the
                                                // favourite channels.
                                                val openOn = remember(Choices.changes) { OpenOn.get(context) }
                                                val favChannels =
                                                    remember(library, favs, favourites.order) {
                                                        library.liveIndex.favouritesInOrder(favs, favourites::rank)
                                                    }
                                                val openChoices = listOf("", "last") + favChannels.map { it.id }
                                                FocusRow(
                                                    "When KueTV opens",
                                                    {
                                                        OpenOn.set(
                                                            context,
                                                            openChoices[
                                                                (openChoices.indexOf(openOn) + 1) % openChoices.size],
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value =
                                                        when (openOn) {
                                                            "" -> "Home"
                                                            "last" -> "Last channel"
                                                            else -> library.liveIndex.byId[openOn]?.name ?: "Home"
                                                        },
                                                )
                                                val shiftOn = remember(Choices.changes) { Choices.timeShift(context) }
                                                FocusRow(
                                                    "Pause and rewind live TV",
                                                    { Choices.timeShift(context, !shiftOn) },
                                                    look = Look.OTHER,
                                                    switch = shiftOn,
                                                )
                                                val autoNext = remember(Choices.changes) { Choices.autoNext(context) }
                                                FocusRow(
                                                    "Play the next episode by itself",
                                                    { Choices.autoNext(context, !autoNext) },
                                                    look = Look.OTHER,
                                                    switch = autoNext,
                                                )
                                                val appFirst =
                                                    remember(Choices.changes) { Choices.catchUpAppFirst(context) }
                                                ChoiceRow(
                                                    "Catch-up from",
                                                    listOf("Provider", "Channel's app"),
                                                    if (appFirst) 1 else 0,
                                                ) {
                                                    Choices.catchUpAppFirst(context, it == 1)
                                                }
                                                if (!phone) {
                                                    val smallTv = remember(Choices.changes) { Choices.smallTv(context) }
                                                    FocusRow(
                                                        "Small TV while browsing",
                                                        { Choices.smallTv(context, !smallTv) },
                                                        look = Look.OTHER,
                                                        switch = smallTv,
                                                    )
                                                    val sounds = remember(Choices.changes) { UiSounds.on(context) }
                                                    FocusRow(
                                                        "Sounds as you move around",
                                                        { UiSounds.on(context, !sounds) },
                                                        look = Look.OTHER,
                                                        switch = sounds,
                                                    )
                                                }
                                            }
                                            fold("The remote's spare buttons") {
                                                val spareNow = Choices.changes
                                                for (k in SpareKeys.keys) {
                                                    FocusRow(
                                                        k.name,
                                                        { SpareKeys.next(context, k.code) },
                                                        look = Look.OTHER,
                                                        value =
                                                            if (spareNow >= 0) SpareKeys.action(context, k.code)
                                                            else "",
                                                    )
                                                }
                                            }
                                            fold("Sound and picture") {
                                                val engineNow = Choices.changes
                                                val stereo = engineNow >= 0 && Sound.stereoOnly(context)
                                                FocusRow(
                                                    "Surround sound",
                                                    { Sound.stereoOnly(context, !stereo) },
                                                    look = Look.OTHER,
                                                    switch = !stereo,
                                                )
                                                val night = engineNow >= 0 && Sound.night(context)
                                                FocusRow(
                                                    "Night mode",
                                                    { Sound.night(context, !night) },
                                                    look = Look.OTHER,
                                                    switch = night,
                                                )
                                                val suit = engineNow >= 0 && SoundProfile.auto(context)
                                                FocusRow(
                                                    "Sound to suit what's on",
                                                    { SoundProfile.auto(context, !suit) },
                                                    look = Look.OTHER,
                                                    switch = suit,
                                                )
                                                // The picture to match, on KueTV's own picture.
                                                val lookOn = engineNow >= 0 && PictureProfile.auto(context)
                                                FocusRow(
                                                    "Picture to suit what's on",
                                                    { PictureProfile.auto(context, !lookOn) },
                                                    look = Look.OTHER,
                                                    switch = lookOn,
                                                )
                                                val boostNow = if (engineNow >= 0) VolumeBoost.get(context) else 0
                                                FocusRow(
                                                    "Volume boost",
                                                    {
                                                        VolumeBoost.set(
                                                            context,
                                                            (boostNow + 1) % VolumeBoost.names.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = VolumeBoost.names[boostNow],
                                                )
                                                val quality = if (engineNow >= 0) PictureQuality.get(context) else 0
                                                FocusRow(
                                                    "Picture quality",
                                                    {
                                                        PictureQuality.set(
                                                            context,
                                                            (quality + 1) % PictureQuality.names.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = PictureQuality.names[quality],
                                                )
                                                val engine = if (engineNow >= 0) PlayerEngine.get(context) else 0
                                                FocusRow(
                                                    "Player",
                                                    {
                                                        PlayerEngine.set(
                                                            context,
                                                            (engine + 1) % PlayerEngine.names.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = PlayerEngine.names[engine],
                                                    below = "VLC can't pause or record",
                                                )
                                                val smooth = engineNow >= 0 && Smoothing.always(context)
                                                FocusRow(
                                                    "VLC: always smooth fine lines",
                                                    { Smoothing.always(context, !smooth) },
                                                    look = Look.OTHER,
                                                    switch = smooth,
                                                )
                                                if (!phone) {
                                                    val matchRate = engineNow >= 0 && FrameRate.on(context)
                                                    FocusRow(
                                                        "Match the TV to the movie",
                                                        { FrameRate.on(context, !matchRate) },
                                                        look = Look.OTHER,
                                                        switch = matchRate,
                                                    )
                                                }
                                            }
                                            fold("Screen") {
                                                val textSize = remember(Choices.changes) { Choices.textSize(context) }
                                                FocusRow(
                                                    "Text size",
                                                    { Choices.textSize(context, (textSize + 1) % 3) },
                                                    look = Look.OTHER,
                                                    value = Choices.textSizeNames[textSize],
                                                )
                                                FocusRow(
                                                    "Reset text size, subtitles and small TV",
                                                    { Choices.resetDisplay(context) },
                                                    look = Look.OTHER,
                                                )
                                                val pipOn = remember(Choices.changes) { Pip.on(context) }
                                                // On a TV, leaving KueTV closes it, so there is no small picture to
                                                // choose.
                                                if (phone)
                                                    FocusRow(
                                                        "Small picture when you leave KueTV",
                                                        { Pip.on(context, !pipOn) },
                                                        look = Look.OTHER,
                                                        switch = pipOn,
                                                    )
                                            }
                                        }
                                        "Look and feel" -> {
                                            fold("Language") {
                                                FocusRow(
                                                    "Language",
                                                    { UiLang.set(context, UiLang.next()) },
                                                    look = Look.OTHER,
                                                    value = UiLang.name(UiLang.code),
                                                )
                                            }
                                            fold("Opening") {
                                                val opening = remember(Choices.changes) { Opening.on(context) }
                                                FocusRow(
                                                    "Opening animation",
                                                    { Opening.on(context, !opening) },
                                                    look = Look.OTHER,
                                                    switch = opening,
                                                )
                                            }
                                            fold("Colours") {
                                                ChoiceRow("Style", Looks.styles, Looks.style) {
                                                    Looks.set(context, "style", it)
                                                }
                                                FocusRow(
                                                    "Colour scheme",
                                                    { Looks.nextScheme(context) },
                                                    look = Look.OTHER,
                                                    value = Looks.schemes[Looks.scheme].name,
                                                )
                                                FocusRow(
                                                    "Colours",
                                                    {
                                                        Looks.set(
                                                            context,
                                                            "theme",
                                                            (Looks.theme + 1) % Looks.themes.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = Looks.themes[Looks.theme],
                                                )
                                                FocusRow(
                                                    "Highlight colour",
                                                    {
                                                        Looks.set(
                                                            context,
                                                            "accent",
                                                            (Looks.accent + 1) % Looks.accents.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = Looks.accents[Looks.accent],
                                                )
                                                FocusRow(
                                                    "Outline round what the remote is on",
                                                    {
                                                        Looks.set(
                                                            context,
                                                            "outline",
                                                            (Looks.outline + 1) % Looks.outlines.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = Looks.outlines[Looks.outline],
                                                )
                                                FocusRow(
                                                    "Glass look",
                                                    {
                                                        Looks.set(
                                                            context,
                                                            "glass",
                                                            (Looks.glass + 1) % Looks.glasses.size,
                                                        )
                                                    },
                                                    look = Look.OTHER,
                                                    value = Looks.glasses[Looks.glass],
                                                )
                                                FocusRow(
                                                    "Back to the usual look",
                                                    { Looks.reset(context) },
                                                    look = Look.OTHER,
                                                )
                                            }
                                        }
                                        "This TV" -> {
                                            // The TV's own aerial channels, when it has a tuner.
                                            val aerialName = remember(Resumes.count) { Aerial.name(context) }
                                            if (aerialName != null) {
                                                fold("Aerial TV") {
                                                    FocusRow(
                                                        "Watch aerial TV",
                                                        {
                                                            if (!Aerial.open(context))
                                                                kueToast(
                                                                    context,
                                                                    "The TV's aerial channels wouldn't open.",
                                                                )
                                                        },
                                                        first(),
                                                        look = Look.OTHER,
                                                    )
                                                    // Each TV numbers its aerial channels its own way: the set-up takes
                                                    // them from the viewer.
                                                    val setUp =
                                                        remember(Aerial.changes) { AerialLists.setUpCount(context) }
                                                    FocusRow(
                                                        "Aerial set-up" + if (setUp > 0) " ($setUp set)" else "",
                                                        { AerialLists.setupOpen = true },
                                                        look = Look.OTHER,
                                                    )
                                                    val offer =
                                                        remember(Aerial.changes) { Aerial.offerWhenOffline(context) }
                                                    FocusRow(
                                                        "Offer aerial TV when the internet goes",
                                                        { Aerial.offerWhenOffline(context, !offer) },
                                                        look = Look.OTHER,
                                                        switch = offer,
                                                    )
                                                    // Which channel numbers the aerial uses here: picked by KueTV from
                                                    // the TV's country, or chosen.
                                                    val aerialTick = Aerial.changes
                                                    val plan = remember(aerialTick) { AerialLists.current }
                                                    val choice = remember(aerialTick) { AerialLists.chosen(context) }
                                                    FocusRow(
                                                        "Aerial channel list",
                                                        {
                                                            // OK goes round: picked by KueTV, then each list in turn.
                                                            val ids = listOf("") + AerialLists.plans.map { it.id }
                                                            AerialLists.choose(
                                                                context,
                                                                ids[(ids.indexOf(choice) + 1) % ids.size],
                                                            )
                                                        },
                                                        look = Look.OTHER,
                                                        value = plan?.label ?: "None",
                                                    )
                                                    val own = remember(aerialTick) { AerialLists.own }
                                                    FocusRow(
                                                        "Your own aerial numbers" +
                                                            (own?.let {
                                                                " (" +
                                                                    it.channels.map { c -> c.number }.distinct().size +
                                                                    ")"
                                                            } ?: ""),
                                                        { AerialLists.ownOpen = true },
                                                        look = Look.OTHER,
                                                    )
                                                    var showAerial by remember { mutableStateOf(false) }
                                                    if (plan != null)
                                                        FocusRow(
                                                            (if (showAerial) "Hide" else "Check") +
                                                                " the aerial channels (" +
                                                                plan.channels.map { it.number }.distinct().size +
                                                                ")",
                                                            { showAerial = !showAerial },
                                                            look = Look.OTHER,
                                                        )
                                                    if (showAerial && plan != null) {
                                                        plan.channels
                                                            .distinctBy { it.number }
                                                            .sortedBy { it.number }
                                                            .forEach { c ->
                                                                FocusRow(
                                                                    c.number.toString() + "  " + c.name,
                                                                    {
                                                                        if (!Aerial.openChannel(context, c.number))
                                                                            kueToast(
                                                                                context,
                                                                                "Aerial channel " +
                                                                                    c.number +
                                                                                    " wouldn't open.",
                                                                            )
                                                                    },
                                                                    look = Look.OTHER,
                                                                )
                                                            }
                                                    }
                                                }
                                            }
                                            fold("Where this TV is") {
                                                val town = remember(Towns.changes, Resumes.count) { Towns.now(context) }
                                                FocusRow(
                                                    "Your town",
                                                    { Towns.open = true },
                                                    if (aerialName == null) first() else Modifier,
                                                    look = Look.OTHER,
                                                    value = town?.name ?: "Not chosen",
                                                )
                                                Note(
                                                    "For the weather and your aerial's channel numbers. In another home KueTV asks once, and remembers both."
                                                )
                                            }
                                            // The TV's own quick panel (Home held) and programme guide. Picture, sound
                                            // and the sleep timer can't be opened one by
                                            // one: Fire TV refuses that to other apps.
                                            fold("Quick settings") {
                                                FocusRow(
                                                    "Picture, sound and sleep timer",
                                                    {
                                                        if (!Launcher.openTvTool(context, "quick settings"))
                                                            kueToast(context, "The TV's quick settings wouldn't open.")
                                                    },
                                                    Modifier,
                                                    look = Look.OTHER,
                                                )
                                                FocusRow(
                                                    "Put the TV to sleep",
                                                    {
                                                        if (!HomeGuard.sleepTv())
                                                            kueToast(
                                                                context,
                                                                "The TV didn't go to sleep: the Home button watcher isn't running.",
                                                            )
                                                    },
                                                    look = Look.OTHER,
                                                )
                                                // Fire TV's quick panel's own entries, one by one where Fire TV lets
                                                // another app open them.
                                                FocusRow(
                                                    "Display mirroring",
                                                    {
                                                        val app =
                                                            DeviceApps.list(context).firstOrNull {
                                                                it.name.contains("mirror", ignoreCase = true)
                                                            }
                                                        Report.note(
                                                            "TV tools",
                                                            "display mirroring: " +
                                                                (app?.let { it.name + " (" + it.packageName + ")" }
                                                                    ?: "not found among the TV's apps"),
                                                        )
                                                        if (
                                                            app == null ||
                                                                !Launcher.openLeavingHome(context, app.packageName)
                                                        )
                                                            kueToast(
                                                                context,
                                                                "The TV's display mirroring wouldn't open.",
                                                            )
                                                    },
                                                    look = Look.OTHER,
                                                )
                                                var showInputs by remember { mutableStateOf(false) }
                                                val inputs = remember { TvInputsHere.list(context) }
                                                if (inputs.isNotEmpty())
                                                    FocusRow(
                                                        (if (showInputs) "Hide" else "Show") +
                                                            " the TV's inputs (" +
                                                            inputs.size +
                                                            ")",
                                                        { showInputs = !showInputs },
                                                        look = Look.OTHER,
                                                        below = inputs.joinToString(", ") { it.second },
                                                    )
                                                if (showInputs)
                                                    inputs.forEach { (id, label) ->
                                                        FocusRow(
                                                            label,
                                                            {
                                                                if (!TvInputsHere.open(context, id))
                                                                    kueToast(context, "$label wouldn't open.")
                                                            },
                                                            look = Look.OTHER,
                                                        )
                                                    }
                                                // The TV's own guide only where this device has one to open (Fire TV's
                                                // livetv:// link), so
                                                // other TVs and phones don't show a row that does nothing.
                                                val tvGuide = remember {
                                                    runCatching {
                                                            context.packageManager.resolveActivity(
                                                                Intent(
                                                                    Intent.ACTION_VIEW,
                                                                    Uri.parse("livetv://showEpg"),
                                                                ),
                                                                0,
                                                            ) != null
                                                        }
                                                        .getOrDefault(false)
                                                }
                                                if (tvGuide && aerialName == null)
                                                    FocusRow(
                                                        "The TV's programme guide",
                                                        {
                                                            HomeGuard.pause()
                                                            val ok = runCatching {
                                                                context.startActivity(
                                                                    Intent(
                                                                            Intent.ACTION_VIEW,
                                                                            Uri.parse("livetv://showEpg"),
                                                                        )
                                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                )
                                                            }
                                                                .isSuccess
                                                            Report.note(
                                                                "TV tools",
                                                                "programme guide: " + if (ok) "opened" else "refused",
                                                            )
                                                            if (!ok)
                                                                kueToast(
                                                                    context,
                                                                    "The TV's programme guide wouldn't open.",
                                                                )
                                                        },
                                                        look = Look.OTHER,
                                                    )
                                                if (tvGuide && aerialName != null)
                                                    FocusRow(
                                                        "The TV's programme guide",
                                                        {
                                                            HomeGuard.pause()
                                                            val ok = runCatching {
                                                                context.startActivity(
                                                                    Intent(
                                                                            Intent.ACTION_VIEW,
                                                                            Uri.parse("livetv://showEpg"),
                                                                        )
                                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                )
                                                            }
                                                                .isSuccess
                                                            if (!ok)
                                                                kueToast(
                                                                    context,
                                                                    "The TV's programme guide wouldn't open.",
                                                                )
                                                        },
                                                        look = Look.OTHER,
                                                    )
                                            }
                                            fold("The TV's settings") {
                                                // The TV's own settings: each opens straight onto that screen, and Back
                                                // comes back here.
                                                val tvParts = remember(Resumes.count) { Launcher.tvSettings(context) }
                                                tvParts.forEachIndexed { i, p ->
                                                    FocusRow(
                                                        p.label,
                                                        {
                                                            if (!Launcher.open(context, p))
                                                                kueToast(
                                                                    context,
                                                                    "That part of the settings wouldn't open.",
                                                                )
                                                        },
                                                        look = Look.OTHER,
                                                        below = p.below,
                                                        drawn = p.icon,
                                                    )
                                                }
                                                // Fire TV's own tools.
                                                val tools = remember(Resumes.count) { Launcher.tvTools(context) }
                                                tools.forEach { t ->
                                                    FocusRow(
                                                        t.name,
                                                        {
                                                            if (!Launcher.openLeavingHome(context, t.packageName))
                                                                kueToast(context, t.name + " wouldn't open.")
                                                        },
                                                        look = Look.OTHER,
                                                    )
                                                }
                                                FocusRow(
                                                    "All settings",
                                                    { Launcher.openTvSettings(context) },
                                                    if (tvParts.isEmpty() && aerialName == null) first() else Modifier,
                                                    look = Look.OTHER,
                                                    drawn = KueSettings.Icons.GEAR,
                                                )
                                                FocusRow(
                                                    "Get more apps",
                                                    {
                                                        if (!Launcher.openAppstore(context))
                                                            kueToast(context, "The app store wouldn't open.")
                                                    },
                                                    look = Look.OTHER,
                                                    drawn = KueSettings.Icons.PLUS,
                                                )
                                                // What KueTV keeps on the TV, and clearing what can go: a TV short of
                                                // storage stutters in every app.
                                            }
                                            fold("Storage") {
                                                var storeChanges by remember { mutableIntStateOf(0) }
                                                val store by
                                                    produceState<Pair<Long, List<Storage.Part>>?>(
                                                        null,
                                                        storeChanges,
                                                        Resumes.count,
                                                    ) {
                                                        value =
                                                            withContext(Dispatchers.IO) {
                                                                runCatching {
                                                                    Storage.free(context) to Storage.parts(context)
                                                                }
                                                                    .getOrNull()
                                                            }
                                                    }
                                                store?.let { (free, parts) ->
                                                    val kue = parts.sumOf { it.bytes }
                                                    Note(
                                                        "Free: " +
                                                            Storage.mb(free) +
                                                            " · KueTV uses " +
                                                            Storage.mb(kue) +
                                                            if (free < 1_024L * 1024 * 1024) " · low" else ""
                                                    )
                                                    FocusRow(
                                                        "Clear space",
                                                        {
                                                            scope.launch {
                                                                withContext(Dispatchers.IO) { Storage.clear(context) }
                                                                storeChanges++
                                                                kueToast(
                                                                    context,
                                                                    "Cleared. Pictures come back as they are needed.",
                                                                )
                                                            }
                                                        },
                                                        look = Look.OTHER,
                                                        below = "Recordings and settings stay",
                                                    )
                                                } ?: Note("Working out what KueTV keeps…")
                                                // The TV's apps, biggest first: each opens the TV's own page for it, to
                                                // clear its cache or uninstall it.
                                            }
                                            fold("Apps on this TV, biggest first") {
                                                val apps by
                                                    produceState<List<Storage.App>?>(null, Resumes.count) {
                                                        value =
                                                            withContext(Dispatchers.IO) {
                                                                runCatching { Storage.apps(context.applicationContext) }
                                                                    .getOrDefault(emptyList())
                                                            }
                                                    }
                                                val appList = apps
                                                if (appList == null) Note("Measuring the apps on this TV…")
                                                else {
                                                    appList.forEach { a ->
                                                        FocusRow(
                                                            a.name,
                                                            {
                                                                if (!Storage.openAppPage(context, a.packageName))
                                                                    kueToast(context, "That app's page wouldn't open.")
                                                            },
                                                            look = Look.OTHER,
                                                            value = Storage.mb(a.bytes),
                                                            below = if (a.amazon) "Amazon app" else null,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        // The free channels' own player apps, by country: add a country's missing
                                        // ones in one go, or add or remove one at a time. Looked at again each time
                                        // KueTV comes back to the front. Last: it is the longest list on the page.
                                        SettingsPlan.PLAYER_APPS -> {
                                            fold("Channel player apps") {
                                                val players by
                                                    produceState<List<TvAppsOnDevice.Found?>?>(null, Resumes.count) {
                                                        value =
                                                            withContext(Dispatchers.IO) {
                                                                TvAppsOnDevice.find(context.applicationContext)
                                                            }
                                                    }
                                                val here = players
                                                if (here == null) Note("Looking at the apps on this TV…")
                                                else {
                                                    val onTv =
                                                        TvAppList.all
                                                            .filterIndexed { i, _ -> here.getOrNull(i) != null }
                                                            .map { it.title }
                                                            .toSet()
                                                    // Adding a country's players: after each visit to the store, the
                                                    // next one opens.
                                                    LaunchedEffect(here) {
                                                        if (PlayerApps.queue.isNotEmpty()) {
                                                            delay(3_000)
                                                            PlayerApps.next(context, onTv)
                                                        }
                                                    }
                                                    if (PlayerApps.queue.isNotEmpty()) {
                                                        FocusRow(
                                                            "Stop adding · " + PlayerApps.queue.size + " still to go",
                                                            { PlayerApps.queue = emptyList() },
                                                            look = Look.MAIN,
                                                            below = "Next: " + PlayerApps.queue.first().title,
                                                        )
                                                    }
                                                    // The UK, Ireland and this TV's own country open; every other
                                                    // country folded away.
                                                    val tvCountry = remember {
                                                        TvAppList.countryOf(
                                                            runCatching {
                                                                    context.resources.configuration.locales[0].country
                                                                }
                                                                .getOrDefault("")
                                                        )
                                                    }
                                                    TvAppList.countries.forEach { country ->
                                                        val body: @Composable () -> Unit = {
                                                            val apps =
                                                                TvAppList.all.withIndex().filter {
                                                                    it.value.country == country
                                                                }
                                                            val missing =
                                                                apps
                                                                    .filter { here.getOrNull(it.index) == null }
                                                                    .map { it.value }
                                                            FocusRow(
                                                                (if (missing.isEmpty()) "✓ " else "") +
                                                                    (if (country == TvAppList.STREAMING) country
                                                                    else "$country channel players") +
                                                                    " · " +
                                                                    (apps.size - missing.size) +
                                                                    " of " +
                                                                    apps.size +
                                                                    " on this TV",
                                                                {
                                                                    if (missing.isEmpty())
                                                                        kueToast(
                                                                            context,
                                                                            "All the $country players are on this TV.",
                                                                        )
                                                                    else PlayerApps.addAll(context, missing)
                                                                },
                                                                look = Look.OTHER,
                                                                below =
                                                                    if (missing.isEmpty()) null
                                                                    else "OK to add the rest",
                                                            )
                                                            apps.forEach { (i, app) ->
                                                                val found = here.getOrNull(i)
                                                                FocusRow(
                                                                    (if (found != null) "✓ " else "+ ") + app.title,
                                                                    {
                                                                        val ok =
                                                                            if (found != null)
                                                                                PlayerApps.remove(
                                                                                    context,
                                                                                    found.packageName,
                                                                                    app.title,
                                                                                )
                                                                            else PlayerApps.openStore(context, app)
                                                                        if (!ok)
                                                                            kueToast(
                                                                                context,
                                                                                if (found != null)
                                                                                    "The TV wouldn't remove it."
                                                                                else "The app store wouldn't open.",
                                                                            )
                                                                    },
                                                                    look = Look.OTHER,
                                                                    below = null,
                                                                )
                                                            }
                                                        }
                                                        if (
                                                            country == TvAppList.UK ||
                                                                country == TvAppList.IRELAND ||
                                                                country == TvAppList.STREAMING ||
                                                                country == tvCountry
                                                        )
                                                            body()
                                                        else
                                                            Fold(
                                                                "This TV|$country channel players",
                                                                "$country channel players",
                                                                content = body,
                                                            )
                                                    }
                                                }
                                            }
                                        }
                                        "Help and about" -> {
                                            fold("Checks") {
                                                FocusRow(
                                                    "Health check",
                                                    onHealth,
                                                    look = Look.OTHER,
                                                    below = if (notWorking == 0) null else "$notWorking not working",
                                                )
                                                FocusRow("Problem report", onReport, look = Look.OTHER)
                                            }
                                            fold("Version and updates") {
                                                FocusRow(
                                                    "About and updates",
                                                    onAbout,
                                                    look = Look.OTHER,
                                                    value = BuildConfig.VERSION_NAME,
                                                )
                                                UpdateSwitch.Row()
                                            }
                                        }
                                    }
                                }
                            }
                            FocusRow(
                                "Back to Settings",
                                close,
                                Modifier.focusRequester(pageEnd.focus).onArrow(Key.DirectionUp) { pageEnd.up() },
                                look = Look.OTHER,
                            )
                        }
                    }
                }
        }
    }
    // The small TV, wherever it shows: OK on it (a tap on a phone) plays its channel full screen; Back comes
    // back to this section, onto the small TV.
    SharedMini.account = library.account
    val smallTv =
        SmallTvLink(
            open = {
                LastLive.item?.let { small ->
                    val index = library.liveIndex
                    val group = index.playing(small)
                    if (group == null) onPlay(listOf(small), 0, true, SMALL_TV_KEY)
                    else {
                        val list = index.around(group, favourites)
                        val at = list.indexOf(group).coerceAtLeast(0)
                        onPlay(
                            list.map { livePlayable(it, library.account, library.serverAheadSec) },
                            at,
                            true,
                            SMALL_TV_KEY,
                        )
                    }
                }
            },
            back = if (state.resumeKey == SMALL_TV_KEY) resume else null,
        )
    val tone =
        if (section == Section.SETTINGS) state.settingsPage?.let { Tones.settings(it) } ?: Tones.slate
        else Tones.section(section.label)
    CompositionLocalProvider(
        LocalSmallTv provides smallTv,
        LocalTone provides tone,
        LocalToneIcon provides
            (SettingsPlan.pages.firstOrNull { it.name == state.settingsPage }?.icon ?: KueSettings.Icons.GEAR),
    ) {
        Box(Modifier.fillMaxSize().then(if (Looks.glass == 0) Modifier.lit(tone) else Modifier)) {
            if (phone) {
                // Phone: the menu is a strip across the top that slides sideways; the section fills the rest.
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Home has its own tiles for the sections, so the strip is left off it.
                    if (section != Section.HOME) {
                        // The strip slides to the section being shown, with some of the next one, so it is never out
                        // of sight.
                        val strip = rememberScrollState()
                        val places = remember { HashMap<Section, IntRange>() }
                        val spare = with(LocalDensity.current) { 56.dp.roundToPx() }
                        LaunchedEffect(section) {
                            withFrameNanos {}
                            withFrameNanos {}
                            val at = places[section] ?: return@LaunchedEffect
                            val to = stripScroll(strip.value, strip.viewportSize, at.first - spare, at.last + spare)
                            if (to != strip.value) strip.animateScrollTo(to)
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(strip),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Section.entries.forEach { s ->
                                Box(
                                    Modifier.onPlaced {
                                        val x = it.positionInParent().x.toInt()
                                        places[s] = x..x + it.size.width
                                    }
                                ) {
                                    Chip(s.label, s == section, section = s) { section = s }
                                }
                            }
                        }
                    }
                    Pane(null, this, section).body()
                }
            } else if (section == Section.HOME) {
                // TV: Home fills the screen, with no menu down the side.
                Pane(null, null, section).body()
            } else {
                Box(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalPanels provides panels) {
                        // As on Freely: the sections in a bar across the top, and below it the section itself, with at
                        // most
                        // one column down the left (the categories). ▲ from the top of a list goes up into the bar.
                        Column(
                            Modifier.fillMaxSize()
                                .padding(horizontal = 24.dp, vertical = 16.dp)
                                .onFocusChanged { panels.anyHas = it.hasFocus }
                                // Which key is being pressed: only ▲ goes up into the bar, so ◀ ▶ never jump up into
                                // it.
                                .onPreviewKeyEvent { e ->
                                    if (e.type == KeyEventType.KeyDown) bar.up = e.key == Key.DirectionUp
                                    false
                                },
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val inSection = remember { FocusRequester() }
                            TopBar(
                                section,
                                menuFocus,
                                bar,
                                {
                                    (section == Section.SETTINGS && state.settingsPage == null && settingsTop.take()) ||
                                        inSection.take()
                                },
                                exitFocus,
                            ) {
                                section = it
                            }
                            Row(
                                Modifier.focusRequester(inSection).fillMaxWidth().weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                // The small TV: on every section the same size and place as Live TV's, on the right,
                                // with what is on that channel underneath. Live TV draws its own, which follows the
                                // remote down the list. The TV Guide's grid also draws its own, in its top right
                                // corner, so the grid can run the full width of the screen. Movies and Series draw it
                                // themselves, beside the strip above the posters.
                                val small = LastLive.item
                                val wanted = remember(Choices.changes) { Choices.smallTv(context) }
                                val sideTv: (@Composable (Modifier) -> Unit)? =
                                    if (small != null && wanted)
                                        ({ m ->
                                            MiniTv(
                                                small,
                                                m.focusProperties { canFocus = !bar.inside },
                                                nameOnPicture = true,
                                            )
                                        })
                                    else null
                                CompositionLocalProvider(LocalSideTv provides sideTv) {
                                    Pane(this, null, section).body()
                                }
                                val guideGrid = section == Section.GUIDE && state.guide.open == null
                                // A series open: what it is about goes under the small TV, in place of the channel's
                                // programme details. In Search, the same for the film or series the remote is on. In
                                // Films and Series the panel is the channel's programme again, as in every other
                                // section; the film or series the remote is on is told about in the bigger strip above
                                // the posters.
                                val seriesOpen =
                                    if (section == Section.SERIES)
                                        state.openShow?.let {
                                            InfoCard(
                                                it.name,
                                                "",
                                                it.about,
                                                if (it.id.startsWith(Catalogue.PREFIX))
                                                    "series" to it.id.removePrefix(Catalogue.PREFIX)
                                                else null,
                                            )
                                        }
                                    else if (section == Section.SEARCH) state.searchInfo else null
                                val recShown = if (section == Section.RECORDINGS) state.recShown else null
                                val ownTv = section == Section.FILMS || section == Section.SERIES
                                if (
                                    !ownTv &&
                                        ((small != null && wanted && section != Section.LIVE && !guideGrid) ||
                                            seriesOpen != null ||
                                            recShown != null)
                                ) {
                                    val group =
                                        remember(small?.url, library) { small?.let { library.liveIndex.playing(it) } }
                                    val narrow = section == Section.FILMS || section == Section.SERIES
                                    Column(
                                        Modifier.width(if (narrow) 220.dp else SIDE_WIDTH).fillMaxHeight(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        // ▼ from the bar along the top goes into the section, never onto the small TV.
                                        // In Search the details have the whole side to themselves.
                                        if (
                                            small != null &&
                                                wanted &&
                                                !(section == Section.SEARCH && seriesOpen != null) &&
                                                recShown == null
                                        )
                                            MiniTv(
                                                small,
                                                Modifier.fillMaxWidth().focusProperties { canFocus = !bar.inside },
                                            )
                                        if (recShown != null)
                                            RecordingPanel(recShown, library, Modifier.fillMaxWidth().weight(1f))
                                        else if (seriesOpen != null)
                                            InfoBox(seriesOpen, Modifier.fillMaxWidth().weight(1f))
                                        else if (group != null)
                                            ProgrammeDetails(group, library.account, Modifier.fillMaxWidth().weight(1f))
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

/**
 * The category column: "All", then Favourites, then the provider's own in its order. Moving onto one shows it. Coming
 * into the column always lands on the one being shown, so arriving never changes it.
 */
@Composable
internal fun Categories(
    categories: List<Category>,
    chosen: String,
    list: LazyListState,
    /** OK (or a tap) on a category, where that does more than show it; the usual is to show it. */
    onPress: ((String) -> Unit)? = null,
    /** Hold OK on a category, for those that have something to do then. */
    onHold: ((String) -> Unit)? = null,
    /** The section's own Search ("Search movies"), above the categories. */
    search: Pair<String, () -> Unit>? = null,
    onChoose: (String) -> Unit,
) {
    val press: (String) -> Unit = { id -> if (onPress != null) onPress(id) else onChoose(id) }
    if (LocalPhone.current) {
        // Phone: a strip of categories that slides sideways. A tap shows that category. The one shown is kept in sight.
        LaunchedEffect(chosen, categories.size) {
            withFrameNanos {}
            val at =
                (if (search != null) 1 else 0) +
                    when (chosen) {
                        ALL -> 0
                        FAVOURITES -> 1
                        else ->
                            2 +
                                (categories.indexOfFirst { it.id == chosen }.takeIf { it >= 0 }
                                    ?: return@LaunchedEffect)
                    }
            val info = list.layoutInfo
            val whole =
                info.visibleItemsInfo.any {
                    it.index == at && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset
                }
            if (!whole) list.animateScrollToItem((at - 1).coerceAtLeast(0))
        }
        LazyRow(Modifier.fillMaxWidth(), state = list, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (search != null)
                item(key = "__search") { Chip("Search", false, section = Section.SEARCH) { search.second() } }
            item(key = ALL) { Chip("All", chosen == ALL, icon = Glyph.ALL) { onChoose(ALL) } }
            item(key = FAVOURITES) {
                Chip("Favourites", chosen == FAVOURITES, icon = Glyph.STAR) { onChoose(FAVOURITES) }
            }
            itemsIndexed(categories, key = { _, c -> c.id }) { _, c ->
                Chip(c.name, chosen == c.id, onHold = onHold?.let { h -> { h(c.id) } }, icon = categoryGlyph(c.id)) {
                    press(c.id)
                }
            }
        }
        return
    }
    val chosenFocus = remember { FocusRequester() }
    val panels = LocalPanels.current
    // Landed on the folded edge: once the column has opened, onto the category being shown.
    LaunchedEffect(panels?.catsWanted) {
        if (panels == null || !panels.catsWanted) return@LaunchedEffect
        withFrameNanos {}
        val at =
            when (chosen) {
                ALL -> 0
                FAVOURITES -> 1
                else -> 2 + categories.indexOfFirst { it.id == chosen }.coerceAtLeast(0)
            }
        if (list.layoutInfo.visibleItemsInfo.none { it.index == at }) list.scrollToItem(at)
        withFrameNanos {}
        withFrameNanos {}
        runCatching { chosenFocus.requestFocus() }
        // The remote is in the categories now: say so before the "opening" mark goes (see the menu's own).
        panels.zone = Zone.CATEGORIES
        panels.catsWanted = false
    }
    if (panels != null) {
        DisposableEffect(panels) {
            panels.catsShown = true
            onDispose { panels.catsShown = false }
        }
    }
    // The categories column is always open: it is the one column down the left. The remote resting on a category shows
    // it; moving quickly past categories doesn't fetch each one's list, so going down a long column stays quick.
    var landed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(landed) {
        val id = landed ?: return@LaunchedEffect
        delay(350)
        if (id != chosen) {
            Report.note(
                "Lists",
                "remote rested on a category: showing " + (categories.firstOrNull { it.id == id }?.name ?: id),
            )
            onChoose(id)
        }
    }
    val row: @Composable (String, String) -> Unit = { id, name ->
        CompositionLocalProvider(LocalRowCards provides false) {
            FocusRow(
                name,
                { press(id) },
                (if (chosen == id) Modifier.focusRequester(chosenFocus) else Modifier)
                    // ▼ from the top bar lands in the list beside the categories, not on them.
                    .focusProperties { canFocus = panels?.bar?.inside != true },
                chosen = chosen == id,
                onFocus = { landed = id },
                textSize = 18.sp,
                narrow = true,
                onHold = onHold?.let { h -> { h(id) } },
                icon = categoryGlyph(id),
            )
        }
    }
    Column(
        Modifier.width(248.dp * LocalTextScale.current)
            .fillMaxHeight()
            .onFocusChanged { panels?.catsHas = it.hasFocus }
            // Coming into the column (with the section's Search above it) always lands on the category being shown;
            // the Search row is reached by going up from the first category.
            .then(
                if (search != null)
                    Modifier.focusProperties {
                            onEnter = { if (panels?.bar?.inside != true) runCatching { chosenFocus.requestFocus() } }
                        }
                        .focusGroup()
                else Modifier
            )
            .background(Panel, RoundedCornerShape(16.dp))
            .padding(vertical = 16.dp, horizontal = 8.dp)
    ) {
        if (search != null)
            FocusRow(
                search.first,
                search.second,
                Modifier.focusProperties { canFocus = panels?.bar?.inside != true },
                look = Look.OTHER,
                drawn = KueSettings.Icons.SEARCH,
                textSize = 18.sp,
                narrow = true,
            )
        Heading("Categories")
        LazyColumn(
            Modifier.fillMaxSize()
                .focusProperties {
                    onEnter = { if (panels?.bar?.inside != true) runCatching { chosenFocus.requestFocus() } }
                }
                .focusGroup(),
            state = list,
        ) {
            item(key = ALL) { row(ALL, "All") }
            item(key = FAVOURITES) { row(FAVOURITES, "Favourites") }
            itemsIndexed(categories, key = { _, c -> c.id }) { _, c -> row(c.id, c.name) }
        }
    }
}

/** What Settings needs from the app around it: switching provider, and the Google Drive backup. */
internal class SettingsExtras(
    val switchProvider: (Account) -> Unit = {},
    val addProvider: () -> Unit = {},
    val backUp: () -> Unit = {},
    val restore: () -> Unit = {},
    /** What the last backup or restore said. */
    val driveNote: String = "",
)
