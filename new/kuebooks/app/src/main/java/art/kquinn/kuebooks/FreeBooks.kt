// v2026.12.30.2
package art.kquinn.kuebooks

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/** Books long out of copyright, free to keep: found at Project Gutenberg and put on the shelf. */
object FreeBooks {
    /** A book there, by its number. */
    data class Found(val number: Int, val title: String, val author: String)

    /** One page of a list, and the address of the page after it; empty on the last. */
    class Listed(val books: List<Found>, val next: String)

    private const val HOME = "https://www.gutenberg.org"
    private val popular = "$HOME/ebooks/search.opds/?sort_order=downloads"

    /** The address of the list of what matches [words], or of the most read when there are none. */
    fun address(words: String): String =
        if (words.isBlank()) popular
        else
            "$HOME/ebooks/search.opds/"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("query", words.trim())
                .build()
                .toString()

    fun idOf(f: Found) = "f:pg" + f.number

    /** Reads a page of a list. What is not a book, as a heading that books are kept under, is left out. */
    fun parse(s: InputStream): Listed {
        val books = ArrayList<Found>()
        var next = ""
        OtherBooks.parse(
            s,
            object : DefaultHandler() {
                private var inside = false
                private var tag = ""
                private val told = HashMap<String, StringBuilder>()

                override fun startElement(uri: String?, local: String?, q: String, a: Attributes) {
                    tag = q
                    if (q == "entry") {
                        inside = true
                        told.clear()
                    }
                    if (q == "link" && a.getValue("rel") == "next") next = a.getValue("href").orEmpty()
                }

                override fun characters(c: CharArray, from: Int, n: Int) {
                    if (inside) told.getOrPut(tag) { StringBuilder() }.append(c, from, n)
                }

                override fun endElement(uri: String?, local: String?, q: String) {
                    tag = ""
                    if (q != "entry") return
                    inside = false
                    val number =
                        BOOK.find(told["id"]?.toString().orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: return
                    val title = told["title"]?.toString()?.trim().orEmpty()
                    if (title.isNotEmpty()) books += Found(number, title, told["content"]?.toString()?.trim().orEmpty())
                }
            },
        )
        return Listed(books, if (next.startsWith("/")) HOME + next else next)
    }

    private val BOOK = Regex("/ebooks/(\\d+)\\.opds$")

    private fun asked(url: String) =
        Request.Builder().url(url).header("User-Agent", "KueBooks/" + BuildConfig.VERSION_NAME).build()

    suspend fun look(address: String): Listed =
        withContext(Dispatchers.IO) {
            Net.http.newCall(asked(address)).execute().use { r ->
                if (!r.isSuccessful) throw IOException("answered " + r.code)
                parse(r.body.byteStream())
            }
        }

    /** Books on their way now, by number. */
    val coming = mutableStateMapOf<Int, Boolean>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Fetches [f] and puts it on the shelf; it goes on when the page is left. */
    fun get(f: Found) {
        if (coming[f.number] == true) return
        coming[f.number] = true
        scope.launch {
            val file = runCatching {
                withContext(Dispatchers.IO) { fetch(f) }
            }
                .getOrElse {
                    Report.note("free book ${f.number} didn't come: $it")
                    null
                }
            if (file != null) {
                Shelf.addOwn(
                    Book(
                        idOf(f),
                        f.title,
                        f.author,
                        kind = "epub",
                        uri = Uri.fromFile(file).toString(),
                        size = file.length(),
                        added = System.currentTimeMillis(),
                    )
                )
                Shelf.told = f.title + " is on the shelf."
            } else Shelf.told = f.title + " couldn't be fetched. Try again."
            coming.remove(f.number)
        }
    }

    private fun fetch(f: Found): File {
        val target = File(Shelf.own(), idOf(f).replace(':', '_') + ".epub")
        val part = File(target.path + ".part")
        try {
            val url = "$HOME/ebooks/${f.number}.epub3.images"
            Net.http.newCall(asked(url)).execute().use { r ->
                if (!r.isSuccessful) throw IOException("answered " + r.code)
                part.outputStream().use { r.body.byteStream().copyTo(it) }
            }
            if (part.length() < 500 || !part.renameTo(target)) throw IOException("not a whole book")
        } finally {
            part.delete()
        }
        return target
    }

    private val covers = LruCache<Int, Bitmap>(60)

    private suspend fun cover(number: Int): Bitmap? =
        covers.get(number)
            ?: withContext(Dispatchers.IO) {
                    runCatching {
                        val url = "$HOME/cache/epub/$number/pg$number.cover.medium.jpg"
                        Net.http.newCall(asked(url)).execute().use { r ->
                            if (r.isSuccessful) r.body.bytes().let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                            else null
                        }
                    }
                        .getOrNull()
                }
                ?.also { covers.put(number, it) }

    @Composable
    fun Show(onBack: () -> Unit, onOpen: (String) -> Unit) {
        var words by rememberSaveable { mutableStateOf("") }
        val found = remember { mutableStateListOf<Found>() }
        var next by remember { mutableStateOf("") }
        var looking by remember { mutableStateOf(true) }
        var failed by remember { mutableStateOf(false) }
        var again by remember { mutableIntStateOf(0) }
        var further by remember { mutableIntStateOf(0) }
        suspend fun more(address: String) {
            looking = true
            failed = false
            try {
                val page = look(address)
                found += page.books.filter { b -> found.none { it.number == b.number } }
                next = page.next
            } catch (e: CancellationException) {
                // Something else is looked for by now, or the end of the list has gone out of sight.
                throw e
            } catch (e: Exception) {
                Report.note("free books couldn't be listed: $e")
                failed = true
            } finally {
                looking = false
            }
        }
        LaunchedEffect(words, again) {
            // Not at every letter of a name being typed.
            if (words.isNotEmpty()) delay(500)
            found.clear()
            next = ""
            more(address(words))
        }
        Column(Modifier.fillMaxSize()) {
            Title("Free books", onBack)
            Box(Modifier.padding(horizontal = 16.dp)) { ShelfPage.SearchField(words, "Title or author") { words = it } }
            LazyColumn(Modifier.fillMaxSize()) {
                item("what") {
                    Words(
                        if (words.isBlank()) "The most read at Project Gutenberg" else "At Project Gutenberg",
                        13,
                        K.Soft,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
                    )
                }
                items(found, key = { it.number }) { f -> Line(f, onOpen) }
                item("more") {
                    if (next.isNotEmpty()) LaunchedEffect(next, further) { more(next) }
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (looking) Words("Looking", 15, K.Soft)
                        else if (failed) {
                            Words("Project Gutenberg couldn't be reached.", 15, K.Soft)
                            Button("Try again", main = true) { if (found.isEmpty()) again++ else further++ }
                        } else if (found.isEmpty()) Words("Nothing there matches.", 15, K.Soft)
                        if (!looking)
                            Words(
                                "Free to keep and with nothing to sign up to. Their copyright has ended in the United States; " +
                                    "in another country, check that it has there too.",
                                13,
                                K.Soft,
                            )
                    }
                }
            }
        }
    }

    @Composable
    private fun Line(f: Found, onOpen: (String) -> Unit) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val picture by produceState(covers.get(f.number), f.number) { value = cover(f.number) }
            val shape = RoundedCornerShape(6.dp)
            val p = picture
            if (p != null)
                Image(
                    p.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(42.dp, 42.dp * Shelf.COVER_TALL).clip(shape),
                )
            else Box(Modifier.size(42.dp, 42.dp * Shelf.COVER_TALL).clip(shape).background(K.Raised))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Words(f.title, 15, bold = true)
                if (f.author.isNotBlank()) Words(f.author, 13, K.Soft)
            }
            Spacer(Modifier.width(10.dp))
            when {
                Shelf.get(idOf(f)) != null -> Button("Read") { onOpen(idOf(f)) }
                coming[f.number] == true -> Words("Fetching", 15, K.Soft)
                else -> Button("Get", main = true) { get(f) }
            }
        }
    }
}
