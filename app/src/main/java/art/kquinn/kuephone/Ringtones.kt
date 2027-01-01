// v2027.1.1
package art.kquinn.kuephone

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * KuePhone's own ringtones: heard with a tap, and made the phone's, or one person's. The one chosen is copied into the
 * phone's Ringtones, so the phone rings with it whichever app answers calls, and it is in the phone's own list too.
 */
object Ringtones {
    class Tone(val name: String, val about: String, val sound: Int) {
        /** What it is called in the phone's own list. */
        val title = "Kue $name"
        val file = "$title.ogg"
    }

    val ALL =
        listOf(
            Tone("Low and clear", "Easiest to hear if high notes are hard", R.raw.ring_clear),
            Tone("Old telephone", "Two bells, ring ring", R.raw.ring_telephone),
            Tone("Marimba", "Warm and bouncy", R.raw.ring_marimba),
            Tone("Harp", "Running up the strings", R.raw.ring_harp),
            Tone("Jig", "A tin whistle tune", R.raw.ring_jig),
            Tone("Church bells", "Six bells in turn", R.raw.ring_bells),
            Tone("Music box", "A little waltz", R.raw.ring_musicbox),
            Tone("Sunrise", "Starts soft and grows", R.raw.ring_sunrise),
        )

    // What rings now

    private fun titleOf(context: Context, uri: Uri?): String =
        if (uri == null) ""
        else runCatching { RingtoneManager.getRingtone(context, uri)?.getTitle(context) }.getOrNull().orEmpty()

    /** The name of the phone's ringtone. Off the main thread. */
    fun now(context: Context): String =
        titleOf(
            context,
            runCatching { RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE) }
                .getOrNull(),
        )

    /** The name of [person]'s own ringtone; empty when they have the phone's. Off the main thread. */
    fun of(context: Context, person: Long): String = runCatching {
        context.contentResolver
            .query(
                ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, person),
                arrayOf(ContactsContract.Contacts.CUSTOM_RINGTONE),
                null,
                null,
                null,
            )
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }
        .getOrNull()
        ?.takeIf { it.isNotEmpty() }
        ?.let { titleOf(context, Uri.parse(it)).ifEmpty { "Their own" } }
        .orEmpty()

    /** A ringtone's name without the "Kue" that it has in the phone's list. */
    internal fun short(title: String): String = ALL.firstOrNull { it.title == title }?.name ?: title

    // Choosing one

    /** [tone] in the phone's Ringtones, put there the first time. Off the main thread. */
    private fun kept(context: Context, tone: Tone): Uri? {
        val r = context.contentResolver
        val new = Build.VERSION.SDK_INT >= 29
        val all =
            if (new) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        r.query(
                all,
                arrayOf(MediaStore.MediaColumns._ID),
                MediaStore.MediaColumns.DISPLAY_NAME + " = ? AND " + MediaStore.Audio.Media.IS_RINGTONE + " != 0",
                arrayOf(tone.file),
                null,
            )
            ?.use { c -> if (c.moveToFirst()) return ContentUris.withAppendedId(all, c.getLong(0)) }
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, tone.file)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/ogg")
                put(MediaStore.Audio.Media.TITLE, tone.title)
                put(MediaStore.Audio.Media.IS_RINGTONE, true)
                put(MediaStore.Audio.Media.IS_MUSIC, false)
            }
        if (!new) {
            @Suppress("DEPRECATION")
            val folder = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES)
            val f = File(folder.apply { mkdirs() }, tone.file)
            context.resources.openRawResource(tone.sound).use { from -> f.outputStream().use { from.copyTo(it) } }
            @Suppress("DEPRECATION") values.put(MediaStore.MediaColumns.DATA, f.path)
            return r.insert(all, values)
        }
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_RINGTONES)
        values.put(MediaStore.MediaColumns.IS_PENDING, 1)
        val uri = r.insert(all, values) ?: return null
        val out = r.openOutputStream(uri) ?: return null
        context.resources.openRawResource(tone.sound).use { from -> out.use { from.copyTo(it) } }
        r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri
    }

    private fun has(context: Context, permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Makes [tone] (null: the phone's) the ringtone of [person], or of the phone. Whether it took. */
    private fun set(context: Context, tone: Tone?, person: Long?): Boolean = runCatching {
        val uri = if (tone == null) null else kept(context, tone) ?: return false
        if (person == null) {
            if (uri == null) return false
            RingtoneManager.setActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE, uri)
            return now(context) == tone?.title
        }
        context.contentResolver.update(
            ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, person),
            ContentValues().apply { put(ContactsContract.Contacts.CUSTOM_RINGTONE, uri?.toString()) },
            null,
            null,
        ) > 0
    }
        .onFailure { Report.note("ringtone: " + it.message) }
        .getOrDefault(false)

    /** What Android still has to allow before a ringtone can be set; null when nothing. */
    private fun missing(context: Context, person: Long?): String? =
        when {
            Build.VERSION.SDK_INT < 29 && !has(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ->
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            person != null && !has(context, Manifest.permission.WRITE_CONTACTS) -> Manifest.permission.WRITE_CONTACTS
            person == null && !Settings.System.canWrite(context) -> Manifest.permission.WRITE_SETTINGS
            else -> null
        }

    /** Android's question for [permission]; the one for the phone's settings is a page of its own. */
    private fun allow(context: Context, permission: String) {
        if (permission != Manifest.permission.WRITE_SETTINGS) {
            Host.ask(permission)
            return
        }
        val page = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName))
        runCatching { context.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Report.note("ringtone: " + it.message) }
    }

    // Hearing one

    private var player: MediaPlayer? = null

    /** The sound playing now; 0 for none. */
    private var playing by mutableIntStateOf(0)

    fun stop() {
        player?.let { p -> runCatching { p.release() } }
        player = null
        playing = 0
    }

    /** Plays [tone] once, as loud as the phone rings; on a silent phone, as loud as its music. */
    private fun play(context: Context, tone: Tone) {
        stop()
        val sound = context.getSystemService(AudioManager::class.java)
        val silent =
            sound.ringerMode != AudioManager.RINGER_MODE_NORMAL || sound.getStreamVolume(AudioManager.STREAM_RING) == 0
        if (silent) Ui.say("This phone is on silent, so it won't ring out")
        val like =
            AudioAttributes.Builder()
                .setUsage(if (silent) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        player =
            runCatching { MediaPlayer.create(context, tone.sound, like, sound.generateAudioSessionId()) }
                .getOrNull()
                ?.apply {
                    setOnCompletionListener { stop() }
                    start()
                    playing = tone.sound
                }
    }

    // On the screen

    /** The way to them: for the phone, or for [person], called [name]. */
    @Composable
    fun Go(person: Long? = null, name: String = "") {
        val context = LocalContext.current
        val now by
            produceState("", person, Nav.resumes) {
                value =
                    withContext(Dispatchers.IO) {
                        if (person == null) short(now(context))
                        else short(of(context, person)).ifEmpty { "The phone's" }
                    }
            }
        KueSettings.Go("Ringtone", now, K.look, if (person == null) null else KueSettings.Icons.RING) {
            Nav.sheet = Sheet.Ringtone(person, name)
        }
    }

    /** All of them, for the phone, or for when [person], called [name], rings. */
    @Composable
    fun Choose(person: Long?, name: String) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var changes by remember { mutableIntStateOf(0) }
        // The one looked at, heard as it is tapped; and the one waiting for Android's yes.
        var looked by remember { mutableStateOf<Tone?>(null) }
        var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }
        val now by
            produceState<String?>(null, changes, Nav.resumes) {
                value = withContext(Dispatchers.IO) { if (person == null) now(context) else of(context, person) }
            }
        DisposableEffect(Unit) { onDispose { stop() } }
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { stop() }
        fun use(tone: Tone?) {
            val go = {
                scope.launch {
                    val done = withContext(Dispatchers.IO) { set(context, tone, person) }
                    changes++
                    stop()
                    val whose = if (person == null) "This phone" else name
                    Ui.say(
                        when {
                            !done -> "Android wouldn't change the ringtone"
                            tone == null -> "$whose rings like everyone else"
                            else -> "$whose rings with " + tone.name
                        }
                    )
                    looked = null
                }
                Unit
            }
            val ask = missing(context, person)
            if (ask == null) go()
            else {
                stop()
                waiting = go
                allow(context, ask)
            }
        }
        // Back from Android's question: with its yes, what was chosen is done.
        LaunchedEffect(Nav.resumes) {
            val go = waiting ?: return@LaunchedEffect
            val ask = missing(context, person)
            if (ask == null) {
                waiting = null
                go()
            }
        }
        Sheets.Frame(
            "Ringtone",
            { Sheets.Emblem(KueSettings.Icons.RING) },
            if (person == null) "Tap one to hear it" else "When $name rings",
        ) {
            val on = now ?: return@Frame
            if (person != null)
                More.ChoiceRow("The same as everyone", on.isEmpty(), picture = { Sign(KueSettings.Icons.RING) }) {
                    if (on.isNotEmpty()) use(null)
                }
            if (on.isNotEmpty() && ALL.none { it.title == on })
                More.ChoiceRow(on, true, "Now", picture = { Sign(KueSettings.Icons.RING) }) {}
            for (t in ALL) Column {
                val heard = playing == t.sound
                More.ChoiceRow(
                    t.name,
                    t.title == on,
                    t.about,
                    picture = { Sign(if (heard) PhoneIcons.PAUSE else PLAY) },
                ) {
                    looked = t
                    if (heard) stop() else play(context, t)
                }
                KueMotion.Fold(looked == t && t.title != on) {
                    Button(
                        if (person == null) "Use this ringtone" else "Use this for $name",
                        main = true,
                        modifier = Modifier.padding(start = 40.dp),
                    ) {
                        use(t)
                    }
                }
            }
            if (waiting != null && missing(context, person) == Manifest.permission.WRITE_SETTINGS)
                Words("Switch on \"Allow modifying system settings\", then come back.", 13, K.Soft)
            if (person == null)
                Sheets.LinkRow("The phone's other ringtones", picture = { Sign(KueSettings.Icons.GEAR) }) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
        }
    }

    /** A triangle, to play. */
    private const val PLAY = "M8 5.5l10.5 6.5L8 18.5z"

    @Composable private fun Sign(icon: String) = KueSettings.Icon(icon, 24.dp, K.Accent, 2f)
}
