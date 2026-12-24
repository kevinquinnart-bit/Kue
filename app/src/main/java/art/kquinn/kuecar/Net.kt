// v2026.12.24
package art.kquinn.kuecar

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/** The one web connection KueCar uses: only to check for and fetch a newer KueCar. */
object Net {
    val http: OkHttpClient =
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
}
