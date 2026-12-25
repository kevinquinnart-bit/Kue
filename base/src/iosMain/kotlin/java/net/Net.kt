// v2026.12.25
package java.net

import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.nio.charset.Charset
import kue.base.percent
import kue.base.unpercent
import okhttp3.OkHttpClient
import okhttp3.Request

open class UnknownHostException(message: String? = null) : IOException(message)

open class ConnectException(message: String? = null) : IOException(message)

open class NoRouteToHostException(message: String? = null) : IOException(message)

open class SocketException(message: String? = null) : IOException(message)

open class SocketTimeoutException(message: String? = null) : InterruptedIOException(message)

open class ProtocolException(message: String? = null) : IOException(message)

open class MalformedURLException(message: String? = null) : IOException(message)

class URISyntaxException(input: String, reason: String) : Exception("$reason: $input")

object URLEncoder {
    fun encode(text: String, charset: String = "UTF-8"): String =
        percent(text, "*").replace("%20", "+").replace("~", "%7E")

    fun encode(text: String, charset: Charset): String = encode(text)
}

object URLDecoder {
    fun decode(text: String, charset: String = "UTF-8"): String = unpercent(text, true)

    fun decode(text: String, charset: Charset): String = unpercent(text, true)
}

private val shape = Regex("^(?:([^:/?#]+):)?(?://([^/?#]*))?([^?#]*)(?:\\?([^#]*))?(?:#(.*))?")

/** An address in its pieces. */
class URI(private val text: String) {
    private val m = (shape.find(text) ?: throw URISyntaxException(text, "Malformed"))
    val scheme: String? = m.groups[1]?.value
    val rawAuthority: String? = m.groups[2]?.value
    val rawPath: String = m.groupValues[3]
    val rawQuery: String? = m.groups[4]?.value
    val rawFragment: String? = m.groups[5]?.value

    init {
        if (text.any { it == ' ' || it == '<' || it == '>' || it == '"' })
            throw URISyntaxException(text, "Illegal character")
    }

    val authority: String?
        get() = rawAuthority?.let { unpercent(it, false) }

    val host: String?
        get() = rawAuthority?.substringAfterLast('@')?.replace(Regex(":\\d*$"), "")?.ifEmpty { null }

    val port: Int
        get() = rawAuthority?.let { Regex(":(\\d+)$").find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: -1

    val rawUserInfo: String?
        get() = rawAuthority?.takeIf { '@' in it }?.substringBeforeLast('@')

    val userInfo: String?
        get() = rawAuthority?.let { if ('@' in it) unpercent(it.substringBeforeLast('@'), false) else null }

    val path: String
        get() = unpercent(rawPath, false)

    val query: String?
        get() = rawQuery?.let { unpercent(it, false) }

    val fragment: String?
        get() = rawFragment?.let { unpercent(it, false) }

    fun resolve(other: String): URI {
        val o = URI(other)
        if (o.scheme != null) return o
        val start = if (scheme != null) "$scheme:" else ""
        if (o.rawAuthority != null) return URI("$start$other")
        val base = start + if (rawAuthority != null) "//$rawAuthority" else ""
        if (o.rawPath.isEmpty()) return URI(base + rawPath + other)
        val path = if (o.rawPath.startsWith("/")) o.rawPath else rawPath.substringBeforeLast('/', "") + "/" + o.rawPath
        val tidy = ArrayList<String>()
        val parts = path.split('/')
        parts.forEachIndexed { i, p ->
            if (p == "..") {
                if (tidy.size > 1) tidy.removeAt(tidy.size - 1)
                if (i == parts.lastIndex) tidy += ""
            } else if (p == ".") {
                if (i == parts.lastIndex) tidy += ""
            } else tidy += p
        }
        return URI(
            base + tidy.joinToString("/") + (o.rawQuery?.let { "?$it" } ?: "") + (o.rawFragment?.let { "#$it" } ?: "")
        )
    }

    fun toURL(): URL = URL(text)

    fun toASCIIString(): String = text

    override fun equals(other: Any?): Boolean = other is URI && other.text == text

    override fun hashCode(): Int = text.hashCode()

    override fun toString(): String = text

    companion object {
        fun create(text: String): URI =
            try {
                URI(text)
            } catch (e: URISyntaxException) {
                throw IllegalArgumentException(e.message, e)
            }
    }
}

class URL(private val text: String) {
    private val uri =
        try {
            URI(text.replace(" ", "%20"))
        } catch (e: URISyntaxException) {
            throw MalformedURLException(e.message)
        }

    init {
        if (uri.scheme == null) throw MalformedURLException("no protocol: $text")
    }

    val protocol: String
        get() = uri.scheme ?: ""

    val host: String
        get() = uri.host ?: ""

    val port: Int
        get() = uri.port

    val path: String
        get() = uri.rawPath

    val query: String?
        get() = uri.rawQuery

    val file: String
        get() = uri.rawPath + (uri.rawQuery?.let { "?$it" } ?: "")

    val ref: String?
        get() = uri.rawFragment

    fun openStream(): InputStream =
        OkHttpClient().newCall(Request.Builder().url(text).build()).execute().body.byteStream()

    fun toURI(): URI = uri

    fun toExternalForm(): String = text

    override fun equals(other: Any?): Boolean = other is URL && other.text == text

    override fun hashCode(): Int = text.hashCode()

    override fun toString(): String = text
}
