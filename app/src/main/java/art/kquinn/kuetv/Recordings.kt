// v2026.12.24
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * The recordings kept on this TV or phone, and the copying of them to Google Drive.
 *
 * A finished recording waits here until Google Drive is signed in. It is then copied to Drive and, once it is safely
 * there, removed from here. Copying only runs while nothing is playing, so it never competes with the picture for the
 * internet connection, and it carries on from where it stopped.
 *
 * Drive is tidied by itself: recordings older than the chosen time are deleted for good, ones already in Drive's bin
 * are emptied out, and the oldest go first whenever the Google account would pass 80% full.
 */
object Recordings {
    /** Goes up whenever the recordings here or in Drive may have changed, so the screen looks again. */
    var changes by mutableIntStateOf(0)
        private set

    /** The file being copied to Drive now, and how far it has got, 0 to 100; null when none is. */
    var copying by mutableStateOf<Pair<String, Int>?>(null)
        private set

    /** Why copying to Drive last stopped; null when it didn't fail. */
    var problem by mutableStateOf<String?>(null)
        private set

    /** What the last tidy-up of Drive did, to show on the Recordings screen; null when it did nothing yet. */
    var tidied by mutableStateOf<String?>(null)
        private set

    /** How long recordings are kept in Drive. The last choice means no age limit: only the 80% rule. */
    val keeps = listOf("7 days", "14 days", "30 days", "90 days", "until room is needed")
    private val keepDays = listOf(7, 14, 30, 90, 0)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("recordings", Context.MODE_PRIVATE)

    /** Which of [keeps] is chosen; 30 days unless changed. */
    fun keep(context: Context): Int = prefs(context).getInt("keep", 2).coerceIn(0, keeps.size - 1)

    fun keep(context: Context, value: Int) {
        prefs(context).edit().putInt("keep", value).apply()
        changes++
    }

    /** True while the player is open. Copying waits. */
    @Volatile var playing = false

    /** The file being recorded right now; it is not copied until it is finished. */
    @Volatile var recordingNow: File? = null

    /** Files that programmes set to record are being written to right now. */
    val timedNow: MutableSet<File> = ConcurrentHashMap.newKeySet()

    @Volatile private var working = false

    fun folder(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings").also { it.mkdirs() }

    /** The recordings on this TV or phone, newest first. */
    fun here(context: Context): List<File> =
        folder(context)
            .listFiles { f -> f.isFile && f.name.endsWith(".ts") }
            .orEmpty()
            .sortedByDescending { it.lastModified() }

    /** A new file for a recording of [channel], named so it reads well in Drive. */
    fun newFile(context: Context, channel: String): File {
        val name =
            channel.replace(Regex("[^\\p{L}\\p{N} +&'.-]+"), " ").replace(Regex("\\s+"), " ").trim().take(60).ifEmpty {
                "Recording"
            }
        val at = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())
        return File(folder(context), "$name $at.ts")
    }

    fun drive(context: Context): Drive {
        val prefs = context.applicationContext.getSharedPreferences("drive", Context.MODE_PRIVATE)
        val keep =
            object : Keep {
                override fun get(key: String): String? = prefs.getString(key, null)

                override fun put(key: String, value: String?) {
                    prefs.edit().apply { if (value == null) remove(key) else putString(key, value) }.apply()
                }
            }
        return Drive(keep, BuildConfig.DRIVE_CLIENT_ID, BuildConfig.DRIVE_CLIENT_SECRET)
    }

    fun changed() {
        changes++
    }

    private fun gb(bytes: Long): String = String.format(Locale.UK, "%.1f GB", bytes / 1_073_741_824.0)

    /**
     * Tidies Drive so [need] more bytes fit: empties KueTV's recordings out of Drive's bin, then deletes the ones
     * [Drive.plan] picks. Returns false when there still isn't room.
     */
    private fun tidy(app: Context, drive: Drive, need: Long): Boolean {
        // How full it is before anything is deleted, so Google catching up late can't count anything twice.
        val space = drive.space()
        val binned = drive.binned()
        var freed = 0L
        for (r in binned) {
            drive.remove(r.id)
            freed += r.size
        }
        val plan =
            Drive.plan(
                drive.list(),
                System.currentTimeMillis(),
                keepDays[keep(app)],
                space?.let { Drive.Space(it.used - freed, it.limit) },
                need,
            )
        for (r in plan.remove) {
            drive.remove(r.id)
            freed += r.size
        }
        val gone = binned.size + plan.remove.size
        if (gone > 0) {
            val said =
                "Google Drive tidied: " +
                    gone +
                    (if (gone == 1) " old recording" else " old recordings") +
                    " deleted, " +
                    gb(freed) +
                    " freed."
            Report.note("Drive", said)
            tidied = said
            changes++
        }
        return plan.room
    }

    /** Starts copying whatever is waiting, unless it is already being copied or Drive isn't signed in. */
    @Synchronized
    fun wake(context: Context) {
        val app = context.applicationContext
        val drive = drive(app)
        if (working || !drive.isSetUp || !drive.signedIn) return
        working = true
        Thread(
                {
                    var held = false
                    try {
                        problem = null
                        // Not while something plays: it may be a recording from Drive.
                        if (!playing) tidy(app, drive, 0)
                        while (true) {
                            val waiting = here(app).filter { it != recordingNow && it !in timedNow }
                            // A file with nothing in it is no recording.
                            waiting.filter { it.length() == 0L }.forEach { it.delete() }
                            // Oldest first, so they reach Drive in the order they were made.
                            val next = waiting.lastOrNull { it.length() > 0 } ?: break
                            // There is something to copy: ask Android to keep the app going if its screens are closed.
                            if (!held) {
                                held = true
                                CopyService.hold(app)
                            }
                            if (playing) {
                                Thread.sleep(5_000)
                                continue
                            }
                            if (!tidy(app, drive, next.length())) {
                                throw DriveProblem(
                                    "Your Google storage is too full for more recordings, even with the old ones deleted. Recordings stay here until there is room."
                                )
                            }
                            val total = next.length().coerceAtLeast(1)
                            val done =
                                drive.upload(next, paused = { playing }) { sent ->
                                    copying = next.name to (sent * 100 / total).toInt()
                                }
                            copying = null
                            if (done) {
                                Report.note("Drive", "copied: " + next.name + ", " + total / (1024 * 1024) + " MB")
                                next.delete()
                                changes++
                            }
                        }
                    } catch (e: DriveProblem) {
                        Report.note("Drive", "copying stopped: " + e.message)
                        problem = e.message
                    } catch (e: Exception) {
                        Report.note("Drive", "copying stopped: " + e.javaClass.name + " · " + e.message)
                        problem = "Copying to Google Drive stopped. It will carry on next time."
                    } finally {
                        if (held) CopyService.release(app)
                        copying = null
                        working = false
                        changes++
                    }
                },
                "kuetv-drive",
            )
            .start()
    }
}
