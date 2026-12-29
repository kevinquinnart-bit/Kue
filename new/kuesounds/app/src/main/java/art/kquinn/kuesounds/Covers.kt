// v2026.12.24
package art.kquinn.kuesounds

import com.google.gson.JsonParser
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * Covers, and the album a song is on, from Deezer and Apple's music shop. The MusicBrainz cover library has no picture
 * for a great many records, while Deezer and Apple have them. Both are free and need no key. A find is only taken when
 * its artist and name match the song's, letters and signs aside, so a wrong record is never put on.
 */
object Covers {
    /**
     * A record found: its name, artist, its cover's address (large) and where it came from. [albumId]: Deezer's number
     * for the album, to ask what kind of record it is. [compilation]: the shop says the record is a compilation
     * (Deezer's kind "compile", or an album by Various Artists on Deezer or Apple).
     */
    data class Hit(
        val album: String,
        val artist: String,
        val cover: String,
        val from: String,
        val year: String = "",
        val albumId: String = "",
        val compilation: Boolean = false,
    )

    private fun get(url: HttpUrl): String? {
        val discogs = url.host == "api.discogs.com"
        val token = if (discogs) PlayPrefs.discogsToken else ""
        // Discogs answers 401 to anyone without a key: asked no more this time until one is put in.
        if (discogs && token.isBlank() && discogsNeedsKey) return null
        return runCatching {
            val ask = Request.Builder().url(url).header("User-Agent", Catalogue.WHO)
            if (token.isNotBlank()) ask.header("Authorization", "Discogs token=$token")
            Drive.http.newCall(ask.build()).execute().use { r ->
                discogsAnswer(url.host, r.code, null, url.encodedPath)
                if (discogs && r.code == 401) discogsNeedsKey = true
                if (r.isSuccessful) r.body.string() else null
            }
        }
            .onFailure { discogsAnswer(url.host, 0, it, url.encodedPath) }
            .getOrNull()
    }

    /** Discogs said 401 (sign in first): its key, in Settings › Account › Discogs, is needed. */
    @Volatile var discogsNeedsKey = false

    /**
     * How Discogs has been answering, for the report: how many asks, how many refused, and the last refusal with its
     * code and time.
     */
    @Volatile var discogsAsked = 0
    @Volatile var discogsRefused = 0
    @Volatile var discogsLastRefusal = ""

    fun discogsAnswer(host: String, code: Int, error: Throwable?, path: String = "") {
        if (!host.endsWith("discogs.com")) return
        discogsAsked++
        if (error == null && code in 200..299) return
        discogsRefused++
        val time = SimpleDateFormat("dd MMM HH:mm", Locale.UK).format(Date())
        val what = if (error != null) error.javaClass.simpleName + " " + error.message.orEmpty() else "answered $code"
        val first = discogsLastRefusal.isEmpty() || !discogsLastRefusal.contains(what)
        discogsLastRefusal =
            "$what ($host$path, $time" +
                (if (host == "api.discogs.com") if (PlayPrefs.discogsToken.isBlank()) ", no key" else ", with key"
                else "") +
                ")"
        if (first) Scanner.note("Discogs refused: $what from $host$path")
    }

    /**
     * A tune's name without the kind of tune before it: "Jig: Graham's Flat" is "Graham's Flat". Also reels, hornpipes,
     * set dances, slip jigs, polkas, slides, airs, marches and the like.
     */
    fun withoutTuneKind(s: String): String = s.replace(tuneKind, "")

    private val tuneKind =
        Regex(
            """^\s*(?:(?:slip|double|single)\s+)?(?:jigs?|reels?|hornpipes?|set\s+dances?|polkas?|slides?|airs?|marches|march|waltz(?:es)?|strathspeys?|barn\s*dances?|mazurkas?)\s*[:\-–—]\s*""",
            RegexOption.IGNORE_CASE,
        )

    /**
     * Whether two names are the same: equal once spaces, signs and "the" are left out, or a letter or two off in a long
     * one.
     */
    fun same(a: String, b: String): Boolean {
        val x = Catalogue.compact(Library.withoutBrackets(withoutTuneKind(a))).removePrefix("the")
        val y = Catalogue.compact(Library.withoutBrackets(withoutTuneKind(b))).removePrefix("the")
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y) return true
        val n = maxOf(x.length, y.length)
        return n >= 6 && Catalogue.edits(x, y) <= (if (n >= 12) 2 else 1)
    }

    /**
     * Whether [found] is by [artist]: the same, or one holds the other ("Shane MacGowan" in "Shane MacGowan & Sinead
     * O'Connor").
     */
    fun sameArtist(found: String, artist: String): Boolean {
        if (same(found, artist)) return true
        // A band named for a family is its members: "The Fureys" is "Finbar & Eddie Furey".
        val fam = familyName(artist)?.let { it to found } ?: familyName(found)?.let { it to artist }
        if (
            fam != null &&
                Regex("\\b" + Regex.escape(fam.first) + "\\b", RegexOption.IGNORE_CASE).containsMatchIn(fam.second)
        )
            return true
        // Each named artist on its own: "The Pogues & Sinead O'Connor" shares Sinead O'Connor with
        // "Shane MacGowan & Sinead O'Connor".
        val split =
            Regex(
                "\\s*(?:&|,|/|\\+|\\band\\b|\\bfeat\\.?|\\bft\\.?|\\bfeaturing\\b|\\bwith\\b|\\bx\\b)\\s*",
                RegexOption.IGNORE_CASE,
            )
        val fs = found.split(split).filter { it.isNotBlank() }
        val al = artist.split(split).filter { it.isNotBlank() }
        return fs.any { f -> al.any { a -> same(f, a) } }
    }

    /**
     * An artist's name as sent to a search: the bracketed part left out, so "Patsy Watchorn (Dublin City Ramblers)" is
     * looked for as "Patsy Watchorn". Finds are still matched against the whole name ([same] drops brackets).
     */
    fun searchName(artist: String): String = Library.withoutBrackets(artist)

    /**
     * An album's cover: Deezer first, then Apple. Null when neither has that album by that artist. Off the main thread.
     */
    fun album(artist: String, album: String, say: MutableList<String>? = null): Hit? {
        // What each place answered, for the report when no cover is found: "no answer", or how many albums it gave and
        // the first few, none named this by this artist.
        fun told(place: String, json: String?, hits: List<Hit>) {
            say ?: return
            say +=
                place +
                    ": " +
                    when {
                        json == null -> "no answer"
                        hits.isEmpty() -> "nothing"
                        else ->
                            hits.size.toString() +
                                " (" +
                                hits.take(3).joinToString(", ") { it.artist + " / " + it.album } +
                                "), none this one"
                    }
        }
        for (name in names(artist, album)) {
            val words =
                (if (artist == Library.UNKNOWN_ARTIST) "" else searchName(artist) + " ") + Library.withoutBrackets(name)
            val deezer =
                get(
                    "https://api.deezer.com/search/album"
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("q", words)
                        .addQueryParameter("limit", "10")
                        .build()
                )
            val dz = parseDeezerAlbums(deezer)
            dz.firstOrNull { same(it.album, name) && sameArtist(it.artist, artist) }
                ?.let {
                    return it
                }
            told("Deezer", deezer, dz)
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
            val ap = parseItunes(apple)
            ap.firstOrNull { same(it.album, name) && sameArtist(it.artist, artist) }
                ?.let {
                    return it
                }
            told("Apple", apple, ap)
        }
        // Wikipedia's page for the album, when the shops have nothing. Only a page whose box names that album, by that
        // artist (or by various artists, for a soundtrack), with a picture.
        for (name in names(artist, album)) {
            val wanted =
                listOf(name, Library.withoutBrackets(name), name.substringBefore(":").trim())
                    .filter { it.isNotBlank() }
                    .distinct()
            val words =
                "\"" + wanted.last() + "\" " + (if (artist == Library.UNKNOWN_ARTIST) "" else artist + " ") + "album"
            val wiki = runCatching { wikiRecords(words) }
            wiki
                .getOrDefault(emptyList())
                .firstOrNull { r ->
                    r.big.isNotBlank() &&
                        wanted.any { same(r.album, it) } &&
                        (artist == Library.UNKNOWN_ARTIST ||
                            sameArtist(r.artist, artist) ||
                            Catalogue.isVarious(r.artist))
                }
                ?.let {
                    return Hit(
                        it.album,
                        it.artist.takeIf { a -> a.isNotBlank() && !Catalogue.isVarious(a) } ?: artist,
                        it.big,
                        "Wikipedia",
                    )
                }
            say?.add(
                "Wikipedia: " +
                    (wiki.exceptionOrNull()?.let { "failed " + it.javaClass.simpleName }
                        ?: wiki.getOrNull().orEmpty().let { w ->
                            if (w.isEmpty()) "no album page"
                            else
                                w.take(3).joinToString(", ") {
                                    it.artist + " / " + it.album + if (it.big.isBlank()) " (no picture)" else ""
                                } + ", none this one"
                        })
            )
        }
        return null
    }

    /** The full picture behind a Wikipedia "File:" page, from Wikipedia's own list of its files. */
    fun parseWikiFile(json: String?): String? = runCatching {
        JsonParser.parseString(json ?: return null)
            .asJsonObject
            .getAsJsonObject("query")
            .getAsJsonArray("pages")
            .firstOrNull()
            ?.asJsonObject
            ?.getAsJsonArray("imageinfo")
            ?.firstOrNull()
            ?.asJsonObject
            ?.get("url")
            ?.asString
            ?.takeIf { it.startsWith("http") }
    }
        .getOrNull()

    /**
     * The names an album may be sold under: as it is; a single's first side ("Am I Losing You / Waitin' For A Train" is
     * sold as "Am I Losing You"); the name without its artist in front ("Best collection - Survivor").
     */
    fun names(artist: String, album: String): List<String> {
        if (album.isBlank()) return emptyList()
        val out = LinkedHashSet<String>()
        out += album
        if (" / " in album) out += album.substringBefore(" / ").trim()
        if (" - " in album) {
            val (a, b) = album.substringBefore(" - ").trim() to album.substringAfter(" - ").trim()
            if (same(a, artist)) out += b
            if (same(b, artist)) out += a
        }
        return out.filter { it.isNotBlank() }
    }

    /**
     * The album a song is on, with its cover: Deezer's song search, then Apple's. A greatest hits or collection is only
     * taken when nothing else has the song.
     */
    fun song(artist: String, title: String): Hit? {
        if (title.isBlank() || artist.isBlank() || artist == Library.UNKNOWN_ARTIST) return null
        val name = Library.withoutBrackets(title)
        val deezer =
            get(
                "https://api.deezer.com/search"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", searchName(artist) + " " + name)
                    .addQueryParameter("limit", "15")
                    .build()
            )
        val d =
            parseDeezerSongs(deezer)
                .filter { same(it.first, name) && sameArtist(it.second.artist, artist) }
                .map { it.second }
        val dp = pick(d)
        dp?.takeIf { !it.compilation }
            ?.let {
                return it
            }
        val apple =
            get(
                "https://itunes.apple.com/search"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("term", searchName(artist) + " " + name)
                    .addQueryParameter("entity", "song")
                    .addQueryParameter("limit", "15")
                    .addQueryParameter("country", "gb")
                    .build()
            )
        val a =
            pick(
                parseItunesSongs(apple)
                    .filter { same(it.first, name) && sameArtist(it.second.artist, artist) }
                    .map { it.second }
            )
        return a?.takeIf { !it.compilation } ?: dp ?: a
    }

    /**
     * The first record that is neither named like a greatest hits nor said by the shop to be a compilation; failing
     * that, the first found, marked [Hit.compilation] so it isn't taken as a song's home. Deezer's albums are asked
     * their kind, up to four.
     */
    private fun pick(found: List<Hit>): Hit? {
        if (found.isEmpty()) return null
        val ordered = found.filter { !Catalogue.looksLikeHits(it.album) }.distinctBy { it.album.lowercase() }
        for (h in ordered.take(4)) {
            val checked = if (h.albumId.isNotEmpty()) deezerKind(h) else h
            if (!checked.compilation) return checked
        }
        return (ordered.firstOrNull() ?: found.first()).copy(compilation = true)
    }

    /** A Deezer album's own kind: "compile", or Various Artists, marks a compilation. */
    private fun deezerKind(h: Hit): Hit {
        val json =
            get("https://api.deezer.com/album/".toHttpUrl().newBuilder().addPathSegment(h.albumId).build()) ?: return h
        val o = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull() ?: return h
        return h.copy(
            compilation =
                compilationAlbum(
                    o.get("record_type")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                    o.getAsJsonObject("artist")?.get("name")?.asString.orEmpty(),
                    h.album,
                )
        )
    }

    /**
     * Deezer's kind "compile", or an album artist of Various Artists; never a film's or show's soundtrack, which counts
     * as the song's first album though it has many artists.
     */
    fun compilationAlbum(kind: String, albumArtist: String, title: String = ""): Boolean =
        !soundtrack.containsMatchIn(title) &&
            (kind.equals("compile", true) ||
                Regex("^various( artists)?$", RegexOption.IGNORE_CASE).matches(albumArtist.trim()))

    private val soundtrack =
        Regex(
            """\b(soundtrack|motion picture|original score|music from|original cast|ost)\b""",
            RegexOption.IGNORE_CASE,
        )

    fun parseDeezerAlbums(json: String?): List<Hit> = runCatching {
        JsonParser.parseString(json ?: return emptyList()).asJsonObject.getAsJsonArray("data").mapNotNull { e ->
            val o = e.asJsonObject
            val big = o.get("cover_xl")?.takeIf { !it.isJsonNull }?.asString ?: return@mapNotNull null
            Hit(
                o.get("title")?.asString.orEmpty(),
                o.getAsJsonObject("artist")?.get("name")?.asString.orEmpty(),
                big,
                "Deezer",
            )
        }
    }
        .getOrDefault(emptyList())

    /** Deezer's songs: each song's name with its album. */
    fun parseDeezerSongs(json: String?): List<Pair<String, Hit>> = runCatching {
        JsonParser.parseString(json ?: return emptyList()).asJsonObject.getAsJsonArray("data").mapNotNull { e ->
            val o = e.asJsonObject
            val al = o.getAsJsonObject("album") ?: return@mapNotNull null
            val big = al.get("cover_xl")?.takeIf { !it.isJsonNull }?.asString ?: return@mapNotNull null
            o.get("title")?.asString.orEmpty() to
                Hit(
                    al.get("title")?.asString.orEmpty(),
                    o.getAsJsonObject("artist")?.get("name")?.asString.orEmpty(),
                    big,
                    "Deezer",
                    albumId = al.get("id")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                )
        }
    }
        .getOrDefault(emptyList())

    fun parseItunes(json: String?): List<Hit> = runCatching {
        JsonParser.parseString(json ?: return emptyList()).asJsonObject.getAsJsonArray("results").mapNotNull { e ->
            val o = e.asJsonObject
            val art = o.get("artworkUrl100")?.asString ?: return@mapNotNull null
            Hit(
                o.get("collectionName")?.asString.orEmpty(),
                o.get("artistName")?.asString.orEmpty(),
                art.replace("100x100bb", "1000x1000bb"),
                "Apple Music",
                o.get("releaseDate")
                    ?.takeIf { !it.isJsonNull }
                    ?.asString
                    ?.take(4)
                    ?.takeIf { Regex("(1[89]|20)\\d\\d").matches(it) }
                    .orEmpty(),
            )
        }
    }
        .getOrDefault(emptyList())

    /**
     * A record's year and [song]'s number on it, when the catalogue doesn't know them. Wikipedia's page for the record
     * first (its year is the record's own); else Apple's year, only when no later than [notAfter], since a shop's date
     * can be a reissue's.
     */
    fun albumFacts(
        artist: String,
        album: String,
        song: String,
        notAfter: Int?,
        say: MutableList<String> = mutableListOf(),
    ): Pair<String, Int> {
        // Wikipedia's reader on this phone: a failure here is shown, not hidden.
        runCatching { wikiPlain("{{a}} [[b|c]] <ref>d</ref>") }
            .exceptionOrNull()
            ?.let { say += "Wikipedia reader failed: " + it.toString().take(160) }
        for (name in names(artist, album)) {
            val wanted =
                listOf(name, Library.withoutBrackets(name), name.substringBefore(":").trim())
                    .filter { it.isNotBlank() }
                    .distinct()
            val words =
                "\"" + wanted.last() + "\" " + (if (artist == Library.UNKNOWN_ARTIST) "" else artist + " ") + "album"
            val json = runCatching { wikiJson(words) }.getOrNull()
            if (json == null) {
                say += "Wikipedia album page: no answer"
                continue
            }
            fun ok(r: Lookup) =
                r.kind != "single" &&
                    !r.kind.startsWith("song page") &&
                    wanted.any { same(r.album, it) } &&
                    (artist == Library.UNKNOWN_ARTIST || sameArtist(r.artist, artist) || Catalogue.isVarious(r.artist))
            val withSong = parseWikiRecords(json, song).firstOrNull { ok(it) }
            if (withSong != null && withSong.year.isNotBlank()) {
                say += "Wikipedia album page: " + withSong.year
                return withSong.year to withSong.trackNo
            }
            parseWikiRecords(json)
                .firstOrNull { ok(it) && it.year.isNotBlank() }
                ?.let {
                    say += "Wikipedia album page: " + it.year
                    return it.year to (withSong?.trackNo ?: 0)
                }
            say +=
                "Wikipedia album page: none for \"$name\" (read: " +
                    wikiTitles(json).ifEmpty { listOf("nothing") }.joinToString(", ") +
                    ")"
        }
        // The list of records on the artist's own Wikipedia page or discography.
        if (artist != Library.UNKNOWN_ARTIST) {
            val json = runCatching { wikiJson(artist + " discography") }.getOrNull()
            val tried = runCatching { wikiListYearOrFail(json, artist, names(artist, album)) }
            val listed = tried.getOrNull()
            say +=
                "Wikipedia artist lists: " +
                    when {
                        json == null -> "no answer"
                        tried.isFailure -> "reading failed: " + tried.exceptionOrNull().toString().take(160)
                        listed != null -> listed.toString()
                        else ->
                            "no line for it (read: " +
                                wikiTitles(json).ifEmpty { listOf("nothing") }.joinToString(", ") +
                                ")"
                    }
            listed?.let {
                return it.toString() to 0
            }
        }
        if (notAfter == null) {
            say += "Apple: not asked (no year from Shazam to check it against)"
            return "" to 0
        }
        for (name in names(artist, album)) {
            val words =
                (if (artist == Library.UNKNOWN_ARTIST) "" else searchName(artist) + " ") + Library.withoutBrackets(name)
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
            val years =
                parseItunes(apple)
                    .filter { same(it.album, name) && sameArtist(it.artist, artist) }
                    .mapNotNull { it.year.toIntOrNull() }
            val good = years.filter { it <= notAfter }.minOrNull()
            say +=
                "Apple: " +
                    when {
                        apple == null -> "no answer"
                        years.isEmpty() -> "no album \"$name\""
                        good == null ->
                            years.distinct().sorted().joinToString(", ") + ", later than $notAfter so not used"
                        else -> good.toString()
                    }
            good?.let {
                return it.toString() to 0
            }
        }
        return "" to 0
    }

    fun parseItunesSongs(json: String?): List<Pair<String, Hit>> = runCatching {
        JsonParser.parseString(json ?: return emptyList()).asJsonObject.getAsJsonArray("results").mapNotNull { e ->
            val o = e.asJsonObject
            val art = o.get("artworkUrl100")?.asString ?: return@mapNotNull null
            o.get("trackName")?.asString.orEmpty() to
                Hit(
                    o.get("collectionName")?.asString.orEmpty().removeSuffix(" - Single").removeSuffix(" - EP"),
                    o.get("artistName")?.asString.orEmpty(),
                    art.replace("100x100bb", "1000x1000bb"),
                    "Apple Music",
                    compilation =
                        compilationAlbum(
                            "",
                            o.get("collectionArtistName")?.takeIf { !it.isJsonNull }?.asString.orEmpty(),
                            o.get("collectionName")?.asString.orEmpty(),
                        ),
                )
        }
    }
        .getOrDefault(emptyList())

    /**
     * A song's kind of music, for Follow the kind of music when neither its file nor the catalogue says. Apple's song
     * search gives it straight away; Deezer's album gives it as a second try. Off the main thread.
     */
    fun genre(artist: String, title: String): String? {
        if (title.isBlank() || artist.isBlank() || artist == Library.UNKNOWN_ARTIST) return null
        val name = Library.withoutBrackets(title)
        val apple =
            get(
                "https://itunes.apple.com/search"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("term", searchName(artist) + " " + name)
                    .addQueryParameter("entity", "song")
                    .addQueryParameter("limit", "10")
                    .addQueryParameter("country", "gb")
                    .build()
            )
        runCatching {
            JsonParser.parseString(apple ?: "")
                .asJsonObject
                .getAsJsonArray("results")
                .map { it.asJsonObject }
                .firstOrNull {
                    same(it.get("trackName")?.asString.orEmpty(), name) &&
                        sameArtist(it.get("artistName")?.asString.orEmpty(), artist)
                }
                ?.get("primaryGenreName")
                ?.asString
                ?.takeIf { it.isNotBlank() && it != "Music" }
        }
            .getOrNull()
            ?.let {
                return it
            }
        return deezerGenre(artist, name)
    }

    /**
     * How a song sounds, for its equaliser setting when its own genre only says when it's played ("Christmas") or where
     * it's from ("Soundtrack"): the style most of the shop's copies of it have, leaving out any with no setting. Null
     * when nobody says. Off the main thread.
     */
    fun style(artist: String, title: String): String? {
        if (title.isBlank() || artist.isBlank() || artist == Library.UNKNOWN_ARTIST) return null
        val name = Library.withoutBrackets(title)
        fun apple(words: String, limit: String) =
            get(
                "https://itunes.apple.com/search"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("term", words)
                    .addQueryParameter("entity", "song")
                    .addQueryParameter("limit", limit)
                    .addQueryParameter("country", "GB")
                    .build()
            )
        parseStyle(apple(searchName(artist) + " " + name, "25"), artist, name)?.let {
            return it
        }
        // The artist's other songs say it as well: theirs on the shop, not only the ones in the library.
        parseStyle(apple(searchName(artist), "50"), artist, null)?.let {
            return it
        }
        return deezerGenre(artist, name)?.takeIf { Sound.presetFor(it) != null }
    }

    /** The commonest style with a setting among the songs in [json] by [artist], called [title] when one is given. */
    internal fun parseStyle(json: String?, artist: String, title: String?): String? = runCatching {
        fun words(a: String) = Catalogue.compact(a)
        JsonParser.parseString(json ?: "")
            .asJsonObject
            .getAsJsonArray("results")
            .map { it.asJsonObject }
            .filter { o ->
                val who = o.get("artistName")?.asString.orEmpty()
                val named = title != null && same(o.get("trackName")?.asString.orEmpty(), title)
                // The same song under a band's longer or shorter name: "Freiheit" abroad, "Münchener Freiheit" at home.
                (title == null || named) &&
                    (sameArtist(who, artist) ||
                        named && who.split(' ').any { words(it).length >= 5 && words(it) == words(artist) })
            }
            .mapNotNull { it.get("primaryGenreName")?.asString }
            .filter { Sound.presetFor(it) != null }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
    }
        .getOrNull()

    private fun deezerGenre(artist: String, name: String): String? {
        val deezer =
            get(
                "https://api.deezer.com/search"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("q", searchName(artist) + " " + name)
                    .addQueryParameter("limit", "10")
                    .build()
            )
        val albumId =
            runCatching {
                JsonParser.parseString(deezer ?: "")
                    .asJsonObject
                    .getAsJsonArray("data")
                    .map { it.asJsonObject }
                    .firstOrNull {
                        same(it.get("title")?.asString.orEmpty(), name) &&
                            sameArtist(it.getAsJsonObject("artist")?.get("name")?.asString.orEmpty(), artist)
                    }
                    ?.getAsJsonObject("album")
                    ?.get("id")
                    ?.asLong
            }
                .getOrNull() ?: return null
        val album = get(("https://api.deezer.com/album/$albumId").toHttpUrl())
        return runCatching {
            JsonParser.parseString(album ?: "")
                .asJsonObject
                .getAsJsonObject("genres")
                ?.getAsJsonArray("data")
                ?.firstOrNull()
                ?.asJsonObject
                ?.get("name")
                ?.asString
        }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    /**
     * A find for Fix it by hand: a song or album with everything the shop knows of it, to put into the file in one tap.
     */
    data class Lookup(
        val title: String,
        val artist: String,
        val album: String,
        val albumArtist: String,
        val year: String,
        val trackNo: Int,
        val discNo: Int,
        val genre: String,
        val small: String,
        val big: String,
        val from: String,
        /** True for a find that only gives a picture (Wikipedia): using it changes the cover, not the names. */
        val coverOnly: Boolean = false,
        /** What kind of record it is, when the source says: "studio album", "compilation", "live album", "single". */
        val kind: String = "",
        /** The file's own artist, when the record's page names them though the record is credited to another. */
        val credits: String = "",
        /** Who wrote it, for "Written by": a classical find's composer (Classical.adjust). */
        val composer: String = "",
        /** Where each place asked for the year answered, shown on the find. */
        val why: String = "",
        /** How many songs are on the record (its disc, for a set of discs), when the source says (Discogs). */
        val trackTotal: Int = 0,
    )

    fun parseItunesLookups(json: String?): List<Lookup> = runCatching {
        JsonParser.parseString(json ?: return emptyList()).asJsonObject.getAsJsonArray("results").mapNotNull { e ->
            val o = e.asJsonObject
            fun t(k: String) = o.get(k)?.takeIf { !it.isJsonNull }?.asString.orEmpty()
            fun n(k: String) = o.get(k)?.takeIf { !it.isJsonNull }?.asInt ?: 0
            val art =
                t("artworkUrl100").ifEmpty {
                    return@mapNotNull null
                }
            val song = o.get("wrapperType")?.asString == "track"
            Lookup(
                title = if (song) t("trackName") else "",
                artist = t("artistName"),
                album = t("collectionName").removeSuffix(" - Single").removeSuffix(" - EP"),
                albumArtist = t("collectionArtistName").ifEmpty { t("artistName") },
                year = t("releaseDate").take(4),
                trackNo = if (song) n("trackNumber") else 0,
                discNo = if (song) n("discNumber") else 0,
                genre = t("primaryGenreName").takeIf { it != "Music" }.orEmpty(),
                small = art.replace("100x100bb", "300x300bb"),
                big = art.replace("100x100bb", "1000x1000bb"),
                from = "Apple Music",
            )
        }
    }
        .getOrDefault(emptyList())

    fun parseDeezerLookups(json: String?): List<Lookup> = runCatching {
        JsonParser.parseString(json ?: return emptyList()).asJsonObject.getAsJsonArray("data").mapNotNull { e ->
            val o = e.asJsonObject
            val song = o.get("type")?.asString == "track"
            val al = if (song) o.getAsJsonObject("album") else o
            val big = al?.get("cover_xl")?.takeIf { !it.isJsonNull }?.asString ?: return@mapNotNull null
            val artist = o.getAsJsonObject("artist")?.get("name")?.asString.orEmpty()
            Lookup(
                title = if (song) o.get("title")?.asString.orEmpty() else "",
                artist = artist,
                album = al.get("title")?.asString.orEmpty(),
                albumArtist = artist,
                year = "",
                trackNo = 0,
                discNo = 0,
                genre = "",
                small = al.get("cover_medium")?.takeIf { !it.isJsonNull }?.asString ?: big,
                big = big,
                from = "Deezer",
            )
        }
    }
        .getOrDefault(emptyList())

    /**
     * Wikipedia's pages for [words], each with its main picture. The page's name and one-line description show; using
     * one takes only its picture.
     */
    fun parseWikipedia(json: String?): List<Lookup> = runCatching {
        val pages =
            JsonParser.parseString(json ?: return emptyList())
                .asJsonObject
                .getAsJsonObject("query")
                ?.getAsJsonArray("pages") ?: return emptyList()
        pages
            .map { it.asJsonObject }
            .sortedBy { it.get("index")?.asInt ?: 99 }
            .mapNotNull { o ->
                val src = o.getAsJsonObject("original")?.get("source")?.asString ?: return@mapNotNull null
                if (!Regex("\\.(jpe?g|png|webp)$", RegexOption.IGNORE_CASE).containsMatchIn(src.substringBefore('?')))
                    return@mapNotNull null
                Lookup(
                    title = o.get("title")?.asString.orEmpty(),
                    artist = o.get("description")?.asString.orEmpty(),
                    album = "",
                    albumArtist = "",
                    year = "",
                    trackNo = 0,
                    discNo = 0,
                    genre = "",
                    small = src,
                    big = src,
                    from = "Wikipedia",
                    coverOnly = true,
                )
            }
    }
        .getOrDefault(emptyList())

    private fun wikipedia(words: String, songs: Boolean): List<Lookup> =
        parseWikipedia(
            get(
                "https://en.wikipedia.org/w/api.php"
                    .toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("action", "query")
                    .addQueryParameter("format", "json")
                    .addQueryParameter("formatversion", "2")
                    .addQueryParameter("generator", "search")
                    .addQueryParameter("gsrsearch", words + if (songs) " song" else " album")
                    .addQueryParameter("gsrlimit", "5")
                    .addQueryParameter("prop", "pageimages|description")
                    .addQueryParameter("piprop", "original")
                    .build()
            )
        )

    /**
     * The picture a link points to: a picture's own address, or a web page, whose main picture is taken (its og:image,
     * which Wikipedia, shops and most music sites give, else the first full-size Wikimedia picture on it). The answer
     * is the picture's address.
     */
    fun pictureAddress(html: String): String? {
        fun clean(u: String) = u.replace("&amp;", "&").let { if (it.startsWith("//")) "https:$it" else it }
        val og =
            Regex("<meta[^>]+property=[\"']og:image[\"'][^>]*content=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
                .find(html)
                ?.groupValues
                ?.get(1)
                ?: Regex(
                        "<meta[^>]+content=[\"']([^\"']+)[\"'][^>]*property=[\"']og:image[\"']",
                        RegexOption.IGNORE_CASE,
                    )
                    .find(html)
                    ?.groupValues
                    ?.get(1)
        if (og != null) return clean(og)
        Regex("(?:https:)?//upload\\.wikimedia\\.org/wikipedia/[^\"'<> ]+\\.(?:jpe?g|png)", RegexOption.IGNORE_CASE)
            .find(html)
            ?.value
            ?.let {
                return clean(it)
            }
        return null
    }

    /** Why the last link gave no picture, in plain words, for the screen. */
    @Volatile var linkTrouble = ""

    /** The picture behind [link] (a picture or a page), ready to use. Off the main thread. */
    fun pictureFromLink(link: String): ByteArray? {
        linkTrouble = ""
        // A closing bracket is the link's own when it opened one ("..._(1985)_film_poster.jpg", "..._(album)").
        val url =
            Regex("https?://\\S+").find(link)?.value?.trimEnd('.', ',')?.let { u ->
                if (u.endsWith(")") && u.count { it == '(' } < u.count { it == ')' }) u.dropLast(1) else u
            }
                ?: run {
                    linkTrouble = "That isn't a web link."
                    return null
                }
        // A Discogs page: its site turns phones' apps away, so the picture comes from its own API instead.
        Regex("discogs\\.com/(?:[a-z]{2}/)?(release|master)/(\\d+)").find(url)?.let { m ->
            val kind = m.groupValues[1]
            val json = get(("https://api.discogs.com/" + kind + "s/" + m.groupValues[2]).toHttpUrl())
            val address =
                if (kind == "release") parseDiscogsRelease(json)?.big
                else
                    runCatching {
                        JsonParser.parseString(json ?: "")
                            .asJsonObject
                            .getAsJsonArray("images")
                            ?.firstOrNull()
                            ?.asJsonObject
                            ?.get("uri")
                            ?.asString
                    }
                        .getOrNull()
            if (json == null && discogsNeedsKey) {
                linkTrouble = "Discogs needs your free Discogs key first: Settings › Account › Discogs."
                return null
            }
            if (json == null) {
                linkTrouble =
                    "Discogs didn't answer for that record. Try again in a minute, or share the picture itself."
                return null
            }
            if (address == null) {
                linkTrouble =
                    "Discogs gave no picture for that record. Open the picture on the page and share that instead."
                return null
            }
            return download(address)
                ?: run {
                    linkTrouble = "Discogs' picture wouldn't download."
                    null
                }
        }
        // A Wikipedia picture's own page ("File..."): the full picture, asked of Wikipedia by its name.
        Regex("wikipedia\\.org/wiki/((?:File|Image):[^?#]+)", RegexOption.IGNORE_CASE).find(url)?.let { m ->
            val title = URLDecoder.decode(m.groupValues[1].replace("+", "%2B"), "UTF-8")
            val host = Regex("https?://([a-z-]+)\\.(?:m\\.)?wikipedia\\.org").find(url)?.groupValues?.get(1) ?: "en"
            val address =
                parseWikiFile(
                    get(
                        ("https://$host.wikipedia.org/w/api.php")
                            .toHttpUrl()
                            .newBuilder()
                            .addQueryParameter("action", "query")
                            .addQueryParameter("format", "json")
                            .addQueryParameter("formatversion", "2")
                            .addQueryParameter("prop", "imageinfo")
                            .addQueryParameter("iiprop", "url")
                            .addQueryParameter("titles", title)
                            .build()
                    )
                )
            if (address != null)
                return download(address)
                    ?: run {
                        linkTrouble = "Wikipedia's picture wouldn't download."
                        null
                    }
        }
        var code = 0
        val (type, bytes) =
            runCatching {
                Drive.http
                    .newCall(Request.Builder().url(url).header("User-Agent", Catalogue.WHO).build())
                    .execute()
                    .use { r ->
                        code = r.code
                        if (!r.isSuccessful) return@use null
                        r.header("Content-Type").orEmpty() to r.body.bytes()
                    }
            }
                .getOrNull()
                ?: run {
                    linkTrouble =
                        if (code > 0)
                            "That site turned KueSounds away (it answered $code). Open the picture and share it, or save it and upload the file."
                        else "That page couldn't be reached. Check the link and the internet."
                    return null
                }
        if (type.startsWith("image/")) return bytes
        val address =
            pictureAddress(bytes.decodeToString())
                ?: run {
                    linkTrouble = "No picture found on that page. Open the picture itself and share or copy its link."
                    return null
                }
        return download(address)
            ?: run {
                linkTrouble = "The picture on that page wouldn't download."
                null
            }
    }

    /** Discogs. The search gives the release; the release gives its cover, year, styles and track list. */
    data class DiscogsFind(
        val id: Long,
        val artist: String,
        val album: String,
        val year: String,
        val genre: String,
        val formats: List<String> = emptyList(),
    )

    private fun discogsName(n: String) = n.replace(Regex("\\s*\\(\\d+\\)$"), "").replace(Regex("\\*$"), "").trim()

    fun parseDiscogsSearch(json: String?): List<DiscogsFind> = runCatching {
        JsonParser.parseString(json ?: return emptyList()).asJsonObject.getAsJsonArray("results").mapNotNull { e ->
            val o = e.asJsonObject
            if (o.get("type")?.asString != "release") return@mapNotNull null
            val whole = o.get("title")?.asString.orEmpty()
            val artist = discogsName(whole.substringBefore(" - ", ""))
            val album = whole.substringAfter(" - ", whole).trim()
            fun first(k: String) = o.getAsJsonArray(k)?.firstOrNull()?.asString.orEmpty()
            DiscogsFind(
                o.get("id")?.asLong ?: return@mapNotNull null,
                artist,
                album,
                o.get("year")?.asString.orEmpty(),
                first("style").ifBlank { first("genre") },
                o.getAsJsonArray("format")?.map { it.asString }.orEmpty(),
            )
        }
    }
        .getOrDefault(emptyList())

    /** A Discogs release as a find; [song] (when given) is looked for in its track list for the track number. */
    fun parseDiscogsRelease(json: String?, song: String? = null): Lookup? = runCatching {
        val o = JsonParser.parseString(json ?: return null).asJsonObject
        // A bootleg is never the song's record.
        val described =
            o.getAsJsonArray("formats")
                ?.flatMap { f -> f.asJsonObject.getAsJsonArray("descriptions")?.map { it.asString }.orEmpty() }
                .orEmpty()
        if (described.any { it.equals("Unofficial Release", true) || it.equals("Test Pressing", true) }) return null
        val images = o.getAsJsonArray("images")?.map { it.asJsonObject }.orEmpty()
        val img = images.firstOrNull { it.get("type")?.asString == "primary" } ?: images.firstOrNull() ?: return null
        val big =
            img.get("uri")?.asString.orEmpty().ifBlank {
                return null
            }
        val credited =
            o.getAsJsonArray("artists")
                ?.firstOrNull()
                ?.asJsonObject
                ?.get("name")
                ?.asString
                ?.let { discogsName(it) }
                .orEmpty()
        val styles = o.getAsJsonArray("styles")?.map { it.asString }.orEmpty()
        val genres = o.getAsJsonArray("genres")?.map { it.asString }.orEmpty()
        val tracks =
            o.getAsJsonArray("tracklist")
                ?.map { it.asJsonObject }
                .orEmpty()
                .filter { it.get("type_")?.asString != "heading" }
        // A track marked live is another recording than a song not marked live.
        val at =
            if (song.isNullOrBlank()) -1
            else
                tracks.indexOfFirst {
                    val name = it.get("title")?.asString.orEmpty()
                    same(Library.withoutBrackets(name), Library.withoutBrackets(song)) &&
                        (!isLive(name) || isLive(song))
                }
        // A record of many artists (a film's soundtrack, credited to "Various"): the song's own artist is on its track.
        val various = Catalogue.isVarious(credited)
        val ownArtist =
            if (at >= 0)
                tracks[at].getAsJsonArray("artists")?.firstOrNull()?.asJsonObject?.get("name")?.asString?.let {
                    discogsName(it)
                }
            else null
        val artist = if (various) ownArtist ?: credited else credited
        // Everything else Discogs knows of the song. Its place: "1-7" is disc 1, song 7 (a set of discs); "5" is song
        // 5; a record's side ("B4") is counted down the list.
        val pos = if (at >= 0) tracks[at].get("position")?.asString.orEmpty().trim() else ""
        val onDisc = Regex("""^(\d+)[-.](\d+)$""").find(pos)
        val discNo = onDisc?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val trackNo =
            when {
                at < 0 -> 0
                onDisc != null -> onDisc.groupValues[2].toInt()
                pos.toIntOrNull() != null -> pos.toInt()
                else -> at + 1
            }
        val trackTotal =
            when {
                at < 0 -> 0
                onDisc != null ->
                    tracks.count {
                        Regex("""^$discNo[-.]\d+$""").matches(it.get("position")?.asString.orEmpty().trim())
                    }
                else -> tracks.size
            }
        // The year, else the year of its release date ("2001-05-00").
        val year =
            o.get("year")?.takeIf { !it.isJsonNull }?.asInt?.takeIf { it > 0 }?.toString()
                ?: o.get("released")
                    ?.takeIf { !it.isJsonNull }
                    ?.asString
                    ?.take(4)
                    ?.takeIf { it.length == 4 && it.all(Char::isDigit) && it != "0000" }
                    .orEmpty()
        // Who wrote it: the song's own "Written-By", "Composed By" or "Music By" (not the words alone).
        val writers =
            if (at < 0) emptyList()
            else
                tracks[at]
                    .getAsJsonArray("extraartists")
                    ?.map { it.asJsonObject }
                    .orEmpty()
                    .filter { a ->
                        val r = a.get("role")?.asString.orEmpty()
                        (r.startsWith("Written-By") && !r.contains("[Words]")) ||
                            r.startsWith("Composed By") ||
                            r.startsWith("Music By")
                    }
                    .mapNotNull { it.get("name")?.asString?.let { n -> discogsName(n) } }
                    .distinct()
        Lookup(
            title = if (at >= 0) tracks[at].get("title")?.asString.orEmpty() else "",
            artist = artist,
            album = o.get("title")?.asString.orEmpty(),
            albumArtist = if (various) "Various Artists" else credited,
            year = year,
            trackNo = trackNo,
            discNo = discNo,
            genre = styles.firstOrNull() ?: genres.firstOrNull().orEmpty(),
            small = img.get("uri150")?.asString ?: big,
            big = big,
            from = "Discogs",
            kind = discogsKind(o.get("title")?.asString.orEmpty(), various, described, genres, styles),
            composer = writers.joinToString(", "),
            trackTotal = trackTotal,
        )
    }
        .getOrNull()

    /**
     * What kind of record a Discogs release is. A song's home is the first album it came out on (a film's soundtrack
     * counts), else its first single; a collection never. Discogs doesn't call every collection a compilation, so a
     * sampler, a record of many artists that isn't a soundtrack, and a remix record count as collections too
     * ("compilation"). A soundtrack is an album, though Discogs calls it a compilation.
     */
    fun discogsKind(
        title: String,
        various: Boolean,
        described: List<String>,
        genres: List<String>,
        styles: List<String>,
    ): String {
        fun says(w: String) = described.any { it.equals(w, true) }
        val soundtrack =
            styles.any { it.equals("Soundtrack", true) } ||
                genres.any { it.equals("Stage & Screen", true) } ||
                soundtrackTitle.containsMatchIn(title)
        return when {
            soundtrack -> "album"
            says("Compilation") || says("Sampler") || various || remixTitle.containsMatchIn(title) -> "compilation"
            says("Single") || says("Maxi-Single") -> "single"
            says("Album") || says("LP") -> "album"
            // A 7-inch or 12-inch at 45, or an EP, with no word for what it is: a single.
            says("7\"") || says("12\"") || says("10\"") || says("45 RPM") || says("EP") || says("Mini") -> "single"
            else -> ""
        }
    }

    /** The family a band is named for: "The Fureys" is "Furey", "The Corrs" is "Corr". Null for any other name. */
    fun familyName(artist: String): String? =
        Regex("""^the\s+([A-Za-z'’-]{3,})s$""", RegexOption.IGNORE_CASE).matchEntire(artist.trim())?.groupValues?.get(1)

    /** An artist without who is featured: "The Band of Dubs featuring Paul Brady, Mary Black" is "The Band of Dubs". */
    fun withoutFeatured(artist: String): String =
        artist.split(Regex("""\s+(?:feat\.?|ft\.?|featuring)\s+""", RegexOption.IGNORE_CASE)).first().trim().ifBlank {
            artist
        }

    /** Whether a track's name says it is a live recording: "(Live)", "(Recorded Live)", "Live at …", "[Live]". */
    fun isLive(name: String): Boolean = liveMark.containsMatchIn(name)

    private val liveMark =
        Regex(
            """[(\[]\s*(?:recorded\s+)?live\b|\blive\s+(?:at|in|from|version|recording)\b|-\s*live\b""",
            RegexOption.IGNORE_CASE,
        )

    /** The id of the page for all of a Discogs record's versions, or 0. */
    fun discogsMasterId(json: String?): Long = runCatching {
        JsonParser.parseString(json ?: return 0L).asJsonObject.get("master_id")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
    }
        .getOrDefault(0L)

    /** The year on a Discogs page for all of a record's versions, or null. */
    fun discogsYear(json: String?): String? = runCatching {
        JsonParser.parseString(json ?: return null)
            .asJsonObject
            .get("year")
            ?.takeIf { !it.isJsonNull }
            ?.asInt
            ?.takeIf { it > 0 }
            ?.toString()
    }
        .getOrNull()

    private val soundtrackTitle =
        Regex("""\b(soundtrack|motion picture|original score|original cast)\b""", RegexOption.IGNORE_CASE)
    private val remixTitle = Regex("""\bre-?mix(es|ed)?\b""", RegexOption.IGNORE_CASE)

    /**
     * The record a song came out on, from Discogs, with its cover. Searched by artist and song name; bootlegs and test
     * pressings are left out, and a reissue gives way to the first release. An album or single that has the song wins;
     * a compilation or box set is taken only when every release Discogs gives for the song is one, as it is then the
     * song's only release. At most 4 releases are opened. Off the main thread; Discogs allows 25 asks a minute without
     * a key, so [pause] runs between asks.
     */
    fun discogsSong(artist: String, title: String, pause: () -> Unit = {}): Lookup? =
        discogsSong(artist, listOf(title), pause)

    /**
     * The same for a song that goes by more than one name. Each name is searched; at most five records are opened in
     * all; the best by [chooseDiscogs].
     */
    fun discogsSong(artist: String, titles: List<String>, pause: () -> Unit = {}): Lookup? =
        chooseDiscogs(discogsRecords(artist, titles, pause = pause))

    /** Every record opened that holds the song, for [discogsSong]. */
    fun discogsRecords(
        artist: String,
        titles: List<String>,
        told: MutableList<String>? = null,
        pause: () -> Unit = {},
    ): List<Lookup> {
        if (artist.isBlank() || artist == Library.UNKNOWN_ARTIST) return emptyList()
        val names =
            titles
                .map { Library.withoutBrackets(it).trim() }
                .filter { it.isNotBlank() }
                .distinctBy { Library.sortName(it) }
        if (names.isEmpty()) return emptyList()
        val toOpen = ArrayList<Pair<DiscogsFind, String>>()
        for (name in names) {
            val byArtist =
                parseDiscogsSearch(
                    get(
                        "https://api.discogs.com/database/search"
                            .toHttpUrl()
                            .newBuilder()
                            .addQueryParameter("artist", searchName(artist))
                            .addQueryParameter("track", name)
                            .addQueryParameter("type", "release")
                            .addQueryParameter("per_page", "15")
                            .build()
                    )
                )
            pause()
            // Also by the words alone, which finds records of many artists (soundtracks) the artist search leaves out.
            val byWords =
                parseDiscogsSearch(
                    get(
                        "https://api.discogs.com/database/search"
                            .toHttpUrl()
                            .newBuilder()
                            .addQueryParameter("q", searchName(artist) + " " + name)
                            .addQueryParameter("type", "release")
                            .addQueryParameter("per_page", "15")
                            .build()
                    )
                )
            pause()
            // A band named for a family, by the family name too: "Furey" finds Finbar & Eddie Furey's records.
            val byFamily =
                familyName(artist)
                    ?.let { fam ->
                        parseDiscogsSearch(
                                get(
                                    "https://api.discogs.com/database/search"
                                        .toHttpUrl()
                                        .newBuilder()
                                        .addQueryParameter("artist", fam)
                                        .addQueryParameter("track", name)
                                        .addQueryParameter("type", "release")
                                        .addQueryParameter("per_page", "15")
                                        .build()
                                )
                            )
                            .also { pause() }
                    }
                    .orEmpty()
            for (f in pickDiscogsReleases(byArtist + byWords + byFamily, artist)) if (
                toOpen.none { it.first.id == f.id }
            )
                toOpen += f to name
        }
        val opened = ArrayList<Lookup>()
        if (told != null && toOpen.size > 5)
            told +=
                (toOpen.size - 5).toString() +
                    " more not opened: " +
                    toOpen.drop(5).joinToString(", ") { it.first.album + " (" + it.first.year + ")" }
        for ((f, name) in toOpen.take(5)) {
            val json = get(("https://api.discogs.com/releases/" + f.id).toHttpUrl())
            pause()
            // The record holds the song under any of its names.
            var got =
                names
                    .sortedBy { if (it == name) 0 else 1 }
                    .firstNotNullOfOrNull { n ->
                        parseDiscogsRelease(json, n)?.takeIf { it.title.isNotBlank() && sameArtist(it.artist, artist) }
                    }
            // No year on the record: the year of its first release, from Discogs' page for all its versions.
            if (got != null && got.year.isBlank()) {
                val master = discogsMasterId(json)
                if (master > 0) {
                    discogsYear(get(("https://api.discogs.com/masters/" + master).toHttpUrl()))?.let {
                        got = got.copy(year = it)
                    }
                    pause()
                }
            }
            got?.let { opened += it }
            // Every record looked at and what came of it, for the report.
            told?.add(
                f.album +
                    " (" +
                    f.year.ifBlank { "no year" } +
                    "): " +
                    when {
                        json == null -> "didn't answer"
                        got == null -> "song not on it, another artist's, or no picture"
                        // Who the record is credited to, so a record of many artists let through as a soundtrack shows.
                        else ->
                            got.kind.ifBlank { "kind not given" } +
                                ", by " +
                                got.albumArtist.ifBlank { got.artist } +
                                (if (got.genre.isNotBlank()) ", " + got.genre else "")
                    }
            )
        }
        if (told != null && toOpen.isEmpty()) told += "no records found"
        // A record Discogs calls a compilation that Wikipedia calls a studio album is an album. The two oldest such
        // records are asked about, each once.
        val asked =
            opened
                .withIndex()
                .filter { it.value.kind == "compilation" }
                .sortedBy { it.value.year.ifBlank { "9999" } }
                .take(2)
        for ((i, c) in asked) {
            val wiki = runCatching {
                wikiRecords(c.artist + " " + c.album + " album", song = titles.firstOrNull())
            }
                .getOrDefault(emptyList())
            pause()
            val studio = wikiStudio(c, wiki) ?: continue
            opened[i] = c.copy(kind = "album", year = c.year.ifBlank { studio.year })
            told?.add(
                c.album +
                    ": Discogs calls it a compilation, Wikipedia a studio album (" +
                    studio.album +
                    "), so it counts"
            )
        }
        return opened
    }

    /**
     * The Wikipedia page that shows [c], a record Discogs calls a compilation, is a studio album: a studio album by the
     * same artist with the song on it, and the same year or the same name. Names can differ: Discogs' "Fifteen Years
     * On" is Wikipedia's "15 Years On".
     */
    fun wikiStudio(c: Lookup, wiki: List<Lookup>): Lookup? = wiki.firstOrNull { w ->
        w.kind == "studio album" &&
            sameArtist(w.artist, c.artist) &&
            ((w.year.isNotBlank() && w.year == c.year) || same(w.album, c.album))
    }

    /**
     * A sound match on a greatest hits or collection, moved to the record the song first came out on when Discogs knows
     * one. The "Remastered" part comes off the name. Off the main thread.
     */
    fun firstRelease(l: Lookup, fileTitle: String = ""): Lookup {
        // "(From the Soundtrack Album of Sid and Nancy)" and "(2006 Remastered Version)" come off the name.
        val clean =
            l.copy(
                title = Library.withoutFrom(Library.withoutRemaster(l.title)),
                album = Library.withoutSingleMark(l.album),
            )
        if (clean.title.isBlank()) return clean
        // Every find is checked, not only those named like a greatest hits.
        val records = runCatching {
            discogsRecords(l.artist, listOf(clean.title, fileTitle)) { Thread.sleep(1_200) }
        }
            .getOrDefault(emptyList())
        // Discogs turns away anyone without their own key, so the music catalogue says where the song first came out
        // when Discogs gives nothing.
        val first = chooseDiscogs(records) ?: return fromCatalogue(clean)
        // Shazam's own record, as Discogs has it: an album or single there stays (no moving off the right album).
        val own = records.firstOrNull { same(it.album, l.album) }
        if (own != null && own.kind != "compilation")
            return clean.copy(year = clean.year.ifBlank { own.year }, kind = own.kind)
        val ownKind = own?.kind ?: l.kind
        return if (moveTo(first, l.copy(kind = ownKind)))
            clean.copy(
                title = first.title.ifBlank { clean.title },
                album = first.album,
                albumArtist = first.albumArtist.ifBlank { first.artist },
                year = first.year.ifBlank { clean.year },
                trackNo = first.trackNo,
                small = first.small,
                big = first.big,
                kind = first.kind,
                from = l.from + ", first release from Discogs",
            )
        else clean
    }

    /**
     * Where the music catalogue says the song first came out, in place of Shazam's record when that is a different,
     * later one. Its cover from the catalogue too; none rather than the wrong record's.
     */
    private fun fromCatalogue(clean: Lookup): Lookup {
        val found = runCatching { Catalogue.findSongHome(clean.title, clean.artist) }.getOrNull() ?: return clean
        val home = found.home ?: return clean
        if (same(Library.withoutRemaster(home.title), Library.withoutRemaster(clean.album)))
            return clean.copy(year = clean.year.ifBlank { if (home.year > 0) home.year.toString() else "" })
        val shazamYear = clean.year.toIntOrNull()
        if (shazamYear != null && home.year > 0 && shazamYear <= home.year) return clean
        // Its cover from the shops or Wikipedia when they have that record, else the catalogue's own.
        val who = home.artist.ifBlank { clean.artist }
        val cover =
            runCatching { album(who, home.title)?.cover }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: Catalogue.coverUrl(home)
        // The song's place on the record, from the catalogue's own track list for it.
        val place = runCatching {
            Catalogue.songFor(Catalogue.releaseSongs(home.releaseId, patient = false), clean.title)
        }
            .getOrNull()
        // The record's year: this copy's date, else the catalogue's first date for the record as a whole (another copy
        // of it may carry the date), else Wikipedia (or Apple). One no earlier than Shazam's record means this isn't
        // the first release after all.
        val say = mutableListOf<String>()
        say += "Catalogue copy: " + if (home.year > 0) home.year.toString() else "no date"
        val groupYear =
            if (home.year > 0) 0
            else if (home.groupId.isBlank()) {
                say += "Catalogue record: none"
                0
            } else {
                val g = runCatching { Catalogue.groupFacts(home.groupId).firstOut }
                say +=
                    "Catalogue record: " +
                        (g.exceptionOrNull()?.let { "no answer" } ?: g.getOrNull().orEmpty().ifBlank { "no date" })
                Library.year(g.getOrNull().orEmpty())
            }
        val facts =
            if (home.year > 0 || groupYear > 0) "" to 0
            else
                runCatching { albumFacts(who, home.title, clean.title, shazamYear, say) }
                    .getOrElse {
                        say += "stopped: " + it.javaClass.simpleName
                        "" to 0
                    }
        val year =
            when {
                home.year > 0 -> home.year
                groupYear > 0 -> groupYear
                else -> facts.first.toIntOrNull() ?: 0
            }
        if (home.year <= 0 && shazamYear != null && year > 0 && shazamYear <= year) return clean
        return clean.copy(
            // A year nobody knows is left empty: Shazam's was its collection's (1987), not this record's.
            album = home.title,
            albumArtist = home.artist.ifBlank { clean.albumArtist },
            year = if (year > 0) year.toString() else "",
            trackNo = place?.position?.takeIf { it > 0 } ?: facts.second,
            discNo = if ((place?.position ?: 0) > 0) place!!.disc else 0,
            small = cover,
            big = cover,
            kind = if (home === found.single) "single" else "studio album",
            from = clean.from + ", first release from the music catalogue",
            why = "Year: " + say.joinToString(" · "),
        )
    }

    /** Whether [first] (from Discogs) should replace [l]: an album or single, or a collection that came out earlier. */
    fun moveTo(first: Lookup, l: Lookup): Boolean =
        !Covers.same(first.album, l.album) &&
            (first.kind != "compilation" || (first.year.toIntOrNull() ?: 9999) < (l.year.toIntOrNull() ?: 9999))

    /** Which Discogs search finds to open, in order: the artist's own official releases, albums and singles first. */
    fun pickDiscogsReleases(finds: List<DiscogsFind>, artist: String): List<DiscogsFind> {
        // Bootlegs and test pressings out; of the same record, the first year it came out (a reissue later).
        val own =
            finds
                .filter {
                    (sameArtist(it.artist, artist) || Catalogue.isVarious(it.artist)) &&
                        it.formats.none { f -> f.equals("Unofficial Release", true) || f.equals("Test Pressing", true) }
                }
                .sortedBy { it.year.toIntOrNull() ?: 9999 }
                .distinctBy { Library.sortName(it.album) }
        val (comp, rest) = own.partition { it.formats.any { f -> f.equals("Compilation", true) } }
        // In order, each list oldest first: the artist's own albums and singles, the oldest record of many artists (a
        // soundtrack; its song is checked once opened), then the artist's own collections.
        val many = own.filter { Catalogue.isVarious(it.artist) }
        return (rest.filter { it !in many } + many.take(1) + comp.filter { it !in many }).take(4)
    }

    /** An album or single that has the song; failing that, a compilation (the song's only release). */
    // The album the song came out on, failing that its single, failing that the first collection to come out (the
    // soundtrack of 1995 before the greatest hits of 2005); the oldest of each kind.
    fun chooseDiscogs(opened: List<Lookup>): Lookup? =
        opened.minWithOrNull(compareBy({ rank(it.kind) }, { it.year.toIntOrNull() ?: 9999 }))

    // A record whose kind isn't given counts with the singles, so the older one wins. Albums still come first.
    private fun rank(kind: String): Int =
        when (kind) {
            "album" -> 0
            "compilation" -> 3
            else -> 1
        }

    /** A song's genre from Discogs' search (its style, else its genre), for the genre check. Off the main thread. */
    fun discogsGenre(artist: String, title: String): String? {
        if (artist.isBlank() || artist == Library.UNKNOWN_ARTIST) return null
        return parseDiscogsSearch(
                get(
                    "https://api.discogs.com/database/search"
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("artist", artist)
                        .addQueryParameter("track", Library.withoutBrackets(title))
                        .addQueryParameter("type", "release")
                        .addQueryParameter("per_page", "5")
                        .build()
                )
            )
            .firstOrNull { it.genre.isNotBlank() && sameArtist(it.artist, artist) }
            ?.genre
    }

    /** Discogs' best releases for [words], each with its cover and details (three at most, as each is one more ask). */
    fun discogs(words: String, song: String? = null): List<Lookup> {
        val found =
            parseDiscogsSearch(
                get(
                    "https://api.discogs.com/database/search"
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("q", words)
                        .addQueryParameter("type", "release")
                        .addQueryParameter("per_page", "8")
                        .build()
                )
            )
        return found
            .filter { f ->
                f.formats.none { it.equals("Unofficial Release", true) || it.equals("Test Pressing", true) }
            }
            .distinctBy { Library.sortName(it.artist) + "|" + Library.sortName(it.album) }
            .take(3)
            .mapNotNull { f ->
                parseDiscogsRelease(get(("https://api.discogs.com/releases/" + f.id).toHttpUrl()), song)
            }
    }

    /**
     * Songs (or albums) for [words] from Apple, Deezer and Discogs, one of each in turn, the same record only once. Off
     * the main thread.
     */
    fun lookUp(words: String, songs: Boolean, song: String? = null): List<Lookup> {
        // Apple and Deezer find nothing when the words hold a bracketed part.
        val plain = Library.withoutBrackets(words)
        val apple =
            get(
                    "https://itunes.apple.com/search"
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("term", plain)
                        .addQueryParameter("entity", if (songs) "song" else "album")
                        .addQueryParameter("limit", "15")
                        .addQueryParameter("country", "gb")
                        .build()
                )
                .let { parseItunesLookups(it) }
        val deezer =
            get(
                    ("https://api.deezer.com/search" + if (songs) "" else "/album")
                        .toHttpUrl()
                        .newBuilder()
                        .addQueryParameter("q", plain)
                        .addQueryParameter("limit", "15")
                        .build()
                )
                .let { parseDeezerLookups(it) }
        // Discogs in place of Wikipedia, whose pages were seldom the record.
        val dg = runCatching { discogs(words, if (songs) song else null) }.getOrDefault(emptyList())
        val out = ArrayList<Lookup>()
        val seen = HashSet<String>()
        for (i in 0 until maxOf(apple.size, deezer.size, dg.size)) {
            for (x in listOfNotNull(apple.getOrNull(i), deezer.getOrNull(i), dg.getOrNull(i))) {
                val key = Library.sortName(x.artist) + "|" + Library.sortName(x.album) + "|" + Library.sortName(x.title)
                if (seen.add(key)) out += x
            }
        }
        return out
    }

    /**
     * Wikipedia's album and song pages for [words]. Each page's infobox gives the record's name, artist, year, genre
     * and kind (studio, compilation, live, single); its cover is the page's picture. With [song], only pages whose
     * track list has the song are kept, with the track's name and number.
     */
    fun parseWikiRecords(json: String?, song: String? = null, person: String? = null): List<Lookup> = runCatching {
        val pages =
            JsonParser.parseString(json ?: return emptyList())
                .asJsonObject
                .getAsJsonObject("query")
                ?.getAsJsonArray("pages") ?: return emptyList()
        pages
            .map { it.asJsonObject }
            .sortedBy { it.get("index")?.asInt ?: 99 }
            .mapNotNull { o ->
                val text =
                    o.getAsJsonArray("revisions")
                        ?.firstOrNull()
                        ?.asJsonObject
                        ?.getAsJsonObject("slots")
                        ?.getAsJsonObject("main")
                        ?.get("content")
                        ?.asString ?: return@mapNotNull null
                val at =
                    Regex("\\{\\{\\s*Infobox (album|song|single)", RegexOption.IGNORE_CASE).find(text)
                        ?: return@mapNotNull null
                val box = text.substring(at.range.first, minOf(text.length, at.range.first + 4000))
                fun field(k: String) =
                    Regex("\\n\\s*\\|\\s*$k\\s*=\\s*([^\\n]*)", RegexOption.IGNORE_CASE)
                        .find(box)
                        ?.groupValues
                        ?.get(1)
                        ?.trim()
                        .orEmpty()
                val isAlbum = at.groupValues[1].equals("album", true)
                val type = wikiPlain(field("type")).lowercase()
                val fromAlbum = if (isAlbum) "" else wikiPlain(field("album"))
                val kind =
                    when {
                        !isAlbum && fromAlbum.isNotBlank() -> "song page: it is from the album $fromAlbum"
                        !isAlbum -> "single"
                        Regex("compil|greatest|best|hits").containsMatchIn(type) -> "compilation"
                        "live" in type -> "live album"
                        "studio" in type -> "studio album"
                        type.isNotBlank() -> type
                        else -> "album"
                    }
                val name =
                    wikiPlain(field("name")).ifBlank {
                        o.get("title")
                            ?.asString
                            .orEmpty()
                            .replace(Regex("\\s*\\((album|song|single)[^)]*\\)$", RegexOption.IGNORE_CASE), "")
                    }
                // Without a name in brackets after it ("Yazoo (Yaz)", their American name).
                val artist = wikiPlain(field("artist")).replace(Regex("\\s*\\([^)]*\\)$"), "")
                val year = Regex("(1[89]|20)\\d\\d").find(field("released"))?.value.orEmpty()
                val genreRaw = field("genre")
                val genre =
                    Regex("\\[\\[(?:[^|\\]]*\\|)?([^\\]]+)\\]\\]").find(genreRaw)?.groupValues?.get(1)?.trim()
                        ?: wikiPlain(genreRaw)
                            .split(',', '*', '•')
                            .map { it.trim() }
                            .firstOrNull { it.isNotBlank() }
                            .orEmpty()
                // A song page's picture is its single's sleeve: not used when the song is from an album (its album's
                // page has that cover).
                val picture =
                    if (fromAlbum.isNotBlank()) ""
                    else o.getAsJsonObject("original")?.get("source")?.asString?.substringBefore("?").orEmpty()
                var title = ""
                var number = 0
                var album = if (isAlbum) name else wikiPlain(field("album"))
                if (!song.isNullOrBlank()) {
                    val tracks = wikiTracks(text)
                    val want = Library.withoutBrackets(song)
                    val hit =
                        tracks.withIndex().firstOrNull { (_, t) -> same(t.second, want) }
                            ?: tracks.withIndex().firstOrNull { (_, t) ->
                                t.second.length >= 6 &&
                                    (Library.sortName(want).contains(Library.sortName(t.second)) ||
                                        Library.sortName(t.second).contains(Library.sortName(want)))
                            }
                    if (hit != null) {
                        title = hit.value.second
                        number = hit.value.first.takeIf { it > 0 } ?: (hit.index + 1)
                    } else if (!isAlbum && same(name, want)) title = name else return@mapNotNull null
                }
                if (album.isBlank() && isAlbum) album = name
                // The file's artist named on a page credited to someone else: a band's member (the lead singer).
                val named =
                    person
                        ?.takeIf { p ->
                            p.isNotBlank() && !sameArtist(artist, p) && text.contains(p, ignoreCase = true)
                        }
                        .orEmpty()
                Lookup(
                    title,
                    artist,
                    album,
                    artist,
                    year,
                    if (isAlbum) number else 0,
                    0,
                    genre,
                    picture,
                    picture,
                    "Wikipedia",
                    kind = kind,
                    credits = named,
                )
            }
    }
        .getOrDefault(emptyList())

    /**
     * A record's year from the list of records on the artist's own Wikipedia pages (the artist's page, any of the
     * credited names' pages, or their discography): a list line that starts with the record's name, then its year ("*
     * ''Steal Away'', Banshee, 1983", "* Steal Away (1983)"). A name in double quotes is a song, not a record.
     */
    fun wikiListYear(json: String?, artist: String, albums: List<String>): Int? = runCatching {
        wikiListYearOrFail(json, artist, albums)
    }
        .getOrNull()

    /** As [wikiListYear], but a failure is thrown, so it can be shown. */
    fun wikiListYearOrFail(json: String?, artist: String, albums: List<String>): Int? {
        val pages =
            JsonParser.parseString(json ?: return null).asJsonObject.getAsJsonObject("query")?.getAsJsonArray("pages")
                ?: return null
        val who =
            (listOf(artist) + artist.split(Regex("\\s+(?:&|and)\\s+|,\\s*")))
                .map { it.trim() }
                .filter { it.isNotBlank() }
        val wanted = albums.flatMap { listOf(it, Library.withoutBrackets(it)) }.filter { it.isNotBlank() }.distinct()
        return pages
            .map { it.asJsonObject }
            .sortedBy { it.get("index")?.asInt ?: 99 }
            .firstNotNullOfOrNull { o ->
                val title =
                    o.get("title")
                        ?.asString
                        .orEmpty()
                        .replace(Regex("\\s+discography$", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("\\s*\\([^)]*\\)$"), "")
                if (who.none { same(it, title) }) return@firstNotNullOfOrNull null
                val text =
                    o.getAsJsonArray("revisions")
                        ?.firstOrNull()
                        ?.asJsonObject
                        ?.getAsJsonObject("slots")
                        ?.getAsJsonObject("main")
                        ?.get("content")
                        ?.asString ?: return@firstNotNullOfOrNull null
                text
                    .lineSequence()
                    .filter { Regex("^\\s*[*#]").containsMatchIn(it) }
                    .firstNotNullOfOrNull { line ->
                        val plain = wikiPlain(line.replace(Regex("^\\s*[*#:]+\\s*"), ""))
                        if (plain.startsWith("\"") || plain.startsWith("\u201c")) return@firstNotNullOfOrNull null
                        val name =
                            wanted.firstOrNull { w ->
                                plain.length > w.length &&
                                    same(plain.substring(0, w.length), w) &&
                                    plain[w.length] in ",(–—-:" + " " &&
                                    Regex("^\\s*[,(–—:\\-]").containsMatchIn(plain.substring(w.length))
                            } ?: return@firstNotNullOfOrNull null
                        Regex("\\b(1[89]|20)\\d\\d\\b").find(plain.substring(name.length))?.value?.toInt()
                    }
            }
    }

    /** The names of the Wikipedia pages a search gave. */
    fun wikiTitles(json: String?): List<String> = runCatching {
        JsonParser.parseString(json ?: return emptyList())
            .asJsonObject
            .getAsJsonObject("query")
            ?.getAsJsonArray("pages")
            ?.map { it.asJsonObject }
            ?.sortedBy { it.get("index")?.asInt ?: 99 }
            ?.mapNotNull { it.get("title")?.asString }
            .orEmpty()
    }
        .getOrDefault(emptyList())

    /** Wikipedia markup made plain: links to their words, templates and notes out. */
    fun wikiPlain(s: String): String =
        s.replace(Regex("<ref[^>]*/>|<ref[^>]*>.*?</ref>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\[\\[(?:[^|\\]]*\\|)?([^\\]]+)\\]\\]"), "$1")
            .replace(Regex("\\{\\{[^{}]*\\}\\}"), "")
            .replace(Regex("<[^>]+>"), " ")
            .replace("'''", "")
            .replace("''", "")
            .replace(Regex("\\s+"), " ")
            .trim()

    /**
     * A page's track list: (number on the record if it says, else 0, name), from "titleN = Name" or "# "Name"" lines.
     */
    fun wikiTracks(text: String): List<Pair<Int, String>> {
        val numbered =
            Regex("\\|\\s*title(\\d+)\\s*=\\s*((?:\\[\\[[^\\]]*\\]\\]|[^\\n|\\[])+)")
                .findAll(text)
                .map { it.groupValues[1].toInt() to wikiPlain(it.groupValues[2]).trim('"', ' ') }
                .toList()
        if (numbered.isNotEmpty()) return numbered
        return Regex("(?m)^#\\s*\"?(\\[\\[[^\\]]+\\]\\]|[^\"\\n(]+)")
            .findAll(text)
            .map { 0 to wikiPlain(it.groupValues[1]).trim('"', ' ') }
            .filter { it.second.isNotBlank() }
            .toList()
    }

    /** Wikipedia's records for [words] (see parseWikiRecords). Off the main thread. */
    fun wikiRecords(words: String, song: String? = null, person: String? = null): List<Lookup> =
        parseWikiRecords(wikiJson(words), song, person)

    private fun wikiJson(words: String): String? =
        (get(
            "https://en.wikipedia.org/w/api.php"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("action", "query")
                .addQueryParameter("format", "json")
                .addQueryParameter("formatversion", "2")
                .addQueryParameter("generator", "search")
                .addQueryParameter("gsrsearch", words)
                .addQueryParameter("gsrlimit", "6")
                .addQueryParameter("prop", "pageimages|revisions")
                .addQueryParameter("piprop", "original")
                .addQueryParameter("pilicense", "any")
                .addQueryParameter("rvprop", "content")
                .addQueryParameter("rvslots", "main")
                .build()
        ))

    /** A cover's picture. Off the main thread. */
    fun download(url: String): ByteArray? = Smart.download(url)
}
