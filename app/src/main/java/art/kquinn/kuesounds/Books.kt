// v2026.12.30.3
package art.kquinn.kuesounds

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Html
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * Books. Audiobooks and ebooks in your Drive, books added from the phone, free audiobooks from LibriVox and free ebooks
 * from Project Gutenberg, each kept where you left it, with bookmarks.
 *
 * Kindle, Audible, Google Play Books, Spotify, Libby, BorrowBox and Kobo lock their books to their own apps, so those
 * are opened in their own apps (see [Apps]). An EPUB can be sent to the Kindle app.
 */
object Books {
    const val PREFIX = "book:"

    /** One chapter or file of an audiobook. [src]: "drive:<id>", a web address, or a content:// file on the phone. */
    data class Part(val title: String = "", val src: String = "", val ms: Long = 0, val startMs: Long = -1)

    /**
     * A book. [kind]: audio, epub, pdf, txt or cbz. [src]: where an ebook's file is (drive:<id>, a content:// file or a
     * file path). [from]: Drive, Phone, LibriVox or Project Gutenberg.
     */
    data class Book(
        val id: String = "",
        val title: String = "",
        val author: String = "",
        val kind: String = "audio",
        val src: String = "",
        val parts: List<Part> = emptyList(),
        val cover: String = "",
        val about: String = "",
        val year: String = "",
        val from: String = "",
        val added: Long = 0,
        val looked: Boolean = false,
        // The series the book is in and its place in it, and who reads it. Can be missing in books kept before these
        // were added, so they may be null.
        val series: String? = null,
        val seriesNo: String? = null,
        val narrator: String? = null,
        // How thoroughly the chapters inside a one-file book have been looked for (2: every kind KueSounds knows).
        val chapterLook: Int? = null,
    ) {
        val audio: Boolean
            get() = kind == "audio"

        val lengthMs: Long
            get() = parts.sumOf { it.ms }
    }

    /** Where a book was left: the chapter (or page), how far into it, when, finished or not, and its speed. */
    data class Place(
        val part: Int = 0,
        val ms: Long = 0,
        val frac: Float = 0f,
        val at: Long = 0,
        val done: Boolean = false,
        val speed: Float = 1f,
    )

    /** A bookmark, with an optional note. */
    data class Mark(val part: Int = 0, val ms: Long = 0, val frac: Float = 0f, val note: String = "", val at: Long = 0)

    private class Saved(val books: List<Book> = emptyList(), val marks: Map<String, List<Mark>> = emptyMap())

    var books by mutableStateOf<List<Book>>(emptyList())
        private set

    var marks by mutableStateOf<Map<String, List<Mark>>>(emptyMap())
        private set

    /** Goes up when a place changes, so the screens showing progress follow. */
    var changes by mutableStateOf(0)
        private set

    var looking by mutableStateOf(false)
        private set

    var lookingWords by mutableStateOf("")
        private set

    private lateinit var app: Context
    private val gson = Gson()

    private fun file() = File(app.filesDir, "books.json")

    private fun placesPrefs() = app.getSharedPreferences("book-places", Context.MODE_PRIVATE)

    val folder: File
        get() = File(app.filesDir, "books").apply { mkdirs() }

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        runCatching {
            val s = gson.fromJson(file().readText(), Saved::class.java)
            books = s.books.orEmpty()
            marks = s.marks.orEmpty()
        }
        // Recordings came out of KueSounds. Those brought in from the phone were links to the files where they are, so
        // taking them off here leaves the files as they were.
        if (books.any { it.from == "Recording" }) {
            books = books.filter { it.from != "Recording" }
            save()
        }
        // Folders of KueVault's taken for audiobooks, named after it or in it.
        if (books.any(::isVaults)) {
            books = books.filterNot(::isVaults)
            save()
        }
        letNamelessGo()
    }

    /**
     * Older versions made a book of a folder named only for books ("eBooks", "Audiobook"), with whatever its files
     * were, and gave it some other book's author and cover. Those are taken off, once; Library can put them back.
     */
    private fun letNamelessGo() {
        if (lookPrefs().getBoolean("nameless", false)) return
        lookPrefs().edit().putBoolean("nameless", true).apply()
        for (b in books.filter { it.audio && it.from == "Drive" && generic(it.title) }) takeOff(b.id)
    }

    private fun isVaults(b: Book): Boolean = b.audio && b.id.startsWith("d:") && VAULT in setOf(b.title, b.author)

    private fun save() {
        if (!::app.isInitialized) return
        runCatching { file().writeText(gson.toJson(Saved(books, marks))) }
    }

    fun get(id: String): Book? = books.firstOrNull { it.id == id }

    fun put(b: Book) {
        books = books.filter { it.id != b.id } + b
        save()
    }

    // Drive books taken off by hand: not audiobooks, whatever their files are. Later looks leave them off.

    fun takenOff(): Set<String> =
        if (!::app.isInitialized) emptySet() else lookPrefs().getStringSet("off", null).orEmpty()

    fun takeOff(id: String) {
        // Its files too, so that none of them comes back as a book of its own.
        val files = get(id)?.parts.orEmpty().map { "f:" + it.src.removePrefix("drive:") }
        lookPrefs().edit().putStringSet("off", takenOff() + id + files).apply()
        remove(id)
    }

    /** All of them can be found again. */
    fun putBack() = lookPrefs().edit().remove("off").apply()

    fun remove(id: String) {
        books
            .firstOrNull { it.id == id }
            ?.let { b ->
                if (b.src.startsWith(folder.path)) File(b.src).delete()
            }
        books = books.filter { it.id != id }
        marks = marks - id
        placesPrefs().edit().remove(id).apply()
        save()
    }

    // Where each book was left

    private fun parsePlace(v: String): Place {
        val p = v.split('|')
        return Place(
            p.getOrNull(0)?.toIntOrNull() ?: 0,
            p.getOrNull(1)?.toLongOrNull() ?: 0,
            p.getOrNull(2)?.toFloatOrNull() ?: 0f,
            p.getOrNull(3)?.toLongOrNull() ?: 0,
            p.getOrNull(4) == "1",
            p.getOrNull(5)?.toFloatOrNull() ?: 1f,
        )
    }

    private fun placeWords(p: Place) =
        listOf(p.part, p.ms, p.frac, p.at, if (p.done) "1" else "0", p.speed).joinToString("|")

    /** Where a book was left: here, or on another device when that was later (shared through your Drive). */
    fun place(id: String): Place {
        if (!::app.isInitialized) return Place()
        val here = placesPrefs().getString(id, null)?.let { parsePlace(it) } ?: Place()
        val there = Sync.get("book:pos:$id")?.let { parsePlace(it) }
        return if (there != null && there.at > here.at) there else here
    }

    private val lastShared = HashMap<String, Long>()

    /**
     * Keeps a book's place here, and shares it with your other devices every couple of minutes, or at once when [now].
     */
    fun keep(id: String, p: Place, now: Boolean = false) {
        if (!::app.isInitialized) return
        placesPrefs().edit().putString(id, placeWords(p)).apply()
        val t = System.currentTimeMillis()
        if (now || p.done || t - (lastShared[id] ?: 0L) > 120_000) {
            lastShared[id] = t
            runCatching { Sync.put("book:pos:$id", placeWords(p)) }
        }
        changes++
    }

    /** Keeps an audiobook's place: chapter [part], [ms] into it. */
    fun keepListening(id: String, part: Int, ms: Long, now: Boolean = false) {
        val old = place(id)
        keep(id, old.copy(part = part, ms = ms, at = System.currentTimeMillis(), done = false), now)
    }

    fun finished(id: String) = keep(id, place(id).copy(done = true, at = System.currentTimeMillis()))

    fun setSpeed(id: String, s: Float) = keep(id, place(id).copy(speed = s))

    /** How far through a book, 0 to 1. */
    fun progress(b: Book): Float {
        val p = place(b.id)
        if (p.done) return 1f
        return if (b.audio) {
            val total = b.lengthMs
            if (total <= 0) (if (b.parts.isEmpty()) 0f else p.part.toFloat() / b.parts.size)
            else ((b.parts.take(p.part).sumOf { it.ms } + p.ms).toFloat() / total).coerceIn(0f, 1f)
        } else {
            val parts = pagesOf(b).coerceAtLeast(1)
            ((p.part + p.frac) / parts).coerceIn(0f, 1f)
        }
    }

    /** Chapters (EPUB) or pages (PDF, comic) as last counted when read; 1 when not yet opened. */
    fun pagesOf(b: Book): Int = if (!::app.isInitialized) 1 else placesPrefs().getInt("n:" + b.id, 1)

    fun setPagesOf(id: String, n: Int) {
        if (::app.isInitialized) placesPrefs().edit().putInt("n:" + id, n).apply()
    }

    /** Books started and not finished, the last one used first. */
    fun inProgress(): List<Book> {
        @Suppress("UNUSED_VARIABLE") val seen = changes
        return books
            .map { it to place(it.id) }
            .filter { (_, p) -> p.at > 0 && !p.done }
            .sortedByDescending { it.second.at }
            .map { it.first }
    }

    fun finishedBooks(): List<Book> = books.filter { place(it.id).done }.sortedByDescending { place(it.id).at }

    fun addMark(id: String, m: Mark) {
        marks = marks + (id to (marksOf(id) + m).distinct().sortedWith(compareBy({ it.part }, { it.ms }, { it.frac })))
        save()
        shareMarks(id)
    }

    fun removeMark(id: String, m: Mark) {
        marks = marks + (id to marksOf(id).filter { it != m })
        save()
        shareMarks(id)
    }

    /** A book's bookmarks: the latest list, from here or another device. */
    fun marksOf(id: String): List<Mark> {
        val there =
            Sync.get("book:marks:$id")?.let {
                runCatching { gson.fromJson(it, Array<Mark>::class.java).toList() }.getOrNull()
            }
        return there ?: marks[id].orEmpty()
    }

    private fun shareMarks(id: String) = runCatching { Sync.put("book:marks:$id", gson.toJson(marks[id].orEmpty())) }

    /** A cover to show: a picture on the phone or a web address; null when there is none. */
    fun coverOf(b: Book): Any? =
        when {
            b.cover.isEmpty() -> null
            b.cover.startsWith("http") -> b.cover
            else -> File(b.cover).takeIf { it.exists() }
        }

    // Books in your Drive

    /** Folder names that hold books: Audiobooks, Audio Books, Books, Ebooks, Kindle, Audible, LibriVox, Spoken word. */
    fun isBookFolderName(name: String): Boolean {
        val n = name.trim().lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
        return n in
            setOf(
                "audiobooks",
                "audiobook",
                "audio books",
                "audio book",
                "books",
                "book",
                "ebooks",
                "ebook",
                "e books",
                "e book",
                "kindle",
                "audible",
                "librivox",
                "spoken word",
                "my books",
                "my audiobooks",
                "talking books",
            )
    }

    /** The ids of the Drive's book folders and every folder inside them. */
    fun bookFolders(d: LibraryData): Set<String> = foldersIn(d.folders, ::isBookFolderName)

    /** The folder KueVault keeps its papers and recordings in. */
    private const val VAULT = "KueVault"

    /** The ids of KueVault's folder and every folder inside it: the sound in them is no audiobook. */
    fun vaultFolders(folders: List<Folder>): Set<String> = foldersIn(folders) { it.trim() == VAULT }

    /** The ids of the [folders] with a name that is [wanted], and of every folder inside them. */
    private fun foldersIn(folders: List<Folder>, wanted: (String) -> Boolean): Set<String> {
        if (folders.isEmpty()) return emptySet()
        val byId = folders.associateBy { it.id }
        val out = HashSet<String>()
        for (f in folders) {
            var at: Folder? = f
            var steps = 0
            while (at != null && steps < 40) {
                if (wanted(at.name)) {
                    out += f.id
                    break
                }
                at = at.parent?.let { byId[it] }
                steps++
            }
        }
        return out
    }

    private val SPOKEN_GENRES =
        setOf("audiobook", "audiobooks", "audio book", "spoken word", "spoken & audio", "books & spoken", "speech")

    /** Whether a file in the music library is really part of a book, so Music leaves it out. */
    fun isBookTrack(t: Track, folders: Set<String>): Boolean =
        t.fileName.lowercase().endsWith(".m4b") ||
            (t.folderId != null && t.folderId in folders) ||
            t.genre.trim().lowercase() in SPOKEN_GENRES

    private const val EBOOK_QUERY =
        "trashed = false and (mimeType = 'application/epub+zip' or mimeType = 'application/pdf' or " +
            "mimeType = 'text/plain' or mimeType = 'application/x-cbz' or mimeType = 'application/vnd.comicbook+zip')"

    private val partFolder = Regex("^(cd|disc|disk|part|vol|volume)\\s*\\d+.*$", RegexOption.IGNORE_CASE)

    /** "Author - Title" in a name: both, else the whole name as the title. */
    fun split(name: String): Pair<String, String> {
        val stem = name.substringBeforeLast('.').ifEmpty { name }.replace('_', ' ').trim()
        val i = stem.indexOf(" - ")
        val (a, t) = if (i > 0) stem.substring(0, i).trim() to stem.substring(i + 3).trim() else "" to stem
        // "2024 - Rinsed" read as author "2024": the year was in front, so the rest is the title.
        if (Regex("^(19|20)\\d{2}$").matches(a)) return "" to clean(t)
        return a to clean(t)
    }

    /**
     * The author and title in the name of the [folder] a book's [files] are in. Names are written both ways round, so
     * the side that the files are named after is the title.
     */
    fun inFolder(folder: String, files: List<String>): Pair<String, String> {
        val (author, title) = split(folder)
        val named = Catalogue.compact(sharedName(files))
        if (author.isEmpty() || named.length < 3) return author to title
        fun fits(side: String) = Catalogue.compact(side).let { it.length > 2 && (it in named || named in it) }
        return if (fits(author) && !fits(title)) title to clean(author) else author to title
    }

    /**
     * A book's name without what folder names often carry besides it: a year in front, and a kind or "Unabridged" in
     * brackets at the end. Brackets with a number in, such as "(Book 2)", stay, as they tell the series.
     */
    fun clean(title: String): String {
        var t = title.trim()
        t = t.replace(Regex("^(19|20)\\d{2}\\s*[-–.:]\\s*"), "")
        t = t.replace(Regex("\\s*[(\\[]\\s*[^()\\[\\]\\d]{2,30}[)\\]]\\s*$"), "")
        return t.trim().ifEmpty { title.trim() }
    }

    /** Words that aren't a book's name: a book tagged or named only this is named from its files instead. */
    private val GENERIC =
        setOf(
            "audiobook",
            "audio book",
            "audiobooks",
            "book",
            "unknown",
            "unknown album",
            "untitled",
            "audio",
            "mp3",
            "cd",
            "disc",
        )

    /** Whether [name] is no book's name: one of those words, or a name for a folder of books. */
    fun generic(name: String): Boolean = name.trim().lowercase() in GENERIC || isBookFolderName(name)

    /** Endings of files that go by "audio" but hold none KueSounds can play: lists, tunes, Audible's locked ones. */
    private val NOT_SOUND = setOf("m3u", "m3u8", "pls", "cue", "lrc", "mid", "midi", "aa", "aax", "aaxc")

    /**
     * Whether a file is sound for an audiobook. A search of a Drive by name brings back folders, papers and pictures
     * too, so each file found is looked at by its own kind and ending.
     */
    fun isSound(name: String, mime: String): Boolean =
        !mime.startsWith("application/vnd.google-apps") &&
            Library.ending(name) !in NOT_SOUND &&
            Library.isMusic(name, mime)

    /**
     * Whether the [files] of a [folder] are each a book of their own: they lie loose in one only named for books, and
     * neither their names nor the [albums] they are tagged with say they belong together.
     */
    fun eachABook(folder: String, files: List<String>, albums: List<String> = emptyList()): Boolean =
        files.size > 1 &&
            generic(folder) &&
            sharedName(files).isEmpty() &&
            albums.map { clean(it) }.filterNot { it.isBlank() || generic(it) }.distinct().size != 1

    /**
     * The name the files of a book share ("Flyte 01", "Flyte 02" → "Flyte"), with part, disc and track words and
     * numbers taken off the end; "" when they share fewer than three letters.
     */
    fun sharedName(names: List<String>): String {
        val list = names.map { it.substringBeforeLast('.').trim() }.filter { it.isNotEmpty() }
        if (list.isEmpty()) return ""
        var p = list.first()
        for (n in list.drop(1)) {
            var i = 0
            while (i < p.length && i < n.length && p[i].lowercase() == n[i].lowercase()) i++
            p = p.take(i)
        }
        if (list.size == 1) p = p.replace(Regex("[\\s_-]*\\d+$"), "")
        var t = p
        repeat(3) {
            t =
                t.replace(
                        Regex(
                            "(?i)(?:(?:^|[\\s_\\-–.:(\\[]+)(?:part|disc|disk|cd|track|chapter|ch|pt))?[\\s_.]*\\d*[\\s_\\-–.:(\\[]*$"
                        ),
                        "",
                    )
                    .trim()
        }
        return if (t.count { it.isLetter() } >= 3) t else ""
    }

    /** The year at the front of a folder's name ("2024 - Rinsed"), or "". */
    fun yearIn(name: String): String =
        Regex("^((19|20)\\d{2})\\s*[-–.:]").find(name.trim())?.groupValues?.get(1).orEmpty()

    /**
     * Finds the books in your Drive: audiobooks among the files the music scan found (in a book folder, an .m4b, or
     * marked Audiobook), and EPUB, PDF, text and comic files (PDF and text only inside a book folder).
     */
    suspend fun findInDrive() =
        withContext(Dispatchers.IO) {
            if (looking) return@withContext
            looking = true
            lookingWords = "Looking for books in your Drive"
            // The accounts that couldn't be looked in: what was found in those before stays on the list.
            val unread = Scanner.missedFrom + Google.booksSignedOut().map { "Google: $it" }
            val lost = unread.toHashSet()
            if (Scanner.data.tracks.isEmpty()) lost += Sources.mainName()
            try {
                val d = Scanner.data
                val inBooks = bookFolders(d)
                val byId = d.folders.associateBy { it.id }
                val found = ArrayList<Book>()
                parentOf.clear()
                extras.clear()
                sounds.clear()
                for (t in d.tracks) t.folderId?.let { parentOf[t.id] = it }
                // Audiobooks: one book per .m4b file, else one per folder (CD 1, CD 2... folders join their parent's
                // book).
                val vault = vaultFolders(d.folders)
                val audio = d.tracks.filter {
                    isBookTrack(it, inBooks) && it.folderId !in vault && isSound(it.fileName, it.mime)
                }
                for (t in audio) sounds[t.id] = SoundFile(t.fileName, t.mime, t.size)
                val loose =
                    audio
                        .groupBy { it.folderId }
                        .filter { (id, files) ->
                            eachABook(byId[id]?.name.orEmpty(), files.map { it.fileName }, files.map { it.album })
                        }
                        .keys
                val (single, inFolders) =
                    audio.partition {
                        it.folderId in loose ||
                            it.fileName.lowercase().endsWith(".m4b") &&
                            audio.count { o -> o.folderId == it.folderId } == 1 ||
                            it.fileName.lowercase().endsWith(".m4b") && it.durationMs > 3 * 3_600_000L
                    }
                for (t in single) {
                    val (a, ti) = split(t.fileName)
                    val singleTitle =
                        t.album.takeUnless { it.isBlank() || generic(it) }
                            ?: t.title.takeUnless { it.isBlank() || generic(it) }
                            ?: ti.ifBlank { t.album.ifBlank { "Audiobook" } }
                    val singleSeries = seriesFrom(singleTitle, "", "", "")
                    found +=
                        Book(
                            series = singleSeries?.first,
                            seriesNo = singleSeries?.second,
                            narrator = t.composer?.trim()?.ifEmpty { null },
                            id = "f:" + t.id,
                            title = singleTitle,
                            author = t.albumArtist.ifBlank { t.artist }.ifBlank { a },
                            kind = "audio",
                            parts = listOf(Part(t.title.ifBlank { ti }, "drive:" + t.id, t.durationMs)),
                            from = "Drive",
                            cover = Scanner.artForTrack(t)?.path.orEmpty(),
                            year = if (t.year > 0) t.year.toString() else "",
                        )
                }
                val groups = inFolders.groupBy { t ->
                    val f = t.folderId?.let { byId[it] }
                    if (f != null && partFolder.matches(f.name.trim()) && f.parent != null) f.parent
                    else t.folderId ?: "root"
                }
                for ((folderId, files) in groups) {
                    val f = byId[folderId]
                    val sorted =
                        files.sortedWith(
                            compareBy<Track>(
                                { it.folderId?.let { id -> byId[id]?.name }.orEmpty() },
                                { it.discNo },
                                { it.trackNo },
                                { natural(it.fileName) },
                            )
                        )
                    val albumTag =
                        files
                            .map { it.album.trim() }
                            .filter { it.isNotEmpty() }
                            .groupingBy { it }
                            .eachCount()
                            .maxByOrNull { it.value }
                            ?.key
                            .orEmpty()
                    val artistTag =
                        files
                            .map { it.albumArtist.ifBlank { it.artist }.trim() }
                            .filter { it.isNotEmpty() }
                            .groupingBy { it }
                            .eachCount()
                            .maxByOrNull { it.value }
                            ?.key
                            .orEmpty()
                    val (fa, ft) = inFolder(f?.name.orEmpty(), files.map { it.fileName })
                    val parentName = f?.parent?.let { byId[it] }?.name.orEmpty()
                    val author =
                        artistTag
                            .ifEmpty { fa }
                            .ifEmpty {
                                if (parentName.isNotEmpty() && !isBookFolderName(parentName)) parentName else ""
                            }
                    val bookTitle =
                        clean(albumTag)
                            .takeUnless { generic(it) }
                            .orEmpty()
                            .ifEmpty { ft.takeUnless { generic(it) }.orEmpty() }
                            .ifEmpty { sharedName(files.map { it.title.ifBlank { it.fileName } }) }
                            .ifEmpty { sharedName(files.map { it.fileName }) }
                            .ifEmpty { split(sorted.first().fileName).second }
                            .ifEmpty { "Audiobook" }
                    val ser = seriesFrom(bookTitle, f?.name.orEmpty(), parentName, author)
                    // Audiobooks usually carry the reader's name as the composer.
                    val reader =
                        files
                            .mapNotNull { it.composer?.trim()?.takeIf { c -> c.isNotEmpty() } }
                            .groupingBy { it }
                            .eachCount()
                            .maxByOrNull { it.value }
                            ?.key
                    found +=
                        Book(
                            series = ser?.first,
                            seriesNo = ser?.second?.ifEmpty { null },
                            narrator = reader,
                            id = "d:$folderId",
                            title = bookTitle,
                            author = author,
                            kind = "audio",
                            parts =
                                sorted.mapIndexed { i, t ->
                                    Part(
                                        t.title.ifBlank { split(t.fileName).second }.ifBlank { "Part " + (i + 1) },
                                        "drive:" + t.id,
                                        t.durationMs,
                                    )
                                },
                            from = "Drive",
                            cover = sorted.firstNotNullOfOrNull { Scanner.artForTrack(it)?.path }.orEmpty(),
                            year =
                                files
                                    .firstOrNull { it.year > 0 }
                                    ?.year
                                    ?.toString()
                                    .orEmpty()
                                    .ifEmpty { yearIn(f?.name.orEmpty()) },
                        )
                }
                // Ebooks.
                lookingWords = "Looking for ebooks in your Drive"
                val files = runCatching {
                    Drive.listAll(EBOOK_QUERY)
                }
                    .getOrElse {
                        Scanner.note("books: ebooks couldn't be read: " + (it.message ?: it.javaClass.simpleName))
                        lost += Sources.mainName()
                        emptyList()
                    }
                for (fi in files) {
                    val lower = fi.name.lowercase()
                    val kind =
                        when {
                            lower.endsWith(".epub") || fi.mime == "application/epub+zip" -> "epub"
                            lower.endsWith(".cbz") -> "cbz"
                            lower.endsWith(".pdf") -> "pdf"
                            lower.endsWith(".txt") -> "txt"
                            else -> continue
                        }
                    if ((kind == "pdf" || kind == "txt") && (fi.parent == null || fi.parent !in inBooks)) continue
                    fi.parent?.let { parentOf[fi.id] = it }
                    val (a, ti) = split(fi.name)
                    val ebookSeries = seriesFrom(ti, "", byId[fi.parent ?: ""]?.name.orEmpty(), a)
                    found +=
                        Book(
                            id = "e:" + fi.id,
                            title = ti,
                            author = a,
                            kind = kind,
                            src = "drive:" + fi.id,
                            from = "Drive",
                            series = ebookSeries?.first,
                            seriesNo = ebookSeries?.second?.ifEmpty { null },
                        )
                }
                Sources.record(Sources.mainName(), "books", found.size)
                // The pictures and text files sitting in the main Drive's book folders, for covers and details.
                runCatching { extras += folderExtras(found.mapNotNull { folderOf(it) }.distinct(), null) }
                // Books in the other Google accounts ticked for Books.
                for (who in Google.accountsFor("books")) {
                    lookingWords = "Looking for books in $who"
                    runCatching {
                        booksIn(who).also { b ->
                            found += b
                            Sources.record("Google: $who", "books", b.size)
                            runCatching { extras += folderExtras(b.mapNotNull { folderOf(it) }.distinct(), who) }
                        }
                    }
                        .onFailure {
                            lost += "Google: $who"
                            Scanner.note("books: $who couldn't be read: " + (it.message ?: it.javaClass.simpleName))
                            Sources.record("Google: $who", "books", 0, it.message ?: it.javaClass.simpleName)
                        }
                }
                for (a in Odr.accountsFor("books")) {
                    lookingWords = "Looking for books in OneDrive"
                    runCatching {
                        withContext(Dispatchers.IO) { booksInList(Odr.listAll(a, "books"), "OneDrive " + a.label) }
                            .also {
                                found += it
                                Sources.record("OneDrive: " + a.label, "books", it.size)
                            }
                    }
                        .onFailure {
                            lost += "OneDrive: " + a.label
                            Scanner.note(
                                "books: OneDrive " +
                                    a.label +
                                    " couldn't be read: " +
                                    (it.message ?: it.javaClass.simpleName)
                            )
                            Sources.record("OneDrive: " + a.label, "books", 0, it.message ?: it.javaClass.simpleName)
                        }
                }
                for (a in Dbx.accountsFor("books")) {
                    lookingWords = "Looking for books in Dropbox"
                    runCatching {
                        withContext(Dispatchers.IO) { booksInDbx(a) }
                            .also {
                                found += it
                                Sources.record("Dropbox: " + a.label, "books", it.size)
                            }
                    }
                        .onFailure {
                            lost += "Dropbox: " + a.label
                            Scanner.note(
                                "books: Dropbox " +
                                    a.label +
                                    " couldn't be read: " +
                                    (it.message ?: it.javaClass.simpleName)
                            )
                            Sources.record("Dropbox: " + a.label, "books", 0, it.message ?: it.javaClass.simpleName)
                        }
                }
                for (a in Dav.accountsFor("books")) {
                    lookingWords = "Looking for books in " + a.label
                    runCatching {
                        withContext(Dispatchers.IO) { booksInDav(a) }
                            .also {
                                found += it
                                Sources.record(a.label, "books", it.size)
                            }
                    }
                        .onFailure {
                            lost += a.label
                            Scanner.note(
                                "books: " + a.label + " couldn't be read: " + (it.message ?: it.javaClass.simpleName)
                            )
                            Sources.record(a.label, "books", 0, it.message ?: it.javaClass.simpleName)
                        }
                }
                // A picture in a book's folder is its cover, and a text file beside it its details; such a text file
                // isn't a book.
                lookingWords = "Reading covers and details in the book folders"
                val unique = once(found)
                val filled = runCatching {
                    fromFolders(unique)
                }
                    .getOrElse {
                        Scanner.note("books: folder covers couldn't be read: " + it.message)
                        unique
                    }
                found.clear()
                found += filled
                // Keep what was found before (looked-up covers and details), drop Drive books no longer there.
                val before = books.associateBy { it.id }
                val off = takenOff()
                val merged = found.filter { it.id !in off }.map { n ->
                    val o = before[n.id] ?: return@map n.copy(added = System.currentTimeMillis())
                    // What a look-up made of a folder's name ("eBooks") was some other book.
                    if (generic(o.title)) return@map n.copy(added = o.added)
                    // The name as read now, with what a look-up found kept. A look-up that found nothing is tried again
                    // with the cleaner
                    // name. Chapters found inside a one-file book are kept, as the scan only sees the one file.
                    val keptParts =
                        if (n.parts.size == 1 && o.parts.size > 1 && o.parts.all { it.src == n.parts[0].src }) o.parts
                        else n.parts
                    val found = o.looked && (o.cover.isNotEmpty() || o.about.isNotEmpty())
                    n.copy(
                        author = n.author.ifBlank { o.author },
                        cover = o.cover.ifEmpty { n.cover },
                        about = o.about.ifEmpty { n.about },
                        year = o.year.ifEmpty { n.year },
                        looked = found,
                        added = o.added,
                        parts = keptParts,
                        chapterLook = if (keptParts === o.parts) o.chapterLook else null,
                    )
                }
                val had = books.size
                books = after(books, merged) { Sources.whereFrom(it) in lost }
                save()
                if (lost.isNotEmpty())
                    Scanner.note("books: not looked in: " + lost.joinToString())
                Scanner.note("books: $had before the look, " + books.size + " after")
                if (lost.isEmpty())
                    lookPrefs().edit().putLong("at", System.currentTimeMillis()).putInt("by", BUILD).apply()
                Scanner.note(
                    "books: " +
                        merged.count { it.audio } +
                        " audiobooks and " +
                        merged.count { !it.audio } +
                        " ebooks in the Drive"
                )
                // Those used last are the newest in the record, so the report always has them.
                for (b in merged.filter { it.audio }.sortedBy { place(it.id).at }.takeLast(MOST_NOTED)) Scanner.note(
                    "audiobook: " + b.title + " · " + b.author + " · " + madeOf(b)
                )
                // Covers and details for new ones, a few at a time.
                lookingWords = "Finding covers and details"
                for (b in books.filter { !it.looked }.take(40)) lookUp(b)
            } finally {
                looking = false
                lookingWords = ""
            }
        }

    /**
     * The books in another Google account given to Books: every folder of sound files is a book (CD 1, CD 2... folders
     * joining their parent's), a lone .m4b file a book of its own, and every ebook. Read from the file names, as these
     * files aren't in the music scan; lengths come when each is played. Each file is remembered with its account.
     */
    private suspend fun booksIn(who: String): List<Book> {
        val folders = Drive.listAll("trashed = false and mimeType = 'application/vnd.google-apps.folder'", who)
        val audio = Drive.listAll("trashed = false and (mimeType contains 'audio/' or name contains '.m4b')", who)
        val ebooks = Drive.listAll(EBOOK_QUERY, who)
        Google.remember(who, audio.map { it.id } + ebooks.map { it.id }, "books")
        return booksFrom(folders, audio, ebooks).also { Scanner.note("books: " + it.size + " found in " + who) }
    }

    /** The books in a Dropbox account given Books, found the same way. */
    private fun booksInDbx(a: Dbx.Account): List<Book> = booksInList(Dbx.listAll(a, "books"), "Dropbox " + a.label)

    /** The books in a WebDAV account given Books, found the same way. */
    private fun booksInDav(a: Dav.Account): List<Book> = booksInList(Dav.listAll(a, "books"), a.label)

    private fun booksInList(all: List<Drive.FileInfo>, label: String): List<Book> {
        synchronized(extras) {
            extras +=
                all.filter {
                        it.parent != null && (it.mime.startsWith("image/") || it.name.lowercase().endsWith(".txt"))
                    }
                    .map { if (it.name.lowercase().endsWith(".txt")) it.copy(mime = "text/plain") else it }
        }
        val folders = all.filter { it.mime == "application/vnd.google-apps.folder" }
        val audio = all.filter { it.mime.startsWith("audio/") || it.name.lowercase().endsWith(".m4b") }
        val ebooks = all.filter { n -> listOf(".epub", ".pdf", ".cbz", ".txt").any { n.name.lowercase().endsWith(it) } }
        return booksFrom(folders, audio, ebooks).also { Scanner.note("books: " + it.size + " found in " + label) }
    }

    /**
     * Each file in one book, and each book once: an account given both Music and Books is looked through twice, and the
     * music's look, which knows more of each file, comes first.
     */
    fun once(found: List<Book>): List<Book> {
        val seen = HashSet<String>()
        return found
            .filter { b -> (if (b.audio) b.parts.map { it.src } else listOf(b.src)).count { seen.add(it) } > 0 }
            .distinctBy { it.id }
    }

    /**
     * The books after a look: the Drive's are those [found], and also those had before in an account that couldn't be
     * looked in ([unread]), as they may still be there.
     */
    fun after(before: List<Book>, found: List<Book>, unread: (Book) -> Boolean): List<Book> {
        val ids = found.map { it.id }.toSet()
        return before.filter { it.from != "Drive" } +
            found +
            before.filter { it.from == "Drive" && it.id !in ids && unread(it) }
    }

    private fun lookPrefs() = app.getSharedPreferences("book-looks", Context.MODE_PRIVATE)

    private const val BUILD = BuildConfig.VERSION_CODE
    private const val EVERY = 6 * 3_600_000L

    /** Whether to look again at [now]: six hours after the last whole look, or when that was by another version. */
    fun due(at: Long, by: Int, now: Long): Boolean = by != BUILD || now - at !in 0..EVERY

    /** Looks for the books again when it is due, so that ones gone from the Drive leave the list. */
    suspend fun lookIfDue() {
        if (!::app.isInitialized) return
        val p = lookPrefs()
        if (due(p.getLong("at", 0), p.getInt("by", 0), System.currentTimeMillis())) findInDrive()
    }

    /** A sound file as its Drive tells of it, for the report. */
    private class SoundFile(val name: String, val mime: String, val size: Long)

    private val sounds = HashMap<String, SoundFile>()

    /** How many audiobooks the report tells of. */
    private const val MOST_NOTED = 40

    /** What an audiobook was made from: how many files, their size, and the name and kind of the first. */
    private fun madeOf(b: Book): String {
        val files = b.parts.map { it.src.removePrefix("drive:") }.distinct().mapNotNull { sounds[it] }
        val first = files.firstOrNull() ?: return "files not known"
        return listOf(
                files.size.toString() + if (files.size == 1) " file" else " files",
                String.format("%.1f MB", files.sumOf { it.size } / 1_000_000f),
                first.name,
                first.mime,
            )
            .joinToString(" · ")
    }

    // Each book file's folder, and the pictures and text files in book folders, gathered while looking for books.
    private val parentOf = HashMap<String, String>()
    private val extras = ArrayList<Drive.FileInfo>()

    /** The folder a book sits in: a folder book's own, else its file's. */
    private fun folderOf(b: Book): String? {
        if (b.id.startsWith("d:")) return b.id.removePrefix("d:")
        val src = (b.parts.firstOrNull()?.src ?: b.src).removePrefix("drive:")
        return parentOf[src]
    }

    /** The pictures and text files in [folders] of a Google account (null: the main one), a few folders a question. */
    private suspend fun folderExtras(folders: List<String>, who: String?): List<Drive.FileInfo> {
        val out = ArrayList<Drive.FileInfo>()
        for (chunk in folders.chunked(25)) {
            val q =
                "trashed = false and (mimeType contains 'image/' or mimeType = 'text/plain') and (" +
                    chunk.joinToString(" or ") { "'$it' in parents" } +
                    ")"
            out += Drive.listAll(q, who)
        }
        return out
    }

    /**
     * Covers and details from the pictures and text files in each book's folder; those text files are left out as
     * books.
     */
    private suspend fun fromFolders(found: List<Book>): List<Book> {
        val byFolder = extras.filter { it.parent != null }.groupBy { it.parent!! }
        val bookFoldersWithMore = found.filter { it.kind != "txt" }.mapNotNull { folderOf(it) }.toSet()
        val out = ArrayList<Book>()
        for (b in found) {
            val folder = folderOf(b)
            // A text file in a folder that also holds an audiobook or other book is that book's details, not a book.
            if (b.kind == "txt" && folder != null && folder in bookFoldersWithMore) continue
            val here = folder?.let { byFolder[it] }.orEmpty()
            var book = b
            if (here.isNotEmpty()) {
                if (book.cover.isEmpty() || (!book.cover.startsWith("http") && !File(book.cover).exists())) {
                    val pic =
                        here
                            .filter { it.mime.startsWith("image/") }
                            .sortedBy { f ->
                                val n = f.name.lowercase()
                                when {
                                    "cover" in n -> 0
                                    "front" in n || "folder" in n -> 1
                                    Catalogue.compact(n).contains(Catalogue.compact(b.title)) -> 2
                                    else -> 3
                                }
                            }
                            .firstOrNull()
                    if (pic != null) {
                        val target =
                            File(
                                app.filesDir,
                                "bookcovers/" +
                                    hashOf(b.id) +
                                    "." +
                                    pic.name.substringAfterLast('.', "jpg").lowercase().take(4),
                            )
                        if (!target.exists() || target.length() == 0L) runCatching { Drive.download(pic.id, target) }
                        if (target.exists() && target.length() > 0) book = book.copy(cover = target.path)
                    }
                }
                if (book.about.isBlank()) {
                    val txt = here.firstOrNull { it.mime == "text/plain" && it.size in 1..200_000 }
                    if (txt != null) {
                        val target = File(app.cacheDir, "bookinfo/" + hashOf(txt.id) + ".txt")
                        runCatching { Drive.download(txt.id, target) }
                        val words = runCatching {
                            target.readText().replace("\r", "").trim().take(4000)
                        }
                            .getOrDefault("")
                        if (words.isNotEmpty()) book = book.copy(about = words)
                    }
                }
            }
            out += book
        }
        return out
    }

    private fun hashOf(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    private fun booksFrom(
        folders: List<Drive.FileInfo>,
        allAudio: List<Drive.FileInfo>,
        ebooks: List<Drive.FileInfo>,
    ): List<Book> {
        val byId = folders.associateBy { it.id }
        val vault = vaultFolders(folders.map { Folder(it.id, it.name, it.parent) })
        val (audio, others) =
            allAudio.filter { it.parent !in vault }.partition { isSound(it.name, it.mime) }
        if (others.isNotEmpty())
            Scanner.note(
                "books: " +
                    others.size +
                    " files aren't sound: " +
                    others.take(6).joinToString { it.name + " " + it.mime }
            )
        for (f in audio) sounds[f.id] = SoundFile(f.name, f.mime, f.size)
        for (f in audio + ebooks) f.parent?.let { parentOf[f.id] = it }
        val out = ArrayList<Book>()
        val loose =
            audio
                .groupBy { it.parent }
                .filter { (id, files) -> eachABook(byId[id]?.name.orEmpty(), files.map { it.name }) }
                .keys
        val (single, rest) =
            audio.partition {
                it.parent in loose ||
                    it.name.lowercase().endsWith(".m4b") && audio.count { o -> o.parent == it.parent } == 1
            }
        for (f in single) {
            val (a, ti) = split(f.name)
            val parentName = f.parent?.let { byId[it] }?.name.orEmpty()
            val ser = seriesFrom(ti, "", parentName, a)
            out +=
                Book(
                    id = "f:" + f.id,
                    title = ti,
                    author =
                        a.ifEmpty { if (parentName.isNotEmpty() && !isBookFolderName(parentName)) parentName else "" },
                    kind = "audio",
                    parts = listOf(Part(ti, "drive:" + f.id, 0)),
                    from = "Drive",
                    series = ser?.first,
                    seriesNo = ser?.second?.ifEmpty { null },
                )
        }
        val groups = rest.groupBy { f ->
            val p = f.parent?.let { byId[it] }
            if (p != null && partFolder.matches(p.name.trim()) && p.parent != null) p.parent else f.parent ?: "root"
        }
        for ((folderId, files) in groups) {
            val fo = byId[folderId]
            val sorted =
                files.sortedWith(
                    compareBy<Drive.FileInfo>(
                        { it.parent?.let { id -> byId[id]?.name }.orEmpty() },
                        { natural(it.name) },
                    )
                )
            val (fa, ft) = inFolder(fo?.name.orEmpty(), files.map { it.name })
            val parentName = fo?.parent?.let { byId[it] }?.name.orEmpty()
            val author = fa.ifEmpty { if (parentName.isNotEmpty() && !isBookFolderName(parentName)) parentName else "" }
            val title =
                ft.takeUnless { generic(it) }
                    .orEmpty()
                    .ifEmpty { sharedName(files.map { it.name }) }
                    .ifEmpty { split(sorted.first().name).second }
                    .ifEmpty { "Audiobook" }
            val ser = seriesFrom(title, fo?.name.orEmpty(), parentName, author)
            out +=
                Book(
                    id = "d:$folderId",
                    title = title,
                    author = author,
                    kind = "audio",
                    parts =
                        sorted.mapIndexed { i, f ->
                            Part(split(f.name).second.ifBlank { "Part " + (i + 1) }, "drive:" + f.id, 0)
                        },
                    from = "Drive",
                    series = ser?.first,
                    seriesNo = ser?.second?.ifEmpty { null },
                )
        }
        for (fi in ebooks) {
            val lower = fi.name.lowercase()
            val kind =
                when {
                    lower.endsWith(".epub") || fi.mime == "application/epub+zip" -> "epub"
                    lower.endsWith(".cbz") -> "cbz"
                    lower.endsWith(".pdf") -> "pdf"
                    lower.endsWith(".txt") -> "txt"
                    else -> continue
                }
            val (a, ti) = split(fi.name)
            val ser = seriesFrom(ti, "", fi.parent?.let { byId[it] }?.name.orEmpty(), a)
            out +=
                Book(
                    id = "e:" + fi.id,
                    title = ti,
                    author = a,
                    kind = kind,
                    src = "drive:" + fi.id,
                    from = "Drive",
                    series = ser?.first,
                    seriesNo = ser?.second?.ifEmpty { null },
                )
        }
        return out
    }

    /**
     * The series a book is in, and its number in it: from the title ("Dune, Book 2", "Dune #2", "Dune 2 - Messiah") or,
     * failing that, the folder the book's folder sits in ("Author/Series/02 - Title"), when that folder isn't the
     * author's name or a books folder. Its number from the title or the folder's own name ("02 - Title", "Book 2").
     */
    fun seriesFrom(title: String, folderName: String, parentName: String, author: String): Pair<String, String>? {
        Regex("^(.+?)[,:]?\\s*(?:\\(|\\[)?\\s*(?:book|vol\\.?|volume|part|#)\\s*(\\d+)", RegexOption.IGNORE_CASE)
            .find(title)
            ?.let { m ->
                val name = m.groupValues[1].trim().trimEnd(',', '-', ':', '(', '[').trim()
                if (name.length >= 2) return name to m.groupValues[2].trimStart('0').ifEmpty { "0" }
            }
        Regex("\\((.+?)\\s*(?:#|,\\s*book)\\s*(\\d+)\\)", RegexOption.IGNORE_CASE).find(title)?.let { m ->
            return m.groupValues[1].trim() to m.groupValues[2].trimStart('0').ifEmpty { "0" }
        }
        val parent = parentName.trim()
        if (parent.isEmpty() || isBookFolderName(parent) || Catalogue.compact(parent) == Catalogue.compact(author))
            return null
        val no =
            Regex("^(?:book\\s*)?(\\d{1,3})\\b", RegexOption.IGNORE_CASE)
                .find(folderName.trim())
                ?.groupValues
                ?.get(1)
                ?.trimStart('0')
                .orEmpty()
        return parent to no
    }

    /** Every series with its books in order (by their number, then their year). */
    fun allSeries(): List<Pair<String, List<Book>>> =
        books
            .filter { !it.series.isNullOrBlank() }
            .groupBy { it.series!!.trim() }
            .map { (name, list) ->
                name to
                    list.sortedWith(
                        compareBy({ it.seriesNo?.toIntOrNull() ?: 999 }, { it.year }, { natural(it.title) })
                    )
            }
            .sortedBy { Library.sortName(it.first) }

    /** How far through a series: books finished, and how many there are. */
    fun seriesDone(list: List<Book>): Int = list.count { place(it.id).done }

    /** Sorts "Chapter 2" before "Chapter 10". */
    fun natural(s: String): String = s.lowercase().replace(Regex("\\d+")) { it.value.padStart(8, '0') }

    // Audiobooks on the phone, to play with no internet

    private fun audioFolder(id: String) = File(folder, "audio/" + id.replace(Regex("[^A-Za-z0-9_-]"), "_"))

    private fun remote(src: String) = src.startsWith("drive:") || src.startsWith("http")

    /** The phone's copy of chapter [i]'s file, if downloaded. */
    fun localPart(b: Book, i: Int): File? {
        val p = b.parts.getOrNull(i) ?: return null
        if (!remote(p.src)) return null
        val stem = Integer.toHexString(p.src.hashCode())
        return audioFolder(b.id).listFiles()?.firstOrNull {
            it.nameWithoutExtension == stem && !it.name.endsWith(".part")
        }
    }

    fun isDownloaded(b: Book): Boolean =
        b.parts.isNotEmpty() && b.parts.indices.all { localPart(b, it) != null || !remote(b.parts[it].src) }

    /** Whether this book is wanted on the phone (asked for on any of your devices). */
    fun downloadWanted(id: String): Boolean = Sync.get("book:dl:$id") == "1"

    fun wantDownload(id: String, on: Boolean) {
        runCatching { Sync.put("book:dl:$id", if (on) "1" else "") }
        if (!on) {
            audioFolder(id).deleteRecursively()
            changes++
        }
    }

    var downloading by mutableStateOf<Map<String, Int>>(emptyMap())
        private set

    /** Downloads the book's files one at a time, each with the pictures inside taken out (the sound untouched). */
    suspend fun download(b: Book) =
        withContext(Dispatchers.IO) {
            if (b.id in downloading) return@withContext
            val dir = audioFolder(b.id).apply { mkdirs() }
            val files = b.parts.map { it.src }.distinct().filter { remote(it) }
            downloading = downloading + (b.id to 0)
            try {
                for ((n, src) in files.withIndex()) {
                    val stem = Integer.toHexString(src.hashCode())
                    if (dir.listFiles()?.any { it.nameWithoutExtension == stem && !it.name.endsWith(".part") } == true)
                        continue
                    val part = File(dir, "$stem.part")
                    if (src.startsWith("drive:")) {
                        Drive.downloadWhole(
                            src.removePrefix("drive:"),
                            part,
                            Google.tokenFor(src.removePrefix("drive:")) ?: throw Drive.SignedOut(),
                        )
                    } else {
                        Drive.http
                            .newCall(Request.Builder().url(src).header("User-Agent", "KueSounds/1.0").build())
                            .execute()
                            .use { r ->
                                if (!r.isSuccessful) throw IOException("HTTP " + r.code)
                                part.outputStream().use { r.body.byteStream().copyTo(it) }
                            }
                    }
                    val ending =
                        Library.ending(src.substringAfterLast('/'))
                            .ifEmpty {
                                Scanner.data.tracks
                                    .firstOrNull { "drive:" + it.id == src }
                                    ?.let { Library.ending(Library.realName(it)) }
                                    .orEmpty()
                            }
                            .ifEmpty { "mp3" }
                    val f = File(dir, "$stem.$ending")
                    part.renameTo(f)
                    Shrink.withoutPictures(f)
                    downloading = downloading + (b.id to ((n + 1) * 100 / files.size.coerceAtLeast(1)))
                    changes++
                }
            } finally {
                downloading = downloading - b.id
                changes++
            }
        }

    // Covers and details

    private fun getJson(url: String): JsonObject? = runCatching {
        val req =
            Request.Builder()
                .url(url)
                .header("User-Agent", "KueSounds/1.0 (https://github.com/kevinquinnart-bit/Kue)")
                .build()
        Drive.http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) null else JsonParser.parseString(r.body.string()).asJsonObject
        }
    }
        .getOrNull()

    private fun str(o: JsonObject?, key: String): String =
        o?.get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    /** Looks a book up in Google Books, then Open Library: its cover, author, year and what it is about. */
    suspend fun lookUp(b: Book): Book =
        withContext(Dispatchers.IO) {
            // A name that is no book's finds some other book.
            if (generic(b.title)) return@withContext b.copy(looked = true).also { if (get(b.id) != null) put(it) }
            val title = b.title.replace(Regex("\\s*[(\\[].*?[)\\]]"), "").trim()
            var cover = ""
            var about = ""
            var year = ""
            var author = b.author
            val q = "intitle:" + title + if (b.author.isNotBlank()) " inauthor:" + b.author else ""
            val g =
                getJson(
                    "https://www.googleapis.com/books/v1/volumes"
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("q", q)
                        .addQueryParameter("maxResults", "5")
                        .addQueryParameter("printType", "books")
                        .build()
                        .toString()
                )
            val vol =
                g?.getAsJsonArray("items")
                    ?.map { it.asJsonObject.getAsJsonObject("volumeInfo") }
                    ?.firstOrNull { v ->
                        Catalogue.compact(str(v, "title")).let { t ->
                            t.isNotEmpty() &&
                                (t.contains(Catalogue.compact(title)) || Catalogue.compact(title).contains(t))
                        }
                    }
            if (vol != null) {
                about = str(vol, "description")
                year = str(vol, "publishedDate").take(4)
                if (author.isBlank()) author = vol.getAsJsonArray("authors")?.firstOrNull()?.asString.orEmpty()
                cover =
                    vol.getAsJsonObject("imageLinks")
                        ?.let { str(it, "thumbnail").ifEmpty { str(it, "smallThumbnail") } }
                        .orEmpty()
                        .replace("http://", "https://")
                        .replace("&edge=curl", "")
                        .replace("zoom=1", "zoom=0")
            }
            if (cover.isEmpty()) {
                val ol =
                    getJson(
                        "https://openlibrary.org/search.json"
                            .toHttpUrl()
                            .newBuilder()
                            .addQueryParameter("title", title)
                            .apply { if (b.author.isNotBlank()) addQueryParameter("author", b.author) }
                            .addQueryParameter("limit", "3")
                            .build()
                            .toString()
                    )
                val doc = ol?.getAsJsonArray("docs")?.firstOrNull()?.asJsonObject
                val id = doc?.get("cover_i")?.takeIf { it.isJsonPrimitive }?.asLong
                if (id != null) cover = "https://covers.openlibrary.org/b/id/$id-L.jpg"
                if (year.isEmpty())
                    year = doc?.get("first_publish_year")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                if (author.isBlank()) author = doc?.getAsJsonArray("author_name")?.firstOrNull()?.asString.orEmpty()
            }
            val now = get(b.id) ?: b
            val done =
                now.copy(
                    cover =
                        if (now.cover.isNotEmpty() && (now.from != "Drive" || File(now.cover).exists())) now.cover
                        else cover.ifEmpty { now.cover },
                    about =
                        now.about.ifEmpty {
                            Html.fromHtml(about, Html.FROM_HTML_MODE_COMPACT).toString().trim()
                        },
                    year = now.year.ifEmpty { year },
                    author = now.author.ifBlank { author },
                    looked = true,
                )
            if (get(b.id) != null) put(done)
            done
        }

    // Books added from the phone

    /** Adds a book file picked on the phone (or opened with KueSounds): kept where it is, read in place. */
    fun addFromPhone(uri: Uri): Book? {
        val cr = app.contentResolver
        runCatching { cr.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        var name = ""
        var size = 0L
        runCatching {
            cr.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        .takeIf { it >= 0 }
                        ?.let { name = c.getString(it).orEmpty() }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
                }
            }
        }
        val type = cr.getType(uri).orEmpty()
        val lower = name.lowercase()
        val kind =
            when {
                lower.endsWith(".epub") || type == "application/epub+zip" -> "epub"
                lower.endsWith(".pdf") || type == "application/pdf" -> "pdf"
                lower.endsWith(".cbz") -> "cbz"
                lower.endsWith(".txt") || type == "text/plain" -> "txt"
                lower.endsWith(".m4b") ||
                    lower.endsWith(".mp3") ||
                    lower.endsWith(".m4a") ||
                    type.startsWith("audio/") -> "audio"
                else -> return null
            }
        val (a, t) = split(name.ifEmpty { "Book" })
        val id = "p:" + Integer.toHexString((uri.toString() + size).hashCode())
        val b =
            Book(
                id = id,
                title = t,
                author = a,
                kind = kind,
                src = if (kind == "audio") "" else uri.toString(),
                parts = if (kind == "audio") listOf(Part(t, uri.toString(), 0)) else emptyList(),
                from = "Phone",
                added = System.currentTimeMillis(),
            )
        put(get(id) ?: b)
        return get(id)
    }

    // The file of an ebook, on the phone

    /** The ebook's file to open, fetched from the Drive the first time. Null when it can't be had. */
    suspend fun fileOf(b: Book): File? =
        withContext(Dispatchers.IO) {
            when {
                b.src.startsWith("drive:") -> {
                    val f = File(folder, b.id.replace(':', '_') + "." + b.kind)
                    if (!f.exists() || f.length() == 0L) {
                        val part = File(f.path + ".part")
                        runCatching { Drive.download(b.src.removePrefix("drive:"), part) }
                            .onFailure {
                                part.delete()
                                return@withContext null
                            }
                        part.renameTo(f)
                    }
                    f
                }
                b.src.startsWith("content:") -> {
                    // Copied once, so the reader can open it as a file.
                    val f = File(app.cacheDir, "book_" + b.id.replace(':', '_') + "." + b.kind)
                    if (!f.exists() || f.length() == 0L)
                        runCatching {
                            app.contentResolver.openInputStream(Uri.parse(b.src))?.use { inp ->
                                f.outputStream().use { inp.copyTo(it) }
                            }
                        }
                            .onFailure {
                                return@withContext null
                            }
                    f.takeIf { it.exists() && it.length() > 0 }
                }
                b.src.isNotEmpty() -> File(b.src).takeIf { it.exists() }
                else -> null
            }
        }

    // Chapters inside an .m4b

    /**
     * The chapters written inside an .m4b or .m4a audiobook (the "chpl" list most audiobook makers write): each one's
     * name and where it starts. Read a piece at a time, so a long book isn't downloaded for it. Empty when there are
     * none.
     */
    fun m4bChapters(read: (Long, Int) -> ByteArray?, size: Long): List<Pair<String, Long>> {
        var pos = 0L
        var guard = 0
        while (pos + 8 <= size && guard++ < 200) {
            val head = read(pos, 16) ?: return emptyList()
            if (head.size < 8) return emptyList()
            var len = u32(head, 0)
            val type = String(head, 4, 4, Charsets.ISO_8859_1)
            var headLen = 8
            if (len == 1L && head.size >= 16) {
                len = u64(head, 8)
                headLen = 16
            }
            if (len == 0L) len = size - pos
            if (len < 8) return emptyList()
            if (type == "moov") {
                if (len > 40L * 1024 * 1024) return emptyList()
                val moov = read(pos + headLen, (len - headLen).toInt()) ?: return emptyList()
                // Nero's list first; then the chapter track that Apple's tools and most audiobook rippers write.
                return findChpl(moov, 0, moov.size).ifEmpty {
                    runCatching { chapterTrack(moov, read) }.getOrDefault(emptyList())
                }
            }
            pos += len
        }
        return emptyList()
    }

    private fun findChpl(b: ByteArray, from: Int, to: Int): List<Pair<String, Long>> {
        var p = from
        while (p + 8 <= to) {
            val len = u32(b, p).toInt()
            if (len < 8 || p + len > to) return emptyList()
            val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
            when (type) {
                "udta",
                "trak",
                "mdia",
                "minf",
                "stbl" -> findChpl(b, p + 8, p + len).let { if (it.isNotEmpty()) return it }
                "chpl" -> return parseChpl(b, p + 8, p + len)
            }
            p += len
        }
        return emptyList()
    }

    private class Box(val type: String, val start: Int, val end: Int)

    private fun boxes(b: ByteArray, from: Int, to: Int): List<Box> {
        val out = ArrayList<Box>()
        var p = from
        while (p + 8 <= to) {
            var len = u32(b, p)
            var h = 8
            if (len == 1L && p + 16 <= to) {
                len = u64(b, p + 8)
                h = 16
            }
            if (len == 0L) len = (to - p).toLong()
            if (len < h || p + len > to) break
            out += Box(String(b, p + 4, 4, Charsets.ISO_8859_1), p + h, (p + len).toInt())
            p += len.toInt()
        }
        return out
    }

    private fun child(b: ByteArray, box: Box?, vararg path: String): Box? {
        var at = box ?: return null
        for (t in path) at = boxes(b, at.start, at.end).firstOrNull { it.type == t } ?: return null
        return at
    }

    /**
     * The chapter track of an .m4b or .m4a (QuickTime's way): a text track named by another track's "chap" link, whose
     * samples are the chapter names and whose sample times are where each starts. The names are read from the file a
     * few bytes at a time.
     */
    private fun chapterTrack(moov: ByteArray, read: (Long, Int) -> ByteArray?): List<Pair<String, Long>> {
        val traks = boxes(moov, 0, moov.size).filter { it.type == "trak" }
        fun idOf(t: Box): Long {
            val h = child(moov, t, "tkhd") ?: return -1
            return if (moov[h.start].toInt() == 1) u32(moov, h.start + 20) else u32(moov, h.start + 12)
        }
        val wanted =
            traks
                .mapNotNull { child(moov, it, "tref", "chap") }
                .flatMap { c -> (c.start until c.end step 4).map { u32(moov, it) } }
                .toSet()
        val track =
            traks.firstOrNull { idOf(it) in wanted }
                ?: traks.firstOrNull { t ->
                    child(moov, t, "mdia", "hdlr")?.let {
                        String(moov, it.start + 8, 4, Charsets.ISO_8859_1) == "text"
                    } == true
                }
                ?: return emptyList()
        val mdhd = child(moov, track, "mdia", "mdhd") ?: return emptyList()
        val scale =
            (if (moov[mdhd.start].toInt() == 1) u32(moov, mdhd.start + 20) else u32(moov, mdhd.start + 12)).takeIf {
                it > 0
            } ?: return emptyList()
        val stbl = child(moov, track, "mdia", "minf", "stbl") ?: return emptyList()
        // When each sample starts.
        val stts = child(moov, stbl, "stts") ?: return emptyList()
        val starts = ArrayList<Long>()
        var t = 0L
        for (i in 0 until u32(moov, stts.start + 4).toInt()) {
            val p = stts.start + 8 + i * 8
            if (p + 8 > stts.end) break
            repeat(u32(moov, p).toInt().coerceAtMost(2000)) {
                starts += t * 1000 / scale
                t += u32(moov, p + 4)
            }
        }
        // How big each sample is, and where in the file each chunk of samples sits.
        val stsz = child(moov, stbl, "stsz") ?: return emptyList()
        val fixed = u32(moov, stsz.start + 4)
        val count = u32(moov, stsz.start + 8).toInt().coerceAtMost(starts.size)
        val sizes = (0 until count).map { if (fixed > 0) fixed else u32(moov, stsz.start + 12 + it * 4) }
        val offsets =
            child(moov, stbl, "stco")?.let { c ->
                (0 until u32(moov, c.start + 4).toInt()).map { u32(moov, c.start + 8 + it * 4) }
            }
                ?: child(moov, stbl, "co64")?.let { c ->
                    (0 until u32(moov, c.start + 4).toInt()).map { u64(moov, c.start + 8 + it * 8) }
                }
                ?: return emptyList()
        val stsc = child(moov, stbl, "stsc") ?: return emptyList()
        val runs =
            (0 until u32(moov, stsc.start + 4).toInt()).map {
                u32(moov, stsc.start + 8 + it * 12) to u32(moov, stsc.start + 12 + it * 12)
            }
        val where = ArrayList<Long>()
        for ((ci, chunkAt) in offsets.withIndex()) {
            val perChunk = runs.lastOrNull { it.first <= ci + 1 }?.second ?: 1
            var at = chunkAt
            repeat(perChunk.toInt()) {
                if (where.size < count) {
                    where += at
                    at += sizes[where.size - 1]
                }
            }
            if (where.size >= count) break
        }
        val out = ArrayList<Pair<String, Long>>()
        for (i in 0 until minOf(count, where.size, 1000)) {
            val bytes = read(where[i], sizes[i].toInt().coerceIn(2, 1024)) ?: continue
            if (bytes.size < 2) continue
            val n = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
            val name = String(bytes, 2, n.coerceAtMost(bytes.size - 2), Charsets.UTF_8).trim()
            out += name to starts[i]
        }
        return out
    }

    /** The chapters an .mp3 audiobook carries in its ID3 tag (CHAP frames): each one's name and start. */
    fun mp3Chapters(read: (Long, Int) -> ByteArray?): List<Pair<String, Long>> {
        val head = read(0, 10) ?: return emptyList()
        if (head.size < 10 || String(head, 0, 3, Charsets.ISO_8859_1) != "ID3") return emptyList()
        val version = head[3].toInt()
        fun syncsafe(b: ByteArray, p: Int) =
            ((b[p].toInt() and 0x7F) shl 21) or
                ((b[p + 1].toInt() and 0x7F) shl 14) or
                ((b[p + 2].toInt() and 0x7F) shl 7) or
                (b[p + 3].toInt() and 0x7F)
        val size = syncsafe(head, 6)
        if (size <= 0 || size > 8 * 1024 * 1024) return emptyList()
        val tag = read(10, size) ?: return emptyList()
        val out = ArrayList<Pair<String, Long>>()
        fun frames(from: Int, to: Int, each: (String, Int, Int) -> Unit) {
            var p = from
            while (p + 10 <= to) {
                val id = String(tag, p, 4, Charsets.ISO_8859_1)
                if (id[0] == ' ') break
                val len = if (version >= 4) syncsafe(tag, p + 4) else u32(tag, p + 4).toInt()
                if (len <= 0 || p + 10 + len > to) break
                each(id, p + 10, p + 10 + len)
                p += 10 + len
            }
        }
        frames(0, tag.size) { id, s, e ->
            if (id != "CHAP") return@frames
            var p = s
            while (p < e && tag[p].toInt() != 0) p++
            p++
            if (p + 16 > e) return@frames
            val start = u32(tag, p)
            var name = ""
            frames(p + 16, e) { sub, ss, se ->
                if (sub == "TIT2" && se > ss) {
                    val enc = tag[ss].toInt()
                    val cs =
                        when (enc) {
                            1 -> Charsets.UTF_16
                            2 -> Charsets.UTF_16BE
                            3 -> Charsets.UTF_8
                            else -> Charsets.ISO_8859_1
                        }
                    name = String(tag, ss + 1, se - ss - 1, cs).trim('\u0000', ' ')
                }
            }
            out += name to start
        }
        return out.sortedBy { it.second }
    }

    /**
     * Nero's chapter list: version, flags, (4 more bytes on version 1), count, then each start (in 100 ns) and name.
     */
    fun parseChpl(b: ByteArray, from: Int, to: Int): List<Pair<String, Long>> {
        var p = from
        if (p + 5 > to) return emptyList()
        val version = b[p].toInt()
        p += 4
        if (version != 0) p += 4
        if (p >= to) return emptyList()
        val n = b[p].toInt() and 0xFF
        p += 1
        val out = ArrayList<Pair<String, Long>>()
        for (i in 0 until n) {
            if (p + 9 > to) break
            val start = u64(b, p) / 10_000
            val l = b[p + 8].toInt() and 0xFF
            p += 9
            if (p + l > to) break
            out += String(b, p, l, Charsets.UTF_8).trim() to start
            p += l
        }
        return out
    }

    private fun u32(b: ByteArray, p: Int): Long =
        ((b[p].toLong() and 0xFF) shl 24) or
            ((b[p + 1].toLong() and 0xFF) shl 16) or
            ((b[p + 2].toLong() and 0xFF) shl 8) or
            (b[p + 3].toLong() and 0xFF)

    private fun u64(b: ByteArray, p: Int): Long = (u32(b, p) shl 32) or u32(b, p + 4)

    /**
     * An audiobook in one file with chapters inside: its chapters found and kept, each a part of the same file with its
     * start. Done once per book, the first time it is opened.
     */
    suspend fun findChapters(b: Book): Book =
        withContext(Dispatchers.IO) {
            if (b.parts.size != 1 || (b.chapterLook ?: 0) >= 2) return@withContext b
            val src = b.parts[0].src
            val chapters = runCatching {
                when {
                    src.startsWith("drive:") -> {
                        val id = src.removePrefix("drive:")
                        val token = Google.tokenForBlocking(id).orEmpty()
                        val size = Drive.sizeNow(id, token)
                        val read = { at: Long, n: Int ->
                            runCatching { Drive.readRange(id, at, at + n - 1, token) }.getOrNull()
                        }
                        m4bChapters(read, size).ifEmpty { mp3Chapters(read) }
                    }
                    src.startsWith("content:") ->
                        app.contentResolver
                            .openFileDescriptor(Uri.parse(src), "r")
                            ?.use { fd ->
                                FileInputStream(fd.fileDescriptor).channel.use { ch ->
                                    m4bChapters(
                                        { at, n ->
                                            val buf = ByteBuffer.allocate(n)
                                            ch.position(at)
                                            while (buf.hasRemaining() && ch.read(buf) > 0) {
                                                /* until it is full */
                                            }
                                            buf.array().copyOf(buf.position())
                                        },
                                        ch.size(),
                                    )
                                }
                            }
                            .orEmpty()
                    else ->
                        RandomAccessFile(File(src.removePrefix("file://")), "r").use { f ->
                            val read = { at: Long, n: Int ->
                                val a = ByteArray(n)
                                f.seek(at)
                                val got = f.read(a)
                                if (got <= 0) null else a.copyOf(got)
                            }
                            m4bChapters(read, f.length()).ifEmpty { mp3Chapters(read) }
                        }
                }
            }
                .getOrDefault(emptyList())
            val whole = b.parts[0].ms
            val parts =
                if (chapters.size >= 2)
                    chapters.mapIndexed { i, (name, start) ->
                        val end = chapters.getOrNull(i + 1)?.second ?: whole
                        Part(name.ifEmpty { "Chapter " + (i + 1) }, src, (end - start).coerceAtLeast(0), start)
                    }
                else listOf(b.parts[0].copy(startMs = 0))
            val done = b.copy(parts = parts, chapterLook = 2)
            Scanner.note("books: " + chapters.size + " chapters found inside " + b.title)
            if (get(b.id) != null) put(done)
            done
        }

    // Free books

    /** A free book found: from LibriVox (an audiobook) or Project Gutenberg (an ebook). */
    data class Free(
        val key: String,
        val title: String,
        val author: String,
        val cover: String,
        val audio: Boolean,
        val link: String,
        val about: String = "",
    )

    /** Free audiobooks read by LibriVox's volunteers (kept at the Internet Archive), the most listened first. */
    suspend fun librivox(query: String): List<Free> =
        withContext(Dispatchers.IO) {
            val q =
                if (query.isBlank()) "collection:(librivoxaudio)"
                else "collection:(librivoxaudio) AND (title:(" + query + ") OR creator:(" + query + "))"
            val url =
                "https://archive.org/advancedsearch.php"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", q)
                    .addQueryParameter("fl[]", "identifier")
                    .addQueryParameter("fl[]", "title")
                    .addQueryParameter("fl[]", "creator")
                    .addQueryParameter("sort[]", "downloads desc")
                    .addQueryParameter("rows", "40")
                    .addQueryParameter("output", "json")
                    .build()
            val docs =
                getJson(url.toString())?.getAsJsonObject("response")?.getAsJsonArray("docs")
                    ?: return@withContext emptyList()
            docs.mapNotNull { el ->
                val o = el.asJsonObject
                val id =
                    str(o, "identifier").ifEmpty {
                        return@mapNotNull null
                    }
                val creator =
                    o.get("creator")
                        ?.let { if (it.isJsonArray) it.asJsonArray.firstOrNull()?.asString else it.asString }
                        .orEmpty()
                Free(
                    "lv:$id",
                    str(o, "title").replace(Regex("\\s*\\(?LibriVox\\)?.*$", RegexOption.IGNORE_CASE), "").trim(),
                    creator,
                    "https://archive.org/services/img/$id",
                    true,
                    id,
                )
            }
        }

    /** Free ebooks from Project Gutenberg (through Gutendex), the most downloaded first. */
    suspend fun gutenberg(query: String): List<Free> =
        withContext(Dispatchers.IO) {
            val url =
                "https://gutendex.com/books/"
                    .toHttpUrl()
                    .newBuilder()
                    .apply { if (query.isNotBlank()) addQueryParameter("search", query) }
                    .addQueryParameter("languages", "en")
                    .build()
            val results = getJson(url.toString())?.getAsJsonArray("results") ?: return@withContext emptyList()
            results.mapNotNull { el ->
                val o = el.asJsonObject
                val formats = o.getAsJsonObject("formats") ?: return@mapNotNull null
                val epub =
                    formats.entrySet().firstOrNull { it.key.startsWith("application/epub+zip") }?.value?.asString
                        ?: return@mapNotNull null
                val author =
                    o.getAsJsonArray("authors")
                        ?.firstOrNull()
                        ?.asJsonObject
                        ?.let { str(it, "name") }
                        .orEmpty()
                        .let { n ->
                            if (n.contains(", ")) n.substringAfter(", ") + " " + n.substringBefore(", ") else n
                        }
                Free(
                    "pg:" + str(o, "id"),
                    str(o, "title"),
                    author,
                    formats.get("image/jpeg")?.asString.orEmpty(),
                    false,
                    epub,
                    o.getAsJsonArray("summaries")?.firstOrNull()?.asString.orEmpty(),
                )
            }
        }

    /** Adds a free book: a LibriVox book with its chapters, or a Gutenberg ebook fetched to the phone. */
    suspend fun addFree(f: Free): Book? =
        withContext(Dispatchers.IO) {
            get(f.key)?.let {
                return@withContext it
            }
            if (f.audio) {
                val meta = getJson("https://archive.org/metadata/" + f.link) ?: return@withContext null
                val about =
                    meta
                        .getAsJsonObject("metadata")
                        ?.get("description")
                        ?.let { if (it.isJsonArray) it.asJsonArray.firstOrNull()?.asString else it.asString }
                        .orEmpty()
                val files = meta.getAsJsonArray("files")?.map { it.asJsonObject }.orEmpty()
                fun mp3s(format: String) = files.filter {
                    str(it, "format") == format && str(it, "name").endsWith(".mp3")
                }
                val chosen =
                    mp3s("64Kbps MP3")
                        .ifEmpty { mp3s("VBR MP3") }
                        .ifEmpty { files.filter { str(it, "name").endsWith(".mp3") } }
                        .sortedBy { natural(str(it, "track").ifEmpty { str(it, "name") }) }
                if (chosen.isEmpty()) return@withContext null
                val parts = chosen.mapIndexed { i, o ->
                    val len =
                        str(o, "length").let { l ->
                            if (l.contains(':'))
                                l.split(':').fold(0.0) { acc, x -> acc * 60 + (x.toDoubleOrNull() ?: 0.0) }
                            else l.toDoubleOrNull() ?: 0.0
                        }
                    Part(
                        str(o, "title").ifEmpty { "Section " + (i + 1) },
                        "https://archive.org/download/" + f.link + "/" + Uri.encode(str(o, "name")),
                        (len * 1000).toLong(),
                    )
                }
                val b =
                    Book(
                        f.key,
                        f.title,
                        f.author,
                        "audio",
                        parts = parts,
                        cover = f.cover,
                        about = Html.fromHtml(about, Html.FROM_HTML_MODE_COMPACT).toString().trim(),
                        from = "LibriVox",
                        added = System.currentTimeMillis(),
                        looked = true,
                    )
                put(b)
                b
            } else {
                val target = File(folder, f.key.replace(':', '_') + ".epub")
                val ok = runCatching {
                    val req = Request.Builder().url(f.link).header("User-Agent", "KueSounds/1.0").build()
                    Drive.http.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) error("HTTP " + r.code)
                        target.outputStream().use { r.body.byteStream().copyTo(it) }
                    }
                }
                    .isSuccess
                if (!ok || target.length() == 0L) {
                    target.delete()
                    return@withContext null
                }
                val b =
                    Book(
                        f.key,
                        f.title,
                        f.author,
                        "epub",
                        src = target.path,
                        cover = f.cover,
                        about = f.about,
                        from = "Project Gutenberg",
                        added = System.currentTimeMillis(),
                        looked = true,
                    )
                put(b)
                b
            }
        }

    // The other book apps

    /** The book apps that keep their books to themselves: opened in their own app, or found on Google Play. */
    object Apps {
        class App(val name: String, val pkg: String, val find: (String) -> String, val what: String)

        val all =
            listOf(
                App(
                    "Kindle",
                    "com.amazon.kindle",
                    { q -> "https://www.amazon.co.uk/s?k=" + Uri.encode(q) + "&i=digital-text" },
                    "Your Kindle books",
                ),
                App(
                    "Audible",
                    "com.audible.application",
                    { q -> "https://www.audible.co.uk/search?keywords=" + Uri.encode(q) },
                    "Your Audible audiobooks",
                ),
                App(
                    "Google Play Books",
                    "com.google.android.apps.books",
                    { q -> "https://play.google.com/store/search?q=" + Uri.encode(q) + "&c=books" },
                    "Ebooks and audiobooks from Google",
                ),
                App(
                    "Spotify",
                    "com.spotify.music",
                    { q -> "spotify:search:" + Uri.encode(q) },
                    "Audiobooks with Premium",
                ),
                App(
                    "Libby",
                    "com.overdrive.mobile.android.libby",
                    { q -> "https://libbyapp.com/search/query-" + Uri.encode(q) },
                    "Free from your library",
                ),
                App(
                    "BorrowBox",
                    "",
                    { _ -> "https://play.google.com/store/search?q=BorrowBox%20Library&c=apps" },
                    "Free from UK and Irish libraries",
                ),
                App(
                    "Kobo",
                    "com.kobobooks.android",
                    { q -> "https://www.kobo.com/gb/en/search?query=" + Uri.encode(q) },
                    "Kobo ebooks and audiobooks",
                ),
            )

        fun installed(context: Context, a: App): Boolean =
            a.pkg.isNotEmpty() && context.packageManager.getLaunchIntentForPackage(a.pkg) != null

        /** Opens the app; when it isn't on the phone, its page on Google Play. */
        fun open(context: Context, a: App) {
            val launch = if (a.pkg.isNotEmpty()) context.packageManager.getLaunchIntentForPackage(a.pkg) else null
            val i =
                launch
                    ?: Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse(
                            if (a.pkg.isNotEmpty()) "https://play.google.com/store/apps/details?id=" + a.pkg
                            else a.find("")
                        ),
                    )
            runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }

        /** Looks for a book in the app's own shop or library. */
        fun find(context: Context, a: App, query: String) {
            val link = a.find(query)
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (a.pkg.isNotEmpty() && installed(context, a) && !link.startsWith("spotify:")) i.setPackage(a.pkg)
            runCatching { context.startActivity(i) }
                .onFailure {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
        }

        /** Sends an EPUB to the Kindle app (Amazon's Send to Kindle takes EPUB). */
        fun sendToKindle(context: Context, file: File): Boolean {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            val i =
                Intent(Intent.ACTION_SEND)
                    .setType("application/epub+zip")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            val kindle = all.first { it.name == "Kindle" }
            if (installed(context, kindle)) i.setPackage(kindle.pkg)
            return runCatching {
                context.startActivity(
                    if (i.`package` != null) i
                    else Intent.createChooser(i, "Send to Kindle").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
                .isSuccess
        }
    }
}
