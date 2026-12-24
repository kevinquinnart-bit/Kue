// v2026.12.24
package art.kquinn.kuetv

import android.content.Context
import android.net.wifi.WifiManager
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * Media servers on the Wi-Fi: a NAS's own (Synology Media Server, WD, QNAP, Plex's and others speak it), found by
 * themselves, their folders browsed and their videos played straight from them. No passwords: what a media server
 * shares, it shares with the whole home network.
 */
object Dlna {
    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    /** A media server: its name and where to ask it for its folders. */
    class Server(val name: String, val control: String)

    /** A folder or a video on a media server. For a video, [url] plays it. */
    class Entry(
        val id: String,
        val title: String,
        val folder: Boolean,
        val url: String = "",
        val bytes: Long = 0,
        val minutes: Int = 0,
    )

    /** Looks for media servers on the Wi-Fi for a few seconds. Off the screen's thread. */
    fun find(context: Context, seconds: Int = 3): List<Server> {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = runCatching {
            wifi?.createMulticastLock("kuetv-dlna")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
            .getOrNull()
        val places = LinkedHashSet<String>()
        try {
            DatagramSocket().use { sock ->
                sock.soTimeout = 500
                val ask =
                    ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\n" +
                            "ST: urn:schemas-upnp-org:device:MediaServer:1\r\n\r\n")
                        .toByteArray()
                val group = InetAddress.getByName("239.255.255.250")
                repeat(2) { sock.send(DatagramPacket(ask, ask.size, group, 1900)) }
                val until = System.currentTimeMillis() + seconds * 1000L
                val buf = ByteArray(4096)
                while (System.currentTimeMillis() < until) {
                    val p = DatagramPacket(buf, buf.size)
                    if (runCatching { sock.receive(p) }.isFailure) continue
                    location(String(p.data, 0, p.length, Charsets.UTF_8))?.let { places += it }
                }
            }
        } finally {
            runCatching { lock?.release() }
        }
        Report.note("Network videos", "found " + places.size + " media servers")
        return places.mapNotNull { at -> runCatching { device(get(at), at) }.getOrNull() }.distinctBy { it.control }
    }

    /** The folders and videos in [folder] ("0" is the top) of [server]. Off the screen's thread. */
    fun browse(server: Server, folder: String): List<Entry> {
        val body =
            """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>
<u:Browse xmlns:u="urn:schemas-upnp-org:service:ContentDirectory:1"><ObjectID>${escape(folder)}</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag>
<Filter>*</Filter><StartingIndex>0</StartingIndex><RequestedCount>500</RequestedCount><SortCriteria></SortCriteria></u:Browse></s:Body></s:Envelope>"""
        val request =
            Request.Builder()
                .url(server.control)
                .post(body.toRequestBody("text/xml; charset=\"utf-8\"".toMediaType()))
                .header("SOAPACTION", "\"urn:schemas-upnp-org:service:ContentDirectory:1#Browse\"")
                .build()
        val text =
            http.newCall(request).execute().use { r ->
                if (!r.isSuccessful) throw IOException("The media server answered " + r.code) else r.body.string()
            }
        return entries(text)
    }

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("answered " + r.code) else r.body.string()
        }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Where a server's description is, from its answer to the search; null for an answer without one. */
    internal fun location(answer: String): String? =
        answer
            .lines()
            .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?.takeIf { it.startsWith("http") }

    private fun parse(xml: String): Document =
        DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = false }
            .newDocumentBuilder()
            .parse(xml.byteInputStream(Charsets.UTF_8))

    private fun local(n: Node) = n.nodeName.substringAfter(':')

    private fun children(n: Node): List<Node> = (0 until n.childNodes.length).map { n.childNodes.item(it) }

    private fun all(n: Node, name: String): List<Node> =
        children(n).flatMap { c ->
            (if (c.nodeType == Node.ELEMENT_NODE && local(c) == name) listOf(c) else emptyList()) + all(c, name)
        }

    private fun text(n: Node, name: String): String =
        children(n).firstOrNull { it.nodeType == Node.ELEMENT_NODE && local(it) == name }?.textContent?.trim().orEmpty()

    /** A server's description read: its name, and the address of its folders, made whole from [at]. */
    internal fun device(xml: String, at: String): Server? {
        val doc = parse(xml)
        val base = text(doc.documentElement, "URLBase").ifBlank { at }
        val dev = all(doc, "device").firstOrNull() ?: return null
        val name = text(dev, "friendlyName").ifBlank { "Media server" }
        val service =
            all(doc, "service").firstOrNull { text(it, "serviceType").contains("ContentDirectory") } ?: return null
        val control =
            text(service, "controlURL").ifBlank {
                return null
            }
        return Server(name, URI(base).resolve(control).toString())
    }

    /** A server's answer to Browse read: its folders, then its videos (music and pictures left out). */
    internal fun entries(soap: String): List<Entry> {
        val result = all(parse(soap), "Result").firstOrNull()?.textContent?.trim().orEmpty()
        if (result.isEmpty()) return emptyList()
        val didl = parse(result)
        val folders = all(didl, "container").map { Entry((it as Element).getAttribute("id"), text(it, "title"), true) }
        val videos =
            all(didl, "item").mapNotNull { item ->
                val res =
                    children(item)
                        .filter { it.nodeType == Node.ELEMENT_NODE && local(it) == "res" }
                        .map { it as Element }
                val video =
                    res.firstOrNull {
                        it.getAttribute("protocolInfo").contains("video/", ignoreCase = true) &&
                            it.textContent.trim().startsWith("http")
                    }
                        ?: res.firstOrNull { it.textContent.trim().startsWith("http") }
                            ?.takeIf { text(item, "class").contains("videoItem") }
                        ?: return@mapNotNull null
                Entry(
                    (item as Element).getAttribute("id"),
                    text(item, "title"),
                    false,
                    video.textContent.trim(),
                    video.getAttribute("size").toLongOrNull() ?: 0,
                    minutes(video.getAttribute("duration")),
                )
            }
        return folders.sortedBy { it.title.lowercase() } + videos.sortedBy { it.title.lowercase() }
    }

    /** "1:45:12.000" as 105 minutes. */
    internal fun minutes(duration: String): Int {
        val p = duration.substringBefore('.').split(':').mapNotNull { it.toIntOrNull() }
        return if (p.size == 3) p[0] * 60 + p[1] else 0
    }
}
