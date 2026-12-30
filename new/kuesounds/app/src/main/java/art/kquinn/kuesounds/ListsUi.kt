// v2026.12.24
package art.kquinn.kuesounds

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import art.kquinn.kuesounds.KueMotion.glides
import art.kquinn.kuesounds.Ui.Item
import java.io.File
import kotlinx.coroutines.launch

/** The ⋯ on a row, a cover or a section's heading: every action for it. */
@Composable
fun Ui.MoreButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        KueSettings.Icon(MoreIcons.MORE_ACROSS, 22.dp, K.Soft, 2f, filled = true)
    }
}

/**
 * A part of the music section shown the chosen way: a plain list, a list with small pictures, or large covers. A tap
 * opens or plays; a hold or the ⋮ gives every action.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun Ui.Shelf(
    things: List<Item>,
    layout: Views.Layout,
    chosen: Set<String>? = null,
    onChoose: (String) -> Unit = {},
    go: (Screen) -> Unit = {},
) {
    if (layout == Views.Layout.JUKEBOX && chosen == null) {
        val discs =
            remember(things) {
                things.map { x ->
                    Jukebox.Disc(
                        x.key,
                        x.title,
                        x.below,
                        x.cover,
                        x.glyph,
                        x.round,
                        x.songs ?: { emptyList() },
                        x.onClick,
                        x.onHold,
                    )
                }
            }
        Jukebox.Wheel(discs, go)
    } else if (layout == Views.Layout.COVERS) {
        val across = PlayPrefs.changes.let { PlayPrefs.coverColumns }
        LazyVerticalGrid(
            columns = if (across > 0) GridCells.Fixed(across) else GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(things, key = { it.key }) { x ->
                Column(
                    glides().combinedClickable(onClick = x.onClick, onLongClick = x.onHold),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Cover(x.cover(), Modifier.fillMaxWidth().aspectRatio(1f), glyph = x.glyph, round = x.round)
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f).padding(top = 2.dp)) {
                            Words(x.title, 15, if (x.highlight) K.Accent else K.Ink, bold = true)
                            if (x.below.isNotEmpty()) Words(x.below, 13, K.Soft)
                        }
                        if (x.onHold != null) MoreButton("Everything you can do with it", x.onHold)
                    }
                }
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
            items(things, key = { it.key }) { x ->
                val picking = chosen != null
                val picked = chosen?.contains(x.key) == true
                Row(
                    glides()
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .nowMark(picked || x.highlight)
                        .combinedClickable(
                            onClick = if (picking) ({ onChoose(x.key) }) else x.onClick,
                            onLongClick = if (picking) null else x.onHold,
                        )
                        .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(
                        x.cover(),
                        Modifier.size(56.dp),
                        corner = 10.dp,
                        glyphSize = 24.dp,
                        glyph = x.glyph,
                        round = x.round,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Words(x.title, 15, if (x.highlight) K.Accent else K.Ink, bold = x.highlight)
                        if (x.below.isNotEmpty()) Words(x.below, 13, K.Soft)
                    }
                    if (picking)
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            KueSettings.Icon(
                                if (picked) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX,
                                22.dp,
                                if (picked) K.Accent else K.Soft,
                                2f,
                            )
                        }
                    else if (x.onHold != null) MoreButton("Everything you can do with it", x.onHold)
                }
            }
        }
    }
}

/**
 * The row over a list of songs or albums: how many, Sort (by what, and the other way round), Select to pick several,
 * and Shuffle all.
 */
@Composable
private fun Ui.ListTools(tab: Tab, onShuffle: () -> Unit) {
    // Shuffle all moved up into the header, where the cross was; this only tells the header what to shuffle. Not in
    // the Jukebox, which has its own Shuffle under the cover.
    val shuffle by rememberUpdatedState(onShuffle)
    val jukebox = Views.layout(tab) == Views.Layout.JUKEBOX
    DisposableEffect(tab, jukebox) {
        val mine: () -> Unit = { shuffle() }
        shuffleHere = if (jukebox) null else mine
        onDispose { if (shuffleHere === mine) shuffleHere = null }
    }
}

/** The orders a part's ⋯ offers, or none. */
internal fun Ui.sortsFor(tab: Tab): List<String>? =
    when (tab) {
        Tab.SONGS,
        Tab.FAVOURITES -> Views.songSorts
        Tab.ALBUMS -> Views.albumSorts
        else -> null
    }

/**
 * The header's ⋯: a sheet in groups, as every menu: shuffle, search and select, how the list is shown, and how it is
 * sorted.
 */
@Composable
internal fun Ui.HeaderMenu(tab: Tab, onSearch: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        TopIcon(KueSettings.Icons.MORE, "Search, view, select and sort", on = menu) { menu = true }
    }
    if (menu)
        Sheet({ menu = false }) { close ->
            val since = remember { System.currentTimeMillis() }
            val ctx = LocalContext.current
            var n = 0
            Grouped.Header(null, tab.label, "Search, view, select and sort")
            // Shuffle, lit while on, when a tap turns it off.
            val here = shuffleHere
            if (here != null || Playing.shuffle || tab == Tab.PLAYLISTS)
                Grouped.Group("Playback & Listening", KueSettings.Icons.MUSIC) {
                    if (here != null || Playing.shuffle)
                        SheetLine(
                            if (Playing.shuffle) "Shuffle is on" else "Shuffle this list",
                            n++,
                            since,
                            glyph = Glyph.SHUFFLE,
                            below = if (Playing.shuffle) "Tap to turn it off" else "",
                            lit = Playing.shuffle,
                        ) {
                            close()
                            if (Playing.shuffle) Playing.flipShuffle() else here?.invoke()
                        }
                    if (tab == Tab.PLAYLISTS) {
                        val all = Scanner.data.tracks
                        SheetLine(
                            "Shuffle all my music",
                            n++,
                            since,
                            glyph = Glyph.SHUFFLE,
                            below = String.format("%,d", all.size) + " songs",
                        ) {
                            close()
                            Playing.play(all, 0, shuffled = true)
                        }
                    }
                }
            Grouped.Group("Find & Select", KueSettings.Icons.SEARCH) {
                SheetLine("Search", n++, since, icon = KueSettings.Icons.SEARCH) {
                    close()
                    onSearch()
                }
                if (tab == Tab.SONGS || tab == Tab.FAVOURITES)
                    SheetLine("Select songs", n++, since, icon = KueSettings.Icons.BOX_TICK) {
                        close()
                        selectAskedFor = tab
                    }
            }
            if (tab in Views.defaults)
                Grouped.Group("Show As", KueSettings.Icons.VIEW_LIST) {
                    for (way in Views.layoutsFor(tab)) {
                        val on = Views.layout(tab) == way
                        SheetLine(way.label, n++, since, icon = way.icon, lit = on, choice = true) {
                            Views.set(tab, way)
                            close()
                        }
                    }
                }
            val sorts = sortsFor(tab)
            if (sorts != null)
                Grouped.Group("Sort By", KueSettings.Icons.SORT) {
                    sorts.forEachIndexed { i, name ->
                        SheetLine(name, n++, since, lit = Views.sortOf(tab) == i, choice = true) {
                            Views.setSort(tab, i)
                            close()
                        }
                    }
                    val rev = Views.reversedOf(tab)
                    SheetLine(
                        "Reverse the order",
                        n++,
                        since,
                        icon = if (rev) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX,
                        lit = rev,
                        choice = true,
                    ) {
                        Views.setReversed(tab, !rev)
                    }
                }
            if (tab == Tab.PLAYLISTS)
                Grouped.Group("File Management", MoreIcons.FOLDER) {
                    val all = Scanner.data.tracks
                    val kept = Offline.keepAll
                    SheetLine(
                        if (kept) "Kept on device" else "Keep all on device",
                        n++,
                        since,
                        icon = if (kept) KueSettings.Icons.TICK else KueSettings.Icons.PHONE,
                        below = String.format("%,d", all.count { it.id in Offline.saved }) + " on this phone",
                        lit = kept,
                    ) {
                        close()
                        Offline.setKeepAll(ctx, !kept)
                    }
                }
        }
}

/**
 * Picking songs: back on the left, how many, then icons: pick all (or none), add to a playlist, delete the files, and ⋮
 * for the rest. Hold an icon to see its name.
 */
@Composable
private fun Ui.SelectBar(all: List<Track>, chosen: Set<String>, onChange: (Set<String>?) -> Unit) {
    val ctx = LocalContext.current
    val picked = remember(all, chosen) { all.filter { it.id in chosen } }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    if (adding)
        ListUi.AddBox(
            count(picked.size, "song"),
            picked.map { it.id },
            onClose = {
                adding = false
                onChange(null)
            },
        )
    if (deleting)
        DeleteFiles(picked, count(picked.size, "song")) {
            deleting = false
            onChange(null)
        }
    BackHandler { onChange(null) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RoundButton(Glyph.BACK, "Stop selecting", 40.dp) { onChange(null) }
        Words(
            if (picked.isEmpty()) "Tap songs" else count(picked.size, "song"),
            15,
            bold = true,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        val allOn = all.isNotEmpty() && chosen.size == all.size
        HeadIcon(
            SongIcons.SELECT_ALL,
            if (allOn) "Pick none" else "Pick all " + String.format("%,d", all.size),
            allOn,
            ctx,
        ) {
            onChange(if (allOn) emptySet() else all.map { it.id }.toSet())
        }
        if (picked.isNotEmpty()) {
            HeadIcon(KueSettings.Icons.PLAYLIST, "Add to a playlist", false, ctx) { adding = true }
            HeadIcon(KueSettings.Icons.BIN, "Delete the files", false, ctx) { deleting = true }
            HeadIcon(KueSettings.Icons.MORE, "More", more, ctx) { more = true }
            // A sheet in groups, as every menu.
            if (more)
                Sheet({ more = false }) { close ->
                    val since = remember { System.currentTimeMillis() }
                    var n = 0
                    val item =
                        @Composable { label: String, icon: String, go: () -> Unit ->
                            SheetLine(label, n++, since, icon = icon) {
                                close()
                                go()
                                onChange(null)
                            }
                        }
                    Grouped.Header(null, count(picked.size, "song"), "Picked")
                    Grouped.Group("Playback & Listening", KueSettings.Icons.MUSIC) {
                        item("Play", KueSettings.Icons.PLAY) { Playing.play(picked, 0) }
                        item("Play next", KueSettings.Icons.PLAY_NEXT) {
                            upNextSaid(ctx, Playing.playNext(picked) ?: "Plays after the one playing.")
                        }
                        item("Add to queue", KueSettings.Icons.QUEUE) {
                            upNextSaid(ctx, Playing.addToQueue(picked) ?: "Added to the queue.")
                        }
                    }
                    Grouped.Group("Discover & Organise", KueSettings.Icons.DISC) {
                        item("Add to favourites", KueSettings.Icons.STAR) {
                            picked.forEach { Sync.put("fav:" + it.id, "1") }
                        }
                    }
                    Grouped.Group("File Management", MoreIcons.FOLDER) {
                        item("Save to device", KueSettings.Icons.PHONE) { Offline.save(ctx, picked) }
                    }
                }
        }
    }
}

/** Songs with their row of tools: sorted, picked several at a time, shuffled. */
@Composable
internal fun Ui.SongsPart(songs: List<Track>, tab: Tab, go: (Screen) -> Unit) {
    val sorted = remember(songs, Views.sortOf(tab), Views.reversedOf(tab)) { Views.sortSongs(songs, tab) }
    var chosen by remember { mutableStateOf<Set<String>?>(null) }
    Column(Modifier.fillMaxSize()) {
        val now = chosen
        LaunchedEffect(selectAskedFor) {
            if (selectAskedFor == tab) {
                chosen = emptySet()
                selectAskedFor = null
            }
        }
        if (now == null) ListTools(tab) { Playing.play(sorted, 0, shuffled = true) }
        else SelectBar(sorted, now) { chosen = it }
        Box(Modifier.weight(1f)) {
            SongList(sorted, go, Views.layout(tab), chosen, Views.sortOf(tab)) { id ->
                chosen = chosen?.let { if (id in it) it - id else it + id }
            }
        }
    }
}

/** Albums with their row of tools: sorted and shuffled. */
@Composable
internal fun Ui.AlbumsPart(albums: List<Album>, tab: Tab, go: (Screen) -> Unit) {
    val sorted = remember(albums, Views.sortOf(tab), Views.reversedOf(tab)) { Views.sortAlbums(albums, tab) }
    Column(Modifier.fillMaxSize()) {
        ListTools(tab) { Playing.play(albums.flatMap { it.tracks }, 0, shuffled = true) }
        Box(Modifier.weight(1f)) { AlbumShelf(sorted, Views.layout(tab), go) }
    }
}

/** Albums, shown the chosen way. */
@Composable
internal fun Ui.AlbumShelf(albums: List<Album>, layout: Views.Layout, go: (Screen) -> Unit) {
    var held by remember { mutableStateOf<Album?>(null) }
    held?.let { al -> AlbumBox(al, go) { held = null } }
    val things =
        remember(albums) {
            albums.map { al ->
                Item(
                    al.key,
                    al.title,
                    listOfNotNull(al.artist, al.year.takeIf { it > 0 }?.toString()).joinToString(" · "),
                    Glyph.DISC,
                    { Scanner.artFor(al) },
                    onHold = { held = al },
                    songs = { al.tracks },
                ) {
                    go(Screen.AlbumPage(al.key))
                }
            }
        }
    Shelf(things, layout, go = go)
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun Ui.AlbumGrid(
    albums: List<Album>,
    go: (Screen) -> Unit,
    itemLook: Modifier = Modifier,
    state: LazyGridState? = null,
    header: (@Composable () -> Unit)? = null,
) {
    // Hold an album: play, queue, add to a playlist, save to the phone, fix its files, go to its artist.
    var heldAlbum by remember { mutableStateOf<Album?>(null) }
    heldAlbum?.let { al -> AlbumBox(al, go) { heldAlbum = null } }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        // Its own handle, when it has one, is at the very top, as on every page.
        contentPadding =
            PaddingValues(start = 16.dp, end = 16.dp, top = if (header != null) 0.dp else 8.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
        state = state ?: rememberLazyGridState(),
    ) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        items(albums, key = { it.key }) { al ->
            Column(
                itemLook.combinedClickable(
                    onClick = { go(Screen.AlbumPage(al.key)) },
                    onLongClick = { heldAlbum = al },
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Cover(Scanner.artFor(al), Modifier.fillMaxWidth().aspectRatio(1f))
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).padding(top = 2.dp)) {
                        Words(al.title, 15, bold = true)
                        Words(
                            listOfNotNull(al.artist, al.year.takeIf { it > 0 }?.toString()).joinToString(" · "),
                            13,
                            K.Soft,
                        )
                    }
                    MoreButton("Everything you can do with it") { heldAlbum = al }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun Ui.Row2(
    top: String,
    below: String,
    glyph: Glyph?,
    highlight: Boolean = false,
    lead: String = "",
    onHold: (() -> Unit)? = null,
    picture: (() -> File?)? = null,
    round: Boolean = false,
    play: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(12.dp))
            .nowMark(highlight)
            .then(
                if (onHold != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onHold)
                else Modifier.clickable(onClick = onClick)
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (lead.isNotEmpty()) {
            Words(lead, 15, if (highlight) K.Accent else K.Soft, modifier = Modifier.width(30.dp))
            Spacer(Modifier.width(8.dp))
        } else if (picture != null) {
            // Its picture, the drawn sign when it has none.
            Cover(
                picture(),
                Modifier.size(44.dp),
                corner = 10.dp,
                glyphSize = 22.dp,
                glyph = glyph ?: Glyph.DISC,
                round = round,
            )
            Spacer(Modifier.width(12.dp))
        } else if (glyph != null) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(K.Panel),
                contentAlignment = Alignment.Center,
            ) {
                Sign(glyph, 22.dp, K.Soft)
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Words(top, 15, if (highlight) K.Accent else K.Ink, bold = highlight, name = true)
            if (below.isNotEmpty()) Words(below, 13, K.Soft)
        }
        play?.invoke()
        if (onHold != null) MoreButton("Everything you can do with it", onHold)
    }
}

@Composable
internal fun Ui.ArtistList(artists: List<Artist>, layout: Views.Layout, go: (Screen) -> Unit) {
    // Hold an artist, or its ⋮: play or queue everything of theirs, add it to a playlist, save it to the phone.
    var held by remember { mutableStateOf<Artist?>(null) }
    held?.let { a -> ArtistBox(a) { held = null } }
    val things =
        remember(artists) {
            artists.map { a ->
                // An artist's own photo when one is found, else their first album's cover.
                Item(
                    "a:" + a.name,
                    a.name,
                    count(a.albums.size, "album") + " · " + count(a.songCount, "song"),
                    Glyph.PERSON,
                    { Scanner.artistPicture(a.name) ?: a.albums.firstNotNullOfOrNull { Scanner.artFor(it) } },
                    round = true,
                    onHold = { held = a },
                    songs = { a.albums.flatMap { it.tracks } },
                ) {
                    go(Screen.ArtistPage(a.name))
                }
            }
        }
    Shelf(things, layout, go = go)
}

/**
 * Kinds of music, condensed into their main families: Rock, Pop, Irish folk and so on, the biggest first. Each opens
 * with its own genres as choices.
 */
@Composable
internal fun Ui.GenreList(albums: List<Album>, layout: Views.Layout, go: (Screen) -> Unit) {
    val data = Scanner.data
    val families = remember(albums, data.facts) { Library.families(albums, data) }
    if (families.isEmpty()) {
        Note(
            if (Scanner.running) "Genres show here once they have been looked up."
            else "No genres known yet. They are found while KueSounds looks through your music."
        )
        return
    }
    val things =
        remember(families) {
            families.map { (name, list) ->
                val songs = list.sumOf { al -> al.tracks.count { Library.shownGenre(it, data) == name } }
                val kinds =
                    list
                        .flatMap { al -> al.tracks.map { Library.genreOf(it, data) } }
                        .filter { it.isNotBlank() && Library.family(it) == name }
                        .distinctBy { it.lowercase() }
                        .size
                Item(
                    "g:" + name,
                    name,
                    count(list.size, "album") +
                        " · " +
                        count(songs, "song") +
                        if (kinds > 1) " · " + count(kinds, "genre") else "",
                    Glyph.DISC,
                    { list.firstNotNullOfOrNull { Scanner.artFor(it) } },
                    songs = { list.flatMap { al -> al.tracks.filter { Library.shownGenre(it, data) == name } } },
                ) {
                    go(Screen.GenrePage(name))
                }
            }
        }
    Shelf(things, layout, go = go)
}

/**
 * One family of music (or one genre): its albums and songs to play or mix. A family shows its genres as a row of
 * choices, All first, to narrow it down.
 */
@Composable
internal fun Ui.GenrePage(name: String, albums: List<Album>, back: () -> Unit, go: (Screen) -> Unit) {
    val data = Scanner.data
    val isFamily = name in Library.FAMILIES
    var pick by remember(name) { mutableStateOf("") }
    val inFamily =
        remember(albums, data.facts, name) {
            if (isFamily) albums.filter { al -> al.tracks.any { Library.shownGenre(it, data) == name } }
            else Library.genres(albums, data).firstOrNull { it.first.equals(name, ignoreCase = true) }?.second.orEmpty()
        }
    val kinds =
        remember(inFamily) {
            if (!isFamily) emptyList()
            else
                inFamily
                    .flatMap { al -> al.tracks.map { Library.genreOf(it, data) } }
                    .filter { it.isNotBlank() && Library.family(it) == name }
                    .groupBy { it.lowercase() }
                    .values
                    .sortedByDescending { it.size }
                    .map { it.first() }
        }
    // The albums swap over when another genre is picked: the old ones fade and lift, then the new ones fade in and
    // drop into place.
    val (shownPick, swapLook) = Motion.swapping(pick)
    val fits = { t: Track ->
        val g = Library.genreOf(t, data)
        when {
            !isFamily -> g.equals(name, ignoreCase = true)
            shownPick.isNotEmpty() -> g.equals(shownPick, ignoreCase = true)
            else -> Library.shownGenre(t, data) == name
        }
    }
    val list = remember(inFamily, shownPick) { inFamily.filter { al -> al.tracks.any(fits) } }
    val songs = remember(list, shownPick) { list.flatMap { al -> al.tracks.filter(fits) } }
    Column(Modifier.fillMaxSize()) {
        PageTop(
            pick.ifEmpty { name },
            Motion.rolling(count(list.size, "album") + " · " + count(songs.size, "song")),
            back,
        )
        AlbumGrid(list, go, itemLook = swapLook) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Its genres as names in a row, with a line under the one picked that travels to the next (motion
                // 2).
                if (kinds.size > 1) {
                    val names = remember(kinds) { listOf("All") + kinds }
                    Motion.UnderlineTabs(
                        names,
                        if (pick.isEmpty()) 0 else kinds.indexOfFirst { it.equals(pick, ignoreCase = true) } + 1,
                    ) { i ->
                        pick = if (i == 0) "" else kinds[i - 1]
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button("Play all", glyph = Glyph.PLAY, modifier = Modifier.weight(1f)) {
                        Playing.play(songs, 0)
                        go(Screen.NowPlaying)
                    }
                    Button("Shuffle", main = false, glyph = Glyph.SHUFFLE, modifier = Modifier.weight(1f)) {
                        Playing.play(songs, 0, shuffled = true)
                        go(Screen.NowPlaying)
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

/** Who wrote the songs, from the files. */
@Composable
internal fun Ui.ComposerList(layout: Views.Layout, go: (Screen) -> Unit) {
    val data = Scanner.data
    val writers = remember(data.tracks) { Library.composers(data.tracks) }
    if (writers.isEmpty()) {
        val left = data.tracks.count { !it.composerRead }
        Note(
            if (left > 0)
                "Who wrote each song is read from the files at step 4 in Settings: " +
                    count(left, "song") +
                    " still to read."
            else "None of your songs' files name who wrote them."
        )
        return
    }
    val things =
        remember(writers) {
            writers.map { (name, songs) ->
                Item(
                    "c:" + name,
                    name,
                    count(songs.map { it.album }.distinct().size, "album") + " · " + count(songs.size, "song"),
                    Glyph.PERSON,
                    { songs.firstNotNullOfOrNull { Scanner.coverOf(it) } },
                    songs = { songs },
                ) {
                    go(Screen.ComposerPage(name))
                }
            }
        }
    Shelf(things, layout, go = go)
}

@Composable
internal fun Ui.ComposerPage(name: String, back: () -> Unit, go: (Screen) -> Unit) {
    val songs =
        remember(Scanner.data.tracks, name) {
            Library.composers(Scanner.data.tracks).firstOrNull { it.first == name }?.second.orEmpty()
        }
    Column(Modifier.fillMaxSize()) {
        PageTop(name, count(songs.size, "song"), back)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button("Play all", glyph = Glyph.PLAY, modifier = Modifier.weight(1f)) {
                    Playing.play(songs, 0)
                    go(Screen.NowPlaying)
                }
                Button("Shuffle", main = false, glyph = Glyph.SHUFFLE, modifier = Modifier.weight(1f)) {
                    Playing.play(songs, 0, shuffled = true)
                    go(Screen.NowPlaying)
                }
            }
        }
        Box(Modifier.weight(1f)) { SongList(songs, go) }
    }
}

internal fun Ui.count(n: Int, word: String): String = String.format("%,d", n) + " " + word + if (n == 1) "" else "s"

@Composable
private fun Ui.SongList(
    songs: List<Track>,
    go: (Screen) -> Unit,
    layout: Views.Layout = Views.Layout.LIST,
    chosen: Set<String>? = null,
    sortedBy: Int = 0,
    onChoose: (String) -> Unit = {},
) {
    // A tap plays and opens the full player; a hold or the ⋮ gives the song's every action (see SongBox).
    var held by remember { mutableStateOf<Track?>(null) }
    val playing = Playing.currentId
    val things =
        remember(songs, playing, sortedBy) {
            songs.mapIndexed { i, t ->
                // A song that came out as a single shows its single's cover and says so; the rest show their album's.
                val single = t.id in Scanner.data.singleTitles
                // The line under each song shows what the list is sorted by.
                val second =
                    when (sortedBy) {
                        2 -> t.album
                        3 -> if (t.year > 0) t.year.toString() else "Year not known"
                        4 -> if (t.durationMs > 0) Library.clock(t.durationMs) else "Length not known"
                        else -> if (single) "single" else t.album
                    }
                Item(
                    t.id,
                    t.title,
                    listOf(t.artist, second).filter { it.isNotBlank() }.joinToString(" · "),
                    Glyph.NOTE,
                    {
                        (if (single) Scanner.singleArtFor(t) else null)
                            ?: Scanner.artForTrack(t)
                            ?: Scanner.singleArtFor(t)
                    },
                    highlight = t.id == playing,
                    onHold = { held = t },
                ) {
                    Playing.play(songs, i)
                    go(Screen.NowPlaying)
                }
            }
        }
    Shelf(things, layout, chosen, onChoose)
    held?.let { t -> SongBox(t, go) { held = null } }
}

@Composable
internal fun Ui.FolderList(folder: String?, data: LibraryData, go: (Screen) -> Unit) {
    val subs = remember(data, folder) { Library.foldersIn(folder, data.folders, data.tracks) }
    val songs = remember(data, folder) { Library.songsIn(folder, data.folders, data.tracks) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
        items(subs, key = { "f:" + it.id }) { f ->
            Row2(f.name, "", Glyph.FOLDER) { go(Screen.FolderPage(f.id, f.name)) }
        }
        itemsIndexed(songs, key = { _, t -> t.id }) { i, t ->
            Row2(t.title, t.artist, Glyph.NOTE, highlight = t.id == Playing.currentId) {
                Playing.play(songs, i)
                go(Screen.NowPlaying)
            }
        }
    }
}

@Composable
internal fun Ui.FolderPage(s: Screen.FolderPage, data: LibraryData, back: () -> Unit, go: (Screen) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageTop(s.name, "", back)
        Box(Modifier.weight(1f)) { FolderList(s.id, data, go) }
    }
}

/**
 * A scroll bar for a long list: a yellow handle on a track down the right. Drag the handle, or tap or drag anywhere on
 * the track, to go straight to that point in the list. The handle sits where the list is now.
 */
@Composable
fun Ui.ListScrollBar(
    state: LazyListState,
    count: Int,
    modifier: Modifier = Modifier,
) {
    if (count < 2) return
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.width(28.dp).fillMaxHeight()) {
        val trackPx = constraints.maxHeight.toFloat()
        val thumbPx = with(LocalDensity.current) { 48.dp.toPx() }
        val visible = state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
        val room = (count - visible).coerceAtLeast(1)
        val frac = (state.firstVisibleItemIndex.toFloat() / room).coerceIn(0f, 1f)
        val top = ((trackPx - thumbPx) * frac).coerceAtLeast(0f)
        fun jump(y: Float) {
            val f = if (trackPx > thumbPx) ((y - thumbPx / 2) / (trackPx - thumbPx)).coerceIn(0f, 1f) else 0f
            // The bottom of the track goes to the last song: the list then stops at its own end. Going to the song
            // [room] songs from the end stopped short of it, as rows aren't all one height.
            val to = if (f >= 0.98f) count - 1 else kotlin.math.round(f * room).toInt()
            scope.launch { state.scrollToItem(to.coerceIn(0, count - 1)) }
        }
        Box(
            Modifier.fillMaxSize()
                .pointerInput(count) {
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragging = true
                            jump(it.y)
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                    ) { change, _ ->
                        change.consume()
                        jump(change.position.y)
                    }
                }
                .pointerInput(count) { detectTapGestures { jump(it.y) } }
        )
        Box(
            Modifier.align(Alignment.TopCenter)
                .width(4.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(K.Raised)
        )
        Box(
            Modifier.align(Alignment.TopCenter)
                .offset { IntOffset(0, top.toInt()) }
                .width(if (dragging) 12.dp else 8.dp)
                .height(48.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(K.Accent)
        )
    }
}
