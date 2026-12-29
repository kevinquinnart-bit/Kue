// v2026.12.29
package art.kquinn.kuetv

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** The marks streams are looked through for, each made ready once: a hundred of them, for every stream there is. */
private val marks = ConcurrentHashMap<String, Regex>()

/** Whether [text], in capitals, has one of [any] in it by itself: with no letter or figure against either end. */
internal fun hasMark(text: String, vararg any: String): Boolean = any.any { mark ->
    marks.getOrPut(mark) { Regex("(?<![A-Z0-9])$mark(?![A-Z0-9])") }.containsMatchIn(text)
}

/**
 * What an add-on says about one of its streams, read into plain badges. Read from the stream's name, title, description
 * and file name: how sharp, where it came from (Blu-ray, web), HDR and Dolby Vision, the picture's coding, the sound
 * and its channels, the size, how many are sharing a torrent, its languages and the add-on it came from.
 */
data class StreamInfo(
    val resolution: String = "",
    val source: String = "",
    val visual: List<String> = emptyList(),
    val codec: String = "",
    val audio: List<String> = emptyList(),
    val channels: String = "",
    val size: String = "",
    val seeders: Int? = null,
    val languages: List<String> = emptyList(),
    val addOn: String = "",
    val torrent: Boolean = false,
    val file: String = "",
) {
    /** The few words that name it, e.g. "1080p WEB-DL". */
    val short: String
        get() = listOf(resolution, source).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Add-on stream" }

    /** The badges, best first: resolution, source, HDR, coding, sound. */
    val badges: List<String>
        get() =
            listOfNotNull(resolution.ifBlank { null }, source.ifBlank { null }) +
                visual +
                listOfNotNull(codec.ifBlank { null }) +
                (if (audio.isEmpty() && channels.isNotBlank()) listOf(channels)
                else audio.mapIndexed { i, a -> if (i == 0 && channels.isNotBlank()) "$a $channels" else a })

    /** The line under them: size, sharing, languages, where from. */
    val line: String
        get() =
            listOf(
                    size,
                    seeders?.let { "$it sharing" }.orEmpty(),
                    languages.joinToString(" "),
                    (if (torrent) "Torrent" else "Web") + if (addOn.isBlank()) "" else " · $addOn",
                )
                .filter { it.isNotBlank() }
                .joinToString(" · ")

    companion object {
        private val flag = Regex("[\\x{1F1E6}-\\x{1F1FF}]{2}")
        private val sizeMark = Regex("(\\d+(?:[.,]\\d+)?)\\s?(GB|GIB|MB|MIB)(?![A-Z])")
        private val seedMark = Regex("👤\\s*(\\d+)")

        /** Reads [said] (name, title, description and file name together, as the add-on wrote them). */
        fun read(said: String, file: String, bytes: Long?, addOn: String, torrent: Boolean): StreamInfo {
            val t = (said + " " + file).uppercase()
            val resolution =
                when {
                    hasMark(t, "2160P", "4K", "UHD") -> "4K"
                    hasMark(t, "1440P") -> "1440p"
                    hasMark(t, "1080P", "1080I", "FHD") -> "1080p"
                    hasMark(t, "720P") -> "720p"
                    hasMark(t, "576P", "480P", "SD") -> "SD"
                    else -> ""
                }
            val source =
                when {
                    hasMark(t, "REMUX") -> "Remux"
                    hasMark(t, "BLU-?RAY", "BDRIP", "BRRIP", "BD") -> "BluRay"
                    hasMark(t, "WEB-?DL") -> "WEB-DL"
                    hasMark(t, "WEB-?RIP") -> "WEBRip"
                    hasMark(t, "WEB") -> "WEB"
                    hasMark(t, "HDTV") -> "HDTV"
                    hasMark(t, "DVD-?RIP", "DVD") -> "DVD"
                    hasMark(t, "CAM", "HDCAM", "TS", "TELESYNC", "HDTS", "TC") -> "Cinema copy"
                    else -> ""
                }
            val visual = buildList {
                if (hasMark(t, "DV", "DOVI", "DOLBY ?VISION")) add("Dolby Vision")
                when {
                    hasMark(t, "HDR10\\+", "HDR10PLUS") -> add("HDR10+")
                    hasMark(t, "HDR10") -> add("HDR10")
                    hasMark(t, "HDR") -> add("HDR")
                }
                if (hasMark(t, "IMAX")) add("IMAX")
            }
            val codec =
                when {
                    hasMark(t, "AV1") -> "AV1"
                    hasMark(t, "HEVC", "H\\.?265", "X265") -> "HEVC"
                    hasMark(t, "AVC", "H\\.?264", "X264") -> "H.264"
                    else -> ""
                }
            val audio = buildList {
                if (hasMark(t, "ATMOS")) add("Atmos")
                when {
                    hasMark(t, "TRUEHD", "TRUE-HD") -> add("TrueHD")
                    hasMark(t, "DTS-?X", "DTS:X") -> add("DTS:X")
                    hasMark(t, "DTS-?HD ?MA", "DTS-?HD") -> add("DTS-HD")
                    hasMark(t, "DTS") -> add("DTS")
                    hasMark(t, "DD\\+", "DDP", "EAC3", "E-AC-3", "DD\\+5\\.1") -> add("DD+")
                    hasMark(t, "DD", "AC3", "DOLBY DIGITAL") -> add("Dolby Digital")
                    hasMark(t, "AAC") -> add("AAC")
                }
            }
            val channels =
                when {
                    hasMark(t, "7\\.1") -> "7.1"
                    hasMark(t, "5\\.1") -> "5.1"
                    hasMark(t, "2\\.0") -> "2.0"
                    else -> ""
                }
            val size =
                when {
                    bytes != null && bytes > 0 ->
                        if (bytes >= 1_000_000_000) String.format(Locale.UK, "%.1f GB", bytes / 1e9)
                        else (bytes / 1_000_000).toString() + " MB"
                    else ->
                        sizeMark
                            .find(t)
                            ?.let { m ->
                                m.groupValues[1].replace(',', '.') +
                                    " " +
                                    if (m.groupValues[2].startsWith("G")) "GB" else "MB"
                            }
                            .orEmpty()
                }
            val languages =
                (flag.findAll(said).map { it.value }.distinct().take(4).toList() +
                    if (hasMark(t, "MULTI", "DUAL ?AUDIO")) listOf("Multi") else emptyList())
            return StreamInfo(
                resolution,
                source,
                visual,
                codec,
                audio,
                channels,
                size,
                seedMark.find(said)?.groupValues?.get(1)?.toIntOrNull(),
                languages,
                addOn.trim(),
                torrent,
                file,
            )
        }
    }
}
