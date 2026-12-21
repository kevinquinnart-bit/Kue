package art.kquinn.kuediary

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** The one web connection KueDiary uses: only to check for and fetch a newer KueDiary. */
object Net {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
}
