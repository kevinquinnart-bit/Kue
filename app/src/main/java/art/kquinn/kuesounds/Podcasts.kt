// v2026.12.29
package art.kquinn.kuesounds

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Xml
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.text.HtmlCompat
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser

/**
 * Podcasts: shows followed, their episodes, how far each has been listened to, and episodes saved on the phone. Which
 * shows are followed, where each episode got to and which are finished go into KueSounds' own file in the Drive (see
 * [Sync]), so another phone or the TV carries on from the same place. Shows are found in Apple's free podcast
 * directory, or added by their web address (RSS); the episodes come straight from each show's own feed.
 */
object Podcasts {
    /** A show. [feed] is its RSS web address, which is also how it is known. */
    data class Show(
        val feed: String,
        val title: String,
        val author: String,
        val art: String,
        val about: String,
        val link: String = "",
    )

    /** One episode. [id] is KueSounds' own name for it, the same on every device. */
    data class Episode(
        val id: String,
        val feed: String,
        val title: String,
        val url: String,
        val published: Long,
        val durationSec: Long,
        val about: String,
        val art: String,
        val bytes: Long,
        // Where the episode's chapters and its words are kept, when the show gives them (Podcasting 2.0's
        // podcast:chapters and podcast:transcript). Null in episodes read before these were looked for.
        val chapters: String? = null,
        val transcript: String? = null,
    )

    /** One chapter of an episode: where it starts (milliseconds) and its name. */
    data class Chapter(val startMs: Long, val title: String)

    /** One line of an episode's words: when it starts and ends (milliseconds), and the words. */
    data class Line(val startMs: Long, val endMs: Long, val text: String)

    /** A show found in the directory, not necessarily followed. */
    data class Found(val title: String, val author: String, val feed: String, val art: String, val genre: String)

    var shows by mutableStateOf<List<Show>>(emptyList())
        private set

    /** Made-up shows for the screen pictures made in each build (ScreensTest); never used by the app itself. */
    internal fun forPictures(list: List<Show>, eps: Map<String, List<Episode>>, followedAt: Long = 0L) {
        shows = list
        episodes = eps
        for (s in list) Sync.put(PREFIX + "sub:" + s.feed, "1")
        since = followedAt
    }

    /** When the made-up shows were followed; 0 for the real ones. */
    private var since = 0L

    var episodes by mutableStateOf<Map<String, List<Episode>>>(emptyMap())
        private set

    var refreshing by mutableStateOf(false)
        private set

    var problem by mutableStateOf("")
    /** Episodes on the phone, by id. */
    var saved by mutableStateOf<Set<String>>(emptySet())
        private set

    /** Episodes being saved now, with how far each has got (0 to 100). */
    var saving by mutableStateOf<Map<String, Int>>(emptyMap())
        private set

    /** Goes up as positions change, so the screens showing them follow. */
    var touches by mutableStateOf(0)
        private set

    const val SPEEDS = "0.5,0.8,1,1.2,1.5,1.75,2,2.5,3,3.5"
    private const val PREFIX = "pod:"

    private lateinit var app: Context
    private val gson = Gson()
    private val http =
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

    private fun showsFile() = File(app.filesDir, "podcast-shows.json")

    private fun feedFile(feed: String) =
        File(File(app.filesDir, "podcast-feeds").apply { mkdirs() }, hash(feed) + ".json")

    private fun positions() = app.getSharedPreferences("podcast-positions", Context.MODE_PRIVATE)

    private fun prefs() = app.getSharedPreferences("podcasts", Context.MODE_PRIVATE)

    val folder: File
        get() = File(app.getExternalFilesDir(null) ?: app.filesDir, "podcasts").apply { mkdirs() }

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        Sync.init(app)
        shows =
            runCatching { gson.fromJson<List<Show>>(showsFile().readText(), object : TypeToken<List<Show>>() {}.type) }
                .getOrNull()
                .orEmpty()
                .map { it.copy(art = safeArt(it.art)) }
        val eps = HashMap<String, List<Episode>>()
        for (s in shows) {
            runCatching {
                gson.fromJson<List<Episode>>(
                    feedFile(s.feed).readText(),
                    object : TypeToken<List<Episode>>() {}.type,
                )
            }
                .getOrNull()
                ?.let { list ->
                    eps[s.feed] = list.map {
                        if (it.art.startsWith("http:", ignoreCase = true)) it.copy(art = safeArt(it.art)) else it
                    }
                }
        }
        episodes = eps
        saved =
            folder
                .listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") }
                ?.map { it.nameWithoutExtension }
                ?.toSet()
                .orEmpty()
        // The episodes' words kept before, read in the background for searching.
        Thread { runCatching { loadHeard() } }.start()
    }

    // Searching what was said ---------------------------

    /** Each kept episode's words by episode id, for searching. */
    private val heard = ConcurrentHashMap<String, List<Line>>()

    private fun wordsFolder() = File(app.filesDir, "episode-words").apply { mkdirs() }

    private fun wordsFile(id: String) = File(wordsFolder(), hash(id) + ".txt")

    private fun loadHeard() {
        for (f in wordsFolder().listFiles().orEmpty()) {
            val text = runCatching { f.readText() }.getOrNull() ?: continue
            // First line: the episode's id; the rest: the words as the show gave them.
            val id = text.substringBefore('\n')
            val lines = parseWords(text.substringAfter('\n'))
            if (id.isNotBlank() && lines.isNotEmpty()) heard[id] = lines
        }
    }

    /** Episodes whose words have [query], each with the first line it is said in. */
    fun searchHeard(query: String, most: Int = 20): List<Pair<Episode, Line>> {
        val q = query.trim()
        if (q.length < 3) return emptyList()
        val out = ArrayList<Pair<Episode, Line>>()
        for ((id, lines) in heard) {
            val line = lines.firstOrNull { it.text.contains(q, ignoreCase = true) } ?: continue
            val e = find(id) ?: continue
            out += e to line
            if (out.size >= most) break
        }
        return out.sortedByDescending { it.first.published }
    }

    /**
     * Fetches the words of the newest episodes of each followed show that gives them, so they can be searched: up to
     * five a show and forty a time, on Wi-Fi only. Off the main thread (run after each check for new episodes).
     */
    fun keepHeard() {
        if (!Net.unmetered(app)) return
        var fetched = 0
        for (s in followed()) for (e in episodes[s.feed].orEmpty().filter { it.transcript != null }.take(5)) {
            if (fetched >= 40) return
            if (heard.containsKey(e.id)) continue
            wordsOf(e)
            fetched++
        }
    }

    fun hash(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    // Following ------------------------------------------------------------------------------

    /** The shows followed: those marked in the Drive's file, in the order they were added. */
    fun followed(): List<Show> {
        val feeds =
            Sync.entries
                .filter { it.key.startsWith(PREFIX + "sub:") && it.value.value == "1" }
                .toList()
                .sortedBy { it.second.at }
                .map { it.first.removePrefix(PREFIX + "sub:") }
        val byFeed = shows.associateBy { it.feed }
        return feeds.map { byFeed[it] ?: Show(it, "Loading…", "", "", "") }
    }

    fun isFollowed(feed: String): Boolean = Sync.get(PREFIX + "sub:" + feed) == "1"

    /** Follows the show at [feed]: reads its feed first, so it shows straight away. Call off the main thread. */
    fun follow(feed: String) {
        val (show, eps) = read(feed)
        keep(show, eps)
        Sync.put(PREFIX + "sub:" + show.feed, "1")
    }

    fun unfollow(feed: String) {
        Sync.put(PREFIX + "sub:" + feed, "")
        // Its episodes leave the Queue too.
        val its = episodes[feed].orEmpty().map { it.id }.toSet()
        if (line().any { it in its }) keepLine(line().filter { it !in its })
    }

    private fun keep(show: Show, eps: List<Episode>) {
        val list = shows.filter { it.feed != show.feed } + show
        shows = list
        runCatching { showsFile().writeText(gson.toJson(list)) }
        episodes = episodes + (show.feed to eps)
        runCatching { feedFile(show.feed).writeText(gson.toJson(eps)) }
    }

    /** [refresh], in the background. */
    fun lookForNew() {
        Thread({ runCatching { refresh() } }, "kuesounds-podcasts").start()
    }

    /** Reads every followed show's feed afresh; a show that can't be read keeps what was had. Off the main thread. */
    fun refresh() {
        if (refreshing) return
        refreshing = true
        problem = ""
        var failed = 0
        try {
            // Shows kept as folders in other Google accounts are read from those Drives, all in one go.
            runCatching { fromDrive() }.onFailure { failed++ }
            for (s in followed()) {
                if (s.feed.startsWith(DRIVE_FEED) || s.feed.startsWith(DAV_FEED)) continue
                val before = episodes[s.feed].orEmpty().map { it.id }.toSet()
                runCatching { read(s.feed) }
                    .onSuccess { (show, eps) ->
                        keep(show, eps)
                        // Episodes new since the last look (none counted the first time a show is read).
                        val fresh = if (before.isEmpty()) emptyList() else eps.filter { it.id !in before }
                        if (fresh.isNotEmpty()) {
                            if (autoQueue(show.feed)) join(fresh.filter { isNew(it) })
                            if (autoSave(show.feed)) fresh.take(3).forEach { save(it) }
                            if (tellNew(show.feed)) noticeNew(show, fresh)
                        }
                    }
                    .onFailure { failed++ }
            }
            prefs().edit().putLong("refreshedAt", System.currentTimeMillis()).apply()
            runCatching { keepHeard() }
            if (failed > 0)
                problem =
                    if (failed == 1) "One show couldn't be checked just now."
                    else "$failed shows couldn't be checked just now."
        } finally {
            refreshing = false
        }
    }

    // Podcasts kept as files in other Google accounts. In an account given Podcasts, each folder of sound files is a
    // show and each file an episode, newest by the Drive's date first. The shows are followed by themselves; a folder
    // no longer there, or an account no longer given Podcasts, has its show unfollowed.

    const val DRIVE_FEED = "gdrive:"
    const val DAV_FEED = "dav:"

    fun fromDrive() {
        val accounts = Google.accountsFor("podcasts")
        val seen = HashSet<String>()
        // WebDAV and Dropbox accounts given Podcasts, the same way: each folder of sound files a show.
        val lists =
            Dav.accountsFor("podcasts").map { it.label to { Dav.listAll(it, "podcasts") } } +
                Dbx.accountsFor("podcasts").map { "Dropbox " + it.label to { Dbx.listAll(it, "podcasts") } } +
                Odr.accountsFor("podcasts").map { "OneDrive " + it.label to { Odr.listAll(it, "podcasts") } }
        for ((label, read) in lists) {
            val a =
                object {
                    val label = label
                }
            val all = runCatching {
                read()
            }
                .getOrElse {
                    Sources.record(label, "podcasts", 0, it.message ?: it.javaClass.simpleName)
                    continue
                }
            Sources.record(
                label,
                "podcasts",
                all.filter { it.mime.startsWith("audio/") && it.parent != null }.mapNotNull { it.parent }.toSet().size,
            )
            val names = all.filter { it.mime == "application/vnd.google-apps.folder" }.associate { it.id to it.name }
            val stamp =
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
            val audio = all.filter { it.mime.startsWith("audio/") && it.parent != null }
            for ((folder, list) in audio.groupBy { it.parent!! }) {
                val feed = DAV_FEED + folder
                seen += feed
                val show =
                    Show(
                        feed,
                        names[folder] ?: a.label,
                        a.label,
                        "",
                        "Sound files in the folder \"" + (names[folder] ?: "") + "\" of " + a.label + ".",
                    )
                val eps =
                    list
                        .map { f ->
                            val at = runCatching { stamp.parse(f.modified.take(19))?.time }.getOrNull() ?: 0L
                            Episode(
                                hash(feed + "\n" + f.id),
                                feed,
                                f.name.substringBeforeLast('.').replace('_', ' '),
                                Drive.mediaUrl(f.id),
                                at,
                                0L,
                                "",
                                "",
                                f.size,
                            )
                        }
                        .sortedByDescending { it.published }
                keep(show, eps)
                if (!isFollowed(feed)) Sync.put(PREFIX + "sub:" + feed, "1")
            }
        }
        for (who in accounts) {
            val (folders, audio) =
                runCatching {
                    runBlocking {
                        Drive.listAll("trashed = false and mimeType = 'application/vnd.google-apps.folder'", who) to
                            Drive.listAll(
                                "trashed = false and (mimeType contains 'audio/' or name contains '.m4a' or name contains '.mp3')",
                                who,
                            )
                    }
                }
                    .getOrElse {
                        Sources.record("Google: $who", "podcasts", 0, it.message ?: it.javaClass.simpleName)
                        continue
                    }
            Sources.record("Google: $who", "podcasts", audio.mapNotNull { it.parent }.toSet().size)
            Google.remember(who, audio.map { it.id } + folders.map { it.id }, "podcasts")
            val names = folders.associate { it.id to it.name }
            val stamp =
                SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.ROOT).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
            for ((folder, files) in audio.filter { it.parent != null }.groupBy { it.parent!! }) {
                val feed = DRIVE_FEED + folder
                seen += feed
                val show =
                    Show(
                        feed,
                        names[folder] ?: "Your Drive",
                        who,
                        "",
                        "Sound files in the folder \"" + (names[folder] ?: "") + "\" of $who.",
                    )
                val eps =
                    files
                        .map { f ->
                            val at = runCatching { stamp.parse(f.modified.take(19))?.time }.getOrNull() ?: 0L
                            Episode(
                                hash(feed + "\n" + f.id),
                                feed,
                                f.name.substringBeforeLast('.').replace('_', ' '),
                                Drive.mediaUrl(f.id),
                                at,
                                0L,
                                "",
                                "",
                                f.size,
                            )
                        }
                        .sortedByDescending { it.published }
                keep(show, eps)
                if (!isFollowed(feed)) Sync.put(PREFIX + "sub:" + feed, "1")
            }
        }
        for (s in followed()) if ((s.feed.startsWith(DRIVE_FEED) || s.feed.startsWith(DAV_FEED)) && s.feed !in seen)
            unfollow(s.feed)
        touches++
    }

    // Each show's own settings, kept in step across devices.

    /** New episodes of this show saved to the phone as they come out. */
    fun autoSave(feed: String): Boolean = Sync.get(PREFIX + "auto:" + feed) == "1"

    fun autoSave(feed: String, on: Boolean) {
        Sync.put(PREFIX + "auto:" + feed, if (on) "1" else "")
        touches++
    }

    /** New episodes of this show put in the Queue as they come out: on unless turned off. */
    fun autoQueue(feed: String): Boolean = Sync.get(PREFIX + "noq:" + feed) != "1"

    fun autoQueue(feed: String, on: Boolean) {
        Sync.put(PREFIX + "noq:" + feed, if (on) "" else "1")
        touches++
    }

    /** A notice when this show has a new episode. */
    fun tellNew(feed: String): Boolean = Sync.get(PREFIX + "tell:" + feed) == "1"

    fun tellNew(feed: String, on: Boolean) {
        Sync.put(PREFIX + "tell:" + feed, if (on) "1" else "")
        touches++
    }

    private fun noticeNew(show: Show, fresh: List<Episode>) {
        runCatching {
            val manager = app.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        "episodes",
                        "New podcast episodes",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    )
                )
            }
            val open =
                PendingIntent.getActivity(
                    app,
                    show.feed.hashCode(),
                    Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            val notice =
                NotificationCompat.Builder(app, "episodes")
                    .setSmallIcon(R.drawable.kue_status)
                    .setColor(0xFFFFD23F.toInt())
                    .setContentTitle(show.title)
                    .setContentText(
                        if (fresh.size == 1) fresh[0].title
                        else fresh.size.toString() + " new episodes: " + fresh[0].title
                    )
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
            manager.notify(("ep:" + show.feed).hashCode(), notice)
        }
    }

    // Where each episode is. Every episode is played or unplayed, and an unplayed one is either in the Queue, to play
    // next, or in Unplayed. One that comes out after its show was followed goes in the Queue; those already out by then
    // wait in Unplayed until they are added or marked as played.

    private const val LINE = PREFIX + "line"
    private const val FIRST = PREFIX + "first"
    private const val ORDER = PREFIX + "order"
    private const val DAY = 86_400_000L

    /** The orders the Queue keeps itself in; [OWN] once it has been moved about by hand. */
    const val OLDEST = ""
    const val NEWEST = "new"
    const val OWN = "own"

    /** The followed shows' episodes, all of them. */
    private fun mine(): List<Episode> {
        val feeds = followed().map { it.feed }.toSet()
        return episodes.filterKeys { it in feeds }.values.flatten()
    }

    /** When the show at [feed] was followed. */
    private fun followedAt(feed: String): Long =
        if (since > 0) since else Sync.entries[PREFIX + "sub:" + feed]?.at ?: 0L

    /** Whether [e] came out after its show was followed (a day's grace, as shows date their episodes loosely). */
    internal fun isNew(e: Episode): Boolean = e.published == 0L || e.published > followedAt(e.feed) - DAY

    /** The ids in the Queue, first to play first. */
    fun line(): List<String> = Sync.get(LINE)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    /** The Queue: the episodes to hear next, first to play first. */
    fun queued(): List<Episode> = line().mapNotNull { find(it) }.filter { !isPlayed(it.id) }

    /** The followed shows' episodes still to hear that aren't in the Queue, newest first. */
    fun unplayed(): List<Episode> {
        val queued = line().toSet()
        return mine().filter { it.id !in queued && !isPlayed(it.id) }.sortedByDescending { it.published }
    }

    /** For each followed show: how many of its episodes are in the Queue, and how many are unplayed in all. */
    fun counts(): Map<String, Pair<Int, Int>> {
        val queued = line().toSet()
        return followed().associate { s ->
            val left = episodes[s.feed].orEmpty().filter { !isPlayed(it.id) }
            s.feed to (left.count { it.id in queued } to left.size)
        }
    }

    /** [shows] with the most unplayed episodes first, going by [counts]; those with as many are A to Z. */
    fun mostUnplayed(shows: List<Show>, counts: Map<String, Pair<Int, Int>>): List<Show> =
        shows.sortedWith(
            compareByDescending<Show> { counts[it.feed]?.second ?: 0 }.thenBy { Library.sortName(it.title) }
        )

    fun order(): String = Sync.get(ORDER) ?: OLDEST

    /** Puts the Queue in [order], with only the episode playing kept in front. */
    fun order(order: String) {
        Sync.putAll(mapOf(ORDER to order, FIRST to line().filter { isPlaying(it) }.joinToString("\n")))
        keepLine(line())
    }

    private fun isPlaying(id: String) = Playing.currentId == "pod:$id"

    /** Those put in front by hand (played, or Play next), which stay in front of the order. */
    private fun first(): List<String> = Sync.get(FIRST)?.split('\n').orEmpty()

    /** Keeps [ids] as the Queue, in its order, and what is lined up in the player with it. */
    private fun keepLine(ids: List<String>) {
        Sync.put(LINE, arrange(ids.distinct()).joinToString("\n"))
        touches++
        Playing.followQueue()
    }

    private fun arrange(ids: List<String>): List<String> {
        val order = order()
        if (order == OWN) return ids
        val front = first().toSet()
        val (ahead, rest) = ids.partition { it in front }
        val out = { id: String -> find(id)?.published ?: 0L }
        return ahead + if (order == NEWEST) rest.sortedByDescending(out) else rest.sortedBy(out)
    }

    /** Episodes just out join the Queue, but for any played or taken off it on another device. */
    private fun join(list: List<Episode>) {
        val ids =
            list
                .filter { !isPlayed(it.id) && Sync.get(PREFIX + "out:" + it.id) != "1" }
                .sortedBy { it.published }
                .map { it.id }
        if (ids.isNotEmpty()) keepLine(line() + ids)
    }

    /**
     * Adds episodes to the Queue by hand, each to its place in the order, or with [next] straight after the one
     * playing. Played ones are to be heard again, so they count as unplayed.
     */
    fun addToQueue(ids: List<String>, next: Boolean = false) {
        if (ids.isEmpty()) return
        val these = ids.toSet()
        val changes = HashMap<String, String>()
        for (id in these) {
            changes[PREFIX + "done:" + id] = ""
            changes[PREFIX + "out:" + id] = ""
        }
        val rest = line().filter { it !in these }
        val playing = rest.filter { isPlaying(it) }
        if (next) changes[FIRST] = (playing + ids + first().filter { it in rest && it !in playing }).joinToString("\n")
        Sync.putAll(changes)
        keepLine(if (next) playing + ids + rest.filter { it !in playing } else rest + ids)
    }

    /** Puts [id] at the very front: it is about to play. */
    fun playFirst(id: String) {
        val rest = line().filter { it != id }
        Sync.putAll(
            mapOf(
                PREFIX + "done:" + id to "",
                PREFIX + "out:" + id to "",
                FIRST to (listOf(id) + first().filter { it in rest }).joinToString("\n"),
            )
        )
        keepLine(listOf(id) + rest)
    }

    /** Takes episodes off the Queue, back to Unplayed. */
    fun takeOffQueue(ids: Collection<String>) {
        val these = ids.toSet()
        val now = line()
        if (now.none { it in these }) return
        Sync.putAll(these.associate { PREFIX + "out:" + it to "1" })
        keepLine(now.filter { it !in these })
    }

    /** The Queue as it was dragged into, which is its order from then on. */
    fun ownOrder(ids: List<String>) {
        Sync.put(ORDER, OWN)
        keepLine(ids)
    }

    /**
     * Once only: puts the episodes already here in their places, as if each had been dealt with as it came out. Those
     * being listened to go first, then every unplayed one out since its show was followed.
     */
    fun sortIn() {
        val done = PREFIX + "sorted"
        if (Sync.get(done) == "1" || followed().isEmpty()) return
        val month = System.currentTimeMillis() - 30 * DAY
        val started = inProgress().filter { lastHeard(it.id) > month }.take(5).map { it.id }
        val since =
            mine()
                .filter {
                    it.published > 0 &&
                        isNew(it) &&
                        autoQueue(it.feed) &&
                        !isPlayed(it.id) &&
                        Sync.get(PREFIX + "out:" + it.id) != "1"
                }
                .map { it.id }
        Sync.putAll(mapOf(done to "1", FIRST to started.joinToString("\n")))
        keepLine(started + line() + since)
    }

    /** How episodes were before a change, so it can be undone. */
    class Was internal constructor(internal val values: Map<String, String>, internal val places: Map<String, Long>)

    fun was(ids: Collection<String>): Was {
        val keys = ids.flatMap { listOf("done:", "pos:", "out:").map { k -> PREFIX + k + it } } + LINE + FIRST + ORDER
        return Was(keys.associateWith { Sync.get(it).orEmpty() }, ids.associateWith { position(it) })
    }

    fun putBack(was: Was) {
        val edit = positions().edit()
        for ((id, ms) in was.places) edit.putLong(id, ms)
        edit.apply()
        Sync.putAll(was.values)
        touches++
        Playing.followQueue()
    }

    /** Whether [list] ("unplayed", "downloads", a show's) is kept oldest first; newest first until changed. */
    fun oldestFirst(list: String): Boolean = prefs().getBoolean("oldest.$list", false)

    fun oldestFirst(list: String, on: Boolean) {
        prefs().edit().putBoolean("oldest.$list", on).apply()
        touches++
    }

    /** Whether an episode has been swiped yet: the lists say how until then. */
    fun hasSwiped(): Boolean = prefs().getBoolean("hasSwiped", false)

    fun hasSwiped(yes: Boolean) {
        if (hasSwiped() == yes) return
        prefs().edit().putBoolean("hasSwiped", yes).apply()
        touches++
    }

    /** Whether the shows are a list, not small pictures. */
    fun showsAsList(): Boolean = prefs().getBoolean("showsAsList", false)

    fun showsAsList(on: Boolean) {
        prefs().edit().putBoolean("showsAsList", on).apply()
        touches++
    }

    // Chapters and words ------------------------------------------------------------------------

    private val chapterCache = HashMap<String, List<Chapter>>()
    private val wordsCache = HashMap<String, List<Line>>()

    /** The episode's chapters from the show's chapters file (JSON). Off the main thread; empty when there are none. */
    fun chaptersOf(e: Episode): List<Chapter> {
        val url = e.chapters ?: return emptyList()
        chapterCache[url]?.let {
            return it
        }
        val list = runCatching {
            val o =
                JsonParser.parseString(http.newCall(request(url, e.feed)).execute().use { it.body.string() })
                    .asJsonObject
            o.getAsJsonArray("chapters")
                .mapNotNull { c ->
                    val j = c.asJsonObject
                    if (j.get("toc")?.takeIf { it.isJsonPrimitive }?.asBoolean == false) return@mapNotNull null
                    val start = j.get("startTime")?.asDouble ?: return@mapNotNull null
                    Chapter(
                        (start * 1000).toLong(),
                        j.get("title")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().ifEmpty { "Chapter" },
                    )
                }
                .sortedBy { it.startMs }
        }
            .getOrDefault(emptyList())
        chapterCache[url] = list
        return list
    }

    /** The episode's words, line by line with their times (WebVTT, SubRip or JSON). Off the main thread. */
    fun wordsOf(e: Episode): List<Line> {
        val url = e.transcript ?: return emptyList()
        wordsCache[url]?.let {
            return it
        }
        // Kept on the phone before: no need to fetch again.
        runCatching { wordsFile(e.id).takeIf { it.exists() }?.readText()?.substringAfter('\n') }
            .getOrNull()
            ?.let { kept ->
                val list = parseWords(kept)
                if (list.isNotEmpty()) {
                    wordsCache[url] = list
                    heard[e.id] = list
                    return list
                }
            }
        val text = runCatching {
            http.newCall(request(url, e.feed)).execute().use { it.body.string() }
        }
            .getOrDefault("")
        val list = parseWords(text)
        wordsCache[url] = list
        // Kept, so the words can be searched and needn't be fetched again.
        if (list.isNotEmpty()) {
            heard[e.id] = list
            runCatching { wordsFile(e.id).writeText(e.id + "\n" + text) }
        }
        return list
    }

    /** Reads WebVTT or SubRip cues, or a Podcasting 2.0 JSON transcript; plain text comes back as one line. */
    fun parseWords(text: String): List<Line> {
        val t = text.trim()
        if (t.isEmpty()) return emptyList()
        if (t.startsWith("{"))
            return runCatching {
                    JsonParser.parseString(t).asJsonObject.getAsJsonArray("segments").map { s ->
                        val o = s.asJsonObject
                        val sp = o.get("speaker")?.takeIf { it.isJsonPrimitive }?.asString
                        Line(
                            (o.get("startTime").asDouble * 1000).toLong(),
                            (o.get("endTime").asDouble * 1000).toLong(),
                            (if (sp.isNullOrBlank()) "" else "$sp: ") + o.get("body").asString,
                        )
                    }
                }
                .getOrDefault(emptyList())
        val time =
            Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})[.,](\\d{3})\\s*-->\\s*(?:(\\d+):)?(\\d{1,2}):(\\d{2})[.,](\\d{3})")
        fun ms(h: String, m: String, s: String, f: String) =
            ((h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + s.toLong()) * 1000 + f.toLong()
        val out = ArrayList<Line>()
        val blocks = t.replace("\r", "").split(Regex("\n\\s*\n"))
        for (b in blocks) {
            val lines = b.lines()
            val at = lines.indexOfFirst { time.containsMatchIn(it) }
            if (at < 0) continue
            val g = time.find(lines[at])!!.groupValues
            val words = lines.drop(at + 1).joinToString(" ").replace(Regex("<[^>]*>"), "").trim()
            if (words.isNotEmpty()) out += Line(ms(g[1], g[2], g[3], g[4]), ms(g[5], g[6], g[7], g[8]), words)
        }
        return if (out.isEmpty()) listOf(Line(0, Long.MAX_VALUE, plain(t))) else out
    }

    /** Checks for new episodes when it hasn't been done for a while. */
    fun refreshIfStale(): Boolean = System.currentTimeMillis() - prefs().getLong("refreshedAt", 0) > 30 * 60_000L

    // Moving from another podcast app --------------------------------------------------------

    /**
     * The shows' web addresses in a file from another podcast app: the usual OPML export (every podcast app can make
     * one), or failing that any web addresses in the file, one per show.
     */
    fun feedsInFile(text: String): List<String> {
        val found = LinkedHashSet<String>()
        runCatching {
            val p = Xml.newPullParser()
            p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            p.setInput(text.reader())
            var event = p.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && p.name.equals("outline", ignoreCase = true)) {
                    (p.getAttributeValue(null, "xmlUrl")
                            ?: p.getAttributeValue(null, "xmlurl")
                            ?: p.getAttributeValue(null, "url"))
                        ?.trim()
                        ?.takeIf { it.startsWith("http", ignoreCase = true) }
                        ?.let { found += it }
                }
                event = p.next()
            }
        }
        if (found.isEmpty())
            Regex("https?://[^\\s\"'<>]+").findAll(text).forEach { found += it.value.trimEnd('.', ',', ')') }
        return found.toList()
    }

    /** Where bringing shows in from a file has got to ("12 of 40 added"), or "" when not doing it. */
    var importing by mutableStateOf("")
        private set

    /**
     * Follows each show in [feeds] not followed already. Off the main thread. Gives how many came in, and how many
     * couldn't.
     */
    fun importFeeds(feeds: List<String>): Pair<Int, Int> {
        var added = 0
        var failed = 0
        val todo = feeds.filter { !isFollowed(it) }
        try {
            todo.forEachIndexed { i, feed ->
                importing = "Adding " + (i + 1) + " of " + todo.size + "…"
                if (runCatching { follow(feed) }.isSuccess) added++ else failed++
            }
        } finally {
            importing = ""
        }
        return added to failed
    }

    /** Your shows as an OPML file, which any other podcast app can bring in. */
    fun opml(): String {
        fun esc(t: String) = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        val lines =
            followed().joinToString("\n") { s ->
                "    <outline type=\"rss\" text=\"" +
                    esc(s.title) +
                    "\" title=\"" +
                    esc(s.title) +
                    "\" xmlUrl=\"" +
                    esc(s.feed) +
                    "\" />"
            }
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"2.0\">\n  <head><title>KueSounds podcasts</title></head>\n  <body>\n" +
            lines +
            "\n  </body>\n</opml>\n"
    }

    // Finding shows ----------------------------------------------------------------------------

    /** Searches Apple's free podcast directory. Off the main thread. */
    fun search(term: String): List<Found> {
        val url =
            "https://itunes.apple.com/search?media=podcast&entity=podcast&limit=40&term=" +
                URLEncoder.encode(term.trim(), "UTF-8")
        return parseFound(get(url))
    }

    /** The most listened-to shows in the UK this week, from Apple's charts. Off the main thread. */
    fun top(): List<Found> {
        val chart =
            JsonParser.parseString(get("https://rss.applemarketingtools.com/api/v2/gb/podcasts/top/50/podcasts.json"))
                .asJsonObject
        val ids =
            chart.getAsJsonObject("feed").getAsJsonArray("results").mapNotNull { it.asJsonObject.get("id")?.asString }
        if (ids.isEmpty()) return emptyList()
        val found = parseFound(get("https://itunes.apple.com/lookup?entity=podcast&id=" + ids.joinToString(",")))
        // In the chart's order.
        return found
    }

    private fun parseFound(json: String): List<Found> =
        JsonParser.parseString(json).asJsonObject.getAsJsonArray("results").mapNotNull { e ->
            val o = e.asJsonObject
            val feed = o.get("feedUrl")?.takeIf { !it.isJsonNull }?.asString ?: return@mapNotNull null
            Found(
                o.get("collectionName")?.asString.orEmpty(),
                o.get("artistName")?.asString.orEmpty(),
                feed,
                (o.get("artworkUrl600") ?: o.get("artworkUrl100"))?.asString.orEmpty(),
                o.get("primaryGenreName")?.asString.orEmpty(),
            )
        }

    /**
     * A request for [url]. A private feed's address may carry its name and password ("https://name:password@host/...");
     * they are sent the way private feeds ask for them (Basic sign-in), and also for the episodes on the same site.
     */
    fun request(url: String, feed: String = url): Request {
        // An episode kept in OneDrive: its short-lived link.
        if (url.contains(Odr.PLAY_HOST))
            return Request.Builder()
                .url(Odr.linkFor("odr:" + Uri.parse(url).lastPathSegment.orEmpty()))
                .header("User-Agent", "KueSounds/1.0 (Android podcast player)")
                .build()
        // An episode kept in Dropbox: its short-lived link.
        if (url.contains(Dbx.PLAY_HOST))
            return Request.Builder()
                .url(Dbx.linkFor("dbx:" + url.substringAfterLast('/')))
                .header("User-Agent", "KueSounds/1.0 (Android podcast player)")
                .build()
        val b = Request.Builder().url(url).header("User-Agent", "KueSounds/1.0 (Android podcast player)")
        // An episode kept in a WebDAV account: its name and password.
        if (feed.startsWith(DAV_FEED))
            Dav.signInFor(url)?.let {
                b.header("Authorization", it)
                return b.build()
            }
        // An episode kept in a Google Drive: that account's pass, never a podcast site's.
        if (url.startsWith(Drive.API)) {
            val id = url.removePrefix(Drive.API + "/").substringBefore('?')
            b.header("Authorization", "Bearer " + Google.tokenForBlocking(id).orEmpty())
            return b.build()
        }
        val f = runCatching { URI(feed) }.getOrNull()
        val u = runCatching { URI(url) }.getOrNull()
        val info = (u?.rawUserInfo ?: f?.takeIf { it.host == u?.host }?.rawUserInfo)
        if (!info.isNullOrEmpty()) {
            val plain = URLDecoder.decode(info, "UTF-8")
            b.header(
                "Authorization",
                Credentials.basic(plain.substringBefore(':'), plain.substringAfter(':', "")),
            )
        }
        return b.build()
    }

    private fun get(url: String): String {
        val req = request(url)
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP " + r.code)
            return r.body.string()
        }
    }

    // Reading a feed ---------------------------------------------------------------------------

    /** Reads the show and its episodes, newest first, from its RSS feed. Off the main thread. */
    fun read(feed: String): Pair<Show, List<Episode>> = parse(feed, get(feed))

    fun parse(feed: String, xml: String): Pair<Show, List<Episode>> {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(xml.reader())
        var title = ""
        var author = ""
        var about = ""
        var art = ""
        var link = ""
        val eps = ArrayList<Episode>()
        var inItem = false
        var inImage = false
        // The episode being read.
        var eTitle = ""
        var eGuid = ""
        var eUrl = ""
        var eDate = 0L
        var eDur = 0L
        var eAbout = ""
        var eArt = ""
        var eBytes = 0L
        var eChapters = ""
        var eWords = ""
        var eWordsRank = 0
        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                val name = p.name.lowercase(Locale.ROOT)
                when {
                    name == "item" -> {
                        inItem = true
                        eTitle = ""
                        eGuid = ""
                        eUrl = ""
                        eDate = 0L
                        eDur = 0L
                        eAbout = ""
                        eArt = ""
                        eBytes = 0L
                        eChapters = ""
                        eWords = ""
                        eWordsRank = 0
                    }
                    name == "podcast:chapters" && inItem -> eChapters = p.getAttributeValue(null, "url").orEmpty()
                    // Several kinds may be given; timed ones (WebVTT, SubRip, JSON) are taken before plain text.
                    name == "podcast:transcript" && inItem -> {
                        val type = p.getAttributeValue(null, "type").orEmpty().lowercase(Locale.ROOT)
                        val rank =
                            when {
                                "vtt" in type -> 4
                                "srt" in type || "subrip" in type -> 3
                                "json" in type -> 2
                                else -> 1
                            }
                        val url = p.getAttributeValue(null, "url").orEmpty()
                        if (url.isNotEmpty() && rank > eWordsRank) {
                            eWords = url
                            eWordsRank = rank
                        }
                    }
                    name == "image" && !inItem && p.getAttributeValue(null, "href") == null -> inImage = true
                    name == "enclosure" && inItem -> {
                        eUrl = p.getAttributeValue(null, "url").orEmpty()
                        eBytes = p.getAttributeValue(null, "length")?.toLongOrNull() ?: 0L
                    }
                    name == "itunes:image" ->
                        p.getAttributeValue(null, "href")?.let {
                            if (inItem) eArt = it else if (art.isEmpty()) art = it
                        }
                    else -> {
                        val text = runCatching { p.nextText() }.getOrDefault("").trim()
                        if (inItem)
                            when (name) {
                                "title" -> eTitle = text
                                "guid" -> eGuid = text
                                "pubdate" -> eDate = date(text)
                                "itunes:duration" -> eDur = duration(text)
                                "description",
                                "itunes:summary",
                                "content:encoded" -> if (text.length > eAbout.length) eAbout = text
                            }
                        else
                            when (name) {
                                "title" -> if (title.isEmpty() && !inImage) title = text
                                "url" -> if (inImage && art.isEmpty()) art = text
                                "itunes:author" -> if (author.isEmpty()) author = text
                                "description",
                                "itunes:summary" -> if (text.length > about.length) about = text
                                "link" -> if (link.isEmpty() && !inImage) link = text
                            }
                    }
                }
            } else if (event == XmlPullParser.END_TAG) {
                val name = p.name.lowercase(Locale.ROOT)
                if (name == "image") inImage = false
                if (name == "item") {
                    inItem = false
                    if (eUrl.isNotEmpty()) {
                        val key = eGuid.ifEmpty { eUrl }
                        eps +=
                            Episode(
                                hash(feed + "\n" + key),
                                feed,
                                eTitle.ifEmpty { "Episode" },
                                eUrl,
                                eDate,
                                eDur,
                                plain(eAbout),
                                safeArt(eArt),
                                eBytes,
                                eChapters.ifEmpty { null },
                                eWords.ifEmpty { null },
                            )
                    }
                }
            }
            event = p.next()
        }
        val show = Show(feed, title.ifEmpty { feed }, author, safeArt(art), plain(about), link)
        return show to eps.sortedByDescending { it.published }
    }

    /** A picture's address made https: Android blocks plain http. */
    internal fun safeArt(url: String): String =
        if (url.startsWith("http://", ignoreCase = true)) "https://" + url.substring(7) else url

    /** An episode's date, in any of the ways feeds write it. */
    private fun date(text: String): Long {
        val t = text.trim()
        for (f in
            listOf(
                "EEE, dd MMM yyyy HH:mm:ss Z",
                "EEE, d MMM yyyy HH:mm:ss Z",
                "EEE, dd MMM yyyy HH:mm:ss zzz",
                "EEE, d MMM yyyy HH:mm zzz",
                "dd MMM yyyy HH:mm:ss Z",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
            )) {
            runCatching { SimpleDateFormat(f, Locale.ENGLISH).parse(t)?.time }
                .getOrNull()
                ?.let {
                    return it
                }
        }
        return 0L
    }

    /** "1:02:03", "62:03" or "3723", as seconds. */
    fun duration(text: String): Long {
        val parts = text.trim().split(':').map { it.trim().toDoubleOrNull() ?: return 0L }
        return parts.fold(0.0) { acc, v -> acc * 60 + v }.toLong()
    }

    /** A description with its web formatting taken out, for plain reading. */
    fun plain(html: String): String {
        if (html.isBlank()) return ""
        val s = html.replace(Regex("(?i)<br\\s*/?>|</p>|</li>"), "\n").replace(Regex("<[^>]+>"), "")
        return HtmlCompat.fromHtml(
                s.replace("\n", "<br>"),
                HtmlCompat.FROM_HTML_MODE_LEGACY,
            )
            .toString()
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    // Listening --------------------------------------------------------------------------------

    /** Every episode by its id, made afresh when the episodes change. */
    private class Index(val of: Map<String, List<Episode>>, val byId: Map<String, Episode>)

    @Volatile private var index: Index? = null

    fun find(id: String): Episode? {
        val now = episodes
        val made =
            index?.takeIf { it.of === now }
                ?: Index(now, now.values.flatten().associateBy { it.id }).also { index = it }
        return made.byId[id]
    }

    fun showOf(e: Episode): Show? = shows.firstOrNull { it.feed == e.feed }

    /** Where [id] was got to, in ms: on this device, or the later of this and the Drive's. */
    fun position(id: String): Long {
        val here = positions().getLong(id, 0L)
        val there = Sync.get(PREFIX + "pos:" + id)?.toLongOrNull() ?: 0L
        return maxOf(here, there)
    }

    /** Keeps where [id] has got to. [share] also puts it in the Drive's file (done on pause and every few minutes). */
    fun keepPosition(id: String, ms: Long, share: Boolean) {
        positions().edit().putLong(id, ms).apply()
        if (share) Sync.put(PREFIX + "pos:" + id, ms.toString())
        touches++
    }

    fun isPlayed(id: String): Boolean = Sync.get(PREFIX + "done:" + id) == "1"

    fun setPlayed(id: String, played: Boolean) = setPlayed(listOf(id), played)

    /**
     * Marks episodes played or not. Played ones leave the Queue and start from the beginning if played again; their
     * downloads go too, unless [tidy] is off (while it can still be undone).
     */
    fun setPlayed(ids: Collection<String>, played: Boolean, tidy: Boolean = true) {
        if (ids.isEmpty()) return
        val changes = HashMap<String, String>()
        val places = positions().edit()
        for (id in ids) {
            changes[PREFIX + "done:" + id] = if (played) "1" else ""
            if (played && position(id) > 0) {
                places.putLong(id, 0L)
                changes[PREFIX + "pos:" + id] = "0"
            }
        }
        places.apply()
        Sync.putAll(changes)
        if (played) {
            val these = ids.toSet()
            val now = line()
            if (now.any { it in these }) keepLine(now.filter { it !in these })
        }
        touches++
        if (played && tidy) tidyPlayed(ids)
    }

    /** Takes the downloads of those of [ids] that are played off the phone, when that is on. */
    fun tidyPlayed(ids: Collection<String>) {
        if (autoRemove()) for (id in ids) if (id in saved && isPlayed(id)) find(id)?.let { remove(it) }
    }

    fun speed(): Float = prefs().getFloat("speed", 1f)

    fun speed(value: Float) = prefs().edit().putFloat("speed", value).apply()

    fun autoRemove(): Boolean = prefs().getBoolean("autoRemove", true)

    fun autoRemove(value: Boolean) {
        prefs().edit().putBoolean("autoRemove", value).apply()
        touches++
    }

    /** "45 min", "1 hr 5 min left" and so on. */
    fun lengthWords(e: Episode): String {
        val total = e.durationSec * 1000
        val at = position(e.id)
        return when {
            isPlayed(e.id) -> "Played"
            at > 0 && total > 0 -> minutes(total - at) + " left"
            total > 0 -> minutes(total)
            else -> ""
        }
    }

    fun minutes(ms: Long): String {
        val m = ((ms + 30_000) / 60_000).toInt()
        return if (m >= 60) (m / 60).toString() + " hr " + (if (m % 60 > 0) (m % 60).toString() + " min" else "")
        else "$m min"
    }

    /** "19 Dec", with the year when it isn't this one. */
    fun dateWords(ms: Long): String {
        if (ms == 0L) return ""
        val year = SimpleDateFormat("yyyy", Locale.UK)
        val now = year.format(Date()) == year.format(Date(ms))
        return SimpleDateFormat(if (now) "d MMM" else "d MMM yyyy", Locale.UK).format(Date(ms))
    }

    /** Episodes started but not finished, the most recently listened first. */
    fun inProgress(): List<Episode> {
        val followedFeeds = followed().map { it.feed }.toSet()
        return episodes
            .filterKeys { it in followedFeeds }
            .values
            .flatten()
            .filter { position(it.id) > 0 && !isPlayed(it.id) }
            .sortedByDescending { Sync.entries[PREFIX + "pos:" + it.id]?.at ?: 0L }
    }

    /** When an episode was last listened to (0: never), so it can sit among songs and books by time. */
    fun lastHeard(id: String): Long = Sync.entries[PREFIX + "pos:" + id]?.at ?: 0L

    /**
     * The shows listened to most, the most first, worked out from the episodes finished and how far the others have
     * got, so what was heard before today counts too.
     */
    fun topShows(): List<String> {
        val done = HashMap<String, Long>()
        val got = HashMap<String, Long>()
        // What is kept on this phone, and not yet shared, as well as what is shared.
        if (::app.isInitialized) for ((k, v) in positions().all) (v as? Long)?.takeIf { it > 0 }?.let { got[k] = it }
        for ((k, v) in Sync.entries) {
            if (k.startsWith(PREFIX + "done:") && v.value == "1") done[k.removePrefix(PREFIX + "done:")] = v.at
            else if (k.startsWith(PREFIX + "pos:"))
                v.value
                    .toLongOrNull()
                    ?.takeIf { it > 0 }
                    ?.let { got.merge(k.removePrefix(PREFIX + "pos:"), it, ::maxOf) }
        }
        return rank(episodes, done, got)
    }

    /**
     * [list]'s shows by time listened: each episode finished ([done], with when) for its whole length, each started one
     * for as far as it has [got]. Episodes of a show ticked off within a minute of each other were marked as played,
     * not listened to ("Mark all as played"), and don't count. Shows never listened to are left out.
     */
    internal fun rank(list: Map<String, List<Episode>>, done: Map<String, Long>, got: Map<String, Long>): List<String> =
        list
            .mapValues { (_, eps) ->
                val times = eps.mapNotNull { done[it.id] }.sorted()
                eps.sumOf { e ->
                    val at = done[e.id]
                    if (at != null) {
                        val i = times.binarySearch(at)
                        val together =
                            (i > 0 && at - times[i - 1] < 60_000) ||
                                (i in 0 until times.size - 1 && times[i + 1] - at < 60_000)
                        // A feed that doesn't give lengths: half an hour, so the show still counts.
                        if (together) 0L else (if (e.durationSec > 0) e.durationSec * 1000 else 1_800_000L)
                    } else got[e.id] ?: 0L
                }
            }
            .filterValues { it > 0 }
            .entries
            .sortedByDescending { it.value }
            .map { it.key }

    /** The newest episodes of every followed show, newest first. */
    fun latest(limit: Int = 60): List<Episode> {
        val followedFeeds = followed().map { it.feed }.toSet()
        return episodes
            .filterKeys { it in followedFeeds }
            .values
            .flatten()
            .sortedByDescending { it.published }
            .take(limit)
    }

    // Saving on the phone ----------------------------------------------------------------------

    private fun ending(url: String): String =
        url.substringBefore('?').substringAfterLast('.', "mp3").take(4).lowercase(Locale.ROOT).ifEmpty { "mp3" }

    fun fileFor(e: Episode): File? =
        if (e.id in saved)
            folder.listFiles()?.firstOrNull { it.nameWithoutExtension == e.id && !it.name.endsWith(".part") }
        else null

    /** Downloads run two at a time; the rest wait their turn. */
    private val savers = Executors.newFixedThreadPool(2)

    /** Downloads called off while they waited or ran. */
    private val calledOff = ConcurrentHashMap.newKeySet<String>()

    /** How far each download has got: [WAITING] until its turn comes. */
    const val WAITING = -1

    @Synchronized
    private fun progress(id: String, percent: Int?) {
        saving = if (percent == null) saving - id else saving + (id to percent)
    }

    @Synchronized
    private fun nowSaved(id: String, on: Boolean) {
        saved = if (on) saved + id else saved - id
    }

    /**
     * Downloads an episode to the phone. Asked for by hand ([share]), it is downloaded on your other devices too. Away
     * from Wi-Fi with Downloads only on Wi-Fi chosen, it waits and downloads once on Wi-Fi.
     */
    fun save(e: Episode, share: Boolean = true) = save(listOf(e), share)

    /** The same for several. False when they wait for Wi-Fi. */
    fun save(list: List<Episode>, share: Boolean = true): Boolean {
        val todo = list.filter { it.id !in saved && it.id !in saving }
        if (todo.isEmpty()) return true
        if (share) runCatching { Sync.putAll(todo.associate { PREFIX + "dl:" + it.id to "1" }) }
        if (!KeepUp.mayDownload(app)) {
            problem =
                "Waiting for Wi-Fi: " +
                    (if (todo.size == 1) "\"" + todo[0].title + "\" downloads" else "${todo.size} episodes download") +
                    " when you're on Wi-Fi."
            return false
        }
        for (e in todo) {
            calledOff -= e.id
            progress(e.id, WAITING)
            savers.execute { fetch(e) }
        }
        return true
    }

    private fun fetch(e: Episode) {
        val part = File(folder, e.id + ".part")
        try {
            if (e.id in calledOff) return
            progress(e.id, 0)
            http.newCall(request(e.url, e.feed)).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP " + r.code)
                val total = r.body.contentLength().takeIf { it > 0 } ?: e.bytes
                var got = 0L
                var shown = -1
                r.body.byteStream().use { input ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (e.id !in calledOff) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            got += n
                            val pct = if (total > 0) (got * 100 / total).toInt().coerceIn(0, 99) else 0
                            if (pct != shown) {
                                shown = pct
                                progress(e.id, pct)
                            }
                        }
                    }
                }
            }
            if (e.id in calledOff) {
                part.delete()
                return
            }
            val kept = File(folder, e.id + "." + ending(e.url))
            part.renameTo(kept)
            // Light downloads, when chosen: the pictures inside come out of the phone's copy; the sound stays as it is.
            Shrink.withoutPictures(kept)
            nowSaved(e.id, true)
        } catch (x: Exception) {
            part.delete()
            problem = "\"" + e.title + "\" couldn't be saved: " + (x.message ?: "the connection dropped")
        } finally {
            progress(e.id, null)
        }
    }

    /** Takes a download off the phone, or calls it off if it hasn't finished. */
    fun remove(e: Episode, share: Boolean = true) {
        if (share && Sync.get(PREFIX + "dl:" + e.id) != null) runCatching { Sync.put(PREFIX + "dl:" + e.id, "") }
        if (e.id in saving) calledOff += e.id
        folder
            .listFiles()
            ?.filter { it.nameWithoutExtension == e.id && it.extension != "part" }
            ?.forEach { it.delete() }
        nowSaved(e.id, false)
    }
}
