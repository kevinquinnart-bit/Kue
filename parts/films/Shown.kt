// v2026.12.25
package kue.parts.films

import androidx.media3.common.Format
import androidx.media3.common.TrackSelectionParameters
import platform.UIKit.UIView

/** One film or channel being shown, by the iPhone's own player or by VLC. */
internal interface Shown {
    val view: UIView?
    val position: Long
    val duration: Long
    val buffered: Long
    var volume: Float
    var speed: Float
    /** How many pictures have been shown so far; 0 when it can't be known. */
    val pictures: Int

    fun play()

    fun pause()

    fun seek(at: Long)

    fun choose(what: TrackSelectionParameters)

    /** 0 whole, 1 stretched to the space, 2 filling it with the edges cut off. */
    fun shape(to: Int)

    /** Sound or words later than the picture by so many millionths of a second. */
    fun later(sound: Long, words: Long)

    /** A file of subtitles from elsewhere. */
    fun words(address: String)

    fun close()

    interface Says {
        fun ready()

        fun waiting()

        fun ended()

        fun failed(why: String)

        fun known()

        fun size(width: Int, height: Int)

        fun firstPicture()

        /** Each way of picture, sound and words, and whether it is on. */
        fun ways(all: List<Pair<Format, Boolean>>)
    }
}

/** Two letters for a language however it was written: "eng", "en-GB", "English". */
internal fun tongue(said: String?): String? {
    val w = said?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_').orEmpty()
    if (w.isEmpty() || w == "und") return null
    return if (w.length == 2) w else three[w] ?: named[w] ?: w
}

private val three =
    mapOf(
        "eng" to "en",
        "fre" to "fr",
        "fra" to "fr",
        "ger" to "de",
        "deu" to "de",
        "spa" to "es",
        "ita" to "it",
        "por" to "pt",
        "dut" to "nl",
        "nld" to "nl",
        "gle" to "ga",
        "wel" to "cy",
        "cym" to "cy",
        "pol" to "pl",
        "swe" to "sv",
        "nor" to "no",
        "dan" to "da",
        "fin" to "fi",
        "rus" to "ru",
        "ukr" to "uk",
        "tur" to "tr",
        "ara" to "ar",
        "hin" to "hi",
        "jpn" to "ja",
        "kor" to "ko",
        "chi" to "zh",
        "zho" to "zh",
        "gre" to "el",
        "ell" to "el",
        "cze" to "cs",
        "ces" to "cs",
        "hun" to "hu",
        "rum" to "ro",
        "ron" to "ro",
        "bul" to "bg",
        "hrv" to "hr",
        "srp" to "sr",
        "heb" to "he",
        "tha" to "th",
        "vie" to "vi",
        "ind" to "id",
    )

private val named =
    mapOf(
        "english" to "en",
        "french" to "fr",
        "german" to "de",
        "spanish" to "es",
        "italian" to "it",
        "portuguese" to "pt",
        "dutch" to "nl",
        "irish" to "ga",
        "welsh" to "cy",
        "polish" to "pl",
        "swedish" to "sv",
        "norwegian" to "no",
        "danish" to "da",
        "finnish" to "fi",
        "russian" to "ru",
        "turkish" to "tr",
        "arabic" to "ar",
        "hindi" to "hi",
        "japanese" to "ja",
        "korean" to "ko",
        "chinese" to "zh",
        "greek" to "el",
    )
