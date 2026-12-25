// v2026.12.25
package com.google.android.gms.auth.api.identity

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Parcelable
import androidx.activity.result.ActivityResult
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.common.api.Status
import com.google.android.gms.tasks.Task
import kue.parts.GoogleDoor

class AuthorizationRequest private constructor(internal val scopes: List<Scope>, internal val account: Account?) {
    class Builder internal constructor() {
        private var scopes: List<Scope> = emptyList()
        private var account: Account? = null

        fun setRequestedScopes(to: List<Scope>): Builder = apply { scopes = to }

        fun setAccount(to: Account): Builder = apply { account = to }

        fun build(): AuthorizationRequest = AuthorizationRequest(scopes, account)
    }

    companion object {
        fun builder(): Builder = Builder()
    }
}

class AuthorizationResult internal constructor(val accessToken: String?, val pendingIntent: PendingIntent?) :
    Parcelable {
    val grantedScopes: List<String>
        get() = emptyList()

    fun hasResolution(): Boolean = pendingIntent != null
}

/** Carries what went wrong on Google's page back to who asked for it. */
internal class Refused(val why: Throwable) : Parcelable

class AuthorizationClient internal constructor(private val context: Context) {
    fun authorize(asked: AuthorizationRequest): Task<AuthorizationResult> = Task {
        val who = asked.account?.name.orEmpty()
        val pass = if (who.isEmpty()) null else GoogleDoor.again(who)
        if (pass != null) return@Task AuthorizationResult(pass.token, null)
        val page = PendingIntent.getActivity(context, 0, Intent("kue.google"), 0)
        page.asks = { done ->
            GoogleDoor.signIn(who, asked.scopes.map { it.scopeUri }) { r ->
                val data = Intent()
                r.onSuccess { data.putExtra("result", AuthorizationResult(it.token, null)) }
                    .onFailure { data.putExtra("refused", Refused(it)) }
                done(ActivityResult(if (r.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, data))
            }
        }
        AuthorizationResult(null, page)
    }

    fun getAuthorizationResultFromIntent(data: Intent?): AuthorizationResult {
        (data?.getParcelableExtra("result") as? AuthorizationResult)?.let {
            return it
        }
        val why = (data?.getParcelableExtra("refused") as? Refused)?.why
        throw why as? ApiException ?: ApiException(Status(if (why == null) 16 else 8, why?.message))
    }
}

object Identity {
    fun getAuthorizationClient(context: Context): AuthorizationClient = AuthorizationClient(context)
}
