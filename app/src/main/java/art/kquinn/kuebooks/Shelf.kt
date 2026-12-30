// v2026.12.30.6
package art.kquinn.kuebooks

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.text.Normalizer
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * One book. [account]: the Google account it is in ("" for a book on this phone). [uri]: where a phone book is (a file
 * picked, or one found in a folder picked); for a Drive book, its Drive file id; for one from Amazon, what opens it
 * there (see [Amazon.straight]), the link that leads to that, or "".
 */
data class Book(
    val id: String,
    val title: String,
    val author: String = "",
    val kind: String,
    val account: String = "",
    val uri: String,
    val size: Long = 0,
    val added: Long = 0,
    /** Set from inside the book the first time it is opened. */
    val named: Boolean = false,
)

/** Where a book was left. [part]: chapter (ebooks) or page (PDFs and comics). [parts]: how many there are. */
data class Place(
    val part: Int = 0,
    val frac: Float = 0f,
    val parts: Int = 0,
    val at: Long = 0,
    val done: Boolean = false,
    /** How far through the whole book, 0 to 1, when its words have been counted; else 0. */
    val far: Float = 0f,
)

/** A bookmark. */
data class Mark(
    val part: Int = 0,
    val frac: Float = 0f,
    val name: String = "",
    val at: Long = 0,
    /** The first letter that showed. */
    val spot: Spot? = null,
    /** The first words that showed. */
    val words: String = "",
)

/** The plain-Kotlin rules, so the checks can test them. */
object Rules {
    /** The kinds KueBooks reads, by file ending. */
    fun kindOf(name: String): String? =
        when (name.lowercase().removeSuffix(".zip").substringAfterLast('.', "")) {
            "epub" -> "epub".takeIf { !name.endsWith(".zip", true) }
            "pdf" -> "pdf".takeIf { !name.endsWith(".zip", true) }
            "cbz" -> "cbz"
            "cbr",
            "cb7",
            "cbt" -> "cbr"
            "mobi",
            "azw",
            "azw3",
            "prc",
            "kf8" -> "mobi".takeIf { !name.endsWith(".zip", true) }
            "fb2",
            "fbz" -> "fb2"
            "docx" -> "docx".takeIf { !name.endsWith(".zip", true) }
            "htm",
            "html",
            "xhtml" -> "html".takeIf { !name.endsWith(".zip", true) }
            "txt",
            "md" -> "txt".takeIf { !name.endsWith(".zip", true) }
            else -> null
        }

    /** The kinds drawn a page at a time as pictures. */
    fun isPictures(kind: String): Boolean = kind == "pdf" || kind == "cbz" || kind == "cbr"

    /**
     * The kinds that are as often papers or pages from the web as books: only those put on by hand are on the shelf.
     */
    fun byHandOnly(kind: String?): Boolean = kind == "docx" || kind == "html"

    fun kindWords(kind: String) =
        when (kind) {
            "epub",
            "mobi",
            "fb2",
            Amazon.Shop.KINDLE.kind -> "Ebook"
            "pdf" -> "PDF"
            "cbz",
            "cbr" -> "Comic"
            "docx" -> "Word"
            "html" -> "Web page"
            "txt" -> "Text"
            Audiobooks.KIND,
            Amazon.Shop.AUDIBLE.kind -> "Audiobook"
            else -> "Book"
        }

    /** A folder name that says books are kept in it: one of its words is, or ends in, a word for them. */
    fun bookFolder(name: String): Boolean = saidIn(name, listOf("book", "novel") + BY_DATE)

    private val BY_DATE = listOf("comic", "magazine", "manga")

    private fun saidIn(name: String, words: List<String>): Boolean =
        name
            .lowercase()
            .split(Regex("[^\\p{L}]+"))
            .map { it.removeSuffix("s") }
            .any { w ->
                w !in NOT_BOOKS && words.any { w.endsWith(it) }
            }

    private val NOT_BOOKS =
        setOf(
            "facebook",
            "macbook",
            "chromebook",
            "notebook",
            "netbook",
            "logbook",
            "passbook",
            "chequebook",
            "checkbook",
        )

    /**
     * Whether a file found by looking through [folders], the names of all it is in with the nearest first, is a book.
     * Ebooks and comics always are. PDFs and text files are in a folder named for books, or in one of their own
     * ([hasOwnFolder]), unless their name says they are papers. The rest are letters, bills and the like, and belong in
     * KueVault's Documents. [forBooks]: the place looked through is itself kept for books. [beside]: the names of what
     * else is known to lie in the nearest folder.
     */
    fun isBook(
        name: String,
        folders: List<String>,
        forBooks: Boolean = false,
        beside: List<String> = emptyList(),
        kind: String? = kindOf(name),
    ): Boolean =
        when (kind) {
            null,
            "docx",
            "html" -> false
            "epub",
            "mobi",
            "fb2",
            "cbr",
            "cbz" -> true
            else ->
                !isPaper(name, folders) &&
                    (folders.any { bookFolder(it) } || hasOwnFolder(name, folders, forBooks, beside))
        }

    /**
     * Whether the folder a file is in holds that one book: it is named as the book is, by author and title; or, where
     * books are kept, by either, or it holds nothing else to read and has a picture for the cover.
     */
    private fun hasOwnFolder(name: String, folders: List<String>, forBooks: Boolean, beside: List<String>): Boolean {
        val folder = folders.firstOrNull() ?: return false
        val (own, its) =
            listOf(titleOf(name), folder).map { n ->
                bare(n).split(' ').filter { it.isNotEmpty() && !it.matches(YEAR) }.toSet()
            }
        val (few, many) = if (own.size < its.size) own to its else its to own
        val same = few.sumOf { it.length } > 3 && many.containsAll(few)
        if (same && (forBooks || few.size > 2 && " - " in name && " - " in folder)) return true
        return forBooks && beside.any { isPicture(it) } && beside.count { kindOf(it) !in setOf(null, "txt") } <= 1
    }

    /** A name that begins with a whole date, as letters and statements are filed; a magazine's may too. */
    private fun isPaper(name: String, folders: List<String>): Boolean =
        DATED.containsMatchIn(name) && folders.none { saidIn(it, BY_DATE) }

    private val DATED =
        Regex("""^\s*(\d{4}[-_.]\d{1,2}[-_.]\d{1,2}|\d{1,2}[-_.]\d{1,2}[-_.]\d{4}|(19|20)\d\d[01]\d[0-3]\d)(?!\d)""")

    /**
     * Whether a text file found in a folder only tells of a book: one of a few pages, or one not much longer that lies
     * with [sound], as the words about an audiobook do, or is named as another book [beside] it is.
     */
    fun isAbout(name: String, size: Long, beside: List<String>, sound: Boolean): Boolean {
        if (kindOf(name) != "txt" || size > ABOUT) return false
        if (sound || size in 1..FEW_PAGES) return true
        val own = bare(titleOf(name))
        return beside.any { kindOf(it) !in setOf(null, "txt") && bare(titleOf(it)) == own }
    }

    /** The bytes in a text of about three pages: no book is so short. */
    const val FEW_PAGES = 6_000L

    /** The most bytes there are in a text that only tells of a book: about twenty-five pages. */
    const val ABOUT = 50_000L

    /** A file to listen to, by its ending. */
    fun isSound(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() in
            setOf("mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac", "wav", "wma", "aax")

    /** A folder that is one part of an audiobook, such as "CD 2". */
    fun isPartFolder(name: String): Boolean = name.matches(PART_FOLDER)

    private val PART_FOLDER = Regex("^(cd|disc|disk|part|vol|volume)\\s*\\d+.*$", RegexOption.IGNORE_CASE)

    /** A title from a file name: no ending, underscores and dots as spaces. */
    fun titleOf(fileName: String): String =
        fileName
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace(Regex("(?<=\\w)\\.(?=\\w)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifEmpty { fileName }

    /** How far through: 0 to 1. */
    fun progress(kind: String, p: Place): Float {
        if (p.done) return 1f
        if (p.far > 0) return p.far.coerceAtMost(1f)
        if (p.parts <= 0) return 0f
        return if (isPictures(kind)) ((p.part + 1f) / p.parts).coerceIn(0f, 1f)
        else ((p.part + p.frac) / p.parts).coerceIn(0f, 1f)
    }

    /** "New", "34%", "Finished"; how far through one from Amazon is, only its own app knows. */
    fun progressWords(kind: String, p: Place): String =
        when {
            p.done -> "Finished"
            p.at == 0L -> "New"
            Amazon.shopOf(kind) != null -> "Started"
            else -> (progress(kind, p) * 100).toInt().toString() + "%"
        }

    /** The order on the shelf: being read (newest first), then the rest by title. Finished books last. */
    fun order(books: List<Book>, places: Map<String, Place>): List<Book> =
        books.sortedWith(
            compareBy<Book>(
                { places[it.id]?.done == true },
                { -(places[it.id]?.takeIf { p -> !p.done }?.at ?: 0L) },
                { it.title.lowercase() },
            )
        )

    /** A picture, by its file's ending: a comic's page. */
    fun isPicture(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp")

    /** The words a picture beside a book has in its name when it is the cover, the surest first. */
    private val coverWords = listOf("cover", "front", "folder", "albumart")

    /**
     * Which picture in a book's folder is its cover; null when none is sure to be. [names]: every file in the folder.
     * One named after the book is; and in a folder with only this book in it, one that says it is a cover, or the only
     * picture there.
     */
    fun coverBeside(title: String, author: String, names: List<String>): String? {
        val pictures = names.filter { isPicture(it) && !it.lowercase().substringBeforeLast('.').endsWith("back") }
        fun close(t: String) = bare(t).replace(" ", "")
        val own = (listOf(title, mainTitle(title)) + namesOf(title, author).map { it.first }).map(::close).toSet()
        val besides = coverWords + close(author)
        pictures
            .firstOrNull { p ->
                val name = close(titleOf(p))
                own.any { o ->
                    val rest = name.removePrefix(o)
                    o.isNotEmpty() && (rest.isEmpty() || (rest != name && rest in besides))
                }
            }
            ?.let {
                return it
            }
        // Words about a book lie beside it as a text file, so those don't count as other books.
        val others = names.filter { kindOf(it) != null && kindOf(it) != "txt" }.distinctBy { bare(titleOf(it)) }
        if (others.size > 1 || names.count { kindOf(it) == "txt" } > 2) return null
        for (word in coverWords) pictures
            .firstOrNull { word in it.lowercase() }
            ?.let {
                return it
            }
        return pictures.singleOrNull()
    }

    /** A title without what follows its colon, semicolon or bracket. */
    fun mainTitle(title: String): String = title.split(':', ';', '(', '[').first().trim().ifEmpty { title }

    /**
     * What a book may be called and by whom: as it says, or, with no author known, from a name like "Author - Title" or
     * "Title - Author - 2024".
     */
    fun namesOf(title: String, author: String): List<Pair<String, String>> {
        val parts = title.split(" - ").map { it.trim() }.filter { it.isNotEmpty() && !it.matches(YEAR) }
        if (author.isNotBlank() || parts.size != 2) return listOf(title to author)
        return listOf(parts[1] to parts[0], parts[0] to parts[1])
    }

    private val YEAR = Regex("""\(?(?:1[5-9]|20)\d\d\)?""")

    /** Only letters and figures, in lower case and without accents, for telling whether two names are the same. */
    private fun bare(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("[\\p{M}'’]"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()

    /** Whether a book found by name is the one looked for: the same main title, and a name of its author's. */
    fun sameBook(title: String, author: String, found: String, by: List<String>): Boolean {
        fun main(t: String) = bare(mainTitle(t)).removePrefix("the ").removePrefix("a ").removePrefix("an ")
        if (main(title).isEmpty() || main(title) != main(found)) return false
        val known = bare(author).split(' ').filter { it.length > 2 }
        val names = by.flatMap { bare(it).split(' ') }
        // With no author to go by, a short title may be any of several books.
        if (known.isEmpty()) return main(title).split(' ').size > 2
        return known.any { it in names }
    }

    /** Whether two books go by the same name; one with no author given may be anyone's. */
    fun sameName(a: Book, b: Book): Boolean =
        bare(a.title) == bare(b.title) && (a.author.isBlank() || b.author.isBlank() || bare(a.author) == bare(b.author))

    /** The id of a book from [shop], made from its name. */
    fun shopId(shop: Amazon.Shop, title: String, author: String): String =
        (if (shop.listened) "a:" else "k:") + UUID.nameUUIDFromBytes((bare(title) + "|" + bare(author)).toByteArray())

    /** Natural order for page names: "page2" before "page10". */
    fun natural(name: String): String = name.lowercase().replace(Regex("\\d+")) { it.value.padStart(8, '0') }

    /** Books [search] finds: every word in the title, author or file kind. */
    fun find(books: List<Book>, search: String): List<Book> {
        val words = search.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return books
        return books.filter { b ->
            val all = (b.title + " " + b.author + " " + kindWords(b.kind) + " " + b.kind).lowercase()
            words.all { it in all }
        }
    }
}

/** The books, where each was left, and bookmarks; kept on the phone (in Android's own backup). */
object Shelf {
    val books = mutableStateListOf<Book>()
    var places by mutableStateOf<Map<String, Place>>(emptyMap())
        private set

    var told by mutableStateOf("")
    /** What is being done now (looking in Drive), shown on the front page. */
    var doing by mutableStateOf("")
    /** How many covers each book has had, for screens to follow. */
    private val coversKept = mutableStateMapOf<String, Int>()
    /** Whole-app switch, on to start: phone copies of Drive books not opened for a month are cleared. */
    var tidy by mutableStateOf(true)
        private set

    /** Whole-app switch, on to start: a swipe turns the page. Off, a chapter is scrolled. */
    var turns by mutableStateOf(true)
        private set

    /** Whole-app switch, on to start: an ebook with no cover inside is looked up by name. */
    var lookUp by mutableStateOf(true)
        private set

    /** Whole-app switch, on to start: papers, and text files that only tell of a book, are left off the shelf. */
    var onlyBooks by mutableStateOf(true)
        private set

    private val gson = Gson()
    private lateinit var app: Context

    /** Goes up when what counts as a book changes, for everything to be looked in again. */
    private const val RULES = 3

    fun ready() = ::app.isInitialized

    fun init(context: Context) {
        if (ready()) return
        app = context.applicationContext
        val p = prefs()
        tidy = p.getBoolean("tidy", true)
        turns = p.getBoolean("turns", true)
        lookUp = p.getBoolean("lookUp", true)
        onlyBooks = p.getBoolean("onlyBooks", true)
        leftOff =
            runCatching {
                gson.fromJson<Map<String, List<Book>>>(
                    p.getString("leftOff", null),
                    object : TypeToken<Map<String, List<Book>>>() {}.type,
                )
            }
                .getOrNull()
                .orEmpty()
        if (p.getInt("rules", 0) < RULES) p.edit().remove("looked").putInt("rules", RULES).apply()
        Covers.init(app)
        ReadLook.init(app)
        Voice.init(app)
        ShelfWays.init(context)
        runCatching {
            val list: List<Book>? = gson.fromJson(p.getString("books", null), object : TypeToken<List<Book>>() {}.type)
            books.addAll(list.orEmpty().filter { it.id.isNotEmpty() })
        }
        // After the books to read, which tell it what is no audiobook.
        Audiobooks.init(app)
        runCatching {
            places =
                gson.fromJson(p.getString("places", null), object : TypeToken<Map<String, Place>>() {}.type)
                    ?: emptyMap()
        }
    }

    private fun prefs() = app.getSharedPreferences("shelf", Context.MODE_PRIVATE)

    private fun saveBooks() = prefs().edit().putString("books", gson.toJson(books.toList())).apply()

    fun get(id: String) = books.firstOrNull { it.id == id }

    fun place(id: String): Place = places[id] ?: Place()

    fun keep(id: String, p: Place) {
        places = places + (id to p)
        prefs().edit().putString("places", gson.toJson(places)).apply()
    }

    fun chooseTidy(on: Boolean) {
        tidy = on
        prefs().edit().putBoolean("tidy", on).apply()
    }

    fun chooseTurns(on: Boolean) {
        turns = on
        prefs().edit().putBoolean("turns", on).apply()
    }

    fun chooseLookUp(on: Boolean) {
        lookUp = on
        prefs().edit().putBoolean("lookUp", on).apply()
        if (on) Covers.lookAgain()
    }

    fun chooseOnlyBooks(on: Boolean) {
        onlyBooks = on
        prefs().edit().putBoolean("onlyBooks", on).apply()
    }

    /** Titles and authors read from inside books, by their ids. */
    fun name(found: Map<String, Pair<String, String>>) {
        for ((i, b) in books.toList().withIndex()) {
            val (title, author) = found[b.id] ?: continue
            books[i] = b.copy(title = title.ifBlank { b.title }, author = author.ifBlank { b.author }, named = true)
        }
        saveBooks()
    }

    fun change(id: String, how: (Book) -> Book) {
        val i = books.indexOfFirst { it.id == id }
        if (i >= 0) {
            books[i] = how(books[i])
            saveBooks()
        }
    }

    /** Adds books not on the shelf yet (by id); returns how many were new. */
    fun add(found: List<Book>): Int {
        val have = books.map { it.id }.toHashSet()
        val hidden = hidden()
        val new = found.filter { it.id !in have && it.id !in hidden }.distinctBy { it.id }
        if (new.isNotEmpty()) {
            books.addAll(new)
            saveBooks()
        }
        return new.size
    }

    /** Puts [b] on the shelf by hand, even if it was once taken off. */
    fun put(b: Book) {
        prefs().edit().putStringSet("hidden", hidden() - b.id).apply()
        add(listOf(b))
    }

    /** What the last look left off the shelf: PDFs and texts that aren't taken for books, by where they are. */
    var leftOff by mutableStateOf<Map<String, List<Book>>>(emptyMap())
        private set

    private fun setLeftOff(where: String, files: List<Book>) {
        leftOff = leftOff + (where to files.sortedBy { it.title.lowercase() }.take(MOST_LEFT))
        saveLeftOff()
    }

    private fun saveLeftOff() = prefs().edit().putString("leftOff", gson.toJson(leftOff)).apply()

    /** The most files left off that are told of for one place. */
    private const val MOST_LEFT = 200

    /** Puts [b], which was left off, on the shelf; later looks leave it there. */
    fun putOn(b: Book) {
        prefs().edit().putStringSet("wanted", wanted() + b.id).apply()
        leftOff = leftOff.mapValues { (_, files) -> files.filter { it.id != b.id } }
        saveLeftOff()
        put(b)
    }

    /** The books put on by hand that a look would leave off. */
    private fun wanted(): Set<String> = prefs().getStringSet("wanted", emptySet()).orEmpty()

    /** Takes books off the shelf that came from [account] or folder [from] and are no longer there. */
    fun keepOnly(account: String, from: String?, ids: Set<String>) {
        val gone = books.filter { it.account == account && (from == null || it.uri.startsWith(from)) && it.id !in ids }
        if (gone.isEmpty()) return
        books.removeAll(gone.toSet())
        saveBooks()
        for (b in gone) {
            if (b.account.isNotEmpty()) fileOnPhone(b)?.delete()
            coverFile(b.id).delete()
        }
    }

    /**
     * Takes a book off the shelf. A book from a Drive or a folder is not found again; nothing in the Drive is touched.
     */
    /** Puts a book that is already on the phone on the shelf. */
    fun addOwn(b: Book) {
        prefs().edit().putStringSet("hidden", hidden() - b.id).apply()
        books.removeAll { it.id == b.id }
        books.add(b)
        saveBooks()
    }

    fun remove(id: String) {
        val b = get(id) ?: return
        books.remove(b)
        saveBooks()
        prefs().edit().putStringSet("hidden", hidden() + id).apply()
        fileOnPhone(b)?.delete()
        coverFile(id).delete()
        places = places - id
        prefs().edit().putString("places", gson.toJson(places)).apply()
    }

    private fun hidden(): Set<String> = prefs().getStringSet("hidden", emptySet()).orEmpty()

    // Bookmarks

    fun marksOf(id: String): List<Mark> = runCatching {
        gson.fromJson<List<Mark>>(prefs().getString("marks:$id", null), object : TypeToken<List<Mark>>() {}.type)
    }
        .getOrNull()
        .orEmpty()
        .sortedBy { it.part * 10f + it.frac }

    fun addMark(id: String, m: Mark) = prefs().edit().putString("marks:$id", gson.toJson(marksOf(id) + m)).apply()

    fun removeMark(id: String, m: Mark) =
        prefs().edit().putString("marks:$id", gson.toJson(marksOf(id).filter { it != m })).apply()

    // Folders on the phone

    fun folders(): List<String> = prefs().getString("folders", "").orEmpty().split('\n').filter { it.isNotBlank() }

    fun addFolder(tree: Uri) {
        runCatching {
            app.contentResolver.takePersistableUriPermission(
                tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val list = folders()
        if (tree.toString() !in list)
            prefs().edit().putString("folders", (list + tree.toString()).joinToString("\n")).apply()
    }

    fun removeFolder(tree: String) {
        prefs().edit().putString("folders", folders().filter { it != tree }.joinToString("\n")).apply()
        runCatching {
            app.contentResolver.releasePersistableUriPermission(
                Uri.parse(tree),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        books.removeAll { it.account == "" && it.uri.startsWith(tree) }
        saveBooks()
    }

    fun folderName(tree: String): String = runCatching {
        DocumentsContract.getTreeDocumentId(Uri.parse(tree)).substringAfter(':').ifEmpty { "Phone storage" }
    }
        .getOrDefault("A folder")

    /** Every book in a folder picked on the phone, inside folders too. Call off the main thread. */
    fun scanFolder(tree: String): Drive.Found {
        val root = Uri.parse(tree)
        val out = ArrayList<Book>()
        val left = ArrayList<Book>()
        val wanted = wanted()
        // Answers whether there is something to listen to in the folder. [above]: its name and those it is in.
        fun walk(docId: String, above: List<String>): Boolean {
            if (above.size > 12) return false
            val files = ArrayList<Triple<String, String, Long>>()
            val inside = ArrayList<Pair<String, String>>()
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(root, docId)
            app.contentResolver
                .query(
                    children,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE,
                    ),
                    null,
                    null,
                    null,
                )
                ?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1).orEmpty()
                        if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) inside += id to name
                        else files += Triple(id, name, c.getLong(3))
                    }
                }
            val names = files.map { it.second }
            val here = names.any { Rules.isSound(it) }
            var sound = here
            for ((id, name) in inside) if (walk(id, above + name) && Rules.isPartFolder(name)) sound = true
            for ((id, name, size) in files) {
                val kind = Rules.kindOf(name) ?: continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(root, id).toString()
                val book =
                    Book(
                        "p:" + uri.hashCode().toUInt().toString(16) + ":" + name.hashCode().toUInt().toString(16),
                        Rules.titleOf(name),
                        kind = kind,
                        uri = uri,
                        size = size,
                        added = System.currentTimeMillis(),
                    )
                when {
                    !onlyBooks || book.id in wanted -> out += book
                    Rules.isAbout(name, size, names, sound) -> continue
                    Rules.isBook(name, above.asReversed(), forBooks = true, beside = names) -> out += book
                    Rules.byHandOnly(kind) -> continue
                    else -> left += book
                }
            }
            return here
        }
        runCatching { walk(DocumentsContract.getTreeDocumentId(root), folderName(tree).split('/')) }
            .onFailure { Report.note("folder couldn't be read: " + it.message) }
        return Drive.Found(out, left)
    }

    /**
     * Books handed to KueBooks one by one (picked, or opened with KueBooks from another app): copied onto the phone.
     */
    suspend fun addFiles(uris: List<Uri>): List<String> =
        withContext(Dispatchers.IO) {
            val ids = ArrayList<String>()
            for (u in uris) runCatching {
                var name = ""
                var size = 0L
                app.contentResolver
                    .query(
                        u,
                        arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                        null,
                        null,
                        null,
                    )
                    ?.use { c ->
                        if (c.moveToFirst()) {
                            name = c.getString(0).orEmpty()
                            size = c.getLong(1)
                        }
                    }
                if (name.isEmpty()) name = u.lastPathSegment.orEmpty().substringAfterLast('/')
                val kind =
                    Rules.kindOf(name)
                        ?: app.contentResolver.getType(u)?.let { t ->
                            when {
                                "epub" in t -> "epub"
                                "pdf" in t -> "pdf"
                                "cbr" in t || "comicbook-rar" in t -> "cbr"
                                "cbz" in t || "comicbook" in t -> "cbz"
                                "mobipocket" in t || "amazon.ebook" in t || "amazon.mobi" in t -> "mobi"
                                "fictionbook" in t || "x-fb2" in t -> "fb2"
                                "wordprocessingml" in t -> "docx"
                                t == "text/html" || t == "application/xhtml+xml" -> "html"
                                t == "text/plain" -> "txt"
                                else -> null
                            }
                        }
                if (kind == null) {
                    Report.note("not a book KueBooks reads: $name")
                    return@runCatching
                }
                val id = "f:" + (name + ":" + size).hashCode().toUInt().toString(16)
                val target = File(own(), "$id.$kind".replace(':', '_'))
                app.contentResolver.openInputStream(u)?.use { i -> target.outputStream().use { i.copyTo(it) } }
                if (target.length() == 0L) {
                    target.delete()
                    return@runCatching
                }
                withContext(Dispatchers.Main) {
                    if (get(id) == null) {
                        prefs().edit().putStringSet("hidden", hidden() - id).apply()
                        books.add(
                            Book(
                                id,
                                Rules.titleOf(name),
                                kind = kind,
                                uri = Uri.fromFile(target).toString(),
                                size = target.length(),
                                added = System.currentTimeMillis(),
                            )
                        )
                        saveBooks()
                    }
                }
                ids += id
            }
                .onFailure { Report.note("couldn't add a book: " + it.message) }
            ids
        }

    // Files

    /** Books copied onto the phone to keep (picked one by one). */
    fun own(): File = File(app.filesDir, "mine").apply { mkdirs() }

    /** Drive books, downloaded the first time they are opened. */
    private fun downloads(): File = File(app.filesDir, "drive").apply { mkdirs() }

    /** The phone copy of a book, if it has one. */
    fun fileOnPhone(b: Book): File? =
        when {
            b.account.isNotEmpty() ->
                File(downloads(), b.id.replace(':', '_') + "." + b.kind).takeIf { it.exists() && it.length() > 0 }
            b.uri.startsWith("file:") -> File(Uri.parse(b.uri).path.orEmpty()).takeIf { it.exists() }
            else -> null
        }

    /**
     * The book as a file to read: downloaded from Drive or copied from a picked folder when needed. Off the main
     * thread.
     */
    suspend fun fileOf(b: Book): File? =
        withContext(Dispatchers.IO) {
            fileOnPhone(b)?.let {
                return@withContext it
            }
            runCatching {
                if (b.account.isNotEmpty()) {
                    val target = File(downloads(), b.id.replace(':', '_') + "." + b.kind)
                    Drive.download(b.account, b.uri, target)
                    target
                } else {
                    // A book in a picked folder: read from where it is into the phone's spare space.
                    val target =
                        File(app.cacheDir, "open/" + b.id.replace(':', '_') + "." + b.kind).apply {
                            parentFile?.mkdirs()
                        }
                    if (!target.exists() || target.length() == 0L)
                        app.contentResolver.openInputStream(Uri.parse(b.uri))!!.use { i ->
                            target.outputStream().use { i.copyTo(it) }
                        }
                    target
                }
            }
                .onFailure { Report.note("couldn't open ${b.title}: " + it.message) }
                .getOrNull()
        }

    /** Space taken on the phone by Drive books downloaded. */
    fun downloadedBytes(): Long = downloads().listFiles()?.sumOf { it.length() } ?: 0L

    /** Clears phone copies of Drive books not opened for 30 days (the whole-app switch). Off the main thread. */
    fun tidyUp() {
        if (!tidy) return
        val month = System.currentTimeMillis() - 30L * 24 * 3600_000
        for (b in books.toList()) if (b.account.isNotEmpty() && place(b.id).at < month)
            fileOnPhone(b)?.let { if (it.lastModified() < month) it.delete() }
    }

    // Covers

    /** How wide a cover is kept, in dots. */
    const val COVER_WIDE = 480

    fun coverFile(id: String): File {
        val folder = File(app.filesDir, "covers").apply { mkdirs() }
        // KueSounds may call a book by where it is kept, which is no name for a file here.
        val name =
            id.replace(':', '_').takeIf { it.matches(FILE_NAME) } ?: UUID.nameUUIDFromBytes(id.toByteArray()).toString()
        // One kept small, as a PNG, does until there is a larger one.
        return File(folder, "$name.png").takeIf { it.exists() } ?: File(folder, "$name.jpg")
    }

    private val FILE_NAME = Regex("[\\w-]{1,120}")

    /** Changes with each cover a book is given. */
    fun coverOf(id: String): Int = coversKept[id] ?: 0

    fun keepCover(id: String, bitmap: Bitmap) {
        runCatching {
            val w = minOf(COVER_WIDE, bitmap.width)
            val h = (w.toFloat() * bitmap.height / bitmap.width).toInt().coerceIn(1, 2 * COVER_WIDE)
            val old = coverFile(id)
            val new = File(old.parentFile, old.nameWithoutExtension + ".jpg")
            val part = File(new.path + ".part")
            val whole = bookShaped(Bitmap.createScaledBitmap(bitmap, w, h, true))
            part.outputStream().use { whole.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            if (part.renameTo(new) && old != new) old.delete()
            Snapshot.withMutableSnapshot { coversKept[id] = coverOf(id) + 1 }
        }
    }

    /**
     * A square or wide picture, as an audiobook's cover is, made as tall as a book: whole in the middle, and its own
     * colour carried on above and below, where it would else lose its sides.
     */
    private fun bookShaped(picture: Bitmap): Bitmap {
        val w = picture.width
        if (picture.height >= w * SQUARISH) return picture
        val tall = (w * COVER_TALL).toInt()
        val top = (tall - picture.height) / 2f
        return Bitmap.createBitmap(w, tall, Bitmap.Config.ARGB_8888).also { whole ->
            val c = Canvas(whole)
            val paint = Paint()
            paint.color = mostOf(picture, 0)
            c.drawRect(0f, 0f, w.toFloat(), top + 1, paint)
            paint.color = mostOf(picture, picture.height - 1)
            c.drawRect(0f, top + picture.height - 1, w.toFloat(), tall.toFloat(), paint)
            c.drawBitmap(picture, 0f, top, null)
        }
    }

    /** The colour that most of row [y] of [picture] is near, whatever letters or lines cross it. */
    private fun mostOf(picture: Bitmap, y: Int): Int {
        val row = IntArray(picture.width)
        picture.getPixels(row, 0, row.size, 0, y, row.size, 1)
        fun middle(part: (Int) -> Int) = row.map(part).sorted()[row.size / 2]
        return Color.rgb(middle(Color::red), middle(Color::green), middle(Color::blue))
    }

    /** How tall a cover is for its width, on the shelf; a picture less tall than [SQUARISH] would lose its sides. */
    const val COVER_TALL = 1.45f
    private const val SQUARISH = 1.2f

    fun keepCover(id: String, picture: File) {
        runCatching {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(picture.path, o)
            var s = 1
            while (o.outWidth / (s * 2) >= COVER_WIDE) s *= 2
            BitmapFactory.decodeFile(
                    picture.path,
                    BitmapFactory.Options().apply { inSampleSize = s },
                )
                ?.let { keepCover(id, it) }
        }
    }

    // Google accounts

    /** Looks in every Google account added for books; [force] looks even if it did within six hours. */
    suspend fun lookInDrive(force: Boolean = false) = oneLook.withLock { look(force) }

    private val oneLook = Mutex()

    /** So that opening it again and again doesn't look each time. */
    private const val BETWEEN_LOOKS = 10 * 60_000L

    private suspend fun look(force: Boolean) {
        val last = prefs().getLong("looked", 0)
        if (!force && System.currentTimeMillis() - last < BETWEEN_LOOKS) return
        for (who in Google.accounts()) {
            withContext(Dispatchers.Main) { doing = "Looking in $who" }
            runCatching { Drive.findBooks(who, onlyBooks, wanted()) }
                .onSuccess { (found, left) ->
                    withContext(Dispatchers.Main) {
                        setLeftOff(who, left)
                        val new = add(found)
                        keepOnly(who, null, found.map { it.id }.toSet())
                        if (new > 0) told = (if (new == 1) "1 book" else "$new books") + " found in $who."
                    }
                }
                .onFailure { e ->
                    Report.note("Drive $who: " + e.message)
                    withContext(Dispatchers.Main) {
                        told =
                            if (e is Drive.SignedOut) "Sign in to $who again in Settings › Account."
                            else "Couldn't look in $who."
                    }
                }
        }
        for (tree in folders()) {
            val (found, left) = withContext(Dispatchers.IO) { scanFolder(tree) }
            withContext(Dispatchers.Main) {
                setLeftOff(tree, left)
                add(found)
                keepOnly("", tree, found.map { it.id }.toSet())
            }
        }
        withContext(Dispatchers.Main) { doing = "" }
        prefs().edit().putLong("looked", System.currentTimeMillis()).apply()
    }
}
