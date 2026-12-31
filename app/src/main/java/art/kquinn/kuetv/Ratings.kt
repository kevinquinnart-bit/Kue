// v2026.12.31
package art.kquinn.kuetv

import java.util.concurrent.ConcurrentHashMap

/**
 * A series' score from TVmaze. Films, and the review sites that Wikidata lists (Rotten Tomatoes, Metacritic and
 * others), come with the title's facts ([FilmFacts]). IMDb's and TMDB's own scores may not be used in an app that is
 * sold, and the streaming services publish none.
 */
object Ratings {
    /** One site's score, as shown: "Rotten Tomatoes" to "85%". */
    class Score(val site: String, val score: String)

    private val kept = ConcurrentHashMap<String, List<Score>>()

    /**
     * The score of the series called [title] from [year] (0 when not known), with IMDb number [imdb] when known, which
     * picks the right one of several of that name. Empty for a film, or when TVmaze has none. Blocks.
     */
    fun of(title: String, year: Int, series: Boolean, imdb: String?): List<Score> {
        val name = FilmFacts.cleanTitle(title)
        if (!series || name.length < 2) return emptyList()
        val keep = name.lowercase() + "|" + year + "|" + imdb.orEmpty()
        kept[keep]?.let {
            return it
        }
        return listOfNotNull(line(Maze.score(name, year, imdb))).also { kept[keep] = it }
    }

    /** "8.4" as it is shown; nothing for no score. */
    internal fun line(average: String): Score? =
        average.toDoubleOrNull()?.takeIf { it > 0 }?.let { Score("TVmaze", average.removeSuffix(".0") + "/10") }
}
