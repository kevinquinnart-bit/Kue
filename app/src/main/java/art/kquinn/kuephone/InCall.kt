// v2027.1.1
package art.kquinn.kuephone

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.InCallService
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import java.util.Locale
import kotlin.concurrent.thread
import kotlinx.coroutines.delay

/**
 * Calls as they happen, on KuePhone's own screen, once it is the phone's calling app. The phone still rings and
 * vibrates by itself, as it is set to; this shows who it is and has the buttons.
 */
object InCall {
    /** One call, kept up with. [who]: the contact it is with. */
    class One(val call: Call?) {
        var state by mutableIntStateOf(Call.STATE_NEW)
        var number by mutableStateOf<String?>(null)
        var who by mutableStateOf<Pair<Long, String>?>(null)
        var verdict by mutableStateOf<Spam.Verdict?>(null)
        var since by mutableLongStateOf(0L)
        var ended by mutableStateOf("")
        /** Whether the contacts have been looked in for them. */
        var looked = false
        /** It has ended, and goes from the screen in a moment. */
        internal var over = false
        /** What is left to send once the other end is ready: an extension, a PIN. */
        var more by mutableStateOf<String?>(null)
        val name: String
            get() =
                if (group) "Conference call"
                else who?.second ?: "Number hidden".takeIf { number.isNullOrBlank() } ?: number!!

        val group: Boolean
            get() = call?.details?.hasProperty(Call.Details.PROPERTY_CONFERENCE) == true

        val ringing: Boolean
            get() = state == Call.STATE_RINGING

        fun can(what: Int): Boolean = call == null || call.details.can(what)
    }

    val calls = mutableStateListOf<One>()
    var muted by mutableStateOf(false)
        internal set

    var route by mutableIntStateOf(CallAudioState.ROUTE_EARPIECE)
        internal set

    var routes by mutableIntStateOf(CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER)
        internal set

    internal var line: CallLine? = null

    /** The call on show: one ringing, else the one being talked on, else any. */
    val front: One?
        get() =
            calls.firstOrNull { it.ringing }
                ?: calls.firstOrNull { it.state != Call.STATE_HOLDING && it.state != Call.STATE_DISCONNECTED }
                ?: calls.firstOrNull()

    fun clock(secs: Long): String =
        if (secs >= 3600) String.format(Locale.UK, "%d:%02d:%02d", secs / 3600, secs / 60 % 60, secs % 60)
        else String.format(Locale.UK, "%d:%02d", secs / 60, secs % 60)

    fun answer(o: One) {
        o.call?.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun end(o: One) {
        val c = o.call ?: return
        if (o.ringing) c.reject(false, null) else c.disconnect()
    }

    /** Turned down with a text to say why. */
    private fun decline(context: Context, o: One, words: String) {
        val n = o.number
        o.call?.reject(false, null)
        if (n.isNullOrBlank()) return
        Texts.send(context, n, words)
    }

    private val EXCUSES =
        listOf("I'll call you back soon.", "Can't talk now. What's up?", "I'm driving. I'll call later.")

    @Composable
    fun Page(onClose: () -> Unit) {
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                val o = front
                if (o != null)
                    Column(
                        Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BackHandler { if (!o.ringing) onClose() }
                        if (o.ringing) Coming(o)
                        else if (o.state == Call.STATE_SELECT_PHONE_ACCOUNT) Which(o) else Talking(o)
                    }
            }
        }
    }

    @Composable
    private fun Who(o: One, size: Int) {
        val context = LocalContext.current
        val v = o.verdict
        val bad = v?.likely == true
        if (size >= 40) {
            Dialler.Face(o.who?.first, o.who?.second, size, bad)
            Spacer(Modifier.height(if (size < 128) 8.dp else 16.dp))
        }
        val shown =
            if (o.who == null && !o.number.isNullOrBlank() && !o.group) Dialler.shown(context, o.number!!) else o.name
        Words(
            shown,
            if (shown.length > 16) 24 else 32,
            K.Ink,
            bold = true,
            centre = true,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (o.who != null && !o.number.isNullOrBlank())
            Words(Dialler.shown(context, o.number!!), 15, K.Soft, centre = true)
        if (v != null && v.why.isNotEmpty() && o.who == null)
            Box(
                Modifier.padding(top = 10.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background((if (bad) K.Bad else K.Accent).copy(alpha = 0.22f))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Words(
                    if (bad) "Likely spam: " + v.why.replaceFirstChar { it.lowercase() } else v.why,
                    15,
                    K.Ink,
                    bold = true,
                    centre = true,
                )
            }
    }

    @Composable
    private fun ColumnScope.Coming(o: One) {
        val context = LocalContext.current
        var words by remember(o) { mutableStateOf(false) }
        var later by remember(o) { mutableStateOf(false) }
        Words("Incoming call", 15, K.KueBlue)
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Who(o, 148)
            BetweenUi.OnCall(o.number, writes = false)
        }
        KueMotion.Fold(later) {
            Box(Modifier.padding(bottom = 12.dp)) {
                BetweenUi.When {
                    Between.put(context, o.number.orEmpty(), o.name, it)
                    end(o)
                }
            }
        }
        KueMotion.Fold(words) {
            Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                for (e in EXCUSES) Box(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { decline(context, o, e) }
                        .padding(vertical = 14.dp)
                ) {
                    Words(e, 17, K.Ink)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            if (!o.number.isNullOrBlank())
                Small(PhoneIcons.MESSAGE, "Reply by text", words) {
                    words = !words
                    later = false
                }
            if (!o.number.isNullOrBlank() && !o.group)
                Small(BetweenUi.CLOCK, "Ring back", later, "Turn it down and be told to ring back") {
                    later = !later
                    words = false
                }
            Small("M5 9v6h3.5l5 4.5V4.5L8.5 9zM17 9.5l4.5 5M21.5 9.5l-4.5 5", "Silence", false) { silence(context) }
            if (o.who == null && !o.number.isNullOrBlank())
                Small(Spam.SHIELD, "Block", false) {
                    Spam.block(context, o.number!!, true)
                    end(o)
                }
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Big("Decline", K.CallRed, DOWN) { end(o) }
            Big("Answer", K.CallGreen, PhoneIcons.CALL) { answer(o) }
        }
        Spacer(Modifier.height(12.dp))
    }

    @SuppressLint("MissingPermission")
    private fun silence(context: Context) {
        runCatching { context.getSystemService(TelecomManager::class.java).silenceRinger() }
    }

    @Composable
    private fun ColumnScope.Talking(o: One) {
        val context = LocalContext.current
        val dens = LocalDensity.current
        var pad by remember { mutableStateOf(false) }
        var sent by remember(o) { mutableStateOf("") }
        var out by remember { mutableStateOf(false) }
        val live = calls.filter { it.state != Call.STATE_DISCONNECTED }
        val other = live.firstOrNull { it !== o }
        if (other != null)
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "Swap") { swap(o, other) }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Words(other.name + ", on hold", 15, K.Soft, modifier = Modifier.weight(1f))
                Words("Swap", 15, K.Accent, bold = true)
            }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // On a small screen the face gives way, so that how the call is going, and what is under it, stay in sight.
            val face = minOf(maxHeight - with(dens) { 130.sp.toDp() } - (if (o.group) 0.dp else 52.dp), 128.dp)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // With the keypad up there is room for the name alone.
                if (pad) Words(o.name, 24, K.Ink, bold = true, centre = true) else Who(o, face.value.toInt())
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(o) {
                    while (true) {
                        now = System.currentTimeMillis()
                        delay(500)
                    }
                }
                Words(
                    when (o.state) {
                        Call.STATE_ACTIVE ->
                            if (o.since > 0) clock(((now - o.since) / 1000).coerceAtLeast(0)) else "Connected"
                        Call.STATE_HOLDING -> "On hold"
                        Call.STATE_DISCONNECTED,
                        Call.STATE_DISCONNECTING -> o.ended.ifEmpty { "Call ended" }
                        else -> "Calling"
                    },
                    17,
                    if (o.state == Call.STATE_ACTIVE) K.KueBlue else K.Soft,
                    centre = true,
                    modifier =
                        Modifier.padding(top = 8.dp).semantics {
                            // Read out as it changes, but not each second of the time.
                            if (o.state != Call.STATE_ACTIVE) liveRegion = LiveRegionMode.Polite
                        },
                )
                if (!pad && !o.group) BetweenUi.OnCall(o.number, writes = o.state == Call.STATE_ACTIVE)
                Recording(o)
                o.more?.let { m ->
                    Button("Send $m", main = true) {
                        o.call?.postDialContinue(true)
                        o.more = null
                    }
                }
            }
        }
        if (o.state == Call.STATE_DISCONNECTED) {
            Spacer(Modifier.height(80.dp))
            return
        }
        if (pad) {
            Words(sent, 20, K.Ink, centre = true)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in listOf("123", "456", "789", "*0#")) Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    for (d in row) Dialler.Key(
                        d,
                        {
                            sent += d
                            o.call?.playDtmfTone(d)
                            Handler(Looper.getMainLooper()).postDelayed({ o.call?.stopDtmfTone() }, 180)
                        },
                    ) {}
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            KueMotion.Fold(out) {
                Column(Modifier.fillMaxWidth()) {
                    for ((r, w) in ROUTES) if (routes and r != 0)
                        More.ChoiceRow(w, route == r) {
                            line?.go(r)
                            out = false
                        }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Small(KueSettings.Icons.MIC, if (muted) "Muted" else "Mute", muted) { line?.setMuted(!muted) }
                Small(PhoneIcons.APPS, if (pad) "Hide keypad" else "Keypad", pad) { pad = !pad }
                val more = routes and (CallAudioState.ROUTE_BLUETOOTH or CallAudioState.ROUTE_WIRED_HEADSET) != 0
                Small(
                    SOUND,
                    if (more) ROUTES.firstOrNull { it.first == route }?.second ?: "Sound" else "Speaker",
                    route != CallAudioState.ROUTE_EARPIECE,
                ) {
                    if (more) out = !out
                    else
                        line?.go(
                            if (route == CallAudioState.ROUTE_SPEAKER) CallAudioState.ROUTE_WIRED_OR_EARPIECE
                            else CallAudioState.ROUTE_SPEAKER
                        )
                }
            }
            if (!pad)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    val held = o.state == Call.STATE_HOLDING
                    if (o.can(Call.Details.CAPABILITY_HOLD) || held)
                        Small(PhoneIcons.PAUSE, if (held) "Resume" else "Hold", held) {
                            if (held) o.call?.unhold() else o.call?.hold()
                        }
                    val join = o.call?.conferenceableCalls?.firstOrNull()
                    if (
                        other != null &&
                            (join != null || o.can(Call.Details.CAPABILITY_MERGE_CONFERENCE) && o.call != null)
                    )
                        Small("M6 4v5l6 5 6-5V4M12 14v6", "Join calls", false) {
                            if (join != null) o.call.conference(join) else o.call.mergeConference()
                        }
                    else if (other == null)
                        Small(KueSettings.Icons.PLUS, "Add call", false) { Dialler.open(context, tab = 1) }
                    if (Ear.can && o.state == Call.STATE_ACTIVE && remember(o) { Ear.paired(context) }) {
                        val on = CallTape.job?.let { it.one === o && it.phase != CallTape.Phase.FAILED } == true
                        Small(RECORD, if (on) "Recording" else "Record", on, if (on) "Stop recording" else "Record") {
                            CallTape.tapped(context, o)
                        }
                    }
                    if (o.who == null && !o.number.isNullOrBlank())
                        Small(Spam.SHIELD, "Block", false) {
                            Spam.block(context, o.number!!, true)
                            end(o)
                        }
                }
        }
        Spacer(Modifier.height(16.dp))
        Big("End", K.CallRed, DOWN) { end(o) }
        Spacer(Modifier.height(8.dp))
    }

    /** A disc in a ring. */
    private const val RECORD = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 15.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7z"

    /** Whether this call is being recorded, always in sight; or why not. */
    @Composable
    private fun Recording(o: One) {
        val j = CallTape.job?.takeIf { it.one === o } ?: return
        Row(
            Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (j.phase == CallTape.Phase.ON) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(K.CallRed))
                Spacer(Modifier.size(8.dp))
            }
            Words(
                when (j.phase) {
                    CallTape.Phase.STARTING -> "Starting to record"
                    CallTape.Phase.ON -> "Recording"
                    CallTape.Phase.FAILED -> "Not recording: " + j.why.replaceFirstChar { it.lowercase() }
                },
                15,
                if (j.phase == CallTape.Phase.FAILED) K.Bad else K.Ink,
                centre = true,
            )
        }
    }

    private val ROUTES =
        listOf(
            CallAudioState.ROUTE_BLUETOOTH to "Bluetooth",
            CallAudioState.ROUTE_WIRED_HEADSET to "Headset",
            CallAudioState.ROUTE_EARPIECE to "Phone",
            CallAudioState.ROUTE_SPEAKER to "Speaker",
        )

    private fun swap(o: One, other: One) {
        if (o.can(Call.Details.CAPABILITY_SWAP_CONFERENCE) && o.group && o.call != null) o.call.swapConference()
        else {
            if (o.state == Call.STATE_ACTIVE) o.call?.hold()
            other.call?.unhold()
        }
    }

    /** Two SIMs and none chosen: which to ring from. */
    @Composable
    private fun ColumnScope.Which(o: One) {
        val context = LocalContext.current
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Who(o, 96)
        }
        Words("Call with", 17, K.Soft)
        val tel = context.getSystemService(TelecomManager::class.java)
        val from =
            remember(o) {
                @Suppress("DEPRECATION")
                (o.call
                    ?.details
                    ?.intentExtras
                    ?.getParcelableArrayList<PhoneAccountHandle>(Call.AVAILABLE_PHONE_ACCOUNTS)
                    ?: runCatching { tel.callCapablePhoneAccounts }.getOrDefault(emptyList()))
            }
        for (h in from) Sheets.LinkRow(
            runCatching { tel.getPhoneAccount(h)?.label?.toString() }.getOrNull() ?: "SIM",
            picture = { KueSettings.Icon(Sim.ICON, 24.dp, K.Accent) },
        ) {
            o.call?.phoneAccountSelected(h, false)
        }
        Spacer(Modifier.height(20.dp))
        Big("End", K.CallRed, KueSettings.Icons.CROSS) { end(o) }
    }

    /** A loudspeaker, and a telephone put down. */
    internal const val SOUND = "M5 9v6h3.5l5 4.5V4.5L8.5 9zM16.5 9a4 4 0 0 1 0 6M19 6.5a8 8 0 0 1 0 11"
    internal const val DOWN = "M4 14.5c0-3 3.6-5 8-5s8 2 8 5v1.5l-4.5-.8-.6-2.7a12 12 0 0 0-5.8 0l-.6 2.7L4 16z"

    @Composable
    internal fun Small(icon: String, word: String, lit: Boolean, does: String = word, onTap: () -> Unit) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier.size(width = 96.dp, height = 84.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button, onClickLabel = does, onClick = onTap),
        ) {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(if (lit) K.Accent else K.Raised),
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(icon, 24.dp, if (lit) K.OnAccent else K.Ink, 2f)
            }
            Spacer(Modifier.height(4.dp))
            Words(word, 13, K.Soft, centre = true)
        }
    }

    @Composable
    internal fun Big(word: String, colour: Color, icon: String, onTap: () -> Unit) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier.widthIn(min = 96.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button, onClickLabel = word, onClick = onTap),
        ) {
            Box(Modifier.size(80.dp).clip(CircleShape).background(colour), contentAlignment = Alignment.Center) {
                KueSettings.Icon(icon, 36.dp, Color.White, 2.4f)
            }
            Spacer(Modifier.height(6.dp))
            Words(word, 15, K.Ink, bold = true)
        }
    }
}

/** Android's line to the calls themselves, while KuePhone is the phone's calling app. */
class CallLine : InCallService() {
    private val listen =
        object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) = look(call)

            override fun onDetailsChanged(call: Call, details: Call.Details) = look(call)

            override fun onPostDialWait(call: Call, left: String) {
                InCall.calls.firstOrNull { it.call === call }?.more = left
            }

            override fun onConferenceableCallsChanged(call: Call, others: MutableList<Call>) = look(call)
        }

    override fun onCreate() {
        super.onCreate()
        Boot.start(this)
        InCall.line = this
        Ear.follow(this)
    }

    override fun onDestroy() {
        InCall.line = null
        InCall.calls.clear()
        CallTape.follow(this)
        quiet()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        call.registerCallback(listen)
        val o = InCall.One(call)
        InCall.calls += o
        look(call)
        val hidden = call.details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED
        val number = if (hidden) null else call.details.handle?.schemeSpecificPart
        o.number = number
        CallTape.ready(this)
        thread {
            val who = number?.let { Spam.look(this, it) }
            val v =
                if (who != null) null
                else Spam.last?.takeIf { it.first == number }?.second ?: Spam.judge(Spam.facts(this, number))
            Handler(mainLooper).post {
                o.who = who
                o.looked = true
                if (o.ringing) o.verdict = v
                CallTape.follow(this)
                tell()
            }
        }
        if (o.ringing) tell() else show(this)
    }

    override fun onCallRemoved(call: Call) {
        call.unregisterCallback(listen)
        val o = InCall.calls.firstOrNull { it.call === call } ?: return
        CallTape.follow(this)
        gone(o)
        tell()
    }

    /** Ended, by either side: how stays on the screen for a moment, then its page goes. */
    private fun gone(o: InCall.One) {
        if (o.over) return
        o.over = true
        Handler(mainLooper)
            .postDelayed(
                {
                    InCall.calls.remove(o)
                    Dialler.seen++
                    tell()
                },
                900,
            )
    }

    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(s: CallAudioState) {
        InCall.muted = s.isMuted
        InCall.route = s.route
        InCall.routes = s.supportedRouteMask
    }

    fun go(route: Int) = @Suppress("DEPRECATION") setAudioRoute(route)

    override fun onBringToForeground(showDialpad: Boolean) = show(this)

    private fun look(call: Call) {
        val o = InCall.calls.firstOrNull { it.call === call } ?: return
        @Suppress("DEPRECATION") val s = call.state
        o.state = s
        o.since = call.details.connectTimeMillis
        if (s == Call.STATE_DISCONNECTED)
            o.ended =
                when (call.details.disconnectCause?.code) {
                    DisconnectCause.BUSY -> "Engaged"
                    DisconnectCause.ERROR ->
                        call.details.disconnectCause?.label?.toString()?.takeIf { it.isNotBlank() }
                            ?: "The call didn't go through"
                    else -> "Call ended"
                }
        CallTape.follow(this)
        // Without waiting for Android to take it off its list as well.
        if (s == Call.STATE_DISCONNECTED) gone(o)
        tell()
    }

    /**
     * The notification: while it rings, over whatever is on the screen or all of it on a locked phone; then the way
     * back to the call.
     */
    private fun tell() {
        val nm = getSystemService(NotificationManager::class.java)
        val o = InCall.front?.takeIf { it.state != Call.STATE_DISCONNECTED }
        if (o == null) {
            quiet()
            return
        }
        val ring = o.ringing
        val id = if (ring) "ringing" else "talking"
        nm.createNotificationChannel(
            NotificationChannel("ringing", "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel("talking", "Calls in progress", NotificationManager.IMPORTANCE_LOW)
        )
        val page =
            PendingIntent.getActivity(
                this,
                1,
                Intent(this, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        fun act(what: String, n: Int) =
            PendingIntent.getBroadcast(
                this,
                n,
                Intent(this, CallAct::class.java).setAction(what),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val b =
            NotificationCompat.Builder(this, id)
                .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                .kueLook(this)
                .setContentTitle(o.name)
                .setContentText(
                    if (!ring) "Call in progress"
                    else if (o.verdict?.likely == true) "Likely spam: " + o.verdict?.why else "Incoming call"
                )
                .setOngoing(true)
                .setCategory(Notification.CATEGORY_CALL)
                .setContentIntent(page)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setSilent(!ring)
        if (ring)
            b.setPriority(NotificationCompat.PRIORITY_MAX)
                .setFullScreenIntent(page, true)
                .addAction(0, "Decline", act("end", 2))
                .addAction(0, "Answer", act("answer", 3))
        else {
            b.addAction(0, "Hang up", act("end", 2))
            if (o.since > 0) b.setUsesChronometer(true).setWhen(o.since).setShowWhen(true)
        }
        runCatching { nm.notify(NOTE, b.build()) }.onFailure { Report.note("call notice: " + it.message) }
    }

    private fun quiet() {
        getSystemService(NotificationManager::class.java).cancel(NOTE)
    }

    companion object {
        private const val NOTE = 7001

        fun show(context: Context) {
            runCatching {
                context.startActivity(
                    Intent(context, CallActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                )
            }
                .onFailure { Report.note("call screen: " + it.message) }
        }
    }
}

/** Answer and Hang up from the notification. */
class CallAct : BroadcastReceiver() {
    override fun onReceive(context: Context, i: Intent) {
        val o = InCall.front ?: return
        if (i.action == "answer") {
            InCall.answer(o)
            CallLine.show(context)
        } else InCall.end(o)
    }
}

/** The call's own window, over the lock screen too; the screen goes off against an ear. */
class CallActivity : ComponentActivity() {
    private var near: PowerManager.WakeLock? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Boot.start(this)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val p = getSystemService(PowerManager::class.java)
        if (p.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK))
            near = p.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "kuephone:call")
        setContent {
            val none = InCall.calls.isEmpty()
            // A call by WhatsApp that is kept here, when there is no other.
            val theirs = AppCall.now
            LaunchedEffect(none, theirs == null) {
                if (none && theirs == null) {
                    delay(300)
                    if (InCall.calls.isEmpty() && AppCall.now == null) finishAndRemoveTask()
                }
            }
            val ear =
                if (none) theirs != null && !theirs.loud && theirs.stage != AppCall.Stage.ENDED
                else
                    InCall.route == CallAudioState.ROUTE_EARPIECE &&
                        InCall.front?.let { !it.ringing && it.state != Call.STATE_DISCONNECTED } == true
            LaunchedEffect(ear) { hold(ear) }
            if (none && theirs != null) {
                // The app's own page is what stands behind this one: back is to the home screen.
                BackHandler { AppCall.home(applicationContext) }
                AppCall.Page(theirs)
            } else InCall.Page { moveTaskToBack(true) }
        }
    }

    private fun hold(on: Boolean) {
        val w = near ?: return
        runCatching {
            if (on && !w.isHeld) w.acquire(4 * 3_600_000L)
            else if (!on && w.isHeld) w.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
        }
    }

    override fun onStart() {
        super.onStart()
        up = true
    }

    override fun onResume() {
        super.onResume()
        // Once what it shows has been drawn.
        val v = window.decorView
        v.postOnAnimation { v.postOnAnimation { seen = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) } }
    }

    override fun onPause() {
        super.onPause()
        seen = false
    }

    override fun onStop() {
        super.onStop()
        up = false
    }

    override fun onDestroy() {
        hold(false)
        super.onDestroy()
    }

    companion object {
        var up = false

        /** In front, and drawn. */
        internal var seen = false
            private set
    }
}
