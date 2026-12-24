// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Every playlist in the person's YouTube Music, and the songs they've liked, read through YouTube's own library service
 * with their permission. YouTube Music's playlists are YouTube playlists, private ones included. Each is then brought
 * in as a KueSounds playlist of the same songs in your own music (Playlists.bringIn).
 */
object YouTubeLists : ListSource {
    override val name = "YouTube Music"
    override val asks =
        "KueSounds asks Google once to read your YouTube playlists. It only reads them; nothing is changed."
    override val signed = 0

    override fun allowed() = Google.canYouTube

    override fun ask(context: Context, then: () -> Unit) = askPermission(then)

    override suspend fun token(): String? = Google.youtubeToken()

    /** Set by the screen: asks Google for permission, then does what follows. */
    var askPermission: (then: () -> Unit) -> Unit = { it() }

    /** Why the last try didn't work, in plain words; empty when it did. */
    override var problem by mutableStateOf("")

    /** One playlist: its id, name and how many videos YouTube says it holds (-1 when it doesn't say). */
    data class Found(val id: String, val name: String, val count: Int)

    /** A refusal from YouTube, in plain words. */
    class Refused(message: String) : Exception(message)

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }
    private const val API = "https://www.googleapis.com/youtube/v3/"

    /** The person's playlists, the liked songs first. Off the main thread. */
    override fun playlists(token: String): List<Found> {
        val out = ArrayList<Found>()
        // Liked: YouTube keeps them as a playlist of its own.
        runCatching {
            val me = get(API + "channels?part=contentDetails&mine=true", token)
            me.getAsJsonArray("items")
                ?.firstOrNull()
                ?.asJsonObject
                ?.getAsJsonObject("contentDetails")
                ?.getAsJsonObject("relatedPlaylists")
                ?.get("likes")
                ?.asString
                ?.takeIf { it.isNotBlank() }
                ?.let { out += Found(it, "Liked songs", -1) }
        }
            .onFailure { if (it is Refused) throw it }
        var page = ""
        do {
            val o =
                get(
                    API +
                        "playlists?part=snippet,contentDetails&mine=true&maxResults=50" +
                        (if (page.isNotEmpty()) "&pageToken=$page" else ""),
                    token,
                )
            o.getAsJsonArray("items")?.forEach { e ->
                val p = e.asJsonObject
                val name = p.getAsJsonObject("snippet")?.get("title")?.asString.orEmpty()
                val count = p.getAsJsonObject("contentDetails")?.get("itemCount")?.asInt ?: -1
                out += Found(p.get("id").asString, name.ifBlank { "Untitled playlist" }, count)
            }
            page = o.get("nextPageToken")?.asString.orEmpty()
        } while (page.isNotEmpty())
        return out
    }

    /** The songs in one playlist, as title and artist to match in your music. Off the main thread. */
    override fun songs(token: String, playlist: String): List<Playlists.Wanted> {
        val out = ArrayList<Playlists.Wanted>()
        var page = ""
        do {
            val o =
                get(
                    API +
                        "playlistItems?part=snippet&maxResults=50&playlistId=" +
                        playlist +
                        (if (page.isNotEmpty()) "&pageToken=$page" else ""),
                    token,
                )
            o.getAsJsonArray("items")?.forEach { e ->
                val s = e.asJsonObject.getAsJsonObject("snippet") ?: return@forEach
                val title = s.get("title")?.asString.orEmpty()
                val channel = s.get("videoOwnerChannelTitle")?.asString.orEmpty()
                PlaylistLinks.wantedFrom(title, channel)?.let { out += it }
            }
            page = o.get("nextPageToken")?.asString.orEmpty()
        } while (page.isNotEmpty())
        return out
    }

    private fun get(url: String, token: String): JsonObject =
        http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build()).execute().use { r ->
            val body = r.body.string()
            if (r.isSuccessful) return JsonParser.parseString(body).asJsonObject
            throw Refused(why(r.code, body))
        }

    /** YouTube's refusal in plain words, with its own reason at the end so it can be looked into. */
    internal fun why(code: Int, body: String): String {
        val err = runCatching { JsonParser.parseString(body).asJsonObject.getAsJsonObject("error") }.getOrNull()
        val reason =
            err?.getAsJsonArray("errors")?.firstOrNull()?.asJsonObject?.get("reason")?.asString
                ?: err?.getAsJsonArray("details")?.firstOrNull()?.asJsonObject?.get("reason")?.asString.orEmpty()
        val said = err?.get("message")?.asString.orEmpty()
        val words =
            when {
                reason == "accessNotConfigured" ||
                    reason == "SERVICE_DISABLED" ||
                    "has not been used" in said ||
                    "is disabled" in said ->
                    "YouTube's library isn't switched on for KueSounds' Google project yet. In Google Cloud, open APIs & Services, then Library, find YouTube Data API v3 and press Enable. Then try again."
                reason == "youtubeSignupRequired" || reason == "channelNotFound" ->
                    "This Google account has no YouTube channel, so YouTube shows no playlists for it."
                reason == "quotaExceeded" || reason == "rateLimitExceeded" ->
                    "YouTube's limit for today has been reached. Try again tomorrow."
                code == 401 -> "Google wants you to say yes again. Tap Allow."
                code == 403 -> "YouTube said no."
                else -> "YouTube couldn't be read (code $code)."
            }
        return words + if (said.isNotEmpty()) "\nYouTube's words: $said" else ""
    }
}
