// v2026.12.25
package com.dropbox.core.oauth

import com.dropbox.core.DbxRequestConfig
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.lang.System
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

class DbxRefreshResult internal constructor(val accessToken: String, val expiresAt: Long)

/** What Dropbox gives after a sign-in: a pass for a few hours, and a key to have a fresh one. */
class DbxCredential(
    val accessToken: String,
    val expiresAt: Long?,
    val refreshToken: String?,
    val appKey: String?,
) {
    fun refresh(config: DbxRequestConfig): DbxRefreshResult {
        val o =
            ask(
                "grant_type" to "refresh_token",
                "refresh_token" to refreshToken.orEmpty(),
                "client_id" to appKey.orEmpty(),
            )
        return DbxRefreshResult(o["access_token"]!!.asString, until(o))
    }

    object Writer {
        fun writeToString(c: DbxCredential): String =
            JsonObject()
                .apply {
                    addProperty("access_token", c.accessToken)
                    c.expiresAt?.let { addProperty("expires_at", it) }
                    c.refreshToken?.let { addProperty("refresh_token", it) }
                    c.appKey?.let { addProperty("app_key", it) }
                }
                .toString()
    }

    object Reader {
        fun readFully(text: String): DbxCredential {
            val o = JsonParser.parseString(text).asJsonObject
            return DbxCredential(
                o["access_token"]!!.asString,
                o["expires_at"]?.asLong,
                o["refresh_token"]?.asString,
                o["app_key"]?.asString,
            )
        }
    }

    internal companion object {
        private val http by lazy { OkHttpClient() }

        fun until(o: JsonObject): Long = System.currentTimeMillis() + (o["expires_in"]?.asLong ?: 14_400) * 1000

        fun ask(vararg what: Pair<String, String>): JsonObject {
            val form = FormBody.Builder()
            for ((k, v) in what) form.add(k, v)
            val to = Request.Builder().url("https://api.dropboxapi.com/oauth2/token").post(form.build()).build()
            http.newCall(to).execute().use { r ->
                val text = r.body.string()
                if (!r.isSuccessful) throw IOException("Dropbox answered " + r.code)
                return JsonParser.parseString(text).asJsonObject
            }
        }
    }
}
