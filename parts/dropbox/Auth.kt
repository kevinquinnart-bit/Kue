// v2026.12.25
package com.dropbox.core.android

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.Lifecycle
import com.dropbox.core.DbxRequestConfig
import com.dropbox.core.oauth.DbxCredential
import java.lang.Thread
import java.security.MessageDigest
import java.security.SecureRandom
import kue.base.Phone
import kue.base.SignInPage

object Auth {
    private var got: DbxCredential? = null

    private fun code(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    /** Shows Dropbox's page. What it gives is there for the app to take as it comes back to the front. */
    fun startOAuth2PKCE(
        context: Context,
        key: String,
        config: DbxRequestConfig,
        host: Any?,
        scopes: Collection<String>?,
        granted: Any?,
    ) {
        got = null
        val secret = code(ByteArray(48).also { SecureRandom().nextBytes(it) })
        val sum = code(MessageDigest.getInstance("SHA-256").digest(secret.encodeToByteArray()))
        val back = "db-$key://2/token"
        val page =
            Uri.parse("https://www.dropbox.com/oauth2/authorize")
                .buildUpon()
                .appendQueryParameter("client_id", key)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("token_access_type", "offline")
                .appendQueryParameter("code_challenge", sum)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("redirect_uri", back)
                .apply { scopes?.let { appendQueryParameter("scope", it.joinToString(" ")) } }
                .build()
        SignInPage.open(page.toString(), "db-$key") { to ->
            Thread {
                val answer = to?.getQueryParameter("code")
                if (answer != null) got = runCatching { swap(answer, secret, back, key) }.getOrNull()
                Phone.onMain { returned() }
            }
                .start()
        }
    }

    private fun swap(answer: String, secret: String, back: String, key: String): DbxCredential {
        val o =
            DbxCredential.ask(
                "grant_type" to "authorization_code",
                "code" to answer,
                "code_verifier" to secret,
                "redirect_uri" to back,
                "client_id" to key,
            )
        return DbxCredential(
            o["access_token"]!!.asString,
            DbxCredential.until(o),
            o["refresh_token"]?.asString,
            key,
        )
    }

    /** The app looks for its answer when it comes to the front, which the page over it doesn't make it do. */
    private fun returned() {
        Phone.activity?.move(Lifecycle.Event.ON_PAUSE)
        Phone.activity?.move(Lifecycle.Event.ON_RESUME)
    }

    fun getDbxCredential(): DbxCredential? = got
}
