// v2026.12.30.2
package art.kquinn.kuesounds

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

/**
 * Signing in to the Google account the music is in, with the phone's own Google sign-in.
 *
 * KueSounds normally asks only to READ that Drive, plus to keep one file of its own there (favourites, synced between
 * devices). Fixing the files (putting the right cover and album details into them) needs permission to EDIT it, asked
 * for separately, only when the person first presses "Fix the files". Each permission lasts: every hour Google hands
 * over a fresh pass without asking.
 */
object Google {
    const val DRIVE_READ = "https://www.googleapis.com/auth/drive.readonly"
    const val DRIVE_EDIT = "https://www.googleapis.com/auth/drive"
    /** Lets KueSounds keep its own one file in the Drive (favourites, synced between phone and TV). */
    const val DRIVE_OWN_FILE = "https://www.googleapis.com/auth/drive.file"
    /** Reading the person's YouTube (and so YouTube Music) playlists and likes, to bring them in. */
    const val YOUTUBE_READ = "https://www.googleapis.com/auth/youtube.readonly"

    /** One permission and the pass held for it; [account] set for one of the other accounts, else the main one. */
    private class Pass(val scopes: List<String>, val flag: String, val account: String = "") {
        val lock = Mutex()
        var token: String? = null
        var at = 0L
    }

    private val read = Pass(listOf(DRIVE_READ, DRIVE_OWN_FILE), "signedIn")
    private val edit = Pass(listOf(DRIVE_EDIT), "canEdit")
    private val youtube = Pass(listOf(YOUTUBE_READ), "canYouTube")

    /** Whether the person has allowed KueSounds to read their YouTube playlists. */
    val canYouTube: Boolean
        get() = prefs().getBoolean(youtube.flag, false)

    /** Starts asking to read the person's YouTube playlists. */
    suspend fun startYouTube(context: Context): Start = begin(context, youtube)

    /** Google's page for YouTube has closed: reads what it gave. */
    fun finishYouTube(context: Context, data: Intent?): Start = end(context, data, youtube)

    /** A current pass for reading YouTube playlists, or null when the person needs to say yes again. */
    suspend fun youtubeToken(): String? = current(youtube)

    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
        // Recordings came out of KueSounds: an account ticked for them loses the tick and its remembered files.
        runCatching {
            for (who in otherAccounts()) if ("recordings" in partsOf(who)) {
                setParts(who, partsOf(who) - "recordings")
                forgetFiles(who, "recordings")
            }
        }
    }

    private fun prefs() = app.getSharedPreferences("google", Context.MODE_PRIVATE)

    /** The music account's address once signed in; empty before. */
    val email: String
        get() = prefs().getString("email", "").orEmpty()

    val signedIn: Boolean
        get() = prefs().getBoolean(read.flag, false)

    /** Whether the person has allowed KueSounds to edit the music files. */
    val canEdit: Boolean
        get() = prefs().getBoolean(edit.flag, false)

    private fun request(pass: Pass): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(pass.scopes.map { Scope(it) })
            .apply {
                val who = pass.account.ifBlank { email }
                if (who.isNotBlank()) setAccount(Account(who, "com.google"))
            }
            .build()

    /** What starting a sign-in gave: a pass straight away, or Google's own screen to show. */
    sealed class Start {
        data class Ready(val token: String) : Start()

        data class ShowGoogle(val intent: PendingIntent) : Start()

        data class Failed(val message: String) : Start()
    }

    /** Starts signing in to read the music. The screen shows Google's page when this says to. */
    suspend fun start(context: Context): Start = begin(context, read)

    /** Starts asking for permission to edit the music files. */
    suspend fun startEdit(context: Context): Start = begin(context, edit)

    private suspend fun begin(context: Context, pass: Pass): Start =
        try {
            val result = Identity.getAuthorizationClient(context).authorize(request(pass)).await()
            val pending = result.pendingIntent
            if (result.hasResolution() && pending != null) {
                Start.ShowGoogle(pending)
            } else {
                val token = result.accessToken
                if (token != null) {
                    accept(pass, token)
                    Start.Ready(token)
                } else {
                    Start.Failed("Google gave no sign-in. Try again.")
                }
            }
        } catch (e: ApiException) {
            Start.Failed(explain(e))
        } catch (e: Exception) {
            Start.Failed(
                "Couldn't reach Google. Check the internet and try again." +
                    (e.message?.let { "\nGoogle's words: $it" } ?: "")
            )
        }

    /** Google's page for reading has closed: reads what it gave. */
    fun finish(context: Context, data: Intent?): Start = end(context, data, read)

    /** Google's page for editing has closed: reads what it gave. */
    fun finishEdit(context: Context, data: Intent?): Start = end(context, data, edit)

    private fun end(context: Context, data: Intent?, pass: Pass): Start =
        try {
            val result: AuthorizationResult =
                Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (token != null) {
                accept(pass, token)
                Start.Ready(token)
            } else {
                Start.Failed("Google gave no sign-in. Try again.")
            }
        } catch (e: ApiException) {
            Start.Failed(explain(e))
        }

    /** Plain words for what Google said no to. */
    fun explain(e: ApiException): String =
        when (e.statusCode) {
            // DEVELOPER_ERROR: the Google project doesn't list this app yet.
            10 ->
                "Google doesn't know KueSounds yet. The one set-up step in Google Cloud is still needed." +
                    googleWords(e)
            // CANCELED, or the person closed the page.
            16,
            12501 -> "Sign-in was closed before it finished."
            7 -> "Couldn't reach Google. Check the internet and try again."
            else -> "Google said no (code " + e.statusCode + ")." + googleWords(e)
        }

    /** Google's own reason, word for word, so a failed sign-in can be looked into. */
    private fun googleWords(e: ApiException): String {
        val words = (e.status.statusMessage ?: e.message).orEmpty().removePrefix(e.statusCode.toString() + ":").trim()
        return if (words.isEmpty()) "" else "\nGoogle's words: " + words
    }

    private fun accept(pass: Pass, token: String) {
        pass.token = token
        pass.at = System.currentTimeMillis()
        prefs().edit().putBoolean(pass.flag, true).apply()
    }

    fun keepEmail(address: String) {
        if (address.isNotBlank()) prefs().edit().putString("email", address).apply()
    }

    /** Why an account's pass couldn't be had the last time, in plain words, by address ("" for the main one). */
    private val why = HashMap<String, String>()

    fun whyNot(address: String): String = synchronized(why) { why[address].orEmpty() }

    private fun because(pass: Pass, words: String) = synchronized(why) { why[pass.account] = words }

    private suspend fun current(pass: Pass): String? =
        pass.lock.withLock {
            val now = System.currentTimeMillis()
            pass.token?.let { if (now - pass.at < 45 * 60 * 1000L) return@withLock it }
            if (!prefs().getBoolean(pass.flag, false)) {
                because(pass, "not signed in on this phone")
                return@withLock null
            }
            val asked = runCatching { Identity.getAuthorizationClient(app).authorize(request(pass)).await() }
            val result =
                asked.getOrNull()
                    ?: run {
                        val e = asked.exceptionOrNull()
                        because(
                            pass,
                            if (e is ApiException) explain(e) else "Google couldn't be reached: " + (e?.message ?: ""),
                        )
                        return@withLock pass.token
                    }
            // Google wants the person to say yes again (or pick the account) before it gives a pass for it.
            if (result.hasResolution()) {
                because(pass, "Google wants you to sign in to this account again")
                return@withLock null
            }
            val token =
                result.accessToken
                    ?: run {
                        because(pass, "Google gave no pass")
                        return@withLock null
                    }
            because(pass, "")
            pass.token = token
            pass.at = now
            token
        }

    /** A current pass for reading the Drive, or null when the person needs to sign in again. */
    suspend fun token(): String? = current(read)

    // Other Google accounts

    //
    // Each other account is read-only, and is used for the parts of KueSounds ticked for it (Books for now). Files
    // found in one are remembered with their account, so playing, saving and reading them uses that account's pass.

    /** The parts of KueSounds another account can be used for. */
    val PARTS = listOf("music" to "Music", "books" to "Books", "podcasts" to "Podcasts")

    private val others = HashMap<String, Pass>()

    private fun otherPass(address: String): Pass =
        synchronized(others) {
            others.getOrPut(address) { Pass(listOf(DRIVE_READ), "signedIn:$address", address) }
        }

    /** The other accounts added, in the order they were added. */
    fun otherAccounts(): List<String> = prefs().getString("others", "").orEmpty().split('\n').filter { it.isNotBlank() }

    /** What [address] is used for: a set of [PARTS] keys. */
    fun partsOf(address: String): Set<String> = prefs().getStringSet("parts:$address", emptySet()).orEmpty()

    fun setParts(address: String, parts: Set<String>) {
        prefs().edit().putStringSet("parts:$address", parts).apply()
        changes++
    }

    /** The other accounts used for [part] ("books"). */
    fun accountsFor(part: String): List<String> =
        otherAccounts().filter { part in partsOf(it) && prefs().getBoolean("signedIn:$it", false) }

    /** The other accounts that books are found in, given Books or Music, that aren't signed in now. */
    fun booksSignedOut(): Set<String> =
        listOf("books", "music")
            .flatMap { part -> otherAccounts().filter { part in partsOf(it) } - accountsFor(part).toSet() }
            .toSet()

    /** Opens the phone's account chooser to add an account for a part ("books"); set by the main screen. */
    var askAdd: ((String) -> Unit)? = null

    /** Signs in to an account already added, again (Google's own page); set by the main screen. */
    var askAgain: ((String) -> Unit)? = null

    /** Why adding an account last failed, in plain words; empty when it didn't. */
    var otherProblem by mutableStateOf("")

    /** Changes when an account is added, taken off or given other parts, for screens to follow. */
    var changes by mutableIntStateOf(0)

    /** Starts adding [address] (picked on the phone's account chooser), for [part]. */
    suspend fun startOther(context: Context, address: String, part: String): Start {
        if (address.equals(email, ignoreCase = true)) return Start.Failed("That's the account KueSounds already uses.")
        val list = otherAccounts()
        if (address !in list) prefs().edit().putString("others", (list + address).joinToString("\n")).apply()
        if (part.isNotEmpty()) setParts(address, partsOf(address) + part)
        return begin(context, otherPass(address))
    }

    fun finishOther(context: Context, address: String, data: Intent?): Start =
        end(context, data, otherPass(address)).also { changes++ }

    fun removeOther(address: String) {
        prefs()
            .edit()
            .putString("others", otherAccounts().filter { it != address }.joinToString("\n"))
            .remove("parts:$address")
            .remove("signedIn:$address")
            .apply()
        forgetFiles(address)
        synchronized(others) { others.remove(address) }
        changes++
    }

    /** A current pass for [address], or null when it needs signing in again. Blank: the main account. */
    suspend fun tokenOf(address: String?): String? =
        if (address.isNullOrBlank()) current(read) else current(otherPass(address))

    // Which account each file found in another account belongs to (file id → "address|part"), kept on the phone.
    private val owners: MutableMap<String, String> by lazy {
        runCatching {
            val f = File(app.filesDir, "owners.json")
            if (f.exists())
                Gson()
                    .fromJson<MutableMap<String, String>>(
                        f.readText(),
                        object : TypeToken<MutableMap<String, String>>() {}.type,
                    )
            else null
        }
            .getOrNull() ?: HashMap()
    }

    /**
     * Remembers the files found in [address] for [part]; ones of that account and part no longer there are forgotten.
     */
    fun remember(address: String, fileIds: Collection<String>, part: String) =
        synchronized(owners) {
            val tag = "$address|$part"
            val keep = fileIds.toHashSet()
            owners.entries.removeAll { it.value == tag && it.key !in keep }
            for (id in fileIds) owners[id] = tag
            runCatching { File(app.filesDir, "owners.json").writeText(Gson().toJson(owners)) }
        }

    fun ownerOf(fileId: String): String? = synchronized(owners) { owners[fileId]?.substringBefore('|') }

    /** Forgets every file of [address] (when it is taken off, or a part untaken). [part] null: all its parts. */
    fun forgetFiles(address: String, part: String? = null) =
        synchronized(owners) {
            owners.entries.removeAll {
                it.value.substringBefore('|') == address && (part == null || it.value.substringAfter('|') == part)
            }
            runCatching { File(app.filesDir, "owners.json").writeText(Gson().toJson(owners)) }
        }

    /** The pass for reading the Drive file [fileId], whichever account it is in. */
    suspend fun tokenFor(fileId: String): String? = tokenOf(ownerOf(fileId))

    fun tokenForBlocking(fileId: String): String? = runBlocking { tokenFor(fileId) }

    /** A current pass for editing the Drive, or null when permission needs asking for again. */
    suspend fun editToken(): String? = current(edit)

    /** The reading pass, for the player, which asks from its own background thread. */
    fun tokenBlocking(): String? = runBlocking { token() }

    /**
     * Drops the passes held, after Google refused one, so fresh ones are asked for. The phone's own copy is dropped
     * too, or it would hand the same spent pass back. Call off the main thread.
     */
    fun forget() {
        for (pass in listOf(read, edit)) {
            val spent = pass.token
            pass.token = null
            pass.at = 0
            if (spent != null) runCatching { GoogleAuthUtil.clearToken(app, spent) }
        }
    }
}
