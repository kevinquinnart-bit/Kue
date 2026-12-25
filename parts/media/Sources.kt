// v2026.12.25
package androidx.media3.datasource

import android.content.Context
import android.net.Uri
import androidx.media3.common.PlaybackException
import java.io.File
import java.io.IOException

/** What is asked for: where, and the lines sent with the asking. */
class DataSpec(val uri: Uri, val httpRequestHeaders: Map<String, String> = emptyMap(), val position: Long = 0) {
    fun withUri(to: Uri): DataSpec = DataSpec(to, httpRequestHeaders, position)

    fun withAdditionalHeaders(more: Map<String, String>): DataSpec = DataSpec(uri, httpRequestHeaders + more, position)

    fun withRequestHeaders(to: Map<String, String>): DataSpec = DataSpec(uri, to, position)
}

interface DataSource {
    /** How things to play are fetched. On an iPhone it is only the settings of it, taken up by what plays. */
    interface Factory {
        val way: Way
    }

    /** All the settings together: what is done to each asking, the browser name, and what is kept where. */
    class Way(
        val turn: (DataSpec) -> DataSpec = { it },
        val headers: Map<String, String> = emptyMap(),
        val http: Any? = null,
        val keep: Kept? = null,
    )

    class Kept(val folder: File, val most: Long)
}

interface HttpDataSource : DataSource {
    interface Factory : DataSource.Factory

    open class HttpDataSourceException(message: String?, cause: Throwable?, val reason: Int = 0) :
        IOException(message, cause)

    class InvalidResponseCodeException(val responseCode: Int, val responseMessage: String?) :
        HttpDataSourceException("Response code: $responseCode", null, PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
}

class DefaultHttpDataSource private constructor() {
    class Factory : HttpDataSource.Factory {
        private var headers: Map<String, String> = emptyMap()

        fun setUserAgent(to: String?): Factory = apply { to?.let { headers = headers + ("User-Agent" to it) } }

        fun setDefaultRequestProperties(to: Map<String, String>): Factory = apply { headers = headers + to }

        fun setAllowCrossProtocolRedirects(to: Boolean): Factory = this

        fun setConnectTimeoutMs(to: Int): Factory = this

        fun setReadTimeoutMs(to: Int): Factory = this

        override val way: DataSource.Way
            get() = DataSource.Way(headers = headers)
    }
}

class DefaultDataSource private constructor() {
    class Factory(context: Context, private val base: DataSource.Factory = DefaultHttpDataSource.Factory()) :
        DataSource.Factory {
        override val way: DataSource.Way
            get() = base.way
    }
}

class ResolvingDataSource private constructor() {
    fun interface Resolver {
        fun resolveDataSpec(spec: DataSpec): DataSpec
    }

    class Factory(private val base: DataSource.Factory, private val by: Resolver) : DataSource.Factory {
        override val way: DataSource.Way
            get() {
                val w = base.way
                return DataSource.Way({ w.turn(by.resolveDataSpec(it)) }, w.headers, w.http, w.keep)
            }
    }
}
