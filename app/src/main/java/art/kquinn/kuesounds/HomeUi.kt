// v2026.12.31.2
package art.kquinn.kuesounds

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.media3.cast.MediaRouteButton
import art.kquinn.kuesounds.KueSettings.surface
import art.kquinn.kuesounds.Ui.MenuLines
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun Ui.Gone(back: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PullHandle(back)
        Words("This is no longer in your music.", 15, K.Soft, modifier = Modifier.padding(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Ui.Home(albums: List<Album>, artists: List<Artist>, songs: List<Track>, go: (Screen) -> Unit) {
    // Opens on the part chosen in Settings.
    var tab by rememberSaveable {
        mutableStateOf(Tab.entries.firstOrNull { it.name == PlayPrefs.startPart } ?: Tab.ALBUMS)
    }
    var query by rememberSaveable { mutableStateOf("") }
    // The phone's Back goes back one step: clears a search, then returns to the part shown before (Songs back to
    // Albums, Radio back to Music), and only then leaves KueSounds.
    val trail = remember { mutableStateListOf<Tab>() }
    var shownTab by remember { mutableStateOf(tab) }
    var stepping by remember { mutableStateOf(false) }
    LaunchedEffect(tab) {
        if (tab != shownTab) {
            if (!stepping) {
                trail.remove(shownTab)
                trail.add(shownTab)
            }
            stepping = false
            shownTab = tab
        }
    }
    // The search box shows once the search icon is tapped.
    var searching by rememberSaveable { mutableStateOf(false) }
    var fixing by remember { mutableStateOf(false) }
    // The landing page: big boxes for Music, Playlists, Podcasts and the rest, each with what is in it. KueSounds
    // opens on it; the K and the name, or Back, come back to it.
    var landing by rememberSaveable { mutableStateOf(true) }
    val enter = { t: Tab ->
        trail.clear()
        if (t == Tab.PODCASTS) PodUi.view = PodUi.SHOWS
        if (t == Tab.RADIO) OnlineUi.openRadio()
        tab = t
        shownTab = t
        landing = false
        query = ""
        searching = false
    }
    // The bar along the bottom, for the part showing: a place asked for, and which is showing.
    LaunchedEffect(Front.Nav.want) {
        val w = Front.Nav.want ?: return@LaunchedEffect
        when {
            w.startsWith("tab:") -> Tab.entries.firstOrNull { it.name == w.removePrefix("tab:") }?.let { enter(it) }
            w.startsWith("pod:") -> PodUi.view = w.removePrefix("pod:")
            w.startsWith("radio:") -> OnlineUi.toRadio(w.removePrefix("radio:"))
        }
        Front.Nav.want = null
    }
    Front.Nav.area =
        when {
            landing || searching || query.isNotBlank() -> ""
            tab in musicViews -> "music"
            tab == Tab.PODCASTS -> "podcasts"
            tab == Tab.RADIO -> "radio"
            else -> ""
        }
    Front.Nav.at =
        when (Front.Nav.area) {
            "music" -> "tab:" + (if (tab in moreParts) Tab.MORE.name else tab.name)
            "podcasts" -> "pod:" + PodUi.view
            "radio" -> "radio:" + OnlineUi.radioAt
            else -> ""
        }
    BackHandler(enabled = searching || query.isNotBlank() || trail.isNotEmpty() || !landing) {
        if (searching || query.isNotBlank()) {
            query = ""
            searching = false
        } else if (trail.isNotEmpty()) {
            stepping = true
            tab = trail.removeAt(trail.lastIndex)
        } else landing = true
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth()) {
            // The K and the name with the icons show on the front page and while searching; a section's own page
            // has its back arrow, name and cross instead.
            if (landing || searching || query.isNotBlank())
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp)) {
                    Row(Modifier.height(KueSettings.TITLE_ROW), verticalAlignment = Alignment.CenterVertically) {
                        // The K and the name take you home: Albums, nothing searched.
                        Row(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Home") {
                                landing = true
                                query = ""
                                searching = false
                                trail.clear()
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Mark(36.dp)
                            Spacer(Modifier.width(8.dp))
                            Brand(36.dp, Modifier.weight(1f))
                        }
                        // What is left to check: a spanner with how many, opening the ways to fix them.
                        val view0 = Scanner.view
                        val toCheck =
                            remember(Scanner.data, view0, Scanner.running) {
                                Scanner.left(view0, Scanner.data).total
                            }
                        if (toCheck > 0 && !Scanner.running && !Fixer.running) {
                            TopIcon(
                                KueSettings.Icons.FIX,
                                toCheck.toString() + " music files to check",
                                on = fixing,
                                badge = if (toCheck > 99) "99+" else toCheck.toString(),
                                tint = K.Accent,
                            ) {
                                fixing = !fixing
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        // Cast is in Settings › Playback and on the player, not up here.
                        TopIcon(
                            KueSettings.Icons.SEARCH,
                            "Search everything",
                            on = searching || query.isNotBlank(),
                        ) {
                            if (searching || query.isNotBlank()) {
                                searching = false
                                query = ""
                            } else searching = true
                        }
                        Spacer(Modifier.width(6.dp))
                        // The tools used now and then, in one ⋮ that drops down on the right.
                        var tools by remember { mutableStateOf(false) }
                        Box {
                            TopIcon(KueSettings.Icons.MORE, "More", on = tools) { tools = true }
                            // A sheet in groups, as the player's More.
                            if (tools)
                                Sheet({ tools = false }) { _ ->
                                    val opened = remember { System.currentTimeMillis() }
                                    with(MenuLines(opened, sheet = true) { tools = false }) {
                                        Group("Find Music", SongIcons.WAVE) {
                                            Line("Name that song", icon = SongIcons.WAVE) { go(Screen.NameSong) }
                                            Line("Say what to play", icon = KueSettings.Icons.MIC) {
                                                askVoice = true
                                            }
                                            Line("Find by the words", icon = MoreIcons.FIND_WORDS) {
                                                go(Screen.LyricsFind)
                                            }
                                            Line("Most played", icon = MoreIcons.CHART) { go(Screen.Stats) }
                                        }
                                        Group("Do More With It", MoreIcons.SPARKLE) {
                                            Line("In step", icon = MoreIcons.SPEED, below = "Music to your own steps") {
                                                go(Screen.Step)
                                            }
                                            Line("Name that tune", icon = KueSettings.Icons.HELP) { go(Screen.Tunes) }
                                            Line("Practise", icon = MoreIcons.HISTORY, below = "Slower, another key, again") {
                                                go(Screen.Practice)
                                            }
                                            Line("When you were young", icon = MoreIcons.SUN) { go(Screen.Young) }
                                            Line("Your headphones", icon = MoreIcons.HEADPHONES) { go(Screen.Headphones) }
                                        }
                                        Group("Other Services", KueSettings.Icons.OPEN) {
                                            Line("Spotify", icon = KueSettings.Icons.MUSIC) { enter(Tab.SPOTIFY) }
                                            Line("YouTube", icon = KueSettings.Icons.VIDEO) { enter(Tab.YOUTUBE) }
                                        }
                                        Group("Tools & Settings", KueSettings.Icons.GEAR) {
                                            Line("Car mode", icon = MoreIcons.CAR) { go(Screen.Car) }
                                            Line("Wake-up music", icon = MoreIcons.ALARM, below = Alarm.summary()) {
                                                go(Screen.WakeUp)
                                            }
                                            Line("Sound", icon = KueSettings.Icons.EQUALISER) {
                                                settingsAt = "app|Sound profiles"
                                                go(Screen.Settings)
                                            }
                                            // Settings is in here, not a cog beside it.
                                            Line("Settings", icon = KueSettings.Icons.GEAR) { go(Screen.Settings) }
                                        }
                                    }
                                }
                        }
                    }
                    if (fixing) FixMenu(go) { fixing = false }
                }
            if (searching || query.isNotBlank())
                Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
                    SearchBox(query, focus = searching && query.isEmpty()) { query = it }
                }
            if (query.isBlank() && !landing) {
                // The music part last shown, so Music opens where it was left.
                var lastMusic by rememberSaveable {
                    mutableStateOf(if (tab in musicViews) tab else PlayPrefs.musicOrder().first())
                }
                if (tab in musicViews) lastMusic = tab
                // The part's top: its name and search, then its header box.
                val nf = { x: Int -> String.format("%,d", x) }
                val head: Pair<String, String> =
                    when (tab) {
                        Tab.SONGS ->
                            KueSettings.Icons.MUSIC to
                                nf(Scanner.view.songs.size) + " songs · " + nf(Scanner.view.albums.size) + " albums"
                        Tab.ALBUMS -> SongIcons.ALBUM to nf(Scanner.view.albums.size) + " albums"
                        Tab.ARTISTS -> KueSettings.Icons.PERSON to nf(Scanner.view.artists.size) + " artists"
                        Tab.GENRES -> KueSettings.Icons.GENRE to "Your music by its kind"
                        Tab.COMPOSERS -> KueSettings.Icons.COMPOSER to "Who wrote it"
                        Tab.PLAYLISTS ->
                            KueSettings.Icons.PLAYLIST to
                                remember(Sync.entries) { Playlists.all().size + SmartLists.of("songs").size }
                                    .let {
                                        if (it == 0) "Make your first playlist"
                                        else nf(it) + if (it == 1) " playlist" else " playlists"
                                    }
                        Tab.FAVOURITES ->
                            KueSettings.Icons.STAR to
                                remember(Sync.entries) { Sync.favouriteIds().size }
                                    .let { nf(it) + if (it == 1) " song" else " songs" }
                        Tab.ON_PHONE -> KueSettings.Icons.PHONE to "Saved to play with no internet"
                        Tab.FOLDERS -> MoreIcons.FOLDER to "As they are in your Drive"
                        Tab.PODCASTS ->
                            KueSettings.Icons.PODCAST to
                                remember(Podcasts.shows, Sync.entries) { Podcasts.followed().size }
                                    .let { if (it == 0) "Find a show" else nf(it) + if (it == 1) " show" else " shows" }
                        Tab.RADIO -> KueSettings.Icons.RADIO to "Live stations"
                        Tab.SPOTIFY ->
                            KueSettings.Icons.MUSIC to if (SpotifyLink.connected) "Connected" else "Not linked yet"
                        Tab.YOUTUBE -> KueSettings.Icons.VIDEO to "Music videos"
                        Tab.MORE -> KueSettings.Icons.PARTS to ""
                    }
                // Shuffle is in the ⋮ menu, a group of its own above Show as and Sort by.
                Front.SectionTop(
                    head.first,
                    tab.label,
                    head.second,
                    back = { if (tab in moreParts) tab = Tab.MORE else landing = true },
                    header = true,
                    extra = {
                        // Search, how it is shown, picking and sorting, all in one ⋮ in the header. Parts with
                        // nothing else keep the search icon.
                        if (tab == Tab.PODCASTS) PodUi.Menu(go) { searching = true }
                        else if (
                            tab in Views.defaults || sortsFor(tab) != null || shuffleHere != null || Playing.shuffle
                        )
                            HeaderMenu(tab) { searching = true }
                        // Radio has a Search of its own along the bottom.
                        else if (tab != Tab.RADIO) TopIcon(KueSettings.Icons.SEARCH, "Search everything") { searching = true }
                        Spacer(Modifier.width(6.dp))
                    },
                )
                // The parts are in the bar along the bottom, and More.
            }
            Column(
                Modifier.padding(horizontal = 16.dp).gapBelow(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Status(go)
            }
        }
        // Pull down on a music list to look for new music, on Podcasts for new episodes. The spinner shows a moment;
        // the look itself is shown in the line above.
        var pulled by remember { mutableStateOf(false) }
        LaunchedEffect(pulled) {
            if (pulled) {
                delay(1200)
                pulled = false
            }
        }
        val pullable =
            !landing &&
                query.isBlank() &&
                (tab in listOf(Tab.ALBUMS, Tab.SONGS, Tab.ARTISTS, Tab.GENRES, Tab.COMPOSERS) &&
                    Scanner.data.tracks.isNotEmpty() || tab == Tab.PODCASTS && Podcasts.shows.isNotEmpty())
        val part: @Composable () -> Unit = {
            when {
                landing && query.isBlank() -> Landing(go) { enter(it) }
                // Podcasts don't need any music in the Drive.
                tab == Tab.PODCASTS && query.isBlank() -> PodUi.Home(go)
                tab == Tab.RADIO && query.isBlank() -> OnlineUi.RadioTab()
                tab == Tab.SPOTIFY && query.isBlank() -> OnlineUi.SpotifyTab()
                tab == Tab.YOUTUBE && query.isBlank() -> OnlineUi.YouTubeTab(go)
                tab == Tab.PLAYLISTS && query.isBlank() && Scanner.data.tracks.isNotEmpty() ->
                    ListUi.Home(go, Views.layout(Tab.PLAYLISTS))
                tab == Tab.MORE && query.isBlank() -> MorePage(go) { tab = it }
                query.isNotBlank() -> {
                    val results =
                        remember(query, albums) { Library.search(query, Scanner.data.tracks, albums, artists) }
                    // Everything else too: playlists, genres, podcasts and their episodes, books, sounds and radio.
                    val genres =
                        remember(Scanner.data) {
                            Scanner.data.tracks
                                .map { Library.shownGenre(it, Scanner.data) }
                                .filter { it.isNotBlank() }
                                .distinct()
                                .sorted()
                        }
                    val more =
                        remember(query, genres, Podcasts.shows, Podcasts.episodes, Books.books) {
                            searchElsewhere(query, genres, go)
                        }
                    SearchResults(results, more, go)
                }
                Scanner.data.tracks.isEmpty() -> Empty()
                tab == Tab.ALBUMS -> AlbumsPart(albums, Tab.ALBUMS, go)
                tab == Tab.ARTISTS -> ArtistList(artists, Views.layout(Tab.ARTISTS), go)
                tab == Tab.GENRES -> GenreList(albums, Views.layout(Tab.GENRES), go)
                tab == Tab.COMPOSERS -> ComposerList(Views.layout(Tab.COMPOSERS), go)
                tab == Tab.SONGS -> SongsPart(songs, Tab.SONGS, go)
                tab == Tab.FAVOURITES -> {
                    val ids = Sync.favouriteIds()
                    val favs = remember(ids, songs) { songs.filter { it.id in ids } }
                    if (favs.isEmpty()) Note("Tap the heart on a playing song to keep it here.")
                    else SongsPart(favs, Tab.FAVOURITES, go)
                }
                tab == Tab.ON_PHONE -> {
                    val saved = Offline.saved
                    val onPhone = remember(saved, albums) { albums.filter { al -> al.tracks.any { it.id in saved } } }
                    if (onPhone.isEmpty())
                        Note("Save an album to play it with no internet. Open an album and tap Save to device.")
                    else AlbumShelf(onPhone, Views.layout(Tab.ON_PHONE), go)
                }
                else -> FolderList(null, Scanner.data, go)
            }
        }
        // Swipe the list sideways for the next or previous part of Music, in their order. Not on the Jukebox, which
        // turns sideways itself. Sideways through the bar's places, in the bar's order; the parts inside More don't
        // swipe.
        val inOrder = barMusic
        val swipes = !landing && query.isBlank() && tab in barMusic && Views.layout(tab) != Views.Layout.JUKEBOX
        val sideways =
            if (swipes)
                with(Motion) {
                    Modifier.swipeBetween(inOrder.size, inOrder.indexOf(tab).coerceAtLeast(0)) { tab = inOrder[it] }
                }
            else Modifier
        if (pullable)
            PullToRefreshBox(
                isRefreshing = pulled,
                onRefresh = {
                    pulled = true
                    if (tab == Tab.PODCASTS) Podcasts.lookForNew() else if (!Scanner.running) Scanner.scan()
                },
                modifier = Modifier.weight(1f).then(sideways),
            ) {
                part()
            }
        else Box(Modifier.weight(1f).then(sideways)) { part() }
    }
}

/**
 * The front page: the carry-on card, then Listen, Discover and Experience, each box saying what is in it, and Settings.
 */
@Composable
private fun Ui.Landing(go: (Screen) -> Unit, open: (Tab) -> Unit) {
    val data = Scanner.data
    val view = Scanner.view
    val n = { x: Int -> String.format("%,d", x) }
    val songs = view.songs.size
    val lists = remember(Sync.entries) { Playlists.all().size }
    val favs = remember(Sync.entries) { Sync.favouriteIds().size }
    val newEpisodes = remember(Podcasts.episodes, Podcasts.touches) { Podcasts.queued().size }
    @Suppress("UNUSED_VARIABLE") val seenBooks = Books.changes
    val books = Books.books
    val music =
        Tab.entries.firstOrNull {
            it.name == PlayPrefs.startPart &&
                it in musicViews &&
                it != Tab.PLAYLISTS &&
                it != Tab.FAVOURITES &&
                it != Tab.ALBUMS
        } ?: Tab.SONGS
    fun S(name: String, icon: String, line: String, warn: Boolean = false, go: () -> Unit) =
        Front.Spot(name, icon, line, warn, emptyList(), go)
    // The parts as small pills: Music holds songs, albums, artists, playlists and the rest, picked inside it.
    val pills =
        listOf(
            S("Music", KueSettings.Icons.MUSIC, if (songs == 0) "" else n(songs) + " songs") {
                open(Tab.entries.firstOrNull { it.name == PlayPrefs.startPart && it in musicViews } ?: Tab.SONGS)
            },
            S(
                "Podcasts",
                KueSettings.Icons.PODCAST,
                if (newEpisodes > 0) n(newEpisodes) + " new" else "",
                newEpisodes > 0,
            ) {
                open(Tab.PODCASTS)
            },
            S("Books", MoreIcons.BOOK, if (books.isEmpty()) "" else n(books.size)) { go(Screen.Books) },
            S("Radio", KueSettings.Icons.RADIO, "") { open(Tab.RADIO) },
            S("Playlists", KueSettings.Icons.PLAYLIST, "") { open(Tab.PLAYLISTS) },
        ) // Songs to check are on Music's own top bar and in Settings, not a sixth pill.
    // What was played last, newest first: songs, podcast episodes and books together, each with what it is.
    val recent =
        remember(data, Playing.currentId, Podcasts.episodes, Books.changes) { recentCards(data, go, 12, 4, 4, 14) }
    // Mixes made from your music.
    val mixes by
        produceState(emptyList<Smart.Mix>(), view.songs.size) {
            value =
                withContext(Dispatchers.Default) {
                    runCatching {
                            Smart.mixes(view.songs, Scanner.data, Sync.favouriteIds())
                                .filter { it.songs.size >= 5 }
                                .take(10)
                        }
                        .getOrDefault(emptyList())
                }
        }
    val relax =
        listOf(
            S("Sleep", MoreIcons.MOON, "Fall asleep") { go(Screen.Relax("sleep")) },
            S("Relax", SongIcons.RELAX, "Rain, sea, noise") { go(Screen.Relax("relax")) },
            S("Focus", MoreIcons.FOCUS, "Work to sound") { go(Screen.Relax("focus")) },
            S("Meditation", SongIcons.MEDITATE, "Timer with bells") { go(Screen.Relax("meditate")) },
        )
    Front.Page(pills, recent, mixes, relax, go)
}

/**
 * What was played last, newest first: up to [songs] songs, [episodes] podcast episodes and [books] books together,
 * [total] in all, each with what it is. Home shows a few; its See all shows many.
 */
fun Ui.recentCards(
    data: LibraryData,
    go: (Screen) -> Unit,
    songs: Int,
    episodes: Int,
    books: Int,
    total: Int,
): List<Front.Recent> {
    val played =
        data.tracks
            .asSequence()
            .filter { Smart.playsOf(it.id).second > 0 }
            .sortedByDescending { Smart.playsOf(it.id).second }
            .take(songs)
            .toList()
    val songCards = played.mapIndexed { i, t ->
        Front.Recent(
            Scanner.coverOf(t),
            t.title,
            t.artist,
            KueSettings.Icons.MUSIC,
            "Song",
            Smart.playsOf(t.id).second,
        ) {
            Playing.play(played, i)
            go(Screen.NowPlaying)
        }
    }
    val eps = Podcasts.inProgress().take(episodes)
    val epCards = eps.map { e ->
        val show = Podcasts.showOf(e)
        Front.Recent(
            e.art.ifEmpty { show?.art.orEmpty() }.ifEmpty { null },
            e.title,
            show?.title.orEmpty(),
            KueSettings.Icons.PODCAST,
            "Podcast",
            Podcasts.lastHeard(e.id),
        ) {
            Playing.playEpisode(e)
            go(Screen.NowPlaying)
        }
    }
    val bookCards =
        Books.inProgress().take(books).map { b ->
            Front.Recent(
                Books.coverOf(b),
                b.title,
                b.author,
                MoreIcons.BOOK,
                if (b.audio) "Audiobook" else "Book",
                Books.place(b.id).at,
            ) {
                go(Screen.BookPage(b.id))
            }
        }
    return (songCards + epCards + bookCards).sortedByDescending { it.at }.take(total)
}

@Composable
fun Ui.Note(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp)) { Words(text, 17, K.Soft) }
}

/**
 * Cast: Google's own cast button in a Kue square. Tapped, it lists the TVs and speakers on the home Wi-Fi; picked, the
 * music moves there from where it had got to, and the same button lets it go again.
 */
@Composable
internal fun Ui.CastButton(size: Dp, round: Boolean = false, plain: Boolean = false) {
    Box(
        Modifier.size(size)
            .clip(if (round) CircleShape else RoundedCornerShape(12.dp))
            .then(if (plain) Modifier else Modifier.background(K.Panel)),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (round) K.Soft else K.Ink) {
            MediaRouteButton(Modifier.size(size))
        }
    }
}

/** A square icon in the top bar; its name said when held; a number on its corner when given. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Ui.TopIcon(
    icon: String,
    label: String,
    on: Boolean = false,
    badge: String = "",
    tint: Color = K.Ink,
    onClick: () -> Unit,
) {
    val ctx = LocalContext.current
    Box(Modifier.size(40.dp)) {
        Box(
            Modifier.fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(
                    onClickLabel = label,
                    onLongClick = {
                        Toast.makeText(ctx, label, Toast.LENGTH_SHORT).show()
                    },
                    onClick = onClick,
                )
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(icon, 22.dp, if (on) K.Accent else tint, SongIcons.lineFor(icon, 2f))
        }
        if (badge.isNotEmpty())
            Box(
                Modifier.align(Alignment.TopEnd)
                    .offset(x = 5.dp, y = (-5).dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(K.Accent)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    badge,
                    color = K.Page,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
    }
}

/**
 * The ways to fix what is left, in a sheet up from the bottom as every other menu: by hand or with AI, the changes to
 * review, and the whole of Library tools in Settings.
 */
@Composable
private fun Ui.FixMenu(go: (Screen) -> Unit, onClose: () -> Unit) {
    val data = Scanner.data
    val view = Scanner.view
    val left = remember(data, view) { Scanner.left(view, data) }
    val items = remember(left) { ReviewUi.items(left) }
    val toReview = remember(data) { Scanner.toReview(data) }
    val answers =
        remember(left, AiSort.lastResult, AiSort.running) { AiSort.answersFor(items).count { it.second != null } }
    var doing by remember { mutableStateOf("") }
    when (doing) {
        "check" -> ReviewUi.Review(items, onClose = onClose)
        "fix" -> AiSortPanel(items, onByHand = { doing = "check" }, onClose = onClose)
        "review" -> ReviewUi.ReviewChanges(toReview, onClose)
        else ->
            Sheet(onClose) { close ->
                Grouped.Header(null, count(left.total, "music file") + " to check", AiSort.status)
                Grouped.Group("Library Management", KueSettings.Icons.FIX) {
                    Grouped.Line(
                        "Fix these files",
                        icon = KueSettings.Icons.FIX,
                        lit = true,
                        below =
                            if (answers > 0) counted(answers) + " AI answers to look over" else "By hand or with AI",
                    ) {
                        doing = "fix"
                    }
                    if (toReview.isNotEmpty())
                        Grouped.Line(
                            "Changes to review",
                            icon = KueSettings.Icons.BOX_TICK,
                            below = count(toReview.size, "song") + " put right for you",
                        ) {
                            doing = "review"
                        }
                    Grouped.Line("Library tools", icon = KueSettings.Icons.GEAR, below = "In Settings") {
                        close()
                        settingsAt = "app|Library tools"
                        go(Screen.Settings)
                    }
                }
                Grouped.End()
            }
    }
}

/** One line saying what the scan is doing, or what went wrong, or that a newer KueSounds is ready. */
@Composable
private fun Ui.Status(go: (Screen) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var updating by remember { mutableStateOf("") }
    var reopenNote by remember { mutableStateOf("") }
    val offer = Updates.offer
    if (offer != null) {
        Row(
            Modifier.fillMaxWidth().surface(Ui.look, RoundedCornerShape(12.dp), K.Raised).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val quietNow = KueUpdate.quiet(context)
            Words(
                if (updating.isNotEmpty()) updating
                else if (reopenNote.isNotEmpty()) reopenNote
                else
                    "Version " +
                        offer.name +
                        " is ready." +
                        if (quietNow) " Update now, or it goes on soon after you leave." else "",
                15,
                modifier = Modifier.weight(1f),
            )
            if (updating.isEmpty()) {
                // A ring keeps growing out of the button until it is tapped.
                Button(
                    "Update",
                    modifier = with(Motion) { Modifier.pingRing(true, corner = 22.dp) }.height(44.dp),
                ) {
                    if (!Updates.mayInstall(context)) {
                        Updates.openInstallPermission(context)
                    } else if (!Updates.mayReopen(context) && !Updates.askedReopen(context)) {
                        // Once: Android's switch that lets KueSounds open itself again after the update. Turned
                        // down, the update still goes on next tap, with a notice to open it.
                        Updates.markAskedReopen(context)
                        reopenNote =
                            "Turn on \"Allow display over other apps\" so KueSounds opens again by itself after updating, then come back and tap Update."
                        Updates.openReopenPermission(context)
                    } else {
                        // Already downloaded and written into the installer out of sight, so it goes on at once.
                        // Through Android's own installer, so from now on updates go on by themselves.
                        updating = "Putting version " + offer.name + " on…"
                        scope.launch {
                            val word = Updates.updateByHand(context) { updating = it }
                            if (Updates.offer == null) Updates.offer = offer.takeIf { !word.startsWith("Putting") }
                            updating = if (word.startsWith("Putting")) "" else word
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(40.dp).clickable(onClickLabel = "Not now") {
                        Updates.putOff = offer.code
                        Updates.offer = null
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Sign(Glyph.CLOSE, 18.dp, K.Soft)
                }
            }
        }
    }
    val status = Scanner.status.ifEmpty { Fixer.status }.ifEmpty { Offline.status }.ifEmpty { Updates.doing }
    if (status.isNotEmpty()) {
        // Tapped, it opens the part of Settings that shows it in full.
        val where =
            when {
                Scanner.status.isNotEmpty() -> "app|Library tools"
                Fixer.status.isNotEmpty() -> "app|Library tools"
                Offline.status.isNotEmpty() -> "privacy|Space on this phone"
                else -> "help|Version and updates"
            }
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = "Open in Settings") {
                    settingsAt = where
                    go(Screen.Settings)
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(color = K.Accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(10.dp))
            Words(status, 13, K.Soft, modifier = Modifier.weight(1f))
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2.2f)
        }
    }
    // What is left to check is the spanner at the top, with its number.
    if (Scanner.problem.isNotEmpty() && status.isEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Words(Scanner.problem, 15, K.Accent, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button("Try again", main = false, modifier = Modifier.height(44.dp)) { Scanner.scan() }
        }
    }
}

@Composable
private fun Ui.Empty() {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (Scanner.running) {
            CircularProgressIndicator(color = K.Accent)
            Spacer(Modifier.height(16.dp))
            Words("Looking through your Google Drive.", 17, K.Soft, centre = true)
        } else if (!signedIn) {
            Words("No music added yet.", 17, centre = true)
            Spacer(Modifier.height(20.dp))
            AddMusic()
        } else {
            Words("No music found in this Google Drive.", 17, centre = true)
            Spacer(Modifier.height(8.dp))
            Words(Google.email, 15, K.Soft, centre = true)
            Spacer(Modifier.height(20.dp))
            Button("Look again") { Scanner.scan() }
        }
    }
}
