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
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import okhttp3.FormBody
import okhttp3.Request
import okhttp3.Response

/**
 * OneDrive accounts, home and work or school. Signing in goes through Microsoft's own page with KueSounds' app
 * registration; the pass that comes back is kept on the phone and renewed by itself. Each account is used for the parts
 * ticked for it, read only.
 *
 * Its files are given ids of their own ("odr:", the account and OneDrive's id) and stand in for Drive files everywhere:
 * the Drive layer hands any "odr:" id to here. To play one, the player asks for a short-lived link.
 */
object Odr {
    /** KueSounds' app registration at Microsoft. Not a secret. */
    const val CLIENT = "795c0cce-4f01-4561-8343-fda835508ab9"
    const val REDIRECT = "kuesounds://onedrive"
    const val PLAY_HOST = "kuesounds-onedrive.invalid"
    private const val LOGIN = "https://login.microsoftonline.com/common/oauth2/v2.0"
    private const val GRAPH = "https://graph.microsoft.com/v1.0"
    private const val SCOPES = "offline_access User.Read Files.Read.All"

    data class Account(val id: String, val label: String, val refresh: String, val parts: Set<String> = emptySet())

    private lateinit var app: Context
    private val gson = Gson()

    var changes by mutableIntStateOf(0)
    var problem by mutableStateOf("")

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
    }

    private fun prefs() = app.getSharedPreferences("onedrive", Context.MODE_PRIVATE)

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
        synchronized(passes) { passes.remove(id) }
    }

    // Signing in (Microsoft's own page, with a one-off code so the pass can only come back to KueSounds) ---------

    /** Sends the person to Microsoft to sign in and say yes; they come back to KueSounds afterwards. */
    fun start(context: Context) {
        problem = ""
        val verifier =
            Base64.encodeToString(
                ByteArray(48).also { SecureRandom().nextBytes(it) },
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
            )
        val challenge =
            Base64.encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()),
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
            )
        val state =
            Base64.encodeToString(
                ByteArray(16).also { SecureRandom().nextBytes(it) },
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
            )
        prefs().edit().putString("verifier", verifier).putString("state", state).apply()
        val url =
            Uri.parse("$LOGIN/authorize")
                .buildUpon()
                .appendQueryParameter("client_id", CLIENT)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("redirect_uri", REDIRECT)
                .appendQueryParameter("scope", SCOPES)
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("state", state)
                .appendQueryParameter("prompt", "select_account")
                .build()
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { problem = "Microsoft's sign-in page didn't open: " + (it.message ?: "") }
    }

    fun isReturn(uri: Uri?): Boolean = uri?.scheme == "kuesounds" && uri.host == "onedrive"

    /** Back from Microsoft with [uri]: swaps its code for a pass and keeps the account. Off the main thread. */
    fun finish(uri: Uri) {
        val error = uri.getQueryParameter("error_description") ?: uri.getQueryParameter("error")
        if (error != null) {
            problem = "Microsoft said: " + error.replace('+', ' ').take(200)
            return
        }
        val code =
            uri.getQueryParameter("code")
                ?: run {
                    problem = "OneDrive sign-in wasn't finished."
                    return
                }
        if (uri.getQueryParameter("state") != prefs().getString("state", null)) {
            problem = "That sign-in didn't come from this phone; try again."
            return
        }
        val o =
            token(
                FormBody.Builder()
                    .add("client_id", CLIENT)
                    .add("grant_type", "authorization_code")
                    .add("code", code)
                    .add("redirect_uri", REDIRECT)
                    .add("code_verifier", prefs().getString("verifier", "").orEmpty())
                    .add("scope", SCOPES)
                    .build()
            )
        val access = o.get("access_token").asString
        val me = graph("$GRAPH/me", access)
        val id = me.get("id")?.asString ?: access.hashCode().toString()
        val label =
            me.get("mail")?.takeIf { !it.isJsonNull }?.asString
                ?: me.get("userPrincipalName")?.takeIf { !it.isJsonNull }?.asString
                ?: me.get("displayName")?.asString
                ?: "OneDrive"
        keep(accounts().filter { it.id != id } + Account(id, label, o.get("refresh_token").asString))
        synchronized(passes) {
            passes[id] = access to System.currentTimeMillis() + (o.get("expires_in")?.asLong ?: 3600) * 1000
        }
        prefs().edit().remove("verifier").remove("state").apply()
        problem = ""
        Scanner.note("onedrive account added: $label")
    }

    private fun token(body: FormBody): JsonObject {
        Drive.http.newCall(Request.Builder().url("$LOGIN/token").post(body).build()).execute().use { r ->
            val text = r.body.string()
            val o =
                runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
                    ?: throw IOException("Microsoft answered " + r.code)
            if (!r.isSuccessful)
                throw IOException(
                    o.get("error_description")?.asString?.substringBefore("\r")?.take(200)
                        ?: ("Microsoft answered " + r.code)
                )
            return o
        }
    }

    // Current passes, renewed from each account's lasting one when they run out.
    private val passes = HashMap<String, Pair<String, Long>>()

    private fun passFor(a: Account): String {
        synchronized(passes) {
            passes[a.id]
                ?.takeIf { it.second > System.currentTimeMillis() + 60_000 }
                ?.let {
                    return it.first
                }
        }
        val o =
            token(
                FormBody.Builder()
                    .add("client_id", CLIENT)
                    .add("grant_type", "refresh_token")
                    .add("refresh_token", a.refresh)
                    .add("scope", SCOPES)
                    .build()
            )
        val access = o.get("access_token").asString
        synchronized(passes) {
            passes[a.id] = access to System.currentTimeMillis() + (o.get("expires_in")?.asLong ?: 3600) * 1000
        }
        // Microsoft may hand back a new lasting pass; the old one stops working, so the new one is kept.
        o.get("refresh_token")
            ?.asString
            ?.takeIf { it != a.refresh }
            ?.let { fresh -> keep(accounts().map { if (it.id == a.id) it.copy(refresh = fresh) else it }) }
        return access
    }

    private fun graph(url: String, token: String): JsonObject {
        Drive.http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build()).execute().use {
            r ->
            val text = r.body.string()
            if (r.code == 401) throw IOException("OneDrive wants signing in again")
            if (!r.isSuccessful) throw IOException("OneDrive answered " + r.code + ": " + text.take(200))
            return JsonParser.parseString(text).asJsonObject
        }
    }

    // Which account each file found belongs to, by its id, kept on the phone.

    private data class Where(val account: String, val item: String, val part: String)

    private val files: MutableMap<String, Where> by lazy {
        runCatching {
            val f = File(app.filesDir, "onedrive-files.json")
            if (f.exists())
                gson.fromJson<MutableMap<String, Where>>(
                    f.readText(),
                    object : TypeToken<MutableMap<String, Where>>() {}.type,
                )
            else null
        }
            .getOrNull() ?: HashMap()
    }

    private fun saveFiles() = runCatching { File(app.filesDir, "onedrive-files.json").writeText(gson.toJson(files)) }

    private fun forgetFiles(account: String, part: String? = null) =
        synchronized(files) {
            files.entries.removeAll { it.value.account == account && (part == null || it.value.part == part) }
            saveFiles()
        }

    fun forgetPart(account: String, part: String) = forgetFiles(account, part)

    fun isOdr(id: String) = id.startsWith("odr:")

    /** The name of the account file [id] is in. */
    fun labelOf(id: String): String? = whereOf(id)?.first?.label

    private fun whereOf(id: String): Pair<Account, String>? {
        val w = synchronized(files) { files[id] } ?: return null
        val a = accounts().firstOrNull { it.id == w.account } ?: return null
        return a to w.item
    }

    /** Where the player is pointed for file [id]; it swaps this for a short-lived link when it plays. */
    fun playUrl(id: String): String = "https://$PLAY_HOST/" + Uri.encode(id.removePrefix("odr:"))

    private val links = HashMap<String, Pair<String, Long>>()

    /**
     * A link file [id] can be played straight from, for a while (OneDrive's last about an hour). Off the main thread.
     */
    fun linkFor(id: String): String {
        synchronized(links) {
            links[id]
                ?.takeIf { it.second > System.currentTimeMillis() }
                ?.let {
                    return it.first
                }
        }
        val (a, item) = whereOf(id) ?: throw IOException("that OneDrive file isn't known any more")
        val o =
            graph("$GRAPH/me/drive/items/" + Uri.encode(item) + "?select=id,@microsoft.graph.downloadUrl", passFor(a))
        val link =
            o.get("@microsoft.graph.downloadUrl")?.asString ?: throw IOException("OneDrive gave no link for that file")
        synchronized(links) { links[id] = link to System.currentTimeMillis() + 40 * 60_000L }
        return link
    }

    private fun get(id: String, range: String? = null): Response {
        val req = Request.Builder().url(linkFor(id)).apply { if (range != null) header("Range", range) }.build()
        val r = Drive.http.newCall(req).execute()
        if (!r.isSuccessful) {
            val c = r.code
            r.close()
            throw IOException("OneDrive answered $c")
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
        val (a, item) = whereOf(id) ?: return -1L
        graph("$GRAPH/me/drive/items/" + Uri.encode(item) + "?select=size", passFor(a)).get("size")?.asLong ?: -1L
    }
        .getOrDefault(-1L)

    /**
     * Everything in the account's OneDrive, as Drive files (folders with the Drive's folder type), for [part]; each
     * remembered so it can be read later. One walk through the whole drive, page by page. Off the main thread.
     */
    fun listAll(a: Account, part: String, found: (Int) -> Unit = {}): List<Drive.FileInfo> {
        val token = passFor(a)
        val out = ArrayList<Drive.FileInfo>()
        val where = HashMap<String, Where>()
        var root = ""
        var url: String? =
            "$GRAPH/me/drive/root/delta?select=id,name,size,file,folder,root,parentReference,lastModifiedDateTime,deleted"
        while (url != null && out.size < 300_000) {
            val o = graph(url, token)
            for (v in o.getAsJsonArray("value")) {
                val e = v.asJsonObject
                if (e.has("deleted")) continue
                val item = e.get("id").asString
                if (e.has("root")) {
                    root = item
                    continue
                }
                val id = "odr:" + a.id.take(8) + ":" + item
                where[id] = Where(a.id, item, part)
                val parentItem = e.getAsJsonObject("parentReference")?.get("id")?.asString
                val parent =
                    if (parentItem == null || parentItem == root) null else "odr:" + a.id.take(8) + ":" + parentItem
                val name = e.get("name")?.asString.orEmpty()
                val modified =
                    e.get("lastModifiedDateTime")?.asString?.let {
                        if (it.contains('.')) it else it.removeSuffix("Z") + ".000Z"
                    } ?: "1970-01-01T00:00:00.000Z"
                out +=
                    if (e.has("folder"))
                        Drive.FileInfo(id, name, "application/vnd.google-apps.folder", 0, parent, modified)
                    else
                        Drive.FileInfo(
                            id,
                            name,
                            e.getAsJsonObject("file")?.get("mimeType")?.asString ?: "application/octet-stream",
                            e.get("size")?.asLong ?: 0L,
                            parent,
                            modified,
                        )
            }
            found(out.size)
            url = o.get("@odata.nextLink")?.asString
        }
        synchronized(files) {
            files.entries.removeAll { it.value.account == a.id && it.value.part == part && it.key !in where }
            files.putAll(where)
            saveFiles()
        }
        return out
    }
}
