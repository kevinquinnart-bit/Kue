// v2026.12.28.3
package art.kquinn.kuetv

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.PictureInPictureParams
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Rational
import android.view.Choreographer
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OneScreen.starting(this)
        if (Report.file == null) Report.keepIn(File(filesDir, "report.txt"))
        PhoneSetup.app = applicationContext
        val opening = savedInstanceState == null && !KuePanels.asks(intent)
        LibraryCache.readEarly(this)
        // How long the TV has been on tells a TV that restarted when switched on from one that only woke up.
        Report.note(
            "App",
            "opened, version " +
                BuildConfig.VERSION_NAME +
                "; the TV has been on for " +
                SystemClock.elapsedRealtime() / 60_000 +
                " min",
        )
        searchFrom(intent)
        KuePanels.opened(intent)
        // A TV left without its own home screen by an earlier try is put right first thing.
        Thread { runCatching { TvHome.repairIfBroken(applicationContext) } }.start()
        Stalls.start()
        Thread { runCatching { Report.note("Storage", Storage.line(applicationContext)) } }.start()
        runCatching { Report.note("Memory", Memory.line(applicationContext)) }
        // TV: what the TV's own channel list holds (the aerial, and the channels the TV apps add), written where a
        // computer can read it, to find out how Freely's way of opening channels can be brought into KueTV. On a phone,
        // Android 13 and later: allow notices once, so the "KueTV is on" notice after an update can show. Asked once
        // only.
        if (
            !isTv(this) &&
                Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                !getSharedPreferences("notices", MODE_PRIVATE).getBoolean("asked", false)
        ) {
            getSharedPreferences("notices", MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 33)
        }
        if (isTv(this)) Thread { TvChannels.writeProbe(applicationContext) }.start()
        if (isTv(this)) Thread { runCatching { UiSounds.load(applicationContext) } }.start()
        if (isTv(this)) Thread { runCatching { AerialLists.load(applicationContext) } }.start()
        // The report's page for the phone, open the whole time KueTV is on.
        if (isTv(this)) Thread { runCatching { ReportPage.open(applicationContext) } }.start()
        // A TV is always sideways. A phone turns with the way it is held.
        val tv = isTv(this)
        if (tv) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        // On a TV the screen stays on while KueTV is showing: the Fire TV screensaver doesn't come on over it.
        if (tv) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Looks.load(this)
        UiLang.load(this)
        Wake.all()
        setContent {
            MaterialTheme(
                colorScheme =
                    if (Looks.light) lightColorScheme(primary = Accent) else darkColorScheme(primary = Accent),
                typography = KueType,
            ) {
                // The text size chosen in Settings makes every line of lettering bigger, on every screen.
                val scale = remember(Choices.changes) { Choices.textSizeScales[Choices.textSize(this)] }
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalPhone provides !tv,
                    LocalTextScale provides scale,
                    LocalDensity provides Density(density.density, density.fontScale * scale),
                ) {
                    // On a TV, KueTV's own Home button watcher counts as something reading the screen aloud, so all the
                    // words and buttons were described for it again at every change, which held the remote up. It
                    // reads nothing, so there is nothing to describe unless a real screen reader is on.
                    Box(
                        (if (ScreenReader.on) Modifier else Modifier.clearAndSetSemantics {}).underOpening(),
                        propagateMinConstraints = true,
                    ) {
                        Grab { App() }
                    }
                }
            }
        }
        if (opening) Opening.start(this)
    }

    override fun onPause() {
        TvRemote.inFront = false
        super.onPause()
        HomeGuard.inFront = false
        // Left for a player, perhaps: whether the phone is still there is looked at now.
        if (isTv(this)) PhoneLink.knock()
    }

    override fun onResume() {
        super.onResume()
        ScreenReader.look(this)
        Resumes.count++
        launching = false
        // KueTV is on screen: the Home button watcher's black cover can come down, and Home comes here again.
        HomeGuard.shown()
        HomeGuard.left(this, false)
        // Just updated: the Home button watcher may need starting again.
        if (isTv(this)) Thread { HomeGuard.wakeIfAsleep(applicationContext) }.start()
        // The TV answers the phone (Play on the TV, sleep) while KueTV is open, Home button watcher or not.
        TvRemote.inFront = true
        if (isTv(this)) TvRemote.start(applicationContext)
        Prepared.say(this)
        // Once on each TV: say that KueTV can open by itself when the TV comes on, and where.
        if (isTv(this) && !Launcher.isHome(this)) {
            val p = getSharedPreferences("tv-start", MODE_PRIVATE)
            if (!p.getBoolean("told", false)) {
                p.edit().putBoolean("told", true).apply()
                kueToast(this, "KueTV can open with the TV: Settings › This TV.")
            }
        }
    }

    // Set while KueTV itself opens something (Google sign-in, the installer, another player, a VPN prompt),
    // so that isn't taken for leaving KueTV.
    private var launching = false

    override fun startActivity(intent: Intent, options: Bundle?) {
        launching = true
        super.startActivity(intent, options)
    }

    @Deprecated("Still what the activity-result tools call")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        launching = true
        // Whoever is using it is expected back, so an update waits longer.
        KueUpdate.opens(intent)
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    @Deprecated("Still what Google sign-in calls")
    override fun startIntentSenderForResult(
        intent: IntentSender,
        requestCode: Int,
        fillInIntent: Intent?,
        flagsMask: Int,
        flagsValues: Int,
        extraFlags: Int,
        options: Bundle?,
    ) {
        launching = true
        @Suppress("DEPRECATION")
        super.startIntentSenderForResult(intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options)
    }

    override fun onStart() {
        super.onStart()
        KueUpdate.opened()
        Screen.opened = true
        Screen.visible = true
        // Any other app's sound (the aerial, a channel's app) stops now KueTV is back.
        SoundFocus.take(this)
    }

    override fun onStop() {
        super.onStop()
        if (!OneScreen.isInUse(this)) return
        Screen.visible = false
        SoundFocus.drop(this)
        // A waiting update goes on in a while, on a phone where Android allows it without asking (as every Kue app).
        if (!isChangingConfigurations) Updates.left(applicationContext)
    }

    // Leaving KueTV (Home) while something plays: it carries on in a small picture in the corner, where the device
    // allows.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // On a TV, Home (or another app) closes KueTV completely: nothing stays running or showing in a corner.
        // As the TV's home screen, KueTV stays: it is what Home comes back to.
        if (isTv(this) && !launching && !Launcher.isHome(this)) {
            Report.note("App", "closed on leaving")
            finishAndRemoveTask()
            return
        }
        // Never a small picture in a corner on the TV: leaving for Freely's aerial or a channel's own app left KueTV's
        // player floating over it with no way to clear it.
        if (isTv(this)) return
        if (!Pip.wanted || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        }
            .onFailure { Report.note("Player", "couldn't go to a small picture: " + it.message) }
    }

    // A spare button on the remote (Guide, red, green, yellow, blue), when set in Settings to open part of KueTV.
    // The Home button (through the Home watcher) brings KueTV back: it goes to its own Home, leaving the player.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (OneScreen.asksHome(intent)) HomePresses.count++
        searchFrom(intent)
        KuePanels.opened(intent)
    }

    /** Words to search for handed to KueTV (Android's search request): Search opens on them. */
    private fun searchFrom(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEARCH) return
        val words = intent.getStringExtra(SearchManager.QUERY)?.trim().orEmpty()
        if (words.isNotEmpty()) {
            Report.note("Search", "asked from outside KueTV: \"$words\"")
            VoiceSearch.ask(words)
        }
    }

    private val arrows = ArrowPresses()
    private val DPAD_MOVES =
        intArrayOf(
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
        )

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (Opening.takes(event)) return true
        if (SpareKeys.keys.any { it.code == event.keyCode } && SpareKeys.action(this, event.keyCode) != "Nothing") {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) SpareKeys.pressed(this, event.keyCode)
            return true
        }
        // TV: one press, one move that can be seen, and a held arrow goes at a pace that can be stopped on one thing.
        if (isTv(this)) {
            val now = SystemClock.uptimeMillis()
            val k = event.keyCode
            if (k in DPAD_MOVES && event.action == KeyEvent.ACTION_DOWN) {
                val across = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT
                if (arrows.drops(event.repeatCount > 0, across, HeldKeys.fast, event.eventTime, now)) return true
                val frames = Choreographer.getInstance()
                frames.postFrameCallback {
                    frames.postFrameCallback { arrows.seen(SystemClock.uptimeMillis()) }
                }
            } else if (
                (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) &&
                    arrows.dropsOk(event.action == KeyEvent.ACTION_DOWN, event.downTime)
            )
                return true
        }
        // TV: a quiet tick as the remote moves, a fuller one for OK, a lower one for Back (not over a programme).
        if (isTv(this)) {
            val k = event.keyCode
            if (event.action == KeyEvent.ACTION_DOWN)
                when (k) {
                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN,
                    KeyEvent.KEYCODE_DPAD_LEFT,
                    KeyEvent.KEYCODE_DPAD_RIGHT -> UiSounds.move(this)
                    // Back sounds the moment it is pressed, over a programme too, so it is plain it was heard.
                    KeyEvent.KEYCODE_BACK -> if (event.repeatCount == 0) UiSounds.back(this, always = true)
                }
            else if (event.action == KeyEvent.ACTION_UP && !event.isCanceled)
                when (k) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER -> UiSounds.ok(this)
                }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        Pip.inPip = isInPictureInPictureMode
    }
}

/** Whether anything on this device may read KueTV's screen: a screen reader, for one. KueTV's own watcher doesn't. */
internal object ScreenReader {
    var on by mutableStateOf(true)
        private set

    /** Looks again whenever one is switched on or off, KueTV on screen or not. */
    fun watch(context: Context) {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager ?: return
        manager.addAccessibilityStateChangeListener { look(app) }
        manager.addTouchExplorationStateChangeListener { look(app) }
        if (Build.VERSION.SDK_INT >= 33) manager.addAccessibilityServicesStateChangeListener { look(app) }
        look(app)
    }

    fun look(context: Context) {
        val listening =
            (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager)
                ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .orEmpty()
        on = listening.isEmpty() || listening.any { it.resolveInfo?.serviceInfo?.packageName != context.packageName }
    }
}

/**
 * Which of the remote's arrow presses to leave out, so KueTV never goes past what was wanted.
 *
 * A press made while the screen was stuck is not a step further: the person hadn't seen the last one happen. So of the
 * presses that waited together, the first counts. A held arrow starts to go on a moment after its first move is seen,
 * not after it was pressed; then along a row (the sections, the boxes, the buttons over a programme) at a pace that can
 * be stopped on one, and down a list as fast as the list can. An OK that waited behind a press left out is left out
 * too: it would open something else.
 */
internal class ArrowPresses {
    /** The last move let through, until it is on screen. */
    private var onItsWay = false
    private var movedAt = 0L
    /** When the last move could be seen. */
    private var seenAt = 0L
    /** The last move was a press, not a held arrow going on. */
    private var fresh = false
    /** The last move had waited: the screen was stuck, so what was pressed before it was seen waited with it. */
    private var stuck = false
    /** A press has been left out since the last move was seen. */
    private var leftOut = false
    private var leftOutSeenAt = 0L
    private var okLeftOut = false

    /**
     * Whether to leave out an arrow [sentAt], arriving [now]. [winding]: a held arrow winds a film, faster and faster.
     */
    fun drops(held: Boolean, across: Boolean, winding: Boolean, sentAt: Long, now: Long): Boolean {
        val waited = now - sentAt > STALE_MS
        if (held) {
            if (onItsWay || waited) return true
            if (!winding) {
                if (fresh && now - seenAt < HOLD_MS) return true
                if (across && now - movedAt < ACROSS_MS) return true
            }
        } else if ((waited || stuck) && (onItsWay || sentAt < seenAt)) {
            leftOut = true
            leftOutSeenAt = now
            return true
        }
        fresh = !held
        stuck = waited
        onItsWay = true
        movedAt = now
        return false
    }

    /** The last move is on screen. */
    fun seen(now: Long) {
        onItsWay = false
        seenAt = now
        if (leftOut) leftOutSeenAt = now
        leftOut = false
    }

    /** Whether to leave out OK, pressed [downAt]: it was meant for where an arrow left out would have gone. */
    fun dropsOk(down: Boolean, downAt: Long): Boolean {
        if (down) okLeftOut = leftOutSeenAt > 0 && (leftOut || downAt < leftOutSeenAt)
        return okLeftOut.also { if (!down) okLeftOut = false }
    }

    private companion object {
        const val STALE_MS = 250L
        const val HOLD_MS = 250L
        const val ACROSS_MS = 220L
    }
}

/**
 * Set while a held ◀ or ▶ winds a film, which goes faster the longer it is held, so none of its repeats are dropped.
 */
internal object HeldKeys {
    @Volatile var fast = false
}

/** What the loading screen is waiting on, and since when, so a long wait says where it is stuck. */
internal object LoadStep {
    var step by mutableStateOf("")
    var sinceMs by mutableLongStateOf(0L)
    /** The loading page is what KueTV is showing. */
    var onScreen by mutableStateOf(false)

    fun set(text: String) {
        step = text
        sinceMs = SystemClock.uptimeMillis()
    }
}

/** Goes up each time the TV's Home button brings KueTV to the front: KueTV then shows its own Home. */
internal object HomePresses {
    var count by mutableIntStateOf(0)
}

/** Goes up each time KueTV comes back to the front, for example back from another app or the app store. */
internal object Resumes {
    var count by mutableIntStateOf(0)
}

/** What the screens' lists are made of. */
private class ToMake(
    val loaded: Library?,
    val free: List<Channel>,
    val others: List<Pair<Account, Library>>,
    val irishFirst: Boolean,
)

/** How the person has the lists shown: made again only when some of this is different. */
private data class ShownAs(
    val lists: Int,
    /** Of live TV, films and series, the categories left out, and the order of the rest. */
    val hidden: List<Set<String>>,
    val order: List<List<String>>,
    val names: Map<String, String>,
    val hiddenChannels: Set<String>,
) {
    /** The lists shown so: channels under names of the person's own, without what is hidden, each kind in its order. */
    fun of(lib: Library): Library =
        lib.renamed(names)
            .without(hidden[0], hidden[1], hidden[2])
            .inOrder(order[0], order[1], order[2])
            .withoutChannels(hiddenChannels)

    companion object {
        fun now(context: Context, lib: Library, kids: Boolean): ShownAs {
            // A kids profile: adult categories hidden too.
            val adult: (List<Category>) -> Set<String> = { cats ->
                if (kids) cats.filter { Profiles.isAdult(it.name) }.mapTo(HashSet()) { it.id } else emptySet()
            }
            return ShownAs(
                lib.number,
                listOf(
                    Choices.hidden(context, "live") + adult(lib.liveCategories),
                    Choices.hidden(context, "film") + adult(lib.filmCategories),
                    Choices.hidden(context, "show") + adult(lib.showCategories),
                ),
                listOf("live", "film", "show").map { Choices.order(context, it) },
                Renames.all(context),
                HiddenChannels.all(context),
            )
        }
    }
}

/** The time since [from], for the report: "2.4 seconds". */
private fun seconds(from: Long): String =
    String.format(Locale.UK, "%.1f", (SystemClock.uptimeMillis() - from) / 1000f) + " seconds"

/** What is playing: the list it came from (so ▲ ▼ can change channel), where in it, and its kind. */
internal class Playing(val items: List<Playable>, val index: Int, val live: Boolean, val vlc: Boolean = false)

@Composable
internal fun App() {
    val context = LocalContext.current
    var account by remember { mutableStateOf(AccountStore.load(context)) }
    var editing by remember { mutableStateOf(false) }
    // What the provider last sent. The lists the screens use, [library], are these with any free channels added.
    var loaded by remember { mutableStateOf<Library?>(null) }
    /** When the provider's lists in use were fetched from the provider (0 until they are in). */
    var libraryAt by remember { mutableLongStateOf(0L) }
    val noProvider = remember(Choices.changes) { Choices.noProvider(context) }
    val freeLinks = remember(FreeStore.changes) { FreeStore.all(context) }
    val addOns = remember(AddOnStore.changes) { AddOnStore.all(context) }
    // The player asks these for the add-ons' TV channels, in the subtitle language chosen.
    LaunchedEffect(addOns) { AddOns.inUse = addOns }
    val chosenLang = remember(Choices.changes) { Choices.subtitleLang(context) }
    LaunchedEffect(chosenLang) { AddOns.lang = Langs.of(chosenLang) }
    var free by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var freeOpen by remember { mutableStateOf(false) }
    // Other providers chosen in Settings › Your provider to be in the lists too.
    var others by remember { mutableStateOf<List<Pair<Account, Library>>>(emptyList()) }
    // The lists the screens use, made away from the screen: with tens of thousands of channels, making them (and the
    // channels' rows and Live TV's lists) on the screen held the remote up for up to 7 seconds.
    var built by remember { mutableStateOf<Library?>(null) }
    val irishFirst = remember(Choices.changes, Weather.country) { Choices.irishFirst(context) }
    val irishNow by rememberUpdatedState(irishFirst)
    // One making at a time, each finished before the next: the free channels, another provider's or the country coming
    // in used to start it all over again, so on opening the loading page stayed until the last of them had come.
    LaunchedEffect(Unit) {
        snapshotFlow { ToMake(loaded, free, others, irishNow) }
            .conflate()
            .collect { parts ->
                Versions.irishFirst = parts.irishFirst
                val base = parts.loaded
                if (base == null) {
                    built = null
                    return@collect
                }
                if (built == null) LoadStep.set("Sorting your channels")
                val from = SystemClock.uptimeMillis()
                val first = built == null
                built =
                    withContext(Dispatchers.Default) {
                        val made = Combined.merge(base, parts.others).withFree(parts.free)
                        // With nothing to add to them these are the lists already in use, put together the old way.
                        (if (made === base) made.again() else made).also {
                            it.liveIndex
                            ChannelLists.update(it)
                        }
                    }
                val rows = built?.groups?.size ?: 0
                if (first) Report.note("Provider", "sorting the channels took " + seconds(from) + ": $rows rows")
            }
    }
    val library = built
    var problem by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf<Playing?>(null) }
    // Multiview: several live channels at once, from the player.
    var multi by remember { mutableStateOf<Playing?>(null) }
    // A spare button asking for part of KueTV: whatever is playing closes first.
    LaunchedEffect(SpareKeys.asked) {
        if (SpareKeys.asked != null) {
            playing = null
            multi = null
        }
    }
    LaunchedEffect(HomePresses.count) { if (HomePresses.count > 0) multi = null }
    // What is set to record in the cloud goes to the cloud recorder whenever it changes, and every half hour: each with
    // its channel's free versions first, so the provider's one connection stays free for watching.
    LaunchedEffect(TimedStore.changes, CloudRecorder.changes, library) {
        if (!CloudRecorder.isSet(context)) return@LaunchedEffect
        delay(2_000)
        while (true) {
            val plans = TimedStore.all(context).filter { it.where == RecordOn.CLOUD && !it.whole }
            val groups = library?.groups.orEmpty()
            val sources: (Timed) -> CloudRecorder.Sources = { plan ->
                val group = groups.firstOrNull { g -> g.versions.any { it.channel.url == plan.url } }
                if (group == null) CloudRecorder.Sources(listOf(plan.url), 0)
                else {
                    // Only versions from the country it was set on: another's can be showing something else.
                    val place = group.versions.first { it.channel.url == plan.url }.place
                    // A locked version plays only where its key is: recorded anywhere else it can never be played.
                    val same =
                        group.versions.filter {
                            (it.place == place || it.place.isEmpty()) && Drm.of(it.channel.url) == null
                        }
                    val free = same.filter { it.free }.map { it.channel.url }.filter { it.isNotBlank() }.distinct()
                    val paid =
                        (same.filter { !it.free && !it.other } + same.filter { it.other })
                            .map { it.channel.url }
                            .filter { it.isNotBlank() && it !in free }
                            .distinct()
                    // The provider's own kept copy, for a clean one overnight when the recording has gaps.
                    val keeps = same.firstOrNull { it.channel.catchupDays > 0 && !it.other }?.channel
                    val account = library?.account
                    val catchUp =
                        if (keeps == null || account == null) ""
                        else
                            runCatching {
                                    Provider.catchupUrlAt(
                                        account,
                                        keeps.id,
                                        plan.startMs - GuideOffset.ms,
                                        ((plan.stopMs - plan.startMs) / 60_000 + 5).toInt(),
                                        library.serverAheadSec,
                                    )
                                }
                                .getOrDefault("")
                    if (free.isEmpty() && paid.isEmpty()) CloudRecorder.Sources(listOf(plan.url), 0, catchUp)
                    else CloudRecorder.Sources(free + paid, free.size, catchUp)
                }
            }
            val sent =
                withContext(Dispatchers.IO) {
                    runCatching { CloudRecorder.sendPlans(context, TimedStore.changedAt(context), plans, sources) }
                }
            Report.note(
                "Cloud recorder",
                sent.exceptionOrNull()?.let { "couldn't send the plans: " + it.message }
                    ?: sent.getOrNull()?.let { "has " + it + " to record" }
                    ?: "has a newer list from the other device",
            )
            delay(30 * 60_000L)
        }
    }
    // What the cloud recorder is doing: every half minute while something is being recorded, else every ten.
    LaunchedEffect(CloudRecorder.changes, Resumes.count, TimedStore.changes) {
        while (CloudRecorder.isSet(context)) {
            val was = CloudRecorder.onProvider
            withContext(Dispatchers.IO) { CloudRecorder.look(context) }
            val now = CloudRecorder.onProvider
            if (now != null && was == null && playing?.live == true)
                kueToast(context, "● Recording " + now.title + " from your provider. Stop watching to keep it clean.")
            val at = System.currentTimeMillis()
            val soon =
                TimedStore.all(context).any {
                    it.where == RecordOn.CLOUD && it.startMs - 60_000 <= at && it.stopMs + 180_000 > at
                }
            delay(if (soon) 30_000L else 10 * 60_000L)
        }
    }
    PhoneLinkQuestion()
    // A video the phone sent to play here.
    LaunchedEffect(TvRemote.videoAsked) {
        val v = TvRemote.videoAsked ?: return@LaunchedEffect
        TvRemote.videoAsked = null
        multi = null
        playing = Playing(listOf(v), 0, false)
    }
    // What the browsing screen was showing, kept while the player covers it, so closing the player
    // comes back to the same list, at the same place, on the row or poster that was playing.
    val browse = remember(account, reload) { BrowseState(saved = Place.read(context)) }
    // Home pressed on the remote: close whatever is playing and show KueTV's Home.
    LaunchedEffect(HomePresses.count) {
        if (HomePresses.count == 0) return@LaunchedEffect
        playing = null
        browse.section = Section.HOME
    }
    // Words said into KueTV on the phone (or the mic here): Search, with them in it.
    LaunchedEffect(VoiceSearch.asks) {
        val words = VoiceSearch.pending ?: return@LaunchedEffect
        VoiceSearch.pending = null
        playing = null
        // Kept as Search opens: Search starts empty only when opened by hand.
        browse.keepSearch = browse.section != Section.SEARCH
        browse.section = Section.SEARCH
        browse.query = words
    }
    // The profile in use: its own favourites, history, watched marks and places. A kids profile hides adult categories.
    val profileId = remember(Profiles.changes) { Profiles.currentId(context) }
    val kids = remember(Profiles.changes) { Profiles.current(context).kids }
    val favourites = remember(profileId) { Favourites(context.applicationContext) }
    // "Add another provider": the provider details screen, empty, with the one in use kept on the list.
    var addingProvider by remember { mutableStateOf(false) }
    // What the last backup or restore said, for the Google Drive page.
    var driveNote by remember { mutableStateOf("") }
    var driveSignIn by remember { mutableStateOf(false) }
    var addOnsOpen by remember { mutableStateOf(false) }
    var accountOpen by remember { mutableStateOf<AddOnAccount?>(null) }
    var addLinkOpen by remember { mutableStateOf(false) }
    var reportOpen by remember { mutableStateOf(false) }
    var categoriesOpen by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }
    var healthOpen by remember { mutableStateOf(false) }
    // A film or episode that can play from an add-on or from the provider's own copy, waiting for the user to pick.
    var choice by remember { mutableStateOf<Playing?>(null) }
    // A live channel picked while a recording is using every screen the provider allows: asked about first.
    var clash by remember { mutableStateOf<Playing?>(null) }
    // How many screens the provider allows at once, asked when the lists are in; null when it doesn't say.
    var screensAllowed by remember { mutableStateOf<Int?>(null) }
    /** Something of the provider's asked for while the cloud recorder needs the provider: what to do is asked. */
    var cloudClash by remember { mutableStateOf<Playing?>(null) }
    // What the lists show: everything the provider sent, less the categories chosen to be hidden. Made away from the
    // screen, with the channels' rows and Live TV's lists, as [built] is: made on the screen it would hold the remote
    // up. The last lists stay up while new ones are made.
    var shownLibrary by remember { mutableStateOf<Library?>(null) }
    var shownAs by remember { mutableStateOf<ShownAs?>(null) }
    LaunchedEffect(library, Choices.changes, kids, Renames.changes, HiddenChannels.changes) {
        val lib = library
        if (lib == null) {
            shownLibrary = null
            shownAs = null
            return@LaunchedEffect
        }
        val asked = withContext(Dispatchers.Default) { ShownAs.now(context, lib, kids) }
        // Most settings have nothing to do with the lists.
        if (asked == shownAs) return@LaunchedEffect
        shownLibrary = withContext(Dispatchers.Default) { asked.of(lib).also { it.getReady() } }
        shownAs = asked
    }
    // Each time KueTV comes to the front: carry on copying any recordings that are waiting for Google Drive.
    LaunchedEffect(Resumes.count) { Recordings.wake(context) }
    // Anything a torrent left behind, if the app was closed while one played, is cleared when the app opens.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { Torrents.folder(context).deleteRecursively() }
            // Where an older version kept torrents.
            runCatching { context.externalCacheDir?.let { File(it, "torrents").deleteRecursively() } }
        }
    }
    // Programmes set to record or to remind: make sure each still has its alarm.
    LaunchedEffect(Unit) {
        runCatching {
            TimedStore.arm(context)
            Reminders.arm(context)
        }
    }
    remember {
        GuideOffset.load(context)
        RecordOn.load(context)
        true
    }
    // While KueTV is on screen: every few seconds, is a reminded programme starting?
    LaunchedEffect(Screen.visible) {
        while (Screen.visible) {
            runCatching { Reminders.check(context) }
            delay(10_000)
        }
    }
    // A newer version downloaded last time is no longer needed once the app starts afresh.
    // The update folder is tidied by the update check itself, once it knows no newer version is waiting.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { ShiftBuffer.tidy(context) } }
    // The VPN: what it is doing, for its page; and on opening, connect it if that was chosen.
    LaunchedEffect(Unit) {
        Vpn.listen(context)
        if (!Vpn.connectOnOpen(context) || Vpn.details(context).isEmpty) return@LaunchedEffect
        // The engine says how it is a moment after the app opens; a VPN already on is left alone.
        delay(1_500)
        if (Vpn.isOn || Vpn.isTrying) return@LaunchedEffect
        if (Vpn.permissionAsk(context) != null) {
            Report.note(
                "VPN",
                "not connected on opening: the device's permission for KueTV's VPN hasn't been given yet",
            )
            return@LaunchedEffect
        }
        runCatching { Vpn.start(context) }.onFailure { Report.note("VPN", "not connected on opening: " + it.message) }
    }
    // Keeping in step with a paired device: while KueTV is on screen, this device answers the other when it
    // asks, and every minute asks the other what it has, taking each part that was changed more recently there.
    LaunchedEffect(Unit) { Sync.onByDefault(context) }
    val scope0 = rememberCoroutineScope()
    val pairKey = remember(Sync.changes) { Sync.key(context) }
    // Everything that makes KueTV the user's own, in parts: what the two devices keep in step, and what a backup holds.
    val kinds = listOf("live", "film", "show")
    val bodies: () -> Map<String, String> = {
        val a = AccountStore.load(context)
        mapOf(
            "account" to listOf(a.server, a.user, a.pass, a.playlist).joinToString("\n"),
            "favourites" to favourites.keys.sorted().joinToString("\n"),
            "favouriteOrder" to favourites.order.joinToString("\n"),
            "categoryOrder" to
                kinds.joinToString("\n") { kind -> kind + "=" + Choices.order(context, kind).joinToString("\u0001") },
            "stremio" to Stremio.export(context),
            "addOns" to AddOnStore.all(context).joinToString("\n") { it.toJson() },
            "free" to FreeStore.all(context).joinToString("\n"),
            "hidden" to
                kinds.joinToString("\n") { kind ->
                    kind + "=" + Choices.hidden(context, kind).sorted().joinToString("\u0001")
                },
            "subtitles" to Choices.subtitles(context).toString() + "\n" + Choices.subtitleLang(context),
            // On beats off when neither device has changed it since it began to be shared ([Sync.newer] takes the
            // longer).
            "madeSubtitles" to AutoSubs.export(context),
            "places" to Positions.export(context),
            "reminders" to Reminders.all(context).sortedBy { it.id }.joinToString("\n") { it.toJson() },
            "vpn" to Vpn.details(context).let { d -> d.user + "\u0002" + d.pass + "\u0002" + d.config },
            "watched" to Watched.export(context),
            "played" to Positions.exportParts(context),
            "recent" to Recent.export(context),
            "mycategories" to MyCategories.export(context),
            "renames" to Renames.export(context),
            "channelOrder" to ChannelOrder.export(context),
            // What is set to record, and which device records it, kept in step. An old plan with no device named goes
            // where the setting says (the TV unless changed).
            "recordPlans" to
                TimedStore.all(context)
                    .filter { !it.whole }
                    .map { if (it.where.isEmpty()) it.copy(where = RecordOn.newWhere) else it }
                    .sortedBy { it.id }
                    .joinToString("\n") { it.toJson() },
            "cloud" to CloudRecorder.address(context) + "\u0002" + CloudRecorder.key(context),
            "recordWishes" to Wishes.all(context).sorted().joinToString("\n"),
            "recordSkipped" to SeriesLinks.skipped(context).sorted().joinToString("\n"),
            "recordSeries" to
                SeriesLinks.all(context)
                    .map { if (it.where.isEmpty()) it.copy(where = RecordOn.newWhere) else it }
                    .let { list -> SeriesLinks.lines(list) },
        )
    }
    val take: (String, String) -> Unit = { name, body ->
        val lines = body.split('\n')
        when (name) {
            "account" ->
                if (lines.size == 4) {
                    val theirs = Account(lines[0], lines[1], lines[2], lines[3])
                    AccountStore.save(context, theirs)
                    // The lists load again from the new provider details.
                    account = theirs
                }
            "favourites" -> favourites.replaceAll(lines.filter { it.isNotEmpty() }.toSet())
            "favouriteOrder" -> favourites.putInOrder(lines.filter { it.isNotEmpty() })
            "categoryOrder" ->
                for (line in lines) {
                    val kind = line.substringBefore('=')
                    if (kind in kinds)
                        Choices.order(
                            context,
                            kind,
                            line.substringAfter('=', "").split('\u0001').filter { it.isNotEmpty() },
                        )
                }
            "stremio" -> Stremio.import(context, body)
            "addOns" -> AddOnStore.replaceAll(context, lines.mapNotNull { AddOn.fromJson(it) })
            "free" -> FreeStore.replaceAll(context, lines.filter { it.isNotBlank() })
            "hidden" ->
                for (line in lines) {
                    val kind = line.substringBefore('=')
                    if (kind in kinds)
                        Choices.hidden(
                            context,
                            kind,
                            line.substringAfter('=', "").split('\u0001').filter { it.isNotEmpty() }.toSet(),
                        )
                }
            "subtitles" ->
                if (lines.size == 2) {
                    Choices.subtitles(context, lines[0] == "true")
                    Choices.subtitleLang(context, lines[1])
                }
            "madeSubtitles" -> AutoSubs.import(context, body)
            "places" -> Positions.import(context, body)
            "reminders" -> Reminders.replaceAll(context, lines.mapNotNull { Reminder.fromJson(it) })
            "vpn" ->
                body.split('\u0002', limit = 3).takeIf { it.size == 3 }?.let { Vpn.adopt(context, it[2], it[0], it[1]) }
            "watched" -> Watched.import(context, body)
            "played" -> Positions.importParts(context, body)
            "recent" -> Recent.import(context, body)
            "mycategories" -> MyCategories.import(context, body)
            "renames" -> Renames.import(context, body)
            "channelOrder" -> ChannelOrder.import(context, body)
            "recordPlans" -> TimedStore.replaceAll(context, lines.mapNotNull { Timed.fromJson(it) })
            "recordSeries" -> SeriesLinks.import(context, body)
            "recordWishes" -> Wishes.replaceAll(context, lines.filter { it.isNotBlank() })
            "recordSkipped" -> SeriesLinks.putSkipped(context, lines.filter { it.isNotBlank() }.toSet())
            "cloud" -> body.split('\u0002').takeIf { it.size == 2 }?.let { CloudRecorder.set(context, it[0], it[1]) }
        }
    }
    LaunchedEffect(Screen.visible, pairKey) {
        if (!Screen.visible || pairKey.isEmpty()) return@LaunchedEffect
        val server =
            SyncServer(pairKey) { theirs ->
                Sync.agree(context, theirs).also { agreed ->
                    // Kept after the answer has gone, so the door isn't closed under it.
                    if (agreed.isNotEmpty() && agreed != pairKey)
                        scope0.launch {
                            delay(1_000)
                            Sync.setKey(context, agreed)
                        }
                }
            }
        val answering = server.start()
        Report.note(
            "Sync",
            if (answering) "on: answering the other device"
            else "on, but this device couldn't open its door to be asked; it can still ask",
        )
        try {
            var round = 0
            while (true) {
                // Gathered and packed away from the screen: on it, this held the remote up for up to 6 seconds every
                // 15.
                var mine = withContext(Dispatchers.Default) { Sync.current(context, bodies()) }
                val way = Sync.direction(context)
                // Taking only: nothing of this device's is offered to the other.
                Sync.published =
                    withContext(Dispatchers.Default) { Sync.pack(if (way == Sync.TAKE) emptyMap() else mine) }
                // The other device is asked straight away, then every minute.
                if (round % 4 == 0) {
                    val others =
                        withContext(Dispatchers.IO) {
                            runCatching { Sync.pull(context, pairKey) }.getOrDefault(emptyList())
                        }
                    for (theirs in others) {
                        // Sending only: nothing is taken from the other.
                        val wanted = if (way == Sync.SEND) emptyMap() else Sync.newer(mine, theirs)
                        for ((name, part) in wanted) {
                            runCatching { take(name, part.body) }
                            // Noted as it now stands here, with the time it was changed there, so it isn't sent back as
                            // a change of this device's.
                            Sync.adopted(
                                context,
                                name,
                                withContext(Dispatchers.Default) { bodies()[name].orEmpty() },
                                part.at,
                            )
                        }
                        if (wanted.isNotEmpty()) {
                            Report.note(
                                "Sync",
                                "took from the other device: " + wanted.keys.sorted().joinToString(", "),
                            )
                            Sync.tookNote(wanted.keys)
                            // Says what came across, so keep in step can be seen working.
                            kueToast(context, "Synced: " + Sync.words(wanted.keys))
                            mine = withContext(Dispatchers.Default) { Sync.current(context, bodies()) }
                            Sync.published =
                                withContext(Dispatchers.Default) {
                                    Sync.pack(if (way == Sync.TAKE) emptyMap() else mine)
                                }
                        }
                    }
                }
                round++
                delay(15_000)
            }
        } finally {
            server.stop()
        }
    }
    // The backup in Google Drive: the same parts, in one small file.
    val scope = rememberCoroutineScope()
    val backUpNow: suspend () -> String = {
        val drive = Recordings.drive(context)
        try {
            if (!drive.signedIn) "Sign in to Google Drive first."
            else {
                val text = withContext(Dispatchers.Default) { Backup.pack(bodies()) }
                withContext(Dispatchers.IO) { drive.putText(Backup.FILE, text) }
                Backup.done(context)
                Report.note("Backup", "saved to Google Drive: " + text.length / 1024 + " KB")
                "Backed up to Google Drive just now."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Report.note("Backup", "failed: " + e.message)
            "Couldn't back up: " + (e.message ?: "something went wrong")
        }
    }
    val restoreNow: suspend () -> String = {
        val drive = Recordings.drive(context)
        try {
            val text = if (!drive.signedIn) null else withContext(Dispatchers.IO) { drive.getText(Backup.FILE) }
            val parts = text?.let { Backup.unpack(it) }
            when {
                !drive.signedIn -> "Sign in to Google Drive first."
                text == null -> "There is no backup in this Google Drive yet."
                parts == null -> "The backup in Google Drive couldn't be read."
                else -> {
                    for ((name, body) in parts) runCatching { take(name, body) }
                    Report.note("Backup", "restored from Google Drive: " + parts.keys.sorted().joinToString(", "))
                    "Restored from Google Drive."
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Report.note("Backup", "restore failed: " + e.message)
            "Couldn't restore: " + (e.message ?: "something went wrong")
        }
    }
    // Android's own backup: the same parts as the Drive backup, kept in one small file that Android copies to the
    // person's Google account itself, free, private and not counted against their Drive. Google's Drive rules need
    // its permission for apps that back up into Drive themselves; this needs none.
    LaunchedEffect(Resumes.count, library != null) {
        if (library == null) return@LaunchedEffect
        delay(20_000)
        withContext(Dispatchers.IO) {
            runCatching { AutoBackup.keep(context, Backup.pack(withContext(Dispatchers.Default) { bodies() })) }
                .onFailure { Report.note("Backup", "phone's own backup file not written: " + it.message) }
        }
    }
    // A new phone or TV with KueTV put back by Android: everything comes back from that file, once.
    LaunchedEffect(Unit) {
        val text = withContext(Dispatchers.IO) { AutoBackup.waiting(context) } ?: return@LaunchedEffect
        val parts = Backup.unpack(text) ?: return@LaunchedEffect
        for ((name, body) in parts) runCatching { take(name, body) }
        AutoBackup.used(context)
        Report.note(
            "Backup",
            "set-up brought back from the phone's own backup: " + parts.keys.sorted().joinToString(", "),
        )
        kueToast(context, "Your KueTV set-up came back from this device's backup.")
    }
    // Backing up by itself: by default every time KueTV opens, once the lists are in.
    LaunchedEffect(Resumes.count, library != null) {
        if (library == null || !Recordings.drive(context).signedIn || !Backup.due(context)) return@LaunchedEffect
        delay(30_000)
        driveNote = backUpNow()
    }
    // The free UK and Irish guides: read once the lists are in, for the channels the provider has no guide for.
    val guidesOn =
        remember(FreeGuides.changes) {
            FreeGuides.all(context).filter { FreeGuides.isOn(context, it.id) }.joinToString { it.id }
        }
    LaunchedEffect(library?.groups?.size, guidesOn, Resumes.count, FreeGuides.matchChanges) {
        val lib = library ?: return@LaunchedEffect
        if (guidesOn.isEmpty()) return@LaunchedEffect
        delay(if (FreeGuides.matchChanges > 0) 1_000 else 15_000)
        withContext(Dispatchers.IO) {
            runCatching {
                val hand = FreeGuides.matches(context)
                val byHand =
                    lib.groups
                        .mapNotNull { g ->
                            g.versions
                                .firstNotNullOfOrNull { hand[it.channel.id] }
                                ?.let { FreeGuides.key(g.guideName) to it }
                        }
                        .toMap()
                val irish = lib.groups.filter { g -> g.versions.any { it.place == Places.IRE } }.map { it.name }
                FreeGuides.refresh(context, lib.groups.map { it.name }, byHand = byHand, alsoIrish = irish)
            }
        }
        NowNext.forgetEmpty()
    }
    // Provider details that have loaded are kept on the list, to switch back to later.
    LaunchedEffect(loaded != null, account) { if (loaded != null) Providers.keep(context, account) }
    // On opening, for each add-ons account signed in to (Stremio, Nuvio): its add-ons brought in, and ones taken out
    // there taken out here.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            for (a in AddOnAccounts.signedIn(context)) runCatching { a.bringIn(context) }
                .onFailure { Report.note(a.label, "bringing in on opening failed: " + it.message) }
        }
    }
    // Each add-on is read again when the app opens, so the lists of films and series it offers are up to date.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            for (a in AddOnStore.all(context)) runCatching { AddOns.read(a.base) }
                .getOrNull()
                ?.let { fresh -> if (fresh != a) AddOnStore.update(context, fresh) }
        }
    }
    // The health check's last results, and once a day a fresh one, quietly, once the lists have loaded.
    LaunchedEffect(Unit) { Health.restore(context) }
    LaunchedEffect(library != null) {
        val lib = library ?: return@LaunchedEffect
        if (!Health.dueDaily(context) || Health.running) return@LaunchedEffect
        delay(20_000)
        withContext(Dispatchers.IO) { runCatching { Health.run(context, account, lib) } }
    }
    // Each time KueTV comes to the front, and every 10 minutes while it is on screen: is a newer version on the
    // download? One found is downloaded at once, then offered on screen (after whatever is playing is closed).
    LaunchedEffect(Resumes.count) { withContext(Dispatchers.IO) { Updates.checkAndFetch(context.applicationContext) } }
    LaunchedEffect(Unit) {
        while (true) {
            delay(10 * 60_000L)
            if (Screen.visible) withContext(Dispatchers.IO) { Updates.checkAndFetch(context.applicationContext) }
        }
    }

    // The free channel lists: read when the app opens, when one is added or removed, and on a reload.
    LaunchedEffect(freeLinks, reload, addOns, AddOnChannels.changes) {
        free =
            withContext(Dispatchers.IO) {
                val lists = freeLinks.flatMap { link ->
                    runCatching { Provider.loadFree(link) }
                        .onFailure {
                            Report.note("Free channels", FreeStore.label(link) + " couldn't be read: " + it.message)
                        }
                        .getOrDefault(emptyList())
                }
                // The TV channels the add-ons list (Stremio's live TV add-ons, say).
                val fromAddOns = runCatching {
                    AddOns.tvChannels(addOns, leftOut = AddOnChannels.hidden(context))
                }
                    .getOrDefault(emptyList())
                if (fromAddOns.isNotEmpty())
                    Report.note("Free channels", fromAddOns.size.toString() + " TV channels from add-ons")
                lists + fromAddOns
            }
        Report.note(
            "Free channels",
            free.size.toString() + " channels in all, from " + freeLinks.size + " lists and the add-ons",
        )
    }
    LaunchedEffect(account, reload, noProvider) {
        if (!account.isSet) {
            // No provider: the app runs on free channel lists and add-ons alone.
            loaded = if (noProvider) Library(emptyList(), emptyList(), emptyList(), emptyList()) else null
            return@LaunchedEffect
        }
        loaded = null
        problem = null
        // Opening the app: the lists kept here from last time are shown at once. A reload always fetches them afresh.
        val file = LibraryCache.file(context)
        LoadStep.set("Reading the lists kept on this device")
        val readStart = SystemClock.uptimeMillis()
        val kept = if (reload == 0) withContext(Dispatchers.IO) { LibraryCache.readOnce(context, account) } else null
        Report.note(
            "Provider",
            "reading the kept lists took " +
                seconds(readStart) +
                ": " +
                when {
                    reload != 0 -> "skipped for a reload"
                    kept != null -> "found"
                    file.exists() -> "file there (" + file.length() / 1024 + " KB) but not used"
                    else -> "no file"
                },
        )
        if (kept == null) LoadStep.set("Asking your provider for the lists")
        if (kept != null) {
            loaded = kept.library
            libraryAt = kept.at
            val age = System.currentTimeMillis() - kept.at
            Report.note(
                "Provider",
                "opened on the lists kept here, fetched " +
                    age / 60_000 +
                    " minutes ago: " +
                    kept.library.channels.size +
                    " channels, " +
                    kept.library.films.size +
                    " films, " +
                    kept.library.shows.size +
                    " series",
            )
            return@LaunchedEffect
        }
        try {
            loaded =
                withContext(Dispatchers.IO) {
                    Provider.load(account).also { fresh -> runCatching { LibraryCache.write(file, account, fresh) } }
                }
            libraryAt = System.currentTimeMillis()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ProviderProblem) {
            Report.note("Provider", "loading failed: " + e.message)
            problem = e.message
        } catch (e: Exception) {
            Report.note("Provider", "loading failed: " + e.javaClass.name + " · " + e.message)
            problem = "Something went wrong loading your channels. Try again."
        }
        loaded?.let {
            Report.note(
                "Provider",
                "loaded: " + it.channels.size + " channels, " + it.films.size + " films, " + it.shows.size + " series",
            )
        }
    }
    // The provider's lists fetched afresh, on opening and while KueTV stays open: the TV keeps KueTV open for days (it
    // is the home screen), so its lists would fall behind the phone's. Looked at once the lists are in, each time KueTV
    // comes back to the front and every hour; fetched when older than the usual few hours, one fetch at a time and not
    // while something plays, as two sets of lists are in memory meanwhile. If the provider can't be reached, the lists
    // in use stay.
    LaunchedEffect(account) {
        while (account.isSet) {
            snapshotFlow { loaded != null && playing == null && multi == null }.first { it }
            val seen = Resumes.count
            val inUse = loaded
            val age = System.currentTimeMillis() - libraryAt
            var again = 60 * 60_000L
            if (inUse != null && age !in 0 until LibraryCache.FRESH_MS) {
                try {
                    val fresh =
                        withContext(Dispatchers.IO) {
                            Provider.load(account).also { LibraryCache.write(LibraryCache.file(context), account, it) }
                        }
                    val changed = withContext(Dispatchers.Default) { !LibraryCache.same(fresh, inUse) }
                    Report.note(
                        "Provider",
                        "lists " +
                            age / 60_000 +
                            " minutes old, fetched afresh: " +
                            if (changed) "changed, now " + fresh.films.size + " films, " + fresh.shows.size + " series"
                            else "no changes",
                    )
                    libraryAt = System.currentTimeMillis()
                    if (changed && loaded === inUse) loaded = fresh
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Report.note("Provider", "fetching afresh failed, keeping the lists in use: " + e.message)
                    // A TV that has just come on has no internet for its first moments.
                    again = 2 * 60_000L
                }
            }
            withTimeoutOrNull(again) { snapshotFlow { Resumes.count }.first { it != seen } }
        }
    }
    // The other providers' lists: kept ones at once, fetched afresh when old. One that can't be reached is left out.
    LaunchedEffect(account, reload, Combined.changes, Providers.changes) {
        val chosen = Combined.chosen(context).filter { it != account && it.isSet }
        if (chosen.isEmpty()) {
            others = emptyList()
            return@LaunchedEffect
        }
        others =
            withContext(Dispatchers.IO) {
                chosen.mapNotNull { a ->
                    val file = LibraryCache.file(context, a)
                    val kept = if (reload == 0) LibraryCache.read(file, a) else null
                    val lib =
                        if (kept != null && System.currentTimeMillis() - kept.at in 0 until LibraryCache.FRESH_MS)
                            kept.library
                        else
                            try {
                                Provider.load(a).also { runCatching { LibraryCache.write(file, a, it) } }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Report.note(
                                    "Provider",
                                    Providers.label(a) + " (shown alongside) couldn't be loaded: " + e.message,
                                )
                                kept?.library
                            }
                    lib?.also { Combined.register(a, it.serverAheadSec) }?.let { a to it }
                }
            }
        Report.note(
            "Provider",
            others.size.toString() +
                " other providers in the lists: " +
                others.sumOf { it.second.channels.size } +
                " channels",
        )
    }
    // Every showing set to record: the showings still to come in each channel's guide are set, each time the app opens.
    LaunchedEffect(library != null, Resumes.count, SeriesLinks.changes) {
        val lib = library ?: return@LaunchedEffect
        val account = lib.account ?: return@LaunchedEffect
        // Showings left set by a series taken off earlier.
        withContext(Dispatchers.Default) {
                RecordPlans.orphans(TimedStore.all(context), SeriesLinks.all(context), Wishes.all(context))
            }
            .forEach { TimedStore.remove(context, it) }
        val skipped = SeriesLinks.skipped(context)
        for (link in SeriesLinks.all(context)) {
            val group =
                lib.groupOf[link.channelId] ?: lib.groups.firstOrNull { it.name == link.channelName } ?: continue
            // A series set on the UK version stays with the UK version's guide.
            val from = group.guideFor(link.channelId)
            val listing = runCatching {
                NowNext.get(account, from.channel.id, group.guideName(from))
            }
                .getOrDefault(emptyList())
            val set = TimedStore.all(context).map { it.id }.toSet()
            for (t in SeriesLinks.showings(link, listing, System.currentTimeMillis())) {
                if (SeriesLinks.skipKey(t.channel, t.startMs) in skipped) continue
                if (t.id !in set) TimedStore.add(context, t)
                // Set before episodes were known (or before the guide said which it is): told now.
                else
                    TimedStore.all(context)
                        .firstOrNull { it.id == t.id }
                        ?.let { old ->
                            if (old.ep != t.ep || !old.series || old.about != t.about)
                                TimedStore.add(context, old.copy(ep = t.ep, series = true, about = t.about))
                        }
            }
        }
    }
    // Programmes wished for: set to record as soon as a guide lists them, on whichever channel.
    LaunchedEffect(library != null, Resumes.count, Wishes.changes, FreeGuides.changes) {
        val lib = library ?: return@LaunchedEffect
        val wishes = Wishes.all(context)
        if (wishes.isEmpty()) return@LaunchedEffect
        delay(3_000)
        readFavouriteGuides(lib, favourites)
        val now = System.currentTimeMillis()
        val skipped = SeriesLinks.skipped(context)
        for (wish in wishes) {
            val new =
                withContext(Dispatchers.Default) {
                    val guides =
                        searchGuides(lib, wish, now, 400).groupBy({ it.first }, { it.second }).map { (g, list) ->
                            Triple(g.name, g.versions[g.start].channel.url, list)
                        }
                    val set = TimedStore.all(context)
                    Wishes.showings(wish, guides, now).filter { t ->
                        SeriesLinks.skipKey(t.channel, t.startMs) !in skipped &&
                            set.none {
                                it.id == t.id ||
                                    Timed.sameShowing(it, t.channel, t.startMs) ||
                                    (t.ep.isNotEmpty() && it.ep == t.ep)
                            }
                    }
                }
            new.forEach { TimedStore.add(context, it) }
            new.firstOrNull()?.let { t ->
                kueToast(
                    context,
                    "● Set to record: " +
                        t.title +
                        ", " +
                        SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(Date(t.startMs)) +
                        " on " +
                        t.channel,
                )
                Report.note("Recordings", "wished for and found: " + t.title + ", " + new.size + " showings")
            }
        }
    }
    // How many screens the provider allows at once, for the warning before watching while a recording is made.
    LaunchedEffect(library?.account) {
        val acc = library?.account ?: return@LaunchedEffect
        screensAllowed = withContext(Dispatchers.IO) { runCatching { Provider.subscription(acc)?.screens }.getOrNull() }
    }
    // Opening KueTV on a channel, as chosen in Settings › Watching: once, when the lists are first in.
    var openedOn by remember { mutableStateOf(false) }
    LaunchedEffect(library != null) {
        val lib = library ?: return@LaunchedEffect
        if (openedOn) return@LaunchedEffect
        openedOn = true
        val choice = OpenOn.get(context)
        val group =
            when {
                choice.isEmpty() -> null
                choice == "last" -> lib.liveIndex.at(Recent.all(context).take(1)).firstOrNull()
                else -> lib.liveIndex.byId[choice]
            } ?: return@LaunchedEffect
        if (AddOns.showable(group.lightest.url)) LastLive.item = Playable(group.name, group.lightest.url)
        playing = Playing(listOf(livePlayable(group, lib.account, lib.serverAheadSec)), 0, true)
    }
    // On a phone the screens keep clear of the notch and the bars; the player uses the whole screen.
    val reminder = Reminders.showing
    /** OK on a reminder: watch that channel, in place of whatever is showing. */
    val watchReminded: () -> Unit = {
        val r = Reminders.showing
        Reminders.showing = null
        val group = r?.let { library?.groupOf?.get(it.channelId) }
        if (group != null) {
            browse.resumeKey = null
            if (AddOns.showable(group.lightest.url)) LastLive.item = Playable(group.name, group.lightest.url)
            playing = Playing(listOf(livePlayable(group, library?.account, library?.serverAheadSec ?: 0)), 0, true)
        }
    }
    // The home internet gone for 15 seconds, on a TV with an aerial: the aerial is offered, once each time it goes.
    LaunchedEffect(Unit) {
        AutoSubs.carryOn(context)
        NetWatch.start(context)
        Report.note("Aerial", withContext(Dispatchers.Default) { Aerial.describe(context) })
    }
    LaunchedEffect(NetWatch.online) {
        if (NetWatch.online) {
            Aerial.offering = false
            return@LaunchedEffect
        }
        delay(15_000)
        if (
            !NetWatch.online &&
                Aerial.offerWhenOffline(context) &&
                withContext(Dispatchers.Default) { Aerial.available(context) }
        )
            Aerial.offering = true
    }
    val watchAerial: () -> Unit = {
        Aerial.offering = false
        playing = null
        multi = null
        if (!Aerial.open(context)) kueToast(context, "The TV's aerial channels wouldn't open.")
    }
    // A reminder that isn't answered goes after a minute and a half.
    LaunchedEffect(reminder) {
        if (reminder == null) return@LaunchedEffect
        delay(90_000)
        if (Reminders.showing == reminder) Reminders.showing = null
    }
    // Whether the main screen is the one showing (no player, no page of its own): only then the update card shows.
    val onMain = remember { BooleanArray(1) }
    onMain[0] = false
    val phoneHere = LocalPhone.current
    // The update card's Update, for OK on a TV remote; Not now puts the offer off until KueTV next starts.
    val updateTap = remember { arrayOfNulls<() -> Unit>(1) }
    val putOffUpdate: () -> Unit = {
        Updates.putOff = Updates.offer?.code ?: 0
        Updates.offer = null
    }
    Box(
        Modifier.fillMaxSize()
            .background(Looks.backdrop)
            .then(if (playing == null) Modifier.safeDrawingPadding() else Modifier)
            // With a reminder up, OK watches it and Back puts it away, before anything underneath sees those keys.
            .onPreviewKeyEvent { e ->
                // With the aerial offered, OK watches it and Back puts the offer away.
                if (Aerial.offering)
                    return@onPreviewKeyEvent when (e.key) {
                        Key.DirectionCenter,
                        Key.Enter,
                        Key.NumPadEnter -> {
                            if (e.type == KeyEventType.KeyUp) watchAerial()
                            true
                        }
                        Key.Back -> {
                            if (e.type == KeyEventType.KeyUp) Aerial.offering = false
                            true
                        }
                        else -> false
                    }
                if (Reminders.showing == null) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionCenter,
                    Key.Enter,
                    Key.NumPadEnter -> {
                        if (e.type == KeyEventType.KeyUp) watchReminded()
                        true
                    }
                    Key.Back -> {
                        if (e.type == KeyEventType.KeyUp) Reminders.showing = null
                        true
                    }
                    else -> false
                }
            }
    ) {
        val lib = shownLibrary
        val whole = library
        val now = playing
        when {
            // Only the player is on screen while it plays, so no key can reach the lists behind it.
            // A fresh player for each thing played, so "From the start" begins clean in place of the live channel.
            multi != null -> {
                DisposableEffect(Unit) {
                    UiSounds.muted = true
                    onDispose { UiSounds.muted = false }
                }
                val m = multi!!
                MultiviewScreen(
                    m.items,
                    m.index,
                    onClose = { multi = null },
                    onWatch = { i ->
                        multi = null
                        playing = Playing(m.items, i, true)
                    },
                )
            }
            now != null && (now.vlc || PlayerEngine.vlc(context)) ->
                androidx.compose.runtime.key(now) {
                    DisposableEffect(Unit) {
                        UiSounds.muted = true
                        onDispose { UiSounds.muted = false }
                    }
                    VlcScreen(now.items, now.index, now.live, onClose = { playing = null })
                }
            now != null ->
                androidx.compose.runtime.key(now) {
                    DisposableEffect(Unit) {
                        UiSounds.muted = true
                        onDispose { UiSounds.muted = false }
                    }
                    PlayerScreen(
                        now.items,
                        now.index,
                        now.live,
                        onClose = { playing = null },
                        onFromStart = { programme -> playing = Playing(listOf(programme), 0, false) },
                        onMultiview = { items, index ->
                            playing = null
                            multi = Playing(items, index, true)
                        },
                        onVlc = { items, index -> playing = Playing(items, index, now.live, vlc = true) },
                        // ◀ on a live channel: back to the Live TV list, on that channel, in the category it was in if
                        // it is there.
                        onChannels =
                            if (!now.live || whole == null) null
                            else
                                ({ item ->
                                    val group = whole.liveIndex.playing(item)
                                    if (group != null) {
                                        val login = whole.account != null
                                        val cat = browse.liveCategory
                                        val inCat =
                                            when {
                                                cat.startsWith(MyCategories.PREFIX) ->
                                                    MyCategories.all(context)
                                                        .firstOrNull { it.id == cat }
                                                        ?.channels
                                                        .orEmpty()
                                                        .contains(group.id)
                                                cat == ALL || cat == RECENT -> true
                                                cat == FAVOURITES ->
                                                    group.versions.any {
                                                        Favourites.key(it.channel, login) in favourites.keys
                                                    }
                                                cat == Library.FREE_ALL -> group.versions.any { it.free }
                                                // A topic (Sport, News...): the channel is in it when one of its
                                                // categories is.
                                                cat.startsWith(Topics.PREFIX) -> {
                                                    val topics = whole.liveIndex.categoryTopic
                                                    group.versions.any { v ->
                                                        topics[v.channel.categoryId] == cat.removePrefix(Topics.PREFIX)
                                                    }
                                                }
                                                else -> group.versions.any { it.channel.categoryId == cat }
                                            }
                                        if (!inCat)
                                            browse.liveCategory =
                                                if (
                                                    group.versions.any {
                                                        Favourites.key(it.channel, login) in favourites.keys
                                                    }
                                                )
                                                    FAVOURITES
                                                else ALL
                                        browse.resumeKey = "live:" + group.id
                                        browse.liveOn = group
                                        browse.jumpLive = true
                                        browse.section = Section.LIVE
                                    }
                                    playing = null
                                }),
                        // The list over the picture holds only the channels being played.
                    )
                }
            clash != null -> {
                val c = clash!!
                ScreenClashScreen(
                    c.items.getOrNull(c.index)?.name.orEmpty(),
                    TimedService.now(context),
                    screensAllowed ?: 1,
                    onStop = { recs ->
                        recs.forEach { TimedService.stop(it.id) }
                        clash = null
                        playing = c
                    },
                    onWatch = {
                        clash = null
                        playing = c
                    },
                    onCancel = { clash = null },
                )
            }
            cloudClash != null -> {
                val c = cloudClash!!
                CloudClashScreen(
                    CloudRecorder.onProvider?.title.orEmpty(),
                    onWatch = {
                        cloudClash = null
                        playing = c
                    },
                    onCancel = { cloudClash = null },
                )
            }
            choice != null -> {
                val c = choice!!
                CopyChoiceScreen(
                    c.items.getOrNull(c.index)?.name.orEmpty(),
                    onAddOn = {
                        Choices.copyPick(context, 0)
                        choice = null
                        playing = c
                    },
                    // The provider's copy: the add-ons aren't asked at all.
                    onProvider = {
                        Choices.copyPick(context, 1)
                        choice = null
                        playing = Playing(c.items.map { it.copy(find = null) }, c.index, false)
                    },
                    onCancel = { choice = null },
                )
            }
            (!account.isSet && !noProvider) || editing || addingProvider ->
                SetupScreen(
                    current = if (addingProvider) Account("", "", "", "") else account,
                    canCancel = account.isSet || noProvider,
                    onNoProvider =
                        if (account.isSet) null
                        else
                            ({
                                Choices.noProvider(context, true)
                                editing = false
                            }),
                    onCancel = {
                        editing = false
                        addingProvider = false
                    },
                    onSave = { next ->
                        AccountStore.save(context, next)
                        Providers.keep(context, next)
                        editing = false
                        addingProvider = false
                        if (next == account) reload++ else account = next
                    },
                )
            driveSignIn -> DriveSignInScreen(onDone = { driveSignIn = false })
            accountOpen != null -> AccountScreen(accountOpen!!, onDone = { accountOpen = null })
            Vpn.screenOpen -> VpnScreen(onDone = { Vpn.screenOpen = false })
            AerialLists.ownOpen -> AerialOwnScreen(onDone = { AerialLists.ownOpen = false })
            AerialLists.setupOpen -> AerialSetupScreen(onDone = { AerialLists.setupOpen = false })
            addLinkOpen -> AddLinkScreen(onDone = { addLinkOpen = false })
            addOnsOpen -> AddOnsScreen(onDone = { addOnsOpen = false })
            reportOpen -> ReportScreen(onDone = { reportOpen = false })
            aboutOpen -> AboutScreen(onDone = { aboutOpen = false })
            freeOpen ->
                FreeListsScreen(
                    free.size,
                    onDone = { freeOpen = false },
                    // Straight to Live TV, on the category holding every free channel.
                    onWatch = {
                        freeOpen = false
                        browse.section = Section.LIVE
                        browse.liveCategory = Library.FREE_ALL
                    },
                )
            healthOpen -> HealthScreen(account, library, onDone = { healthOpen = false })
            categoriesOpen && whole != null -> CategoriesScreen(whole, onDone = { categoriesOpen = false })
            problem != null -> ProblemScreen(problem.orEmpty(), onRetry = { reload++ }, onEdit = { editing = true })
            lib == null -> LoadingScreen(onReport = { reportOpen = true })
            // On a TV, a newer version found on opening has its own page; the phone has the Kue card instead.
            Updates.offer != null && !phoneHere -> UpdateOfferScreen(Updates.offer!!, onLater = putOffUpdate)
            else ->
                androidx.compose.runtime.key(profileId) {
                    onMain[0] = true
                    MainScreen(
                        extras =
                            SettingsExtras(
                                switchProvider = { next ->
                                    Providers.keep(context, account)
                                    AccountStore.save(context, next)
                                    if (next != account) account = next
                                },
                                addProvider = {
                                    Providers.keep(context, account)
                                    addingProvider = true
                                },
                                backUp = {
                                    scope.launch {
                                        driveNote = "Backing up…"
                                        driveNote = backUpNow()
                                    }
                                },
                                restore = {
                                    scope.launch {
                                        driveNote = "Restoring…"
                                        driveNote = restoreNow()
                                    }
                                },
                                driveNote = driveNote,
                            ),
                        library = lib,
                        state = browse,
                        favourites = favourites,
                        onPlay = { items, index, live, key ->
                            browse.resumeKey = key
                            // The small TV shown while browsing carries on with this channel, in its lightest version.
                            if (live)
                                items.getOrNull(index)?.let {
                                    val url =
                                        (it.streams.lastOrNull { s ->
                                                !s.label.startsWith("Free ") && !s.label.startsWith("Backup ")
                                            } ?: it.streams.lastOrNull())
                                            ?.url ?: it.url
                                    // An add-on's TV channel has no address of its own to show in the small picture.
                                    if (AddOns.showable(url)) LastLive.item = Playable(it.name, url)
                                }
                            val item = items.getOrNull(index)
                            // Both an add-on's stream and the provider's own copy: the user picks. Only one of them: it
                            // plays.
                            if (!live && item != null && item.url.isEmpty() && item.find == null) {
                                // From a catalogue, with no copy at the provider and no add-on that gives streams.
                                kueToast(context, "No add-on gives streams yet. Settings › Movies and series.")
                            } else if (!live && item?.find != null && item.url.isNotEmpty())
                                choice = Playing(items, index, false)
                            // From the provider while recordings fill every screen it allows: warned first.
                            else if (
                                live &&
                                    item != null &&
                                    (item.streams.isEmpty() ||
                                        item.streams.any { s -> !s.label.startsWith("Free ") }) &&
                                    screensAllowed.let { n -> n != null && TimedService.now(context).size >= n }
                            ) {
                                clash = Playing(items, index, true)
                            }
                            // The cloud recorder is on the provider: a free version plays by itself; otherwise asked
                            // first, so the recording isn't spoilt by a slip.
                            else if (
                                item != null &&
                                    CloudRecorder.onProvider != null &&
                                    (CloudRecorder.keepOff(context, item.url) ||
                                        item.streams.any { s -> CloudRecorder.keepOff(context, s.url) })
                            ) {
                                val free =
                                    if (live)
                                        item.streams.indexOfFirst { s ->
                                            s.label.startsWith("Free ") && s.url !in CloudRecorder.offline
                                        }
                                    else -1
                                if (free >= 0) {
                                    kueToast(context, "Playing the free version. Your provider is recording.")
                                    playing =
                                        Playing(
                                            items.toMutableList().also {
                                                it[index] =
                                                    item.copy(
                                                        url = item.streams[free].url,
                                                        streams =
                                                            item.streams.filter { s ->
                                                                s.label.startsWith("Free ") &&
                                                                    s.url !in CloudRecorder.offline
                                                            },
                                                        startStream = 0,
                                                    )
                                            },
                                            index,
                                            live,
                                        )
                                } else cloudClash = Playing(items, index, live)
                            } else playing = Playing(items, index, live)
                        },
                        onEdit = { editing = true },
                        onReload = { reload++ },
                        onDriveSignIn = { driveSignIn = true },
                        onAddOns = { addOnsOpen = true },
                        onReport = { reportOpen = true },
                        onCategories = { categoriesOpen = true },
                        onAbout = { aboutOpen = true },
                        onHealth = { healthOpen = true },
                        onFree = { freeOpen = true },
                        onAccount = { accountOpen = it },
                        onAddLink = { addLinkOpen = true },
                    )
                }
        }
        if (reminder != null)
            ReminderPopUp(
                reminder,
                onWatch = watchReminded,
                onClose = { Reminders.showing = null },
                Modifier.align(Alignment.TopCenter),
            )
        if (Aerial.offering)
            AerialPopUp(
                onWatch = watchAerial,
                onClose = { Aerial.offering = false },
                Modifier.align(Alignment.TopCenter),
            )
        if (VoiceListen.on) VoiceCard(Modifier.align(Alignment.TopCenter))
        // A newer KueTV: the same card as every Kue app, over the main screen at the top.
        Updates.offer?.let { o ->
            if (phoneHere && onMain[0] && reminder == null && !Aerial.offering)
                UpdateOfferCard(o, updateTap, putOffUpdate, Modifier.align(Alignment.TopCenter))
        }
        if (Exit.asking) ExitCard(Modifier.align(Alignment.Center))
        // Something already playing, or a reminder up, isn't kept waiting behind the opening.
        if (playing != null || multi != null || reminder != null) LaunchedEffect(Unit) { Opening.end() }
        OpeningCover()
    }
}
