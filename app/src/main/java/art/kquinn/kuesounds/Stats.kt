// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import java.io.File

/**
 * What you play most. Every song started is counted (Smart's counts) and, from now on, also written with its date, so
 * the last week and the last month can be shown as well as all time.
 */
object Stats {
    private lateinit var app: Context

    private fun log() = File(app.filesDir, "plays-log.txt")

    fun init(context: Context) {
        if (!::app.isInitialized) app = context.applicationContext
    }

    /** A song started: written down with when. Called by Smart.played. */
    fun note(id: String) {
        if (!::app.isInitialized) return
        runCatching {
            val f = log()
            f.appendText(System.currentTimeMillis().toString() + "\t" + id + "\n")
            // Kept to the last 50,000 plays.
            if (f.length() > 3_000_000) f.writeText(f.readLines().takeLast(50_000).joinToString("\n", postfix = "\n"))
        }
    }

    /** How many times each song was played since [since] (0: all time, from Smart's counts). */
    fun counts(since: Long, tracks: List<Track>): Map<String, Int> {
        if (!::app.isInitialized) return emptyMap()
        if (since <= 0L) return tracks.associate { it.id to Smart.playsOf(it.id).first }.filterValues { it > 0 }
        val out = HashMap<String, Int>()
        runCatching {
            log().forEachLine { line ->
                val at = line.substringBefore('\t').toLongOrNull() ?: return@forEachLine
                if (at >= since) out.merge(line.substringAfter('\t'), 1, Int::plus)
            }
        }
        return out
    }

    class Line(val name: String, val plays: Int, val minutes: Long, val track: Track? = null)

    class Summary(
        val songs: List<Line>,
        val artists: List<Line>,
        val genres: List<Line>,
        val plays: Int,
        val minutes: Long,
    )

    fun summary(since: Long, tracks: List<Track>): Summary {
        val n = counts(since, tracks)
        val byId = tracks.associateBy { it.id }
        val played = n.mapNotNull { (id, c) -> byId[id]?.let { it to c } }
        val songs =
            played
                .sortedByDescending { it.second }
                .take(25)
                .map { (t, c) -> Line(t.title, c, t.durationMs * c / 60_000, t) }
        fun group(key: (Track) -> String) =
            played
                .groupBy { key(it.first) }
                .filterKeys { it.isNotBlank() }
                .map { (k, v) -> Line(k, v.sumOf { it.second }, v.sumOf { it.first.durationMs * it.second } / 60_000) }
                .sortedByDescending { it.plays }
                .take(25)
        return Summary(
            songs,
            group { Library.albumArtistOf(it).ifBlank { it.artist } },
            group { Library.shownGenre(it, Scanner.data) },
            played.sumOf { it.second },
            played.sumOf { it.first.durationMs * it.second } / 60_000,
        )
    }

    /** The song played last, for the front page's carry-on card. */
    fun lastPlayed(): Track? {
        val tracks = Scanner.data.tracks
        if (tracks.isEmpty()) return null
        return tracks.maxByOrNull { Smart.playsOf(it.id).second }?.takeIf { Smart.playsOf(it.id).second > 0 }
    }
}
