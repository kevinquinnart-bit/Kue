// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Where music, books and podcasts come from: for every account and part, how many were found the last time it was
 * looked through, when, and what went wrong if anything did. Shown in Settings › Account › Where things come from, and
 * on each book.
 */
object Sources {
    data class Result(val where: String, val part: String, val found: Int, val problem: String, val at: Long)

    private lateinit var app: Context
    private val gson = Gson()

    var results by mutableStateOf<List<Result>>(emptyList())
        private set

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        results =
            runCatching {
                gson.fromJson<List<Result>>(
                    app.getSharedPreferences("sources", Context.MODE_PRIVATE).getString("results", "[]"),
                    object : TypeToken<List<Result>>() {}.type,
                )
            }
                .getOrNull()
                ?.filter { it.part != "recordings" } ?: emptyList()
    }

    /** The last look through [where] for [part]: [found] of them, or [problem] when it couldn't be read. */
    fun record(where: String, part: String, found: Int, problem: String = "") {
        if (!::app.isInitialized) return
        // "signed out" from a Google account says why, in Google's terms.
        val problem =
            if (problem.contains("signed out", ignoreCase = true) && where.startsWith("Google: ")) {
                Google.whyNot(where.removePrefix("Google: ").takeIf { it != Google.email }.orEmpty()).ifEmpty {
                    problem
                }
            } else problem
        val now = Result(where, part, found, problem, System.currentTimeMillis())
        val list =
            (results.filter { !(it.where == where && it.part == part) } + now).sortedWith(
                compareBy({ it.where }, { it.part })
            )
        results = list
        runCatching {
            app.getSharedPreferences("sources", Context.MODE_PRIVATE)
                .edit()
                .putString("results", gson.toJson(list))
                .apply()
        }
    }

    /** What the main Google account is called. */
    fun mainName(): String = "Google: " + Google.email.ifBlank { "your Drive" }

    /** Which account a file is in, by its id, in plain words. */
    fun whereFrom(fileId: String): String =
        when {
            Dav.isDav(fileId) ->
                Dav.accounts().firstOrNull { a -> Dav.urlOf(fileId).startsWith(a.base) }?.label ?: "A WebDAV account"
            Dbx.isDbx(fileId) -> "Dropbox: " + (Dbx.labelOf(fileId) ?: "account")
            Odr.isOdr(fileId) -> "OneDrive: " + (Odr.labelOf(fileId) ?: "account")
            Google.ownerOf(fileId) != null -> "Google: " + Google.ownerOf(fileId)
            else -> mainName()
        }

    /** Which account a book's files are in; "On this phone" for ones added from the phone. */
    fun whereFrom(b: Books.Book): String {
        val src = b.parts.firstOrNull()?.src ?: b.src
        return if (src.startsWith("drive:")) whereFrom(src.removePrefix("drive:"))
        else if (b.from == "Drive") mainName() else b.from.ifEmpty { "On this phone" }
    }
}
