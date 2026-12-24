// v2026.12.24
package art.kquinn.kuebooks

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/** The one web connection KueBooks uses: only to check for and fetch a newer KueBooks. */
object Net {
    val http: OkHttpClient =
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
}
