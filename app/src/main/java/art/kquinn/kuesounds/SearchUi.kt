// v2026.12.30
package art.kquinn.kuesounds

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuesounds.KueSettings.field
import art.kquinn.kuesounds.Ui.Found

@Composable
internal fun Ui.SearchBox(query: String, focus: Boolean = false, onChange: (String) -> Unit) {
    val typing = remember { FocusRequester() }
    if (focus) LaunchedEffect(Unit) { runCatching { typing.requestFocus() } }
    Row(
        Modifier.field(Ui.look, KueSettings.FIELD_ROW),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Sign(Glyph.SEARCH, 20.dp, K.Soft)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Words("Search music, podcasts, books, sounds", 15, K.Soft)
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().focusRequester(typing),
            )
        }
        if (query.isNotEmpty()) {
            KueSettings.Clear(look) { onChange("") }
        }
        // Say it instead.
        Box(
            Modifier.size(36.dp).clickable(onClickLabel = "Say what to play") { askVoice = true },
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(KueSettings.Icons.MIC, 20.dp, K.Accent, 2f)
        }
    }
}

/** Playlists, genres, podcasts and episodes, books, sounds and radio whose names have every word searched for. */
internal fun Ui.searchElsewhere(query: String, genres: List<String>, go: (Screen) -> Unit): List<Found> {
    val out = ArrayList<Found>()
    Playlists.all()
        .filter { Library.matches(query, it.name) }
        .take(20)
        .forEach { pl ->
            out +=
                Found("Playlists", pl.name, count(pl.ids.size, "song"), Glyph.NOTE, "p:" + pl.id) {
                    go(Screen.PlaylistPage(pl.id))
                }
        }
    genres
        .filter { Library.matches(query, it) }
        .take(10)
        .forEach { g -> out += Found("Genres", g, "Genre", Glyph.DISC, "g:$g") { go(Screen.GenrePage(g)) } }
    Podcasts.shows
        .filter { Library.matches(query, it.title, it.author) }
        .take(20)
        .forEach { sh ->
            out +=
                Found("Podcasts", sh.title, sh.author, Glyph.PERSON, "w:" + sh.feed) {
                    go(Screen.ShowPage(sh.feed))
                }
        }
    val shows = Podcasts.shows.associateBy { it.feed }
    Podcasts.episodes.values
        .asSequence()
        .flatten()
        .filter { Library.matches(query, it.title) }
        .take(30)
        .toList()
        .forEach { e ->
            out +=
                Found("Podcast episodes", e.title, shows[e.feed]?.title.orEmpty(), Glyph.PLAY, "e:" + e.id) {
                    go(Screen.EpisodePage(e.id))
                }
        }
    // Said in an episode: plays from the moment it's said.
    Podcasts.searchHeard(query).forEach { (e, line) ->
        out +=
            Found(
                "Said in podcast episodes",
                e.title,
                Library.clock(line.startMs) + " · \u201C" + line.text.take(80) + "\u201D",
                Glyph.PLAY,
                "x:" + e.id,
            ) {
                Playing.playEpisode(e)
                Playing.seekTo(line.startMs)
                go(Screen.NowPlaying)
            }
    }
    Books.books
        .filter {
            Library.matches(query, it.title, it.author) ||
                Library.matches(query, it.narrator.orEmpty(), it.series.orEmpty())
        }
        .take(20)
        .forEach { b ->
            out += Found("Books", b.title, b.author, Glyph.FOLDER, "b:" + b.id) { go(Screen.BookPage(b.id)) }
        }
    Audible.books
        .filter { Library.matches(query, it.title, it.author) }
        .take(20)
        .forEach { b ->
            out +=
                Found("Books", b.title, b.author, Glyph.FOLDER, "audible:" + b.key) { go(Screen.AudiblePage) }
        }
    Relax.sounds
        .filter { Library.matches(query, it.name, it.note) }
        .forEach { so ->
            out +=
                Found(
                    "Sounds",
                    so.name,
                    so.note.ifBlank { "Sound to relax or sleep to" },
                    Glyph.NOTE,
                    "r:" + so.key,
                ) {
                    go(Screen.Relax("relax"))
                }
        }
    Relax.stations
        .filter { Library.matches(query, it.first, it.second) }
        .forEach { st ->
            out += Found("Radio", st.first, st.second, Glyph.PLAY, "t:" + st.first) { go(Screen.Relax("relax")) }
        }
    return out
}

@Composable
internal fun Ui.SearchResults(r: Library.Results, more: List<Found>, go: (Screen) -> Unit) {
    if (r.artists.isEmpty() && r.albums.isEmpty() && r.songs.isEmpty() && more.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp)) { Words("Nothing matches that.", 17, K.Soft) }
        return
    }
    // Holding works here too: the same menus as in the lists.
    var heldArtist by remember { mutableStateOf<Artist?>(null) }
    var heldAlbum by remember { mutableStateOf<Album?>(null) }
    var heldSong by remember { mutableStateOf<Track?>(null) }
    heldArtist?.let { a -> ArtistBox(a) { heldArtist = null } }
    heldAlbum?.let { al -> AlbumBox(al, go) { heldAlbum = null } }
    heldSong?.let { t -> SongBox(t, go) { heldSong = null } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
        if (r.artists.isNotEmpty()) item { Heading("Artists") }
        items(r.artists, key = { "a:" + it.name }) { a ->
            Row2(
                a.name,
                count(a.albums.size, "album"),
                Glyph.PERSON,
                onHold = { heldArtist = a },
                picture = { Scanner.artistPicture(a.name) ?: a.albums.firstNotNullOfOrNull { Scanner.artFor(it) } },
                round = true,
            ) {
                go(Screen.ArtistPage(a.name))
            }
        }
        if (r.albums.isNotEmpty()) item { Heading("Albums") }
        items(r.albums, key = { "l:" + it.key }) { al ->
            Row2(al.title, al.artist, Glyph.DISC, onHold = { heldAlbum = al }, picture = { Scanner.artFor(al) }) {
                go(Screen.AlbumPage(al.key))
            }
        }
        if (r.songs.isNotEmpty()) item { Heading("Songs") }
        itemsIndexed(r.songs, key = { _, t -> "s:" + t.id }) { i, t ->
            Row2(
                t.title,
                t.artist + " · " + t.album,
                Glyph.NOTE,
                highlight = t.id == Playing.currentId,
                onHold = { heldSong = t },
                picture = { Scanner.singleArtFor(t) ?: Scanner.artForTrack(t) },
            ) {
                Playing.play(r.songs, i)
                go(Screen.NowPlaying)
            }
        }
        for ((part, found) in more.groupBy { it.part }) {
            item(key = "h:$part") { Heading(part) }
            items(found, key = { it.key }) { f -> Row2(f.top, f.below, f.glyph) { f.open() } }
        }
    }
}

@Composable
internal fun Ui.Heading(text: String) {
    Words(text, 20, bold = true, modifier = Modifier.padding(start = 12.dp, top = 14.dp, bottom = 6.dp))
}
