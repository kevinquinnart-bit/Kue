// v2027.1.1.1
package art.kquinn.kuephone

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import art.kquinn.kuephone.KueSettings.surface
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Ringing, texting and hearing messages by voice. The phone's own speech service listens, on the phone itself where it
 * can; nothing said is kept.
 */
object Voice {
    const val KEY = "fn_voice"
    const val READ = "fn_read"

    // What is set

    /** Speaks its side of it; off, it shows it only. */
    var speaks by mutableStateOf(true)
        private set

    /** How fast it speaks: 0 very slow, 1 slow, 2 as the phone does. */
    var speed by mutableIntStateOf(1)
        private set

    /** How long there is to answer, of [WAITS]; null until it is chosen: longest on the Simple home screen. */
    private var given by mutableStateOf<Int?>(null)
    private val patience: Int
        get() = given ?: if (SimpleLayout.on) 2 else 1

    /** Seconds to begin to answer in, before it is asked again. */
    private val WAITS = listOf(10, 20, 30)

    /** Messages go by WhatsApp rather than as texts. */
    var whatsapp by mutableStateOf(false)
        private set

    /** New messages read out as they come: 0 no, 1 from people on quick dial, 2 from everyone. */
    var readNew by mutableStateOf(0)
        private set

    /** Listens for a moment when the phone is opened to the home screen. */
    var onOpen by mutableStateOf(false)
        private set

    private var onDevice = true

    private fun prefs(context: Context) = context.getSharedPreferences("voice", Context.MODE_PRIVATE)

    fun load(context: Context) =
        prefs(context).let { p ->
            speaks = p.getBoolean("speaks", true)
            speed = p.getInt("speed", if (p.getBoolean("slow", true)) 1 else 2).coerceIn(0, 2)
            given = if (p.contains("wait")) p.getInt("wait", 1).coerceIn(0, 2) else null
            whatsapp = p.getBoolean("whatsapp", false)
            readNew = p.getInt("readNew", 0).coerceIn(0, 2)
            onOpen = p.getBoolean("onOpen", false)
            onDevice = p.getBoolean("onDevice", true)
        }

    private fun save(context: Context) =
        prefs(context)
            .edit()
            .putBoolean("speaks", speaks)
            .putInt("speed", speed)
            .apply { given?.let { putInt("wait", it) } }
            .putBoolean("whatsapp", whatsapp)
            .putInt("readNew", readNew)
            .putBoolean("onOpen", onOpen)
            .putBoolean("onDevice", onDevice)
            .apply()

    /** As the Simple home screen has it: spoken slowly, and listening as the phone is opened. */
    fun simple(context: Context) {
        speaks = true
        speed = 1
        onOpen = true
        save(context)
    }

    private fun has(context: Context, permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    // The talk on the screen

    var talk by mutableStateOf<VoiceTalk?>(null)
        private set

    var listening by mutableStateOf(false)
        private set

    /** The phone is speaking: it is their turn to listen. */
    var speaking by mutableStateOf(false)
        private set

    /** Listening quietly on the open home screen, with no screen of its own. */
    var waitingFor by mutableStateOf(false)
        private set

    /** What the pill says when it can't listen as the phone is opened, for a moment; empty when all is well. */
    private var cant by mutableStateOf("")
    /** Why it couldn't listen the last time the phone was opened. */
    private var trouble by mutableStateOf("")
    private var saidNeeds = false
    private var heardSoFar by mutableStateOf("")
    private var loud by mutableFloatStateOf(0f)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    /** The phone has just been opened and it is about to listen. */
    private var about = false
    /** Tapped, and waiting for Android's yes before it starts. */
    private var then: ((Context) -> Unit)? = null

    /** The code of the question to Android when one of KuePhone's other windows asks it. */
    const val ASK = 4713

    /** The Voice button: asks who to call. The Read out button ([ask] is Read): reads what is waiting. */
    fun start(context: Context, ask: VoiceWords.Ask? = null) {
        val app = context.applicationContext
        val needs =
            if (ask == VoiceWords.Ask.Read) emptyList()
            else listOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS)
        ready(context, needs, { start(it, ask) }) {
            run(app) { t ->
                if (ask == null || ask == VoiceWords.Ask.Read) lookForMessages(app)
                t.run(ask)
            }
        }
    }

    /** A message to [who] and nobody else, said aloud, read back and agreed to. [go] sends it, and says how it went. */
    fun write(context: Context, who: VoiceWords.Who, go: suspend (String) -> VoiceTalk.Sent) {
        ready(context, listOf(Manifest.permission.RECORD_AUDIO), { write(it, who, go) }) {
            run(context.applicationContext) { it.write(who, go) }
        }
    }

    /** Does [go] when the phone can listen and may; else Android is asked first, and [again] comes after its yes. */
    private fun ready(context: Context, needs: List<String>, again: (Context) -> Unit, go: () -> Unit) {
        then = null
        val need = needs.firstOrNull { !has(context, it) }
        if (need != null) {
            then = again
            if (context is TextsActivity) context.requestPermissions(arrayOf(need), ASK) else Host.ask(need)
        } else if (needs.isNotEmpty() && !SpeechRecognizer.isRecognitionAvailable(context))
            tell(context, "This phone has no speech service. Google's app adds one.")
        else go()
    }

    private fun tell(context: Context, words: String) = if (context is TextsActivity) Boot.say(words) else Ui.say(words)

    /** Android's answer is in: on with what was tapped. */
    fun permitted(context: Context, yes: Boolean) {
        val t = then ?: return
        then = null
        if (yes) t(context)
        else if (context is TextsActivity) Boot.say("Voice needs the microphone") else Nav.sheet = Sheet.Voice
    }

    private fun run(app: Context, go: suspend (VoiceTalk) -> Unit) {
        stop()
        Nav.sheet = null
        val t = VoiceTalk(PhoneDoer(app))
        talk = t
        heardSoFar = ""
        job = scope.launch {
            val sound = Sound(app).also { it.take() }
            try {
                go(t)
            } catch (e: Deaf) {
                t.fail("I can't listen just now. Check the phone is on the internet.")
            } finally {
                sound.give()
            }
            // Stopped or told no: the screen goes at once. Done: in a moment. Else it stays a while, to try again.
            if (t.went && !t.cleared) delay(1500)
            if ((t.went || t.cleared) && talk === t) talk = null
        }
    }

    /** What has come in, read afresh: the phone's notifications, connected again if need be, and its unread texts. */
    private suspend fun lookForMessages(app: Context) {
        Dots.wake(app)
        if (Dots.allowed(app)) withTimeoutOrNull(1_500) { while (!Dots.connected) delay(50) }
        Messages.texts = withContext(Dispatchers.IO) { Texts.unread(app) }
    }

    /** The phone's speech service wouldn't listen at all. */
    private class Deaf : Exception()

    fun again(context: Context) = start(context)

    fun stop() {
        job?.cancel()
        job = null
        talk = null
        about = false
        waitingFor = false
        cant = ""
        listening = false
        Ear.stop()
        Mouth.stop()
    }

    /**
     * The phone has just been opened to the home screen: listens a little for "call Mary", and says nothing unless it
     * hears it.
     */
    fun opened(context: Context) {
        if (!onOpen || talk != null || Sos.talk != null || about || waitingFor) return
        val app = context.applicationContext
        needs(app)?.let { n ->
            // Said once, not at every opening; the reason stays in Voice's settings.
            if (!saidNeeds) {
                saidNeeds = true
                scope.launch {
                    cant = n
                    delay(6_000)
                    if (cant == n) cant = ""
                }
            }
            return
        }
        cant = ""
        about = true
        job = scope.launch {
            delay(600)
            about = false
            waitingFor = true
            var misses = 0
            try {
                val until = System.currentTimeMillis() + opening() * 1000L
                while (System.currentTimeMillis() < until && Nav.sheet == null && !Nav.drawer && !Nav.settings) {
                    val heard = Ear.hear(app, false, emptyList(), waits = false)
                    if (heard == null) {
                        // The phone's speech service can be busy just as the phone is opened.
                        if (++misses < 3) {
                            delay(700)
                            continue
                        }
                        trouble = Ear.why()
                        Report.note("voice on opening: $trouble")
                        waitingFor = false
                        cant = trouble
                        delay(4_000)
                        cant = ""
                        return@launch
                    }
                    trouble = ""
                    val ask = heard.firstNotNullOfOrNull { h ->
                        when (val a = VoiceWords.parse(h)) {
                            is VoiceWords.Ask.Call -> a.takeIf { it.clear && it.name.isNotEmpty() }
                            is VoiceWords.Ask.Text,
                            is VoiceWords.Ask.Read,
                            is VoiceWords.Ask.Sos -> a
                            else -> null
                        }
                    }
                    if (ask == null) {
                        delay(200)
                        continue
                    }
                    waitingFor = false
                    // Its own job, as this one ends with it.
                    scope.launch { run(app) { it.run(ask) } }
                    return@launch
                }
            } finally {
                waitingFor = false
            }
        }
    }

    /** For how many seconds it listens once the phone is opened. */
    private fun opening(): Int = maxOf(12, WAITS[patience])

    /** What stands in the way of its listening at all, in a few words, or null. */
    private fun needs(context: Context): String? =
        when {
            !has(context, Manifest.permission.RECORD_AUDIO) -> "Voice needs the microphone"
            !Contacts.allowed(context) -> "Voice needs your contacts"
            !SpeechRecognizer.isRecognitionAvailable(context) -> "No speech service: get the Google app"
            else -> null
        }

    /**
     * The home screen is no longer in front: it stops listening, unless it is what opened the other app. True when it
     * was stopped before it had begun.
     */
    fun left(): Boolean {
        val t = talk
        val early = about
        if (about || waitingFor || t != null && !t.over && !t.handing) stop() else away = t != null
        return early
    }

    private var away = false

    /** Back from the app it opened: the talk is done with. */
    fun back() {
        if (away && talk?.over == true) stop()
        away = false
    }

    // For SOS, which speaks whatever is set here

    /** [what] with other sound held off and the phone turned well up. */
    internal suspend fun aloud(app: Context, what: suspend () -> Unit) {
        val sound = Sound(app).also { it.take(always = true) }
        try {
            what()
        } finally {
            sound.give()
        }
    }

    internal suspend fun speak(app: Context, words: String) = Mouth.say(app, words, always = true)

    /** What was heard, or null when it can't listen (no yes for the microphone, no speech service). */
    internal suspend fun listen(app: Context): List<String>? =
        if (has(app, Manifest.permission.RECORD_AUDIO) && SpeechRecognizer.isRecognitionAvailable(app))
            Ear.hear(app, false, emptyList(), waits = false)
        else null

    internal fun hush() {
        Ear.stop()
        Mouth.stop()
    }

    /** Asks Android for [p], or opens its own page once it has said no. */
    internal fun allow(context: Context, p: String) {
        if (denied(context, p)) {
            appPage(context)
            if (p == Manifest.permission.SEND_SMS)
                Ui.say("Tap the three dots, Allow restricted settings, then Permissions and SMS")
        } else Host.ask(p)
    }

    // New messages read out as they come

    private val turn = Mutex()

    fun arrived(context: Context, key: String) {
        val w = Messages.fresh(key) ?: return
        if (readNew == 0 || talk != null || Sos.talk != null) return
        val audio = context.getSystemService(AudioManager::class.java)
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL || audio.mode != AudioManager.MODE_NORMAL) return
        val calm = runCatching {
            context.getSystemService(NotificationManager::class.java).currentInterruptionFilter
        }
            .getOrDefault(0)
        if (calm > NotificationManager.INTERRUPTION_FILTER_ALL) return
        val app = context.applicationContext
        scope.launch {
            if (readNew == 1 && !withContext(Dispatchers.IO) { known(app, w.lines.last().first) }) return@launch
            // After the phone's own sound for it.
            delay(1800)
            if (talk != null) return@launch
            // One after another, however many come together.
            turn.withLock {
                if (talk != null) return@withLock
                val sound = Sound(app).also { it.take(raise = false) }
                try {
                    Mouth.say(app, Messages.spoken(w), always = true)
                    Messages.wasHeard(listOf(w))
                } finally {
                    sound.give()
                }
            }
        }
    }

    internal fun near(l: Layout): List<Long> =
        (l.panelWidgets.filterValues { it == Panels.DIAL }.keys.flatMap { l.dialFor(it) } +
                l.dialFor(0) +
                l.panelWidgets.values.mapNotNull { People.idOf(it) })
            .distinct()

    private fun known(context: Context, name: String): Boolean =
        near(Store.layout).any { id ->
            Contacts.person(context, id)?.name?.let { VoiceWords.plain(it) == VoiceWords.plain(name) } == true
        }

    // The phone's side

    private class PhoneDoer(private val app: Context) : VoiceTalk.Doer {
        private var all: List<VoiceWords.Who>? = null

        override suspend fun say(words: String) {
            // What was heard last was an answer to something else.
            heardSoFar = ""
            Mouth.say(app, words)
        }

        override suspend fun hear(long: Boolean): List<String> =
            Ear.hear(
                app,
                long,
                if (long) emptyList() else people().sortedByDescending { it.near }.take(200).map { it.name },
            ) ?: throw Deaf()

        override fun enough() = Ear.enough()

        override suspend fun how(who: VoiceWords.Who, by: String?): String {
            val pkg = by ?: Calls.byOf(who.id)
            if (pkg.isEmpty() || pkg == Calls.PHONE) return ""
            val ways = withContext(Dispatchers.IO) { Calls.ways(app, who.id) }
            return if (ways.any { it.pkg == pkg }) Calls.nameOf(pkg) else ""
        }

        override suspend fun people(): List<VoiceWords.Who> =
            all
                ?: withContext(Dispatchers.IO) {
                        val close = near(Store.layout).toSet() + Contacts.starred(app, 50)
                        Contacts.everyone(app).map { VoiceWords.Who(it.id, it.name, it.id in close) }
                    }
                    .also { all = it }

        override suspend fun call(who: VoiceWords.Who, by: String?): String? {
            val p = withContext(Dispatchers.IO) { Contacts.person(app, who.id) }
            val pkg = by ?: Calls.byOf(who.id)
            if (pkg.isNotEmpty() && pkg != Calls.PHONE) {
                val way = withContext(Dispatchers.IO) { Calls.ways(app, who.id) }.firstOrNull { it.pkg == pkg }
                if (way != null) {
                    Calls.ring(app, way)
                    return null
                }
                if (p?.number != null) Mouth.say(app, "Not on " + Calls.nameOf(pkg) + ". Ringing by phone.")
            }
            val number = p?.number ?: return who.name + " has no number."
            Contacts.callNow(app, number)
            return if (has(app, Manifest.permission.CALL_PHONE)) null else "Press the green button to call."
        }

        override fun sos(services: Boolean) {
            scope.launch {
                delay(50)
                Sos.start(app, services)
            }
        }

        // An emergency number is only ever rung by the phone's own app: this opens it with the number in.
        override fun dial(number: String) = Contacts.call(app, number)

        override suspend fun text(who: VoiceWords.Who, words: String, by: String?): VoiceTalk.Sent {
            val byWhatsapp = by == VoiceWords.WHATSAPP || by == null && whatsapp
            // Their own message is waiting in WhatsApp: it is answered there, and goes by itself.
            if (
                byWhatsapp &&
                    Messages.waiting
                        .lastOrNull {
                            it.pkg == VoiceWords.WHATSAPP &&
                                it.group == null &&
                                VoiceWords.plain(it.from) == VoiceWords.plain(who.name)
                        }
                        ?.answer
                        ?.send(app, words) == true
            )
                return sent(true)
            val number =
                withContext(Dispatchers.IO) { Contacts.person(app, who.id) }?.number
                    ?: return VoiceTalk.Sent(who.name + " has no number.", false)
            if (byWhatsapp && Apps.all.any { it.pkg == VoiceWords.WHATSAPP }) {
                val to = VoiceWords.world(whole(app, number))
                val i =
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$to?text=" + Uri.encode(words)))
                        .setPackage(VoiceWords.WHATSAPP)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (to != null && runCatching { app.startActivity(i) }.isSuccess)
                    return VoiceTalk.Sent("Your message is in WhatsApp. Tap the arrow to send it.", true)
            }
            return textTo(app, number, words)
        }

        override fun messages(): List<Messages.Waiting>? =
            Messages.all.ifEmpty { if (Dots.allowed(app)) emptyList() else null }

        override fun unheard(): List<Messages.Waiting> = Messages.unheard()

        override fun wasHeard(list: List<Messages.Waiting>) = Messages.wasHeard(list)

        override fun answer(w: Messages.Waiting, words: String): Boolean = w.answer?.send(app, words) == true

        override fun learn(heard: String, who: VoiceWords.Who) =
            app.getSharedPreferences("voice names", Context.MODE_PRIVATE).edit().putLong(heard, who.id).apply()

        override fun learned(heard: String): Long? =
            app.getSharedPreferences("voice names", Context.MODE_PRIVATE).getLong(heard, -1L).takeIf { it >= 0 }
    }

    /** How a message went, in words. */
    internal fun sent(ok: Boolean) = VoiceTalk.Sent(if (ok) "Your message has been sent." else "That didn't send.", ok)

    /** A text to [number]; with no yes for sending, it is made ready in the phone's own app. */
    internal suspend fun textTo(app: Context, number: String, words: String): VoiceTalk.Sent {
        if (!BuildConfig.STORE && has(app, Manifest.permission.SEND_SMS)) return sent(sms(app, number, words))
        val i =
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)))
                .putExtra("sms_body", words)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (runCatching { app.startActivity(i) }.isSuccess)
            VoiceTalk.Sent("Your message is ready. Tap send.", true)
        else VoiceTalk.Sent("This phone has no app for texts.", false)
    }

    /** [number] with its country in front, taken as the phone's own when it is written without one. */
    private fun whole(context: Context, number: String): String =
        runCatching {
            val country =
                context
                    .getSystemService(TelephonyManager::class.java)
                    .let { it.simCountryIso.ifEmpty { it.networkCountryIso } }
                    .uppercase(Locale.UK)
                    .ifEmpty { "GB" }
            PhoneNumberUtils.formatNumberToE164(number, country)
        }
            .getOrNull() ?: number

    /** Sends a text and waits to hear that it went. */
    internal suspend fun sms(app: Context, number: String, words: String): Boolean =
        withTimeoutOrNull(30_000) {
            suspendCancellableCoroutine { c ->
                val act = app.packageName + ".SENT." + System.nanoTime()
                var left = 0
                var good = true
                val r =
                    object : BroadcastReceiver() {
                        override fun onReceive(x: Context, i: Intent) {
                            if (resultCode != Activity.RESULT_OK) good = false
                            if (--left <= 0) {
                                runCatching { app.unregisterReceiver(this) }
                                if (c.isActive) c.resume(good)
                            }
                        }
                    }
                ContextCompat.registerReceiver(
                    app,
                    r,
                    IntentFilter(act),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                c.invokeOnCancellation { runCatching { app.unregisterReceiver(r) } }
                runCatching {
                    @Suppress("DEPRECATION")
                    val m =
                        if (Build.VERSION.SDK_INT >= 31) app.getSystemService(SmsManager::class.java)
                        else SmsManager.getDefault()
                    val parts = m.divideMessage(words)
                    left = parts.size
                    val told =
                        ArrayList(
                            parts.indices.map { n ->
                                PendingIntent.getBroadcast(
                                    app,
                                    n,
                                    Intent(act).setPackage(app.packageName),
                                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
                                )
                            }
                        )
                    m.sendMultipartTextMessage(number, null, parts, told, null)
                }
                    .onFailure {
                        Report.note("text by voice: " + it.message)
                        runCatching { app.unregisterReceiver(r) }
                        if (c.isActive) c.resume(false)
                    }
            }
        } ?: false

    /** Other sound held off, and the phone turned up enough to be heard, until it is given back. */
    private class Sound(app: Context) {
        private val audio = app.getSystemService(AudioManager::class.java)
        private val ask =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(Mouth.kind).build()
        private var was = -1
        private var set = -1

        fun take(raise: Boolean = true, always: Boolean = false) {
            runCatching { audio.requestAudioFocus(ask) }
            if (!raise || !speaks && !always) return
            runCatching {
                val least =
                    audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).let { if (always) it * 4 / 5 else it / 2 }
                val now = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (now < least) {
                    was = now
                    set = least
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, least, 0)
                }
            }
        }

        fun give() {
            // Left alone if it has been changed by hand since.
            runCatching {
                if (was >= 0 && audio.getStreamVolume(AudioManager.STREAM_MUSIC) == set)
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, was, 0)
            }
            runCatching { audio.abandonAudioFocusRequest(ask) }
        }
    }

    /** Speaking: the phone's own voice. */
    private object Mouth {
        val kind: AudioAttributes =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        private var tts: TextToSpeech? = null
        private var ready: Boolean? = null
        private val done = HashMap<String, () -> Unit>()
        private var n = 0

        private suspend fun begin(app: Context): Boolean {
            if (ready == true) return true
            stop()
            tts?.shutdown()
            ready =
                withTimeoutOrNull(5_000) {
                    suspendCancellableCoroutine { c ->
                        tts = TextToSpeech(app) { s -> if (c.isActive) c.resume(s == TextToSpeech.SUCCESS) }
                    }
                } ?: false
            val t = tts
            if (ready == true && t != null) {
                runCatching {
                    if (t.setLanguage(Locale.UK) < TextToSpeech.LANG_AVAILABLE) t.setLanguage(Locale.getDefault())
                }
                t.setAudioAttributes(kind)
                val main = Handler(Looper.getMainLooper())
                fun over(id: String?) {
                    main.post { done.remove(id)?.invoke() }
                }
                t.setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}

                        override fun onDone(id: String?) = over(id)

                        @Deprecated("Deprecated in Java") override fun onError(id: String?) = over(id)

                        override fun onError(id: String?, code: Int) = over(id)

                        override fun onStop(id: String?, interrupted: Boolean) = over(id)
                    }
                )
            } else Report.note("voice: the phone has no speech to speak with")
            return ready == true
        }

        /** How fast, and how long a rest between one sentence and the next, in milliseconds. */
        private val PACE = listOf(0.5f to 800L, 0.65f to 500L, 1f to 150L)
        private val SENTENCE = Regex("(?<=[.?!])(?<!\\b(?:Dr|Mr|Mrs|Ms|St)\\.)\\s+")

        /** [words] as they are spoken: a sentence at a time. */
        fun parts(words: String): List<String> = words.split(SENTENCE).filter { it.isNotBlank() }

        suspend fun say(app: Context, words: String, always: Boolean = false) {
            if (!speaks && !always || !begin(app)) {
                delay(700)
                return
            }
            val (rate, rest) = PACE[speed]
            val said = parts(words)
            if (said.isEmpty()) return
            speaking = true
            try {
                // Never longer than it could take, should the phone not say when it is done.
                withTimeoutOrNull(4_000L + (words.length * 110L / rate).toLong() + said.size * rest) {
                    suspendCancellableCoroutine { c ->
                        val id = "k" + n++
                        done[id] = { if (c.isActive) c.resume(Unit) }
                        c.invokeOnCancellation {
                            done.remove(id)
                            runCatching { tts?.stop() }
                        }
                        tts?.setSpeechRate(rate)
                        var ok = tts != null
                        for ((i, one) in said.withIndex()) {
                            val how = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                            val last = i == said.lastIndex
                            ok = ok && tts?.speak(one, how, null, if (last) id else "$id.$i") == TextToSpeech.SUCCESS
                            if (!last) tts?.playSilentUtterance(rest, TextToSpeech.QUEUE_ADD, "$id.$i.rest")
                        }
                        if (!ok) {
                            done.remove(id)
                            ready = null
                            if (c.isActive) c.resume(Unit)
                        }
                    }
                }
            } finally {
                speaking = false
            }
        }

        fun stop() {
            runCatching { tts?.stop() }
            done.clear()
            speaking = false
        }
    }

    /** Listening: the phone's speech service, on the phone itself when it can. */
    private object Ear {
        private var now: SpeechRecognizer? = null
        private var wrong = 0

        /** What went wrong the last time, in a few words. */
        fun why(): String =
            when (wrong) {
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> "Can't listen: no internet"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Can't listen: the Google app needs the microphone"
                SpeechRecognizer.ERROR_AUDIO -> "Can't listen: the microphone is in use"
                12,
                13 -> "Can't listen: English isn't on this phone's speech service"
                else -> "Can't listen just now ($wrong)"
            }

        private fun drop() {
            now?.let { r ->
                runCatching { r.cancel() }
                runCatching { r.destroy() }
            }
            now = null
            loud = 0f
        }

        fun stop() {
            drop()
            listening = false
        }

        /** Tapped as said: what was heard so far is all there is. */
        private var enough = false

        fun enough() {
            enough = true
            runCatching { now?.stopListening() }
        }

        /** How long a pause ends a message, by how long there is to answer. */
        private val PAUSES = listOf(2_500L, 3_500L, 5_000L)

        /**
         * What was said: empty for nothing at all, null when it can't listen. The phone's speech service gives up after
         * a few quiet seconds; here it is begun again ([waits]) until the person has had their time. A message ([long])
         * goes on through its pauses, a piece at a time, until there is a long one.
         */
        suspend fun hear(app: Context, long: Boolean, names: List<String>, waits: Boolean = true): List<String>? {
            enough = false
            heardSoFar = ""
            var until = SystemClock.elapsedRealtime() + if (waits) WAITS[patience] * 1000L else 0L
            var all = ""
            var listened = false
            try {
                while (true) {
                    val left = if (all.isEmpty()) 0L else until - SystemClock.elapsedRealtime()
                    val some = go(app, long, names, all, left)
                    // It has listened already: that it won't begin again is no more than silence.
                    if (some == null) return if (all.isNotEmpty()) listOf(all) else if (listened) emptyList() else null
                    listened = true
                    if (some.isNotEmpty() && !long) return some
                    if (some.isNotEmpty()) {
                        all = VoiceWords.piece(all, some.first())
                        until = SystemClock.elapsedRealtime() + PAUSES[patience]
                    }
                    // With less than this left there is no time to say anything in.
                    if (enough || SystemClock.elapsedRealtime() >= until - 700)
                        return if (all.isEmpty()) emptyList() else listOf(all)
                    delay(50)
                }
            } finally {
                listening = false
            }
        }

        /** One stretch of it, by the phone's own speech service where that works, else by its usual one. */
        private suspend fun go(
            app: Context,
            long: Boolean,
            names: List<String>,
            before: String,
            quiet: Long,
        ): List<String>? {
            if (
                onDevice &&
                    Build.VERSION.SDK_INT >= 31 &&
                    runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }.getOrDefault(false)
            ) {
                once(app, long, names, true, before, quiet)?.let {
                    return it
                }
                // Not here in English, or not working: the phone's usual one from now on. Only busy: it is tried again.
                if (wrong != SpeechRecognizer.ERROR_RECOGNIZER_BUSY && wrong != SpeechRecognizer.ERROR_CLIENT) {
                    onDevice = false
                    save(app)
                }
            }
            repeat(2) {
                once(app, long, names, false, before, quiet)?.let {
                    return it
                }
                delay(400)
            }
            return null
        }

        /**
         * One go at it: what was heard (empty for silence), or null when it couldn't listen. [before]: what was said
         * already. With [quiet] over 0, it is given up once that many milliseconds have gone with nothing said.
         */
        private suspend fun once(
            app: Context,
            long: Boolean,
            names: List<String>,
            own: Boolean,
            before: String,
            quiet: Long,
        ): List<String>? {
            var part = ""
            wrong = 0
            val out =
                withTimeoutOrNull(if (long) 60_000 else 20_000) {
                    listen(app, long, names, own, before, quiet) { part = it }
                }
            // Still listening when its time was up: what it had by then.
            return out ?: if (wrong == 0) listOf(part).filter { it.isNotBlank() } else null
        }

        private suspend fun listen(
            app: Context,
            long: Boolean,
            names: List<String>,
            own: Boolean,
            before: String,
            quiet: Long,
            onPart: (String) -> Unit,
        ): List<String>? = suspendCancellableCoroutine { c ->
            drop()
            var begun = false
            val r = runCatching {
                if (own && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
                else SpeechRecognizer.createSpeechRecognizer(app)
            }
                .getOrNull()
            if (r == null) {
                wrong = SpeechRecognizer.ERROR_CLIENT
                c.resume(null)
                return@suspendCancellableCoroutine
            }
            now = r
            val main = Handler(Looper.getMainLooper())
            fun end(what: List<String>?) {
                main.removeCallbacksAndMessages(null)
                if (now === r) drop()
                if (c.isActive) c.resume(what)
            }
            c.invokeOnCancellation {
                main.removeCallbacksAndMessages(null)
                if (now === r) drop()
            }
            r.setRecognitionListener(
                object : RecognitionListener {
                    override fun onReadyForSpeech(b: Bundle?) {
                        listening = true
                        if (quiet > 0) main.postDelayed({ if (!begun) end(emptyList()) }, quiet)
                    }

                    override fun onBeginningOfSpeech() {}

                    override fun onRmsChanged(db: Float) {
                        loud = ((db + 2f) / 12f).coerceIn(0f, 1f)
                    }

                    override fun onBufferReceived(b: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        // A message may go on after its pause.
                        if (!long) listening = false
                    }

                    override fun onError(e: Int) {
                        if (e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                            end(emptyList())
                        else {
                            wrong = e
                            Report.note("voice: listening stopped, " + e + if (own) " (on the phone)" else "")
                            end(null)
                        }
                    }

                    override fun onResults(b: Bundle?) {
                        val out =
                            b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter {
                                it.isNotBlank()
                            }
                        if (out.isNotEmpty() || before.isNotEmpty())
                            heardSoFar = VoiceWords.piece(before, out.firstOrNull().orEmpty())
                        end(out)
                    }

                    override fun onPartialResults(b: Bundle?) {
                        val some =
                            b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf {
                                it.isNotBlank()
                            } ?: return
                        begun = true
                        onPart(some)
                        heardSoFar = if (long) VoiceWords.piece(before, some) else some
                    }

                    override fun onEvent(type: Int, b: Bundle?) {}
                }
            )
            val i =
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB")
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
            // Time to think between words; in a message, it is listened for again after that.
            val pause = if (long) 2_000L else 2_500L
            i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, pause)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, pause)
            // The names it may hear are told only to a service that stays on the phone.
            if (own && Build.VERSION.SDK_INT >= 33 && names.isNotEmpty())
                i.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(names))
            if (long && Build.VERSION.SDK_INT >= 33)
                i.putExtra(
                    RecognizerIntent.EXTRA_ENABLE_FORMATTING,
                    RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY,
                )
            if (runCatching { r.startListening(i) }.isFailure) {
                wrong = SpeechRecognizer.ERROR_CLIENT
                end(null)
            }
        }
    }

    // The screen

    /** Whether a Voice button shows: in the dock, or on the page in front. */
    private fun inView(): Boolean =
        Store.layout.let { l ->
            l.widgets.any {
                l.panelWidgets[it.widgetId] == KEY &&
                    (it.page == Layout.DOCK_PAGE || it.page == Nav.page && !Nav.onFeed)
            }
        } && !Nav.drawer

    /** The talk, over everything: large words, a face, and a large yes and no. */
    @Composable
    fun Panel() {
        val no = cant
        // On the Voice button itself when that is in view; else, and to say why it can't, along the top.
        if (waitingFor && !inView() || no.isNotEmpty())
            Box(
                Modifier.fillMaxSize().systemBarsPadding().padding(top = 6.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Row(
                    Modifier.clip(RoundedCornerShape(16.dp))
                        .background(K.Panel)
                        .border(
                            2.dp,
                            K.Accent.copy(alpha = if (no.isEmpty()) 0.3f + 0.7f * Styles.blink() else 1f),
                            RoundedCornerShape(16.dp),
                        )
                        .clickable(onClickLabel = if (no.isEmpty()) "Stop listening" else "Voice settings") {
                            stop()
                            if (no.isNotEmpty()) Nav.sheet = Sheet.Voice
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(KueSettings.Icons.MIC, 24.dp, K.Accent)
                    Spacer(Modifier.size(8.dp))
                    Words(no.ifEmpty { "Speak now" }, 17, K.Ink, bold = true)
                }
            }
        val t = talk ?: return
        val context = LocalContext.current
        val view = LocalView.current
        DisposableEffect(Unit) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
        BackHandler { stop() }
        val choosing = t.kind == VoiceTalk.Kind.YES_NO || t.kind == VoiceTalk.Kind.WHICH
        // Left alone at the end, it goes by itself.
        LaunchedEffect(t, t.over) {
            if (t.over) {
                delay(8_000)
                if (talk === t) stop()
            }
        }
        Box(
            with(KueMotion) { Modifier.fillMaxSize().fadesIn() }
                .background(K.Page)
                .pointerInput(Unit) { detectTapGestures {} }
        ) {
            Column(
                Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    IconButton(KueSettings.Icons.CROSS, "Close") { stop() }
                }
                val who = t.who
                // A message as it is being said stands in place of what was asked.
                val taking = t.kind == VoiceTalk.Kind.WORDS && heardSoFar.isNotEmpty()
                val letter = if (taking) VoiceWords.join(t.letter.orEmpty(), heardSoFar) else t.letter
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val short = maxHeight < 300.dp
                    val scroll = rememberScrollState()
                    LaunchedEffect(letter) { if (taking) scroll.animateScrollTo(scroll.maxValue) }
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = maxHeight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement =
                            Arrangement.spacedBy(if (short) 12.dp else 20.dp, Alignment.CenterVertically),
                    ) {
                        if (who != null && !(short && letter != null))
                            Face(who, if (short || letter != null) 88.dp else 132.dp)
                        if (letter != null)
                            Box(Modifier.fillMaxWidth().surface(K.look, RoundedCornerShape(24.dp)).padding(16.dp)) {
                                Words(letter, 24, K.Ink)
                            }
                        else Asked(t.prompt, if (short) 24 else 32)
                        if (!t.over && heardSoFar.isNotEmpty() && !taking && t.kind != VoiceTalk.Kind.DONE)
                            Words("“$heardSoFar”", 20, K.Soft, centre = true)
                        // Others it could have meant, to tap.
                        if (choosing && t.others.isNotEmpty())
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                for (o in t.others) Box(
                                    Modifier.clip(RoundedCornerShape(16.dp))
                                        .clickable(role = Role.Button, onClickLabel = o.name) { t.pick(o) }
                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                ) {
                                    Words(o.name, 20, K.Accent, centre = true)
                                }
                            }
                    }
                }
                // Under a message, however long that is, what is asked about it stays in sight.
                if (letter != null && !taking) {
                    Spacer(Modifier.height(12.dp))
                    // While one that came is read out, who it is from.
                    Asked(
                        if (t.kind == VoiceTalk.Kind.DONE && !t.over && !t.handing) who?.name.orEmpty() else t.prompt,
                        24,
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (!t.over) Turn(beside = choosing || t.letter != null)
                Spacer(Modifier.height(16.dp))
                Presses(t, context)
            }
        }
    }

    /** What is asked or said, in large words. */
    @Composable
    private fun Asked(words: String, size: Int) =
        Words(
            words,
            size,
            K.Ink,
            bold = true,
            centre = true,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )

    private class Press(
        val icon: String,
        val word: String,
        val colour: Color,
        val ink: Color = Color.White,
        val go: () -> Unit,
    )

    /** The talk's large round buttons, side by side, as big as there is room for. */
    @Composable
    private fun Presses(t: VoiceTalk, context: Context) {
        val all = buildList {
            val yesNo = t.kind == VoiceTalk.Kind.YES_NO
            val which = t.kind == VoiceTalk.Kind.WHICH
            if (t.over) {
                if (t.unseen)
                    add(
                        Press(KueSettings.Icons.NOTICES, "Allow", K.Accent, K.OnAccent) {
                            stop()
                            Dots.ask(context)
                        }
                    )
                else if (!t.went && !t.cleared)
                    add(Press(KueSettings.Icons.MIC, "Speak", K.Accent, K.OnAccent) { again(context) })
                return@buildList
            }
            // On its way: too late to stop.
            if (t.handing) return@buildList
            // A no that isn't a no to all of it has a sign of its own.
            if (yesNo && t.noWord != "No") add(Press(KueSettings.Icons.PLUS, t.noWord, K.Raised, K.Accent) { t.no() })
            else
                add(
                    Press(KueSettings.Icons.CROSS, if (yesNo || which) "No" else "Stop", K.CallRed) {
                        if (t.kind == VoiceTalk.Kind.DONE) stop() else t.no()
                    }
                )
            if (yesNo && t.retry) add(Press(KueSettings.Icons.EDIT, "Change", K.Raised, K.Accent) { t.again() })
            if (which) {
                add(Press(PhoneIcons.MESSAGE, "Message", K.KueBlue) { t.way(text = true) })
                add(Press(PhoneIcons.CALL, "Call", K.CallGreen) { t.way(text = false) })
            }
            if (yesNo) add(Press(KueSettings.Icons.TICK, t.yesWord, K.CallGreen) { t.yes() })
            // All said: no need to wait for it to be sure.
            if (t.kind == VoiceTalk.Kind.WORDS && heardSoFar.isNotEmpty())
                add(Press(KueSettings.Icons.TICK, "Done", K.CallGreen) { t.enough() })
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(116.dp)) {
            val each = maxWidth / all.size.coerceAtLeast(1)
            val words = fitting(all.map { it.word }, each - 8.dp)
            Row(Modifier.fillMaxWidth()) {
                for (p in all) key(p.word) {
                    Round(
                        p.icon,
                        p.word,
                        p.colour,
                        p.ink,
                        size = minOf(ROUND, each - 16.dp),
                        modifier = Modifier.weight(1f),
                        words = words,
                        onTap = p.go,
                    )
                }
            }
        }
    }

    /** The largest size at which each of [words] is no wider than [width]. */
    @Composable
    private fun fitting(words: List<String>, width: Dp): Int {
        val measurer = rememberTextMeasurer()
        val room = with(LocalDensity.current) { width.toPx() }
        return listOf(17, 15, 13).firstOrNull { s ->
            val style = TextStyle(fontSize = s.sp, fontFamily = K.Poppins, fontWeight = FontWeight.SemiBold)
            words.all { measurer.measure(it, style, softWrap = false).size.width <= room }
        } ?: 12
    }

    /** One way to say yes: its [word], a picture of its own in place of the green handset, and what it does. */
    class Answer(val word: String, val picture: (@Composable () -> Unit)? = null, val go: () -> Unit)

    /** One question over everything: a face, large words, a large no, and a large yes for each of [answers]. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun Question(who: VoiceWords.Who, words: String, under: String, answers: List<Answer>, onNo: () -> Unit) {
        Box(
            with(KueMotion) { Modifier.fillMaxSize().fadesIn() }
                .background(K.Page)
                .pointerInput(Unit) { detectTapGestures {} }
        ) {
            Column(
                Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                ) {
                    Face(who)
                    Words(
                        words,
                        32,
                        K.Ink,
                        bold = true,
                        centre = true,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    if (under.isNotEmpty()) Words(under, 17, K.Soft, centre = true)
                }
                FlowRow(
                    Modifier.fillMaxWidth().heightIn(min = 116.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    maxItemsInEachRow = 3,
                ) {
                    Round(KueSettings.Icons.CROSS, "No", K.CallRed, Color.White, onTap = onNo)
                    for (a in answers) Round(PhoneIcons.CALL, a.word, K.CallGreen, Color.White, a.picture, onTap = a.go)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    /** How big across a large round button is. */
    val ROUND = 80.dp

    /**
     * A large round button with its [word] under it, [words] in size: [icon] on [colour], or [picture] in place of
     * both.
     */
    @Composable
    internal fun Round(
        icon: String,
        word: String,
        colour: Color,
        ink: Color,
        picture: (@Composable () -> Unit)? = null,
        size: Dp = ROUND,
        modifier: Modifier = Modifier,
        words: Int = 17,
        onTap: () -> Unit,
    ) {
        Column(
            modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = word, onClick = onTap)
                .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (picture != null) picture()
            else
                Box(Modifier.size(size).clip(CircleShape).background(colour), contentAlignment = Alignment.Center) {
                    KueSettings.Icon(icon, 40.dp, ink, 2.6f)
                }
            Spacer(Modifier.height(4.dp))
            Words(word, words, K.Ink, bold = true, centre = true)
        }
    }

    private const val LOUD = "M5 9v6h3.5l5 4.5V4.5L8.5 9zM16.5 9a4 4 0 0 1 0 6M19 6.5a8 8 0 0 1 0 11"

    /**
     * Whose turn it is, by a large sign and in words: yellow, and moving with the voice, when it is theirs to speak;
     * before that, to listen. [beside]: the words next to the sign, where there is less room.
     */
    @Composable
    private fun Turn(beside: Boolean) {
        val words = if (listening) "Speak now" else if (speaking) "Listen" else "One moment"
        val sign = if (beside) 96.dp else 148.dp
        if (beside)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sign(sign)
                Spacer(Modifier.size(12.dp))
                Words(words, 32, if (listening) K.Accent else K.Soft, bold = true)
            }
        else
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Sign(sign)
                Spacer(Modifier.size(4.dp))
                Words(words, 32, if (listening) K.Accent else K.Soft, bold = true, centre = true)
            }
    }

    /** The sign itself, [size] across with the room it moves in. */
    @Composable
    private fun Sign(size: Dp) {
        val disc = size * 0.78f
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            if (listening)
                Box(
                    Modifier.size(disc)
                        .scale(1f + loud * 0.28f)
                        .clip(CircleShape)
                        .background(K.Accent.copy(alpha = 0.35f))
                )
            Box(
                Modifier.size(disc).clip(CircleShape).background(if (listening) K.Accent else K.Raised),
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(
                    if (speaking && !listening) LOUD else KueSettings.Icons.MIC,
                    disc * 0.56f,
                    if (listening) K.OnAccent else K.Soft,
                    2f,
                )
            }
        }
    }

    @Composable
    internal fun Face(w: VoiceWords.Who, size: Dp = 132.dp) {
        val context = LocalContext.current
        val photo by
            produceState<ImageBitmap?>(null, w.id) {
                value = if (w.id > 0) withContext(Dispatchers.IO) { Contacts.photo(context, w.id) } else null
            }
        Box(
            Modifier.size(size).clip(CircleShape).background(K.KueBlue.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center,
        ) {
            val p = photo
            if (p != null)
                Image(p, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Words(Dial.initials(w.name), if (size < 100.dp) 32 else 40, K.Ink, bold = true)
        }
    }

    // Its settings

    /** How it is set, in a word or two. */
    fun now(): String = if (speaks) "Speaks back" else "Shows words only"

    @Composable
    fun Settings() {
        val context = LocalContext.current
        val look = K.look
        fun set(change: () -> Unit) {
            change()
            save(context)
        }
        Sheets.Frame("Voice", { Sheets.Emblem(KueSettings.Icons.MIC) }) {
            Sheets.LinkRow("Try it", picture = { KueSettings.Icon(KueSettings.Icons.MIC, 24.dp, K.Accent) }) {
                start(context)
            }
            // What Android has to say yes to first.
            remember(Nav.resumes) {
                    listOf(
                        Manifest.permission.RECORD_AUDIO to "Microphone",
                        Manifest.permission.READ_CONTACTS to "Contacts",
                        Manifest.permission.CALL_PHONE to "Ring straight away",
                    ) +
                        (if (BuildConfig.STORE) emptyList()
                        else listOf(Manifest.permission.SEND_SMS to "Send texts by itself"))
                }
                .filter { !has(context, it.first) }
                .forEach { (p, name) ->
                    Sheets.LinkRow(
                        "Allow: $name",
                        picture = { KueSettings.Icon(KueSettings.Icons.PRIVACY, 24.dp, K.KueBlue) },
                    ) {
                        allow(context, p)
                    }
                }
            Part("Start it")
            KueSettings.Toggle(
                "Listen when I open the phone",
                (if (onOpen) remember(Nav.resumes) { needs(context) } ?: trouble.ifEmpty { null } else null)
                    ?: ("For " + opening() + " seconds, no tap needed."),
                onOpen,
                look,
            ) {
                set { onOpen = it }
                if (it && !has(context, Manifest.permission.RECORD_AUDIO)) Host.ask(Manifest.permission.RECORD_AUDIO)
            }
            KueSettings.Go(
                "Hold a button to talk",
                remember(Nav.resumes) { if (chosen(context)) "On" else "Off" },
                look,
            ) {
                Nav.sheet = Sheet.VoiceHold
            }
            Part("Speaking")
            KueSettings.Toggle("Speak back", "Off: shows the words only.", speaks, look) { set { speaks = it } }
            KueSettings.Choices("Speed", listOf("Very slow", "Slow", "Normal"), speed, look) { set { speed = it } }
            KueSettings.Choices("Time to answer", WAITS.map { "$it seconds" }, patience, look) { set { given = it } }
            Part("Messages")
            KueSettings.Choices("Send by", listOf("Text", "WhatsApp"), if (whatsapp) 1 else 0, look) {
                set { whatsapp = it == 1 }
            }
            val dots = remember(Nav.resumes) { Dots.allowed(context) }
            KueSettings.Choices("Read out new ones", listOf("Off", "Quick dial people", "Everyone"), readNew, look) {
                set { readNew = it }
                if (it > 0 && !dots) Dots.ask(context)
            }
            if (!dots)
                Sheets.LinkRow(
                    "Allow: Read messages",
                    picture = { KueSettings.Icon(KueSettings.Icons.PRIVACY, 24.dp, K.KueBlue) },
                ) {
                    Dots.ask(context)
                }
            Part("What to say")
            for (one in listOf("Call Mary", "Message Mary", "Read my messages", "Help")) Words(
                "\u201C$one\u201D",
                15,
                K.Ink,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
    }

    /** A heading in its settings, with room over it. */
    @Composable private fun Part(name: String) = KueSettings.GroupLabel(name, K.look, Modifier.padding(top = 12.dp))

    /**
     * Whether KuePhone is the phone's digital assistant, which holding the Home button (on some phones the side one)
     * opens.
     */
    private fun chosen(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 29 &&
            runCatching {
                    context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)
                }
                .getOrDefault(false)

    /** The Home button's place is taken by a swipe on a phone with no buttons at its foot. */
    private fun swiped(context: Context): Boolean =
        runCatching { android.provider.Settings.Secure.getInt(context.contentResolver, "navigation_mode") }
            .getOrDefault(0) == 2

    /** Turning it on, a step at a time. */
    @Composable
    fun Hold() {
        val context = LocalContext.current
        val on = remember(Nav.resumes) { chosen(context) }
        val how =
            if (remember { swiped(context) }) "Swipe in from a bottom corner of the screen"
            else "Hold the Home button, in the middle at the foot of the screen"
        Sheets.Frame("Hold a button to talk", { Sheets.Emblem(KueSettings.Icons.MIC) }) {
            @Composable
            fun Step(n: String, words: String) =
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(K.Accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Words(n, 15, K.OnAccent, bold = true)
                    }
                    Spacer(Modifier.size(14.dp))
                    Words(words, 17, K.Ink, modifier = Modifier.weight(1f))
                }
            if (on) {
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.Icon(KueSettings.Icons.TICK, 28.dp, K.Good, 3f)
                    Spacer(Modifier.size(12.dp))
                    Words("It's on", 20, K.Ink, bold = true)
                }
                Step("1", how)
                Step("2", "Say \u201CCall Mary\u201D")
                Button("Change it", icon = KueSettings.Icons.GEAR) { assistant(context) }
            } else {
                Step("1", "Tap Open settings, below")
                Step("2", "Tap Digital assistant app")
                Step("3", "Choose KuePhone, then come back here")
                Button("Open settings", main = true, icon = KueSettings.Icons.OPEN) { assistant(context) }
            }
            Words("Some phones also have a side button to hold.", 13, K.Soft)
        }
    }

    /** Android's page of default apps, where KuePhone can be made the digital assistant. */
    private fun assistant(context: Context) {
        val pages =
            listOf(
                android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
                android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS,
            )
        if (
            pages.none { p ->
                runCatching { context.startActivity(Intent(p).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            }
        )
            Ui.say("In the phone's settings, look for Digital assistant app")
    }

    private val askedFor = HashSet<String>()

    /** Asked already and still no: Android won't ask again, so its own page is opened. */
    private fun denied(context: Context, p: String): Boolean = !has(context, p) && !askedFor.add(p)

    /** KuePhone's own page in the phone's settings. */
    internal fun appPage(context: Context) {
        runCatching {
            context.startActivity(
                Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + context.packageName),
                    )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** For the picture tests: a talk shown as it stands. */
    internal fun wait(on: Boolean) {
        waitingFor = on
    }

    internal fun show(t: VoiceTalk?, on: Boolean = false, heard: String = "") {
        talk = t
        listening = on
        heardSoFar = heard
        loud = 0.5f
    }
}
