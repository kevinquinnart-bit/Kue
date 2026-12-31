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

/**
 * The weather where the TV is, for the bar along the top: one of KueTV's own pictures ([sky]) and the temperature, e.g.
 * "8°". The place is the town chosen for this home ([Towns]); the weather is Norway's forecast ([Norway]). Neither needs
 * an account. Looked at again every 30 minutes while KueTV is on the screen.
 */
object Weather {
    var now by mutableStateOf<String?>(null)
        private set

    /** The picture for the weather now, drawn by KueTV (no emoji). */
    var sky by mutableStateOf(Glyph.CLOUD)
        private set

    /** The country the TV is in ([Towns.country]: "IE", "GB", …); null until known. */
    var country by mutableStateOf<String?>(null)
        private set

    private var fetchedAt = 0L
    private var town: Towns.Town? = null
    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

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
        // Asked every time: the TV moves between homes, and each has its own town.
        val (at, land) = withContext(Dispatchers.IO) { Towns.now(context) to Towns.country(context) }
        country = land.ifBlank { null }
        if (at != town) {
            town = at
            now = null
        }
        if (at == null || System.currentTimeMillis() - fetchedAt < 30 * 60_000L && now != null) return
        val line =
            withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(context.noBackupFilesDir, "norway")
                    Norway.get(http, dir, at.lat, at.lon) { Report.note("Weather", it.removePrefix("weather: ")) }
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
