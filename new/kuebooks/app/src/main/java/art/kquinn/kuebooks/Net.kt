// v2026.12.30
package art.kquinn.kuebooks

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/** The web connection for a newer KueBooks, for covers from Open Library and for free books. */
object Net {
    val http: OkHttpClient =
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
}
