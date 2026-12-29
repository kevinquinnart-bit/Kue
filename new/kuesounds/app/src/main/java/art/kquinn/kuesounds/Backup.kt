// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * A copy of KueSounds' settings and what it has worked out, kept in the music Drive as "KueSounds backup.zip": every
 * setting, playlists, favourites, the shows followed and where each episode got to, books, bookmarks, mixes, the alarm,
 * plays counted, songs' words, and the music's details as read and looked up (hours of work on a big collection). Not
 * the Google sign-in, the songs, books or covers. Made by itself once a day when the app is open, or when asked;
 * brought back from Settings on a new phone or after a reset.
 */
object Backup {
    const val FILE_NAME = "KueSounds backup.zip"
    private const val DAY_MS = 24 * 60 * 60_000L

    /** The files kept in the backup, by name in the app's own folder. */
    private val FILES =
        listOf("library.json", "changes.json", "podcast-shows.json", "ai-answers.json", "books.json", "plays-log.txt")
    /** Folders kept whole: every song's words, fetched once (Find by the words). */
    private val FOLDERS = listOf("lyrics2")
    /**
     * Every setting, but not the Google sign-in, which Drive file is used for syncing, the backup's own date, the crash
     * report or update notes.
     */
    private val NOT_KEPT = setOf("google", "sync", "backup", "crashlog", "kue-update", "updates-reopen")

    private fun settingGroups(): List<String> =
        (File(app.applicationInfo.dataDir, "shared_prefs").listFiles()?.map { it.name.removeSuffix(".xml") }.orEmpty())
            .filter {
                it !in NOT_KEPT &&
                    !it.startsWith("androidx.") &&
                    !it.startsWith("WorkManager") &&
                    !it.startsWith("com.google")
            }

    var busy by mutableStateOf("")
        private set

    var problem by mutableStateOf("")
        private set

    var lastAt by mutableStateOf(0L)
        private set

    private lateinit var app: Context
    private val gson = Gson()

    private fun prefs() = app.getSharedPreferences("backup", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        lastAt = prefs().getLong("lastAt", 0L)
    }

    /**
     * Backs up when it hasn't been done today. Off the main thread. Not while the music's details are unfinished (a
     * phone wiped or newly set up, still reading and looking up): its first daily backup then put a half-done library
     * in place of the full one in the Drive.
     */
    suspend fun ifDue() {
        if (System.currentTimeMillis() - lastAt < DAY_MS || !Net.online(app)) return
        val tracks = Scanner.data.tracks
        if (tracks.isEmpty() || Scanner.running || tracks.any { !it.tagged || !it.checked }) return
        runCatching { now() }
    }

    /** One kept copy of the backup in the Drive: Google keeps the earlier ones for about 30 days. */
    data class Saved(val revision: String, val at: Long, val size: Long)

    /** The backups the Drive still holds, newest first. Off the main thread. */
    suspend fun versions(): List<Saved> {
        val token = Google.token() ?: throw IOException("not signed in to Google")
        val id = find(token) ?: return emptyList()
        val url =
            "https://www.googleapis.com/drive/v3/files/$id/revisions?fields=revisions(id,modifiedTime,size)&pageSize=200"
        Drive.http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build()).execute().use {
            r ->
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to listing the backups")
            val list =
                JsonParser.parseString(r.body.string()).asJsonObject.getAsJsonArray("revisions") ?: return emptyList()
            return list
                .map { it.asJsonObject }
                .map { o ->
                    Saved(
                        o.get("id").asString,
                        runCatching { Instant.parse(o.get("modifiedTime").asString).toEpochMilli() }.getOrDefault(0L),
                        o.get("size")?.asString?.toLongOrNull() ?: 0L,
                    )
                }
                .sortedByDescending { it.at }
        }
    }

    /** Makes the backup and puts it in the Drive, in place of the last one. Off the main thread. */
    suspend fun now() {
        if (busy.isNotEmpty()) return
        busy = "Backing up…"
        problem = ""
        try {
            val token = Google.token() ?: throw IOException("not signed in to Google")
            val zip = File(app.cacheDir, "backup.zip")
            make(zip)
            val id = find(token)
            if (id == null) create(zip, token) else replace(id, zip, token)
            zip.delete()
            lastAt = System.currentTimeMillis()
            prefs().edit().putLong("lastAt", lastAt).apply()
        } catch (e: Exception) {
            problem = "The backup didn't finish: " + (e.message ?: e.javaClass.simpleName)
            throw e
        } finally {
            busy = ""
        }
    }

    private fun make(zip: File) {
        ZipOutputStream(zip.outputStream()).use { out ->
            for (name in FILES) {
                val f = File(app.filesDir, name)
                if (!f.exists()) continue
                out.putNextEntry(ZipEntry(name))
                f.inputStream().use { it.copyTo(out) }
                out.closeEntry()
            }
            for (dir in FOLDERS) {
                File(app.filesDir, dir).listFiles()?.forEach { f ->
                    out.putNextEntry(ZipEntry(dir + "/" + f.name))
                    f.inputStream().use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
            // Each setting with its kind, so it comes back the same.
            val settings = JsonObject()
            for (group in settingGroups()) {
                val g = JsonObject()
                for ((k, v) in app.getSharedPreferences(group, Context.MODE_PRIVATE).all) {
                    val one = JsonObject()
                    when (v) {
                        is Boolean -> {
                            one.addProperty("t", "b")
                            one.addProperty("v", v)
                        }
                        is Int -> {
                            one.addProperty("t", "i")
                            one.addProperty("v", v)
                        }
                        is Long -> {
                            one.addProperty("t", "l")
                            one.addProperty("v", v)
                        }
                        is Float -> {
                            one.addProperty("t", "f")
                            one.addProperty("v", v)
                        }
                        is String -> {
                            one.addProperty("t", "s")
                            one.addProperty("v", v)
                        }
                        is Set<*> -> {
                            one.addProperty("t", "ss")
                            one.add("v", JsonArray().apply { v.forEach { add(it.toString()) } })
                        }
                        else -> continue
                    }
                    g.add(k, one)
                }
                settings.add(group, g)
            }
            out.putNextEntry(ZipEntry("settings.json"))
            out.write(gson.toJson(settings).toByteArray())
            out.closeEntry()
        }
    }

    /** Brings the Drive's backup back over what is here, then starts KueSounds again. Off the main thread. */
    suspend fun restore(revision: String? = null): Boolean {
        busy = "Bringing back the backup…"
        problem = ""
        try {
            val token = Google.token() ?: throw IOException("not signed in to Google")
            val id =
                find(token)
                    ?: run {
                        problem = "There is no backup in your Drive yet."
                        return false
                    }
            val zip = File(app.cacheDir, "restore.zip")
            // The newest, or an earlier one picked by its date.
            val url =
                if (revision == null) Drive.mediaUrl(id)
                else "https://www.googleapis.com/drive/v3/files/$id/revisions/$revision?alt=media"
            Drive.http
                .newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build())
                .execute()
                .use { r ->
                    if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code)
                    zip.outputStream().use { r.body.byteStream().copyTo(it) }
                }
            ZipInputStream(zip.inputStream()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    val name = entry.name
                    when {
                        name == "settings.json" -> putSettings(input.readBytes().toString(Charsets.UTF_8))
                        name in FILES -> File(app.filesDir, name).outputStream().use { input.copyTo(it) }
                        FOLDERS.any { name.startsWith("$it/") } && !name.contains("..") ->
                            File(app.filesDir, name)
                                .apply { parentFile?.mkdirs() }
                                .outputStream()
                                .use { input.copyTo(it) }
                    }
                }
            }
            zip.delete()
            return true
        } catch (e: Exception) {
            problem = "The backup couldn't be brought back: " + (e.message ?: e.javaClass.simpleName)
            return false
        } finally {
            busy = ""
        }
    }

    private fun putSettings(json: String) {
        val all = JsonParser.parseString(json).asJsonObject
        for (group in all.keySet()) {
            if (group in NOT_KEPT) continue
            val edit = app.getSharedPreferences(group, Context.MODE_PRIVATE).edit().clear()
            val g = all.getAsJsonObject(group)
            for (k in g.keySet()) {
                val one = g.getAsJsonObject(k)
                val v = one.get("v")
                when (one.get("t").asString) {
                    "b" -> edit.putBoolean(k, v.asBoolean)
                    "i" -> edit.putInt(k, v.asInt)
                    "l" -> edit.putLong(k, v.asLong)
                    "f" -> edit.putFloat(k, v.asFloat)
                    "s" -> edit.putString(k, v.asString)
                    "ss" -> edit.putStringSet(k, v.asJsonArray.map { it.asString }.toSet())
                }
            }
            edit.commit()
        }
    }

    /** Starts KueSounds afresh, so everything brought back is read in. */
    fun restart(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        context.startActivity(Intent.makeRestartActivityTask(launch.component))
        Runtime.getRuntime().exit(0)
    }

    private fun find(token: String): String? {
        val url =
            Drive.API +
                "?q=" +
                URLEncoder.encode("name = '$FILE_NAME' and trashed = false", "UTF-8") +
                "&fields=files(id)&spaces=drive"
        Drive.http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build()).execute().use {
            r ->
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to finding the backup")
            return Drive.parsePage(r.body.string()).files.firstOrNull()?.id
        }
    }

    private fun create(zip: File, token: String) {
        val meta =
            "{\"name\":\"$FILE_NAME\",\"mimeType\":\"application/zip\"}"
                .toRequestBody("application/json; charset=UTF-8".toMediaType())
        val body =
            MultipartBody.Builder()
                .setType("multipart/related".toMediaType())
                .addPart(meta)
                .addPart(zip.asRequestBody("application/zip".toMediaType()))
                .build()
        val request =
            Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id")
                .header("Authorization", "Bearer $token")
                .post(body)
                .build()
        Drive.http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to saving the backup")
        }
    }

    private fun replace(id: String, zip: File, token: String) {
        val request =
            Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files/$id?uploadType=media")
                .header("Authorization", "Bearer $token")
                .patch(zip.asRequestBody("application/zip".toMediaType()))
                .build()
        Drive.http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Google Drive answered " + r.code + " to saving the backup")
        }
    }
}
