// v2026.12.30
package art.kquinn.kuebooks

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * The audiobooks KueSounds has, on the shelf among the books. They stay its own: it finds them, plays them and knows
 * how far each was heard. What was last seen there is kept here, so the shelf is whole as soon as it opens.
 */
object Audiobooks {
    const val KIND = "audio"

    /** Before the id a book has in KueSounds. */
    private const val PREFIX = "s:"
    private const val SOUNDS = "art.kquinn.kuesounds"
    private const val LISTEN = "$SOUNDS.LISTEN"
    private const val SHARED = "$SOUNDS.books"

    /**
     * How much of them can be had: KueSounds isn't on this phone, is one from before it shared them, or shares them.
     */
    enum class Source {
        MISSING,
        OLD,
        SHARES,
    }

    /**
     * An audiobook as KueSounds tells of it. [cover]: a web address, a mark that changes with the cover, or "".
     * [sound]: its files were looked at there and are sound.
     */
    class Told(
        val id: String,
        val title: String,
        val author: String,
        val cover: String,
        val place: Place,
        val sound: Boolean,
    )

    /** Each one's [Book.uri] is the mark of the cover it has here. */
    var books by mutableStateOf<List<Book>>(emptyList())
        private set

    var places by mutableStateOf<Map<String, Place>>(emptyMap())
        private set

    var source by mutableStateOf(Source.SHARES)
        private set

    /** Whole-app switch, on to start. */
    var on by mutableStateOf(true)
        private set

    private val gson = Gson()
    private val one = Mutex()
    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
        on = prefs().getBoolean("on", true)
        if (!on) return
        runCatching {
            val list: List<Book>? =
                gson.fromJson(prefs().getString("books", null), object : TypeToken<List<Book>>() {}.type)
            val left: Map<String, Place>? =
                gson.fromJson(prefs().getString("places", null), object : TypeToken<Map<String, Place>>() {}.type)
            val sure = prefs().getStringSet("sound", null).orEmpty()
            places = left.orEmpty()
            books = list.orEmpty().filter { it.id in sure || !doubtful(it.title, it.author, Shelf.books) }
        }
    }

    /** What isn't the name of a book but of a folder of them, or of one that has no name. */
    private val NO_NAME =
        setOf("", "audiobook", "audiobooks", "audio", "book", "books", "ebook", "ebooks", "mybooks", "myaudiobooks") +
            setOf("kindle", "audible", "librivox", "spokenword", "talkingbooks", "unknown", "unknownalbum", "untitled")

    private fun letters(words: String) = words.lowercase().filter { it.isLetterOrDigit() }

    /**
     * Whether an audiobook that KueSounds isn't sure of may be no such thing, but a folder of papers: it has no name of
     * its own, or is one of the books to read in [own].
     */
    fun doubtful(title: String, author: String, own: List<Book>): Boolean {
        val name = letters(title)
        if (name in NO_NAME) return true
        val by = letters(author)
        return own.any { b ->
            val read = letters(b.title)
            val writer = letters(b.author)
            read == by + name ||
                read == name + by ||
                (read == name && (by.isEmpty() || writer.isEmpty() || by == writer))
        }
    }

    /**
     * Keeps the shelf as KueSounds has it for as long as it is looked at. KueSounds looks for its books again when it
     * is asked for them, which Android would cut short once the answer is given, so it is held on to for a while.
     */
    suspend fun follow() = coroutineScope {
        val changed = Channel<Unit>(Channel.CONFLATED)
        val watcher =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(itself: Boolean) {
                    changed.trySend(Unit)
                }
            }
        val resolver = app.contentResolver
        runCatching { resolver.registerContentObserver(Uri.parse("content://$SHARED"), true, watcher) }
        try {
            look()
            launch {
                val line =
                    withContext(Dispatchers.IO) {
                        runCatching { resolver.acquireUnstableContentProviderClient(SHARED) }.getOrNull()
                    }
                try {
                    delay(HELD)
                } finally {
                    line?.close()
                }
            }
            for (change in changed) look()
        } finally {
            resolver.unregisterContentObserver(watcher)
        }
    }

    private const val HELD = 120_000L

    private fun prefs() = app.getSharedPreferences("audiobooks", Context.MODE_PRIVATE)

    private fun save() =
        prefs().edit().putString("books", gson.toJson(books)).putString("places", gson.toJson(places)).apply()

    /** Where they stand, for the pages that tell of them. */
    fun words(): String =
        when (source) {
            Source.MISSING -> "With KueSounds on this phone, its audiobooks are on this shelf too."
            Source.OLD -> "Update KueSounds and its audiobooks are on this shelf too."
            Source.SHARES -> "On this shelf too. Listen plays one in KueSounds, from where you left it."
        }

    /** On, everything taken off by hand is there again too. */
    suspend fun choose(yes: Boolean) {
        on = yes
        prefs().edit().putBoolean("on", yes).remove("off").apply()
        if (yes) look() else set(emptyList())
    }

    /** Takes one off this shelf; KueSounds still has it. */
    fun remove(id: String) {
        prefs().edit().putStringSet("off", off() + id).apply()
        set(books.filter { it.id != id })
    }

    private fun off(): Set<String> = prefs().getStringSet("off", emptySet()).orEmpty()

    /** Asks KueSounds what it has now. Whatever goes wrong, those seen last stay. */
    suspend fun look() {
        if (!on) return
        one.withLock {
            val told =
                withContext(Dispatchers.IO) {
                    runCatching { ask() }.onFailure { Report.note("audiobooks: " + it.message) }.getOrNull()
                } ?: return
            if (!on) return
            val off = off()
            val marks = books.associate { it.id to it.uri }
            val found = told.filter {
                PREFIX + it.id !in off && (it.sound || !doubtful(it.title, it.author, Shelf.books))
            }
            prefs().edit().putStringSet("sound", found.filter { it.sound }.map { PREFIX + it.id }.toSet()).apply()
            places = found.associate { PREFIX + it.id to it.place }
            set(
                found.map { b ->
                    val id = PREFIX + b.id
                    Book(id, b.title, b.author, KIND, uri = marks[id].orEmpty(), named = true)
                }
            )
            withContext(Dispatchers.IO) {
                for (b in found) if (b.cover != marks[PREFIX + b.id].orEmpty())
                    runCatching { cover(b) }.onFailure { Report.note("cover of ${b.title}: " + it.message) }
            }
        }
    }

    private fun set(now: List<Book>) {
        val left = now.map { it.id }.toSet()
        for (b in books) if (b.id !in left) Shelf.coverFile(b.id).delete()
        places = places.filterKeys { it in left }
        books = now
        save()
    }

    private fun ask(): List<Told> {
        val pm = app.packageManager
        val shares = pm.resolveContentProvider(SHARED, 0)?.packageName == SOUNDS
        source =
            when {
                shares -> Source.SHARES
                pm.getLaunchIntentForPackage(SOUNDS) != null -> Source.OLD
                else -> Source.MISSING
            }
        if (!shares) return emptyList()
        val rows =
            app.contentResolver.query(Uri.parse("content://$SHARED/audiobooks"), null, null, null, null)
                ?: throw IOException("no answer")
        return rows.use { c ->
            fun at(name: String) = c.getColumnIndexOrThrow(name)
            // Not told by a KueSounds from before it looked.
            val sound = c.getColumnIndex("sound")
            val list = ArrayList<Told>()
            while (c.moveToNext()) {
                // One part in one: how far through it is, whatever its chapters.
                val place =
                    Place(
                        frac = c.getFloat(at("heard")),
                        parts = 1,
                        at = c.getLong(at("at")),
                        done = c.getInt(at("done")) == 1,
                    )
                list +=
                    Told(
                        c.getString(at("id")).orEmpty(),
                        c.getString(at("title")).orEmpty(),
                        c.getString(at("author")).orEmpty(),
                        c.getString(at("cover")).orEmpty(),
                        place,
                        sound >= 0 && c.getInt(sound) == 1,
                    )
            }
            list.filter { it.id.isNotEmpty() && it.title.isNotBlank() }
        }
    }

    /** Fetches the cover of [b] and keeps it with those of the other books. */
    private suspend fun cover(b: Told) {
        val id = PREFIX + b.id
        if (b.cover.isEmpty()) Shelf.coverFile(id).delete()
        else {
            val bytes =
                if (b.cover.startsWith("http"))
                    Net.http.newCall(Request.Builder().url(b.cover).build()).execute().use { r ->
                        if (!r.isSuccessful) throw IOException("the web answered " + r.code)
                        r.body.bytes()
                    }
                else
                    app.contentResolver
                        .openInputStream(Uri.parse("content://$SHARED/cover").buildUpon().appendPath(b.id).build())
                        ?.use { it.readBytes() } ?: throw IOException("no answer")
            Shelf.keepCover(id, Covers.decoded(bytes) ?: throw IOException("not a picture"))
            if (!Shelf.coverFile(id).exists()) throw IOException("couldn't be kept")
        }
        withContext(Dispatchers.Main) {
            books = books.map { if (it.id == id) it.copy(uri = b.cover) else it }
            save()
        }
    }

    /** Opens KueSounds with the book [id] playing from where it was left. */
    fun listen(context: Context, id: String) {
        val go =
            Intent(LISTEN)
                .setClassName(SOUNDS, "$SOUNDS.MainActivity")
                .putExtra("book", id.removePrefix(PREFIX))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(go) }
            .onFailure {
                Report.note("KueSounds didn't open: " + it.message)
                Shelf.told = "KueSounds didn't open."
            }
    }
}
