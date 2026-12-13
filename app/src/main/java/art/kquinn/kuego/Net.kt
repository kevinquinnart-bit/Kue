package art.kquinn.kuego

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** The one web connection KueGo uses: only to check for and fetch a newer KueGo. */
object Net {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
}
