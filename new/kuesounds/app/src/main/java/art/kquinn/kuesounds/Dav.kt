// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import android.util.Xml
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser

/**
 * Cloud accounts reached by WebDAV: Nextcloud, ownCloud, pCloud, Koofr, Yandex Disk, most home storage boxes (Synology,
 * QNAP, WD) and anything else that speaks WebDAV. Each account is an address, a name and a password, and is used for
 * the parts ticked for it (Music, Books, Podcasts), read only.
 *
 * Its files are given ids of their own ("dav:" and a code) and stand in for Drive files everywhere: the Drive layer
 * hands any "dav:" id to here, so reading song details, covers, playing, saving and casting all work the same way.
 */
object Dav {
    /** One account: [id] is fixed; [base] the address of the folder to start from. */
    data class Account(
        val id: String,
        val label: String,
        val base: String,
        val user: String,
        val pass: String,
        val parts: Set<String> = emptySet(),
    )

    private lateinit var app: Context
    private val gson = Gson()

    /** Changes when accounts are added, taken off or given other parts, for screens to follow. */
    var changes by mutableIntStateOf(0)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
    }

    private fun prefs() = app.getSharedPreferences("dav", Context.MODE_PRIVATE)

    // The accounts, kept on this phone only (their passwords never leave it).

    fun accounts(): List<Account> =
        if (!::app.isInitialized) emptyList()
        else
            runCatching {
                    gson
                        .fromJson<List<Account>>(
                            prefs().getString("accounts", "[]"),
                            object : TypeToken<List<Account>>() {}.type,
                        )
                        .map { @Suppress("USELESS_ELVIS") it.copy(parts = it.parts ?: emptySet()) }
                }
                .getOrDefault(emptyList())

    private fun keep(list: List<Account>) {
        prefs().edit().putString("accounts", gson.toJson(list)).apply()
        changes++
    }

    fun accountsFor(part: String): List<Account> = accounts().filter { part in it.parts }

    fun setParts(id: String, parts: Set<String>) =
        keep(accounts().map { if (it.id == id) it.copy(parts = parts) else it })

    fun remove(id: String) {
        keep(accounts().filter { it.id != id })
        forgetFiles(id)
    }

    /**
     * Checks the address, name and password work, then keeps the account. Gives back what went wrong in plain words, or
     * "" when it was added. Off the main thread.
     */
    fun add(label: String, address: String, user: String, pass: String): String {
        var base = address.trim()
        if (base.isEmpty()) return "Type the account's address."
        if (!base.startsWith("http://") && !base.startsWith("https://")) base = "https://$base"
        if (!base.endsWith("/")) base += "/"
        val a =
            Account(
                hash(base + "\n" + user.trim()).take(10),
                label.trim().ifEmpty { URI(base).host ?: "WebDAV" },
                base,
                user.trim(),
                pass,
            )
        val answer = runCatching { propfind(a, base, 0) }
        answer.exceptionOrNull()?.let {
            return "That didn't work: " + (it.message ?: "the address couldn't be reached") + "."
        }
        keep(accounts().filter { it.id != a.id } + a)
        return ""
    }

    // Which account and address each file found has, by its id, kept on the phone.

    private data class Where(val account: String, val url: String, val part: String)

    private val files: MutableMap<String, Where> by lazy {
        runCatching {
            val f = File(app.filesDir, "dav-files.json")
            if (f.exists())
                gson.fromJson<MutableMap<String, Where>>(
                    f.readText(),
                    object : TypeToken<MutableMap<String, Where>>() {}.type,
                )
            else null
        }
            .getOrNull() ?: HashMap()
    }

    private fun saveFiles() = runCatching { File(app.filesDir, "dav-files.json").writeText(gson.toJson(files)) }

    private fun forgetFiles(account: String, part: String? = null) =
        synchronized(files) {
            files.entries.removeAll { it.value.account == account && (part == null || it.value.part == part) }
            saveFiles()
        }

    fun forgetPart(account: String, part: String) = forgetFiles(account, part)

    fun isDav(id: String) = id.startsWith("dav:")

    /** The address of the file [id], for playing it; "" when it isn't known. */
    fun urlOf(id: String): String = synchronized(files) { files[id]?.url.orEmpty() }

    private fun accountOf(id: String): Account? =
        synchronized(files) { files[id] }?.let { w -> accounts().firstOrNull { it.id == w.account } }

    /** The sign-in to send with a request to [url], when it is to one of the accounts; null when it isn't. */
    fun signInFor(url: String): String? {
        val a =
            accounts().firstOrNull {
                url.startsWith(it.base) || runCatching { URI(url).host == URI(it.base).host }.getOrDefault(false)
            } ?: return null
        return Credentials.basic(a.user, a.pass)
    }

    // Reading ---------------------------------------------------------------------------------------------------

    private fun get(id: String, range: String? = null): Response {
        val a = accountOf(id) ?: throw IOException("that file isn't known any more; look again in Settings")
        val req =
            Request.Builder()
                .url(urlOf(id))
                .header("Authorization", Credentials.basic(a.user, a.pass))
                .apply { if (range != null) header("Range", range) }
                .build()
        val r = Drive.http.newCall(req).execute()
        if (r.code == 401) {
            r.close()
            throw IOException(a.label + " turned down the name and password")
        }
        if (!r.isSuccessful) {
            val c = r.code
            r.close()
            throw IOException(a.label + " answered $c")
        }
        return r
    }

    fun readRange(id: String, from: Long, to: Long): ByteArray =
        get(id, "bytes=$from-$to").use { r ->
            val bytes = r.body.bytes()
            if (r.code == 200 && bytes.size > (to - from + 1))
                bytes.copyOfRange(from.toInt(), minOf(bytes.size, (to + 1).toInt()))
            else bytes
        }

    fun download(id: String, target: File) =
        get(id).use { r ->
            target.parentFile?.mkdirs()
            r.body.byteStream().use { input -> target.outputStream().use { input.copyTo(it) } }
        }

    fun sizeNow(id: String): Long = runCatching {
        val a = accountOf(id) ?: return -1L
        propfind(a, urlOf(id), 0).firstOrNull()?.size ?: -1L
    }
        .getOrDefault(-1L)

    // Listing ---------------------------------------------------------------------------------------------------

    private class Entry(
        val url: String,
        val name: String,
        val folder: Boolean,
        val type: String,
        val size: Long,
        val modified: String,
    )

    private const val ASK =
        """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontenttype/><d:getcontentlength/><d:getlastmodified/><d:displayname/></d:prop></d:propfind>"""

    /** Asks for what is at [url]: itself only (depth 0) or what is in it too (depth 1). */
    private fun propfind(a: Account, url: String, depth: Int): List<Entry> {
        val req =
            Request.Builder()
                .url(url)
                .header("Authorization", Credentials.basic(a.user, a.pass))
                .header("Depth", depth.toString())
                .method("PROPFIND", ASK.toRequestBody("application/xml; charset=utf-8".toMediaType()))
                .build()
        Drive.http.newCall(req).execute().use { r ->
            if (r.code == 401) throw IOException("the name or password was turned down")
            if (r.code == 404) throw IOException("there's no folder at that address")
            if (r.code != 207 && !r.isSuccessful)
                throw IOException("the account answered " + r.code + " (is it a WebDAV address?)")
            return parse(r.body.string(), url)
        }
    }

    private fun parse(xml: String, asked: String): List<Entry> {
        val out = ArrayList<Entry>()
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        p.setInput(xml.reader())
        var href = ""
        var folder = false
        var type = ""
        var size = 0L
        var mod = ""
        var shown = ""
        var text = StringBuilder()
        val root = URI(asked)
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> {
                    text = StringBuilder()
                    when (p.name) {
                        "response" -> {
                            href = ""
                            folder = false
                            type = ""
                            size = 0L
                            mod = ""
                            shown = ""
                        }
                        "collection" -> folder = true
                    }
                }
                XmlPullParser.TEXT -> text.append(p.text)
                XmlPullParser.END_TAG ->
                    when (p.name) {
                        "href" -> href = text.toString().trim()
                        "getcontenttype" -> type = text.toString().trim()
                        "getcontentlength" -> size = text.toString().trim().toLongOrNull() ?: 0L
                        "getlastmodified" -> mod = text.toString().trim()
                        "displayname" -> shown = text.toString().trim()
                        "response" ->
                            if (href.isNotEmpty()) {
                                val full = root.resolve(href).toString()
                                val name = shown.ifEmpty {
                                    URLDecoder.decode(full.trimEnd('/').substringAfterLast('/'), "UTF-8")
                                }
                                out += Entry(full, name, folder, type, size, stamp(mod))
                            }
                    }
            }
        }
        return out
    }

    /** WebDAV's date as the Drive gives its dates. */
    private fun stamp(http: String): String = runCatching {
        val d = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).parse(http)!!
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
            .format(d)
    }
        .getOrDefault("1970-01-01T00:00:00.000Z")

    private fun same(a: String, b: String) = a.trimEnd('/') == b.trimEnd('/')

    /**
     * Every file and folder under the account's address, as Drive files (folders with the Drive's folder type), for
     * [part]; each remembered so it can be read later. Walks folder by folder. Off the main thread.
     */
    fun listAll(a: Account, part: String, found: (Int) -> Unit = {}): List<Drive.FileInfo> {
        val out = ArrayList<Drive.FileInfo>()
        val where = HashMap<String, Where>()
        val todo = ArrayDeque<Pair<String, String?>>()
        todo += a.base to null
        val seen = HashSet<String>()
        while (todo.isNotEmpty() && out.size < 200_000) {
            val (url, parent) = todo.removeFirst()
            if (!seen.add(url.trimEnd('/'))) continue
            val here = propfind(a, url, 1)
            val folderId = "dav:" + hash(url.trimEnd('/'))
            for (e in here) {
                if (same(e.url, url)) continue
                val id = "dav:" + hash(e.url.trimEnd('/'))
                where[id] = Where(a.id, e.url, part)
                if (e.folder) {
                    out +=
                        Drive.FileInfo(
                            id,
                            e.name,
                            "application/vnd.google-apps.folder",
                            0,
                            if (parent == null) null else folderId,
                            e.modified,
                        )
                    todo += e.url to folderId
                } else {
                    out +=
                        Drive.FileInfo(
                            id,
                            e.name,
                            e.type.ifEmpty { guessType(e.name) },
                            e.size,
                            if (parent == null) null else folderId,
                            e.modified,
                        )
                }
            }
            found(out.size)
        }
        synchronized(files) {
            files.entries.removeAll { it.value.account == a.id && it.value.part == part && it.key !in where }
            files.putAll(where)
            saveFiles()
        }
        return out
    }

    private fun guessType(name: String): String =
        when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "mp3" -> "audio/mpeg"
            "m4a",
            "m4b",
            "aac" -> "audio/mp4"
            "flac" -> "audio/flac"
            "ogg",
            "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "epub" -> "application/epub+zip"
            "pdf" -> "application/pdf"
            "jpg",
            "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            else -> "application/octet-stream"
        }

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
}
