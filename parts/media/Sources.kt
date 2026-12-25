// v2026.12.25
package androidx.media3.datasource

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

/** What is asked for: where, and the lines sent with the asking. */
class DataSpec(val uri: Uri, val httpRequestHeaders: Map<String, String> = emptyMap(), val position: Long = 0) {
    fun withUri(to: Uri): DataSpec = DataSpec(to, httpRequestHeaders, position)

    fun withAdditionalHeaders(more: Map<String, String>): DataSpec = DataSpec(uri, httpRequestHeaders + more, position)

    fun withRequestHeaders(to: Map<String, String>): DataSpec = DataSpec(uri, to, position)
}

interface TransferListener

/** Something read a piece at a time. */
interface DataSource {
    fun addTransferListener(transferListener: TransferListener) {}

    /** Opens it at the place asked for: how much there is from there, or [C.LENGTH_UNSET] when nobody knows. */
    fun open(dataSpec: DataSpec): Long

    /** How much came, or [C.RESULT_END_OF_INPUT] at its end. */
    fun read(buffer: ByteArray, offset: Int, length: Int): Int

    fun getUri(): Uri?

    fun getResponseHeaders(): Map<String, List<String>> = emptyMap()

    fun close()

    /** How things to play are fetched: the settings of it, taken up by what plays, or a source of the app's own. */
    fun interface Factory {
        fun createDataSource(): DataSource

        val way: Way
            get() = Way(made = { createDataSource() })
    }

    /** All the settings together: what is done to each asking, the browser name, and what is kept where. */
    class Way(
        val turn: (DataSpec) -> DataSpec = { it },
        val headers: Map<String, String> = emptyMap(),
        val http: Any? = null,
        val keep: Kept? = null,
        val made: (() -> DataSource)? = null,
    )

    class Kept(val folder: File, val most: Long)
}

interface HttpDataSource : DataSource {
    interface Factory : DataSource.Factory {
        fun setDefaultRequestProperties(to: Map<String, String>): Factory
    }

    open class HttpDataSourceException(message: String?, cause: Throwable?, val reason: Int = 0) :
        IOException(message, cause)

    class InvalidResponseCodeException(val responseCode: Int, val responseMessage: String?) :
        HttpDataSourceException("Response code: $responseCode", null, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
}

/** Reads from the internet, or a file, by the settings of [way]. */
internal class WebSource(private val way: DataSource.Way) : HttpDataSource {
    private var from: InputStream? = null
    private var at: Uri? = null

    override fun open(dataSpec: DataSpec): Long {
        val spec = way.turn(dataSpec.withRequestHeaders(way.headers + dataSpec.httpRequestHeaders))
        at = spec.uri
        if (spec.uri.scheme == "file" || spec.uri.scheme == null) {
            val file = File(spec.uri.path.orEmpty())
            from = FileInputStream(file).also { past(it, spec.position) }
            return file.length() - spec.position
        }
        val ask = Request.Builder().url(spec.uri.toString())
        for ((k, v) in spec.httpRequestHeaders) ask.header(k, v)
        if (spec.position > 0) ask.header("Range", "bytes=" + spec.position + "-")
        val got = ((way.http as? Call.Factory) ?: http).newCall(ask.build()).execute()
        if (!got.isSuccessful) {
            got.close()
            throw HttpDataSource.InvalidResponseCodeException(got.code, got.message)
        }
        val stream = got.body.byteStream()
        from = stream
        val all = got.body.contentLength()
        // A server that sends it from the start whatever it is asked: what comes before the place is passed over.
        if (spec.position > 0 && got.code == 200) {
            past(stream, spec.position)
            return if (all < 0) C.LENGTH_UNSET.toLong() else all - spec.position
        }
        return if (all < 0) C.LENGTH_UNSET.toLong() else all
    }

    private fun past(stream: InputStream, count: Long) {
        var left = count
        val room = ByteArray(64 * 1024)
        while (left > 0) {
            val n = stream.read(room, 0, minOf(left, room.size.toLong()).toInt())
            if (n < 0) throw IOException("it ended before the place asked for")
            left -= n
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        from?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = at

    override fun close() {
        from?.close()
        from = null
    }

    private companion object {
        val http by lazy { OkHttpClient() }
    }
}

class DefaultHttpDataSource private constructor() {
    class Factory : HttpDataSource.Factory {
        private var headers: Map<String, String> = emptyMap()

        fun setUserAgent(to: String?): Factory = apply { to?.let { headers = headers + ("User-Agent" to it) } }

        override fun setDefaultRequestProperties(to: Map<String, String>): Factory = apply { headers = headers + to }

        fun setAllowCrossProtocolRedirects(to: Boolean): Factory = this

        fun setConnectTimeoutMs(to: Int): Factory = this

        fun setReadTimeoutMs(to: Int): Factory = this

        override fun createDataSource(): DataSource = WebSource(way)

        override val way: DataSource.Way
            get() = DataSource.Way(headers = headers)
    }
}

class DefaultDataSource private constructor() {
    class Factory(context: Context, private val base: DataSource.Factory = DefaultHttpDataSource.Factory()) :
        DataSource.Factory {
        override fun createDataSource(): DataSource = base.createDataSource()

        override val way: DataSource.Way
            get() = base.way
    }
}

class ResolvingDataSource private constructor() {
    fun interface Resolver {
        fun resolveDataSpec(spec: DataSpec): DataSpec
    }

    class Factory(private val base: DataSource.Factory, private val by: Resolver) : DataSource.Factory {
        override fun createDataSource(): DataSource = WebSource(way)

        override val way: DataSource.Way
            get() {
                val w = base.way
                return DataSource.Way({ w.turn(by.resolveDataSpec(it)) }, w.headers, w.http, w.keep, w.made)
            }
    }
}
