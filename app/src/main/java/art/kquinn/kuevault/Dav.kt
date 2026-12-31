// v2026.12.31
package art.kquinn.kuevault

import android.content.Context
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.w3c.dom.Element

/**
 * Any cloud that speaks WebDAV, the plain way of keeping files over the web: Nextcloud, ownCloud, Koofr, pCloud, a
 * network drive's own cloud, and many a web host. Nobody has to be registered with first: its address, a name and an app
 * password are all it takes.
 */
class DavStore(private val place: Place, private val password: String, private val http: OkHttpClient = client) : Store {
    /** One thing in a folder there. */
    data class Entry(val path: String, val folder: Boolean, val size: Long, val modifiedMs: Long, val used: Long? = null, val free: Long? = null)

    private val base: HttpUrl = place.host.trimEnd('/').plus("/").toHttpUrlOrNull() ?: throw HomeStore.Unreachable("That address can't be read.")

    /** [path] from KueVault's own root, its parts made safe for an address. */
    private fun url(path: String): HttpUrl = path.split('/').filter { it.isNotEmpty() }.fold(base) { u, p -> u.newBuilder().addPathSegment(p).build() }.let { u -> if (u.pathSegments.lastOrNull() == "") u else u }

    private fun ask(method: String, path: String, body: RequestBody? = null, vararg heads: Pair<String, String>): okhttp3.Response {
        val r = Request.Builder().url(url(path)).method(method, body).header("Authorization", Credentials.basic(place.user, password, Charsets.UTF_8))
        for ((k, v) in heads) r.header(k, v)
        val a =
            try {
                http.newCall(r.build()).execute()
            } catch (e: IOException) {
                throw HomeStore.Unreachable("Couldn't reach " + place.label + ". Check the internet and its address.")
            }
        if (a.code == 401 || a.code == 403) {
            a.close()
            throw HomeStore.Unreachable(place.label + " turned the name and password down. Many clouds want an app password, made in their own settings.")
        }
        if (a.code == 507) {
            a.close()
            throw IOException(place.label + " is full.")
        }
        return a
    }

    private fun find(path: String, depth: Int): List<Entry>? =
        ask("PROPFIND", path, ASK.toRequestBody("application/xml; charset=utf-8".toMediaTypeOrNull()), "Depth" to depth.toString()).use { a ->
            if (a.code == 404) return null
            if (a.code != 207) throw IOException(place.label + " answered " + a.code + ".")
            read(a.body.string())
        }

    private fun ensure(path: String) {
        var at = ""
        for (part in path.split('/')) {
            at = if (at.isEmpty()) part else "$at/$part"
            // 405: it is there already.
            ask("MKCOL", at).use { if (!it.isSuccessful && it.code != 405 && it.code != 301) throw IOException(place.label + " wouldn't make a folder (" + it.code + ").") }
        }
    }

    /** Proof the details are right: the KueVault folder is made, and the space read. */
    fun check(): Quota? {
        if (find("", 0) == null) throw HomeStore.Unreachable("There are no files at that address.")
        ensure("KueVault")
        return space()
    }

    override fun space(): Quota? {
        val e = find("KueVault", 0)?.firstOrNull() ?: find("", 0)?.firstOrNull() ?: return null
        val used = e.used?.takeIf { it >= 0 } ?: return null
        return Quota(used, e.free?.takeIf { it >= 0 }?.let { used + it })
    }

    private fun folder(section: Section) = "KueVault/" + section.title

    override fun list(section: Section): List<Store.Item> {
        val dir = folder(section)
        return find(dir, 1)
            .orEmpty()
            .filter { !it.folder }
            .map { e ->
                val name = e.path.trimEnd('/').substringAfterLast('/')
                Store.Item("$dir/$name", name, e.size, e.modifiedMs, HomeStore.mimeOf(name), place.id, section)
            }
            .sortedByDescending { it.modifiedMs }
    }

    /** [name] in [dir], or "name (2).ext" and on, so nothing already there is written over. */
    private fun free(dir: String, name: String): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|#%]"), "_")
        val there = find(dir, 1).orEmpty().map { it.path.trimEnd('/').substringAfterLast('/').lowercase() }.toSet()
        if (clean.lowercase() !in there) return "$dir/$clean"
        val dot = clean.lastIndexOf('.')
        for (n in 2..9_999) {
            val next = if (dot > 0) clean.substring(0, dot) + " ($n)" + clean.substring(dot) else "$clean ($n)"
            if (next.lowercase() !in there) return "$dir/$next"
        }
        throw IOException("too many files with that name")
    }

    override fun upload(context: Context, section: Section, uri: Uri, name: String, mime: String, size: Long, progress: (Int) -> Unit): Store.Item =
        put(section, name, mime, size, progress) { context.contentResolver.openInputStream(uri) ?: throw IOException("the file couldn't be opened") }

    /** The same from anywhere: [open] is asked again if the sending has to begin again. */
    fun put(section: Section, name: String, mime: String, size: Long, progress: (Int) -> Unit, open: () -> InputStream): Store.Item {
        val dir = folder(section)
        ensure(dir)
        val path = free(dir, name)
        var sent = 0L
        val body =
            object : RequestBody() {
                override fun contentType() = mime.toMediaTypeOrNull()

                override fun contentLength() = if (size > 0) size else -1

                override fun writeTo(sink: BufferedSink) {
                    sent = 0
                    open().use { i ->
                        val buf = ByteArray(128 * 1024)
                        var shown = -1
                        while (true) {
                            val n = i.read(buf)
                            if (n < 0) break
                            sink.write(buf, 0, n)
                            sent += n
                            if (size > 0) (sent * 100 / size).toInt().let { if (it != shown) { shown = it; progress(it) } }
                        }
                    }
                }
            }
        ask("PUT", path, body).use { if (!it.isSuccessful) throw IOException(place.label + " wouldn't take it (" + it.code + ").") }
        // What is there has to be the whole of it.
        val there = find(path, 0)?.firstOrNull()?.size ?: throw IOException("it isn't there afterwards")
        if (there != sent) {
            ask("DELETE", path).close()
            throw IOException("only part of it arrived")
        }
        return Store.Item(path, path.substringAfterLast('/'), there, System.currentTimeMillis(), mime, place.id, section)
    }

    override fun download(item: Store.Item, target: File, progress: (Int) -> Unit) {
        val part = File(target.path + ".part")
        ask("GET", item.id).use { a ->
            if (!a.isSuccessful) throw IOException(place.label + " answered " + a.code + ".")
            a.body.byteStream().use { i ->
                part.outputStream().use { o ->
                    val buf = ByteArray(128 * 1024)
                    var done = 0L
                    var shown = -1
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        o.write(buf, 0, n)
                        done += n
                        if (item.size > 0) (done * 100 / item.size).toInt().let { if (it != shown) { shown = it; progress(it) } }
                    }
                }
            }
        }
        target.delete()
        if (!part.renameTo(target)) throw IOException("the downloaded file couldn't be kept")
    }

    override fun bin(item: Store.Item) {
        ensure("KueVault/Bin")
        val to = free("KueVault/Bin", item.name)
        ask("MOVE", item.id, null, "Destination" to url(to).toString(), "Overwrite" to "F").use { if (!it.isSuccessful) throw IOException(place.label + " wouldn't move it (" + it.code + ").") }
    }

    override fun delete(item: Store.Item) = ask("DELETE", item.id).use { if (!it.isSuccessful && it.code != 404) throw IOException(place.label + " wouldn't delete it (" + it.code + ").") }

    companion object {
        private val client by lazy { OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).writeTimeout(120, TimeUnit.SECONDS).followRedirects(false).build() }

        private const val ASK =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/><d:getlastmodified/><d:quota-available-bytes/><d:quota-used-bytes/></d:prop></d:propfind>"""

        /** A folder as the cloud describes it. Nothing it says is followed: only the words in it are read. */
        fun read(xml: String): List<Entry> {
            if ("<!DOCTYPE" in xml || "<!ENTITY" in xml) throw IOException("an answer that isn't WebDAV")
            val f = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            val doc = f.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray()))
            val all = doc.getElementsByTagNameNS("DAV:", "response")
            return (0 until all.length).map { all.item(it) as Element }.map { r ->
                fun text(n: String) = r.getElementsByTagNameNS("DAV:", n).item(0)?.textContent?.trim()?.ifEmpty { null }
                val href = text("href").orEmpty()
                val path = runCatching { URI(href).rawPath }.getOrNull() ?: href
                Entry(
                    URLDecoder.decode(path.replace("+", "%2B"), "UTF-8"),
                    r.getElementsByTagNameNS("DAV:", "collection").length > 0,
                    text("getcontentlength")?.toLongOrNull() ?: 0L,
                    text("getlastmodified")?.let { t -> runCatching { SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }.parse(t)?.time }.getOrNull() } ?: 0L,
                    text("quota-used-bytes")?.toLongOrNull(),
                    text("quota-available-bytes")?.toLongOrNull(),
                )
            }
        }

        /**
         * The addresses to try for what was typed: as it is when it already says where the files are, and otherwise
         * where Nextcloud and ownCloud keep them, then the top of the site. Only over https: a password goes with it.
         */
        fun tries(typed: String, user: String): List<String> {
            var t = typed.trim().trimEnd('/')
            if (t.isEmpty() || ' ' in t) return emptyList()
            if (t.startsWith("http://", true)) t = "https://" + t.drop(7)
            if (t.startsWith("dav://", true) || t.startsWith("davs://", true)) t = "https://" + t.substringAfter("://")
            if (!t.startsWith("https://", true)) t = "https://$t"
            t = t.removeSuffix("/index.php").removeSuffix("/index.php/login").removeSuffix("/login")
            if ("/dav" in t.lowercase() || "webdav" in t.lowercase()) return listOf(t)
            return listOf(t + "/remote.php/dav/files/" + URLEncoder.encode(user, "UTF-8").replace("+", "%20"), "$t/remote.php/webdav", t)
        }

        fun placeAt(url: String, user: String): Place = Place("d:" + url.lowercase() + ":" + user.lowercase(), PlaceKind.CLOUD, url.removePrefix("https://").substringBefore('/').substringBefore(':'), url, "", user)
    }
}
