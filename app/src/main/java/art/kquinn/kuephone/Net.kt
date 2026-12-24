// v2026.12.24
package art.kquinn.kuephone

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/**
 * The one web connection KuePhone uses: checking for a newer KuePhone, search suggestions, and the daily Bing wallpaper
 * when chosen.
 */
object Net {
    val http: OkHttpClient =
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
}
