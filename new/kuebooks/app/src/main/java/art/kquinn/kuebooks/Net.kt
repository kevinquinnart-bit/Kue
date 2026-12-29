// v2026.12.29
package art.kquinn.kuebooks

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/** The web connection for a newer KueBooks and for covers from Open Library. */
object Net {
    val http: OkHttpClient =
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
}
