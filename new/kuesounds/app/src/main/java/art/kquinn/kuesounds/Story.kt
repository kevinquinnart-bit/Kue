// v2026.12.30
package art.kquinn.kuesounds

import android.content.Context
import com.google.gson.JsonParser
import java.io.File
import java.text.Normalizer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * The stories of songs, albums and artists, from Wikipedia: each only from a page about that very one, so an artist's
 * life is never passed off as a song's story. Kept on the phone once found.
 */
object Story {
    /**
     * What was found: [about] is "The song", "The album" or "The artist"; [page] its name on Wikipedia, [url] its
     * address.
     */
    data class Told(val about: String, val page: String, val text: String, val url: String)

    /** One Wikipedia page as its reader gives it. */
    data class Page(val title: String, val text: String, val at: Int, val url: String)

    /** [lost] is true when Wikipedia couldn't be reached, which is not the same as having nothing. */
    class Answer(val told: Told?, val lost: Boolean)

    private val WORK =
        Regex(
            "\\b(song|single|composition|carol|hymn|ballad|instrumental|aria|tune|anthem|piece|track|number|suite|concerto|symphony|overture|waltz|recorded by)\\b",
            RegexOption.IGNORE_CASE,
        )
    private val RECORD = Regex("\\b(album|soundtrack|EP|recording|musical|film)\\b", RegexOption.IGNORE_CASE)
    private val SINGER =
        Regex(
            "\\b(singer|band|musician|group|duo|trio|quartet|composer|songwriter|rapper|orchestra|choir|pianist|guitarist|vocalist|entertainer|actor|actress|performer|producer|DJ|conductor|violinist|tenor|soprano)\\b",
            RegexOption.IGNORE_CASE,
        )

    /** The headings worth reading for a song's history, the best first. */
    private val HISTORY =
        listOf(
            "history",
            "background",
            "origin",
            "writing",
            "composition",
            "inspiration",
            "recording",
            "development",
            "conception",
        )

    fun parse(json: String?): List<Page> = runCatching {
        JsonParser.parseString(json)
            .asJsonObject
            .getAsJsonObject("query")
            .getAsJsonArray("pages")
            .map { it.asJsonObject }
            .mapNotNull { p ->
                val text = p.get("extract")?.asString.orEmpty()
                if (text.isBlank()) null
                else
                    Page(
                        p.get("title").asString,
                        text,
                        p.get("index")?.asInt ?: 99,
                        p.get("fullurl")?.asString
                            ?: ("https://en.wikipedia.org/wiki/" + p.get("title").asString.replace(' ', '_')),
                    )
            }
            .sortedBy { it.at }
    }
        .getOrDefault(emptyList())

    private fun plain(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .lowercase()
            .replace("&", " and ")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()

    private fun bare(artist: String) = plain(artist).removePrefix("the ").trim()

    /** The page's name without what Wikipedia puts in brackets after it ("Stay (Shakespears Sister song)"). */
    private fun named(title: String) = plain(title.replace(Regex("\\s*\\([^)]*\\)\\s*$"), ""))

    /** The artist without anyone featured; a pair keeps both names. */
    fun lead(artist: String): String =
        artist
            .split(Regex("\\s*[(\\[]?\\b(?:feat\\.?|ft\\.?|featuring)\\s", RegexOption.IGNORE_CASE))
            .first()
            .trim()
            .ifBlank { artist }

    /** The words name the artist: in full, both of a pair, or the first of them when that is a full name. */
    private fun names(text: String, artist: String): Boolean {
        val words = " " + plain(text) + " "
        val has = { n: String -> n.length >= 2 && words.contains(" $n ") }
        if (has(bare(artist))) return true
        val each =
            artist
                .split(Regex("\\s*(?:&|,|/|;|\\band\\b|\\bwith\\b)\\s*", RegexOption.IGNORE_CASE))
                .map { bare(it) }
                .filter { it.isNotEmpty() }
        return each.size > 1 && (each.all(has) || (each.first().contains(' ') && has(each.first())))
    }

    /** "Let It Snow" is "Let It Snow! Let It Snow! Let It Snow!": the same name, or one that begins with it. */
    private fun sameName(page: String, name: String): Boolean {
        val a = named(page).removePrefix("the ")
        val b = plain(name).removePrefix("the ")
        if (a.isEmpty() || b.isEmpty()) return false
        return a == b ||
            a.replace(" ", "") == b.replace(" ", "") ||
            (b.length >= 8 && a.startsWith("$b ")) ||
            (a.length >= 8 && b.startsWith("$a "))
    }

    /**
     * Pages that could be this song's: named as it is, and about a piece of music, best first. The artist in the page's
     * own name or its opening counts most; [whole] pages are asked for the rest before one is used.
     */
    fun songPages(pages: List<Page>, song: String, artist: String): List<Page> =
        pages
            .filter {
                sameName(it.title, song) &&
                    WORK.containsMatchIn(it.text.take(600)) &&
                    !Regex("may refer to", RegexOption.IGNORE_CASE).containsMatchIn(it.text.take(200))
            }
            // Another artist's song of the same name ("Stay (Rihanna song)") is left out, unless this artist is in it.
            .filter {
                !Regex("\\([^)]*\\S+ song\\)$").containsMatchIn(it.title) || names(it.title + " " + it.text, artist)
            }
            .sortedWith(
                compareBy({ if (names(it.title, artist)) 0 else if (names(it.text, artist)) 1 else 2 }, { it.at })
            )

    fun albumPage(pages: List<Page>, album: String, artist: String): Page? = pages.firstOrNull {
        sameName(it.title, album) &&
            RECORD.containsMatchIn(it.text.take(400)) &&
            names(it.title + " " + it.text, artist)
    }

    fun artistPage(pages: List<Page>, artist: String): Page? = pages.firstOrNull {
        bare(it.title.replace(Regex("\\s*\\([^)]*\\)\\s*$"), "")) == bare(artist) &&
            SINGER.containsMatchIn(it.text.take(500))
    }

    /** A whole page cut to its opening and the part that tells its history, at a sentence's end. */
    fun tell(whole: String, room: Int = 1500): String {
        val parts = Regex("(?m)^==+\\s*(.+?)\\s*==+\\s*$").findAll(whole).toList()
        val opening = tidy(if (parts.isEmpty()) whole else whole.substring(0, parts.first().range.first))
        val bits = parts.mapIndexed { i, m ->
            m.groupValues[1].lowercase() to
                tidy(whole.substring(m.range.last + 1, parts.getOrNull(i + 1)?.range?.first ?: whole.length))
        }
        val past = HISTORY.firstNotNullOfOrNull { h ->
            bits.firstOrNull { h in it.first && it.second.length > 80 }?.second
        }
        val first = sentences(opening, if (past == null) room else room / 2)
        return if (past == null) first else first + "\n\n" + sentences(past, room - first.length)
    }

    private fun tidy(s: String) =
        s.replace(Regex("\\(\\s*[;,]?\\s*\\)"), "")
            .replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex(" +([,.;])"), "$1")
            .replace(Regex("\\n{2,}"), "\n")
            .trim()

    /** As many whole sentences as fit in [room]. */
    fun sentences(s: String, room: Int): String {
        if (s.length <= room) return s
        val cut = s.take(room)
        val end = Regex("[.!?][\"”’)]?(?=\\s+[\"“‘(]?\\p{Lu})").findAll(cut).lastOrNull()?.range?.last
        return if (end != null && end > room / 4) cut.take(end + 1) else cut.substringBeforeLast(' ') + "…"
    }

    // Asking

    private lateinit var dir: File

    fun init(context: Context) = keepIn(File(context.filesDir, "stories"))

    internal fun keepIn(folder: File) {
        dir = folder.apply { mkdirs() }
    }

    private class Lost : Exception()

    private fun ask(vararg q: Pair<String, String>): String {
        val url =
            "https://en.wikipedia.org/w/api.php"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("action", "query")
                .addQueryParameter("format", "json")
                .addQueryParameter("formatversion", "2")
                .addQueryParameter("prop", "extracts|info")
                .addQueryParameter("inprop", "url")
                .addQueryParameter("explaintext", "1")
                .addQueryParameter("redirects", "1")
        for ((k, v) in q) url.addQueryParameter(k, v)
        return Drive.http
            .newCall(Request.Builder().url(url.build()).header("User-Agent", Catalogue.WHO).build())
            .execute()
            .use { r ->
                if (!r.isSuccessful) throw Lost()
                r.body.string()
            }
    }

    private fun search(words: String) =
        parse(
            ask("generator" to "search", "gsrsearch" to words, "gsrlimit" to "8", "exintro" to "1", "exlimit" to "max")
        )

    private fun whole(title: String) = parse(ask("titles" to title)).firstOrNull()

    private const val SONG = "The song"
    private const val ALBUM = "The album"
    private const val ARTIST = "The artist"

    /** How long before Wikipedia is asked again about one it had nothing for. */
    private const val AGAIN = 30 * 24 * 3_600_000L

    /** The story of a song. These ask Wikipedia, so never on the screen's own thread. */
    fun of(title: String, artist: String): Answer {
        val song = Library.withoutBrackets(Library.withoutRemaster(title)).ifBlank { title }
        val who = lead(artist)
        return kept(SONG, plain(song) + "|" + plain(who)) { song(song, who) }
    }

    /** The story of an album. */
    fun ofAlbum(title: String, artist: String): Answer {
        val record = Library.withoutBrackets(Library.withoutRemaster(title)).ifBlank { title }
        val who = lead(artist)
        return kept(ALBUM, "album|" + plain(record) + "|" + plain(who)) {
            albumPage(search("$record $who album"), record, who)
                ?.let { whole(it.title) }
                ?.let { Told(ALBUM, it.title, tell(it.text), it.url) }
        }
    }

    /** Who an artist is. */
    fun ofArtist(name: String): Answer {
        val who = lead(name)
        val nobody = setOf(plain(Library.UNKNOWN_ARTIST), "various artists", "various")
        if (plain(who) in nobody) return Answer(null, false)
        return kept(ARTIST, "artist|" + plain(who)) {
            artistPage(search("$who music"), who)
                ?.let { whole(it.title) }
                ?.let { Told(ARTIST, it.title, tell(it.text, 1100), it.url) }
        }
    }

    /**
     * What is kept under [name] about it, else what [find] finds, kept for the next time. That there was nothing is
     * kept too, for a while.
     */
    internal fun kept(about: String, name: String, find: () -> Told?): Answer {
        val file = if (::dir.isInitialized) File(dir, Integer.toHexString(name.hashCode()) + ".txt") else null
        if (file?.exists() == true) {
            val l = file.readText().split("\n", limit = 4)
            if (l.size == 4 && l[0] == about) return Answer(Told(l[0], l[1], l[3], l[2]), false)
            if (System.currentTimeMillis() - file.lastModified() < AGAIN) return Answer(null, false)
        }
        return try {
            val told = find()
            val lines = if (told == null) listOf("", "", "", "") else listOf(told.about, told.page, told.url, told.text)
            runCatching { file?.writeText(lines.joinToString("\n")) }
            Answer(told, false)
        } catch (e: Exception) {
            Answer(null, true)
        }
    }

    private fun song(song: String, artist: String): Told? {
        val asked = LinkedHashMap<String, Page>()
        for (words in listOf("$song $artist song", "intitle:\"$song\" song")) {
            search(words).forEach { asked.putIfAbsent(it.title, it) }
            for (p in songPages(asked.values.toList(), song, artist).take(3)) {
                // Its whole page must name this artist, or it may be another song of the same name.
                val all = whole(p.title) ?: continue
                if (names(all.title + " " + all.text, artist))
                    return Told(SONG, all.title, tell(all.text), all.url)
            }
        }
        return null
    }
}
