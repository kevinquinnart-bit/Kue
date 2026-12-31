// v2026.12.31
package okhttp3

import android.util.Log
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException
import java.nio.charset.Charset
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kue.base.Base64Text
import kue.base.Charsets
import kue.base.inputStream
import kue.base.nowMillis
import kue.base.percent
import kue.base.toBytes
import kue.base.toNSData
import kue.base.unpercent
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import platform.Foundation.NSCondition
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorCannotConnectToHost
import platform.Foundation.NSURLErrorCannotFindHost
import platform.Foundation.NSURLErrorDNSLookupFailed
import platform.Foundation.NSURLErrorNotConnectedToInternet
import platform.Foundation.NSURLErrorTimedOut
import platform.Foundation.NSURLRequest
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLRequestUseProtocolCachePolicy
import platform.Foundation.NSURLResponse
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSURLSessionDataDelegateProtocol
import platform.Foundation.NSURLSessionDataTask
import platform.Foundation.NSURLSessionResponseAllow
import platform.Foundation.NSURLSessionResponseDisposition
import platform.Foundation.NSURLSessionTask
import platform.Foundation.NSUserDefaults
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.darwin.NSObject

/** A web address in its pieces. */
class HttpUrl private constructor(private val text: String) {
    private val uri = URI(text)
    val scheme: String
        get() = uri.scheme!!.lowercase()

    val isHttps: Boolean
        get() = scheme == "https"

    val host: String
        get() = uri.host ?: ""

    val port: Int
        get() = if (uri.port > 0) uri.port else if (isHttps) 443 else 80

    val encodedPath: String
        get() = uri.rawPath.ifEmpty { "/" }

    val pathSegments: List<String>
        get() = encodedPath.drop(1).split('/').map { unpercent(it, false) }

    val encodedQuery: String?
        get() = uri.rawQuery

    val query: String?
        get() = encodedQuery?.let { unpercent(it, true) }

    val fragment: String?
        get() = uri.fragment

    val username: String
        get() = uri.userInfo?.substringBefore(':') ?: ""

    val password: String
        get() = uri.userInfo?.substringAfter(':', "") ?: ""

    private fun pairs() =
        (encodedQuery ?: "")
            .split('&')
            .filter { it.isNotEmpty() }
            .map {
                unpercent(it.substringBefore('='), true) to unpercent(it.substringAfter('=', ""), true)
            }

    fun queryParameter(name: String): String? = pairs().firstOrNull { it.first == name }?.second

    val queryParameterNames: Set<String>
        get() = pairs().map { it.first }.toSet()

    fun resolve(other: String): HttpUrl? = runCatching {
        HttpUrl(uri.resolve(other.replace(" ", "%20")).toString())
    }
        .getOrNull()

    fun newBuilder(): Builder = Builder(this)

    override fun equals(other: Any?): Boolean = other is HttpUrl && other.text == text

    override fun hashCode(): Int = text.hashCode()

    override fun toString(): String = text

    class Builder() {
        private var start = "https://"
        private var where = ""
        private var port = 0
        private val path = ArrayList<String>()
        private val query = ArrayList<Pair<String, String?>>()
        private var fragment: String? = null

        internal constructor(from: HttpUrl) : this() {
            start = from.scheme + "://"
            where = from.uri.rawAuthority ?: ""
            path += from.encodedPath.drop(1).split('/')
            for (p in (from.encodedQuery ?: "").split('&')) if (p.isNotEmpty())
                query += p.substringBefore('=') to (if ('=' in p) p.substringAfter('=') else null)
        }

        fun scheme(to: String): Builder = apply { start = "$to://" }

        fun host(to: String): Builder = apply { where = to }

        fun port(to: Int): Builder = apply { port = to }

        private fun step(raw: String) {
            if (path.lastOrNull() == "") path[path.size - 1] = raw else path += raw
        }

        fun addPathSegment(more: String): Builder = apply { step(percent(more, "!$&'()*+,;=:@")) }

        fun addPathSegments(more: String): Builder = apply {
            more.split('/').forEach { step(percent(it, "!$&'()*+,;=:@")) }
        }

        fun addEncodedPathSegment(more: String): Builder = apply { step(more) }

        fun encodedPath(to: String): Builder = apply {
            path.clear()
            path += to.drop(1).split('/')
        }

        fun addQueryParameter(name: String, value: String?): Builder = apply {
            query += percent(name, "!$()*,;:@/?") to value?.let { percent(it, "!$()*,;:@/?") }
        }

        fun addEncodedQueryParameter(name: String, value: String?): Builder = apply { query += name to value }

        fun setQueryParameter(name: String, value: String?): Builder = apply {
            removeAllQueryParameters(name)
            addQueryParameter(name, value)
        }

        fun removeAllQueryParameters(name: String): Builder = apply {
            query.removeAll { unpercent(it.first, true) == name }
        }

        fun query(to: String?): Builder = apply {
            query.clear()
            to?.split('&')?.forEach {
                query += percent(it.substringBefore('='), "") to percent(it.substringAfter('=', ""), "")
            }
        }

        fun fragment(to: String?): Builder = apply { fragment = to }

        fun build(): HttpUrl {
            val q = query.joinToString("&") { it.first + (it.second?.let { v -> "=$v" } ?: "") }
            return HttpUrl(
                start +
                    where +
                    (if (port > 0) ":$port" else "") +
                    "/" +
                    path.joinToString("/") +
                    (if (q.isEmpty()) "" else "?$q") +
                    (fragment?.let { "#" + percent(it, "") } ?: "")
            )
        }

        override fun toString(): String = build().toString()
    }

    companion object {
        fun String.toHttpUrl(): HttpUrl {
            val t = trim()
            if (!t.startsWith("http://", true) && !t.startsWith("https://", true))
                throw IllegalArgumentException("Expected URL scheme 'http' or 'https' but no scheme was found for $t")
            val u = HttpUrl(clean(t))
            if (u.host.isEmpty()) throw IllegalArgumentException("Invalid URL host: \"\"")
            return u
        }

        fun String.toHttpUrlOrNull(): HttpUrl? = runCatching { toHttpUrl() }.getOrNull()

        fun defaultPort(scheme: String): Int = if (scheme == "https") 443 else if (scheme == "http") 80 else -1

        /** Spaces and letters outside plain English are written the web's way; what is already so is left. */
        private fun clean(text: String): String {
            val out = StringBuilder()
            for (c in text) {
                if (
                    c == ' ' ||
                        c == '"' ||
                        c == '<' ||
                        c == '>' ||
                        c == '`' ||
                        c == '{' ||
                        c == '}' ||
                        c == '|' ||
                        c == '\\' ||
                        c.code > 126
                )
                    out.append(if (c.isSurrogate()) c.toString() else percent(c.toString(), ""))
                else out.append(c)
            }
            return if (out.any { it.isSurrogate() }) percent(out.toString(), ":/?#[]@!$&'()*+,;=%") else out.toString()
        }
    }
}

class Headers internal constructor(internal val all: List<Pair<String, String>>) : Iterable<Pair<String, String>> {
    operator fun get(name: String): String? = all.lastOrNull { it.first.equals(name, true) }?.second

    fun values(name: String): List<String> = all.filter { it.first.equals(name, true) }.map { it.second }

    fun names(): Set<String> = all.map { it.first }.toSet()

    val size: Int
        get() = all.size

    fun toMultimap(): Map<String, List<String>> = all.groupBy({ it.first.lowercase() }, { it.second })

    override fun iterator(): Iterator<Pair<String, String>> = all.iterator()

    class Builder {
        private val all = ArrayList<Pair<String, String>>()

        fun add(name: String, value: String): Builder = apply { all += name to value }

        fun set(name: String, value: String): Builder = apply {
            all.removeAll { it.first.equals(name, true) }
            all += name to value
        }

        fun build(): Headers = Headers(all.toList())
    }

    companion object {
        fun headersOf(vararg parts: String): Headers = Headers(parts.toList().chunked(2).map { it[0] to it[1] })

        fun Map<String, String>.toHeaders(): Headers = Headers(map { it.key to it.value })
    }
}

class MediaType private constructor(private val text: String) {
    val type: String
        get() = text.substringBefore('/').lowercase()

    val subtype: String
        get() = text.substringAfter('/').substringBefore(';').trim().lowercase()

    fun charset(other: Charset? = null): Charset? =
        Regex("charset=\"?([^\";]+)", RegexOption.IGNORE_CASE).find(text)?.let { m ->
            runCatching { Charset.forName(m.groupValues[1].trim()) }.getOrNull()
        } ?: other

    override fun equals(other: Any?): Boolean = other is MediaType && other.text == text

    override fun hashCode(): Int = text.hashCode()

    override fun toString(): String = text

    companion object {
        fun String.toMediaType(): MediaType =
            if ('/' in this) MediaType(this) else throw IllegalArgumentException("No subtype found for: \"$this\"")

        fun String.toMediaTypeOrNull(): MediaType? = runCatching { toMediaType() }.getOrNull()
    }
}

abstract class RequestBody {
    abstract fun contentType(): MediaType?

    open fun contentLength(): Long = -1

    abstract fun writeTo(sink: BufferedSink)

    internal fun bytes(): ByteArray = Buffer().also { writeTo(it) }.readByteArray()

    companion object {
        fun ByteArray.toRequestBody(kind: MediaType? = null, at: Int = 0, count: Int = size - at): RequestBody {
            val b = if (at == 0 && count == size) this else copyOfRange(at, at + count)
            return object : RequestBody() {
                override fun contentType(): MediaType? = kind

                override fun contentLength(): Long = b.size.toLong()

                override fun writeTo(sink: BufferedSink) {
                    sink.write(b)
                }
            }
        }

        fun String.toRequestBody(kind: MediaType? = null): RequestBody = encodeToByteArray().toRequestBody(kind)

        fun File.asRequestBody(kind: MediaType? = null): RequestBody {
            val f = this
            return object : RequestBody() {
                override fun contentType(): MediaType? = kind

                override fun contentLength(): Long = f.length()

                override fun writeTo(sink: BufferedSink) {
                    f.inputStream().use { i ->
                        val room = ByteArray(64 * 1024)
                        while (true) {
                            val n = i.read(room, 0, room.size)
                            if (n < 0) break
                            sink.write(room, 0, n)
                        }
                    }
                }
            }
        }
    }
}

class FormBody private constructor(private val all: List<Pair<String, String>>) : RequestBody() {
    override fun contentType(): MediaType? =
        with(MediaType.Companion) { "application/x-www-form-urlencoded".toMediaType() }

    override fun writeTo(sink: BufferedSink) {
        sink.write(all.joinToString("&") { it.first + "=" + it.second }.encodeToByteArray())
    }

    class Builder {
        private val all = ArrayList<Pair<String, String>>()

        fun add(name: String, value: String): Builder = apply {
            all += percent(name, "*").replace("%20", "+") to percent(value, "*").replace("%20", "+")
        }

        fun addEncoded(name: String, value: String): Builder = apply { all += name to value }

        fun build(): FormBody = FormBody(all.toList())
    }
}

class MultipartBody
private constructor(private val edge: String, private val kind: MediaType, private val parts: List<Part>) :
    RequestBody() {
    class Part(internal val headers: List<Pair<String, String>>, internal val body: RequestBody) {
        companion object {
            fun createFormData(name: String, file: String?, body: RequestBody): Part =
                Part(
                    listOf(
                        "Content-Disposition" to
                            "form-data; name=\"$name\"" + (file?.let { "; filename=\"$it\"" } ?: "")
                    ),
                    body,
                )

            fun create(body: RequestBody): Part = Part(emptyList(), body)

            fun create(headers: Headers?, body: RequestBody): Part = Part(headers?.all.orEmpty(), body)
        }
    }

    override fun contentType(): MediaType? = with(MediaType.Companion) { "$kind; boundary=$edge".toMediaType() }

    override fun writeTo(sink: BufferedSink) {
        for (p in parts) {
            sink.writeUtf8("--$edge\r\n")
            for ((k, v) in p.headers) sink.writeUtf8("$k: $v\r\n")
            p.body.contentType()?.let { sink.writeUtf8("Content-Type: $it\r\n") }
            sink.writeUtf8("\r\n")
            p.body.writeTo(sink)
            sink.writeUtf8("\r\n")
        }
        sink.writeUtf8("--$edge--\r\n")
    }

    class Builder(private val edge: String = UUID.randomUUID().toString()) {
        private var kind = MIXED
        private val parts = ArrayList<Part>()

        fun setType(to: MediaType): Builder = apply { kind = to }

        fun addFormDataPart(name: String, value: String): Builder = apply {
            parts += Part.createFormData(name, null, with(RequestBody.Companion) { value.toRequestBody() })
        }

        fun addFormDataPart(name: String, file: String?, body: RequestBody): Builder = apply {
            parts += Part.createFormData(name, file, body)
        }

        fun addPart(part: Part): Builder = apply { parts += part }

        fun addPart(body: RequestBody): Builder = apply { parts += Part.create(body) }

        fun build(): MultipartBody = MultipartBody(edge, kind, parts.toList())
    }

    companion object {
        val MIXED = with(MediaType.Companion) { "multipart/mixed".toMediaType() }
        val FORM = with(MediaType.Companion) { "multipart/form-data".toMediaType() }
        val RELATED = with(MediaType.Companion) { "multipart/related".toMediaType() }
    }
}

object Credentials {
    fun basic(user: String, password: String, letters: Charset = Charsets.ISO_8859_1): String =
        "Basic " + Base64Text.encode(letters.encode("$user:$password"), false, true)
}

class CacheControl private constructor(internal val fresh: Boolean) {
    class Builder {
        private var fresh = false

        fun noCache(): Builder = apply { fresh = true }

        fun noStore(): Builder = apply { fresh = true }

        fun maxAge(n: Int, unit: TimeUnit): Builder = this

        fun maxStale(n: Int, unit: TimeUnit): Builder = this

        fun build(): CacheControl = CacheControl(fresh)
    }

    companion object {
        val FORCE_NETWORK = CacheControl(true)
        val FORCE_CACHE = CacheControl(false)
    }
}

class Request
internal constructor(
    val url: HttpUrl,
    val method: String,
    val headers: Headers,
    val body: RequestBody?,
    internal val fresh: Boolean,
    private val tag: Any?,
) {
    fun header(name: String): String? = headers[name]

    fun headers(name: String): List<String> = headers.values(name)

    fun tag(): Any? = tag

    val isHttps: Boolean
        get() = url.isHttps

    fun newBuilder(): Builder = Builder(this)

    class Builder() {
        private var url: HttpUrl? = null
        private var method = "GET"
        private var headers = ArrayList<Pair<String, String>>()
        private var body: RequestBody? = null
        private var fresh = false
        private var tag: Any? = null

        internal constructor(from: Request) : this() {
            url = from.url
            method = from.method
            headers.addAll(from.headers.all)
            body = from.body
            fresh = from.fresh
            tag = from.tag
        }

        fun url(to: String): Builder = apply { url = with(HttpUrl.Companion) { to.toHttpUrl() } }

        fun url(to: HttpUrl): Builder = apply { url = to }

        fun url(to: URL): Builder = url(to.toString())

        fun header(name: String, value: String): Builder = apply {
            headers.removeAll { it.first.equals(name, true) }
            headers += name to value
        }

        fun addHeader(name: String, value: String): Builder = apply { headers += name to value }

        fun removeHeader(name: String): Builder = apply { headers.removeAll { it.first.equals(name, true) } }

        fun headers(to: Headers): Builder = apply { headers = ArrayList(to.all) }

        fun cacheControl(to: CacheControl): Builder = apply { fresh = to.fresh }

        fun tag(to: Any?): Builder = apply { tag = to }

        fun get(): Builder = method("GET", null)

        fun head(): Builder = method("HEAD", null)

        fun post(body: RequestBody): Builder = method("POST", body)

        fun put(body: RequestBody): Builder = method("PUT", body)

        fun patch(body: RequestBody): Builder = method("PATCH", body)

        fun delete(body: RequestBody? = null): Builder = method("DELETE", body)

        fun method(to: String, body: RequestBody?): Builder = apply {
            method = to
            this.body = body
        }

        fun build(): Request =
            Request(
                url ?: throw IllegalStateException("url == null"),
                method,
                Headers(headers.toList()),
                body,
                fresh,
                tag,
            )
    }
}

enum class Protocol {
    HTTP_1_1,
    HTTP_2,
}

class Response
internal constructor(
    val request: Request,
    val code: Int,
    val message: String,
    val headers: Headers,
    val body: ResponseBody,
    val priorResponse: Response? = null,
) : Closeable {
    val isSuccessful: Boolean
        get() = code in 200..299

    val isRedirect: Boolean
        get() = code in setOf(300, 301, 302, 303, 307, 308)

    val protocol: Protocol
        get() = Protocol.HTTP_2

    fun header(name: String): String? = headers[name]

    fun header(name: String, other: String): String = headers[name] ?: other

    fun headers(name: String): List<String> = headers.values(name)

    fun peekBody(most: Long): ResponseBody = body

    fun newBuilder(): Builder = Builder(this)

    override fun close() = body.close()

    class Builder internal constructor(private val from: Response) {
        private var body = from.body
        private val headers = ArrayList(from.headers.all)

        fun body(to: ResponseBody): Builder = apply { body = to }

        fun header(name: String, value: String): Builder = apply {
            headers.removeAll { it.first.equals(name, true) }
            headers += name to value
        }

        fun build(): Response = Response(from.request, from.code, from.message, Headers(headers.toList()), body)
    }
}

class ResponseBody
internal constructor(private val from: InputStream, private val length: Long, private val kind: MediaType?) :
    Closeable {
    fun contentType(): MediaType? = kind

    fun contentLength(): Long = length

    fun byteStream(): InputStream = from

    fun bytes(): ByteArray = from.use { it.readAllBytes() }

    fun string(): String = (kind?.charset() ?: Charsets.UTF_8).decode(bytes()).removePrefix("\uFEFF")

    fun charStream(): Reader = InputStreamReader(from, kind?.charset() ?: Charsets.UTF_8)

    fun source(): BufferedSource = BufferedSource(from)

    override fun close() = from.close()
}

fun interface Interceptor {
    fun intercept(chain: Chain): Response

    interface Chain {
        fun request(): Request

        fun proceed(request: Request): Response
    }
}

interface Callback {
    fun onFailure(call: Call, e: IOException)

    fun onResponse(call: Call, response: Response)
}

interface Call {
    fun request(): Request

    fun execute(): Response

    fun enqueue(told: Callback)

    fun cancel()

    fun isCanceled(): Boolean

    interface Factory {
        fun newCall(request: Request): Call
    }
}

class ConnectionPool(most: Int = 5, keep: Long = 5, unit: TimeUnit = TimeUnit.MINUTES) {
    fun evictAll() {}
}

class Dispatcher {
    var maxRequests = 64
    var maxRequestsPerHost = 5

    val executorService: ExecutorService by lazy { Executors.newFixedThreadPool(8) }

    fun cancelAll() {}
}

class OkHttpClient internal constructor(private val b: Builder) : Call.Factory {
    constructor() : this(Builder())

    val dispatcher: Dispatcher
        get() = b.dispatcher

    val connectionPool: ConnectionPool = ConnectionPool()

    private val session: NSURLSession by lazy {
        val c = NSURLSessionConfiguration.defaultSessionConfiguration
        c.timeoutIntervalForRequest = maxOf(b.connect, b.read, 1000L) / 1000.0
        if (b.call > 0) c.timeoutIntervalForResource = b.call / 1000.0
        c.HTTPMaximumConnectionsPerHost = 6
        c.HTTPShouldSetCookies = false
        c.HTTPCookieStorage = null
        val line = NSOperationQueue()
        line.maxConcurrentOperationCount = 1
        NSURLSession.sessionWithConfiguration(c, ears, line)
    }

    fun newBuilder(): Builder = Builder(b)

    override fun newCall(request: Request): Call = One(request)

    private inner class One(private val request: Request) : Call {
        private var task: NSURLSessionDataTask? = null
        private var stopped = false

        override fun request(): Request = request

        override fun isCanceled(): Boolean = stopped

        override fun cancel() {
            stopped = true
            task?.cancel()
        }

        override fun enqueue(told: Callback) {
            b.dispatcher.executorService.execute {
                try {
                    told.onResponse(this, execute())
                } catch (e: IOException) {
                    told.onFailure(this, e)
                }
            }
        }

        override fun execute(): Response = through(0, request)

        private fun through(i: Int, request: Request): Response {
            val next = b.between.getOrNull(i) ?: return send(request)
            return next.intercept(
                object : Interceptor.Chain {
                    override fun request(): Request = request

                    override fun proceed(request: Request): Response = through(i + 1, request)
                }
            )
        }

        private fun send(request: Request): Response {
            if (stopped) throw IOException("Canceled")
            val url = NSURL.URLWithString(request.url.toString()) ?: throw IOException("bad address")
            val r = NSMutableURLRequest(url)
            r.setHTTPMethod(request.method)
            r.setCachePolicy(
                if (request.fresh) NSURLRequestReloadIgnoringLocalCacheData else NSURLRequestUseProtocolCachePolicy
            )
            for ((k, v) in request.headers) r.setValue(v, k)
            request.body?.let { body ->
                if (request.header("Content-Type") == null)
                    body.contentType()?.let { r.setValue(it.toString(), "Content-Type") }
                r.setHTTPBody(body.bytes().toNSData())
            }
            val t = session.dataTaskWithRequest(r)
            val flow = Flow(t, b.follow)
            ears.hear(t, flow)
            task = t
            val since = nowMillis()
            t.resume()
            val said =
                try {
                    flow.head()
                } catch (e: IOException) {
                    watched("${request.url.host}: $e after ${nowMillis() - since} ms")
                    throw e
                }
            if (nowMillis() - since > SLOW) watched("${request.url.host}: answered after ${nowMillis() - since} ms")
            val names = said.allHeaderFields.entries.map { it.key.toString() to it.value.toString() }
            val headers = Headers(names)
            val kind = headers["Content-Type"]?.let { with(MediaType.Companion) { it.toMediaTypeOrNull() } }
            val at = said.URL?.absoluteString?.let { with(HttpUrl.Companion) { it.toHttpUrlOrNull() } } ?: request.url
            val squeezed = headers["Content-Encoding"] != null
            return Response(
                if (at == request.url) request else request.newBuilder().url(at).build(),
                said.statusCode.toInt(),
                "",
                headers,
                ResponseBody(flow, if (squeezed) -1 else said.expectedContentLength, kind),
            )
        }
    }

    class Builder() {
        internal var connect = 10_000L
        internal var read = 10_000L
        internal var call = 0L
        internal var follow = true
        internal var dispatcher = Dispatcher()
        internal val between = ArrayList<Interceptor>()

        internal constructor(from: Builder) : this() {
            connect = from.connect
            read = from.read
            call = from.call
            follow = from.follow
            dispatcher = from.dispatcher
            between.addAll(from.between)
        }

        fun connectTimeout(n: Long, unit: TimeUnit): Builder = apply { connect = unit.toMillis(n) }

        fun readTimeout(n: Long, unit: TimeUnit): Builder = apply {
            read = unit.toMillis(n).let { if (it == 0L) 3_600_000 else it }
        }

        fun writeTimeout(n: Long, unit: TimeUnit): Builder = this

        fun callTimeout(n: Long, unit: TimeUnit): Builder = apply { call = unit.toMillis(n) }

        fun pingInterval(n: Long, unit: TimeUnit): Builder = this

        fun retryOnConnectionFailure(on: Boolean): Builder = this

        fun followRedirects(on: Boolean): Builder = apply { follow = on }

        fun followSslRedirects(on: Boolean): Builder = this

        fun addInterceptor(way: Interceptor): Builder = apply { between += way }

        fun addNetworkInterceptor(way: Interceptor): Builder = apply { between += way }

        fun dispatcher(to: Dispatcher): Builder = apply { dispatcher = to }

        fun connectionPool(to: ConnectionPool): Builder = this

        fun protocols(to: List<Protocol>): Builder = this

        fun cache(to: Cache?): Builder = this

        fun build(): OkHttpClient = OkHttpClient(Builder(this))
    }
}

class Cache(folder: File, most: Long)

/** An answer as it comes in, read by whoever asked while the phone goes on fetching. */
private class Flow(private val task: NSURLSessionTask, val follow: Boolean) : InputStream() {
    private val gate = NSCondition()
    private val waiting = ArrayDeque<ByteArray>()
    private var at = 0
    private var held = 0
    private var said: NSHTTPURLResponse? = null
    private var over = false
    private var wrong: NSError? = null
    private var shut = false

    fun came(response: NSURLResponse) {
        gate.lock()
        said = response as? NSHTTPURLResponse
        gate.broadcast()
        gate.unlock()
    }

    fun came(data: NSData) {
        val b = data.toBytes()
        gate.lock()
        if (!shut) {
            waiting.addLast(b)
            held += b.size
            // The phone is told to stop for a while when the reader falls far behind.
            if (held > MOST) task.suspend()
        }
        gate.broadcast()
        gate.unlock()
    }

    fun ended(error: NSError?) {
        gate.lock()
        over = true
        wrong = error
        gate.broadcast()
        gate.unlock()
    }

    private fun trouble(e: NSError): IOException =
        when (e.code) {
            NSURLErrorTimedOut -> SocketTimeoutException("timeout")
            NSURLErrorCannotFindHost,
            NSURLErrorDNSLookupFailed -> UnknownHostException("Unable to resolve host")
            NSURLErrorNotConnectedToInternet -> UnknownHostException("no internet")
            NSURLErrorCannotConnectToHost -> ConnectException("Failed to connect")
            NSURLErrorCancelled -> IOException("Canceled")
            else -> IOException(e.localizedDescription)
        }

    fun head(): NSHTTPURLResponse {
        gate.lock()
        while (said == null && !over) gate.wait()
        val got = said
        val bad = wrong
        gate.unlock()
        return got ?: throw (bad?.let { trouble(it) } ?: IOException("no answer"))
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(into: ByteArray, at: Int, count: Int): Int {
        if (count == 0) return 0
        gate.lock()
        try {
            while (waiting.isEmpty() && !over && !shut) gate.wait()
            if (shut) throw IOException("closed")
            val first = waiting.firstOrNull()
            if (first == null) {
                wrong?.let { throw trouble(it) }
                return -1
            }
            val n = minOf(count, first.size - this.at)
            first.copyInto(into, at, this.at, this.at + n)
            this.at += n
            if (this.at >= first.size) {
                waiting.removeFirst()
                this.at = 0
            }
            val was = held
            held -= n
            if (was > MOST / 2 && held <= MOST / 2) task.resume()
            return n
        } finally {
            gate.unlock()
        }
    }

    override fun available(): Int = held

    override fun close() {
        gate.lock()
        shut = true
        waiting.clear()
        val done = over
        gate.broadcast()
        gate.unlock()
        if (!done) task.cancel()
    }

    companion object {
        const val MOST = 8 * 1024 * 1024
    }
}

private const val SLOW = 5_000L

/** Said in the phone's log while the app is being checked, and at no other time. */
private fun watched(what: String) {
    if (NSUserDefaults.standardUserDefaults.boolForKey("kueChecks")) Log.i("KueNet", what)
}

private val ears = Ears()

private class Ears : NSObject(), NSURLSessionDataDelegateProtocol {
    private val flows = ConcurrentHashMap<NSURLSessionTask, Flow>()

    fun hear(task: NSURLSessionTask, flow: Flow) {
        flows[task] = flow
    }

    override fun URLSession(
        session: NSURLSession,
        dataTask: NSURLSessionDataTask,
        didReceiveResponse: NSURLResponse,
        completionHandler: (NSURLSessionResponseDisposition) -> Unit,
    ) {
        flows[dataTask]?.came(didReceiveResponse)
        completionHandler(NSURLSessionResponseAllow)
    }

    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveData: NSData) {
        flows[dataTask]?.came(didReceiveData)
    }

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
        flows.remove(task)?.ended(didCompleteWithError)
    }

    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        willPerformHTTPRedirection: NSHTTPURLResponse,
        newRequest: NSURLRequest,
        completionHandler: (NSURLRequest?) -> Unit,
    ) {
        completionHandler(if (flows[task]?.follow == false) null else newRequest)
    }
}
