// v2026.12.31
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * The weather where the TV is, for the bar along the top: one of KueTV's own pictures ([sky]) and the temperature, e.g.
 * "8°". The place comes from the internet connection's rough location (town level); the weather is Norway's forecast
 * ([Norway]). Neither needs an account. Looked at again every 30 minutes while KueTV is on the screen.
 */
object Weather {
    var now by mutableStateOf<String?>(null)
        private set

    /** The picture for the weather now, drawn by KueTV (no emoji). */
    var sky by mutableStateOf(Glyph.CLOUD)
        private set

    /** The country the TV is in, from the same rough location ("IE", "GB", …); null until known. */
    var country by mutableStateOf<String?>(null)
        private set

    private var fetchedAt = 0L
    private var place: Pair<Double, Double>? = null
    private var placedAt = System.currentTimeMillis()
    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    private fun get(url: String): JSONObject =
        http.newCall(Request.Builder().url(url).header("User-Agent", Provider.USER_AGENT).build()).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("answered " + r.code)
            JSONObject(r.body.string())
        }

    /** For the automatic checks only: [words] in the bar, and none fetched. */
    internal fun showForChecks(words: String?) {
        now = words
        fetchedAt = if (words == null) 0L else System.currentTimeMillis()
    }

    /** The picture and the temperature [at] a moment, from Norway's answer; null when it doesn't reach it. */
    internal fun words(text: String, at: Long): Pair<Glyph, String>? {
        val steps = Norway.read(text)
        val on = steps.firstOrNull { at >= it.at && at < it.end } ?: return null
        val warm = Math.round(Norway.between(steps, at) { it.temp })
        return weatherGlyph(Norway.code(on.symbol)) to "$warm°"
    }

    suspend fun refresh(context: Context) {
        if (System.currentTimeMillis() - fetchedAt < 30 * 60_000L && now != null) return
        // The TV moves between houses: where it is gets checked again every 6 hours.
        if (System.currentTimeMillis() - placedAt > 6 * 60 * 60_000L) {
            place = null
            placedAt = System.currentTimeMillis()
        }
        val line =
            withContext(Dispatchers.IO) {
                runCatching {
                    val (lat, lon) =
                        place
                            ?: get("https://ipapi.co/json/")
                                .let { j ->
                                    country = j.optString("country_code").ifBlank { null }
                                    j.getDouble("latitude") to j.getDouble("longitude")
                                }
                                .also { place = it }
                    val dir = File(context.noBackupFilesDir, "norway")
                    Norway.get(http, dir, lat, lon) { Report.note("Weather", it.removePrefix("weather: ")) }
                        ?.let { words(it, System.currentTimeMillis()) }
                }
                    .onFailure { Report.note("Weather", it.message.orEmpty()) }
                    .getOrNull()
            }
        if (line != null) {
            sky = line.first
            now = line.second
            fetchedAt = System.currentTimeMillis()
        }
    }
}
