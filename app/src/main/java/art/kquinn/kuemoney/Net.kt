package art.kquinn.kuemoney

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** The one web connection KueMoney uses: only to check for and fetch a newer KueMoney. */
object Net {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
}
