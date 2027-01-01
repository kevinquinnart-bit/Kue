// v2027.1.1
package art.kquinn.kuephone

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A WhatsApp call begun in KuePhone, kept on KuePhone's own page. WhatsApp makes the call, and its page is there behind
 * this one: its "Start voice call?" is answered for the person, and it is muted, put on the speaker and ended from
 * here. It needs KuePhone switched on in Accessibility, to press WhatsApp's buttons, and notification access, to know
 * how the call is going.
 */
object AppCall {
    private val APPS = setOf("com.whatsapp", "com.whatsapp.w4b")

    enum class Stage {
        /** The app is being opened and its question answered. */
        OPENING,
        CALLING,
        TALKING,
        ENDED,
    }

    /** One call by app [pkg], to contact [who]. */
    class One(val pkg: String, val who: Long, val name: String) {
        var stage by mutableStateOf(Stage.OPENING)
            internal set

        /** What the app's own notification says of it. */
        var said by mutableStateOf("")
            internal set

        /** When they answered; 0 until then, or when the app doesn't say. */
        var since by mutableLongStateOf(0L)
            internal set

        var muted by mutableStateOf(false)
            internal set

        var loud by mutableStateOf(false)
            internal set

        internal var notice: StatusBarNotification? = null
        /** When End was tapped before there was a call to end; 0 otherwise. */
        internal var left = 0L
        internal val leaving: Boolean
            get() = left > 0

        /** The phone doesn't say whether it is on the speaker: what was pressed here is all there is to go by. */
        internal var blind = false
    }

    var now by mutableStateOf<One?>(null)
        internal set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** What is being pressed on the app's page. */
    private var job: Job? = null
    /** The look at how the call is going, and the wait to be sure that it is over. */
    private var watch: Job? = null
    private var going: Job? = null

    /** Whether [pkg]'s calls are ones that can be kept. */
    fun keeps(pkg: String): Boolean = !BuildConfig.STORE && pkg in APPS

    /** Whether they can be now. */
    fun can(context: Context, pkg: String): Boolean = keeps(pkg) && Phone.callsStay && ready(context) && Dots.connected

    /** Whether one is on: another can't be begun, and its page is shown in place of that. */
    fun on(context: Context, pkg: String): Boolean {
        val one = now?.takeIf { it.stage == Stage.CALLING || it.stage == Stage.TALKING } ?: return false
        if (!keeps(pkg)) return false
        Ui.say("You are on a call with " + one.name)
        CallLine.show(context)
        return true
    }

    /** What Android has to say yes to is there. */
    fun ready(context: Context): Boolean = KueAccess.on && Dots.allowed(context)

    /** Whether an app whose calls can be kept is on this phone. */
    fun here(): Boolean = Apps.all.any { keeps(it.pkg) && !it.otherProfile }

    /**
     * The app is about to be asked for the call [w]: KuePhone's own page goes over it, and its question is answered.
     * False when the app is to have the screen to itself, as ever.
     */
    fun begin(context: Context, w: Calls.Way): Boolean {
        if (!can(context, w.pkg)) return false
        val hands = KueAccess.here ?: return false
        val app = context.applicationContext
        drop()
        val one = One(w.pkg, w.person, w.name)
        now = one
        hands.cover { Page(one, hands.bars()) }
        hands.watch(one.pkg)
        // "Call Mary?" stays until this covers it, so nothing else is seen between the two.
        scope.launch {
            delay(600)
            Calls.asking = null
        }
        job = scope.launch {
            if (opens(app, hands, one)) {
                follow(app, one)
                front(app, hands, one)
            } else {
                // It wants something else, or End was tapped: its own page is left as it is.
                hands.uncover()
                hands.watch(null)
                if (now === one) now = null
            }
        }
        return true
    }

    /** Lets go of it all: the app wouldn't open, or another call is beginning. */
    fun drop() {
        job?.cancel()
        watch?.cancel()
        going?.cancel()
        going = null
        KueAccess.here?.run {
            uncover()
            watch(null)
        }
        now = null
    }

    /**
     * Until the app's call is up, its question answered on the way. Anything else that is asked (Android's yes for the
     * microphone, a fingerprint, no internet) is left in sight. False when no call came of it.
     */
    private suspend fun opens(app: Context, hands: KueAccess, one: One): Boolean {
        val begun = SystemClock.elapsedRealtime()
        var last = ""
        var at = 0L
        var times = 0
        var odd = 0L
        var seen = false
        var closed = 0L
        while (true) {
            val t = SystemClock.elapsedRealtime()
            if (one.leaving) {
                // Anything that still comes of it is ended as it comes ([look]).
                if (one.stage == Stage.ENDED || t - one.left > (if (one.notice == null) 3_000 else 8_000)) return false
                delay(150)
                continue
            }
            if (one.notice != null) return true
            if (t - begun > 40_000) return false
            if (t - begun > 9_000) hands.uncover()
            val page = withContext(Dispatchers.Default) { hands.page(one.pkg) }
            val front = withContext(Dispatchers.Default) { hands.front() }
            val yes = if (find(page, Hand.END) >= 0) -1 else yes(page, one.name)
            if (yes >= 0) {
                val what = page[yes].id + page[yes].words
                if (times < 4 && (what != last || t - at > 1_600)) {
                    last = what
                    at = t
                    times++
                    press(page[yes])
                }
            }
            // Something in the way that isn't the question: it is theirs to answer.
            val other = front != null && front != one.pkg && front != app.packageName
            val asks = front == one.pkg && yes < 0 && page.any { it.id == BUTTON }
            if (other || asks) {
                if (odd == 0L) odd = t
                if (t - odd > 700) hands.uncover()
            } else odd = 0L
            // Back on the home screen for good: it was closed.
            if (front == one.pkg) {
                seen = true
                closed = 0L
            } else if (front == app.packageName) {
                if (closed == 0L) closed = t
                if (t - closed > (if (seen && times == 0) 1_500 else 6_000)) return false
            }
            delay(100)
        }
    }

    /** KuePhone's page of the call put in front of the app's, and the cover taken off once it is. */
    private suspend fun front(app: Context, hands: KueAccess, one: One) {
        // The app's page comes up first: what it has begun by then goes on when it is behind.
        withTimeoutOrNull(1_500) {
            while (find(withContext(Dispatchers.Default) { hands.page(one.pkg) }, Hand.END) < 0) delay(80)
        }
        delay(250)
        if (now !== one || one.stage == Stage.ENDED) return
        CallLine.show(app)
        // However long a slow phone takes to draw it: till then the cover is what is seen.
        withTimeoutOrNull(8_000) { while (!CallActivity.seen) delay(50) }
        delay(400)
        hands.uncover()
        hands.watch(null)
    }

    // How it is going

    /** Every notification on the phone as they are now: whether the call is still on, and what is said of it. */
    fun look(context: Context, list: List<StatusBarNotification>) {
        val one = now ?: return
        if (one.stage == Stage.ENDED) return
        val n = list.firstOrNull { it.packageName == one.pkg && isCall(it.notification) }
        if (n == null) {
            // It can be put up afresh as they answer, and is gone for a moment.
            if (one.notice != null && going == null)
                going = scope.launch {
                    delay(500)
                    going = null
                    ended(context.applicationContext, one)
                }
            return
        }
        going?.cancel()
        going = null
        one.notice = n
        val x = n.notification.extras
        one.said = x?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val since = n.notification.`when`
        if (x?.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) == true && since > 0) {
            one.since = since
            one.stage = Stage.TALKING
        } else if (one.stage == Stage.OPENING) one.stage = Stage.CALLING
        if (one.leaving) hang(context, one)
    }

    /** Whether it tells of a call that is on, not of one coming in or one that was missed. */
    internal fun isCall(n: Notification): Boolean {
        if (n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) == 0) return false
        val type = n.extras?.getInt("android.callType", 0) ?: 0
        return type == 2 || type == 0 && n.category == Notification.CATEGORY_CALL && hangs(n) != null
    }

    /** What ends the call, in its notification. */
    private fun hangs(n: Notification): PendingIntent? =
        @Suppress("DEPRECATION") n.extras?.getParcelable<PendingIntent>("android.hangUpIntent")
            ?: n.actions?.firstOrNull { HANGS.containsMatchIn(it.title?.toString().orEmpty()) }?.actionIntent

    private val HANGS = Regex("^(?:hang ?up|end|end call|leave|leave call)$", RegexOption.IGNORE_CASE)

    /**
     * Keeps up with the phone's own sound: whether it is on the speaker; and, should its notifications stop being read,
     * that there is a call at all.
     */
    private fun follow(app: Context, one: One) {
        val audio = app.getSystemService(AudioManager::class.java)
        watch?.cancel()
        watch = scope.launch {
            var was = false
            var quiet = 0
            while (now === one && one.stage != Stage.ENDED) {
                @Suppress("DEPRECATION") if (job?.isActive != true && !one.blind) one.loud = audio.isSpeakerphoneOn
                if (audio.mode == AudioManager.MODE_IN_COMMUNICATION || Dots.connected) {
                    was = true
                    quiet = 0
                } else if (was && ++quiet >= 4) ended(app, one)
                delay(500)
            }
        }
    }

    /** It is over, whoever ended it: that is said, and the home screen is back in a moment. */
    private fun ended(app: Context, one: One) {
        if (now !== one || one.stage == Stage.ENDED) return
        one.stage = Stage.ENDED
        job?.cancel()
        scope.launch {
            val hands = KueAccess.here
            delay(900)
            if (CallActivity.up && InCall.calls.isEmpty() || hands?.covered == true) home(app)
            delay(250)
            hands?.uncover()
            hands?.watch(null)
            watch?.cancel()
            if (now === one) now = null
        }
    }

    /** The home screen in front; the call goes on. */
    internal fun home(app: Context) {
        runCatching {
            app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
            .onFailure { Report.note("home after a call: " + it.message) }
    }

    // Its buttons

    /** Ends it. */
    fun end(context: Context) {
        val one = now ?: return
        if (one.stage == Stage.ENDED) return
        if (one.notice != null) {
            hang(context, one)
            return
        }
        one.left = SystemClock.elapsedRealtime()
        home(context.applicationContext)
        scope.launch {
            delay(300)
            KueAccess.here?.uncover()
        }
    }

    private fun hang(context: Context, one: One) {
        val p = one.notice?.notification?.let { hangs(it) }
        val sent = p != null && runCatching { Dots.send(context, p) }.isSuccess
        if (!sent) {
            reach(context, one, Hand.END)
            return
        }
        // Still there after a while: by its own button.
        scope.launch {
            delay(2_500)
            if (now === one && one.stage != Stage.ENDED && going == null) reach(context, one, Hand.END)
        }
    }

    fun mute(context: Context) = now?.let { reach(context, it, Hand.MUTE) }

    fun speaker(context: Context) = now?.let { reach(context, it, Hand.SPEAKER) }

    /**
     * Presses the app's own button, with its page brought to the front under the cover; that page is left if it can't.
     */
    private fun reach(context: Context, one: One, what: Hand) {
        val hands = KueAccess.here
        val open = one.notice?.notification?.contentIntent ?: return
        val app = context.applicationContext
        if (hands == null) {
            runCatching { Dots.send(context, open) }
            return
        }
        if (job?.isActive == true) return
        job = scope.launch {
            val was = if (what == Hand.MUTE) one.muted else one.loud
            hands.cover { Page(one, hands.bars()) }
            hands.watch(one.pkg)
            // Shown as asked for at once; put right below when it came out otherwise.
            if (what == Hand.MUTE) one.muted = !was else if (what == Hand.SPEAKER) one.loud = !was
            delay(80)
            runCatching { Dots.send(context, open) }
            var pressed: Thing? = null
            withTimeoutOrNull(3_500) {
                while (pressed == null) {
                    val page = withContext(Dispatchers.Default) { hands.page(one.pkg) }
                    pressed = page.getOrNull(find(page, what))?.takeIf { press(it) }
                    if (pressed == null) delay(80)
                }
            }
            if (pressed == null) {
                Report.note("WhatsApp's own button wasn't found: $what")
                if (what == Hand.MUTE) one.muted = was else if (what == Hand.SPEAKER) one.loud = was
                hands.uncover()
                hands.watch(null)
                return@launch
            }
            if (what == Hand.END) return@launch
            delay(250)
            val page = withContext(Dispatchers.Default) { hands.page(one.pkg) }
            if (what == Hand.MUTE) muted(page)?.let { one.muted = it }
            else {
                // With headphones about it lists what there is to hear it on.
                val to = if (was) listOf("phone", "earpiece") else listOf("speaker")
                page.firstOrNull { it.words.trim().lowercase() in to && it.node != pressed?.node }?.let { press(it) }
                delay(400)
                @Suppress("DEPRECATION")
                one.blind = app.getSystemService(AudioManager::class.java).isSpeakerphoneOn == was
            }
            front(app, hands, one)
        }
    }

    private fun press(t: Thing): Boolean {
        var n = t.node
        repeat(4) {
            val it = n ?: return false
            if (it.isClickable) return it.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            n = it.parent
        }
        return false
    }

    // What is on the app's page

    /** One thing on a page: its [id] and [words], whether it can be pressed, and whether it is lit. */
    class Thing(
        val id: String,
        val words: String,
        val can: Boolean,
        val lit: Boolean = false,
        val node: AccessibilityNodeInfo? = null,
    )

    private const val BUTTON = "android:id/button1"
    private const val CANCEL = "android:id/button2"
    private val CALL = Regex("\\bcall\\b", RegexOption.IGNORE_CASE)
    private val YES = setOf("voice call", "start voice call", "start call", "call")

    /**
     * Which of [page] starts the call: the yes of "Start voice call?", or the telephone at the top of a chat. Under 0
     * when there is neither.
     */
    internal fun yes(page: List<Thing>, name: String): Int {
        val asked =
            page.any { it.id == CANCEL } &&
                page.any {
                    CALL.containsMatchIn(it.words) ||
                        name.isNotEmpty() && name in it.words ||
                        it.words.count { c -> c.isDigit() } >= 6
                }
        val button = page.indexOfFirst { it.id == BUTTON }
        if (button >= 0) return if (asked) button else -1
        return page.indexOfFirst { it.can && it.words.trim().lowercase() in YES }
    }

    /** The app's own buttons during a call: the ids they go by, and the words. */
    internal enum class Hand(val ids: Set<String>, words: String) {
        END(setOf("end_call_button", "end_call_btn"), "^(?:end|leave|hang ?up)(?: the)?(?: call)?$"),
        MUTE(setOf("mute_button", "mute_btn"), "\\b(?:un)?mute\\b"),
        SPEAKER(setOf("audio_route_button", "speaker_button", "speaker_btn"), "\\bspeaker(?:phone)?\\b");

        val words = Regex(words, RegexOption.IGNORE_CASE)
    }

    internal fun find(page: List<Thing>, what: Hand): Int {
        val byId = page.indexOfFirst { it.id.substringAfterLast('/') in what.ids }
        return if (byId >= 0) byId else page.indexOfFirst { it.can && what.words.containsMatchIn(it.words) }
    }

    /** Whether the microphone is off, by the app's own button; null when that doesn't say. */
    internal fun muted(page: List<Thing>): Boolean? {
        val b = page.getOrNull(find(page, Hand.MUTE)) ?: return null
        return if (b.lit || "unmute" in b.words.lowercase()) true else if (b.words.isNotBlank()) false else null
    }

    // The page

    /**
     * Who it is with, how it is going, and its buttons: on KuePhone's own page, and on the cover over the app's.
     * [bars]: the height in pixels of the phone's bars at the top and the foot, where a window isn't told of them.
     */
    @Composable
    fun Page(one: One, bars: Pair<Int, Int>? = null) {
        val context = LocalContext.current
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Box(Modifier.fillMaxSize().background(K.Page)) {
                val clear =
                    if (bars == null) Modifier.systemBarsPadding()
                    else with(dens) { Modifier.padding(top = bars.first.toDp(), bottom = bars.second.toDp()) }
                Column(
                    Modifier.fillMaxSize().then(clear).padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        Modifier.weight(1f).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Dialler.Face(one.who, one.name, 128)
                        Spacer(Modifier.height(16.dp))
                        Words(one.name, if (one.name.length > 16) 24 else 32, K.Ink, bold = true, centre = true)
                        Words(Calls.nameOf(one.pkg), 15, K.Soft, centre = true)
                        Words(
                            going(one),
                            17,
                            if (one.stage == Stage.TALKING) K.KueBlue else K.Soft,
                            centre = true,
                            modifier =
                                Modifier.padding(top = 10.dp).semantics {
                                    // Read out as it changes, but not each second of the time.
                                    if (one.stage != Stage.TALKING) liveRegion = LiveRegionMode.Polite
                                },
                        )
                    }
                    if (one.stage == Stage.ENDED) Spacer(Modifier.height(80.dp))
                    else {
                        Row(
                            Modifier.fillMaxWidth().height(84.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            if (one.stage != Stage.OPENING) {
                                InCall.Small(
                                    KueSettings.Icons.MIC,
                                    if (one.muted) "Muted" else "Mute",
                                    one.muted,
                                ) {
                                    mute(context)
                                }
                                InCall.Small(InCall.SOUND, "Speaker", one.loud) { speaker(context) }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        InCall.Big("End", K.CallRed, InCall.DOWN) { end(context) }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    /** How it is going, in a few words; the time once they have answered. */
    @Composable
    private fun going(one: One): String {
        var t by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(one) {
            while (true) {
                t = System.currentTimeMillis()
                delay(500)
            }
        }
        return when (one.stage) {
            Stage.OPENING -> "Calling"
            Stage.CALLING -> one.said.ifEmpty { "Calling" }
            Stage.TALKING -> InCall.clock(((t - one.since) / 1000).coerceAtLeast(0))
            Stage.ENDED -> "Call ended"
        }
    }

    /** On the home screen during the call: the way back to it. */
    @Composable
    fun Back() {
        val one = now ?: return
        if (one.stage != Stage.CALLING && one.stage != Stage.TALKING) return
        val context = LocalContext.current
        val shape = RoundedCornerShape(16.dp)
        Box(
            Modifier.fillMaxWidth().systemBarsPadding().padding(top = 6.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Row(
                Modifier.clip(shape)
                    .background(K.Panel)
                    .border(2.dp, K.CallGreen, shape)
                    .clickable(role = Role.Button, onClickLabel = "Back to the call") { CallLine.show(context) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(PhoneIcons.CALL, 24.dp, K.CallGreen)
                Spacer(Modifier.size(8.dp))
                Words(one.name + "  " + going(one), 17, K.Ink, bold = true)
            }
        }
    }

    // Its settings

    /** How it stands, in a word or two. */
    fun standing(context: Context): String =
        if (!Phone.callsStay) "Open WhatsApp" else if (ready(context)) "Stay in KuePhone" else "Not set up"

    /** Whether they stay; and, one step at a time, what is still to be switched on for it. */
    @Composable
    fun Settings() {
        val context = LocalContext.current
        val look = K.look
        KueSettings.Toggle("Stay in KuePhone", "", Phone.callsStay, look) { Phone.chooseCallsStay(it) }
        if (!Phone.callsStay) {
            KueSettings.Note("Calls open WhatsApp.", look)
            return
        }
        val dots = remember(Nav.resumes) { Dots.allowed(context) }
        if (!dots)
            Step("Step 1 of 2", "Allow notification access", "So KuePhone knows how the call is going.", "Allow") {
                Dots.ask(context)
            }
        else if (!KueAccess.on) {
            Step(
                "One thing to switch on",
                "KuePhone, in Accessibility",
                "So it can press WhatsApp's buttons for you. Look under Installed apps or Downloaded apps.",
                "Open Accessibility",
            ) {
                Actions.openAccessibility(context)
            }
            KueSettings.Note(
                "If Android says restricted: KuePhone's App info, three dots, Allow restricted settings. Then try again.",
                look,
            )
            Button("KuePhone's App info") { Voice.appPage(context) }
        } else {
            KueSettings.Fact("Now", "Ready", look)
            KueSettings.Note(
                "KuePhone looks at WhatsApp only for a call you start here. " +
                    "A few bank apps won't open while KuePhone is on in Accessibility.",
                look,
            )
        }
    }

    @Composable
    private fun Step(which: String, what: String, how: String, button: String, onTap: () -> Unit) {
        Words(which, 13, K.Soft)
        Words(what, 17, K.Ink, bold = true)
        KueSettings.Note(how, K.look)
        Button(button, main = true, onClick = onTap)
    }
}
