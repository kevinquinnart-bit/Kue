// v2026.12.24
package art.kquinn.kuetv

import kotlin.math.abs

/** Which episode a showing is, from the guide's words, so a repeat or the same one on another channel is known. */
object Episodes {
    private val numbered =
        listOf(
            Regex(
                "\\bS(?:eries)?\\s*(\\d{1,3})\\s*[,.:/-]?\\s*E(?:p(?:isode)?)?\\.?\\s*(\\d{1,4})\\b",
                RegexOption.IGNORE_CASE,
            ),
            Regex("\\bSeries\\s+(\\d{1,3})\\D{1,12}Episode\\s+(\\d{1,4})\\b", RegexOption.IGNORE_CASE),
        )
    private val notWords = Regex("[^\\p{L}\\p{N}]+")
    /** What guides add around the same words: subtitles, signing, repeats and HD marks. */
    private val marks = Regex("\\[[^\\]]*\\]|\\((?:R|S|AD|SL|HD|Repeat)\\)", RegexOption.IGNORE_CASE)

    private fun plain(text: String) = marks.replace(text, " ").lowercase().replace(notWords, " ").trim()

    /**
     * "a place in the sun|s22e14", or the title with the guide's own words about the episode; empty when the guide
     * doesn't say enough to tell. [listing] is the channel's guide: the same words on two showings in one day are about
     * the series, not the episode, so they tell nothing. When unsure it is empty, and the showing is recorded.
     */
    fun key(p: Programme, listing: List<Programme>): String {
        val title = plain(p.title)
        for (r in numbered) r.find(p.title + " " + p.description)?.let { m ->
            return title + "|s" + m.groupValues[1].toInt() + "e" + m.groupValues[2].toInt()
        }
        val words = plain(p.description)
        if (words.length < 40) return ""
        val day = 24 * 60 * 60_000L
        val same = listing.count {
            it.startMs != p.startMs &&
                abs(it.startMs - p.startMs) < day / 2 &&
                plain(it.title) == title &&
                plain(it.description) == words
        }
        return if (same > 0) "" else title + "|" + words.take(160)
    }
}
