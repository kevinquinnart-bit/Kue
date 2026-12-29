// v2026.12.24
package art.kquinn.kuesounds

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * Classical music named by its sound. Shazam names the recording it heard: the performers, their album and one
 * movement. For classical that needs three changes before it is offered:
 * - the composer the file names (Vivaldi, Satie) goes into "Written by", the performers stay as the artist;
 * - a long file (over 12 minutes) holds more than the one movement Shazam heard, so it keeps the work's own name;
 * - the cover comes from the album itself on Apple Music or Deezer, as Shazam's picture can be another album by the
 *   same players (Four Seasons came with their flute concertos' cover).
 */
object Classical {
    /** Longer than this, a file holds more than one movement. */
    const val LONG_MS = 12 * 60_000L

    private val movement = Regex(""":\s*[IVX]{1,5}\.\s""")
    private val catalogue = Regex("""\b(RV|BWV|Op\.|K\.|KV|Hob\.|D\.|WoO|HWV|BB|Sz\.)\s*\d""", RegexOption.IGNORE_CASE)

    /** Classical by its genre, or by a name with a catalogue number (RV 315, Op. 8) or a movement (": I. Allegro"). */
    fun isClassical(genre: String, title: String): Boolean =
        "classical" in genre.lowercase() || catalogue.containsMatchIn(title) || movement.containsMatchIn(title)

    /** A movement of a bigger work: "...: I. Allegro Non Molto". */
    fun isMovement(title: String): Boolean = movement.containsMatchIn(title)

    /**
     * What a sound match [f] offers for [t], with the classical changes made. Only names here, no asking online; see
     * [withAlbumCover] for the cover.
     */
    fun adjust(f: Covers.Lookup, t: Track): Covers.Lookup {
        if (!isClassical(f.genre, f.title)) return f
        val fileArtist = t.artist.takeIf { it.isNotBlank() && it != Library.UNKNOWN_ARTIST }.orEmpty()
        val composer =
            t.composer?.takeIf { it.isNotBlank() }
                ?: fileArtist.takeIf { it.isNotEmpty() && !Covers.sameArtist(f.artist, it) }.orEmpty()
        val title =
            if (t.durationMs > LONG_MS && isMovement(f.title)) Library.withoutBrackets(t.title).ifBlank { f.title }
            else f.title
        return f.copy(title = title, composer = composer)
    }

    /**
     * The album's own cover from Apple Music, then Deezer, when either has that album by those players. Off the main
     * thread.
     */
    fun withAlbumCover(f: Covers.Lookup): Covers.Lookup {
        if (!isClassical(f.genre, f.title) || f.album.isBlank()) return f
        val words = Library.withoutBrackets(f.album)
        val apple =
            get(
                "https://itunes.apple.com/search"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("term", words)
                    .addQueryParameter("entity", "album")
                    .addQueryParameter("limit", "10")
                    .addQueryParameter("country", "gb")
                    .build()
            )
        pick(Covers.parseItunes(apple), f)?.let {
            return f.copy(small = it.cover, big = it.cover, from = f.from + ", cover from Apple Music")
        }
        val deezer =
            get(
                "https://api.deezer.com/search/album"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", words)
                    .addQueryParameter("limit", "10")
                    .build()
            )
        pick(Covers.parseDeezerAlbums(deezer), f)?.let {
            return f.copy(small = it.cover, big = it.cover, from = f.from + ", cover from Deezer")
        }
        return f
    }

    /** The album found that is this album by these players. */
    fun pick(found: List<Covers.Hit>, f: Covers.Lookup): Covers.Hit? = found.firstOrNull {
        Covers.same(it.album, f.album) &&
            (Covers.sameArtist(it.artist, f.albumArtist.ifBlank { f.artist }) || Covers.sameArtist(it.artist, f.artist))
    }

    private fun get(url: HttpUrl): String? = runCatching {
        Drive.http.newCall(Request.Builder().url(url).header("User-Agent", Catalogue.WHO).build()).execute().use { r ->
            if (r.isSuccessful) r.body.string() else null
        }
    }
        .getOrNull()
}
