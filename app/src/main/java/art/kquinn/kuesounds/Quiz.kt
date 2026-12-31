// v2026.12.31
package art.kquinn.kuesounds

import kotlin.random.Random

/** Name that tune, from the player's own music: questions, wrong answers that might be right, and the points. Plain Kotlin. */
object Quiz {
    enum class Ask(val title: String, val words: String) {
        SONG("The song", "What is it called?"),
        ARTIST("Who it's by", "Who is it by?"),
        YEAR("The year", "What year is it from?"),
    }

    data class Round(val song: Track, val ask: Ask, val answers: List<String>, val right: Int, val fromMs: Long)

    const val SECONDS = 20
    private const val MOST = 100
    private const val LEAST = 30

    /** Points for a right answer after [seconds]: the most straight away, fewer the longer it took. */
    fun points(seconds: Float): Int = (MOST - (MOST - LEAST) * (seconds / SECONDS).coerceIn(0f, 1f)).toInt()

    private fun plain(s: String) = s.lowercase().replace(Regex("\\s*[(\\[].*?[)\\]]"), "").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /** What can be asked about [t] at all. */
    private fun can(t: Track, a: Ask) =
        t.durationMs > 60_000 && t.title.isNotBlank() && when (a) { Ask.SONG -> true; Ask.ARTIST -> t.artist.isNotBlank() && !t.artist.startsWith("Various", true) && !t.artist.startsWith("Unknown", true); Ask.YEAR -> t.year in 1900..2100 }

    /**
     * [count] rounds of [asks] from [songs]. Songs played most are asked about more ([known] gives how often), but not
     * only those. The wrong answers come from the same artist, kind or years, so they are never given away.
     */
    fun make(songs: List<Track>, asks: List<Ask>, count: Int, random: Random, known: (Track) -> Int = { 0 }): List<Round> {
        val out = ArrayList<Round>()
        val used = HashSet<String>()
        val pool = songs.distinctBy { plain(it.title) + "|" + plain(it.artist) }
        if (pool.isEmpty() || asks.isEmpty()) return out
        val order = pool.map { it to random.nextDouble() * (1 + minOf(known(it), 5)) }.sortedByDescending { it.second }.map { it.first }
        var i = 0
        while (out.size < count && i < order.size) {
            val t = order[i++]
            val ask = asks[out.size % asks.size]
            // Its artist only once, while there are others.
            if (!can(t, ask) || !used.add(plain(t.artist)) && order.size - i > (count - out.size) * 3) continue
            val wrong = wrong(t, ask, pool, random)
            if (wrong.size < 3) continue
            val answers = (wrong + right(t, ask)).shuffled(random)
            out += Round(t, ask, answers, answers.indexOf(right(t, ask)), (t.durationMs * (0.2 + random.nextDouble() * 0.35)).toLong())
        }
        return out
    }

    fun right(t: Track, a: Ask): String = when (a) { Ask.SONG -> t.title; Ask.ARTIST -> t.artist; Ask.YEAR -> t.year.toString() }

    private fun wrong(t: Track, a: Ask, pool: List<Track>, random: Random): List<String> {
        if (a == Ask.YEAR) {
            val gaps = listOf(-9, -7, -5, -4, -3, -2, 2, 3, 4, 5, 7, 9).shuffled(random)
            return gaps.map { t.year + it }.filter { it <= maxOf(t.year, java.time.LocalDate.now().year) }.take(3).map { it.toString() }
        }
        val near = pool.filter { it.id != t.id }.shuffled(random).sortedBy { o -> (if (a == Ask.SONG && plain(o.artist) == plain(t.artist)) 0 else 2) + (if (o.genre.isNotBlank() && o.genre == t.genre) 0 else 2) + (if (t.year > 0 && kotlin.math.abs(o.year - t.year) < 8) 0 else 1) }
        val mine = plain(right(t, a))
        return near.filter { can(it, a) }.map { right(it, a) }.distinctBy { plain(it) }.filter { plain(it) != mine }.take(3)
    }

    /** Songs from when someone born in [born] was between two ages. */
    fun when_(songs: List<Track>, born: Int, from: Int, to: Int): List<Track> = songs.filter { it.year in born + from..born + to }
}
