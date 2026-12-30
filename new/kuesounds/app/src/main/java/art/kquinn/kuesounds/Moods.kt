// v2026.12.24
package art.kquinn.kuesounds

import kotlin.math.abs
import kotlin.random.Random

/**
 * Mood mixes. Three questions: how you feel, what you're doing, and what kind of music (or any). Each song gets a guess
 * at how lively and how bright it is, from its genre and, once it has been heard, from how it sounded (Hearing's
 * profile). The songs nearest what was asked are picked, favourites and well-played ones a little first, a little
 * chance mixed in so no two mixes are the same, and the same artist never twice running.
 */
object Moods {
    /** An answer: its name, and how lively and how bright (0 to 1) it wants the music. */
    data class Choice(val name: String, val lively: Float, val bright: Float, val quiet: Boolean = false)

    /** Question 1: how do you feel? */
    val feelings =
        listOf(
            Choice("Happy", .7f, .9f),
            Choice("Chilled", .3f, .65f),
            Choice("Full of energy", .95f, .75f),
            Choice("Low", .25f, .2f),
            Choice("Focused", .4f, .5f, quiet = true),
            Choice("Romantic", .35f, .7f),
        )

    /** Question 2: what are you doing? "Nothing special" leaves it to how you feel. */
    val doings =
        listOf(
            Choice("Nothing special", -1f, -1f),
            Choice("Relaxing", .2f, .6f),
            Choice("Working", .4f, .55f, quiet = true),
            Choice("Working out", 1f, .75f),
            Choice("Driving", .7f, .7f),
            Choice("Party", .95f, .9f),
            Choice("Cooking", .55f, .8f),
            Choice("Going to sleep", .05f, .5f, quiet = true),
        )

    /** How lively and bright a genre is, by words in its name; the first that fits counts. */
    private val genres =
        listOf(
                "drum and bass|dnb|jungle|hardstyle|hardcore" to (1f to .6f),
                "metal|punk|hard rock|grunge" to (.95f to .4f),
                "emo|goth" to (.7f to .3f),
                "disco|eurodance" to (.9f to .92f),
                "dance|edm|house|techno|trance|club|electro" to (.9f to .8f),
                "latin|salsa|samba|reggaeton" to (.8f to .88f),
                "hip hop|hip-hop|rap|grime|trap" to (.75f to .6f),
                "funk" to (.75f to .8f),
                "swing|big band|rock and roll|rock & roll|rockabilly" to (.75f to .88f),
                "christmas|xmas|holiday" to (.55f to .9f),
                "reggae|ska|calypso" to (.55f to .85f),
                "irish|celtic|traditional|trad|ceili" to (.6f to .72f),
                "gospel|christian|worship" to (.5f to .75f),
                "ballad" to (.3f to .4f),
                "blues" to (.4f to .35f),
                "soul|r&b|rnb|motown" to (.55f to .7f),
                "country|americana|bluegrass" to (.5f to .7f),
                "indie|alternative|alt" to (.6f to .55f),
                "rock" to (.8f to .55f),
                "pop|chart|eurovision|boy band|girl group" to (.65f to .8f),
                "easy listening|crooner|lounge|standards" to (.3f to .7f),
                "jazz" to (.4f to .6f),
                "folk|singer-songwriter|singer/songwriter|acoustic" to (.3f to .5f),
                "soundtrack|score|film|musical|show tunes|stage" to (.4f to .55f),
                "opera|choral|classical|orchestral|baroque|symphon|piano|chamber" to (.25f to .55f),
                "ambient|new age|chill|downtempo|meditation|relax|sleep|nature" to (.12f to .55f),
            )
            .map { (words, feel) -> Regex("\\b(" + words + ")", RegexOption.IGNORE_CASE) to feel }

    /** Kinds that are mostly without singing, for working and going to sleep. */
    private val quietKinds =
        Regex(
            "classical|orchestral|baroque|piano|ambient|new age|chill|downtempo|meditation|soundtrack|score|jazz|lounge|instrumental|lo-?fi",
            RegexOption.IGNORE_CASE,
        )

    /** How each of Hearing's profiles sounds, for songs heard already. */
    private val heardFeel =
        mapOf(
            "Dance" to (.9f to .8f),
            "Rock" to (.8f to .55f),
            "Classical" to (.25f to .55f),
            "Acoustic" to (.3f to .5f),
            "Vocal" to (.45f to .6f),
            "Pop" to (.65f to .8f),
        )

    private val notASong =
        Regex(
            "medley|megamix|mega mix|mash-? ?up|non-? ?stop|mixtape|dj mix|continuous mix|interlude|skit|intro\\b",
            RegexOption.IGNORE_CASE,
        )

    /** How lively and bright a song seems (null when nothing is known), from its genre and how it was heard. */
    fun feelOf(genre: String, heard: String?): Pair<Float, Float>? {
        val byGenre = genres.firstOrNull { it.first.containsMatchIn(genre) }?.second
        val byEar = heard?.let { heardFeel[it] }
        return when {
            byGenre != null && byEar != null ->
                (byGenre.first * .4f + byEar.first * .6f) to (byGenre.second * .4f + byEar.second * .6f)
            else -> byGenre ?: byEar
        }
    }

    /** The mix's name: "Happy · Driving · Rock". */
    fun nameOf(feel: Choice, doing: Choice, kind: String?): String =
        listOfNotNull(feel.name, doing.name.takeIf { doing.lively >= 0 }, kind).joinToString(" · ")

    /**
     * Makes the mix: up to [count] songs from [tracks] nearest the answers, of [kind] when one is chosen (matched to
     * [genreOf]). [heard] gives a song's heard profile, [plays] how often it has been played.
     */
    fun make(
        tracks: List<Track>,
        feel: Choice,
        doing: Choice,
        kind: String?,
        genreOf: (Track) -> String,
        heard: (String) -> String?,
        favourites: Set<String>,
        plays: (String) -> Int,
        random: Random = Random.Default,
        count: Int = 30,
    ): List<Track> {
        val both = doing.lively >= 0
        val lively = if (both) (feel.lively + doing.lively) / 2 else feel.lively
        val bright = if (both) (feel.bright + doing.bright) / 2 else feel.bright
        val quiet = feel.quiet || doing.quiet
        val pool = tracks.filter { t ->
            t.durationMs !in 1L until 60_000L &&
                t.durationMs <= 12 * 60_000L &&
                !notASong.containsMatchIn(t.title) &&
                (kind == null || genreOf(t).equals(kind, ignoreCase = true))
        }
        val ranked =
            pool
                .map { t ->
                    val g = genreOf(t)
                    val f = feelOf(g, heard(t.id))
                    val (e, b) = f ?: (.5f to .55f)
                    var score = -(abs(e - lively) * 1.3f + abs(b - bright))
                    if (f == null) score -= .3f
                    if (quiet && quietKinds.containsMatchIn(g)) score += .2f
                    if (t.id in favourites) score += .15f
                    score += minOf(plays(t.id), 20) / 20f * .1f
                    score += random.nextFloat() * .3f
                    Triple(t, score, e)
                }
                .sortedByDescending { it.second }
        // The best, at most three by one artist.
        val perArtist = HashMap<String, Int>()
        val chosen = ArrayList<Triple<Track, Float, Float>>()
        for (r in ranked) {
            if (chosen.size >= count) break
            val who = r.first.artist.trim().lowercase()
            val had = perArtist[who] ?: 0
            if (who.isNotEmpty() && had >= 3) continue
            perArtist[who] = had + 1
            chosen += r
        }
        // Going to sleep winds down, liveliest first; else best first.
        val ordered = if (doing.name == "Going to sleep") chosen.sortedByDescending { it.third } else chosen
        return spread(ordered.map { it.first })
    }

    /** The same order, moved just enough that one artist never comes twice running. */
    fun spread(songs: List<Track>): List<Track> {
        val left = songs.toMutableList()
        val out = ArrayList<Track>(songs.size)
        while (left.isNotEmpty()) {
            val last = out.lastOrNull()?.artist?.trim()?.lowercase()
            val i = left.indexOfFirst { last == null || it.artist.trim().lowercase() != last }.takeIf { it >= 0 } ?: 0
            out += left.removeAt(i)
        }
        return out
    }
}
