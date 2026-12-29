// v2026.12.29
package art.kquinn.kuebooks

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await

/**
 * Google accounts, with the phone's own Google sign-in. KueBooks only READS each Drive (Google's "drive.readonly"): it
 * finds the books and downloads one when it is opened. It never changes, moves or deletes anything there. Every hour
 * Google hands over a fresh pass without asking again.
 */
object Google {
    const val DRIVE_READ = "https://www.googleapis.com/auth/drive.readonly"

    private class Pass(val account: String) {
        val lock = Mutex()
        var token: String? = null
        var at = 0L
    }

    private val passes = HashMap<String, Pass>()
    private lateinit var app: Context

    /** Changes when an account is added or taken off, for screens to follow. */
    var changes by mutableIntStateOf(0)

    fun init(context: Context) {
        app = context.applicationContext
    }

    private fun prefs() = app.getSharedPreferences("google", Context.MODE_PRIVATE)

    fun accounts(): List<String> = prefs().getString("accounts", "").orEmpty().split('\n').filter { it.isNotBlank() }

    private fun pass(account: String) = synchronized(passes) { passes.getOrPut(account) { Pass(account) } }

    private fun request(account: String): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_READ)))
            .apply { if (account.isNotBlank()) setAccount(Account(account, "com.google")) }
            .build()

    sealed class Start {
        data class Ready(val token: String) : Start()

        data class ShowGoogle(val intent: PendingIntent) : Start()

        data class Failed(val message: String) : Start()
    }

    /**
     * Starts adding an account. Blank [account]: Google's own page asks which. The address is read back from the Drive
     * once a pass is given (see [added]).
     */
    suspend fun start(context: Context, account: String = ""): Start =
        try {
            val result = Identity.getAuthorizationClient(context).authorize(request(account)).await()
            val pending = result.pendingIntent
            when {
                result.hasResolution() && pending != null -> Start.ShowGoogle(pending)
                result.accessToken != null -> Start.Ready(result.accessToken!!)
                else -> Start.Failed("Google gave no sign-in. Try again.")
            }
        } catch (e: ApiException) {
            Start.Failed(explain(e))
        } catch (e: Exception) {
            Start.Failed("Couldn't reach Google. Check the internet and try again.")
        }

    /** Google's page has closed: reads what it gave. */
    fun finish(context: Context, data: Intent?): Start =
        try {
            val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            result.accessToken?.let { Start.Ready(it) } ?: Start.Failed("Google gave no sign-in. Try again.")
        } catch (e: ApiException) {
            Start.Failed(explain(e))
        }

    /** A pass came back: whose Drive it is, kept as an account. Returns the address. Off the main thread. */
    suspend fun added(token: String): String {
        val address = Drive.whoAmI(token)
        val list = accounts()
        if (address !in list) prefs().edit().putString("accounts", (list + address).joinToString("\n")).apply()
        val p = pass(address)
        p.token = token
        p.at = System.currentTimeMillis()
        changes++
        return address
    }

    fun remove(address: String) {
        prefs().edit().putString("accounts", accounts().filter { it != address }.joinToString("\n")).apply()
        synchronized(passes) { passes.remove(address) }
        Shelf.keepOnly(address, null, emptySet())
        changes++
    }

    private const val UNKNOWN = "Google doesn't know KueBooks yet. A new set-up can take a few hours to reach it."

    fun explain(e: ApiException): String =
        when (e.statusCode) {
            // DEVELOPER_ERROR: the Google project doesn't list KueBooks.
            10 -> UNKNOWN
            16,
            12501 -> "Sign-in was closed before it finished."
            7 -> "Couldn't reach Google. Check the internet and try again."
            else ->
                if ("UNREGISTERED" in e.status.statusMessage.orEmpty()) UNKNOWN
                else
                    "Google said no (code " +
                        e.statusCode +
                        ")." +
                        (e.status.statusMessage?.let { "\nGoogle's words: $it" } ?: "")
        }

    /** A current pass for [account], or null when it needs signing in again. */
    suspend fun token(account: String): String? {
        val p = pass(account)
        return p.lock.withLock {
            val now = System.currentTimeMillis()
            p.token?.let { if (now - p.at < 45 * 60_000L) return@withLock it }
            val result =
                runCatching { Identity.getAuthorizationClient(app).authorize(request(account)).await() }.getOrNull()
                    ?: return@withLock p.token
            if (result.hasResolution()) return@withLock null
            val t = result.accessToken ?: return@withLock null
            p.token = t
            p.at = now
            t
        }
    }

    /** Drops a spent pass after Google refused it, so a fresh one is asked for. Off the main thread. */
    fun forget(account: String) {
        val p = pass(account)
        val spent = p.token
        p.token = null
        p.at = 0
        if (spent != null) runCatching { GoogleAuthUtil.clearToken(app, spent) }
    }
}
