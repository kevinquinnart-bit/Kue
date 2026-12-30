// v2026.12.31
package art.kquinn.kuediary

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale

/** Out of the diary to other apps: maps, video calls, messages, and an entry handed to someone. */
object Reach {
    /** A map of [place] in whichever maps app the phone has. */
    fun map(place: String): String =
        "https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(place.replace('\n', ' '))

    private fun go(context: Context, intent: Intent, sorry: String) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Diary.told = sorry
        }
    }

    fun open(context: Context, address: String) =
        go(context, Intent(Intent.ACTION_VIEW, Uri.parse(address)), "There's no app here to open that")

    /** [text] sent by any app the person picks. */
    fun say(context: Context, text: String, subject: String = "") =
        go(
            context,
            Intent.createChooser(
                Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, text)
                    .apply { if (subject.isNotEmpty()) putExtra(Intent.EXTRA_SUBJECT, subject) },
                null,
            ),
            "There's no app here to send that",
        )

    /** [e] written out for someone to read. */
    fun words(e: Event): String =
        listOfNotNull(
                e.title,
                Say.whenOf(e),
                e.place.takeIf { it.isNotBlank() },
                Links.of(e)?.second,
                e.notes.takeIf { it.isNotBlank() && !e.sealed },
            )
            .joinToString("\n")

    /** A file of [text] others can open, made in the folder for passing files on. */
    private fun file(context: Context, name: String, text: String): Uri {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val f = File(dir, name)
        f.writeText(text)
        return FileProvider.getUriForFile(context, context.packageName + ".files", f)
    }

    /** An invite to [e], as mail to its guests with the calendar file every calendar can add it from. */
    fun invite(context: Context, e: Event) {
        val from = Ways.email.trim()
        val ics = Ics.write(listOf(e.copy(notes = if (e.sealed) "" else e.notes)), if (from.isEmpty()) "PUBLISH" else "REQUEST", from = from)
        val uri = file(context, "invite.ics", ics)
        val to = e.guests.map { Ics.address(it) }.filter { it.isNotEmpty() }.toTypedArray()
        send(context, uri, "text/calendar", to, e.title, words(e))
    }

    private fun send(context: Context, uri: Uri, type: String, to: Array<String>, subject: String, text: String) =
        go(
            context,
            Intent.createChooser(
                Intent(Intent.ACTION_SEND)
                    .setType(type)
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_SUBJECT, subject)
                    .putExtra(Intent.EXTRA_TEXT, text)
                    .apply {
                        if (to.isNotEmpty()) putExtra(Intent.EXTRA_EMAIL, to)
                        clipData = ClipData.newRawUri("", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                null,
            ),
            "There's no app here to send that",
        )

    // Files kept with an entry: tickets, letters, bookings

    private fun folder(context: Context, uid: String) =
        File(File(context.filesDir, "with"), uid.replace(Regex("[^A-Za-z0-9.-]+"), "_").take(120))

    /** [from] copied in beside entry [uid]; its name there, or null when it couldn't be. */
    fun keep(context: Context, uid: String, from: Uri): String? = runCatching {
        val name =
            context.contentResolver.query(from, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.moveToFirst()) c.getString(i) else null
            } ?: from.lastPathSegment ?: "file"
        val dir = folder(context, uid).apply { mkdirs() }
        val plain = name.substringAfterLast('/').ifBlank { "file" }.take(80)
        val f =
            generateSequence(0) { it + 1 }
                .map { n -> File(dir, if (n == 0) plain else "$n $plain") }
                .first { !it.exists() }
        context.contentResolver.openInputStream(from)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
        f.name
    }
        .onFailure { Report.note("file with an entry: " + it.message) }
        .getOrNull()

    fun drop(context: Context, uid: String, name: String) {
        File(folder(context, uid), name).delete()
    }

    fun openFile(context: Context, uid: String, name: String) {
        val f = File(folder(context, uid), name)
        if (!f.exists()) {
            Diary.told = "That file isn't on this phone"
            return
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
        val type =
            android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
        go(
            context,
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "There's no app here to open that",
        )
    }
}

/** The day read out loud, in the phone's own voice. */
object Aloud {
    var speaking by mutableStateOf(false)
        private set

    private var voice: TextToSpeech? = null

    fun say(context: Context, text: String) {
        if (speaking) return stop()
        speaking = true
        val then = {
            voice?.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}

                    override fun onDone(id: String?) {
                        speaking = false
                    }

                    @Deprecated("Still asked for")
                    override fun onError(id: String?) {
                        speaking = false
                    }
                }
            )
            voice?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "day")
            Unit
        }
        if (voice != null) then()
        else
            voice =
                TextToSpeech(context.applicationContext) { ok ->
                    if (ok == TextToSpeech.SUCCESS) {
                        voice?.language = Locale.UK
                        then()
                    } else {
                        speaking = false
                        voice = null
                        Diary.told = "This phone has no voice to read with"
                    }
                }
    }

    fun stop() {
        voice?.stop()
        speaking = false
    }
}
