// v2026.12.25
package art.kquinn.kuemoney

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/** The one web connection KueMoney uses: a newer KueMoney, watched prices and the joint budget. */
object Net {
    val http: OkHttpClient =
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
}
