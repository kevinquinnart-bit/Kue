// v2026.12.24
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * An account that holds a list of add-ons: Stremio or Nuvio. KueTV brings its add-ons in, and adds or removes there
 * too.
 */
interface AddOnAccount {
    /** The service's own name, for the sign-in page. */
    val label: String
    /** Goes up on each sign-in or sign-out, so the screens showing it look again. */
    val changes: Int

    fun key(context: Context): String

    fun email(context: Context): String

    fun signIn(context: Context, email: String, password: String)

    fun signOut(context: Context)

    fun bringIn(context: Context): Stremio.Brought

    fun addToAccount(context: Context, addOn: AddOn): String

    fun removeFromAccount(context: Context, base: String, name: String): String
}

object AddOnAccounts {
    val all: List<AddOnAccount>
        get() = listOf(Stremio, Nuvio)

    fun signedIn(context: Context): List<AddOnAccount> = all.filter { it.key(context).isNotEmpty() }
}

/**
 * The user's Nuvio account. Signing in once brings every add-on in the Nuvio account into KueTV; adding or removing one
 * in KueTV does the same there. Nuvio's server says where it is and the public key to use at
 * https://api.nuvio.tv/.well-known/nuvio. The password isn't kept: only the sign-in Nuvio gives back. Each device signs
 * in for itself, as Nuvio replaces the sign-in each time it is renewed.
 */
object Nuvio : AddOnAccount {
    private const val DISCOVERY = "https://api.nuvio.tv/.well-known/nuvio"
    /** Nuvio's main profile, the one its own app keeps add-ons on. */
    private const val PROFILE = 1

    override val label = "Nuvio"

    override var changes by mutableIntStateOf(0)
        private set

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("nuvio", Context.MODE_PRIVATE)

    override fun key(context: Context): String = prefs(context).getString("refresh", "").orEmpty()

    override fun email(context: Context): String = prefs(context).getString("email", "").orEmpty()

    override fun signOut(context: Context) {
        val id = prefs(context).getString("client", null)
        val edit = prefs(context).edit().clear()
        if (id != null) edit.putString("client", id)
        edit.apply()
        changes++
    }

    private val http by lazy { Provider.http.newBuilder().callTimeout(20, TimeUnit.SECONDS).build() }
    private val JSON = "application/json".toMediaType()

    /** Where Nuvio's server is and its public key, asked for once and kept. */
    private fun server(context: Context): Pair<String, String> {
        val p = prefs(context)
        val kept = p.getString("server", "").orEmpty()
        val anon = p.getString("anon", "").orEmpty()
        if (kept.isNotEmpty() && anon.isNotEmpty()) return kept to anon
        val o =
            try {
                http
                    .newCall(Request.Builder().url(DISCOVERY).header("User-Agent", Provider.USER_AGENT).build())
                    .execute()
                    .use { r -> JsonParser.parseString(r.body.string()).asJsonObject }
            } catch (e: Exception) {
                Report.note("Nuvio", "couldn't reach " + DISCOVERY + ": " + e.javaClass.simpleName + " · " + e.message)
                throw AddOnProblem("Couldn't reach Nuvio. Check the internet and try again.")
            }
        val url = o.text("backend_url").trimEnd('/')
        val key = o.text("publishable_key")
        if (!url.startsWith("https://") || key.isEmpty()) throw AddOnProblem("Nuvio didn't say where its server is.")
        p.edit().putString("server", url).putString("anon", key).apply()
        return url to key
    }

    private fun JsonObject.text(name: String): String = get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    /** What Nuvio's server said when it refused, in its own words. */
    private fun refusal(body: String): String = runCatching {
        val o = JsonParser.parseString(body).asJsonObject
        listOf("msg", "error_description", "message", "error").map { o.text(it) }.firstOrNull { it.isNotBlank() }
    }
        .getOrNull()
        .orEmpty()
        .ifBlank { "no reason given" }

    /** Sends one request to Nuvio's server. Gives the answer's text, or throws an [AddOnProblem] saying why not. */
    private fun send(what: String, request: Request): String {
        val (code, body) =
            try {
                http.newCall(request).execute().use { r -> r.code to r.body.string() }
            } catch (e: Exception) {
                Report.note("Nuvio", what + " couldn't be reached: " + e.javaClass.simpleName + " · " + e.message)
                throw AddOnProblem("Couldn't reach Nuvio. Check the internet and try again.")
            }
        if (code in 200..299) return body
        val said = refusal(body)
        Report.note("Nuvio", what + " refused (" + code + "): " + said)
        throw NuvioRefused(
            code,
            "Nuvio said: \"" + said + "\"" + if (what == "sign-in") ". Check the email and password." else ".",
        )
    }

    private class NuvioRefused(val code: Int, message: String) : AddOnProblem(message)

    private fun signInRequest(context: Context, grant: String, body: JsonObject): Request {
        val (url, anon) = server(context)
        return Request.Builder()
            .url("$url/auth/v1/token?grant_type=$grant")
            .header("apikey", anon)
            .header("User-Agent", Provider.USER_AGENT)
            .post(body.toString().toRequestBody(JSON))
            .build()
    }

    /** Keeps the sign-in Nuvio gave back. */
    private fun keep(context: Context, body: String, email: String?) {
        val o =
            runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
                ?: throw AddOnProblem("Nuvio's answer couldn't be read.")
        val access = o.text("access_token")
        val refresh = o.text("refresh_token")
        if (access.isEmpty() || refresh.isEmpty()) throw AddOnProblem("Nuvio signed you in but gave no sign-in back.")
        val lasts =
            o.get("expires_in")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asLong }.getOrNull() } ?: 3600L
        val edit =
            prefs(context)
                .edit()
                .putString("access", access)
                .putString("refresh", refresh)
                .putLong("until", System.currentTimeMillis() + lasts * 1000)
        if (email != null) edit.putString("email", email)
        edit.commit()
    }

    /** Signs in, and keeps what Nuvio gives back. Call off the main thread. */
    override fun signIn(context: Context, email: String, password: String) {
        if (email.isBlank() || password.isEmpty()) throw AddOnProblem("Type your Nuvio email and password first.")
        val body =
            send(
                "sign-in",
                signInRequest(
                    context,
                    "password",
                    JsonObject().apply {
                        addProperty("email", email.trim())
                        addProperty("password", password)
                    },
                ),
            )
        keep(context, body, email.trim())
        changes++
    }

    /** A working sign-in for the next request, renewed when it has run out. */
    @Synchronized
    private fun access(context: Context): String {
        val p = prefs(context)
        val refresh = p.getString("refresh", "").orEmpty()
        if (refresh.isEmpty()) throw AddOnProblem("Sign in to Nuvio first.")
        val access = p.getString("access", "").orEmpty()
        if (access.isNotEmpty() && p.getLong("until", 0) > System.currentTimeMillis() + 60_000) return access
        val body =
            try {
                send(
                    "renewing the sign-in",
                    signInRequest(
                        context,
                        "refresh_token",
                        JsonObject().apply { addProperty("refresh_token", refresh) },
                    ),
                )
            } catch (e: NuvioRefused) {
                if (e.code in 400..499)
                    throw AddOnProblem(
                        "Your Nuvio sign-in has run out. Sign in again in Settings › Movies and series › Accounts."
                    )
                throw e
            }
        keep(context, body, null)
        return p.getString("access", "").orEmpty()
    }

    private fun asked(context: Context, path: String): Request.Builder {
        val (url, anon) = server(context)
        return Request.Builder()
            .url(url + path)
            .header("apikey", anon)
            .header("Authorization", "Bearer " + access(context))
            .header("User-Agent", Provider.USER_AGENT)
    }

    /** One add-on in the Nuvio account, as Nuvio keeps it. */
    data class Row(val url: String, val name: String, val enabled: Boolean, val order: Int)

    /** Reads Nuvio's list of add-ons. Public for the tests. */
    fun rowsOf(body: String): List<Row> = runCatching {
        JsonParser.parseString(body).asJsonArray
    }
        .getOrNull()
        ?.toList()
        .orEmpty()
        .mapNotNull { e: JsonElement ->
            val o = runCatching { e.asJsonObject }.getOrNull() ?: return@mapNotNull null
            val url = o.text("url")
            if (url.isEmpty()) return@mapNotNull null
            Row(
                url,
                o.text("name"),
                o.get("enabled")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() }
                    ?: true,
                o.get("sort_order")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() } ?: 0,
            )
        }
        .sortedBy { it.order }

    /**
     * What is sent to Nuvio to save its add-on list: the whole list, as Nuvio's own app sends it. Public for the tests.
     */
    fun saveRequest(rows: List<Row>, client: String): JsonObject =
        JsonObject().apply {
            addProperty("p_profile_id", PROFILE)
            add(
                "p_addons",
                JsonArray().apply {
                    rows.forEach { r ->
                        add(
                            JsonObject().apply {
                                addProperty("url", r.url)
                                addProperty("name", r.name)
                                addProperty("enabled", r.enabled)
                                addProperty("sort_order", r.order)
                            }
                        )
                    }
                },
            )
            addProperty("p_origin_client_id", client)
        }

    /** Every add-on in the Nuvio account. Call off the main thread; throws an [AddOnProblem]. */
    private fun rows(context: Context): List<Row> =
        rowsOf(
            send(
                "reading the add-ons",
                asked(
                        context,
                        "/rest/v1/addons?select=url,name,enabled,sort_order&profile_id=eq.$PROFILE&order=sort_order.asc",
                    )
                    .get()
                    .build(),
            )
        )

    /** This KueTV's own name to Nuvio, made once, so Nuvio knows which device changed the list. */
    private fun client(context: Context): String {
        val p = prefs(context)
        p.getString("client", null)?.let {
            return it
        }
        val letters = "abcdefghijklmnopqrstuvwxyz0123456789"
        val made = "kuetv-" + (1..32).map { letters.random() }.joinToString("")
        p.edit().putString("client", made).apply()
        return made
    }

    private fun save(context: Context, rows: List<Row>) {
        send(
            "saving the add-ons",
            asked(context, "/rest/v1/rpc/sync_push_addons")
                .post(saveRequest(rows, client(context)).toString().toRequestBody(JSON))
                .build(),
        )
    }

    /** Puts an add-on added in KueTV into the Nuvio account too. Says what happened. Call off the main thread. */
    override fun addToAccount(context: Context, addOn: AddOn): String {
        if (key(context).isEmpty()) return ""
        val list = rows(context)
        if (list.any { Stremio.baseOf(it.url) == Stremio.baseOf(addOn.base) })
            return "It was already in your Nuvio account."
        val next = (list.maxOfOrNull { it.order } ?: -1) + 1
        save(context, list + Row(Stremio.baseOf(addOn.base) + "/manifest.json", addOn.name, true, next))
        noteBrought(context, Stremio.baseOf(addOn.base))
        Report.note("Nuvio", "added to the account: " + addOn.name)
        return "Also added to your Nuvio account."
    }

    /**
     * Takes an add-on out of the Nuvio account as well, after it has been removed in KueTV. Every other one stays as it
     * was.
     */
    override fun removeFromAccount(context: Context, base: String, name: String): String {
        if (key(context).isEmpty()) return ""
        val list = rows(context)
        val kept = list.filter { Stremio.baseOf(it.url) != Stremio.baseOf(base) }
        forgetBrought(context, base)
        if (kept.size == list.size) return "$name wasn't in your Nuvio account."
        save(context, kept)
        Report.note("Nuvio", "removed from the account: $name")
        return "Also removed from your Nuvio account."
    }

    // The add-ons that came from (or went into) the Nuvio account, so ones taken out of Nuvio go from KueTV too.
    private fun brought(context: Context): Set<String> = prefs(context).getStringSet("brought", emptySet()).orEmpty()

    private fun noteBrought(context: Context, base: String) =
        prefs(context).edit().putStringSet("brought", brought(context) + base).apply()

    private fun forgetBrought(context: Context, base: String) =
        prefs(context).edit().putStringSet("brought", brought(context) - Stremio.baseOf(base)).apply()

    /** Adds every usable add-on switched on in the account that KueTV hasn't got. Call off the main thread. */
    override fun bringIn(context: Context): Stremio.Brought {
        val list = rows(context)
        val added = ArrayList<String>()
        val had = ArrayList<String>()
        val skipped = ArrayList<String>()
        val now = HashSet<String>()
        for (r in list) {
            val base = Stremio.baseOf(r.url)
            val host = r.url.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()
            val label = r.name.ifBlank { host }
            when {
                !r.url.startsWith("http") -> {
                    skipped += "$label (not a web link)"
                    continue
                }
                host == "127.0.0.1" || host == "localhost" -> {
                    skipped += "$label (only works on the device running Nuvio)"
                    continue
                }
                !r.enabled -> {
                    skipped += "$label (switched off in Nuvio)"
                    continue
                }
            }
            now += base
            val here = AddOnStore.all(context).firstOrNull { Stremio.baseOf(it.base) == base }
            if (here != null) {
                had += here.name
                continue
            }
            try {
                val addOn = AddOns.read(r.url)
                AddOnStore.add(context, addOn)
                added += addOn.name
            } catch (e: Exception) {
                now -= base
                skipped += label + " (" + ((e as? AddOnProblem)?.message ?: "it didn't answer") + ")"
            }
        }
        val removed = ArrayList<String>()
        for (gone in brought(context) - now) {
            if (list.any { Stremio.baseOf(it.url) == gone }) continue
            val here = AddOnStore.all(context).firstOrNull { Stremio.baseOf(it.base) == gone } ?: continue
            AddOnStore.remove(context, here)
            removed += here.name
        }
        prefs(context).edit().putStringSet("brought", now).apply()
        Report.note(
            "Nuvio",
            "brought in: " +
                added.size +
                " added, " +
                had.size +
                " already here, " +
                removed.size +
                " removed as gone from Nuvio, " +
                skipped.size +
                " left out" +
                if (skipped.isEmpty()) "" else ": " + skipped.joinToString("; "),
        )
        return Stremio.Brought(added, had, skipped, removed)
    }
}
