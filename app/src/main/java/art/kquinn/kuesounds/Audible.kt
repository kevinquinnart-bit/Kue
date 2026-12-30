// v2026.12.30
package art.kquinn.kuesounds

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import com.google.gson.Gson
import java.io.File
import java.net.URLDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request

/**
 * Android's way to let an app work another app's player: allowed by hand, on the phone's own page. It is set (in the
 * manifest) to be given no notifications at all, and it looks at none.
 */
class AudibleEar : NotificationListenerService() {
    override fun onListenerConnected() = Audible.hearSessions(this)
}

/**
 * Audible's audiobooks among KueSounds' own. They are locked to Audible, so Audible plays them and KueSounds works it:
 * which book, play, pause, back and on. It asks Audible for its list of books the way a car or a watch does; when
 * Audible keeps that to itself, the books are those played while KueSounds could hear, and those shared with it.
 */
object Audible {
    const val APP = "com.audible.application"

    /**
     * One of its books. [id]: what Audible knows it by, "" when it hasn't said; [own]: from Audible's own list; [link]:
     * its page at Audible; [share]: how much of it is heard; [at]: when it was last played from here.
     */
    data class Book(
        val title: String,
        val author: String = "",
        val id: String = "",
        val own: Boolean = false,
        val link: String = "",
        val cover: String = "",
        val share: Float = 0f,
        val at: Long = 0L,
    ) {
        val key: String
            get() = Catalogue.compact(title)
    }

    /** What Audible is playing, or was. [atMs] is where it was at [seen] on the phone's clock; [can]: what it takes. */
    data class Now(
        val title: String,
        val author: String = "",
        val chapter: String = "",
        val lengthMs: Long = 0L,
        val atMs: Long = 0L,
        val seen: Long = 0L,
        val speed: Float = 1f,
        val playing: Boolean = false,
        val waiting: Boolean = false,
        val can: Long = 0L,
    ) {
        fun positionMs(clock: Long = SystemClock.elapsedRealtime()): Long {
            val on = if (playing && seen > 0) ((clock - seen) * speed).toLong().coerceAtLeast(0L) else 0L
            return (atMs + on).coerceIn(0L, if (lengthMs > 0) lengthMs else Long.MAX_VALUE)
        }
    }

    /** How KueSounds stands with it: not asked yet, asking, let in, or told no. */
    enum class Door {
        UNTRIED,
        ASKING,
        OPEN,
        SHUT,
    }

    var books by mutableStateOf<List<Book>>(emptyList())
        private set

    var now by mutableStateOf<Now?>(null)
        private set

    var door by mutableStateOf(Door.UNTRIED)
        private set

    /** The book Audible was asked to play and didn't. */
    var stuck by mutableStateOf<Book?>(null)
        private set

    /** Goes up when Audible's player comes or goes, so the page shows what can be done. */
    var heard by mutableStateOf(false)
        private set

    private lateinit var app: Context
    private val gson = Gson()
    private val main = Handler(Looper.getMainLooper())
    private val behind = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var browser: MediaBrowser? = null
    internal var controller: MediaController? = null
        private set

    private var listening = false

    /** What was allowed when Audible last said no, and when that was. */
    private var toldNo = false
    private var toldAt = 0L
    private val after = ArrayList<() -> Unit>()

    private class Saved(val books: List<Book> = emptyList())

    private fun file() = File(app.filesDir, "audible.json")

    private fun covers() = File(app.filesDir, "audible").apply { mkdirs() }

    private fun prefs() = app.getSharedPreferences("audible", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        runCatching { books = gson.fromJson(file().readText(), Saved::class.java).books.orEmpty() }
    }

    /** Whether Audible has been opened here once, so Books asks it for its books by itself from then on. */
    val on: Boolean
        get() = ::app.isInitialized && prefs().getBoolean("on", false)

    fun here(context: Context): Boolean = context.packageManager.getLaunchIntentForPackage(APP) != null

    /** Whether Android lets KueSounds work other apps' players. */
    fun allowed(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    /** The phone's page where that is allowed. */
    fun ask(context: Context) {
        val own = ComponentName(context, AudibleEar::class.java)
        val one =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, own.flattenToString())
            else null
        for (i in listOfNotNull(one, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)))
            if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }

    private fun note(words: String) = Scanner.note("audible: $words")

    // Its books

    private fun keep(list: List<Book>) {
        if (list == books) return
        books = list
        runCatching { file().writeText(gson.toJson(Saved(list))) }
    }

    /** Whether two names are one book's: the same, or one of them with its subtitle left off. */
    internal fun same(a: String, b: String): Boolean {
        val (x, y) = Catalogue.compact(a) to Catalogue.compact(b)
        if (x.isEmpty() || y.isEmpty()) return false
        return x == y || (minOf(x.length, y.length) >= 6 && (x.startsWith(y) || y.startsWith(x)))
    }

    /** [new] put in [list]: a book there already is given what it lacked, and keeps when it was played. */
    internal fun with(list: List<Book>, new: Book): List<Book> {
        val byId = list.indexOfFirst { it.id.isNotEmpty() && it.id == new.id }
        val i = if (byId >= 0) byId else list.indexOfFirst { same(it.title, new.title) }
        if (i < 0) return list + new
        val was = list[i]
        val one =
            was.copy(
                title = if (new.own) new.title else was.title,
                author = was.author.ifBlank { new.author },
                id = new.id.ifEmpty { was.id },
                own = was.own || new.own,
                link = was.link.ifEmpty { new.link },
                cover = was.cover.ifEmpty { new.cover },
                share = if (new.own) new.share else was.share,
                at = maxOf(was.at, new.at),
            )
        return list.toMutableList().also { it[i] = one }
    }

    /** Audible's own list, just read: those of it that have gone from there go from here too. */
    internal fun withList(list: List<Book>, own: List<Book>): List<Book> {
        if (own.isEmpty()) return list
        val ids = own.map { it.id }.toSet()
        return own.fold(list.filter { !it.own || it.id in ids }) { l, b -> with(l, b) }
    }

    fun takeOff(b: Book) = keep(books.filter { it.key != b.key })

    /** Covers for those without one, from the book catalogues the rest of Books asks. */
    private fun findCovers() {
        val bare = books.filter { it.cover.isEmpty() && it.key !in asked }
        if (bare.isEmpty()) return
        asked += bare.map { it.key }
        behind.launch {
            for (b in bare) {
                val asked = Books.Book("audible:" + b.key, b.title, b.author, "audio", "", from = "Audible")
                val found = runCatching { Books.lookUp(asked) }.getOrNull()?.cover.orEmpty()
                if (found.isNotEmpty()) withContext(Dispatchers.Main) { cover(b.key, found) }
            }
        }
    }

    private val asked = HashSet<String>()

    private fun cover(key: String, cover: String) =
        keep(books.map { if (it.key == key && it.cover.isEmpty()) it.copy(cover = cover) else it })

    // Asking Audible for its books

    /** One thing in Audible's list: a book to play, or a folder of them. */
    internal data class Item(
        val id: String,
        val title: String,
        val sub: String = "",
        val cover: String = "",
        val plays: Boolean = false,
        val opens: Boolean = false,
        val share: Float = 0f,
    )

    /** The way through Audible's folders: which to look in next, and the books come across. */
    internal class Walk(root: String) {
        private val waiting = ArrayDeque(listOf(root to 0))
        private val seen = hashSetOf(root)
        private val depths = hashMapOf(root to 0)
        val books = LinkedHashMap<String, Item>()
        var looked = 0
            private set

        fun next(): String? {
            if (looked >= MOST_FOLDERS) return null
            val (id, depth) = waiting.removeFirstOrNull() ?: return null
            depths[id] = depth
            looked++
            return id
        }

        fun took(folder: String, inside: List<Item>) {
            val depth = depths[folder] ?: return
            for (i in inside) if (i.plays && i.id.isNotEmpty() && i.title.isNotBlank() && !CHAPTER.matches(i.title))
                books.putIfAbsent(i.id, i)
            if (depth >= DEEPEST) return
            val folders = inside.filter { it.opens && !it.plays && it.id.isNotEmpty() }
            // At the top, its library alone when it has one: the rest is what Audible would like to sell.
            val mine = if (depth == 0) folders.filter { LIBRARY.containsMatchIn(it.title) } else emptyList()
            for (f in mine.ifEmpty { folders }) if (seen.add(f.id)) waiting.add(f.id to depth + 1)
        }

        private companion object {
            const val MOST_FOLDERS = 40
            const val DEEPEST = 3
            val LIBRARY = Regex("(?i)library|titles|my books|your books|audiobooks|downloaded|device")
        }
    }

    /** A chapter's name, which is no book's. */
    internal val CHAPTER =
        Regex("(?i)\\s*(?:(?:chapter|part|track|section|disc)\\s*[\\divxlc]+\\b.*|(?:opening|closing|end) credits)\\s*")

    /** What a line under a book's name says of its author; "" when it says something else, such as the time left. */
    internal fun authorIn(line: String): String {
        val by = line.trim().replace(Regex("(?i)^(?:written )?by:?\\s+"), "")
        return if (by.any { it.isDigit() } || by.contains(Regex("(?i)\\b(?:left|finished|not started)\\b"))) "" else by
    }

    /** Asks Audible to let KueSounds in, then [then], let in or not. */
    fun join(context: Context, then: () -> Unit = {}) {
        init(context)
        if (!here(context)) return
        prefs().edit().putBoolean("on", true).apply()
        if (allowed(context)) hearSessions(context)
        if (controller != null && browser?.isConnected == true) return then()
        // Told no: asked again only once more is allowed, or a while later.
        if (door == Door.SHUT && allowed(context) == toldNo && SystemClock.elapsedRealtime() - toldAt < AGAIN)
            return then()
        after += then
        if (door == Door.ASKING) return
        val service =
            context.packageManager
                .queryIntentServices(Intent(BROWSE).setPackage(APP), 0)
                .map { it.serviceInfo }
                .firstOrNull { it.exported }
        if (service == null) {
            note("it has no list for other apps")
            return settle(Door.SHUT)
        }
        door = Door.ASKING
        val b = MediaBrowser(app, ComponentName(service.packageName, service.name), met, null)
        browser?.let { runCatching { it.disconnect() } }
        browser = b
        runCatching { b.connect() }
            .onFailure {
                note("asking failed: " + it.message)
                settle(Door.SHUT)
            }
        main.postDelayed({ if (browser === b && door == Door.ASKING) refused("no answer") }, ANSWER)
    }

    private fun refused(why: String) {
        note("it kept its list to itself ($why), notification access " + if (allowed(app)) "on" else "off")
        runCatching { browser?.disconnect() }
        browser = null
        settle(Door.SHUT)
    }

    private fun settle(to: Door) {
        door = to
        if (to == Door.SHUT) {
            toldNo = allowed(app)
            toldAt = SystemClock.elapsedRealtime()
        }
        val jobs = after.toList()
        after.clear()
        jobs.forEach { it() }
    }

    private val met =
        object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() {
                val b = browser ?: return
                runCatching { work(b.sessionToken) }.onFailure { note("its player: " + it.message) }
                settle(Door.OPEN)
                look(b)
            }

            override fun onConnectionFailed() = refused("it said no")

            override fun onConnectionSuspended() {
                note("it closed")
                door = Door.UNTRIED
            }
        }

    private fun look(b: MediaBrowser) {
        val walk = Walk(b.root)
        val names = ArrayList<String>()
        fun step() {
            val id = walk.next()
            if (id == null || browser !== b || !b.isConnected) {
                note("${walk.looked} folders looked in, ${walk.books.size} books; at the top: " + names.joinToString())
                keep(withList(books, walk.books.values.map(::asBook)))
                findCovers()
                return
            }
            var done = false
            fun took(items: List<Item>) {
                if (done) return
                done = true
                runCatching { b.unsubscribe(id) }
                if (id == b.root) names += items.map { it.title }
                walk.took(id, items)
                step()
            }
            val call =
                object : MediaBrowser.SubscriptionCallback() {
                    override fun onChildrenLoaded(parent: String, inside: MutableList<MediaBrowser.MediaItem>) =
                        took(inside.mapNotNull(::asItem))

                    override fun onError(parent: String) = took(emptyList())
                }
            runCatching { b.subscribe(id, call) }.onFailure { took(emptyList()) }
            main.postDelayed({ took(emptyList()) }, ANSWER)
        }
        step()
    }

    private fun asItem(m: MediaBrowser.MediaItem): Item? {
        val d = m.description
        val id = m.mediaId ?: return null
        val how = d.extras
        val share =
            when {
                how == null -> 0f
                how.containsKey(HOW_FAR) -> how.getDouble(HOW_FAR).toFloat()
                how.getInt(HOW_HEARD) == 2 -> 1f
                else -> 0f
            }
        val title = d.title?.toString().orEmpty().trim()
        val picture = d.iconBitmap?.let { save(title, it) } ?: d.iconUri?.toString()?.takeIf { it.startsWith("http") }
        return Item(id, title, d.subtitle?.toString().orEmpty(), picture.orEmpty(), m.isPlayable, m.isBrowsable, share)
    }

    private fun asBook(i: Item) =
        Book(i.title, authorIn(i.sub), i.id, own = true, cover = i.cover, share = i.share.coerceIn(0f, 1f))

    /** Keeps a cover Audible gave as a picture; answers where. */
    private fun save(title: String, picture: Bitmap): String? {
        val key = Catalogue.compact(title).ifEmpty { return null }
        val f = File(covers(), Integer.toHexString(key.hashCode()) + ".png")
        if (f.exists()) return f.path
        return runCatching {
            f.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            f.path
        }
            .getOrNull()
    }

    // Its player

    /** Audible's player as Android shares it with those allowed: heard whenever it comes or goes. */
    fun hearSessions(context: Context) {
        init(context)
        if (listening) return
        val sessions = context.getSystemService(MediaSessionManager::class.java) ?: return
        val me = ComponentName(context, AudibleEar::class.java)
        runCatching {
            sessions.addOnActiveSessionsChangedListener({ pick(it.orEmpty()) }, me, main)
            listening = true
            pick(sessions.getActiveSessions(me))
        }
            .onFailure { note("players: " + it.message) }
    }

    private fun pick(list: List<MediaController>) {
        val its = list.firstOrNull { it.packageName == APP } ?: return
        if (its.sessionToken != controller?.sessionToken) work(its.sessionToken)
    }

    private fun work(token: MediaSession.Token) {
        controller?.unregisterCallback(watch)
        val c = MediaController(app, token)
        controller = c
        c.registerCallback(watch, main)
        heard = true
        read()
        val can = c.playbackState?.actions ?: 0L
        note("its player is here, takes " + java.lang.Long.toHexString(can))
    }

    private val watch =
        object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: MediaMetadata?) = read()

            override fun onPlaybackStateChanged(state: PlaybackState?) = read()

            override fun onSessionDestroyed() {
                controller?.unregisterCallback(this)
                controller = null
                heard = false
                now = now?.copy(playing = false, waiting = false)
            }
        }

    /** A book's name, its author and the chapter, from the names a player gives, whichever way round it has them. */
    internal fun named(title: String, album: String, artist: String, below: String): Triple<String, String, String> {
        val author = authorIn(artist)
        val chapterFirst = CHAPTER.matches(title)
        return when {
            album.isNotBlank() && !same(album, title) -> Triple(album.trim(), author, title.trim())
            chapterFirst && below.isNotBlank() && !CHAPTER.matches(below) -> Triple(below.trim(), author, title.trim())
            chapterFirst -> Triple("", author, title.trim())
            else -> Triple(title.trim(), author, below.trim().takeIf { CHAPTER.matches(it) }.orEmpty())
        }
    }

    private fun read() {
        val c = controller ?: return
        val m = c.metadata
        val s = c.playbackState
        fun words(vararg keys: String) =
            keys.firstNotNullOfOrNull { k -> m?.getText(k)?.toString()?.takeIf { it.isNotBlank() } }.orEmpty()
        val (title, author, chapter) =
            named(
                words(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                words(MediaMetadata.METADATA_KEY_ALBUM),
                words(
                    MediaMetadata.METADATA_KEY_AUTHOR,
                    MediaMetadata.METADATA_KEY_ARTIST,
                    MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                ),
                words(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
            )
        val state = s?.state ?: PlaybackState.STATE_NONE
        val playing = state == PlaybackState.STATE_PLAYING
        if (title.isEmpty() && chapter.isEmpty()) {
            now = null
            return
        }
        now =
            Now(
                title.ifEmpty { chapter },
                author,
                if (title.isEmpty()) "" else chapter,
                m?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L,
                s?.position?.coerceAtLeast(0L) ?: 0L,
                s?.lastPositionUpdateTime ?: 0L,
                s?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
                playing,
                state == PlaybackState.STATE_BUFFERING || state == PlaybackState.STATE_CONNECTING,
                s?.actions ?: 0L,
            )
        if (playing) stuck = null
        if (title.isEmpty()) return
        val picture =
            m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: m?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val there = books.firstOrNull { same(it.title, title) }
        val cover = if (picture != null && there?.cover.isNullOrEmpty()) save(title, picture).orEmpty() else ""
        val at = if (playing) System.currentTimeMillis() / MINUTE * MINUTE else 0L
        keep(with(books, Book(title, author, cover = cover, at = at)))
        findCovers()
    }

    /** The one of [books] playing, or last played: Audible's own word for it, or else the last from here. */
    fun current(): Book? {
        val n = now
        return if (n != null) books.firstOrNull { same(it.title, n.title) }
        else books.filter { it.at > 0 }.maxByOrNull { it.at }
    }

    fun can(action: Long): Boolean = (now?.can ?: 0L) and action != 0L

    private fun act(context: Context, job: (MediaController.TransportControls) -> Unit) {
        val c = controller
        if (c != null) job(c.transportControls) else join(context) { controller?.let { job(it.transportControls) } }
    }

    fun toggle(context: Context) {
        if (now?.playing == true) return act(context) { it.pause() }
        Playing.pause()
        val b = current()
        if (controller == null && b != null) play(context, b) else act(context) { it.play() }
    }

    fun previous(context: Context) = act(context) { it.skipToPrevious() }

    fun next(context: Context) = act(context) { it.skipToNext() }

    /** Whether it can be moved about in: to a place, or by Audible's own steps. */
    val moves: Boolean
        get() =
            can(PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND)

    /** On by [ms], or back when it is less than nothing. */
    fun skip(context: Context, ms: Long) {
        val n = now ?: return
        act(context) {
            when {
                can(PlaybackState.ACTION_SEEK_TO) -> it.seekTo((n.positionMs() + ms).coerceAtLeast(0L))
                ms > 0 -> it.fastForward()
                else -> it.rewind()
            }
        }
    }

    /**
     * Plays [b] in Audible with KueSounds left on the screen: by Audible's own name for it, or by asking for it in
     * words. When Audible takes neither, it opens at the book to be started there.
     */
    fun play(context: Context, b: Book) {
        stuck = null
        Playing.pause()
        join(context) {
            val c = controller
            val n = now
            val t = c?.transportControls
            when {
                t == null -> open(context, b)
                n != null && same(n.title, b.title) -> t.play()
                b.id.isNotEmpty() && door == Door.OPEN -> t.playFromMediaId(b.id, null)
                can(PlaybackState.ACTION_PLAY_FROM_SEARCH) -> t.playFromSearch((b.title + " " + b.author).trim(), null)
                else -> open(context, b)
            }
            keep(books.map { if (it.key == b.key) it.copy(at = System.currentTimeMillis()) else it })
            if (t != null)
                main.postDelayed(
                    {
                        if (now?.playing != true && now?.waiting != true) {
                            stuck = b
                            note("a book asked for didn't start; takes " + java.lang.Long.toHexString(now?.can ?: 0L))
                        }
                    },
                    STARTS,
                )
        }
    }

    /** Opens Audible: at [b]'s page when that is known, or else as it was left. */
    fun open(context: Context, b: Book? = null) {
        val page = b?.link?.let(::straight)?.takeIf { it.isNotEmpty() }
        val plain = context.packageManager.getLaunchIntentForPackage(APP)
        val shop = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$APP"))
        val at = page?.let { Intent(Intent.ACTION_VIEW, Uri.parse(it)).setPackage(APP) }
        for (i in listOfNotNull(at.takeIf { plain != null }, plain ?: shop))
            if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }

    private var pages = 0

    /** A page that works Audible is up, or gone. A while after the last has gone it isn't kept awake, unless it plays. */
    fun shown(up: Boolean) {
        pages += if (up) 1 else -1
        main.removeCallbacks(rest)
        if (pages <= 0) main.postDelayed(rest, REST)
    }

    private val rest = Runnable {
        if (door != Door.OPEN || now?.playing == true || now?.waiting == true) return@Runnable
        browser?.let { runCatching { it.disconnect() } }
        browser = null
        door = Door.UNTRIED
    }

    // Books shared from Audible

    /** The audiobook that shared [text] tells of; null when it isn't Audible's. */
    internal fun told(text: String): Book? {
        val link = LINK.findAll(text).map { it.value.trimEnd('.', ',', ')', '"', '”') }.firstOrNull(::atAudible)
        // A short link of Amazon's is an audiobook's only when the words with it say Audible.
        val short = LINK.find(text)?.value?.takeIf { AMAZON.containsMatchIn(it) }
        val at = link ?: short?.takeIf { LINK.replace(text, "").contains("audible", true) } ?: return null
        NAMED.find(text)?.let {
            val by = it.groupValues[2].replace(LINK, "").split(Regex("(?<=\\p{L}{2})[.!]\\s")).first()
            return Book(it.groupValues[1].trim(), by.trim().removeSuffix("."), link = at)
        }
        val inLink = PAGE.find(at)?.groupValues?.get(1).orEmpty().removeSuffix("-Audiobook").replace('-', ' ')
        val name = runCatching { URLDecoder.decode(inLink, "UTF-8") }.getOrDefault(inLink).trim()
        return if (name.isEmpty()) null else Book(name, link = at)
    }

    /** Puts a book shared with KueSounds on the list; false when [text] is about something else. */
    fun shared(context: Context, text: String): Boolean {
        val b = told(text) ?: return false
        init(context)
        keep(with(books, b))
        findCovers()
        if (straight(b.link).isEmpty()) findPage(b)
        return true
    }

    /** Follows a book's short link to its page; only Audible's and Amazon's own addresses are asked. */
    private fun findPage(b: Book) {
        behind.launch {
            var at = b.link
            val http = Drive.http.newBuilder().followRedirects(false).build()
            runCatching {
                repeat(6) {
                    if (straight(at).isNotEmpty() || !(atAudible(at) || AMAZON.containsMatchIn(at))) return@runCatching
                    val url = at.toHttpUrlOrNull() ?: return@runCatching
                    at =
                        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                            r.header("Location")?.let { url.resolve(it)?.toString() }
                        } ?: return@runCatching
                }
            }
                .onFailure { note("link: " + it.message) }
            if (straight(at).isNotEmpty())
                withContext(Dispatchers.Main) {
                    keep(books.map { if (it.key == b.key) it.copy(link = straight(at)) else it })
                }
        }
    }

    /** The page the Audible app takes for a book, from its [link]; "" when the book's number isn't in it. */
    internal fun straight(link: String): String {
        val number = NUMBER.find(link)?.groupValues?.get(1) ?: return ""
        val country = COUNTRY.find(link)?.groupValues?.get(1) ?: return ""
        return "https://www.audible.$country/pd/$number"
    }

    private fun atAudible(link: String) = AT_AUDIBLE.containsMatchIn(link)

    private val LINK = Regex("""https?://\S+""")
    private val NAMED = Regex("""["“]([^"“”\n]{1,200})["”],?\s+by\s+([^\n]{1,200})""")
    private val PAGE = Regex("""/pd/([^/?#]*[a-z][^/?#]*)/[0-9A-Z]{10}""")
    private val NUMBER = Regex("""(?:/(?:pd|dp|product)/(?:[^/?#]+/)?|[?&]asin=)([0-9A-Z]{10})(?![0-9A-Z])""")
    private val COUNTRIES = """(?:com|ca|de|fr|it|es|in|co\.(?:uk|jp)|com\.(?:au|br))"""
    private val COUNTRY = Regex("""^https?://(?:[\w-]+\.)*(?:audible|amazon)\.($COUNTRIES)(?=[/?]|$)""")
    private val AT_AUDIBLE = Regex("""^https?://(?:[\w-]+\.)*(?:adbl\.co|audible\.$COUNTRIES)(?=[/?]|$)""")
    private val AMAZON =
        Regex("""^https?://(?:[\w-]+\.)*(?:a\.co|amzn\.(?:to|eu)|amazon\.$COUNTRIES)(?=[/?]|$)""")

    private const val BROWSE = "android.media.browse.MediaBrowserService"
    private const val HOW_FAR = "androidx.media.MediaItem.Extras.COMPLETION_PERCENTAGE"
    private const val HOW_HEARD = "android.media.extra.PLAYBACK_STATUS"
    private const val ANSWER = 10_000L
    private const val STARTS = 8_000L
    private const val AGAIN = 120_000L
    private const val REST = 30_000L
    private const val MINUTE = 60_000L

    /** Made-up books, for the pictures of the screens; what went before is forgotten. */
    internal fun forPictures(list: List<Book>, playing: Now?, at: Door) {
        browser?.let { runCatching { it.disconnect() } }
        browser = null
        controller = null
        toldAt = 0L
        after.clear()
        books = list
        now = playing
        door = at
        heard = playing != null
    }
}
