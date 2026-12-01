package art.kquinn.kuephotos

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** The one web connection KuePhotos uses: only to check for and fetch a newer KuePhotos. */
object Net {
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
}
