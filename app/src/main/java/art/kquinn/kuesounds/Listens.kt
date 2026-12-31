// v2026.12.31
package art.kquinn.kuesounds

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.concurrent.Executors
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * What is listened to, sent to the person's own ListenBrainz page if they ask for it: the free, open list of what
 * people play. Only songs, only once half of one (or four minutes) has been heard, and kept until there is internet.
 */
object Listens {
    private const val HOME = "https://api.listenbrainz.org/1/"
    private lateinit var app: Context
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val worker = Executors.newSingleThreadExecutor()

    /** Whose page it is, once the key has been tried; "" before. */
    var name by mutableStateOf("")
        private set

    var said by mutableStateOf("")
        private set

    private fun prefs() = app.getSharedPreferences("listens", Context.MODE_PRIVATE)

    fun init(context: Context) {
        app = context.applicationContext
        name = prefs().getString("name", "").orEmpty()
    }

    var key: String
        get() = prefs().getString("key", "").orEmpty()
        set(v) {
            prefs().edit().putString("key", v.trim()).remove("name").apply()
            name = ""
            said = ""
            if (v.trim().length >= 30) worker.execute { ask() }
        }

    private fun ask() {
        val n =
            runCatching {
                Drive.http.newCall(Request.Builder().url(HOME + "validate-token").header("Authorization", "Token $key").build()).execute().use { r ->
                    JsonParser.parseString(r.body.string()).asJsonObject.let { if (it.get("valid")?.asBoolean == true) it.get("user_name")?.asString else "" }
                }
            }
                .getOrNull()
        main.post {
            if (n == null) said = "ListenBrainz couldn't be reached. It is tried again with the next song."
            else if (n.isEmpty()) said = "ListenBrainz doesn't know that key."
            else {
                said = ""
                name = n
                prefs().edit().putString("name", n).apply()
            }
        }
    }

    private var waiting: Runnable? = null

    /** A song has begun. */
    fun started(id: String) {
        waiting?.let { main.removeCallbacks(it) }
        waiting = null
        if (!::app.isInitialized || key.isEmpty()) return
        val t = Scanner.data.tracks.firstOrNull { it.id == id } ?: return
        val at = System.currentTimeMillis() / 1_000
        waiting = Runnable { if (Playing.currentId == id) heard(t, at) }.also { main.postDelayed(it, enough(t.durationMs)) }
    }

    /** How long a song is heard before it counts: half of it, or four minutes. */
    fun enough(ms: Long): Long = (ms / 2).coerceIn(30_000, 240_000)

    private fun heard(t: Track, at: Long) {
        worker.execute {
            val all = runCatching { JsonParser.parseString(prefs().getString("waiting", "[]")).asJsonArray }.getOrDefault(JsonArray())
            all.add(line(t, at))
            while (all.size() > 500) all.remove(0)
            prefs().edit().putString("waiting", all.toString()).commit()
            if (name.isEmpty()) ask()
            send(all)
        }
    }

    fun line(t: Track, at: Long): JsonObject =
        JsonObject().apply {
            addProperty("listened_at", at)
            add(
                "track_metadata",
                JsonObject().apply {
                    addProperty("artist_name", t.artist)
                    addProperty("track_name", t.title)
                    if (t.album.isNotBlank()) addProperty("release_name", t.album)
                    add("additional_info", JsonObject().apply { addProperty("media_player", "KueSounds"); addProperty("submission_client", "KueSounds"); if (t.durationMs > 0) addProperty("duration_ms", t.durationMs) })
                },
            )
        }

    private fun send(all: JsonArray) {
        val good = JsonArray().apply { for (x in all) if (x.asJsonObject.getAsJsonObject("track_metadata").let { it.get("artist_name").asString.isNotBlank() && it.get("track_name").asString.isNotBlank() }) add(x) }
        if (good.isEmpty) return
        val body = JsonObject().apply { addProperty("listen_type", if (good.size() == 1) "single" else "import"); add("payload", good) }
        val ok =
            runCatching {
                Drive.http.newCall(Request.Builder().url(HOME + "submit-listens").header("Authorization", "Token $key").post(Gson().toJson(body).toRequestBody("application/json".toMediaType())).build()).execute().use { it.isSuccessful }
            }
                .getOrDefault(false)
        if (ok) prefs().edit().remove("waiting").apply()
    }
}
