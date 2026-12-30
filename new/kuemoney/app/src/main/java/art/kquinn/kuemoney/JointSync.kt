// v2026.12.30
package art.kquinn.kuemoney

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLEncoder
import java.time.LocalDate
import java.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

object JointSync {
    /** The Firebase project, from its web app settings. Empty until it is set up. The web key is not a secret. */
    const val PROJECT = "kuemoney"
    const val WEB_KEY = "AIzaSyDQ6oxARDr_mUNP4N3gJkqeYZI_03uMvDs"

    fun ready() = PROJECT.isNotEmpty() && WEB_KEY.isNotEmpty()

    /** Sharing now. */
    var on by mutableStateOf(false)
        private set

    var partner by mutableStateOf("")
        private set

    /** When the last sync finished (ms), and what went wrong if it didn't. */
    var last by mutableStateOf(0L)
        private set

    var problem by mutableStateOf("")
        private set

    var busy by mutableStateOf(false)
        private set

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var pending: Job? = null
    private var started = false
    private val json = "application/json; charset=utf-8".toMediaType()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("joint", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (started) return
        started = true
        val p = prefs(context)
        on = p.getString("household", "").orEmpty().isNotEmpty() && Vault.read(context, "jointkey") != null
        partner = p.getString("partner", "").orEmpty()
        last = p.getLong("last", 0)
    }

    fun household(context: Context): String = prefs(context).getString("household", "").orEmpty()

    /** The link for the partner's phone. The password is told separately. */
    fun link(context: Context): String = Joint.PAGE + "#" + household(context)

    /** Starts sharing: a new household, its key from [password], and a first sync. */
    suspend fun start(context: Context, password: String, partnerName: String): Boolean {
        val id = Joint.newHousehold()
        val key = withContext(Dispatchers.Default) { Joint.key(password, id) }
        Vault.write(context, "jointkey", Base64.getEncoder().encodeToString(key))
        prefs(context).edit().putString("household", id).putString("partner", partnerName.trim()).apply()
        withContext(Dispatchers.Main) {
            partner = partnerName.trim()
            on = true
        }
        return sync(context)
    }

    /** Stops sharing on this phone and removes the shared copy from the store. */
    suspend fun stop(context: Context) {
        runCatching {
            val id = household(context)
            if (id.isNotEmpty() && ready()) {
                val token = token(context)
                Net.http
                    .newCall(
                        Request.Builder().url(docUrl(id)).header("Authorization", "Bearer $token").delete().build()
                    )
                    .execute()
                    .close()
            }
        }
        prefs(context).edit().remove("household").remove("last").apply()
        Vault.write(context, "jointkey", "")
        withContext(Dispatchers.Main) {
            on = false
            last = 0
            problem = ""
        }
    }

    /** A sync a few seconds from now, so several quick changes go together. */
    fun soon(context: Context) {
        if (!on || !ready()) return
        val c = context.applicationContext
        pending?.cancel()
        pending = scope.launch {
            delay(3000)
            sync(c)
        }
    }

    // Firebase's sign-in: an unnamed user, kept and refreshed

    private suspend fun token(context: Context): String {
        val p = prefs(context)
        val cached = p.getString("idToken", "").orEmpty()
        if (cached.isNotEmpty() && System.currentTimeMillis() < p.getLong("expires", 0)) return cached
        val refresh = p.getString("refresh", "").orEmpty()
        val (url, body) =
            if (refresh.isNotEmpty())
                "https://securetoken.googleapis.com/v1/token?key=$WEB_KEY" to
                    "{\"grant_type\":\"refresh_token\",\"refresh_token\":\"$refresh\"}"
            else
                "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$WEB_KEY" to
                    "{\"returnSecureToken\":true}"
        val o =
            post(url, body)
                ?: if (refresh.isNotEmpty()) {
                    p.edit().remove("refresh").apply()
                    return token(context)
                } else error("sign-in refused")
        val id = (o.get("idToken") ?: o.get("id_token")).asString
        val newRefresh = (o.get("refreshToken") ?: o.get("refresh_token")).asString
        val secs = (o.get("expiresIn") ?: o.get("expires_in")).asString.toLong()
        p.edit()
            .putString("idToken", id)
            .putString("refresh", newRefresh)
            .putLong("expires", System.currentTimeMillis() + (secs - 120) * 1000)
            .apply()
        return id
    }

    private fun post(url: String, body: String): JsonObject? =
        Net.http.newCall(Request.Builder().url(url).post(body.toRequestBody(json)).build()).execute().use { r ->
            if (!r.isSuccessful) null else JsonParser.parseString(r.body.string()).asJsonObject
        }

    private fun docUrl(id: String) =
        "https://firestore.googleapis.com/v1/projects/$PROJECT/databases/(default)/documents/households/$id"

    // The sync

    /** Fetches the shared copy, puts both sides together, and sends the result back. True when it worked. */
    suspend fun sync(context: Context): Boolean = lock.withLock {
        if (!on || !ready()) return false
        withContext(Dispatchers.Main) { busy = true }
        val result = runCatching {
            repeat(3) { if (once(context)) return@runCatching true }
            false
        }
            .getOrElse {
                Report.note("joint sync: " + it.javaClass.simpleName + " " + it.message)
                false
            }
        withContext(Dispatchers.Main) {
            busy = false
            if (result) {
                last = System.currentTimeMillis()
                problem = ""
                prefs(context).edit().putLong("last", last).apply()
            } else problem = "Couldn't sync. It will try again."
        }
        result
    }

    /** One try; false when the other phone wrote in between (then it tries again). */
    private suspend fun once(context: Context): Boolean {
        val id = household(context)
        val key =
            Vault.read(context, "jointkey")?.takeIf { it.isNotEmpty() }?.let { Base64.getDecoder().decode(it) }
                ?: return false
        val token = token(context)
        // Fetch.
        var stamp: String? = null
        var remote = JointDoc()
        Net.http
            .newCall(Request.Builder().url(docUrl(id)).header("Authorization", "Bearer $token").build())
            .execute()
            .use { r ->
                when {
                    r.code == 404 -> {}
                    !r.isSuccessful -> error("fetch " + r.code)
                    else -> {
                        val o = JsonParser.parseString(r.body.string()).asJsonObject
                        stamp = o.get("updateTime")?.asString
                        val locked = o.getAsJsonObject("fields")?.getAsJsonObject("data")?.get("stringValue")?.asString
                        val text = locked?.let { Joint.open(it, key) } ?: error("wrong key")
                        remote = gson.fromJson(text, JointDoc::class.java) ?: JointDoc()
                    }
                }
            }
        @Suppress("USELESS_CAST")
        val remoteLines: List<SharedLine> =
            (remote.lines as List<SharedLine>?).orEmpty().map { Joint.clean(it) }.filter { it.id.isNotEmpty() }

        // Put together with this phone's joint lines and removals.
        val now = System.currentTimeMillis()
        val merged =
            withContext(Dispatchers.Main) {
                val mine = Books.lines.filter { Joint.isJoint(it.who, partner) }.map { Joint.shared(it, now) }
                val gone = Books.choices.gone.map { (gid, t) -> SharedLine(id = gid, changed = t, gone = true) }
                val back = Joint.takenBack(Books.lines.toList(), remoteLines, partner)
                val all = Joint.merge(mine + gone + back, remoteLines, now)
                // Apply what the other phone changed.
                var changed = false
                for (s in all) {
                    val i = Books.lines.indexOfFirst { it.id == s.id }
                    val old = Books.lines.getOrNull(i)
                    if (old != null && !Joint.isJoint(old.who, partner)) {
                        // Not part of the joint budget any more: only its time is kept in step, so that it is the newer
                        // one if it is shared again.
                        if (old.changed < s.changed) {
                            Books.lines[i] = old.copy(changed = s.changed)
                            changed = true
                        }
                    } else if (s.gone) {
                        if (i >= 0) {
                            Books.lines.removeAt(i)
                            changed = true
                        }
                    } else if (old == null || old.changed < s.changed) {
                        val l = Joint.toLine(s, old)
                        if (i >= 0) Books.lines[i] = l
                        else Books.lines.add(l.copy(checked = LocalDate.now().toString()))
                        changed = true
                    }
                }
                if (changed) Books.saveLines(fromJoint = true)
                all
            }

        val fixed = withContext(Dispatchers.Main) { Joint.fixed(Money.payments.toList(), partner) }
        val doc = JointDoc(1, merged, fixed, partner, now, Sums.sign)
        val same = fixed == remote.fixed && partner == remote.partner && Sums.sign == remote.sign
        if (stamp != null && merged == remoteLines && same) return true

        // Send, only if nobody wrote since the fetch.
        val body = "{\"fields\":{\"data\":{\"stringValue\":\"" + Joint.seal(gson.toJson(doc), key) + "\"}}}"
        val where =
            if (stamp == null) "currentDocument.exists=false"
            else "currentDocument.updateTime=" + URLEncoder.encode(stamp, "UTF-8")
        Net.http
            .newCall(
                Request.Builder()
                    .url(docUrl(id) + "?" + where)
                    .header("Authorization", "Bearer $token")
                    .patch(body.toRequestBody(json))
                    .build()
            )
            .execute()
            .use { r ->
                if (r.isSuccessful) return true
                if (r.code == 400 || r.code == 409 || r.code == 412) return false
                error("send " + r.code)
            }
    }
}
