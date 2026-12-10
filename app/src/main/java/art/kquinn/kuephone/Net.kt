package art.kquinn.kuephone

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** The one web connection KuePhone uses (v2): checking for a newer KuePhone, search suggestions, and the daily Bing wallpaper when chosen. */
object Net {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
}
