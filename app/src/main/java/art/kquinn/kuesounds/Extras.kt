package art.kquinn.kuesounds

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import java.util.Locale

/**
 * Smart playlists with rules (the spec's feature list, 8 December 2026): a list of songs that keeps itself up to date
 * from rules such as "rated 4 or more", "not played for 30 days" or "tagged Running". Kept in step across devices.
 */
object SmartLists {
    /** One rule: [kind] and its value. Kinds: rating, favourite, playedAtLeast, notPlayedDays, playedDays, addedDays,
     *  genre, artist, yearFrom, yearTo, tag, longerMin, shorterMin. */
    data class Rule(val kind: String = "", val value: String = "")

    /** A smart playlist: its rules (all must fit, or any when [any]), how it's ordered and how many at most. */
    data class List(val id: String = "", val name: String = "", val rules: kotlin.collections.List<Rule> = emptyList(), val any: Boolean = false, val order: String = "random", val most: Int = 100)

    private const val PREFIX = "smart:"
    private val gson = Gson()

    /** Every kind of rule, with how it reads and what its value is. */
    val KINDS = listOf(
        "rating" to "Rated at least (1-5 stars)",
        "favourite" to "In favourites",
        "playedAtLeast" to "Played at least (times)",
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

    val ORDERS = listOf("random" to "Shuffled", "mostPlayed" to "Most played", "lastPlayed" to "Played last", "newest" to "Added last", "name" to "By name")

    fun all(): kotlin.collections.List<List> = Sync.entries.filter { it.key.startsWith(PREFIX) && it.value.value.isNotEmpty() }
        .mapNotNull { runCatching { gson.fromJson(it.value.value, List::class.java) }.getOrNull() }
        .map { it.copy(rules = it.rules ?: emptyList(), name = it.name ?: "", order = it.order ?: "random") }
        .sortedBy { it.name.lowercase(Locale.ROOT) }

    fun get(id: String): List? = all().firstOrNull { it.id == id }

    fun save(l: List) = Sync.put(PREFIX + l.id, gson.toJson(l))

    fun forget(id: String) = Sync.put(PREFIX + id, "")

    fun newId(): String = java.lang.Long.toString(System.currentTimeMillis(), 36)

    private fun addedAt(t: Track): Long = runCatching {
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(t.modified.take(19))?.time
    }.getOrNull() ?: 0L

    private fun fits(t: Track, r: Rule, favourites: Set<String>, now: Long): Boolean {
        val n = r.value.trim().toLongOrNull() ?: 0L
        val (plays, last) = Smart.playsOf(t.id)
        return when (r.kind) {
            "rating" -> Sync.rating(t.id) >= n.coerceAtLeast(1)
            "favourite" -> t.id in favourites
            "playedAtLeast" -> plays >= n
            "notPlayedDays" -> last == 0L || now - last > n * 86_400_000L
            "playedDays" -> last > 0 && now - last <= n * 86_400_000L
            "addedDays" -> now - addedAt(t) <= n * 86_400_000L
            "genre" -> r.value.isNotBlank() && t.genre.contains(r.value.trim(), ignoreCase = true)
            "artist" -> r.value.isNotBlank() && (t.artist.contains(r.value.trim(), ignoreCase = true) || t.albumArtist.contains(r.value.trim(), ignoreCase = true))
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
        val picked = Scanner.data.tracks.filter { t ->
            if (l.rules.isEmpty()) true else if (l.any) l.rules.any { fits(t, it, favourites, now) } else l.rules.all { fits(t, it, favourites, now) }
        }
        val ordered = when (l.order) {
            "mostPlayed" -> picked.sortedByDescending { Smart.playsOf(it.id).first }
            "lastPlayed" -> picked.sortedByDescending { Smart.playsOf(it.id).second }
            "newest" -> picked.sortedByDescending { addedAt(it) }
            "name" -> picked.sortedBy { Library.sortName(it.title) }
            else -> picked.shuffled(java.util.Random(l.id.hashCode().toLong() + now / 3_600_000L))
        }
        return ordered.take(l.most.coerceIn(1, 5000))
    }

    /** The rules in a line, for under its name. */
    fun words(l: List): String = if (l.rules.isEmpty()) "Every song" else l.rules.joinToString(if (l.any) " or " else " · ") { r ->
        val k = KINDS.firstOrNull { it.first == r.kind }?.second?.substringBefore(" (") ?: r.kind
        if (r.kind == "favourite") k else "$k " + r.value
    }
}

/**
 * Tags and collections (the spec's "collections, tags"): words of your own on songs, books and episodes ("Running",
 * "Christmas", "Kids"), each tag a collection of its own. Kept in step across devices. A book's id is "book:" and its
 * own; an episode's "pod:" and its own.
 */
object Tags {
    private const val PREFIX = "tag:"

    fun of(itemId: String): kotlin.collections.List<String> = Sync.get(PREFIX + itemId)?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    fun set(itemId: String, tags: kotlin.collections.List<String>) = Sync.put(PREFIX + itemId, tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n"))

    /** Every tag with what has it. */
    fun all(): Map<String, kotlin.collections.List<String>> {
        val out = HashMap<String, MutableList<String>>()
        for ((k, e) in Sync.entries) {
            if (!k.startsWith(PREFIX) || e.value.isEmpty()) continue
            val id = k.removePrefix(PREFIX)
            for (t in e.value.split('\n').map { it.trim() }.filter { it.isNotEmpty() }) out.getOrPut(t) { ArrayList() } += id
        }
        return out.toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }
}

/**
 * Your own recordings (the spec's "personal audio"): voice memos and recordings brought in from the phone, and every
 * sound file in an account ticked for Recordings (Kevin, 8 December 2026: call recordings backed up to their own Google
 * account). Each plays like a book: it carries on where it was left and takes bookmarks.
 */
object Recordings {
    const val FROM = "Recording"

    /** The start of the id of a recording found in an account. */
    const val CLOUD = "rec:"

    fun all(): kotlin.collections.List<Books.Book> = Books.books.filter { it.from == FROM }.sortedByDescending { it.added }

    /** Being looked for in the accounts now, for the page to say. */
    var looking by mutableStateOf(false)

    private val SOUND = listOf(".mp3", ".m4a", ".aac", ".amr", ".3gp", ".3ga", ".wav", ".ogg", ".oga", ".opus", ".flac", ".awb", ".m4b")

    private fun isSound(f: Drive.FileInfo): Boolean = f.mime.startsWith("audio/") || SOUND.any { f.name.lowercase().endsWith(it) }

    /** When a file was last changed, read from what the account gives (a date like 2026-12-08T10:11:12Z, or a web date). */
    private fun timeOf(text: String): Long {
        runCatching {
            return java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(text.take(19))!!.time
        }
        runCatching { return java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.ROOT).parse(text)!!.time }
        return 0L
    }

    private fun bookOf(f: Drive.FileInfo, where: String): Books.Book {
        val title = f.name.substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { "Recording" }
        return Books.Book(
            id = CLOUD + f.id, title = title, author = where, kind = "audio", src = "drive:" + f.id,
            parts = listOf(Books.Part(title, "drive:" + f.id, 0)), from = FROM, added = timeOf(f.modified).takeIf { it > 0 } ?: System.currentTimeMillis(),
            // Never looked up on the web as if it were a published book.
            looked = true,
        )
    }

    /** Every sound file in each account ticked for Recordings: Google, OneDrive, Dropbox and other cloud accounts. */
    suspend fun fromAccounts() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (looking) return@withContext
        looking = true
        try {
            val found = ArrayList<Books.Book>()
            for (who in Google.accountsFor("recordings")) runCatching {
                val files = Drive.listAll("trashed = false and (mimeType contains 'audio/' or name contains '.amr' or name contains '.3gp' or name contains '.opus' or name contains '.m4a')", who).filter { isSound(it) }
                Google.remember(who, files.map { it.id }, "recordings")
                found += files.map { bookOf(it, who) }
                Sources.record("Google: $who", "recordings", files.size)
            }.onFailure { Sources.record("Google: $who", "recordings", 0, it.message ?: it.javaClass.simpleName) }
            for (a in Odr.accountsFor("recordings")) runCatching {
                val files = Odr.listAll(a, "recordings").filter { isSound(it) }
                found += files.map { bookOf(it, "OneDrive " + a.label) }
                Sources.record("OneDrive: " + a.label, "recordings", files.size)
            }.onFailure { Sources.record("OneDrive: " + a.label, "recordings", 0, it.message ?: it.javaClass.simpleName) }
            for (a in Dbx.accountsFor("recordings")) runCatching {
                val files = Dbx.listAll(a, "recordings").filter { isSound(it) }
                found += files.map { bookOf(it, "Dropbox " + a.label) }
                Sources.record("Dropbox: " + a.label, "recordings", files.size)
            }.onFailure { Sources.record("Dropbox: " + a.label, "recordings", 0, it.message ?: it.javaClass.simpleName) }
            for (a in Dav.accountsFor("recordings")) runCatching {
                val files = Dav.listAll(a, "recordings").filter { isSound(it) }
                found += files.map { bookOf(it, a.label) }
                Sources.record(a.label, "recordings", files.size)
            }.onFailure { Sources.record(a.label, "recordings", 0, it.message ?: it.javaClass.simpleName) }
            Books.replaceRecordings(found.distinctBy { it.id })
            Scanner.note("recordings: " + found.size + " found in the accounts")
        } finally {
            looking = false
        }
    }

    /** Brings in a sound file from the phone as a recording; null when it isn't a sound file. */
    fun add(uri: android.net.Uri): Books.Book? {
        val b = Books.addFromPhone(uri) ?: return null
        if (!b.audio) { Books.remove(b.id); return null }
        val r = b.copy(from = FROM, author = b.author.ifBlank { "Recording" }, added = if (b.added > 0) b.added else System.currentTimeMillis(), looked = true)
        Books.put(r)
        return r
    }
}

/**
 * Podcast clips (the spec's "podcast clips", 8 December 2026): a stretch of an episode kept by its start and end, to
 * hear again or share. Kept in step across devices. A clip is a place in the episode, not a sound file of its own.
 */
object Clips {
    data class Clip(val id: String = "", val episode: String = "", val startMs: Long = 0, val endMs: Long = 0, val title: String = "", val show: String = "", val made: Long = 0)

    private const val PREFIX = "clip:"
    private val gson = Gson()

    fun all(): kotlin.collections.List<Clip> = Sync.entries.filter { it.key.startsWith(PREFIX) && it.value.value.isNotEmpty() }
        .mapNotNull { runCatching { gson.fromJson(it.value.value, Clip::class.java) }.getOrNull() }
        .sortedByDescending { it.made }

    fun save(c: Clip) = Sync.put(PREFIX + c.id, gson.toJson(c))

    fun forget(id: String) = Sync.put(PREFIX + id, "")

    fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format(Locale.UK, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.UK, "%d:%02d", s / 60, s % 60)
    }

    /** The words sent when a clip is shared: what it is, where in the episode, and the episode's address. */
    fun shareText(c: Clip): String {
        val e = Podcasts.find(c.episode)
        val link = e?.let { Podcasts.showOf(it)?.link }?.takeIf { it.isNotBlank() } ?: e?.url.orEmpty()
        return "\u201C" + c.title + "\u201D" + (if (c.show.isNotBlank()) ", " + c.show else "") + "\nListen from " + clock(c.startMs) + " to " + clock(c.endMs) +
            (if (link.isNotBlank()) "\n" + link else "")
    }

    fun share(context: android.content.Context, c: Clip) {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, shareText(c))
        context.startActivity(android.content.Intent.createChooser(send, "Share this clip").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

object ExtrasUi {
    private val look get() = Ui.look

    // ---- Smart playlists ----------------------------------------------------------------------------------------

    /** The smart playlists, for the top of Playlists: each one, and a way to make one. */
    @Composable
    fun SmartRows(go: (Screen) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Sync.entries
        val lists = SmartLists.all()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KueSettings.GroupLabel("Smart playlists", look)
            for (l in lists) Front.LinkRow(KueSettings.Icons.PLAYLIST, l.name.ifBlank { "Smart playlist" }, SmartLists.words(l)) { go(Screen.SmartList(l.id)) }
            Front.LinkRow(KueSettings.Icons.PLUS, "Make a smart playlist", "Songs picked by rules: stars, plays, kind, year, tags…") { go(Screen.SmartEdit("")) }
        }
    }

    /** One smart playlist: its songs as they are now, to play or shuffle. */
    @Composable
    fun SmartPage(id: String, back: () -> Unit, go: (Screen) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Sync.entries
        val l = SmartLists.get(id)
        val songs = remember(l, Scanner.data) { if (l == null) emptyList() else SmartLists.songs(l) }
        LazyColumn(with(Ui) { Modifier.fillMaxSize().pullToClose(back) }.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Spacer(Modifier.height(6.dp))
                Ui.PageTop(l?.name ?: "Smart playlist", songs.size.toString() + if (songs.size == 1) " song" else " songs", back) {
                    Ui.IconCircle("Change the rules", 44.dp, icon = KueSettings.Icons.EDIT) { go(Screen.SmartEdit(id)) }
                }
            }
            if (l == null) { item { Ui.Words("This smart playlist isn't here any more.", 15, K.Soft) }; return@LazyColumn }
            item { Ui.Words(SmartLists.words(l), 13, K.Soft, lines = 4) }
            if (songs.isNotEmpty()) item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Ui.Button("Play", glyph = Glyph.PLAY, modifier = Modifier.weight(1f)) { Playing.play(songs, 0); go(Screen.NowPlaying) }
                    Ui.Button("Shuffle", main = false, modifier = Modifier.weight(1f)) { Playing.play(songs, 0, shuffled = true); go(Screen.NowPlaying) }
                }
            } else item { Ui.Words("No songs fit these rules yet.", 15, K.Soft) }
            items(songs.size) { i ->
                val t = songs[i]
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp)).background(K.Panel).clickable { Playing.play(songs, i); go(Screen.NowPlaying) }.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Ui.Words(t.title, 15, bold = true)
                        Ui.Words(t.artist, 12, K.Soft)
                    }
                    val stars = Sync.rating(t.id)
                    if (stars > 0) Ui.Words("$stars of 5", 11, K.Accent)
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }

    /** Making or changing a smart playlist: its name, its rules, all or any, the order and how many. */
    @Composable
    fun SmartEditPage(id: String, back: () -> Unit, go: (Screen) -> Unit) {
        val old = remember(id) { if (id.isBlank()) null else SmartLists.get(id) }
        var name by remember(id) { mutableStateOf(old?.name.orEmpty()) }
        val rules = remember(id) { mutableStateListOf<SmartLists.Rule>().apply { old?.rules?.let { addAll(it) } } }
        var any by remember(id) { mutableStateOf(old?.any ?: false) }
        var order by remember(id) { mutableStateOf(old?.order ?: "random") }
        var most by remember(id) { mutableStateOf(old?.most ?: 100) }
        var adding by remember { mutableStateOf(false) }
        val draft = SmartLists.List(old?.id ?: "", name, rules.toList(), any, order, most)
        val count = remember(rules.toList(), any, order, most, Scanner.data) { SmartLists.songs(draft.copy(id = draft.id.ifEmpty { "draft" })).size }
        LazyColumn(with(Ui) { Modifier.fillMaxSize().pullToClose(back) }.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Spacer(Modifier.height(6.dp)); Ui.PageTop(if (old == null) "New smart playlist" else "Change smart playlist", "$count songs fit now", back) }
            item { Ui.Words("Its name", 13, K.Soft); Ui.EditField(name) { name = it } }
            item { KueSettings.GroupLabel("Rules", look) }
            for ((i, r) in rules.withIndex()) item(key = "rule$i") {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(K.Panel).padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Ui.Words(SmartLists.KINDS.firstOrNull { it.first == r.kind }?.second ?: r.kind, 14, bold = true)
                        if (r.kind != "favourite") Ui.EditField(r.value) { v -> rules[i] = r.copy(value = v) }
                    }
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Take this rule out") { rules.removeAt(i) }, contentAlignment = Alignment.Center) {
                        KueSettings.Icon(KueSettings.Icons.BIN, 18.dp, K.Soft, 2f)
                    }
                }
            }
            item {
                if (!adding) Ui.Button("Add a rule", main = false, modifier = Modifier.fillMaxWidth()) { adding = true }
                else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((k, words) in SmartLists.KINDS) Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(K.Raised).clickable { rules += SmartLists.Rule(k, ""); adding = false }.padding(12.dp),
                    ) { Ui.Words(words, 14) }
                }
            }
            if (rules.size > 1) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KueSettings.SubChip("Every rule fits", !any, look) { any = false }
                    KueSettings.SubChip("Any rule fits", any, look) { any = true }
                }
            }
            item { KueSettings.GroupLabel("Order", look) }
            item {
                androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SmartLists.ORDERS) { (k, w) -> KueSettings.SubChip(w, order == k, look) { order = k } }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ui.Words("At most $most songs", 15, modifier = Modifier.weight(1f))
                    Ui.IconCircle("Fewer", 40.dp, icon = KueSettings.Icons.MINUS) { most = (most - 25).coerceAtLeast(25) }
                    Spacer(Modifier.width(8.dp))
                    Ui.IconCircle("More", 40.dp, icon = KueSettings.Icons.PLUS) { most = (most + 25).coerceAtMost(2000) }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Ui.Button("Save", modifier = Modifier.weight(1f)) {
                        val l = draft.copy(id = old?.id ?: SmartLists.newId(), name = name.trim().ifEmpty { "Smart playlist" })
                        SmartLists.save(l)
                        back()
                        if (old == null) go(Screen.SmartList(l.id))
                    }
                    if (old != null) Ui.Button("Delete", main = false, modifier = Modifier.weight(1f)) { SmartLists.forget(old.id); back(); back() }
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }

    // ---- Tags ---------------------------------------------------------------------------------------------------

    /** Choosing the tags of one song, book or episode: its tags lit, every other tag to tap, and a new one to type. */
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable
    fun TagBox(itemId: String, title: String, onClose: () -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Sync.entries
        val mine = Tags.of(itemId)
        val every = (Tags.all().keys + mine).distinct().sortedBy { it.lowercase(Locale.ROOT) }
        var fresh by remember { mutableStateOf("") }
        Ui.HoldBox("Tags", title, onClose) {
            if (every.isEmpty()) Ui.Words("No tags yet. Type one below, like Running, Christmas or Kids.", 14, K.Soft, lines = 3)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in every) {
                    val on = mine.any { it.equals(t, ignoreCase = true) }
                    KueSettings.SubChip(t, on, look) { Tags.set(itemId, if (on) mine.filterNot { it.equals(t, ignoreCase = true) } else mine + t) }
                }
            }
            Ui.Words("A new tag", 13, K.Soft)
            Ui.EditField(fresh) { fresh = it }
            Ui.Button("Add it", modifier = Modifier.fillMaxWidth()) { if (fresh.isNotBlank()) { Tags.set(itemId, mine + fresh.trim()); fresh = "" } }
        }
    }

    /** Every tag, each a collection: what has it, to play or open. */
    @Composable
    fun TagsPage(back: () -> Unit, go: (Screen) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Sync.entries
        val all = Tags.all()
        var open by remember { mutableStateOf("") }
        val byId = remember(Scanner.data) { Scanner.data.tracks.associateBy { it.id } }
        LazyColumn(with(Ui) { Modifier.fillMaxSize().pullToClose(back) }.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Spacer(Modifier.height(6.dp)); Ui.PageTop("Tags", all.size.toString() + if (all.size == 1) " tag" else " tags", back) }
            if (all.isEmpty()) item { Ui.Words("No tags yet. Tag a song from ⋮ on Now Playing, or a book or episode from its page.", 15, K.Soft, lines = 3) }
            for ((tag, ids) in all) {
                item(key = "t:$tag") { Front.LinkRow(KueSettings.Icons.PLAYLIST, tag, ids.size.toString() + if (ids.size == 1) " thing" else " things") { open = if (open == tag) "" else tag } }
                if (open == tag) {
                    val songs = ids.mapNotNull { byId[it] }
                    if (songs.isNotEmpty()) item(key = "p:$tag") { Ui.Button("Play the " + songs.size + " songs", glyph = Glyph.PLAY, modifier = Modifier.fillMaxWidth()) { Playing.play(songs, 0); go(Screen.NowPlaying) } }
                    for (id in ids) item(key = "i:$tag:$id") {
                        val song = byId[id]
                        val book = if (id.startsWith("book:")) Books.get(id.removePrefix("book:")) else null
                        val ep = if (id.startsWith("pod:")) Podcasts.find(id.removePrefix("pod:")) else null
                        val (line1, line2) = when {
                            song != null -> song.title to song.artist
                            book != null -> book.title to "Book"
                            ep != null -> ep.title to (Podcasts.showOf(ep)?.title ?: "Episode")
                            else -> return@item
                        }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(K.Panel).clickable {
                                when {
                                    song != null -> { Playing.play(listOf(song), 0); go(Screen.NowPlaying) }
                                    book != null -> go(Screen.BookPage(book.id))
                                    ep != null -> { Playing.playEpisodes(listOf(ep), 0); go(Screen.NowPlaying) }
                                }
                            }.padding(12.dp),
                        ) { Column { Ui.Words(line1, 14, bold = true); Ui.Words(line2, 12, K.Soft) } }
                    }
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }

    // ---- Podcast clips ------------------------------------------------------------------------------------------

    /** Making a clip of the episode playing: the last half minute to start with, each end moved 5 seconds a tap. */
    @Composable
    fun ClipBox(e: Podcasts.Episode, onClose: () -> Unit) {
        val ctx = LocalContext.current
        val now = remember { Playing.positionMs() }
        var start by remember { mutableStateOf((now - 30_000).coerceAtLeast(0)) }
        var end by remember { mutableStateOf(now.coerceAtLeast(5_000)) }
        var said by remember { mutableStateOf("") }
        val clip = { Clips.Clip(SmartLists.newId(), e.id, start, end, e.title, Podcasts.showOf(e)?.title.orEmpty(), System.currentTimeMillis()) }
        Ui.HoldBox("Make a clip", e.title, onClose) {
            Ui.Words("From " + Clips.clock(start) + " to " + Clips.clock(end) + " (" + (end - start) / 1000 + " seconds)", 16, bold = true)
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
                Ui.Button("Save", modifier = Modifier.weight(1f)) { Clips.save(clip()); said = "Saved to Your clips, on Podcasts." }
                Ui.Button("Share", main = false, modifier = Modifier.weight(1f)) { Clips.share(ctx, clip()) }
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
        LazyColumn(with(Ui) { Modifier.fillMaxSize().pullToClose(back) }.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Spacer(Modifier.height(6.dp)); Ui.PageTop("Your clips", list.size.toString() + if (list.size == 1) " clip" else " clips", back) }
            if (list.isEmpty()) item { Ui.Words("No clips yet. While an episode plays, tap Make a clip under the player.", 15, K.Soft, lines = 3) }
            items(list, key = { it.id }) { c ->
                val e = Podcasts.find(c.episode)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(K.Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Ui.Words(c.title, 15, bold = true, lines = 2)
                    Ui.Words(c.show + " · " + Clips.clock(c.startMs) + " to " + Clips.clock(c.endMs), 12, K.Soft)
                    if (e == null) Ui.Words("This episode isn't in your podcasts any more, so the clip can't play.", 12, K.Soft, lines = 2)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (e != null) Box(Modifier.weight(1f)) { KueSettings.SubChip("Play", true, look) { Playing.playClip(e, c.startMs, c.endMs); go(Screen.NowPlaying) } }
                        Box(Modifier.weight(1f)) { KueSettings.SubChip("Share", false, look) { Clips.share(ctx, c) } }
                        Box(Modifier.weight(1f)) { KueSettings.SubChip("Delete", false, look) { Clips.forget(c.id) } }
                    }
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }

    // ---- Recordings ---------------------------------------------------------------------------------------------

    /** Your own recordings: bring them in from the phone, play them, bookmark them (on each one's page). */
    @Composable
    fun RecordingsPage(back: () -> Unit, go: (Screen) -> Unit) {
        @Suppress("UNUSED_VARIABLE") val seen = Books.changes
        val list = Recordings.all()
        var said by remember { mutableStateOf("") }
        // The accounts ticked for Recordings are looked through each time the page opens.
        androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { Recordings.fromAccounts() } }
        val ticked = Google.accountsFor("recordings").isNotEmpty() || Odr.accountsFor("recordings").isNotEmpty() || Dbx.accountsFor("recordings").isNotEmpty() || Dav.accountsFor("recordings").isNotEmpty()
        val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val got = uris.mapNotNull { Recordings.add(it) }
            said = if (uris.isEmpty()) "" else got.size.toString() + " brought in" + if (got.size < uris.size) ", " + (uris.size - got.size) + " weren't sound files" else ""
        }
        LazyColumn(with(Ui) { Modifier.fillMaxSize().pullToClose(back) }.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Spacer(Modifier.height(6.dp)); Ui.PageTop("Recordings", list.size.toString() + if (list.size == 1) " recording" else " recordings", back) }
            item { Ui.Button("Bring in recordings from the phone", modifier = Modifier.fillMaxWidth()) { pick.launch(arrayOf("audio/*")) } }
            if (said.isNotEmpty()) item { Ui.Words(said, 13, K.Accent) }
            if (Recordings.looking) item { Ui.Words("Looking through your accounts for recordings…", 13, K.Soft) }
            if (!ticked) item { Ui.Words("Recordings backed up to an account (call recordings, say) come in here once that account is ticked for Recordings: Settings › Account.", 13, K.Soft, lines = 3) }
            if (list.isEmpty()) item { Ui.Words("Voice memos and your own recordings. Each one plays like a book: it carries on where you left it, and takes bookmarks with notes.", 14, K.Soft, lines = 4) }
            items(list, key = { it.id }) { b ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).then(with(KueSettings) { Modifier.kueBox(look, 14.dp) }).clickable { go(Screen.BookPage(b.id)) }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(KueSettings.Icons.MIC, 24.dp, K.KueBlue, 2f)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Ui.Words(b.title, 15, bold = true)
                        Ui.Words(java.text.SimpleDateFormat("d MMM yyyy", Locale.UK).format(java.util.Date(b.added)), 12, K.Soft)
                    }
                    Box(Modifier.size(44.dp).clip(CircleShape).border(1.5.dp, K.Accent, CircleShape).clickable(onClickLabel = "Play " + b.title) { Playing.playBook(b); go(Screen.NowPlaying) }, contentAlignment = Alignment.Center) {
                        Sign(Glyph.PLAY, 18.dp, K.Accent)
                    }
                }
            }
            item { Spacer(Modifier.height(90.dp)) }
        }
    }
}
