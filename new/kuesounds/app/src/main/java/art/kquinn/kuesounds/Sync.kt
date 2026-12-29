// v2026.12.29
package art.kquinn.kuesounds

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * The person's own changes (favourites, playlists, radio stations, podcasts followed and where each got to, books'
 * places and bookmarks, and what is downloaded on each device), kept on the phone and in one file of KueSounds' own in
 * the music Drive, "KueSounds data.json". A change made with no internet is kept on the phone and sent to the Drive as
 * soon as the phone is back online, and a change made on another device comes the other way. When both sides changed
 * the same thing, the later change wins.
 */
object Sync {
    const val FILE_NAME = "KueSounds data.json"

    /** One remembered choice: its value ("" for taken away) and when it was made. */
    data class Entry(val value: String, val at: Long)

    var entries by mutableStateOf<Map<String, Entry>>(emptyMap())
        private set

    /** When the Drive last agreed with the phone; 0 when never. */
    var syncedAt by mutableStateOf(0L)
        private set

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var soon: Job? = null
    private val gson = Gson()

    private fun localFile(context: Context = app) = File(context.filesDir, "changes.json")

    private fun prefs() = app.getSharedPreferences("sync", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        entries = read(runCatching { localFile().readText() }.getOrDefault(""))
        syncedAt = prefs().getLong("syncedAt", 0)
        // Back online: send what was changed while offline.
        context
            .getSystemService(ConnectivityManager::class.java)
            ?.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = later(2000)
                }
            )
    }

    /** What is remembered, only to be read: nothing is kept in step until [init]. On the main thread, as that is. */
    fun look(context: Context) {
        if (::app.isInitialized || entries.isNotEmpty()) return
        entries = read(runCatching { localFile(context).readText() }.getOrDefault(""))
    }

    /** The file as it was read may hold blanks, whatever the type says. */
    @Suppress("SENSELESS_COMPARISON")
    fun read(json: String): Map<String, Entry> = runCatching {
        gson.fromJson<Map<String, Entry>>(json, object : TypeToken<Map<String, Entry>>() {}.type)
    }
        .getOrNull()
        ?.filterValues { it != null && it.value != null }
        .orEmpty()

    /** Brings two sets of changes together: for each item, the later change wins. */
    fun merge(a: Map<String, Entry>, b: Map<String, Entry>): Map<String, Entry> {
        val out = HashMap(a)
        for ((k, v) in b) {
            val mine = out[k]
            if (mine == null || v.at > mine.at) out[k] = v
        }
        return out
    }

    private fun set(key: String, value: String) {
        entries = entries + (key to Entry(value, System.currentTimeMillis()))
        runCatching { localFile().writeText(gson.toJson(entries)) }
        later(3000)
    }

    /** Any remembered choice by its name ("" or null when there is none). */
    fun get(key: String): String? = entries[key]?.value?.takeIf { it.isNotEmpty() }

    /** Remembers a choice, here and (in a moment) in the Drive. */
    fun put(key: String, value: String) {
        if (!::app.isInitialized) return
        if ((entries[key]?.value ?: "") == value) return
        set(key, value)
        // A new favourite, or a song added to a playlist kept on the phone, is saved to the phone too.
        if (key.startsWith("fav:") || key.startsWith("pl:")) runCatching { Offline.changed(key) }
    }

    /** Remembers several choices as one: the file is written once, so a whole show's episodes take a moment. */
    fun putAll(values: Map<String, String>) {
        if (!::app.isInitialized) return
        val now = System.currentTimeMillis()
        val changed = values.filter { (k, v) -> (entries[k]?.value ?: "") != v }
        if (changed.isEmpty()) return
        entries = entries + changed.mapValues { Entry(it.value, now) }
        runCatching { localFile().writeText(gson.toJson(entries)) }
        later(3000)
    }

    // Favourites ------------------------------------------------------------------------------

    fun isFavourite(id: String): Boolean = entries["fav:$id"]?.value == "1"

    fun flipFavourite(id: String) = set("fav:$id", if (isFavourite(id)) "" else "1")

    /** A song's stars, 0 (none) to 5, kept in step across devices. */
    fun rating(id: String): Int = get("rate:$id")?.toIntOrNull()?.coerceIn(0, 5) ?: 0

    fun rate(id: String, stars: Int) = set("rate:$id", if (stars <= 0) "" else stars.coerceAtMost(5).toString())

    /** Queues kept by name (songs, episodes and books, in order), kept in step across devices. */
    fun queueNames(): List<String> =
        entries
            .filter { it.key.startsWith("queue:") && it.value.value.isNotEmpty() }
            .keys
            .map { it.removePrefix("queue:") }
            .sorted()

    fun queueIds(name: String): List<String> = get("queue:$name")?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    fun keepQueue(name: String, ids: List<String>) = set("queue:" + name.trim(), ids.joinToString("\n"))

    fun forgetQueue(name: String) = set("queue:$name", "")

    fun favouriteIds(): Set<String> =
        entries
            .filter { it.key.startsWith("fav:") && it.value.value == "1" }
            .keys
            .map { it.removePrefix("fav:") }
            .toSet()

    // With the Drive --------------------------------------------------------------------------

    /** Syncs in a moment, so several quick changes go together. */
    fun later(wait: Long) {
        if (!::app.isInitialized) return
        soon?.cancel()
        soon = scope.launch {
            delay(wait)
            runCatching { now() }
                .onFailure { Scanner.note("sync didn't finish: " + it.javaClass.simpleName + " " + it.message) }
        }
    }

    /**
     * Fetches the Drive's copy, brings the two together, and sends the result back when it differs. Google can refuse a
     * pass the phone still counts as good: the refused pass is dropped and the sync tried once more with a new one.
     */
    suspend fun now() = lock.withLock {
        try {
            once()
        } catch (e: Drive.SignedOut) {
            once()
        }
    }

    private suspend fun once() {
        if (!Net.online(app)) return
        val token = Google.token() ?: return
        var id = prefs().getString("fileId", null)
        if (id == null) id = find(token)
        val remote = id?.let { download(it, token) }
        if (id != null && remote == null) {
            // The Drive's file has gone: make a new one.
            prefs().edit().remove("fileId").apply()
            id = null
        }
        val theirs = read(remote.orEmpty())
        val merged = merge(entries, theirs)
        if (merged != entries) {
            entries = merged
            localFile().writeText(gson.toJson(entries))
        }
        if (id == null) {
            id = create(gson.toJson(merged), token)
            prefs().edit().putString("fileId", id).apply()
        } else if (merged != theirs) {
            upload(id, gson.toJson(merged), token)
        }
        syncedAt = System.currentTimeMillis()
        prefs().edit().putLong("syncedAt", syncedAt).apply()
        // Downloads asked for on another device, started here.
        runCatching { KeepUp.catchUp(app) }
    }

    private fun find(token: String): String? {
        val url =
            Drive.API +
                "?q=" +
                URLEncoder.encode("name = '$FILE_NAME' and trashed = false", "UTF-8") +
                "&fields=files(id)&spaces=drive"
        Drive.http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build()).execute().use {
            r ->
            if (r.code == 401) {
                Google.forget()
                throw Drive.SignedOut()
            }
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to finding the data file")
            return Drive.parsePage(r.body.string()).files.firstOrNull()?.id?.also {
                prefs().edit().putString("fileId", it).apply()
            }
        }
    }

    private fun download(id: String, token: String): String? {
        Drive.http
            .newCall(Request.Builder().url(Drive.mediaUrl(id)).header("Authorization", "Bearer $token").build())
            .execute()
            .use { r ->
                if (r.code == 404) return null
                if (r.code == 401) {
                    Google.forget()
                    throw Drive.SignedOut()
                }
                if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to reading the data file")
                return r.body.string()
            }
    }

    private fun upload(id: String, json: String, token: String) {
        val request =
            Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files/$id?uploadType=media")
                .header("Authorization", "Bearer $token")
                .patch(json.toRequestBody("application/json".toMediaType()))
                .build()
        Drive.http.newCall(request).execute().use { r ->
            if (r.code == 401) {
                Google.forget()
                throw Drive.SignedOut()
            }
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to saving the data file")
        }
    }

    private fun create(json: String, token: String): String {
        val boundary = "kuesounds" + System.nanoTime()
        val body =
            "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" +
                "{\"name\":\"$FILE_NAME\",\"mimeType\":\"application/json\"}\r\n" +
                "--$boundary\r\nContent-Type: application/json\r\n\r\n" +
                json +
                "\r\n--$boundary--"
        val request =
            Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody("multipart/related; boundary=$boundary".toMediaType()))
                .build()
        Drive.http.newCall(request).execute().use { r ->
            if (r.code == 401) {
                Google.forget()
                throw Drive.SignedOut()
            }
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to making the data file")
            return JsonParser.parseString(r.body.string()).asJsonObject.get("id").asString
        }
    }
}
