// v2026.12.24
package art.kquinn.kuephone

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import art.kquinn.kuephone.KueSettings.row
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** SOS on this phone: who is rung, where the phone is, the texts, the screen and its settings. */
object Sos {
    const val KEY = "fn_sos"
    const val ICON = "M12 3.5l9 16H3zM12 9.5v4.5M12 16.7v.3"

    // What is set

    var people by mutableStateOf<List<Long>>(emptyList())
        private set

    /** Everyone chosen gets a text saying where the phone is. */
    var texts by mutableStateOf(true)
        private set

    /** The first is rung when nothing is said. */
    var anyway by mutableStateOf(true)
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("sos", Context.MODE_PRIVATE)

    fun load(context: Context) =
        prefs(context).let { p ->
            people = p.getString("people", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
            texts = p.getBoolean("texts", true)
            anyway = p.getBoolean("anyway", true)
        }

    private fun save(context: Context) =
        prefs(context)
            .edit()
            .putString("people", people.joinToString(","))
            .putBoolean("texts", texts)
            .putBoolean("anyway", anyway)
            .apply()

    private fun has(context: Context, p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    /** The emergency number for the country the phone's network is in now. */
    fun emergency(context: Context): String =
        SosTalk.number(
            runCatching {
                context.getSystemService(TelephonyManager::class.java).let {
                    it.networkCountryIso.ifEmpty { it.simCountryIso }
                }
            }
                .getOrNull()
                .orEmpty()
        )

    // Doing it

    var talk by mutableStateOf<SosTalk?>(null)
        private set

    /** Only shown and spoken: nobody is rung or texted. */
    var practice by mutableStateOf(false)
        private set

    /** Where the phone is, once known, to read out to whoever answers. */
    var place by mutableStateOf<String?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    fun start(context: Context, services: Boolean = false, trial: Boolean = false) {
        val app = context.applicationContext
        Voice.stop()
        stop()
        Nav.sheet = null
        practice = trial
        place = null
        val t = SosTalk(if (trial) Trial(app) else Real(app))
        talk = t
        job = scope.launch { Voice.aloud(app) { t.run(services) } }
    }

    fun stop() {
        job?.cancel()
        job = null
        talk = null
        Voice.hush()
    }

    /** KuePhone was left (the call came up), and come back to. */
    private var left = CompletableDeferred<Unit>()
    private var back = CompletableDeferred<Unit>()

    fun left() {
        left.complete(Unit)
        back = CompletableDeferred()
    }

    fun back() {
        back.complete(Unit)
        left = CompletableDeferred()
        if (talk?.over == true && talk?.away == true) stop()
    }

    private open class Trial(protected val app: Context) : SosTalk.Doer {
        override suspend fun say(words: String) = Voice.speak(app, words)

        override suspend fun hear(): List<String> =
            Voice.listen(app)
                ?: run {
                    delay(9_000)
                    emptyList()
                }

        override suspend fun people(): List<VoiceWords.Who> =
            withContext(Dispatchers.IO) {
                Sos.people.mapNotNull { id ->
                    Contacts.person(app, id)?.takeIf { it.number != null }?.let { VoiceWords.Who(it.id, it.name, true) }
                }
            }

        override suspend fun call(who: VoiceWords.Who): Boolean {
            say("Practice. " + who.name + " would be ringing now.")
            return true
        }

        override suspend fun tellAll(): String? = null

        override fun dial(number: String) {
            Ui.say("Practice: the phone would open with $number ready")
        }

        override val emergency: String
            get() = Sos.emergency(app)

        override val anyway: Boolean
            get() = Sos.anyway
    }

    private class Real(app: Context) : Trial(app) {
        // Looked for from the first moment, so it is ready when it is wanted.
        private val where = scope.async { withTimeoutOrNull(25_000) { find(app) } }
        private val named = scope.async {
            where.await()?.let { l -> withTimeoutOrNull(6_000) { address(app, l) } }?.also { place = it }
        }
        private var told = false

        override suspend fun call(who: VoiceWords.Who): Boolean {
            val number = withContext(Dispatchers.IO) { Contacts.person(app, who.id) }?.number ?: return false
            left = CompletableDeferred()
            val can = has(app, Manifest.permission.CALL_PHONE)
            // On the loudspeaker: it may not be in reach of an ear.
            val i =
                Intent(if (can) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))
                    .putExtra(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { app.startActivity(i) }.onFailure { Report.note("sos call: " + it.message) }.isFailure)
                return false
            val audio = app.getSystemService(AudioManager::class.java)
            if (
                withTimeoutOrNull(12_000) {
                    while (!left.isCompleted && audio.mode == AudioManager.MODE_NORMAL) delay(200)
                    true
                } == null
            )
                return false
            if (left.isCompleted) back.await()
            // Come back to while still talking: not yet.
            delay(1_000)
            while (audio.mode != AudioManager.MODE_NORMAL) delay(1_000)
            return true
        }

        override suspend fun tellAll(): String? {
            if (told || !texts || Sos.people.isEmpty()) return null
            told = true
            if (BuildConfig.STORE || !has(app, Manifest.permission.SEND_SMS)) {
                Report.note("sos: texts not allowed")
                return null
            }
            // The call comes first: a moment for the place, and the texts go by themselves while it rings.
            val at = withTimeoutOrNull(3_000) { where.await() }
            val name = if (at == null) null else withTimeoutOrNull(1_500) { named.await() }
            scope.launch {
                val gone = send(SosTalk.message(name, at?.let { link(it) }, near(at)))
                Report.note("sos: $gone texts gone, place " + if (at == null) "not found yet" else "found")
                if (gone == 0) Ui.say("The SOS text didn't send")
                // Found a little later: sent after it.
                if (at == null)
                    where.await()?.let { l ->
                        send("SOS. Where I am: " + link(l) + (near(l)?.let { " (within $it metres)" } ?: ""))
                    }
            }
            return if (at != null) "I am texting where you are." else "I am sending a text."
        }

        private fun near(l: Location?): Int? = l?.accuracy?.takeIf { it > 0 }?.roundToInt()

        /** How many it went to. */
        private suspend fun send(words: String): Int {
            val numbers =
                withContext(Dispatchers.IO) { Sos.people.mapNotNull { Contacts.person(app, it)?.number }.distinct() }
            return numbers.map { n -> scope.async { Voice.sms(app, n, words) } }.count { it.await() }
        }

        override fun dial(number: String) = Contacts.call(app, number)
    }

    private fun link(l: Location) =
        String.format(Locale.UK, "https://maps.google.com/?q=%.5f,%.5f", l.latitude, l.longitude)

    /**
     * Where the phone is: the first good fix, or the best there is after a while, or where it last was a short time
     * ago.
     */
    @SuppressLint("MissingPermission")
    private suspend fun find(app: Context): Location? {
        if (!has(app, Manifest.permission.ACCESS_COARSE_LOCATION)) return null
        val lm = app.getSystemService(LocationManager::class.java) ?: return null
        val from = lm.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER }
        var best =
            from
                .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }
                .filter { System.currentTimeMillis() - it.time < 10 * 60_000L }
                .minByOrNull { it.accuracy }
        val good = CompletableDeferred<Unit>()
        val heard = LocationListener { l ->
            if (best.let { b -> b == null || l.accuracy <= b.accuracy || l.time - b.time > 60_000 }) best = l
            if (l.accuracy <= 40f) good.complete(Unit)
        }
        for (p in from) runCatching { lm.requestLocationUpdates(p, 500L, 0f, heard, Looper.getMainLooper()) }
        try {
            withTimeoutOrNull(if (best == null) 20_000 else 8_000) { good.await() }
        } finally {
            runCatching { lm.removeUpdates(heard) }
        }
        return best
    }

    @Suppress("DEPRECATION")
    private suspend fun address(app: Context, l: Location): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                if (Geocoder.isPresent())
                    Geocoder(app, Locale.UK)
                        .getFromLocation(l.latitude, l.longitude, 1)
                        ?.firstOrNull()
                        ?.getAddressLine(0)
                else null
            }
                .getOrNull()
        }

    // The screen

    @Composable
    fun Panel() {
        val t = talk ?: return
        val context = LocalContext.current
        val view = LocalView.current
        DisposableEffect(Unit) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
        BackHandler { stop() }
        LaunchedEffect(t.over) {
            if (t.over && !t.away) {
                delay(12_000)
                if (talk === t) stop()
            }
        }
        val number = remember { emergency(context) }
        Box(Modifier.fillMaxSize().background(K.Page).pointerInput(Unit) { detectTapGestures {} }) {
            Column(
                Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Words(
                        if (practice) "SOS practice" else "SOS",
                        24,
                        K.Bad,
                        bold = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button("Stop", icon = KueSettings.Icons.CROSS) { stop() }
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                ) {
                    t.who?.let { Voice.Face(it) }
                    Words(
                        t.prompt.replace("S O S. ", "").replace(Regex("(\\d) (?=\\d)"), "$1"),
                        32,
                        K.Ink,
                        bold = true,
                        centre = true,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                    place?.let { Words("You are near\n$it", 17, K.Soft, centre = true) }
                }
                Row(Modifier.fillMaxWidth().height(122.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    if (t.asking) {
                        Voice.Round(KueSettings.Icons.CROSS, "No", K.Raised, K.Ink) { t.no() }
                        Voice.Round(KueSettings.Icons.TICK, "Yes", K.CallGreen, Color.White) { t.yes() }
                    }
                    if (t.asking || t.over)
                        // Once the calling app has been opened, its words say "Press the green button".
                        Voice.Round(PhoneIcons.CALL, number, if (t.over) K.CallGreen else K.CallRed, Color.White) {
                            if (t.over) start(context, services = true, trial = practice) else t.emergency()
                        }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Its settings

    fun now(): String =
        if (people.isEmpty()) "Nobody chosen"
        else people.size.toString() + if (people.size == 1) " person" else " people"

    @Composable
    fun Settings() {
        val context = LocalContext.current
        val look = K.look
        fun set(change: () -> Unit) {
            change()
            save(context)
        }
        var adding by remember { mutableStateOf(false) }
        Sheets.Frame("SOS", { Sheets.Emblem(ICON) }) {
            Words("Rings these people in order, then offers " + remember { emergency(context) } + ".", 13, K.Soft)
            val names by
                produceState<Map<Long, String>>(emptyMap(), people, Nav.resumes) {
                    value =
                        withContext(Dispatchers.IO) {
                            people.mapNotNull { id -> Contacts.person(context, id)?.let { id to it.name } }.toMap()
                        }
                }
            for ((i, id) in people.withIndex()) Row(
                Modifier.row().fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Words((i + 1).toString() + ".  " + (names[id] ?: ""), 17, K.Ink, modifier = Modifier.weight(1f))
                if (i > 0)
                    IconButton(PhoneIcons.UP, "Ring sooner", modifier = Modifier.atEnd()) {
                        set { people = people.toMutableList().also { it.add(i - 1, it.removeAt(i)) } }
                    }
                IconButton(KueSettings.Icons.CROSS, "Take off", modifier = Modifier.atEnd()) {
                    set { people = people - id }
                }
            }
            if (!Contacts.allowed(context))
                Sheets.LinkRow(
                    "Allow: Contacts",
                    picture = { KueSettings.Icon(PhoneIcons.CONTACT, 24.dp, K.KueBlue) },
                ) {
                    Host.askContacts()
                }
            else if (!adding)
                Sheets.LinkRow(
                    if (people.isEmpty()) "Choose who to ring" else "Add someone",
                    picture = { KueSettings.Icon(KueSettings.Icons.PLUS, 24.dp, K.Accent) },
                ) {
                    adding = true
                }
            else
                People.Finder { id ->
                    if (id in people) null
                    else
                        ({
                            set { people = people + id }
                            adding = false
                        })
                }
            if (people.isNotEmpty())
                Sheets.LinkRow(
                    "Practise: nobody is rung",
                    picture = { KueSettings.Icon(KueSettings.Icons.PLAY, 24.dp, K.Accent) },
                ) {
                    start(context, trial = true)
                }
            KueSettings.Toggle("Text them where I am", "A map link, sent as it rings.", texts, look, PhoneIcons.PIN) {
                set { texts = it }
            }
            KueSettings.Toggle(
                "Call if I say nothing",
                "Rings the first after about 30 seconds.",
                anyway,
                look,
                PhoneIcons.CALL,
            ) {
                set { anyway = it }
            }
            val need =
                remember(Nav.resumes) {
                    listOfNotNull(
                            Manifest.permission.CALL_PHONE to "Ring straight away",
                            Manifest.permission.RECORD_AUDIO to "Microphone, to answer by voice",
                            Manifest.permission.ACCESS_FINE_LOCATION to "Exact location",
                            if (BuildConfig.STORE) null else Manifest.permission.SEND_SMS to "Send texts by itself",
                        )
                        .filter { !has(context, it.first) }
                }
            for ((p, name) in need) Sheets.LinkRow(
                "Allow: $name",
                picture = { KueSettings.Icon(KueSettings.Icons.PRIVACY, 24.dp, K.KueBlue) },
            ) {
                if (p == Manifest.permission.ACCESS_FINE_LOCATION)
                    Host.askAll(listOf(Manifest.permission.ACCESS_COARSE_LOCATION, p))
                else Voice.allow(context, p)
            }
            Words(
                "No app may ring " +
                    remember { emergency(context) } +
                    " by itself: it is made ready, and the green button calls. The phone's own SOS can: press the power button 5 times. Set it up under Safety and emergency.",
                13,
                K.Soft,
            )
            Sheets.LinkRow("Phone settings", picture = { KueSettings.Icon(KueSettings.Icons.OPEN, 24.dp, K.Accent) }) {
                runCatching {
                    context.startActivity(
                        Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
    }

    /** For the picture tests. */
    internal fun show(t: SosTalk?, at: String? = null) {
        talk = t
        place = at
        practice = false
    }

    internal fun choose(context: Context, ids: List<Long>) {
        people = ids
        save(context)
    }
}
