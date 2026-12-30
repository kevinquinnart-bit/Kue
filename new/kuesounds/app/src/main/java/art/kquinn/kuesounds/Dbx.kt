// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dropbox.core.DbxRequestConfig
import com.dropbox.core.android.Auth
import com.dropbox.core.oauth.DbxCredential
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * Dropbox accounts. Signing in goes through Dropbox's own app or web page with KueSounds' app key; the pass that comes
 * back is kept on the phone and renewed by itself. Each account is used for the parts ticked for it (Music, Books,
 * Podcasts), read only.
 *
 * Its files are given ids of their own ("dbx:" and Dropbox's id) and stand in for Drive files everywhere: the Drive
 * layer hands any "dbx:" id to here. To play one, the player asks for a short-lived link (see [PlaybackService]).
 */
object Dbx {
    /** KueSounds' Dropbox app key. Not a secret. */
    const val KEY = "jc03o5w87j02ria"

    /** The place a file is played from before its short-lived link is fetched; the player swaps it for the link. */
    const val PLAY_HOST = "kuesounds-dropbox.invalid"

    data class Account(val id: String, val label: String, val credential: String, val parts: Set<String> = emptySet())

    private lateinit var app: Context
    private val gson = Gson()
    private val config by lazy { DbxRequestConfig.newBuilder("KueSounds/1.0").build() }

    var changes by mutableIntStateOf(0)

    /** Why adding an account last failed, in plain words; empty when it didn't. */
    var problem by mutableStateOf("")

    /** True between sending someone to Dropbox and their coming back. */
    var waiting = false
        private set

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
    }

    private fun prefs() = app.getSharedPreferences("dropbox", Context.MODE_PRIVATE)

    fun accounts(): List<Account> =
        if (!::app.isInitialized) emptyList()
        else
            runCatching {
                    gson
                        .fromJson<List<Account>>(
                            prefs().getString("accounts", "[]"),
                            object : TypeToken<List<Account>>() {}.type,
                        )
                        .map { @Suppress("USELESS_ELVIS") it.copy(parts = it.parts ?: emptySet()) }
                }
                .getOrDefault(emptyList())

    private fun keep(list: List<Account>) {
        prefs().edit().putString("accounts", gson.toJson(list)).apply()
        changes++
    }

    fun accountsFor(part: String): List<Account> = accounts().filter { part in it.parts }

    fun setParts(id: String, parts: Set<String>) =
        keep(accounts().map { if (it.id == id) it.copy(parts = parts) else it })

    fun remove(id: String) {
        keep(accounts().filter { it.id != id })
        forgetFiles(id)
    }

    // Signing in ------------------------------------------------------------------------------------------------

    /** Sends the person to Dropbox to sign in and say yes; they come back to KueSounds afterwards. */
    fun start(context: Context) {
        problem = ""
        waiting = true
        runCatching {
            Auth.startOAuth2PKCE(
                context,
                KEY,
                config,
                null,
                listOf("account_info.read", "files.metadata.read", "files.content.read"),
                null,
            )
        }
            .onFailure {
                waiting = false
                problem = "Dropbox's sign-in didn't open: " + (it.message ?: "")
            }
    }

    /** On coming back from Dropbox: keeps the account when the sign-in went through. Off the main thread. */
    fun finish() {
        if (!waiting) return
        waiting = false
        val cred =
            Auth.getDbxCredential()
                ?: run {
                    problem = "Dropbox sign-in wasn't finished."
                    return
                }
        val text = DbxCredential.Writer.writeToString(cred)
        // Who it is, for its name in the list.
        val me = runCatching {
            val o = call("https://api.dropboxapi.com/2/users/get_current_account", "null", cred.accessToken)
            o.getAsJsonObject("name")?.get("display_name")?.asString.orEmpty() to
                (o.get("email")?.asString.orEmpty()) to
                o.get("account_id")?.asString.orEmpty()
        }
            .getOrNull()
        val id = me?.second?.ifEmpty { null } ?: hash(cred.accessToken).take(12)
        val label = me?.first?.second?.ifEmpty { null } ?: me?.first?.first?.ifEmpty { null } ?: "Dropbox"
        keep(accounts().filter { it.id != id } + Account(id, label, text))
        Scanner.note("dropbox account added: $label")
    }

    /** A current pass for [a], renewed when it has run out (or nearly). */
    private fun tokenOf(a: Account): String {
        val cred = DbxCredential.Reader.readFully(a.credential)
        if (cred.expiresAt == null || cred.expiresAt > System.currentTimeMillis() + 60_000) return cred.accessToken
        val fresh = cred.refresh(config)
        val renewed = DbxCredential(fresh.accessToken, fresh.expiresAt, cred.refreshToken, cred.appKey)
        keep(
            accounts().map {
                if (it.id == a.id) it.copy(credential = DbxCredential.Writer.writeToString(renewed)) else it
            }
        )
        return renewed.accessToken
    }

    private fun call(url: String, body: String, token: String): JsonObject {
        val req =
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
        Drive.http.newCall(req).execute().use { r ->
            val text = r.body.string()
            if (r.code == 401) throw IOException("Dropbox wants signing in again")
            if (!r.isSuccessful) throw IOException("Dropbox answered " + r.code + ": " + text.take(200))
            return JsonParser.parseString(text).asJsonObject
        }
    }

    // Which account each file found belongs to, by its id, kept on the phone.

    private data class Where(val account: String, val path: String, val part: String)

    private val files: MutableMap<String, Where> by lazy {
        runCatching {
            val f = File(app.filesDir, "dropbox-files.json")
            if (f.exists())
                gson.fromJson<MutableMap<String, Where>>(
                    f.readText(),
                    object : TypeToken<MutableMap<String, Where>>() {}.type,
                )
            else null
        }
            .getOrNull() ?: HashMap()
    }

    private fun saveFiles() = runCatching { File(app.filesDir, "dropbox-files.json").writeText(gson.toJson(files)) }

    private fun forgetFiles(account: String, part: String? = null) =
        synchronized(files) {
            files.entries.removeAll { it.value.account == account && (part == null || it.value.part == part) }
            saveFiles()
        }

    fun forgetPart(account: String, part: String) = forgetFiles(account, part)

    fun isDbx(id: String) = id.startsWith("dbx:")

    /** The name of the account file [id] is in. */
    fun labelOf(id: String): String? = accountOf(id)?.label

    private fun accountOf(id: String): Account? =
        synchronized(files) { files[id] }?.let { w -> accounts().firstOrNull { it.id == w.account } }

    /**
     * Where the player is pointed for file [id]; it swaps this for a short-lived link when it plays (see [linkFor]).
     */
    fun playUrl(id: String): String = "https://$PLAY_HOST/" + id.removePrefix("dbx:")

    // Short-lived links to play from, kept for three hours (Dropbox's last four).
    private val links = HashMap<String, Pair<String, Long>>()

    /** A link the file [id] can be played straight from, for a few hours. Off the main thread. */
    fun linkFor(id: String): String {
        synchronized(links) {
            links[id]
                ?.takeIf { it.second > System.currentTimeMillis() }
                ?.let {
                    return it.first
                }
        }
        val a = accountOf(id) ?: throw IOException("that Dropbox file isn't known any more")
        val o =
            call(
                "https://api.dropboxapi.com/2/files/get_temporary_link",
                gson.toJson(mapOf("path" to "id:" + id.removePrefix("dbx:"))),
                tokenOf(a),
            )
        val link = o.get("link").asString
        synchronized(links) { links[id] = link to System.currentTimeMillis() + 3 * 3_600_000L }
        return link
    }

    // Reading ---------------------------------------------------------------------------------------------------

    private fun get(id: String, range: String? = null): Response {
        val req = Request.Builder().url(linkFor(id)).apply { if (range != null) header("Range", range) }.build()
        val r = Drive.http.newCall(req).execute()
        if (!r.isSuccessful) {
            val c = r.code
            r.close()
            throw IOException("Dropbox answered $c")
        }
        return r
    }

    fun readRange(id: String, from: Long, to: Long): ByteArray =
        get(id, "bytes=$from-$to").use { r ->
            val bytes = r.body.bytes()
            if (r.code == 200 && bytes.size > (to - from + 1))
                bytes.copyOfRange(from.toInt(), minOf(bytes.size, (to + 1).toInt()))
            else bytes
        }

    fun download(id: String, target: File) =
        get(id).use { r ->
            target.parentFile?.mkdirs()
            r.body.byteStream().use { input -> target.outputStream().use { input.copyTo(it) } }
        }

    fun sizeNow(id: String): Long = runCatching {
        val a = accountOf(id) ?: return -1L
        call(
                "https://api.dropboxapi.com/2/files/get_metadata",
                gson.toJson(mapOf("path" to "id:" + id.removePrefix("dbx:"))),
                tokenOf(a),
            )
            .get("size")
            ?.asLong ?: -1L
    }
        .getOrDefault(-1L)

    // Listing ---------------------------------------------------------------------------------------------------

    /**
     * Everything in the account, as Drive files (folders with the Drive's folder type), for [part]; each remembered so
     * it can be read later. Off the main thread.
     */
    fun listAll(a: Account, part: String, found: (Int) -> Unit = {}): List<Drive.FileInfo> {
        val token = tokenOf(a)
        val raw = ArrayList<JsonObject>()
        var o =
            call(
                "https://api.dropboxapi.com/2/files/list_folder",
                gson.toJson(mapOf("path" to "", "recursive" to true, "limit" to 2000)),
                token,
            )
        while (true) {
            o.getAsJsonArray("entries").forEach { raw += it.asJsonObject }
            found(raw.size)
            if (o.get("has_more")?.asBoolean != true || raw.size > 300_000) break
            o =
                call(
                    "https://api.dropboxapi.com/2/files/list_folder/continue",
                    gson.toJson(mapOf("cursor" to o.get("cursor").asString)),
                    token,
                )
        }
        // Folders are known by their path; each file's parent is the folder its path sits in.
        val folderIds = HashMap<String, String>()
        for (e in raw) if (e.get(".tag")?.asString == "folder")
            folderIds[e.get("path_lower").asString] = "dbx:" + e.get("id").asString.removePrefix("id:")
        val out = ArrayList<Drive.FileInfo>()
        val where = HashMap<String, Where>()
        for (e in raw) {
            val tag = e.get(".tag")?.asString ?: continue
            if (tag == "deleted") continue
            val id = "dbx:" + e.get("id").asString.removePrefix("id:")
            val path = e.get("path_lower").asString
            val parent = folderIds[path.substringBeforeLast('/', "")]
            val name = e.get("name").asString
            where[id] = Where(a.id, path, part)
            out +=
                if (tag == "folder")
                    Drive.FileInfo(
                        id,
                        name,
                        "application/vnd.google-apps.folder",
                        0,
                        parent,
                        "1970-01-01T00:00:00.000Z",
                    )
                else
                    Drive.FileInfo(
                        id,
                        name,
                        guessType(name),
                        e.get("size")?.asLong ?: 0L,
                        parent,
                        e.get("server_modified")?.asString?.let { it.removeSuffix("Z") + ".000Z" }
                            ?: "1970-01-01T00:00:00.000Z",
                    )
        }
        synchronized(files) {
            files.entries.removeAll { it.value.account == a.id && it.value.part == part && it.key !in where }
            files.putAll(where)
            saveFiles()
        }
        return out
    }

    private fun guessType(name: String): String =
        when (name.substringAfterLast('.', "").lowercase()) {
            "mp3" -> "audio/mpeg"
            "m4a",
            "m4b",
            "aac" -> "audio/mp4"
            "flac" -> "audio/flac"
            "ogg",
            "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "epub" -> "application/epub+zip"
            "pdf" -> "application/pdf"
            "jpg",
            "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            else -> "application/octet-stream"
        }

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
