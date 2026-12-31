// v2026.12.31
package art.kquinn.kuebooks

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/** A library of the reader's own (Calibre, Kavita, Komga and others) or a public one, by its OPDS address. */
data class Library(val url: String, val name: String, val user: String = "") {
    val id: String
        get() = "lib:$url:$user"
}

/** OPDS, the way libraries and home book servers list what they have. Reading a list is plain Kotlin. */
object Opds {
    /** Something in a list: a book to get, or a list to go into ([list] not empty). */
    data class Entry(val title: String, val author: String, val about: String, val cover: String, val list: String, val book: String, val kind: String)

    class Feed(val title: String, val entries: List<Entry>, val next: String, val search: String)

    /** Which kinds are taken before others when a book comes in several. */
    private val ORDER = listOf("epub", "mobi", "fb2", "cbz", "cbr", "pdf", "docx", "txt", "html")

    fun kindOf(mime: String, address: String): String? {
        val m = mime.substringBefore(';').trim().lowercase()
        return when {
            "epub" in m -> "epub"
            m == "application/pdf" -> "pdf"
            "mobi" in m || "amazon" in m || "azw" in m -> "mobi"
            "fictionbook" in m || "fb2" in m -> "fb2"
            "comicbook-rar" in m || "cbr" in m || "cb7" in m -> "cbr"
            "comicbook" in m || "cbz" in m -> "cbz"
            m == "text/plain" -> "txt"
            else -> Rules.kindOf(address.substringBefore('?'))
        }
    }

    fun parse(s: InputStream, at: HttpUrl): Feed {
        val entries = ArrayList<Entry>()
        var title = ""
        var next = ""
        var search = ""
        OtherBooks.parse(
            s,
            object : DefaultHandler() {
                private var inside = false
                private var path = ArrayDeque<String>()
                private val told = HashMap<String, StringBuilder>()
                private var cover = ""
                private var small = ""
                private var list = ""
                private val books = ArrayList<Pair<String, String>>()

                private fun full(href: String) = at.resolve(href)?.toString().orEmpty()

                override fun startElement(uri: String?, local: String?, q: String, a: Attributes) {
                    val tag = q.substringAfter(':')
                    path.addLast(tag)
                    if (tag == "entry") {
                        inside = true
                        told.clear()
                        cover = ""
                        small = ""
                        list = ""
                        books.clear()
                    }
                    if (tag != "link") return
                    val rel = a.getValue("rel").orEmpty()
                    val type = a.getValue("type").orEmpty()
                    val href = a.getValue("href").orEmpty()
                    if (!inside) {
                        if (rel == "next") next = full(href)
                        // Where to ask, or where it is told how to.
                        if (rel == "search" && (search.isEmpty() || "atom" in type)) search = if ("{searchTerms" in href) href.replace(Regex("\\{searchTerms\\??\\}"), "KUEASKS").let { full(it) } else full(href)
                        return
                    }
                    when {
                        rel.endsWith("/image/thumbnail") -> small = full(href)
                        rel.endsWith("/image") || rel.endsWith("/cover") -> cover = full(href)
                        // Only what is there for the taking: not a sample, and nothing to buy or borrow.
                        rel.endsWith("/acquisition") || rel.endsWith("/acquisition/open-access") -> kindOf(type, href)?.let { books += it to full(href) }
                        "atom+xml" in type && rel != "alternate" && rel != "self" && list.isEmpty() -> list = full(href)
                    }
                }

                override fun characters(c: CharArray, from: Int, n: Int) {
                    val tag = path.lastOrNull() ?: return
                    val key = if (tag == "name" && path.getOrNull(path.size - 2) == "author") "author" else tag
                    if (inside) told.getOrPut(key) { StringBuilder() }.append(c, from, n) else if (tag == "title" && path.size == 2) title += String(c, from, n)
                }

                override fun endElement(uri: String?, local: String?, q: String) {
                    path.removeLastOrNull()
                    if (q.substringAfter(':') != "entry") return
                    inside = false
                    fun t(k: String) = told[k]?.toString()?.replace(Regex("<[^>]*>"), " ")?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
                    val best = books.minByOrNull { ORDER.indexOf(it.first).let { i -> if (i < 0) 99 else i } }
                    if (t("title").isNotEmpty() && (best != null || list.isNotEmpty()))
                        entries += Entry(t("title"), t("author"), t("summary").ifEmpty { t("content") }.take(300), small.ifEmpty { cover }, if (best == null) list else "", best?.second.orEmpty(), best?.first.orEmpty())
                }
            },
        )
        return Feed(title.trim(), entries, next, search)
    }

    /** The address to ask at, out of a library's own description of its search. */
    fun template(xml: InputStream, at: HttpUrl): String {
        var found = ""
        OtherBooks.parse(
            xml,
            object : DefaultHandler() {
                override fun startElement(uri: String?, local: String?, q: String, a: Attributes) {
                    val t = a.getValue("template") ?: return
                    if (q.substringAfter(':') == "Url" && "atom" in a.getValue("type").orEmpty() && "{searchTerms" in t && found.isEmpty())
                        found = at.resolve(t.replace(Regex("\\{searchTerms\\??\\}"), "KUEASKS").replace(Regex("\\{[^}]*\\}"), ""))?.toString().orEmpty()
                }
            },
        )
        return found
    }

    /** Plain http only to something in the house: a name and password would be there for anyone to read outside it. */
    fun allowed(u: HttpUrl): Boolean {
        if (u.isHttps) return true
        val h = u.host
        val n = h.split('.').mapNotNull { it.toIntOrNull() }
        if (n.size == 4) return n[0] == 10 || n[0] == 127 || (n[0] == 192 && n[1] == 168) || (n[0] == 172 && n[1] in 16..31) || (n[0] == 100 && n[1] in 64..127)
        return '.' !in h || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home")
    }

    /** What was typed, as an address: https unless it is in the house, or says otherwise. */
    fun address(typed: String): HttpUrl? {
        val t = typed.trim().replace(Regex("^opds://", RegexOption.IGNORE_CASE), "http://")
        if (t.isEmpty() || ' ' in t) return null
        if ("://" in t) return t.toHttpUrlOrNull()?.takeIf { allowed(it) }
        val plain = "http://$t".toHttpUrlOrNull() ?: return null
        return if (allowed(plain)) plain else "https://$t".toHttpUrlOrNull()
    }
}

/** The libraries added, what they have, and getting books from them. */
object Libraries {
    private val gson = Gson()

    var all by mutableStateOf<List<Library>>(emptyList())
        private set

    val coming = mutableStateMapOf<String, Boolean>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun prefs(c: Context) = c.getSharedPreferences("libraries", Context.MODE_PRIVATE)

    fun init(c: Context) {
        all = runCatching { gson.fromJson<List<Library>>(prefs(c).getString("all", "[]"), object : TypeToken<List<Library>>() {}.type) }.getOrNull().orEmpty()
    }

    private fun keep(c: Context, list: List<Library>) {
        all = list
        prefs(c).edit().putString("all", gson.toJson(list)).apply()
    }

    fun drop(c: Context, l: Library) {
        Secrets.forget(c, l.id)
        keep(c, all - l)
    }

    /** Asks [url] of [l]: its name and password go to its own address alone, never on to another. */
    private fun ask(l: Library, password: String, url: HttpUrl): Response {
        if (!Opds.allowed(url)) throw IOException("That address isn't safe to use away from home.")
        val home = l.url.toHttpUrlOrNull()
        val r = Request.Builder().url(url).header("User-Agent", "KueBooks/" + BuildConfig.VERSION_NAME)
        if (l.user.isNotEmpty() && url.host == home?.host && url.port == home.port) r.header("Authorization", Credentials.basic(l.user, password, Charsets.UTF_8))
        val a = Net.http.newCall(r.build()).execute()
        if (a.isSuccessful) return a
        a.close()
        throw IOException(if (a.code == 401 || a.code == 403) "It wants a name and password, or those aren't right." else "It answered " + a.code + ".")
    }

    suspend fun feed(c: Context, l: Library, url: String, password: String? = null): Opds.Feed =
        withContext(Dispatchers.IO) {
            val u = url.toHttpUrlOrNull() ?: throw IOException("That address can't be read.")
            ask(l, password ?: Secrets.read(c, l.id).orEmpty(), u).use { Opds.parse(it.body.byteStream(), it.request.url) }
        }

    /** Tries what was typed, then the usual places under it, and keeps the first that is a library. What went wrong, or "". */
    suspend fun add(c: Context, typed: String, user: String, password: String): String {
        val u = Opds.address(typed) ?: return "Type its address, such as 192.168.1.20:8080/opds."
        var why = ""
        for (at in listOf(u, u.newBuilder().addPathSegment("opds").build()).distinct()) {
            val l = Library(at.toString(), "", user.trim())
            try {
                val f = feed(c, l, at.toString(), password)
                if (f.entries.isEmpty()) continue
                if (password.isNotEmpty()) Secrets.keep(c, l.id, password)
                keep(c, all.filter { it.id != l.id } + l.copy(name = f.title.ifEmpty { at.host }))
                return ""
            } catch (e: Exception) {
                Report.note("library not added: " + e.javaClass.simpleName)
                if (why.isEmpty() || e is IOException && "password" in e.message.orEmpty()) why = if (e is IOException && e.message.orEmpty().startsWith("It ")) e.message!! else ""
            }
        }
        return why.ifEmpty { "No library was found at that address." }
    }

    /** What matches [words] in [l], or null when it has no search. */
    suspend fun search(c: Context, l: Library, how: String, words: String): Opds.Feed? =
        withContext(Dispatchers.IO) {
            var t = how
            if ("KUEASKS" !in t) t = runCatching { ask(l, Secrets.read(c, l.id).orEmpty(), how.toHttpUrlOrNull()!!).use { Opds.template(it.body.byteStream(), it.request.url) } }.getOrDefault("")
            if (t.isEmpty()) null else feed(c, l, t.replace("KUEASKS", Uri.encode(words.trim())))
        }

    fun idOf(e: Opds.Entry) = "o:" + UUID.nameUUIDFromBytes(e.book.toByteArray())

    fun get(c: Context, l: Library, e: Opds.Entry) {
        val id = idOf(e)
        if (coming[id] == true) return
        coming[id] = true
        scope.launch {
            val f = runCatching { withContext(Dispatchers.IO) { fetch(c, l, e) } }.onFailure { Report.note("a library's book didn't come: $it") }.getOrNull()
            if (f != null) {
                Shelf.addOwn(Book(id, e.title, e.author, kind = e.kind, uri = Uri.fromFile(f).toString(), size = f.length(), added = System.currentTimeMillis()))
                Shelf.told = e.title + " is on the shelf."
            } else Shelf.told = e.title + " couldn't be fetched. Try again."
            coming.remove(id)
        }
    }

    private fun fetch(c: Context, l: Library, e: Opds.Entry): File {
        val target = File(Shelf.own(), idOf(e).replace(':', '_') + "." + e.kind)
        val part = File(target.path + ".part")
        try {
            ask(l, Secrets.read(c, l.id).orEmpty(), e.book.toHttpUrlOrNull()!!).use { r -> part.outputStream().use { r.body.byteStream().copyTo(it) } }
            if (part.length() < 100 || !part.renameTo(target)) throw IOException("not a whole book")
        } finally {
            part.delete()
        }
        return target
    }

    private suspend fun cover(c: Context, l: Library, url: String): Bitmap? =
        withContext(Dispatchers.IO) { runCatching { ask(l, Secrets.read(c, l.id).orEmpty(), url.toHttpUrlOrNull()!!).use { it.body.bytes() }.let { b -> BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = if (b.size > 400_000) 4 else 1 }) } }.getOrNull() }

    // The page

    @Composable
    internal fun Field(hint: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) {
        KueUpdate.Typing(value)
        Box(with(KueSettings) { Modifier.fillMaxWidth().field(K.look) }, contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Words(hint, 15, K.Soft.copy(alpha = 0.6f))
            BasicTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins), cursorBrush = SolidColor(K.Accent), visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None)
        }
    }

    @Composable
    fun Show(onBack: () -> Unit, onOpen: (String) -> Unit) {
        val c = LocalContext.current
        val scope = rememberCoroutineScope()
        var at by remember { mutableStateOf<Library?>(null) }
        var typed by remember { mutableStateOf("") }
        var user by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var saying by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val l = at
        if (l != null) {
            Inside(l, { at = null }, onOpen)
            return
        }
        Column(Modifier.fillMaxSize()) {
            Title("Libraries", onBack)
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(all, key = { it.id }) { x ->
                    Row(Modifier.fillMaxWidth().clickable { at = x }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        KueSettings.Icon(BookIcons.CLOUD, 20.dp, K.KueBlue)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Words(x.name, 15, bold = true)
                            Words(x.url.substringAfter("://"), 12, K.Soft)
                        }
                        KueSettings.CloseButton(K.look, "Stop using " + x.name, 40.dp) { drop(c, x) }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Words("Your own books at home (Calibre, Kavita, Komga and others), or any library with an OPDS address.", 13, K.Soft)
                        Field("192.168.1.20:8080/opds", typed) { typed = it }
                        Field("Name, if it asks for one", user) { user = it }
                        Field("Password, if it asks for one", password, secret = true) { password = it }
                        if (saying.isNotEmpty()) Words(saying, 15, K.Accent)
                        Button(if (busy) "Looking there" else "Add this library", main = true, icon = KueSettings.Icons.PLUS) {
                            if (busy) return@Button
                            busy = true
                            saying = ""
                            scope.launch {
                                saying = add(c, typed, user, password)
                                busy = false
                                if (saying.isEmpty()) {
                                    typed = ""
                                    user = ""
                                    password = ""
                                    at = all.last()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Inside(l: Library, onBack: () -> Unit, onOpen: (String) -> Unit) {
        val c = LocalContext.current
        val way = remember(l.id) { mutableStateListOf(l.url to l.name) }
        var words by remember(l.id) { mutableStateOf("") }
        val found = remember(l.id) { mutableStateListOf<Opds.Entry>() }
        var next by remember(l.id) { mutableStateOf("") }
        var how by remember(l.id) { mutableStateOf("") }
        var looking by remember(l.id) { mutableStateOf(true) }
        var wrong by remember(l.id) { mutableStateOf("") }
        val here = way.last()
        BackHandler { if (words.isNotEmpty()) words = "" else if (way.size > 1) way.removeAt(way.size - 1) else onBack() }
        LaunchedEffect(here, words) {
            if (words.isNotEmpty()) delay(600)
            looking = true
            wrong = ""
            found.clear()
            next = ""
            try {
                val f = if (words.isBlank()) feed(c, l, here.first) else search(c, l, how, words)
                if (f == null) wrong = "This library has no search."
                else {
                    found += f.entries
                    next = f.next
                    if (f.search.isNotEmpty()) how = f.search
                }
            } catch (e: IOException) {
                wrong = e.message?.takeIf { it.startsWith("It ") || it.startsWith("That ") } ?: (l.name + " couldn't be reached.")
            }
            looking = false
        }
        Column(Modifier.fillMaxSize()) {
            Title(here.second, { if (way.size > 1) way.removeAt(way.size - 1) else onBack() })
            if (how.isNotEmpty()) Box(Modifier.padding(horizontal = 16.dp)) { ShelfPage.SearchField(words, "Search " + l.name) { words = it } }
            LazyColumn(Modifier.fillMaxSize()) {
                items(found.size) { i ->
                    val e = found[i]
                    Row(Modifier.fillMaxWidth().then(if (e.list.isNotEmpty()) Modifier.clickable { words = ""; way += e.list to e.title } else Modifier).heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (e.book.isNotEmpty()) {
                            val picture by produceState<Bitmap?>(null, e.cover) { value = if (e.cover.isEmpty()) null else cover(c, l, e.cover) }
                            val shape = RoundedCornerShape(6.dp)
                            val p = picture
                            if (p != null) Image(p.asImageBitmap(), null, Modifier.size(42.dp, 42.dp * Shelf.COVER_TALL).clip(shape), contentScale = ContentScale.Crop) else Box(Modifier.size(42.dp, 42.dp * Shelf.COVER_TALL).clip(shape).background(K.Raised))
                        } else KueSettings.Icon(BookIcons.FOLDER, 22.dp, K.KueBlue)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Words(e.title, 15, bold = true)
                            val under = if (e.book.isNotEmpty()) e.author else e.about.take(90)
                            if (under.isNotBlank()) Words(under, 13, K.Soft)
                        }
                        if (e.book.isNotEmpty()) {
                            Spacer(Modifier.width(10.dp))
                            when {
                                Shelf.get(idOf(e)) != null -> Button("Read") { onOpen(idOf(e)) }
                                coming[idOf(e)] == true -> Words("Fetching", 15, K.Soft)
                                else -> Button("Get", main = true) { get(c, l, e) }
                            }
                        }
                    }
                }
                item {
                    if (next.isNotEmpty() && !looking)
                        LaunchedEffect(next) {
                            runCatching { feed(c, l, next) }.onSuccess {
                                val new = it.entries.filter { e -> e !in found }
                                found += new
                                next = if (new.isEmpty()) "" else it.next
                            }.onFailure { next = "" }
                        }
                    FlowRow(Modifier.padding(16.dp)) { if (looking) Words("Looking", 15, K.Soft) else if (wrong.isNotEmpty()) Words(wrong, 15, K.Soft) else if (found.isEmpty()) Words("Nothing here.", 15, K.Soft) }
                }
            }
        }
    }
}
