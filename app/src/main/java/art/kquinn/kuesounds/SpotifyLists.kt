// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import okhttp3.FormBody
import okhttp3.Request

/** A music service whose playlists can be brought in all at once: YouTube Music and Spotify share one screen. */
interface ListSource {
    val name: String
    /** One line saying what saying yes lets KueSounds do. */
    val asks: String
    var problem: String
    /** Goes up when the person comes back having said yes. */
    val signed: Int

    fun allowed(): Boolean

    fun ask(context: Context, then: () -> Unit)

    /** A pass to read with, or null when they must say yes (again). */
    suspend fun token(): String?

    fun playlists(token: String): List<YouTubeLists.Found>

    fun songs(token: String, playlist: String): List<Playlists.Wanted>
}

/**
 * Spotify's playlists. Signed in to on Spotify's own page with the person's own Client ID, as in Settings; it only
 * reads. The pass is kept on this phone and renewed by itself.
 */
object SpotifyLists : ListSource {
    override val name = "Spotify"
    override val asks =
        "Spotify asks you once to say yes. KueSounds only reads your playlists and liked songs; nothing is changed."
    override var problem by mutableStateOf("")
    override var signed by mutableIntStateOf(0)
        private set

    private const val LIKED = "liked"
    private const val API = "https://api.spotify.com/v1/"
    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
    }

    private fun prefs() = app.getSharedPreferences("spotify-lists", Context.MODE_PRIVATE)

    override fun allowed(): Boolean =
        ::app.isInitialized &&
            !prefs().getString("refresh", "").isNullOrEmpty() &&
            prefs().getString("client", "") == SpotifyLink.clientId()

    private fun code64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    /** Opens Spotify's sign-in page; coming back is [finish]. */
    override fun ask(context: Context, then: () -> Unit) {
        val client = SpotifyLink.clientId()
        if (client.isEmpty()) {
            problem = "Put your Spotify Client ID in first: Settings, Accounts and sources, Spotify."
            return
        }
        problem = ""
        val rnd = { n: Int -> code64(ByteArray(n).also { SecureRandom().nextBytes(it) }) }
        val verifier = rnd(48)
        val state = rnd(12)
        prefs().edit().putString("verifier", verifier).putString("state", state).putString("asking", client).apply()
        val url =
            Uri.parse("https://accounts.spotify.com/authorize")
                .buildUpon()
                .appendQueryParameter("client_id", client)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("redirect_uri", SpotifyLink.REDIRECT)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter(
                    "code_challenge",
                    code64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))),
                )
                .appendQueryParameter("state", state)
                .appendQueryParameter("scope", "playlist-read-private playlist-read-collaborative user-library-read")
                .build()
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { problem = "Spotify's page didn't open: " + (it.message ?: "") }
    }

    fun isReturn(uri: Uri?): Boolean = uri?.scheme == "kuesounds" && uri.host == "spotify"

    /** Back from Spotify's page: swaps what it gave for a pass. Off the main thread. */
    fun finish(uri: Uri) {
        val p = prefs()
        // Only the answer to our own question is taken.
        if (p.getString("state", "").isNullOrEmpty() || uri.getQueryParameter("state") != p.getString("state", ""))
            return
        val verifier = p.getString("verifier", "").orEmpty()
        val client = p.getString("asking", "").orEmpty()
        p.edit().remove("state").remove("verifier").apply()
        val code = uri.getQueryParameter("code")
        if (code == null) {
            problem =
                if (uri.getQueryParameter("error") == "access_denied")
                    "Spotify wasn't given the yes. Tap Allow to try again."
                else "Spotify's sign-in didn't finish: " + uri.getQueryParameter("error").orEmpty()
            return
        }
        runCatching {
            pass(
                client,
                "grant_type" to "authorization_code",
                "code" to code,
                "redirect_uri" to SpotifyLink.REDIRECT,
                "client_id" to client,
                "code_verifier" to verifier,
            )
        }
            .onSuccess {
                problem = ""
                signed++
            }
            .onFailure { problem = it.message ?: "Spotify's sign-in didn't finish." }
    }

    private fun pass(client: String, vararg f: Pair<String, String>): String {
        val form = FormBody.Builder().apply { f.forEach { add(it.first, it.second) } }.build()
        Drive.http
            .newCall(Request.Builder().url("https://accounts.spotify.com/api/token").post(form).build())
            .execute()
            .use { r ->
                val body = r.body.string()
                val o = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
                if (!r.isSuccessful || o == null) {
                    val said = o?.get("error_description")?.asString.orEmpty()
                    // A pass Spotify no longer takes: they say yes again.
                    if (o?.get("error")?.asString == "invalid_grant")
                        prefs().edit().remove("refresh").remove("pass").apply()
                    throw YouTubeLists.Refused(
                        "Spotify's sign-in didn't go through." +
                            if (said.isNotEmpty()) "\nSpotify's words: $said" else ""
                    )
                }
                val pass = o.get("access_token").asString
                prefs()
                    .edit()
                    .putString("pass", pass)
                    .putString("client", client)
                    .putLong(
                        "until",
                        System.currentTimeMillis() + (o.get("expires_in")?.asLong ?: 3600L) * 1000 - 60_000,
                    )
                    .apply { o.get("refresh_token")?.asString?.let { putString("refresh", it) } }
                    .apply()
                return pass
            }
    }

    override suspend fun token(): String? =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (!allowed()) return@withContext null
            val p = prefs()
            p.getString("pass", "")?.takeIf { it.isNotEmpty() && p.getLong("until", 0) > System.currentTimeMillis() }
                ?: runCatching {
                    pass(
                        SpotifyLink.clientId(),
                        "grant_type" to "refresh_token",
                        "refresh_token" to p.getString("refresh", "").orEmpty(),
                        "client_id" to SpotifyLink.clientId(),
                    )
                }
                    .getOrNull()
        }

    override fun playlists(token: String): List<YouTubeLists.Found> {
        val liked = get(API + "me/tracks?limit=1", token).get("total")?.asInt ?: -1
        val out = arrayListOf(YouTubeLists.Found(LIKED, "Liked songs", liked))
        each(API + "me/playlists?limit=50", token) { o -> found(o)?.let { out += it } }
        return out
    }

    override fun songs(token: String, playlist: String): List<Playlists.Wanted> {
        val out = ArrayList<Playlists.Wanted>()
        each(API + (if (playlist == LIKED) "me/tracks" else "playlists/$playlist/items") + "?limit=50", token) { o ->
            wanted(o)?.let { out += it }
        }
        return out
    }

    /** One playlist from Spotify's list of them. */
    internal fun found(o: JsonObject): YouTubeLists.Found? {
        val id = o.text("id") ?: return null
        // How many are in it: "items" since February 2026, "tracks" before.
        val held =
            listOf("items", "tracks").firstNotNullOfOrNull { k ->
                o.get(k)?.takeIf { it.isJsonObject }?.asJsonObject?.get("total")?.asInt
            }
        return YouTubeLists.Found(id, o.text("name")?.ifBlank { null } ?: "Untitled playlist", held ?: -1)
    }

    /** One song from a playlist or the liked songs; null for a podcast episode or one Spotify has taken down. */
    internal fun wanted(o: JsonObject): Playlists.Wanted? {
        val t =
            listOf("item", "track").firstNotNullOfOrNull { k -> o.get(k)?.takeIf { it.isJsonObject }?.asJsonObject }
                ?: return null
        if (t.text("type") == "episode") return null
        val title = t.text("name")?.ifBlank { null } ?: return null
        val artist =
            t.get("artists")
                ?.takeIf { it.isJsonArray }
                ?.asJsonArray
                ?.firstOrNull()
                ?.takeIf { it.isJsonObject }
                ?.asJsonObject
                ?.text("name")
                .orEmpty()
        return Playlists.Wanted(title, artist, "")
    }

    private fun JsonObject.text(k: String): String? = get(k)?.takeIf { it.isJsonPrimitive }?.asString

    /** Every entry over all the pages. */
    private fun each(first: String, token: String, use: (JsonObject) -> Unit) {
        var url: String? = first
        while (url != null) {
            val o = get(url, token)
            o.get("items")
                ?.takeIf { it.isJsonArray }
                ?.asJsonArray
                ?.forEach { if (it.isJsonObject) use(it.asJsonObject) }
            url = o.text("next")?.takeIf { it.startsWith(API) }
        }
    }

    private fun get(url: String, token: String): JsonObject {
        repeat(3) { turn ->
            Drive.http
                .newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build())
                .execute()
                .use { r ->
                    val body = r.body.string()
                    if (r.isSuccessful) return JsonParser.parseString(body).asJsonObject
                    // Asked too fast: waits as long as Spotify says, if that is short.
                    val wait = r.header("Retry-After")?.toLongOrNull() ?: 2
                    if (r.code != 429 || turn == 2 || wait > 20) throw YouTubeLists.Refused(why(r.code, body))
                    Thread.sleep((wait + 1) * 1000)
                }
        }
        throw YouTubeLists.Refused(why(429, ""))
    }

    /** Spotify's refusal in plain words, with its own at the end. */
    internal fun why(code: Int, body: String): String {
        val said =
            runCatching { JsonParser.parseString(body).asJsonObject.getAsJsonObject("error").get("message").asString }
                .getOrNull() ?: body.take(160)
        val words =
            when (code) {
                401 -> "Spotify wants you to say yes again. Tap Allow."
                403 ->
                    "Spotify said no. The Client ID's owner needs Spotify Premium, and this Spotify account must be on its list under User Management."
                404 -> "Spotify doesn't share this one."
                429 -> "Spotify's limit has been reached. Try again later."
                else -> "Spotify couldn't be read (code $code)."
            }
        return words + if (said.isNotBlank()) "\nSpotify's words: $said" else ""
    }
}
