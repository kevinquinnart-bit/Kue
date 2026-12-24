// v2026.12.24
package art.kquinn.kuesounds

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Find a song by the words you remember. Your own music is searched through its words, kept on the phone once fetched;
 * "Get the words for all my songs" fetches the rest. For songs you don't have, the words go to Genius and Google, which
 * search every song's words.
 */
object LyricsFindUi {
    private val look
        get() = Ui.look

    /** Fetching words for the whole library: how far, and the job doing it. */
    var fetching by mutableStateOf(false)
        private set

    var fetched by mutableStateOf(0)
        private set

    var toFetch by mutableStateOf(0)
        private set

    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun fetchAll() {
        if (fetching) return
        fetching = true
        job = scope.launch {
            try {
                val songs = Scanner.view.songs.filter { Lyrics.keptFile(it.id)?.exists() != true }
                toFetch = songs.size
                fetched = 0
                for (t in songs) {
                    runCatching {
                        Lyrics.get(t.id, Library.withoutBrackets(t.artist), t.title, t.album, t.durationMs / 1000)
                    }
                    fetched++
                    // Gently: LRCLIB is free and run by one person.
                    delay(700)
                }
            } finally {
                fetching = false
            }
        }
    }

    fun stop() {
        job?.cancel()
        fetching = false
    }

    class Hit(val track: Track, val line: String)

    /** Songs whose kept words hold every word typed, those with the words together in one line first. */
    fun search(words: String, songs: List<Track>): List<Hit> {
        val norm = { x: String -> x.lowercase().replace(Regex("[^a-z0-9' ]"), " ").replace(Regex("\\s+"), " ").trim() }
        val q = norm(words)
        if (q.length < 3) return emptyList()
        val parts = q.split(' ').filter { it.length > 1 }
        val out = ArrayList<Pair<Int, Hit>>()
        for (t in songs) {
            val text = Lyrics.keptText(t.id)
            if (text.isEmpty()) continue
            val n = norm(text)
            if (!parts.all { n.contains(it) }) continue
            val lines = text.lines()
            val best =
                lines.firstOrNull { norm(it).contains(q) }
                    ?: lines.maxByOrNull { l -> parts.count { norm(l).contains(it) } }.orEmpty()
            val score = if (n.contains(q)) 0 else 1
            out += score to Hit(t, best.trim())
        }
        return out.sortedBy { it.first }.map { it.second }.take(50)
    }

    @Composable
    fun Page(back: () -> Unit, go: (Screen) -> Unit) {
        val ctx = LocalContext.current
        var words by rememberSaveable { mutableStateOf("") }
        var asked by rememberSaveable { mutableStateOf("") }
        var hits by remember { mutableStateOf<List<Hit>?>(null) }
        val songs = Scanner.view.songs
        val known = remember(songs, fetched) { songs.count { Lyrics.keptFile(it.id)?.exists() == true } }
        LaunchedEffect(asked) {
            hits = if (asked.isBlank()) null else withContext(Dispatchers.IO) { search(asked, songs) }
        }
        Column(Modifier.fillMaxSize()) {
            Front.SectionTop(
                MoreIcons.FIND_WORDS,
                "Find by the words",
                "Words known for " +
                    String.format("%,d", known) +
                    " of your " +
                    String.format("%,d", songs.size) +
                    " songs",
                back,
            )
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { Front.Field(words, "Words you remember from the song", { words = it }) { asked = words.trim() } }
                val h = hits
                if (h != null) {
                    item { KueSettings.GroupLabel("In your music", look) }
                    if (h.isEmpty())
                        item { Ui.Words("None of your songs with words known have those words.", 13, K.Soft) }
                    for ((i, hit) in h.withIndex()) item(key = hit.track.id) {
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClickLabel = hit.track.title) {
                                    Playing.play(h.map { it.track }, i)
                                    go(Screen.NowPlaying)
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            KueSettings.Icon(KueSettings.Icons.LYRICS, 22.dp, K.KueBlue, 2f)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Ui.Words(hit.track.title, 15, bold = true)
                                Ui.Words(hit.track.artist, 12, K.Soft)
                                if (hit.line.isNotEmpty()) Ui.Words("“" + hit.line + "”", 13, K.KueBlue)
                            }
                            Sign(Glyph.PLAY, 20.dp, K.Ink)
                        }
                    }
                    item { KueSettings.GroupLabel("Every song in the world", look) }
                    item {
                        Front.LinkRow(
                            KueSettings.Icons.WEB,
                            "Search Genius for these words",
                            "The biggest library of song words",
                        ) {
                            runCatching {
                                ctx.startActivity(
                                    Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse("https://genius.com/search?q=" + Uri.encode(asked)),
                                        )
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    }
                    item {
                        Front.LinkRow(
                            KueSettings.Icons.SEARCH,
                            "Search Google for these words",
                            "With \"lyrics\" added",
                        ) {
                            runCatching {
                                ctx.startActivity(
                                    Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(
                                                "https://www.google.com/search?q=" +
                                                    Uri.encode("\"" + asked + "\" lyrics")
                                            ),
                                        )
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                    }
                    item {
                        Front.LinkRow(SongIcons.WAVE, "Or hum or play it", "Name that song listens and names it") {
                            go(Screen.NameSong)
                        }
                    }
                }
                item { KueSettings.GroupLabel("Your music's words", look) }
                item {
                    if (fetching)
                        Front.LinkRow(
                            KueSettings.Icons.LYRICS,
                            "Getting the words: " +
                                String.format("%,d", fetched) +
                                " of " +
                                String.format("%,d", toFetch),
                            "Tap to stop. It carries on while KueSounds is open.",
                        ) {
                            stop()
                        }
                    else
                        Front.LinkRow(
                            KueSettings.Icons.LYRICS,
                            "Get the words for all my songs",
                            if (known >= songs.size) "All done"
                            else
                                String.format("%,d", songs.size - known) +
                                    " songs still to fetch, about " +
                                    ((songs.size - known) / 80 + 1) +
                                    " minutes",
                        ) {
                            fetchAll()
                        }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}
