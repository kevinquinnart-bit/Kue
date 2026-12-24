// v2026.12.24
package art.kquinn.kuediary

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/**
 * The one web connection KueDiary uses: to check for and fetch a newer KueDiary, and Wikipedia's on this day
 * ([History]).
 */
object Net {
    val http: OkHttpClient =
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
}
