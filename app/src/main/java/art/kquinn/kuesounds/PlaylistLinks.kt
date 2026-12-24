// v2026.12.24
package art.kquinn.kuesounds

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Playlists brought in from another music service without a file: a list of songs pasted as text, or a playlist's link.
 * Links that can be read with no signing in: Deezer (its open API), Spotify (its embed page), YouTube and YouTube Music
 * (the playlist page), and any page that lists its songs the standard way for search engines (schema.org MusicPlaylist
 * or MusicAlbum, as Apple Music's pages do). Services that keep playlists behind a sign-in say so, and point to a file
 * export instead.
 */
object PlaylistLinks {
    private val http by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /** Read from a link: the playlist's name, its songs, and a line to show when nothing could be read. */
    data class Read(val name: String, val songs: List<Playlists.Wanted>, val why: String = "")

    // Pasted text ----------------------------------------------------------------------------------

    /**
     * A pasted list, one song a line: "Artist - Song", "Song by Artist", "1. Artist – Song", or a table with song and
     * artist columns (pasted from a spreadsheet or a CSV). Numbers, times and empty lines are left out.
     */
    fun fromText(text: String): List<Playlists.Wanted> {
        val body = text.removePrefix("﻿").trim()
        if (body.isEmpty()) return emptyList()
        // A table: its own reading, when its first line names a song column.
        val first = body.lineSequence().first().lowercase()
        if (('\t' in first || ',' in first || ';' in first) && Regex("title|song|track|name").containsMatchIn(first)) {
            val (_, asTable) = Playlists.read("pasted.csv", body)
            if (asTable.isNotEmpty()) return asTable
        }
        return body.lines().mapNotNull { raw -> line(raw) }
    }

    private fun line(raw: String): Playlists.Wanted? {
        var s =
            raw.trim()
                .replace(Regex("^\\d{1,4}\\s*[.)\\-:]\\s+"), "") // "1. ", "12) "
                .replace(Regex("\\s+\\d{1,2}:\\d{2}(:\\d{2})?$"), "") // a time at the end
                .replace(Regex("^[•*\\-–]\\s+"), "")
                .trim()
        if (s.isEmpty() || s.startsWith("#")) return null
        // Tab between the two: song then artist, as most services copy a row.
        if ('\t' in s) {
            val c =
                s.split('\t').map { it.trim() }.filter { it.isNotEmpty() && !Regex("^\\d{1,2}:\\d{2}$").matches(it) }
            if (c.size >= 2) return Playlists.Wanted(c[0], c[1], "")
            s = c.firstOrNull() ?: return null
        }
        Regex("^(.+?)\\s+by\\s+(.+)$", RegexOption.IGNORE_CASE).find(s)?.let {
            return Playlists.Wanted(it.groupValues[1].trim(), it.groupValues[2].trim(), "")
        }
        val parts = s.split(" - ", " – ", " — ", limit = 2)
        return if (parts.size == 2) Playlists.Wanted(parts[1].trim(), parts[0].trim(), "")
        else Playlists.Wanted(s, "", "")
    }

    // Links ----------------------------------------------------------------------------------------

    /** The first web address in [text] (a shared link often comes with words round it). */
    fun linkIn(text: String): String =
        Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')', '"', '\'').orEmpty()

    /** Reads the playlist at [text]'s link. Off the main thread. */
    fun fromLink(text: String): Read {
        val url = linkIn(text)
        if (url.isEmpty())
            return Read(
                "",
                emptyList(),
                "That isn't a link. Copy the playlist's link (Share, then Copy link) and paste it.",
            )
        val host = runCatching { URI(url).host.orEmpty().lowercase() }.getOrDefault("")
        return runCatching {
            when {
                "deezer" in host -> deezer(url)
                "spotify" in host -> spotify(url)
                "youtube" in host || host == "youtu.be" -> youtube(url)
                else -> page(url)
            }
        }
            .getOrElse {
                Read(
                    "",
                    emptyList(),
                    "The link couldn't be opened just now (" +
                        (it.message ?: it.javaClass.simpleName) +
                        "). Check the phone is online and try again.",
                )
            }
            .let { r ->
                if (r.songs.isNotEmpty() || r.why.isNotEmpty()) r else Read(r.name, emptyList(), signedIn(host))
            }
    }

    /** What to say for a service whose playlists can't be read from a link. */
    private fun signedIn(host: String): String {
        val who =
            when {
                "tidal" in host -> "TIDAL"
                "amazon" in host -> "Amazon Music"
                "soundcloud" in host -> "SoundCloud"
                "qobuz" in host -> "Qobuz"
                "pandora" in host -> "Pandora"
                "apple" in host -> "Apple Music"
                else -> "That service"
            }
        return "$who doesn't show its playlist's songs to an app without signing in. Make it a file instead: on https://www.tunemymusic.com pick the service, then choose Export to file, and bring that file in."
    }

    private fun get(url: String): String =
        http
            .newCall(
                Request.Builder()
                    .url(url)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130 Mobile Safari/537.36",
                    )
                    .header("Accept-Language", "en-GB,en")
                    .build()
            )
            .execute()
            .use { r ->
                if (!r.isSuccessful) throw IOException("the service answered " + r.code) else r.body.string()
            }

    // Deezer: its open API, no key.
    private fun deezer(url: String): Read {
        val real =
            if ("page.link" in url || "link.deezer" in url)
                http.newCall(Request.Builder().url(url).build()).execute().use { it.request.url.toString() }
            else url
        val m =
            Regex("/(playlist|album)/(\\d+)").find(real)
                ?: return Read("", emptyList(), "That Deezer link isn't a playlist or an album.")
        val kind = m.groupValues[1]
        val id = m.groupValues[2]
        val head = JsonParser.parseString(get("https://api.deezer.com/$kind/$id")).asJsonObject
        head.getAsJsonObject("error")?.let {
            return Read(
                "",
                emptyList(),
                "Deezer says: " +
                    (it.get("message")?.asString ?: "not found") +
                    ". A private playlist can't be read; make it public first.",
            )
        }
        val name = head.str("title")
        val songs = ArrayList<Playlists.Wanted>()
        var next: String? = "https://api.deezer.com/$kind/$id/tracks?limit=100"
        var pages = 0
        while (next != null && pages < 50) {
            val page = JsonParser.parseString(get(next)).asJsonObject
            songs += deezerTracks(page)
            next = page.get("next")?.takeIf { it.isJsonPrimitive }?.asString
            pages++
        }
        return Read(name, songs)
    }

    /** Deezer's track list answer: data[] with title and artist.name. */
    fun deezerTracks(page: JsonObject): List<Playlists.Wanted> =
        page
            .getAsJsonArray("data")
            ?.mapNotNull { e ->
                val o = e.asJsonObject
                val title = o.str("title")
                if (title.isEmpty()) null
                else Playlists.Wanted(title, o.getAsJsonObject("artist")?.str("name").orEmpty(), "")
            }
            .orEmpty()

    // Spotify: the embed page carries the list (title and artist of each) for anyone, no sign-in.
    private fun spotify(url: String): Read {
        val m =
            Regex("(playlist|album)[/:]([A-Za-z0-9]+)").find(url)
                ?: return Read("", emptyList(), "That Spotify link isn't a playlist or an album.")
        return spotifyEmbed(get("https://open.spotify.com/embed/" + m.groupValues[1] + "/" + m.groupValues[2]))
    }

    /** Spotify's embed page: its __NEXT_DATA__ holds the entity's name and trackList [{title, subtitle}]. */
    fun spotifyEmbed(html: String): Read {
        val json =
            Regex("<script[^>]*id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
                .find(html)
                ?.groupValues
                ?.get(1) ?: return Read("", emptyList())
        val root = JsonParser.parseString(json)
        val list = find(root, "trackList")?.takeIf { it.isJsonArray }?.asJsonArray ?: return Read("", emptyList())
        val entity = findObjectWith(root, "trackList")
        val name = entity?.str("name")?.ifEmpty { entity.str("title") }.orEmpty()
        return Read(
            name,
            list.mapNotNull { e ->
                val o = e.asJsonObject
                val title = o.str("title")
                if (title.isEmpty()) null else Playlists.Wanted(title, o.str("subtitle").split(",").first().trim(), "")
            },
        )
    }

    // YouTube and YouTube Music: the playlist page's ytInitialData.
    private fun youtube(url: String): Read {
        val list =
            Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)
                ?: return Read(
                    "",
                    emptyList(),
                    "That YouTube link isn't a playlist. Open the playlist, Share, Copy link.",
                )
        return youtubePage(get("https://www.youtube.com/playlist?list=$list&hl=en"))
    }

    /**
     * YouTube's playlist page: each playlistVideoRenderer's title and channel. A "Artist - Topic" channel is the artist
     * and the title is the song; else a title written "Artist - Song (Official Video)" is split.
     */
    fun youtubePage(html: String): Read {
        val start = html.indexOf("ytInitialData")
        if (start < 0) return Read("", emptyList())
        val from = html.indexOf('{', start)
        val end = html.indexOf(";</script>", from)
        if (from < 0 || end < 0) return Read("", emptyList())
        val root = JsonParser.parseString(html.substring(from, end))
        val out = ArrayList<Playlists.Wanted>()
        all(root, "playlistVideoRenderer").forEach { v ->
            val o = v.asJsonObject
            wantedFrom(text(o.get("title")), text(o.get("shortBylineText")))?.let { out += it }
        }
        val name =
            find(root, "playlistMetadataRenderer")?.asJsonObject?.str("title")
                ?: find(root, "playlistHeaderRenderer")?.asJsonObject?.get("title")?.let { text(it) }.orEmpty()
        return Read(name, out)
    }

    /**
     * A song from a YouTube video's title and channel: a "Artist - Topic" channel is the artist and the title is the
     * song; else a title written "Artist - Song (Official Video)" is split. Null for a deleted or private video.
     */
    fun wantedFrom(title: String, channel: String): Playlists.Wanted? {
        if (title.isEmpty() || title == "Deleted video" || title == "Private video") return null
        return when {
            channel.endsWith(" - Topic") -> Playlists.Wanted(clean(title), channel.removeSuffix(" - Topic"), "")
            title.contains(" - ") ->
                title.split(" - ", limit = 2).let { Playlists.Wanted(clean(it[1]), it[0].trim(), "") }
            else -> Playlists.Wanted(clean(title), channel.removeSuffix("VEVO").trim(), "")
        }
    }

    /** A video's title without "(Official Video)", "[Lyrics]" and the like. */
    private fun clean(t: String): String =
        t.replace(
                Regex(
                    "\\s*[\\[(][^\\])]*(official|video|audio|lyric|visuali[sz]er|hd|4k|remaster)[^\\])]*[\\])]",
                    RegexOption.IGNORE_CASE,
                ),
                "",
            )
            .trim()
            .ifEmpty { t }

    // Any other page: the songs it lists for search engines (schema.org), as Apple Music's pages do.
    private fun page(url: String): Read = schemaPage(get(url))

    /** A page's schema.org MusicPlaylist or MusicAlbum: its name and each track's name and byArtist. */
    fun schemaPage(html: String): Read {
        for (m in
            Regex("<script[^>]*application/ld\\+json[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL).findAll(html)) {
            val root = runCatching { JsonParser.parseString(m.groupValues[1].trim()) }.getOrNull() ?: continue
            val things =
                if (root.isJsonArray) root.asJsonArray.toList()
                else listOf(root) + (root.asJsonObject.getAsJsonArray("@graph")?.toList().orEmpty())
            for (t in things) {
                if (!t.isJsonObject) continue
                val o = t.asJsonObject
                val type =
                    o.get("@type")
                        ?.let { if (it.isJsonArray) it.asJsonArray.joinToString { x -> x.asString } else it.asString }
                        .orEmpty()
                if ("MusicPlaylist" !in type && "MusicAlbum" !in type) continue
                val tracks =
                    o.get("track")
                        ?.let { tr ->
                            when {
                                tr.isJsonArray -> tr.asJsonArray.toList()
                                tr.isJsonObject && tr.asJsonObject.has("itemListElement") ->
                                    tr.asJsonObject.getAsJsonArray("itemListElement").map { e ->
                                        e.asJsonObject.get("item") ?: e
                                    }
                                else -> emptyList()
                            }
                        }
                        .orEmpty()
                val albumArtist = artistOf(o.get("byArtist"))
                val songs = tracks.mapNotNull { e ->
                    val x = e.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    val name = x.str("name")
                    if (name.isEmpty()) null
                    else Playlists.Wanted(name, artistOf(x.get("byArtist")).ifEmpty { albumArtist }, "")
                }
                if (songs.isNotEmpty()) return Read(o.str("name"), songs)
            }
        }
        return Read("", emptyList())
    }

    private fun artistOf(e: JsonElement?): String =
        when {
            e == null || e.isJsonNull -> ""
            e.isJsonArray -> e.asJsonArray.firstOrNull()?.let { artistOf(it) }.orEmpty()
            e.isJsonObject -> e.asJsonObject.str("name")
            e.isJsonPrimitive -> e.asString
            else -> ""
        }

    // JSON helpers ---------------------------------------------------------------------------------

    private fun JsonObject.str(k: String): String = get(k)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()

    /** YouTube's text: {"runs":[{"text":...}]} or {"simpleText":...}. */
    private fun text(e: JsonElement?): String {
        val o = e?.takeIf { it.isJsonObject }?.asJsonObject ?: return ""
        o.get("simpleText")
            ?.takeIf { it.isJsonPrimitive }
            ?.let {
                return it.asString.trim()
            }
        return o.getAsJsonArray("runs")?.joinToString("") { r -> r.asJsonObject.str("text") }?.trim().orEmpty()
    }

    /** The first value named [key] anywhere in [e]. */
    private fun find(e: JsonElement, key: String): JsonElement? {
        if (e.isJsonObject) {
            val o = e.asJsonObject
            o.get(key)?.let {
                return it
            }
            for ((_, v) in o.entrySet()) find(v, key)?.let {
                return it
            }
        } else if (e.isJsonArray)
            for (v in e.asJsonArray) find(v, key)?.let {
                return it
            }
        return null
    }

    /** The first object anywhere in [e] that holds [key]. */
    private fun findObjectWith(e: JsonElement, key: String): JsonObject? {
        if (e.isJsonObject) {
            val o = e.asJsonObject
            if (o.has(key)) return o
            for ((_, v) in o.entrySet()) findObjectWith(v, key)?.let {
                return it
            }
        } else if (e.isJsonArray)
            for (v in e.asJsonArray) findObjectWith(v, key)?.let {
                return it
            }
        return null
    }

    /** Every value named [key] in [e], in order. */
    private fun all(e: JsonElement, key: String, out: MutableList<JsonElement> = ArrayList()): List<JsonElement> {
        if (e.isJsonObject) {
            for ((k, v) in e.asJsonObject.entrySet()) if (k == key) out += v else all(v, key, out)
        } else if (e.isJsonArray) for (v in e.asJsonArray) all(v, key, out)
        return out
    }
}
