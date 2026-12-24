// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import art.kquinn.kuesounds.KueMotion.glides
import art.kquinn.kuesounds.KueSettings.surface
import com.google.gson.Gson
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Random
import java.util.TimeZone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Smart playlists with rules: a list of songs that keeps itself up to date from rules such as "rated 4 or more", "not
 * played for 30 days" or "tagged Running". Kept in step across devices.
 */
object SmartLists {
    /**
     * One rule: [kind] and its value. Kinds: rating, favourite, playedAtLeast, notPlayedDays, playedDays, addedDays,
     * genre, artist, yearFrom, yearTo, tag, longerMin, shorterMin.
     */
    data class Rule(val kind: String = "", val value: String = "")

    /**
     * A smart playlist: of songs, podcast episodes or books, its rules (all must fit, or any when [any]), how it's
     * ordered and how many at most.
     */
    data class List(
        val id: String = "",
        val name: String = "",
        val rules: kotlin.collections.List<Rule> = emptyList(),
        val any: Boolean = false,
        val order: String = "random",
        val most: Int = 100,
        val kind: String = "songs",
    )

    val TYPES = listOf("songs" to "Songs", "episodes" to "Podcast episodes", "books" to "Books")

    /** Rules that need no value: they are either true of a thing or not. */
    val NO_VALUE =
        setOf("favourite", "notPlayed", "onPhone", "started", "notFinished", "audiobook", "ebook", "neverPlayed")

    /** Rules about a top few, which start at 5. */
    val TOP = setOf("topShows", "topArtists")

    /** Ready-made ones, a tap each. Each is an ordinary smart playlist once made, so its rules can be changed. */
    val READY: kotlin.collections.List<List> =
        listOf(
            List(
                name = "Top shows",
                rules = listOf(Rule("topShows", "5"), Rule("notPlayed")),
                order = "newest",
                kind = "episodes",
            ),
            List(
                name = "New this week",
                rules = listOf(Rule("newDays", "7"), Rule("notPlayed")),
                order = "newest",
                kind = "episodes",
            ),
            List(name = "Carry on listening", rules = listOf(Rule("started")), order = "newest", kind = "episodes"),
            List(
                name = "Under 30 minutes",
                rules = listOf(Rule("shorterMin", "30"), Rule("notPlayed")),
                order = "newest",
                kind = "episodes",
            ),
            List(
                name = "Long listens",
                rules = listOf(Rule("longerMin", "60"), Rule("notPlayed")),
                order = "newest",
                kind = "episodes",
            ),
            List(name = "On the phone", rules = listOf(Rule("onPhone")), order = "newest", kind = "episodes"),
            List(name = "Most played", order = "mostPlayed"),
            List(name = "Top artists", rules = listOf(Rule("topArtists", "10")), order = "random"),
            List(name = "Never played", rules = listOf(Rule("neverPlayed")), order = "random"),
            List(
                name = "Not heard lately",
                rules = listOf(Rule("playedAtLeast", "3"), Rule("notPlayedDays", "30")),
                order = "random",
            ),
            List(name = "Added this month", rules = listOf(Rule("addedDays", "30")), order = "newest"),
            List(name = "4 and 5 stars", rules = listOf(Rule("rating", "4")), order = "random"),
            List(name = "Favourites, shuffled", rules = listOf(Rule("favourite")), order = "random"),
            List(name = "Books to finish", rules = listOf(Rule("started")), order = "lastPlayed", kind = "books"),
            List(
                name = "Audiobooks to hear",
                rules = listOf(Rule("audiobook"), Rule("notFinished")),
                order = "newest",
                kind = "books",
            ),
            List(
                name = "Books to read",
                rules = listOf(Rule("ebook"), Rule("notFinished")),
                order = "newest",
                kind = "books",
            ),
            List(name = "Added this month", rules = listOf(Rule("addedDays", "30")), order = "newest", kind = "books"),
        )

    val EPISODE_KINDS =
        listOf(
            "topShows" to "From your most listened to shows (how many)",
            "show" to "Show's name has the words",
            "words" to "Episode's name has the words",
            "notPlayed" to "Not played",
            "started" to "Started, not finished",
            "onPhone" to "Saved on the phone",
            "newDays" to "Out in the last (days)",
            "longerMin" to "Longer than (minutes)",
            "shorterMin" to "Shorter than (minutes)",
            "tag" to "Tagged",
        )

    val BOOK_KINDS =
        listOf(
            "author" to "Author has the words",
            "narrator" to "Read by",
            "series" to "Series has the words",
            "started" to "Started, not finished",
            "notFinished" to "Not finished",
            "audiobook" to "Audiobooks only",
            "ebook" to "Ebooks only",
            "addedDays" to "Added in the last (days)",
            "tag" to "Tagged",
        )

    fun kindsFor(type: String) =
        when (type) {
            "episodes" -> EPISODE_KINDS
            "books" -> BOOK_KINDS
            else -> KINDS
        }

    fun ordersFor(type: String) =
        when (type) {
            "episodes" ->
                listOf(
                    "newest" to "Newest first",
                    "oldest" to "Oldest first",
                    "topShows" to "Top shows first",
                    "random" to "Shuffled",
                    "name" to "By name",
                )
            "books" ->
                listOf(
                    "lastPlayed" to "Played last",
                    "newest" to "Added last",
                    "name" to "By name",
                    "random" to "Shuffled",
                )
            else -> ORDERS
        }

    private const val PREFIX = "smart:"
    private val gson = Gson()

    /** Every kind of rule, with how it reads and what its value is. */
    val KINDS =
        listOf(
            "rating" to "Rated at least (1-5 stars)",
            "favourite" to "In favourites",
            "topArtists" to "By your most played artists (how many)",
            "playedAtLeast" to "Played at least (times)",
            "neverPlayed" to "Never played",
            "notPlayedDays" to "Not played for (days)",
            "playedDays" to "Played in the last (days)",
            "addedDays" to "Added in the last (days)",
            "genre" to "Kind of music has the words",
            "artist" to "Artist has the words",
            "yearFrom" to "From the year",
            "yearTo" to "Up to the year",
            "tag" to "Tagged",
            "longerMin" to "Longer than (minutes)",
            "shorterMin" to "Shorter than (minutes)",
        )

    val ORDERS =
        listOf(
            "random" to "Shuffled",
            "mostPlayed" to "Most played",
            "lastPlayed" to "Played last",
            "newest" to "Added last",
            "name" to "By name",
        )

    fun all(): kotlin.collections.List<List> =
        Sync.entries
            .filter { it.key.startsWith(PREFIX) && it.value.value.isNotEmpty() }
            .mapNotNull { runCatching { gson.fromJson(it.value.value, List::class.java) }.getOrNull() }
            .map {
                @Suppress("USELESS_ELVIS")
                it.copy(
                    rules = it.rules ?: emptyList(),
                    name = it.name ?: "",
                    order = it.order ?: "random",
                    kind = it.kind ?: "songs",
                )
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }

    /** Those of one [kind]: songs show in Music, episodes in Podcasts and books in Books. */
    fun of(kind: String): kotlin.collections.List<List> = all().filter { it.kind == kind }

    fun get(id: String): List? = all().firstOrNull { it.id == id }

    fun save(l: List) = Sync.put(PREFIX + l.id, gson.toJson(l))

    fun forget(id: String) = Sync.put(PREFIX + id, "")

    fun newId(): String = java.lang.Long.toString(System.currentTimeMillis(), 36)

    private fun addedAt(t: Track): Long =
        runCatching {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .parse(t.modified.take(19))
                ?.time
        }
            .getOrNull() ?: 0L

    /** How many for a rule about a top few: 5 when left blank. */
    private fun top(r: Rule): Int = r.value.trim().toIntOrNull()?.coerceAtLeast(1) ?: 5

    /** Artists by how many times their songs have been played, the most first; none never played. */
    private fun topArtists(): kotlin.collections.List<String> =
        Scanner.data.tracks
            .groupBy { Library.mainArtist(it.artist) }
            .mapValues { (_, ts) -> ts.sumOf { Smart.playsOf(it.id).first } }
            .filter { it.value > 0 && it.key.isNotBlank() }
            .entries
            .sortedByDescending { it.value }
            .map { it.key }

    private fun fits(
        t: Track,
        r: Rule,
        favourites: Set<String>,
        now: Long,
        artists: kotlin.collections.List<String>,
    ): Boolean {
        val n = r.value.trim().toLongOrNull() ?: 0L
        val (plays, last) = Smart.playsOf(t.id)
        return when (r.kind) {
            "rating" -> Sync.rating(t.id) >= n.coerceAtLeast(1)
            "favourite" -> t.id in favourites
            "playedAtLeast" -> plays >= n
            "neverPlayed" -> plays == 0
            "topArtists" -> artists.indexOf(Library.mainArtist(t.artist)) in 0 until top(r)
            "notPlayedDays" -> last == 0L || now - last > n * 86_400_000L
            "playedDays" -> last > 0 && now - last <= n * 86_400_000L
            "addedDays" -> now - addedAt(t) <= n * 86_400_000L
            "genre" -> r.value.isNotBlank() && t.genre.contains(r.value.trim(), ignoreCase = true)
            "artist" ->
                r.value.isNotBlank() &&
                    (t.artist.contains(r.value.trim(), ignoreCase = true) ||
                        t.albumArtist.contains(r.value.trim(), ignoreCase = true))
            "yearFrom" -> t.year > 0 && t.year >= n
            "yearTo" -> t.year > 0 && t.year <= n
            "tag" -> r.value.isNotBlank() && Tags.of(t.id).any { it.equals(r.value.trim(), ignoreCase = true) }
            "longerMin" -> t.durationMs > n * 60_000L
            "shorterMin" -> t.durationMs in 1 until n * 60_000L
            else -> true
        }
    }

    /** The songs [l] holds now, in its order. */
    fun songs(l: List): kotlin.collections.List<Track> {
        val favourites = Sync.favouriteIds()
        val now = System.currentTimeMillis()
        val artists = if (l.rules.any { it.kind == "topArtists" }) topArtists() else emptyList()
        val picked =
            Scanner.data.tracks.filter { t ->
                if (l.rules.isEmpty()) true
                else if (l.any) l.rules.any { fits(t, it, favourites, now, artists) }
                else l.rules.all { fits(t, it, favourites, now, artists) }
            }
        val ordered =
            when (l.order) {
                "mostPlayed" -> picked.sortedByDescending { Smart.playsOf(it.id).first }
                "lastPlayed" -> picked.sortedByDescending { Smart.playsOf(it.id).second }
                "newest" -> picked.sortedByDescending { addedAt(it) }
                "name" -> picked.sortedBy { Library.sortName(it.title) }
                else -> picked.shuffled(Random(l.id.hashCode().toLong() + now / 3_600_000L))
            }
        return ordered.take(l.most.coerceIn(1, 5000))
    }

    private fun has(text: String?, r: Rule) =
        r.value.isNotBlank() && text.orEmpty().contains(r.value.trim(), ignoreCase = true)

    private fun fitsEpisode(e: Podcasts.Episode, r: Rule, now: Long, shows: kotlin.collections.List<String>): Boolean {
        val n = r.value.trim().toLongOrNull() ?: 0L
        return when (r.kind) {
            "topShows" -> shows.indexOf(e.feed) in 0 until top(r)
            "show" -> has(Podcasts.showOf(e)?.title, r)
            "words" -> has(e.title, r)
            "notPlayed" -> !Podcasts.isPlayed(e.id)
            "started" -> !Podcasts.isPlayed(e.id) && Podcasts.position(e.id) > 0
            "onPhone" -> e.id in Podcasts.saved
            // Feeds give the time out in milliseconds.
            "newDays" -> now - e.published <= n * 86_400_000L
            "longerMin" -> e.durationSec > n * 60
            "shorterMin" -> e.durationSec in 1 until n * 60
            "tag" -> r.value.isNotBlank() && Tags.of("pod:" + e.id).any { it.equals(r.value.trim(), ignoreCase = true) }
            else -> true
        }
    }

    /** The episodes [l] holds now, from the shows followed, in its order. */
    fun episodes(l: List): kotlin.collections.List<Podcasts.Episode> {
        val now = System.currentTimeMillis()
        val shows =
            if (l.order == "topShows" || l.rules.any { it.kind == "topShows" }) Podcasts.topShows() else emptyList()
        val picked =
            Podcasts.episodes.values
                .flatten()
                .distinctBy { it.id }
                .filter { e ->
                    if (l.rules.isEmpty()) true
                    else if (l.any) l.rules.any { fitsEpisode(e, it, now, shows) }
                    else l.rules.all { fitsEpisode(e, it, now, shows) }
                }
        val ordered =
            when (l.order) {
                "oldest" -> picked.sortedBy { it.published }
                "topShows" ->
                    picked.sortedWith(
                        compareBy<Podcasts.Episode> { e ->
                                shows.indexOf(e.feed).let { if (it < 0) Int.MAX_VALUE else it }
                            }
                            .thenByDescending { it.published }
                    )
                "random" -> picked.shuffled(Random(l.id.hashCode().toLong() + now / 3_600_000L))
                "name" -> picked.sortedBy { it.title.lowercase(Locale.ROOT) }
                else -> picked.sortedByDescending { it.published }
            }
        return ordered.take(l.most.coerceIn(1, 5000))
    }

    private fun fitsBook(b: Books.Book, r: Rule, now: Long): Boolean {
        val n = r.value.trim().toLongOrNull() ?: 0L
        val p = Books.place(b.id)
        return when (r.kind) {
            "author" -> has(b.author, r)
            "narrator" -> has(b.narrator, r)
            "series" -> has(b.series, r)
            "started" -> p.at > 0 && !p.done
            "notFinished" -> !p.done
            "audiobook" -> b.audio
            "ebook" -> !b.audio
            "addedDays" -> b.added > 0 && now - b.added <= n * 86_400_000L
            "tag" ->
                r.value.isNotBlank() && Tags.of("book:" + b.id).any { it.equals(r.value.trim(), ignoreCase = true) }
            else -> true
        }
    }

    /** The books [l] holds now, in its order. */
    fun books(l: List): kotlin.collections.List<Books.Book> {
        val now = System.currentTimeMillis()
        val picked =
            Books.books.filter { b ->
                if (l.rules.isEmpty()) true
                else if (l.any) l.rules.any { fitsBook(b, it, now) } else l.rules.all { fitsBook(b, it, now) }
            }
        val ordered =
            when (l.order) {
                "lastPlayed" -> picked.sortedByDescending { Books.place(it.id).at }
                "newest" -> picked.sortedByDescending { it.added }
                "random" -> picked.shuffled(Random(l.id.hashCode().toLong() + now / 3_600_000L))
                else -> picked.sortedBy { Library.sortName(it.title) }
            }
        return ordered.take(l.most.coerceIn(1, 5000))
    }

    /**
     * Pictures for [l] in a list, the best first: the covers of the first things in it. For episodes the shows' own
     * pictures come before an episode's, as they are the ones Podcasts already shows.
     */
    fun pictures(l: List): kotlin.collections.List<Any> =
        when (l.kind) {
                "episodes" ->
                    episodes(l).take(50).let { eps ->
                        (eps.map { Podcasts.showOf(it)?.art.orEmpty() } + eps.map { it.art }).filter { it.isNotBlank() }
                    }
                "books" -> books(l).take(50).mapNotNull { Books.coverOf(it) }
                else -> songs(l).asSequence().take(50).mapNotNull { Scanner.coverOf(it) }.take(1).toList()
            }
            .distinct()
            .take(6)

    /** How many things [l] holds now, whatever its kind. */
    fun count(l: List): Int =
        when (l.kind) {
            "episodes" -> episodes(l).size
            "books" -> books(l).size
            else -> songs(l).size
        }

    fun unit(l: List, n: Int): String =
        n.toString() +
            " " +
            when (l.kind) {
                "episodes" -> if (n == 1) "episode" else "episodes"
                "books" -> if (n == 1) "book" else "books"
                else -> if (n == 1) "song" else "songs"
            }

    /**
     * What it is set to, in a line for under its name: its rules, its order and how many. With no rules, what it takes
     * from is said, so one set to the 100 most played still shows that something is set.
     */
    fun words(l: List): String {
        val rules =
            if (l.rules.isEmpty())
                "Any " + (if (l.kind == "songs") "song" else if (l.kind == "books") "book" else "episode")
            else
                l.rules.joinToString(if (l.any) " or " else " · ") { r ->
                    val k = kindsFor(l.kind).firstOrNull { it.first == r.kind }?.second?.substringBefore(" (") ?: r.kind
                    if (r.kind in TOP) "Your top " + top(r) + (if (r.kind == "topShows") " shows" else " artists")
                    else if (r.kind in NO_VALUE) k else "$k " + r.value
                }
        val order =
            when (l.order) {
                "mostPlayed" -> "most played first"
                "lastPlayed" -> "last played first"
                "newest" -> if (l.kind == "episodes") "newest first" else "last added first"
                "oldest" -> "oldest first"
                "topShows" -> "top shows first"
                "name" -> "A to Z"
                else -> "shuffled"
            }
        return rules + " · " + order + " · up to " + l.most
    }
}

/**
 * Tags and collections: words of your own on songs, books and episodes ("Running", "Christmas", "Kids"), each tag a
 * collection of its own. Kept in step across devices. A book's id is "book:" and its own; an episode's "pod:" and its
 * own.
 */
object Tags {
    private const val PREFIX = "tag:"

    fun of(itemId: String): kotlin.collections.List<String> =
        Sync.get(PREFIX + itemId)?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    fun set(itemId: String, tags: kotlin.collections.List<String>) =
        Sync.put(PREFIX + itemId, tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n"))

    /** Every tag with what has it. */
    fun all(): Map<String, kotlin.collections.List<String>> {
        val out = HashMap<String, MutableList<String>>()
        for ((k, e) in Sync.entries) {
            if (!k.startsWith(PREFIX) || e.value.isEmpty()) continue
            val id = k.removePrefix(PREFIX)
            for (t in e.value.split('\n').map { it.trim() }.filter { it.isNotEmpty() }) out.getOrPut(t) {
                ArrayList()
            } += id
        }
        return out.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }
}

/**
 * Podcast clips: a stretch of an episode kept by its start and end, to hear again or share. Kept in step across
 * devices. A clip is a place in the episode, not a sound file of its own.
 */
object Clips {
    data class Clip(
        val id: String = "",
        val episode: String = "",
        val startMs: Long = 0,
        val endMs: Long = 0,
        val title: String = "",
        val show: String = "",
        val made: Long = 0,
    )

    private const val PREFIX = "clip:"
    private val gson = Gson()

    fun all(): kotlin.collections.List<Clip> =
        Sync.entries
            .filter { it.key.startsWith(PREFIX) && it.value.value.isNotEmpty() }
            .mapNotNull { runCatching { gson.fromJson(it.value.value, Clip::class.java) }.getOrNull() }
            .sortedByDescending { it.made }

    fun save(c: Clip) = Sync.put(PREFIX + c.id, gson.toJson(c))

    fun forget(id: String) = Sync.put(PREFIX + id, "")

    fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format(Locale.UK, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
        else String.format(Locale.UK, "%d:%02d", s / 60, s % 60)
    }

    /** The words sent when a clip is shared: what it is, where in the episode, and the episode's address. */
    fun shareText(c: Clip): String {
        val e = Podcasts.find(c.episode)
        val link = e?.let { Podcasts.showOf(it)?.link }?.takeIf { it.isNotBlank() } ?: e?.url.orEmpty()
        return "\u201C" +
            c.title +
            "\u201D" +
            (if (c.show.isNotBlank()) ", " + c.show else "") +
            "\nListen from " +
            clock(c.startMs) +
            " to " +
            clock(c.endMs) +
            (if (link.isNotBlank()) "\n" + link else "")
    }

    /**
     * The clip as a sound file of its own: cut from the episode, from the copy on the phone when there is one, else
     * from the show's own address, and made into an AAC (.m4a) file that plays anywhere. Waits until done; throws when
     * it can't be made.
     */
    suspend fun soundFile(context: Context, c: Clip, e: Podcasts.Episode): File {
        val dir = File(context.cacheDir, "clips").apply { mkdirs() }
        val safe = c.title.filter { it.isLetterOrDigit() || it == ' ' || it == '-' }.trim().take(60).ifEmpty { "Clip" }
        val out = File(dir, safe + " " + clock(c.startMs).replace(':', '.') + ".m4a")
        if (out.exists() && out.length() > 0) return out
        val source = Podcasts.fileFor(e)?.let { Uri.fromFile(it) } ?: Uri.parse(e.url)
        val thread = HandlerThread("clip").apply { start() }
        try {
            val done = CompletableDeferred<Unit>()
            Handler(thread.looper).post {
                val transformer =
                    Transformer.Builder(context.applicationContext)
                        .setLooper(thread.looper)
                        .setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .addListener(
                            object : Transformer.Listener {
                                override fun onCompleted(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                ) {
                                    done.complete(Unit)
                                }

                                override fun onError(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                    exportException: ExportException,
                                ) {
                                    done.completeExceptionally(exportException)
                                }
                            }
                        )
                        .build()
                val item =
                    MediaItem.Builder()
                        .setUri(source)
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(c.startMs)
                                .setEndPositionMs(c.endMs)
                                .build()
                        )
                        .build()
                runCatching {
                    transformer.start(
                        EditedMediaItem.Builder(item).setRemoveVideo(true).build(),
                        out.path,
                    )
                }
                    .onFailure { done.completeExceptionally(it) }
            }
            done.await()
            if (!out.exists() || out.length() == 0L) throw IOException("the clip came out empty")
            return out
        } catch (t: Throwable) {
            out.delete()
            throw t
        } finally {
            thread.quitSafely()
        }
    }

    /** Sends the clip's sound file to the app chosen. */
    fun shareFile(context: Context, c: Clip, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("audio/mp4")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_TEXT, shareText(c))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share this clip").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun share(context: Context, c: Clip) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText(c))
        context.startActivity(Intent.createChooser(send, "Share this clip").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

object ExtrasUi {
    private val look
        get() = Ui.look

    // Smart playlists

    /**
     * Your playlists on Podcasts and on Books: the ones of that [kind], each with its picture, and the ⋯ beside the
     * heading to make one, as on Music's Playlists page.
     */
    @Composable
    fun KindPlaylists(kind: String, go: (Screen) -> Unit) {
        val lists = remember(Sync.entries) { SmartLists.of(kind) }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KueSettings.GroupLabel("Your playlists", look, Modifier.weight(1f))
                Ui.MoreButton("Make a playlist") { go(Screen.SmartEdit("new:$kind")) }
            }
            if (lists.isEmpty())
                Ui.Words(
                    if (kind == "books") "Tap the three dots to make one, such as Books to finish."
                    else "Tap the three dots to make one, such as Top shows.",
                    13,
                    K.Soft,
                )
            for (l in lists) {
                val pics by
                    produceState<kotlin.collections.List<Any>>(
                        emptyList(),
                        l,
                        Podcasts.episodes,
                        Books.books,
                    ) {
                        value =
                            withContext(Dispatchers.Default) {
                                runCatching { SmartLists.pictures(l) }.getOrNull().orEmpty()
                            }
                    }
                ListUi.ListRow(l.name.ifBlank { "Smart playlist" }, SmartLists.words(l), pics) {
                    go(Screen.SmartList(l.id))
                }
            }
        }
    }

    /** One smart playlist: its songs as they are now, to play or shuffle. */
    @Composable
    fun SmartPage(id: String, back: () -> Unit, go: (Screen) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Sync.entries
        val l = SmartLists.get(id)
        val songs =
            remember(l, Scanner.data) { if (l == null || l.kind != "songs") emptyList() else SmartLists.songs(l) }
        val eps =
            remember(l, Podcasts.episodes, Podcasts.saved) {
                if (l == null || l.kind != "episodes") emptyList() else SmartLists.episodes(l)
            }
        val bks = remember(l, Books.books) { if (l == null || l.kind != "books") emptyList() else SmartLists.books(l) }
        val n = songs.size + eps.size + bks.size
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop(l?.name ?: "Smart playlist", if (l == null) "" else SmartLists.unit(l, n), back) {
                Ui.IconCircle("Change the rules", 44.dp, icon = KueSettings.Icons.EDIT) { go(Screen.SmartEdit(id)) }
            }
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (l == null) {
                    item { Ui.Words("This smart playlist isn't here any more.", 15, K.Soft) }
                    return@LazyColumn
                }
                item { Ui.Words(SmartLists.words(l), 13, K.Soft, centre = true, modifier = Modifier.fillMaxWidth()) }
                // Podcast episodes: play them in order, or one.
                if (l.kind == "episodes") {
                    if (eps.isNotEmpty())
                        item {
                            // Says what it does.
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Ui.Button("Play all", glyph = Glyph.PLAY, modifier = Modifier.fillMaxWidth()) {
                                    Playing.playEpisodes(eps, 0)
                                    go(Screen.NowPlaying)
                                }
                                Ui.Words("One after another, without stopping", 12, K.Soft, centre = true)
                            }
                        }
                    else item { Ui.Words("No episodes fit these rules yet.", 15, K.Soft) }
                    // The same rows as everywhere else in Podcasts: picture, show, date, length, a play sign, and a
                    // hold for the rest. These had only words.
                    items(eps.size, key = { "ep:" + eps[it].id }) { i ->
                        PodUi.EpisodeRow(eps[i], showName = true, list = eps, go = go)
                    }
                    item { Spacer(Modifier.height(90.dp)) }
                    return@LazyColumn
                }
                // Books: each opens its page.
                if (l.kind == "books") {
                    if (bks.isEmpty()) item { Ui.Words("No books fit these rules yet.", 15, K.Soft) }
                    items(bks.size) { i ->
                        val b = bks[i]
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { go(Screen.BookPage(b.id)) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BookUi.BookCover(b, 52.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Ui.Words(b.title, 15, bold = true, name = true)
                                Ui.Words(b.author, 12, K.Soft)
                            }
                            val p = Books.place(b.id)
                            if (p.done) Ui.Words("Finished", 12, K.Soft)
                            else if (p.at > 0) Ui.Words("Started", 12, K.Accent)
                        }
                    }
                    item { Spacer(Modifier.height(90.dp)) }
                    return@LazyColumn
                }
                if (songs.isNotEmpty())
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Ui.Button("Play all", glyph = Glyph.PLAY, modifier = Modifier.weight(1f)) {
                                Playing.play(songs, 0)
                                go(Screen.NowPlaying)
                            }
                            Ui.Button("Shuffle", main = false, modifier = Modifier.weight(1f)) {
                                Playing.play(songs, 0, shuffled = true)
                                go(Screen.NowPlaying)
                            }
                        }
                    }
                else item { Ui.Words("No songs fit these rules yet.", 15, K.Soft) }
                items(songs.size) { i ->
                    val t = songs[i]
                    Row(
                        Modifier.fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                Playing.play(songs, i)
                                go(Screen.NowPlaying)
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Ui.Cover(
                            Scanner.coverOf(t),
                            Modifier.size(52.dp),
                            corner = 10.dp,
                            glyphSize = 22.dp,
                            glyph = Glyph.NOTE,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Ui.Words(t.title, 15, bold = true, name = true)
                            Ui.Words(t.artist, 12, K.Soft)
                        }
                        val stars = Sync.rating(t.id)
                        if (stars > 0) Ui.Words("$stars of 5", 12, K.Accent)
                    }
                }
                item { Spacer(Modifier.height(90.dp)) }
            }
        }
    }

    /** Making or changing a smart playlist: its name, its rules, all or any, the order and how many. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun SmartEditPage(id: String, back: () -> Unit, go: (Screen) -> Unit) {
        // A blank id, or "new:" and a kind ("new:episodes", from Podcasts), makes a new one.
        val old = remember(id) { if (id.isBlank() || id.startsWith("new:")) null else SmartLists.get(id) }
        val type by
            remember(id) {
                mutableStateOf(
                    old?.kind
                        ?: id.removePrefix("new:").takeIf { t -> SmartLists.TYPES.any { it.first == t } }
                        ?: "songs"
                )
            }
        var name by remember(id) { mutableStateOf(old?.name.orEmpty()) }
        val rules = remember(id) { mutableStateListOf<SmartLists.Rule>().apply { old?.rules?.let { addAll(it) } } }
        var any by remember(id) { mutableStateOf(old?.any ?: false) }
        var order by remember(id) { mutableStateOf(old?.order ?: SmartLists.ordersFor(type).first().first) }
        var most by remember(id) { mutableStateOf(old?.most ?: 100) }
        var adding by remember { mutableStateOf(false) }
        val draft = SmartLists.List(old?.id ?: "", name, rules.toList(), any, order, most, type)
        val count =
            remember(rules.toList(), any, order, most, type, Scanner.data, Podcasts.episodes, Books.books) {
                SmartLists.count(draft.copy(id = draft.id.ifEmpty { "draft" }))
            }
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop(
                if (old != null) "Change smart playlist"
                else if (type == "episodes") "New podcast playlist"
                else if (type == "books") "New book playlist" else "New smart playlist",
                SmartLists.unit(draft, count) + " fit now",
                back,
            )
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // What it holds is where it was made: songs in Music, episodes in Podcasts, books in Books.
                if (old == null)
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            KueSettings.GroupLabel("Ready-made", look)
                            Ui.Words("Tap one and it's made. Its rules can be changed after.", 13, K.Soft)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (r in SmartLists.READY.filter { it.kind == type }) KueSettings.SubChip(
                                    r.name,
                                    false,
                                    look,
                                ) {
                                    // One already made from it is opened, not made twice.
                                    val l =
                                        SmartLists.all().firstOrNull { it.copy(id = "") == r }
                                            ?: r.copy(id = SmartLists.newId()).also { SmartLists.save(it) }
                                    back()
                                    go(Screen.SmartList(l.id))
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            KueSettings.GroupLabel("Or your own", look)
                        }
                    }
                item {
                    Ui.Words("Its name", 13, K.Soft)
                    Ui.EditField(name) { name = it }
                }
                item { KueSettings.GroupLabel("Rules", look) }
                for ((i, r) in rules.withIndex()) item(key = "rule$i") {
                    Row(
                        Modifier.fillMaxWidth()
                            .surface(Ui.look, RoundedCornerShape(12.dp))
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Ui.Words(
                                SmartLists.kindsFor(type).firstOrNull { it.first == r.kind }?.second ?: r.kind,
                                15,
                                bold = true,
                            )
                            if (r.kind !in SmartLists.NO_VALUE)
                                Ui.EditField(r.value) { v -> rules[i] = r.copy(value = v) }
                        }
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Take this rule out") {
                                rules.removeAt(i)
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            KueSettings.Icon(KueSettings.Icons.BIN, 18.dp, K.Soft, 2f)
                        }
                    }
                }
                item {
                    if (!adding) Ui.Button("Add a rule", main = false, icon = KueSettings.Icons.PLUS) { adding = true }
                    else
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for ((k, words) in SmartLists.kindsFor(type)) Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        rules += SmartLists.Rule(k, if (k in SmartLists.TOP) "5" else "")
                                        adding = false
                                    }
                                    .padding(12.dp)
                            ) {
                                Ui.Words(words, 15)
                            }
                        }
                }
                if (rules.size > 1)
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KueSettings.SubChip("Every rule fits", !any, look) { any = false }
                            KueSettings.SubChip("Any rule fits", any, look) { any = true }
                        }
                    }
                item { KueSettings.GroupLabel("Order", look) }
                item {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((k, w) in SmartLists.ordersFor(type)) {
                            KueSettings.SubChip(w, order == k, look) { order = k }
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Ui.Words("At most " + SmartLists.unit(draft, most), 15, modifier = Modifier.weight(1f))
                        Ui.IconCircle("Fewer", 40.dp, icon = KueSettings.Icons.MINUS) {
                            most = (most - 25).coerceAtLeast(25)
                        }
                        Spacer(Modifier.width(8.dp))
                        Ui.IconCircle("More", 40.dp, icon = KueSettings.Icons.PLUS) {
                            most = (most + 25).coerceAtMost(2000)
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Ui.Button("Save", modifier = Modifier.weight(1f)) {
                            val l =
                                draft.copy(
                                    id = old?.id ?: SmartLists.newId(),
                                    name = name.trim().ifEmpty { "Smart playlist" },
                                )
                            SmartLists.save(l)
                            back()
                            if (old == null) go(Screen.SmartList(l.id))
                        }
                        if (old != null)
                            Ui.Button("Delete", main = false, modifier = Modifier.weight(1f)) {
                                SmartLists.forget(old.id)
                                back()
                                back()
                            }
                    }
                }
                item { Spacer(Modifier.height(90.dp)) }
            }
        }
    }

    /** A bookmark: the sign for tags (a label with a hole is Genres'). */
    const val TAG = "M7 4h10v16l-5-4-5 4z"

    // Tags

    /** Choosing the tags of one song, book or episode: its tags lit, every other tag to tap, and a new one to type. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun TagBox(itemId: String, title: String, onClose: () -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Sync.entries
        val mine = Tags.of(itemId)
        val every = (Tags.all().keys + mine).distinct().sortedBy { it.lowercase(Locale.ROOT) }
        var fresh by remember { mutableStateOf("") }
        Ui.HoldBox("Tags", title, onClose) {
            if (every.isEmpty())
                Ui.Words(
                    "No tags yet. Type one below, like Running, Christmas or Kids.",
                    13,
                    K.Soft,
                    centre = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (t in every) {
                    val on = mine.any { it.equals(t, ignoreCase = true) }
                    KueSettings.SubChip(t, on, look) {
                        Tags.set(itemId, if (on) mine.filterNot { it.equals(t, ignoreCase = true) } else mine + t)
                    }
                }
            }
            Ui.Words("A new tag", 13, K.Soft, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
            Ui.EditField(fresh) { fresh = it }
            Ui.Button("Add it", modifier = Modifier.fillMaxWidth()) {
                if (fresh.isNotBlank()) {
                    Tags.set(itemId, mine + fresh.trim())
                    fresh = ""
                }
            }
        }
    }

    /** Every tag, each a collection: what has it, to play or open. */
    @Composable
    fun TagsPage(back: () -> Unit, go: (Screen) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Sync.entries
        val all = Tags.all()
        var open by remember { mutableStateOf("") }
        val byId = remember(Scanner.data) { Scanner.data.tracks.associateBy { it.id } }
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop("Tags", all.size.toString() + if (all.size == 1) " tag" else " tags", back)
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (all.isEmpty())
                    item {
                        Ui.Words(
                            "A tag is your own label, like Running or Christmas. None yet: play a song, tap More, then Tag this song.",
                            15,
                            K.Soft,
                        )
                    }
                for ((tag, ids) in all) {
                    item(key = "t:$tag") {
                        Front.LinkRow(TAG, tag, ids.size.toString() + if (ids.size == 1) " thing" else " things") {
                            open = if (open == tag) "" else tag
                        }
                    }
                    if (open == tag) {
                        val songs = ids.mapNotNull { byId[it] }
                        if (songs.isNotEmpty())
                            item(key = "p:$tag") {
                                Ui.Button(
                                    "Play the " + songs.size + " songs",
                                    glyph = Glyph.PLAY,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Playing.play(songs, 0)
                                    go(Screen.NowPlaying)
                                }
                            }
                        for (id in ids) item(key = "i:$tag:$id") {
                            val song = byId[id]
                            val book = if (id.startsWith("book:")) Books.get(id.removePrefix("book:")) else null
                            val ep = if (id.startsWith("pod:")) Podcasts.find(id.removePrefix("pod:")) else null
                            val (line1, line2) =
                                when {
                                    song != null -> song.title to song.artist
                                    book != null -> book.title to "Book"
                                    ep != null -> ep.title to (Podcasts.showOf(ep)?.title ?: "Episode")
                                    else -> return@item
                                }
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        when {
                                            song != null -> {
                                                Playing.play(listOf(song), 0)
                                                go(Screen.NowPlaying)
                                            }
                                            book != null -> go(Screen.BookPage(book.id))
                                            ep != null -> {
                                                Playing.playEpisodes(listOf(ep), 0)
                                                go(Screen.NowPlaying)
                                            }
                                        }
                                    }
                                    .padding(12.dp)
                            ) {
                                Column {
                                    Ui.Words(line1, 15, bold = true)
                                    Ui.Words(line2, 12, K.Soft)
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(90.dp)) }
            }
        }
    }

    // Podcast clips

    /** Making a clip of the episode playing: the last half minute to start with, each end moved 5 seconds a tap. */
    @Composable
    fun ClipBox(e: Podcasts.Episode, onClose: () -> Unit) {
        val ctx = LocalContext.current
        val now = remember { Playing.positionMs() }
        var start by remember { mutableStateOf((now - 30_000).coerceAtLeast(0)) }
        var end by remember { mutableStateOf(now.coerceAtLeast(5_000)) }
        var said by remember { mutableStateOf("") }
        val clip = {
            Clips.Clip(
                SmartLists.newId(),
                e.id,
                start,
                end,
                e.title,
                Podcasts.showOf(e)?.title.orEmpty(),
                System.currentTimeMillis(),
            )
        }
        Ui.HoldBox("Make a clip", e.title, onClose) {
            Ui.Words(
                "From " + Clips.clock(start) + " to " + Clips.clock(end) + " (" + (end - start) / 1000 + " seconds)",
                15,
                bold = true,
            )
            val mover: @Composable (String, Long, (Long) -> Unit) -> Unit = { label, value, set ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ui.Words(label + ": " + Clips.clock(value), 15, modifier = Modifier.weight(1f))
                    Ui.IconCircle("5 seconds earlier", 40.dp, icon = KueSettings.Icons.MINUS) { set(value - 5_000) }
                    Spacer(Modifier.width(8.dp))
                    Ui.IconCircle("5 seconds later", 40.dp, icon = KueSettings.Icons.PLUS) { set(value + 5_000) }
                }
            }
            mover("Starts", start) { v -> start = v.coerceIn(0, end - 5_000) }
            mover("Ends", end) { v -> end = v.coerceAtLeast(start + 5_000) }
            Ui.Button("Hear it", main = false, modifier = Modifier.fillMaxWidth()) { Playing.playClip(e, start, end) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Ui.Button("Save", modifier = Modifier.weight(1f)) {
                    Clips.save(clip())
                    said = "Saved to Your clips, on Podcasts."
                }
                Ui.Button("Share", main = false, modifier = Modifier.weight(1f)) { Clips.share(ctx, clip()) }
            }
            val scope = rememberCoroutineScope()
            var making by remember { mutableStateOf(false) }
            Ui.Button(
                if (making) "Making the sound file…" else "Share as a sound file",
                main = false,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (making) return@Button
                making = true
                said = ""
                val c = clip()
                scope.launch {
                    runCatching { Clips.soundFile(ctx, c, e) }
                        .onSuccess { Clips.shareFile(ctx, c, it) }
                        .onFailure {
                            said = "The sound file couldn't be made: " + (it.message ?: it.javaClass.simpleName)
                        }
                    making = false
                }
            }
            if (said.isNotEmpty()) Ui.Words(said, 13, K.Accent)
        }
    }

    /** Your clips: each to hear, share or take away. */
    @Composable
    fun ClipsPage(back: () -> Unit, go: (Screen) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Sync.entries
        val ctx = LocalContext.current
        val list = Clips.all()
        val scope = rememberCoroutineScope()
        var making by remember { mutableStateOf("") }
        var problem by remember { mutableStateOf("") }
        Column(Modifier.fillMaxSize()) {
            Ui.PageTop("Your clips", list.size.toString() + if (list.size == 1) " clip" else " clips", back)
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (problem.isNotEmpty()) item { Ui.Words(problem, 13, K.Accent) }
                if (list.isEmpty())
                    item {
                        Ui.Words("No clips yet. While an episode plays, tap Make a clip under the player.", 15, K.Soft)
                    }
                items(list, key = { it.id }) { c ->
                    val e = Podcasts.find(c.episode)
                    Column(
                        glides().fillMaxWidth().surface(Ui.look, RoundedCornerShape(12.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Ui.Words(c.title, 15, bold = true)
                        Ui.Words(c.show + " · " + Clips.clock(c.startMs) + " to " + Clips.clock(c.endMs), 12, K.Soft)
                        if (e == null)
                            Ui.Words(
                                "This episode isn't in your podcasts any more, so the clip can't play.",
                                12,
                                K.Soft,
                            )
                        // Each as wide as its word, sliding sideways if they don't fit: equal shares cut "Sound file"
                        // to "Sound…".
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (e != null)
                                Box {
                                    KueSettings.SubChip("Play", true, look) {
                                        Playing.playClip(e, c.startMs, c.endMs)
                                        go(Screen.NowPlaying)
                                    }
                                }
                            Box { KueSettings.SubChip("Share", false, look) { Clips.share(ctx, c) } }
                            if (e != null)
                                Box {
                                    KueSettings.SubChip(if (making == c.id) "Making…" else "Sound file", false, look) {
                                        if (making.isNotEmpty()) return@SubChip
                                        making = c.id
                                        scope.launch {
                                            runCatching { Clips.soundFile(ctx, c, e) }
                                                .onSuccess { Clips.shareFile(ctx, c, it) }
                                                .onFailure {
                                                    problem =
                                                        "The sound file couldn't be made: " +
                                                            (it.message ?: it.javaClass.simpleName)
                                                }
                                            making = ""
                                        }
                                    }
                                }
                            Box { KueSettings.SubChip("Delete", false, look) { Clips.forget(c.id) } }
                        }
                    }
                }
                item { Spacer(Modifier.height(90.dp)) }
            }
        }
    }
}
