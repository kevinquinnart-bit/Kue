// v2026.12.30.3
package art.kquinn.kuebooks

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.ConnectivityManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import com.google.gson.JsonParser
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * Finds covers for the books that have none, without opening them: the one inside the book, on this phone or in a
 * Drive, where only the part of the file with the cover in it is fetched; a cover's picture in the same folder; and for
 * an ebook or a text with neither, or one from Amazon, Open Library's, by its number or its name. A book with no
 * picture anywhere keeps its drawn cover.
 */
object Covers {
    private const val AT_ONCE = 3
    private const val MISSES = 6

    /** A book with no picture anywhere is looked for again after this long. */
    private const val AGAIN = 30L * 24 * 3600_000

    /** Not a book's name: how many places there were to look in when the others were kept. */
    private const val PLACES = " places"

    /** A PDF no larger than this is fetched whole for its first page, when its Drive has no picture of it. */
    private const val SMALL = 20_000_000L

    private const val LIBRARY = "https://openlibrary.org/search.json"
    private const val PICTURES = "https://covers.openlibrary.org/b"

    private lateinit var app: Context

    /** Books whose place on the screen is waiting for a cover, the last seen at the end. */
    private val wanted = ArrayList<String>()

    /** Books not to be tried again until KueBooks is next started: being looked for, or the internet failed. */
    private val passed = ConcurrentHashMap.newKeySet<String>()

    /** Titles and authors read from inside books, put on the shelf together so that its rows move once. */
    private val names = ConcurrentHashMap<String, Pair<String, String>>()

    /** The books still to be looked at that aren't on the screen, in the shelf's order. */
    private val rest = ConcurrentLinkedQueue<Book>()

    private val asked = MutableStateFlow(0)

    /** Books in a row that couldn't be reached. */
    private val misses = AtomicInteger()

    fun init(context: Context) {
        app = context.applicationContext
        // Books that had none are looked for again when there are more places to look.
        if (prefs().getInt(PLACES, 0) < 2) prefs().edit().clear().putInt(PLACES, 2).apply()
    }

    private fun prefs() = app.getSharedPreferences("covers", Context.MODE_PRIVATE)

    /** Books found to have none are looked for afresh. */
    fun lookAgain() {
        prefs().edit().clear().putInt(PLACES, 2).apply()
        passed.clear()
    }

    /** A book on the screen without a cover: it goes first. */
    fun want(id: String) {
        synchronized(wanted) {
            wanted.remove(id)
            wanted += id
        }
        asked.update { it + 1 }
    }

    /** Works through the shelf for as long as it is on the screen. */
    suspend fun fill() = coroutineScope {
        withContext(Dispatchers.IO) {
            // Books in a Drive that aren't on the screen wait for Wi-Fi.
            val paid = app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
            rest.clear()
            rest +=
                Rules.order(Shelf.books.toList(), Shelf.places).filter { (it.account.isEmpty() || !paid) && lacks(it) }
        }
        repeat(AT_ONCE) {
            launch(Dispatchers.IO) {
                while (true) {
                    val turn = asked.value
                    val b = next()
                    if (b == null) {
                        keepNames()
                        asked.first { it != turn }
                    } else {
                        try {
                            one(b)
                            misses.set(0)
                        } catch (e: CancellationException) {
                            passed.remove(b.id)
                            throw e
                        } catch (e: Exception) {
                            // Out of reach for now, so it isn't marked as having none. After a few in a row the rest
                            // are left for another time.
                            val n = misses.incrementAndGet()
                            if (n <= MISSES)
                                Report.note("cover of ${b.title}: " + (e.message ?: e.javaClass.simpleName))
                            if (n >= MISSES) rest.clear()
                        }
                    }
                }
            }
        }
    }

    private fun next(): Book? {
        synchronized(wanted) {
            while (wanted.isNotEmpty()) {
                val b = Shelf.get(wanted.removeAt(wanted.lastIndex)) ?: continue
                if (lacks(b) && passed.add(b.id)) return b
            }
        }
        while (true) {
            val b = rest.poll() ?: return null
            if (lacks(b) && passed.add(b.id)) return b
        }
    }

    private fun lacks(b: Book): Boolean =
        b.id !in passed &&
            !Shelf.coverFile(b.id).exists() &&
            System.currentTimeMillis() - prefs().getLong(b.id, 0) > AGAIN

    private suspend fun one(b: Book) {
        val picture =
            when (b.kind) {
                "epub" -> ebook(b)
                "mobi",
                "fb2" -> withContext(Dispatchers.IO) { within(b) } ?: beside(b) ?: byName(b.title, b.author, "")
                "cbz" -> peek(b)?.use { z -> firstPicture(z.zip)?.let(::decoded) }
                "pdf" -> beside(b) ?: firstPage(b)
                Amazon.Shop.KINDLE.kind,
                Amazon.Shop.AUDIBLE.kind -> byName(b.title, b.author, "")
                else -> beside(b) ?: byName(b.title, b.author, "")
            }
        if (picture != null) withContext(Dispatchers.IO) { Shelf.keepCover(b.id, picture) }
        else prefs().edit().putLong(b.id, System.currentTimeMillis()).apply()
    }

    /** The cover inside a book that has to be read whole for it, so only once it is on the phone. */
    private fun within(b: Book): Bitmap? = runCatching {
        val file = Shelf.fileOnPhone(b) ?: return null
        val made = OtherBooks.make(b.kind, file) ?: return null
        if (!b.named) names[b.id] = made.title to made.author
        made.cover?.let { made.files[it] }?.let(::decoded)
    }
        .getOrNull()

    private suspend fun ebook(b: Book): Bitmap? {
        var title = b.title
        var author = b.author
        var isbn = ""
        val inside =
            peek(b)?.use { p ->
                val z = p.zip
                val list =
                    z.bytes("META-INF/container.xml")?.let { Opf.pathIn(it) }
                        ?: z.entries.keys.firstOrNull { it.endsWith(".opf", true) }
                        ?: return@use null
                val folder = list.substringBeforeLast('/', "")
                val book = z.bytes(list)?.let { Opf.parse(it) } ?: return@use null
                if (!b.named) names[b.id] = book.title to book.author
                title = book.title.ifBlank { title }
                author = book.author.ifBlank { author }
                isbn = book.isbn
                book.cover { z.bytes(Opf.join(folder, it)) }?.let { z.bytes(Opf.join(folder, it)) }?.let(::decoded)
            }
        return inside ?: beside(b) ?: byName(title, author, isbn)
    }

    /** The cover that lies in the same folder as the book, in its Drive or in a folder on this phone. */
    private suspend fun beside(b: Book): Bitmap? {
        if (b.account.isNotEmpty()) {
            val files = Drive.beside(b.account, b.uri)
            val name = Rules.coverBeside(b.title, b.author, files.map { it.name }) ?: return null
            return decoded(Drive.bytes(b.account, files.first { it.name == name }.id))
        }
        val book = Uri.parse(b.uri)
        if (!DocumentsContract.isTreeUri(book)) return null
        val folder =
            DocumentsContract.getDocumentId(book).substringBeforeLast('/', "").ifEmpty {
                return null
            }
        val files = HashMap<String, String>()
        app.contentResolver
            .query(
                DocumentsContract.buildChildDocumentsUriUsingTree(book, folder),
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null,
            )
            ?.use { c -> while (c.moveToNext()) files[c.getString(0).orEmpty()] = c.getString(1).orEmpty() }
        val name = Rules.coverBeside(b.title, b.author, files.keys.toList()) ?: return null
        val picture = DocumentsContract.buildDocumentUriUsingTree(book, files[name])
        return app.contentResolver.openInputStream(picture)?.use { it.readBytes() }?.let(::decoded)
    }

    /** Puts the titles and authors read so far on the shelf. */
    private suspend fun keepNames() {
        if (names.isEmpty()) return
        val now = names.keys.toList().mapNotNull { id -> names.remove(id)?.let { id to it } }.toMap()
        withContext(Dispatchers.Main) { Shelf.name(now) }
    }

    // Inside the book

    /** A book's zip, open for as long as it is looked into. */
    private class Peek(val zip: ZipPeek, private val file: ParcelFileDescriptor?) : AutoCloseable {
        override fun close() {
            file?.close()
        }
    }

    /** The book's file on this phone, where it is; null for one still in a Drive. */
    private fun onPhone(b: Book): ParcelFileDescriptor? =
        Shelf.fileOnPhone(b)?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
            ?: if (b.account.isEmpty()) app.contentResolver.openFileDescriptor(Uri.parse(b.uri), "r") else null

    private suspend fun peek(b: Book): Peek? {
        val file = onPhone(b)
        if (file != null) {
            val channel: FileChannel = FileInputStream(file.fileDescriptor).channel
            return Peek(ZipPeek(channel.size()) { from, count -> channel.part(from, count) }, file)
        }
        if (b.size <= 0) return null
        val pass = Drive.pass(b.account)
        return Peek(ZipPeek(b.size) { from, count -> Drive.part(b.account, pass, b.uri, from, count) }, null)
    }

    private fun FileChannel.part(from: Long, count: Int): ByteArray {
        val room = ByteBuffer.allocate(count)
        while (room.hasRemaining()) if (read(room, from + room.position()) < 0)
            throw IOException("the file ended early")
        return room.array()
    }

    private fun firstPicture(z: ZipPeek): ByteArray? =
        z.entries.keys.filter(Rules::isPicture).minByOrNull { Rules.natural(it) }?.let { z.bytes(it) }

    /** A PDF's first page: drawn here, or as its Drive shows it. */
    private suspend fun firstPage(b: Book): Bitmap? {
        onPhone(b)?.let {
            return drawn(it)
        }
        Drive.firstPage(b.account, b.uri)?.let(::decoded)?.let {
            return it
        }
        if (b.size > SMALL) return null
        val whole = File.createTempFile("first", ".pdf", app.cacheDir)
        try {
            Drive.download(b.account, b.uri, whole)
            return drawn(ParcelFileDescriptor.open(whole, ParcelFileDescriptor.MODE_READ_ONLY))
        } finally {
            whole.delete()
        }
    }

    /** The first page of the PDF in [file]; null for one that is locked or broken. */
    private fun drawn(file: ParcelFileDescriptor): Bitmap? = runCatching {
        file.use {
            PdfRenderer(it).use { pdf ->
                pdf.openPage(0).use { p ->
                    val high =
                        (Shelf.COVER_WIDE.toFloat() * p.height / p.width).toInt().coerceIn(1, 2 * Shelf.COVER_WIDE)
                    Bitmap.createBitmap(Shelf.COVER_WIDE, high, Bitmap.Config.ARGB_8888).also { bm ->
                        bm.eraseColor(Color.WHITE)
                        p.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
    }
        .getOrNull()

    /** A picture no larger than a cover needs; null when it isn't one, or is only a line or a dot. */
    fun decoded(bytes: ByteArray): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth < SMALLEST || size.outHeight < SMALLEST) return null
        var by = 1
        while (size.outWidth / (by * 2) >= Shelf.COVER_WIDE) by *= 2
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = by },
        )
    }

    private const val SMALLEST = 60

    // Open Library

    /** The cover of the book with this number, or else of this name by this author. */
    private fun byName(title: String, author: String, isbn: String): Bitmap? {
        if (!Shelf.lookUp) return null
        if (isbn.isNotEmpty())
            fetch("$PICTURES/isbn/$isbn-L.jpg?default=false")?.let(::decoded)?.let {
                return it
            }
        for ((name, by) in Rules.namesOf(title, author)) {
            val url =
                LIBRARY.toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("title", Rules.mainTitle(name))
                    .apply { if (by.isNotEmpty()) addQueryParameter("author", by) }
                    .addQueryParameter("fields", "title,author_name,cover_i")
                    .addQueryParameter("limit", "8")
                    .build()
            val found = fetch(url.toString())?.let { coverIn(it.toString(Charsets.UTF_8), name, by) } ?: continue
            return fetch("$PICTURES/id/$found-L.jpg?default=false")?.let(::decoded)
        }
        return null
    }

    /** The number of the first cover in Open Library's answer that is of this very book. */
    fun coverIn(json: String, title: String, author: String): Long? =
        JsonParser.parseString(json).asJsonObject.getAsJsonArray("docs")?.firstNotNullOfOrNull { e ->
            val o = e.asJsonObject
            val by = o.getAsJsonArray("author_name")?.map { it.asString }.orEmpty()
            o.get("cover_i")
                ?.takeIf { !it.isJsonNull && Rules.sameBook(title, author, o.get("title")?.asString.orEmpty(), by) }
                ?.asLong
        }

    /** What is at [url]; null when there is nothing. */
    private fun fetch(url: String): ByteArray? =
        Net.http
            .newCall(Request.Builder().url(url).header("User-Agent", "KueBooks/" + BuildConfig.VERSION_NAME).build())
            .execute()
            .use { r ->
                when {
                    r.isSuccessful -> r.body.bytes()
                    r.code == 404 -> null
                    else -> throw IOException("Open Library answered " + r.code)
                }
            }
}
