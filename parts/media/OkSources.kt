// v2026.12.25
package androidx.media3.datasource.okhttp

import androidx.media3.datasource.DataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.WebSource
import okhttp3.Call

class OkHttpDataSource private constructor() {
    class Factory(private val by: Call.Factory) : HttpDataSource.Factory {
        private var headers: Map<String, String> = emptyMap()

        fun setUserAgent(to: String?): Factory = apply { to?.let { headers = headers + ("User-Agent" to it) } }

        override fun setDefaultRequestProperties(to: Map<String, String>): Factory = apply { headers = headers + to }

        override fun createDataSource(): DataSource = WebSource(way)

        override val way: DataSource.Way
            get() = DataSource.Way(headers = headers, http = by)
    }
}
