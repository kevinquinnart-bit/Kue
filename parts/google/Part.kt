// v2026.12.25
package kue.parts

import android.accounts.AccountManager
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.activity.result.ActivityResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Status
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kue.base.Doors
import kue.base.Keychain
import kue.base.Phone
import kue.base.nowMillis
import kue.base.toByteArray
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.AuthenticationServices.ASWebAuthenticationSessionErrorCodeCanceledLogin
import platform.Foundation.NSBundle
import platform.Foundation.NSURL
import platform.darwin.NSObject

/**
 * Signing in to Google with Google's own page, as every iPhone app does. The app is given a pass that lasts an hour and
 * a key to ask for the next one with; the key is kept by the iPhone's own key store.
 */
object GoogleDoor {
    class Pass(val account: String, val token: String, val until: Long)

    private val http =
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val passes = HashMap<String, Pass>()
    private var held: Any? = null

    private fun told(name: String) = NSBundle.mainBundle.objectForInfoDictionaryKey(name) as? String ?: ""

    /** The number Google knows this app by; empty until the app has been set up with Google. */
    private val client: String
        get() = told("KueGoogleClient")

    private val scheme: String
        get() = client.split('.').reversed().joinToString(".")

    private fun code(bytes: ByteArray) =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    private fun wrong(number: Int, words: String? = null): ApiException = ApiException(Status(number, words))

    /** Whether there is a key for [account], so a pass can be had without asking the person. */
    fun knows(account: String): Boolean = Keychain.read("google.$account") != null

    fun forget(account: String) {
        passes.remove(account)
        Keychain.forget("google.$account")
    }

    fun drop(token: String) {
        passes.entries.firstOrNull { it.value.token == token }?.let { passes.remove(it.key) }
    }

    /** Shows Google's page and hands back whose account it was and its pass. */
    fun signIn(account: String, scopes: List<String>, done: (Result<Pass>) -> Unit) {
        if (client.isEmpty()) return done(Result.failure(wrong(10)))
        val secret = code(ByteArray(48).also { SecureRandom().nextBytes(it) })
        val sum = code(MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()))
        val back = "$scheme:/oauth2redirect"
        val asked =
            (scopes.ifEmpty { told("KueGoogleScopes").split(' ') } + listOf("openid", "email")).joinToString(" ")
        val page =
            Uri.parse("https://accounts.google.com/o/oauth2/v2/auth")
                .buildUpon()
                .appendQueryParameter("client_id", client)
                .appendQueryParameter("redirect_uri", back)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("scope", asked)
                .appendQueryParameter("code_challenge", sum)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("prompt", if (account.isEmpty()) "select_account consent" else "consent")
                .apply { if (account.isNotEmpty()) appendQueryParameter("login_hint", account) }
                .build()
        Phone.onMain {
            val session =
                ASWebAuthenticationSession(NSURL.URLWithString(page.toString())!!, scheme) { url, error ->
                    held = null
                    val answer = url?.absoluteString?.let { Uri.parse(it).getQueryParameter("code") }
                    if (answer == null)
                        done(
                            Result.failure(
                                if (error?.code == ASWebAuthenticationSessionErrorCodeCanceledLogin) wrong(16)
                                else wrong(8, error?.localizedDescription)
                            )
                        )
                    else
                        MainScope().launch {
                            done(
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        val o =
                                            ask(
                                                "code" to answer,
                                                "code_verifier" to secret,
                                                "grant_type" to "authorization_code",
                                                "redirect_uri" to back,
                                            )
                                        val who = whose(o)
                                        o["refresh_token"]?.asString?.let {
                                            Keychain.keep("google.$who", it.toByteArray())
                                        }
                                        pass(who, o)
                                    }
                                }
                            )
                        }
                }
            val anchor =
                object : NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
                    override fun presentationAnchorForWebAuthenticationSession(
                        session: ASWebAuthenticationSession
                    ): ASPresentationAnchor = Phone.page.view.window!!
                }
            session.presentationContextProvider = anchor
            held = session to anchor
            session.start()
        }
    }

    /** A fresh pass for an account that has signed in before; null when the person has to be asked again. */
    fun again(account: String): Pass? {
        passes[account]?.let { if (it.until > nowMillis() + 60_000) return it }
        val key = Keychain.read("google.$account")?.decodeToString() ?: return null
        val o =
            try {
                ask("refresh_token" to key, "grant_type" to "refresh_token")
            } catch (e: ApiException) {
                if (e.statusCode != 4) throw e
                forget(account)
                return null
            }
        return pass(account, o)
    }

    private fun pass(account: String, o: JsonObject): Pass =
        Pass(account, o["access_token"]!!.asString, nowMillis() + (o["expires_in"]?.asLong ?: 3600) * 1000).also {
            passes[account] = it
        }

    /** The address, out of the note Google signs with every sign-in. */
    private fun whose(o: JsonObject): String {
        val note = o["id_token"]?.asString ?: throw wrong(8, "no address given")
        val body = Base64.decode(note.split('.')[1], Base64.URL_SAFE).decodeToString()
        return JsonParser.parseString(body).asJsonObject["email"]!!.asString
    }

    private fun ask(vararg what: Pair<String, String>): JsonObject {
        val form = FormBody.Builder().add("client_id", client)
        for ((k, v) in what) form.add(k, v)
        try {
            http
                .newCall(Request.Builder().url("https://oauth2.googleapis.com/token").post(form.build()).build())
                .execute()
                .use { r ->
                    val o = JsonParser.parseString(r.body.string()).asJsonObject
                    if (r.isSuccessful) return o
                    // The key is spent or was taken back: 4 is Google's own number for "sign in again".
                    if (o["error"]?.asString == "invalid_grant") throw wrong(4)
                    throw wrong(8, o["error_description"]?.asString ?: o["error"]?.asString)
                }
        } catch (e: IOException) {
            throw wrong(7, e.message)
        }
    }
}

fun google() {
    // Choosing an account is Google's own page here, which signs in to it as well.
    Doors.asking[AccountManager.CHOOSE] = { _, done ->
        GoogleDoor.signIn("", emptyList()) { r ->
            val p = r.getOrNull()
            done(
                if (p == null) ActivityResult(Activity.RESULT_CANCELED, null)
                else ActivityResult(Activity.RESULT_OK, Intent().putExtra(AccountManager.KEY_ACCOUNT_NAME, p.account))
            )
        }
    }
}
