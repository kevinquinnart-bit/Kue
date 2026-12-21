package art.kquinn.kuetv

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import art.kquinn.kuetv.TrText as Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.composed
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.collectIsPressedAsState
import coil3.compose.AsyncImage
import coil3.network.httpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableLongStateOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The colours come from the look chosen in Settings › Looks, so a change shows straight away.
private val Page: Color get() = Looks.page
private val Panel: Color get() = Looks.panel
private val Accent: Color get() = Looks.accentColour
private val Soft: Color get() = Looks.soft
private val Ink: Color get() = Looks.ink
private val AccentInk: Color get() = Looks.accentInk

/** The app's lettering: Poppins throughout. Signs it doesn't have (★ ● ≡) come from the device's own. */
private val Poppins = FontFamily(Font(R.font.poppins_regular, FontWeight.Normal), Font(R.font.poppins_bold, FontWeight.Bold))

/** The name, KueTV, only: Unbounded SemiBold, as in every Kue app. Free under the SIL Open Font License. */
private val Unbounded = FontFamily(Font(R.font.unbounded_semibold, FontWeight.SemiBold))
private val KueType = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.copy(fontFamily = Poppins), displayMedium = t.displayMedium.copy(fontFamily = Poppins), displaySmall = t.displaySmall.copy(fontFamily = Poppins),
        headlineLarge = t.headlineLarge.copy(fontFamily = Poppins), headlineMedium = t.headlineMedium.copy(fontFamily = Poppins), headlineSmall = t.headlineSmall.copy(fontFamily = Poppins),
        titleLarge = t.titleLarge.copy(fontFamily = Poppins), titleMedium = t.titleMedium.copy(fontFamily = Poppins), titleSmall = t.titleSmall.copy(fontFamily = Poppins),
        // Every line of text on the screens starts from this one and sets its own size, so the space
        // between lines is left to follow that size. A fixed one made large lines sit on top of each other.
        bodyLarge = t.bodyLarge.copy(fontFamily = Poppins, lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified),
        bodyMedium = t.bodyMedium.copy(fontFamily = Poppins), bodySmall = t.bodySmall.copy(fontFamily = Poppins),
        labelLarge = t.labelLarge.copy(fontFamily = Poppins), labelMedium = t.labelMedium.copy(fontFamily = Poppins), labelSmall = t.labelSmall.copy(fontFamily = Poppins),
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Report.file == null) Report.keepIn(java.io.File(filesDir, "report.txt"))
        PhoneSetup.app = applicationContext
        // How long the TV has been on tells a TV that restarted when switched on from one that only woke up.
        Report.note("App", "opened, version " + BuildConfig.VERSION_NAME + "; the TV has been on for " + android.os.SystemClock.elapsedRealtime() / 60_000 + " min")
        searchFrom(intent)
        KuePanels.opened(intent)
        // A TV left without its own home screen by an earlier try is put right first thing.
        Thread { runCatching { TvHome.repairIfBroken(applicationContext) } }.start()
        Stalls.start()
        Thread { runCatching { Report.note("Storage", Storage.line(applicationContext)) } }.start()
        runCatching { Report.note("Memory", Memory.line(applicationContext)) }
        // TV: what the TV's own channel list holds (the aerial, and the channels the TV apps add), written where a
        // computer can read it, to find out how Freely's way of opening channels can be brought into KueTV.
        // On a phone, Android 13 and later: allow notices once, so the "KueTV is on" notice after an update can show
        // (Kevin, 30 November 2026). Asked once only.
        if (!isTv(this) && android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !getSharedPreferences("notices", MODE_PRIVATE).getBoolean("asked", false)
        ) {
            getSharedPreferences("notices", MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 33)
        }
        if (isTv(this)) Thread { TvChannels.writeProbe(applicationContext) }.start()
        if (isTv(this)) Thread { runCatching { UiSounds.load(applicationContext) } }.start()
        if (isTv(this)) Thread { runCatching { AerialLists.load(applicationContext) } }.start()
        // The report's page for the phone, open the whole time KueTV is on.
        if (isTv(this)) Thread { runCatching { ReportPage.open(applicationContext) } }.start()
        // A TV is always sideways. A phone turns with the way it is held.
        val tv = isTv(this)
        if (tv) requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        // On a TV the screen stays on while KueTV is showing: the Fire TV screensaver doesn't come on over it.
        if (tv) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Looks.load(this)
        UiLang.load(this)
        setContent {
            MaterialTheme(colorScheme = if (Looks.light) lightColorScheme(primary = Accent) else darkColorScheme(primary = Accent), typography = KueType) {
                // The text size chosen in Settings makes every line of lettering bigger, on every screen.
                val scale = remember(Choices.changes) { Choices.textSizeScales[Choices.textSize(this)] }
                val density = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(
                    LocalPhone provides !tv,
                    LocalTextScale provides scale,
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, density.fontScale * scale),
                ) { Grab { App() } }
            }
        }
    }

    override fun onPause() {
        TvRemote.inFront = false
        super.onPause()
        HomeGuard.inFront = false
    }

    override fun onResume() {
        super.onResume()
        Resumes.count++
        launching = false
        // KueTV is on screen: the Home button watcher's black cover can come down.
        HomeGuard.shown()
        // Just updated: the Home button watcher may need starting again.
        if (isTv(this)) Thread { HomeGuard.wakeIfAsleep(applicationContext) }.start()
        // The TV answers the phone (Play on the TV, sleep) while KueTV is open, Home button watcher or not
        // (13 December 2026: Kevin's phone found no TV while the watcher wasn't running).
        TvRemote.inFront = true
        if (isTv(this)) TvRemote.start(applicationContext)
        // Once on each TV: say that KueTV can open by itself when the TV comes on, and where (Kevin, 13 December 2026).
        if (isTv(this) && !Launcher.isHome(this)) {
            val p = getSharedPreferences("tv-start", MODE_PRIVATE)
            if (!p.getBoolean("told", false)) {
                p.edit().putBoolean("told", true).apply()
                kueToast(this, "KueTV can open by itself when the TV comes on: Settings › Opens with the TV.")
            }
        }
    }

    // Set while KueTV itself opens something (Google sign-in, the installer, another player, a VPN prompt),
    // so that isn't taken for leaving KueTV.
    private var launching = false

    override fun startActivity(intent: android.content.Intent, options: Bundle?) {
        launching = true
        super.startActivity(intent, options)
    }

    @Deprecated("Still what the activity-result tools call")
    override fun startActivityForResult(intent: android.content.Intent, requestCode: Int, options: Bundle?) {
        launching = true
        @Suppress("DEPRECATION") super.startActivityForResult(intent, requestCode, options)
    }

    @Deprecated("Still what Google sign-in calls")
    override fun startIntentSenderForResult(
        intent: android.content.IntentSender, requestCode: Int, fillInIntent: android.content.Intent?,
        flagsMask: Int, flagsValues: Int, extraFlags: Int, options: Bundle?,
    ) {
        launching = true
        @Suppress("DEPRECATION") super.startIntentSenderForResult(intent, requestCode, fillInIntent, flagsMask, flagsValues, extraFlags, options)
    }

    override fun onStart() {
        super.onStart()
        Screen.visible = true
        // Any other app's sound (the aerial, a channel's app) stops now KueTV is back.
        SoundFocus.take(this)
    }

    override fun onStop() {
        super.onStop()
        Screen.visible = false
        SoundFocus.drop(this)
        // A waiting update goes on now, on a phone where Android allows it without asking (as every Kue app).
        if (!isChangingConfigurations) Updates.installIfReady(applicationContext)
    }

    // Leaving KueTV (Home) while something plays: it carries on in a small picture in the corner, where the device allows.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // On a TV, Home (or another app) closes KueTV completely: nothing stays running or showing in a corner.
        // As the TV's home screen, KueTV stays: it is what Home comes back to.
        if (isTv(this) && !launching && !Launcher.isHome(this)) {
            Report.note("App", "closed on leaving")
            finishAndRemoveTask()
            return
        }
        // Never a small picture in a corner on the TV (Kevin): leaving for Freely's aerial or a channel's own app
        // left KueTV's player floating over it with no way to clear it (Kevin, 23 November 2026).
        if (isTv(this)) return
        if (!Pip.wanted || !packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(16, 9)).build())
        }.onFailure { Report.note("Player", "couldn't go to a small picture: " + it.message) }
    }

    // A spare button on the remote (Guide, red, green, yellow, blue), when set in Settings to open part of KueTV.
    // The Home button (through the Home watcher) brings KueTV back: it goes to its own Home, leaving the player.
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(android.content.Intent.CATEGORY_HOME)) HomePresses.count++
        searchFrom(intent)
        KuePanels.opened(intent)
    }

    /** Words to search for handed to KueTV (Android's search request): Search opens on them. */
    private fun searchFrom(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_SEARCH) return
        val words = intent.getStringExtra(android.app.SearchManager.QUERY)?.trim().orEmpty()
        if (words.isNotEmpty()) { Report.note("Search", "asked from outside KueTV: \"$words\""); VoiceSearch.ask(words) }
    }

    /** A held arrow's last move has not been drawn yet (see [dispatchKeyEvent]). */
    private var moveOnItsWay = false
    private val DPAD_MOVES = intArrayOf(
        android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN,
        android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
    )

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (SpareKeys.keys.any { it.code == event.keyCode } && SpareKeys.action(this, event.keyCode) != "Nothing") {
            if (event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount == 0) SpareKeys.pressed(this, event.keyCode)
            return true
        }
        // TV: a held arrow moves at most once per picture drawn (Kevin, 29 November 2026: "scroll lagged, constantly
        // overshoot and then overshoot back"). The remote sends a held arrow about 20 times a second; when a move took
        // longer than that to draw, the rest queued up and the list kept going after the button was let go. A repeat
        // that comes before the last move is on screen is dropped; a single press always counts.
        if (isTv(this) && event.action == android.view.KeyEvent.ACTION_DOWN && event.repeatCount > 0 && event.keyCode in DPAD_MOVES) {
            if (moveOnItsWay) return true
            moveOnItsWay = true
            val frames = android.view.Choreographer.getInstance()
            frames.postFrameCallback { frames.postFrameCallback { moveOnItsWay = false } }
        }
        // TV: a quiet tick as the remote moves, a fuller one for OK, a lower one for Back (not over a programme).
        if (isTv(this)) {
            val k = event.keyCode
            if (event.action == android.view.KeyEvent.ACTION_DOWN) when (k) {
                android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN,
                android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> UiSounds.move(this)
                // Back sounds the moment it is pressed, over a programme too, so it is plain it was heard
                // (Kevin, 22 November 2026: it felt missed, and got pressed twice).
                android.view.KeyEvent.KEYCODE_BACK -> if (event.repeatCount == 0) UiSounds.back(this, always = true)
            } else if (event.action == android.view.KeyEvent.ACTION_UP && !event.isCanceled) when (k) {
                android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER -> UiSounds.ok(this)
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        Pip.inPip = isInPictureInPictureMode
    }
}

/** What the loading screen is waiting on, and since when, so a long wait says where it is stuck. */
private object LoadStep {
    var step by mutableStateOf("")
    var sinceMs by mutableLongStateOf(0L)

    fun set(text: String) { step = text; sinceMs = android.os.SystemClock.uptimeMillis() }
}

/** Goes up each time the TV's Home button brings KueTV to the front: KueTV then shows its own Home. */
private object HomePresses {
    var count by mutableIntStateOf(0)
}

/** Goes up each time KueTV comes back to the front, for example back from another app or the app store. */
private object Resumes {
    var count by mutableIntStateOf(0)
}

/** What is playing: the list it came from (so ▲ ▼ can change channel), where in it, and its kind. */
private class Playing(val items: List<Playable>, val index: Int, val live: Boolean, val vlc: Boolean = false)

@Composable
private fun App() {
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
    // channels' rows and Live TV's lists) on the screen held the remote up for up to 7 seconds (Kevin's TV, 22 November 2026).
    var built by remember { mutableStateOf<Library?>(null) }
    LaunchedEffect(loaded, free, others) {
        val base = loaded
        if (base == null) { built = null; return@LaunchedEffect }
        built = withContext(Dispatchers.Default) {
            Combined.merge(base, others).withFree(free).also { it.groups; it.liveIndex; ChannelLists.update(it) }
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
        if (SpareKeys.asked != null) { playing = null; multi = null }
    }
    LaunchedEffect(HomePresses.count) { if (HomePresses.count > 0) multi = null }
    // What is set to record in the cloud goes to the cloud recorder whenever it changes, and every half hour: each with
    // its channel's free versions first, so the provider's one connection stays free for watching (Kevin, 21 December 2026).
    LaunchedEffect(TimedStore.changes, CloudRecorder.changes, library) {
        if (!CloudRecorder.isSet(context)) return@LaunchedEffect
        delay(2_000)
        while (true) {
            val plans = TimedStore.all(context).filter { it.where == RecordOn.CLOUD && !it.whole }
            val groups = library?.groups.orEmpty()
            val addresses: (Timed) -> List<String> = { plan ->
                val group = groups.firstOrNull { g -> g.versions.any { it.channel.url == plan.url } }
                if (group == null) listOf(plan.url)
                else (group.versions.filter { it.free } + group.versions.filter { !it.free && !it.other } + group.versions.filter { it.other })
                    .map { it.channel.url }.filter { it.isNotBlank() }.distinct().ifEmpty { listOf(plan.url) }
            }
            val sent = withContext(Dispatchers.IO) { runCatching { CloudRecorder.sendPlans(context, TimedStore.changedAt(context), plans, addresses) } }
            Report.note("Cloud recorder", sent.exceptionOrNull()?.let { "couldn't send the plans: " + it.message }
                ?: sent.getOrNull()?.let { "has " + it + " to record" } ?: "has a newer list from the other device")
            delay(30 * 60_000L)
        }
    }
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
    // 1: sending this device's set-up to another. 2: copying another device's set-up to here.
    var setUpShare by remember { mutableIntStateOf(0) }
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
    // What the lists show: everything the provider sent, less the categories chosen to be hidden. Made away from the
    // screen, with the channels' rows and Live TV's lists, as [built] is: made on the screen it held the remote up for
    // 10 seconds at a time (Kevin's report, 23 November 2026: Versions.group under HomeScreen). The last lists stay up
    // while new ones are made.
    var shownLibrary by remember { mutableStateOf<Library?>(null) }
    LaunchedEffect(library, Choices.changes, kids, Renames.changes, HiddenChannels.changes) {
        val lib = library
        if (lib == null) { shownLibrary = null; return@LaunchedEffect }
        shownLibrary = withContext(Dispatchers.Default) {
            // A kids profile: adult categories hidden too.
            val adult: (List<Category>) -> Set<String> = { cats -> if (kids) cats.filter { Profiles.isAdult(it.name) }.mapTo(HashSet()) { it.id } else emptySet() }
            // Channels given names of the user's own.
            lib.renamed(Renames.all(context)).without(
                Choices.hidden(context, "live") + adult(lib.liveCategories),
                Choices.hidden(context, "film") + adult(lib.filmCategories),
                Choices.hidden(context, "show") + adult(lib.showCategories),
            )
                // ...and each kind's categories in the user's own order.
                .inOrder(Choices.order(context, "live"), Choices.order(context, "film"), Choices.order(context, "show"))
                // ...and without the channels hidden one by one.
                .withoutChannels(HiddenChannels.all(context))
                .also { it.groups; it.liveIndex }
        }
    }
    // Each time KueTV comes to the front: carry on copying any recordings that are waiting for Google Drive.
    LaunchedEffect(Resumes.count) { Recordings.wake(context) }
    // Anything a torrent left behind, if the app was closed while one played, is cleared when the app opens.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { Torrents.folder(context).deleteRecursively() }
            // Where torrents were kept before version 0.1.302.
            runCatching { context.externalCacheDir?.let { java.io.File(it, "torrents").deleteRecursively() } }
        }
    }
    // Programmes set to record or to remind: make sure each still has its alarm.
    LaunchedEffect(Unit) { runCatching { TimedStore.arm(context); Reminders.arm(context) } }
    remember { GuideOffset.load(context); RecordOn.load(context); true }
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
            Report.note("VPN", "not connected on opening: the device's permission for KueTV's VPN hasn't been given yet")
            return@LaunchedEffect
        }
        runCatching { Vpn.start(context) }.onFailure { Report.note("VPN", "not connected on opening: " + it.message) }
    }
    // Keeping in step with a paired device: while KueTV is on screen, this device answers the other when it
    // asks, and every minute asks the other what it has, taking each part that was changed more recently there.
    val pairKey = remember(Sync.changes) { Sync.key(context) }
    // Everything that makes KueTV the user's own, in parts: what the two devices keep in step, and what a backup holds.
    val kinds = listOf("live", "film", "show")
    val bodies: () -> Map<String, String> = {
            val a = AccountStore.load(context)
            mapOf(
                "account" to listOf(a.server, a.user, a.pass, a.playlist).joinToString("\n"),
                "favourites" to favourites.keys.sorted().joinToString("\n"),
                "favouriteOrder" to favourites.order.joinToString("\n"),
                "categoryOrder" to kinds.joinToString("\n") { kind -> kind + "=" + Choices.order(context, kind).joinToString("\u0001") },
                "stremio" to Stremio.export(context),
                "addOns" to AddOnStore.all(context).joinToString("\n") { it.toJson() },
                "free" to FreeStore.all(context).joinToString("\n"),
                "hidden" to kinds.joinToString("\n") { kind -> kind + "=" + Choices.hidden(context, kind).sorted().joinToString("\u0001") },
                "subtitles" to Choices.subtitles(context).toString() + "\n" + Choices.subtitleLang(context),
                "places" to Positions.export(context),
                "reminders" to Reminders.all(context).sortedBy { it.id }.joinToString("\n") { it.toJson() },
                "vpn" to Vpn.details(context).let { d -> d.user + "\u0002" + d.pass + "\u0002" + d.config },
                "watched" to Watched.export(context),
                "recent" to Recent.export(context),
                "mycategories" to MyCategories.export(context),
                "renames" to Renames.export(context),
                // What is set to record, and which device records it, kept in step (Kevin, 21 December 2026). An old plan
                // with no device named goes where the setting says (the TV unless changed).
                "recordPlans" to TimedStore.all(context).filter { !it.whole }.map { if (it.where.isEmpty()) it.copy(where = RecordOn.newWhere) else it }
                    .sortedBy { it.id }.joinToString("\n") { it.toJson() },
                "cloud" to CloudRecorder.address(context) + "\u0002" + CloudRecorder.key(context),
                "recordSeries" to SeriesLinks.all(context).map { if (it.where.isEmpty()) it.copy(where = RecordOn.newWhere) else it }
                    .let { list -> SeriesLinks.lines(list) },
            )
        }
        val take: (String, String) -> Unit = { name, body ->
            val lines = body.split('\n')
            when (name) {
                "account" -> if (lines.size == 4) {
                    val theirs = Account(lines[0], lines[1], lines[2], lines[3])
                    AccountStore.save(context, theirs)
                    // The lists load again from the new provider details.
                    account = theirs
                }
                "favourites" -> favourites.replaceAll(lines.filter { it.isNotEmpty() }.toSet())
                "favouriteOrder" -> favourites.putInOrder(lines.filter { it.isNotEmpty() })
                "categoryOrder" -> for (line in lines) {
                    val kind = line.substringBefore('=')
                    if (kind in kinds) Choices.order(context, kind, line.substringAfter('=', "").split('\u0001').filter { it.isNotEmpty() })
                }
                "stremio" -> Stremio.import(context, body)
                "addOns" -> AddOnStore.replaceAll(context, lines.mapNotNull { AddOn.fromJson(it) })
                "free" -> FreeStore.replaceAll(context, lines.filter { it.isNotBlank() })
                "hidden" -> for (line in lines) {
                    val kind = line.substringBefore('=')
                    if (kind in kinds) Choices.hidden(context, kind, line.substringAfter('=', "").split('\u0001').filter { it.isNotEmpty() }.toSet())
                }
                "subtitles" -> if (lines.size == 2) {
                    Choices.subtitles(context, lines[0] == "true")
                    Choices.subtitleLang(context, lines[1])
                }
                "places" -> Positions.import(context, body)
                "reminders" -> Reminders.replaceAll(context, lines.mapNotNull { Reminder.fromJson(it) })
                "vpn" -> body.split('\u0002', limit = 3).takeIf { it.size == 3 }?.let { Vpn.adopt(context, it[2], it[0], it[1]) }
                "watched" -> Watched.import(context, body)
                "recent" -> Recent.import(context, body)
                "mycategories" -> MyCategories.import(context, body)
                "renames" -> Renames.import(context, body)
                "recordPlans" -> TimedStore.replaceAll(context, lines.mapNotNull { Timed.fromJson(it) })
                "recordSeries" -> SeriesLinks.import(context, body)
                "cloud" -> body.split('\u0002').takeIf { it.size == 2 }?.let { CloudRecorder.set(context, it[0], it[1]) }
            }
        }
    LaunchedEffect(Screen.visible, pairKey) {
        if (!Screen.visible || pairKey.isEmpty()) return@LaunchedEffect
        val server = SyncServer(pairKey)
        val answering = server.start()
        Report.note("Keeping in step", if (answering) "on: answering the other device" else "on, but this device couldn't open its door to be asked; it can still ask")
        try {
            var round = 0
            while (true) {
                // Gathered and packed away from the screen: on it, this held the remote up for up to 6 seconds every
                // 15 (Kevin's report, 23 November 2026: Sync.pack).
                var mine = withContext(Dispatchers.Default) { Sync.current(context, bodies()) }
                Sync.published = withContext(Dispatchers.Default) { Sync.pack(mine) }
                // The other device is asked straight away, then every minute.
                if (round % 4 == 0) {
                    val others = withContext(Dispatchers.IO) { runCatching { Sync.pull(context, pairKey) }.getOrDefault(emptyList()) }
                    for (theirs in others) {
                        val wanted = Sync.newer(mine, theirs)
                        for ((name, part) in wanted) {
                            runCatching { take(name, part.body) }
                            // Noted as it now stands here, with the time it was changed there, so it isn't sent back as a change of this device's.
                            Sync.adopted(context, name, withContext(Dispatchers.Default) { bodies()[name].orEmpty() }, part.at)
                        }
                        if (wanted.isNotEmpty()) {
                            Report.note("Keeping in step", "took from the other device: " + wanted.keys.sorted().joinToString(", "))
                            Sync.tookNote(wanted.keys)
                            // Says what came across, so keep in step can be seen working (Kevin, 23 November 2026).
                            kueToast(context, "Kept in step: " + Sync.words(wanted.keys) + " updated from the other device.")
                            mine = withContext(Dispatchers.Default) { Sync.current(context, bodies()) }
                            Sync.published = withContext(Dispatchers.Default) { Sync.pack(mine) }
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
    // Android's own backup (24 November 2026): the same parts as the Drive backup, kept in one small file that
    // Android copies to the person's Google account itself, free, private and not counted against their Drive.
    // Google's Drive rules need its permission for apps that back up into Drive themselves; this needs none.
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
        Report.note("Backup", "set-up brought back from the phone's own backup: " + parts.keys.sorted().joinToString(", "))
        kueToast(context, "Your KueTV set-up came back from this device's backup.")
    }
    // Backing up by itself: by default every time KueTV opens, once the lists are in.
    LaunchedEffect(Resumes.count, library != null) {
        if (library == null || !Recordings.drive(context).signedIn || !Backup.due(context)) return@LaunchedEffect
        delay(30_000)
        driveNote = backUpNow()
    }
    // The free UK and Irish guides: read once the lists are in, for the channels the provider has no guide for.
    val guidesOn = remember(FreeGuides.changes) { FreeGuides.all(context).filter { FreeGuides.isOn(context, it.id) }.joinToString { it.id } }
    LaunchedEffect(library?.groups?.size, guidesOn, Resumes.count, FreeGuides.matchChanges) {
        val lib = library ?: return@LaunchedEffect
        if (guidesOn.isEmpty()) return@LaunchedEffect
        delay(if (FreeGuides.matchChanges > 0) 1_000 else 15_000)
        withContext(Dispatchers.IO) {
            runCatching {
                val hand = FreeGuides.matches(context)
                val byHand = lib.groups.mapNotNull { g -> g.versions.firstNotNullOfOrNull { hand[it.channel.id] }?.let { FreeGuides.key(g.name) to it } }.toMap()
                FreeGuides.refresh(context, lib.groups.map { it.name }, byHand = byHand)
            }
        }
        NowNext.forgetEmpty()
    }
    // Provider details that have loaded are kept on the list, to switch back to later.
    LaunchedEffect(loaded != null, account) { if (loaded != null) Providers.keep(context, account) }
    // On opening, for each add-ons account signed in to (Stremio, Nuvio): its add-ons brought in, and ones taken out there taken out here.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            for (a in AddOnAccounts.signedIn(context)) runCatching { a.bringIn(context) }.onFailure { Report.note(a.label, "bringing in on opening failed: " + it.message) }
        }
    }
    // Each add-on is read again when the app opens, so the lists of films and series it offers are up to date.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            for (a in AddOnStore.all(context)) runCatching { AddOns.read(a.base) }.getOrNull()?.let { fresh -> if (fresh != a) AddOnStore.update(context, fresh) }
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
        free = withContext(Dispatchers.IO) {
            val lists = freeLinks.flatMap { link ->
                runCatching { Provider.loadFree(link) }
                    .onFailure { Report.note("Free channels", FreeStore.label(link) + " couldn't be read: " + it.message) }
                    .getOrDefault(emptyList())
            }
            // The TV channels the add-ons list (Stremio's live TV add-ons, say).
            val fromAddOns = runCatching { AddOns.tvChannels(addOns, leftOut = AddOnChannels.hidden(context)) }.getOrDefault(emptyList())
            if (fromAddOns.isNotEmpty()) Report.note("Free channels", fromAddOns.size.toString() + " TV channels from add-ons")
            lists + fromAddOns
        }
        Report.note("Free channels", free.size.toString() + " channels in all, from " + freeLinks.size + " lists and the add-ons")
    }
    // The provider's lists fetched afresh while KueTV stays open, not only when it opens: the TV keeps KueTV open for
    // days (it is the home screen), so its lists fell behind the phone's (Kevin, 20 December 2026: the phone found "CAM
    // Focker In-Law" from the provider, the TV didn't). Looked at each time KueTV comes back to the front and every hour;
    // fetched when older than the usual few hours. If the provider can't be reached, the lists in use stay.
    LaunchedEffect(account, Resumes.count) {
        while (true) {
            val inUse = loaded
            val age = System.currentTimeMillis() - libraryAt
            if (account.isSet && inUse != null && libraryAt > 0 && age >= LibraryCache.FRESH_MS) {
                try {
                    val fresh = withContext(Dispatchers.IO) { Provider.load(account).also { LibraryCache.write(LibraryCache.file(context), account, it) } }
                    val changed = withContext(Dispatchers.Default) { !LibraryCache.same(fresh, inUse) }
                    Report.note("Provider", "lists " + age / 60_000 + " minutes old, fetched afresh while open: " + if (changed) "changed, now " + fresh.films.size + " films, " + fresh.shows.size + " series" else "no changes")
                    libraryAt = System.currentTimeMillis()
                    if (changed && loaded === inUse) loaded = fresh
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Report.note("Provider", "fetching afresh while open failed, keeping the lists in use: " + e.message)
                }
            }
            delay(60 * 60 * 1000L)
        }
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
        val readStart = android.os.SystemClock.uptimeMillis()
        val kept = if (reload == 0) withContext(Dispatchers.IO) { LibraryCache.read(file, account) } else null
        Report.note(
            "Provider",
            "reading the kept lists took " + (android.os.SystemClock.uptimeMillis() - readStart) / 1000 + " seconds: " +
                when { reload != 0 -> "skipped for a reload"; kept != null -> "found"; file.exists() -> "file there (" + file.length() / 1024 + " KB) but not used"; else -> "no file" },
        )
        if (kept == null) LoadStep.set("Asking your provider for the lists")
        if (kept != null) {
            loaded = kept.library
            libraryAt = kept.at
            val age = System.currentTimeMillis() - kept.at
            Report.note("Provider", "opened on the lists kept here, fetched " + age / 60_000 + " minutes ago: " + kept.library.channels.size + " channels, " + kept.library.films.size + " films, " + kept.library.shows.size + " series")
            if (age in 0 until LibraryCache.FRESH_MS) return@LaunchedEffect
            // They are getting old: fetched again behind the scenes. If the provider can't be reached, the kept ones stay.
            try {
                val fresh = withContext(Dispatchers.IO) { Provider.load(account).also { LibraryCache.write(file, account, it) } }
                val changed = withContext(Dispatchers.Default) { !LibraryCache.same(fresh, kept.library) }
                Report.note("Provider", "fetched afresh in the background: " + if (changed) "changed, now " + fresh.channels.size + " channels, " + fresh.films.size + " films, " + fresh.shows.size + " series" else "no changes")
                libraryAt = System.currentTimeMillis()
                if (changed) loaded = fresh
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Report.note("Provider", "fetching afresh in the background failed, keeping the lists from last time: " + e.message)
            }
            return@LaunchedEffect
        }
        try {
            loaded = withContext(Dispatchers.IO) { Provider.load(account).also { fresh -> runCatching { LibraryCache.write(file, account, fresh) } } }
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
        loaded?.let { Report.note("Provider", "loaded: " + it.channels.size + " channels as " + it.groups.size + " rows, " + it.films.size + " films, " + it.shows.size + " series") }
    }
    // The other providers' lists: kept ones at once, fetched afresh when old. One that can't be reached is left out.
    LaunchedEffect(account, reload, Combined.changes, Providers.changes) {
        val chosen = Combined.chosen(context).filter { it != account && it.isSet }
        if (chosen.isEmpty()) { others = emptyList(); return@LaunchedEffect }
        others = withContext(Dispatchers.IO) {
            chosen.mapNotNull { a ->
                val file = LibraryCache.file(context, a)
                val kept = if (reload == 0) LibraryCache.read(file, a) else null
                val lib = if (kept != null && System.currentTimeMillis() - kept.at in 0 until LibraryCache.FRESH_MS) kept.library else try {
                    Provider.load(a).also { runCatching { LibraryCache.write(file, a, it) } }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Report.note("Provider", Providers.label(a) + " (shown alongside) couldn't be loaded: " + e.message)
                    kept?.library
                }
                lib?.also { Combined.register(a, it.serverAheadSec) }?.let { a to it }
            }
        }
        Report.note("Provider", others.size.toString() + " other providers in the lists: " + others.sumOf { it.second.channels.size } + " channels")
    }
    // Every showing set to record: the showings still to come in each channel's guide are set, each time the app opens.
    LaunchedEffect(library != null, Resumes.count, SeriesLinks.changes) {
        val lib = library ?: return@LaunchedEffect
        val account = lib.account ?: return@LaunchedEffect
        for (link in SeriesLinks.all(context)) {
            val group = lib.groups.firstOrNull { g -> g.versions.any { it.channel.id == link.channelId } } ?: lib.groups.firstOrNull { it.name == link.channelName } ?: continue
            val listing = runCatching { NowNext.get(account, group.versions[group.start].channel.id, group.name) }.getOrDefault(emptyList())
            val set = TimedStore.all(context).map { it.id }.toSet()
            for (t in SeriesLinks.showings(link, listing, System.currentTimeMillis())) if (t.id !in set) TimedStore.add(context, t)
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
        val group = when {
            choice.isEmpty() -> null
            choice == "last" -> Recent.all(context).firstOrNull()?.let { key -> lib.groups.firstOrNull { g -> g.versions.any { it.channel.url == key } } }
            else -> lib.groups.firstOrNull { it.id == choice }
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
        NetWatch.start(context)
        Report.note("Aerial", withContext(Dispatchers.Default) { Aerial.describe(context) })
    }
    LaunchedEffect(NetWatch.online) {
        if (NetWatch.online) { Aerial.offering = false; return@LaunchedEffect }
        delay(15_000)
        if (!NetWatch.online && Aerial.offerWhenOffline(context) && withContext(Dispatchers.Default) { Aerial.available(context) }) Aerial.offering = true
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
        Modifier.fillMaxSize().background(Looks.backdrop).then(if (playing == null) Modifier.safeDrawingPadding() else Modifier)
            // With a reminder up, OK watches it and Back puts it away, before anything underneath sees those keys.
            .onPreviewKeyEvent { e ->
                // With the aerial offered, OK watches it and Back puts the offer away.
                if (Aerial.offering) return@onPreviewKeyEvent when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (e.type == KeyEventType.KeyUp) watchAerial(); true }
                    Key.Back -> { if (e.type == KeyEventType.KeyUp) Aerial.offering = false; true }
                    else -> false
                }
                if (Reminders.showing == null) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (e.type == KeyEventType.KeyUp) watchReminded(); true }
                    Key.Back -> { if (e.type == KeyEventType.KeyUp) Reminders.showing = null; true }
                    else -> false
                }
            },
    ) {
        val lib = shownLibrary
        val whole = library
        val now = playing
        when {
            // Only the player is on screen while it plays, so no key can reach the lists behind it.
            // A fresh player for each thing played, so "From the start" begins clean in place of the live channel.
            multi != null -> {
                DisposableEffect(Unit) { UiSounds.muted = true; onDispose { UiSounds.muted = false } }
                val m = multi!!
                MultiviewScreen(
                    m.items, m.index,
                    onClose = { multi = null },
                    onWatch = { i -> multi = null; playing = Playing(m.items, i, true) },
                )
            }
            now != null && (now.vlc || PlayerEngine.vlc(context)) -> androidx.compose.runtime.key(now) {
                DisposableEffect(Unit) { UiSounds.muted = true; onDispose { UiSounds.muted = false } }
                VlcScreen(now.items, now.index, now.live, onClose = { playing = null })
            }
            now != null -> androidx.compose.runtime.key(now) {
                DisposableEffect(Unit) { UiSounds.muted = true; onDispose { UiSounds.muted = false } }
                PlayerScreen(
                    now.items, now.index, now.live,
                    onClose = { playing = null },
                    onFromStart = { programme -> playing = Playing(listOf(programme), 0, false) },
                    onMultiview = { items, index -> playing = null; multi = Playing(items, index, true) },
                    onVlc = { items, index -> playing = Playing(items, index, now.live, vlc = true) },
                    // ◀ on a live channel: back to the Live TV list, on that channel, in the category it was in if it is there.
                    onChannels = if (!now.live || whole == null) null else ({ item ->
                        val group = whole.groups.firstOrNull { g -> g.versions.any { it.channel.url == item.url } }
                            ?: whole.groups.firstOrNull { it.name == item.name }
                        if (group != null) {
                            val login = whole.account != null
                            val cat = browse.liveCategory
                            val inCat = when {
                                cat.startsWith(MyCategories.PREFIX) -> MyCategories.all(context).firstOrNull { it.id == cat }?.channels.orEmpty().contains(group.id)
                                cat == ALL || cat == RECENT -> true
                                cat == FAVOURITES -> group.versions.any { Favourites.key(it.channel, login) in favourites.keys }
                                cat == Library.FREE_ALL -> group.versions.any { it.free }
                                // A topic (Sport, News...): the channel is in it when one of its categories is.
                                cat.startsWith(Topics.PREFIX) -> {
                                    val topics = Topics.byCategory(whole.liveCategories, whole.channels)
                                    group.versions.any { v -> topics[v.channel.categoryId] == cat.removePrefix(Topics.PREFIX) }
                                }
                                else -> group.versions.any { it.channel.categoryId == cat }
                            }
                            if (!inCat) browse.liveCategory = if (group.versions.any { Favourites.key(it.channel, login) in favourites.keys }) FAVOURITES else ALL
                            browse.resumeKey = "live:" + group.id
                            browse.liveOn = group
                            browse.jumpLive = true
                            browse.section = Section.LIVE
                        }
                        playing = null
                    }),
                    // The list over the picture holds only the channels being played: the other lists that were
                    // offered above them (0.1.91) confused more than they helped.
                )
            }
            clash != null -> {
                val c = clash!!
                ScreenClashScreen(
                    c.items.getOrNull(c.index)?.name.orEmpty(), TimedService.now(context), screensAllowed ?: 1,
                    onStop = { recs -> recs.forEach { TimedService.stop(it.id) }; clash = null; playing = c },
                    onWatch = { clash = null; playing = c },
                    onCancel = { clash = null },
                )
            }
            choice != null -> {
                val c = choice!!
                CopyChoiceScreen(
                    c.items.getOrNull(c.index)?.name.orEmpty(),
                    onAddOn = { Choices.copyPick(context, 0); choice = null; playing = c },
                    // The provider's copy: the add-ons aren't asked at all.
                    onProvider = { Choices.copyPick(context, 1); choice = null; playing = Playing(c.items.map { it.copy(find = null) }, c.index, false) },
                    onCancel = { choice = null },
                )
            }
            setUpShare == 1 -> SendSetUpScreen(account, favourites, onDone = { setUpShare = 0 })
            setUpShare == 3 -> TakeSetUpScreen(
                onDone = { setUpShare = 0 },
                pairOnly = true,
                onTaken = { taken ->
                    // Only the key: nothing on this device is replaced (Kevin, 21 December 2026).
                    if (taken.pair.isNotEmpty()) {
                        Sync.setKey(context, taken.pair)
                        kueToast(context, "Keep in step is on. Nothing was replaced on either device.")
                    } else kueToast(context, "The other device didn't send a pairing key. Update KueTV on it and try again.")
                },
            )
            setUpShare == 2 -> TakeSetUpScreen(
                onDone = { setUpShare = 0 },
                onTaken = { taken ->
                    // The other device's set-up replaces this one's, and the lists load again from its provider details.
                    AccountStore.save(context, taken.account)
                    favourites.replaceAll(taken.favourites)
                    AddOnStore.replaceAll(context, taken.addOns)
                    Choices.smallTv(context, taken.smallTv)
                    FreeStore.replaceAll(context, taken.free)
                    // The sender's key pairs the two devices: from now on they keep in step by themselves.
                    if (taken.pair.isNotEmpty()) Sync.setKey(context, taken.pair)
                    for (kind in listOf("live", "film", "show")) Choices.hidden(context, kind, taken.hidden[kind].orEmpty())
                    editing = false
                    if (taken.account == account) reload++ else account = taken.account
                    // Says what happened (Kevin, 23 November 2026).
                    kueToast(
                        context,
                        "Copied from the other device: " + setUpWords(taken) + ". They replaced what was here." +
                            if (taken.pair.isNotEmpty()) " Keep in step is on now." else "",
                    )
                },
            )
            (!account.isSet && !noProvider) || editing || addingProvider -> SetupScreen(
                current = if (addingProvider) Account("", "", "", "") else account,
                canCancel = account.isSet || noProvider,
                onNoProvider = if (account.isSet) null else ({ Choices.noProvider(context, true); editing = false }),
                onCancel = { editing = false; addingProvider = false },
                onCopy = { setUpShare = 2 },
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
            freeOpen -> FreeListsScreen(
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
            // On a TV, a newer version found on opening has its own page, as before; the phone has the Kue card instead.
            Updates.offer != null && !phoneHere -> UpdateOfferScreen(Updates.offer!!, onLater = putOffUpdate)
            else -> androidx.compose.runtime.key(profileId) { onMain[0] = true; MainScreen(
                extras = SettingsExtras(
                    switchProvider = { next ->
                        Providers.keep(context, account)
                        AccountStore.save(context, next)
                        if (next != account) account = next
                    },
                    addProvider = { Providers.keep(context, account); addingProvider = true },
                    backUp = { scope.launch { driveNote = "Backing up…"; driveNote = backUpNow() } },
                    restore = { scope.launch { driveNote = "Restoring…"; driveNote = restoreNow() } },
                    driveNote = driveNote,
                ),
                library = lib,
                state = browse,
                favourites = favourites,
                onPlay = { items, index, live, key ->
                    browse.resumeKey = key
                    // The small TV shown while browsing carries on with this channel, in its lightest version.
                    if (live) items.getOrNull(index)?.let {
                        val url = (it.streams.lastOrNull { s -> !s.label.startsWith("Free ") && !s.label.startsWith("Backup ") } ?: it.streams.lastOrNull())?.url ?: it.url
                        // An add-on's TV channel has no address of its own to show in the small picture.
                        if (AddOns.showable(url)) LastLive.item = Playable(it.name, url)
                    }
                    val item = items.getOrNull(index)
                    // Both an add-on's stream and the provider's own copy: the user picks. Only one of them: it plays.
                    if (!live && item != null && item.url.isEmpty() && item.find == null) {
                        // From a catalogue, with no copy at the provider and no add-on that gives streams.
                        kueToast(context, "Nothing to play this from yet. Add an add-on that gives streams, in Settings › Add-ons.")
                    } else if (!live && item?.find != null && item.url.isNotEmpty()) choice = Playing(items, index, false)
                    // From the provider while recordings fill every screen it allows: warned first (Kevin, 24 November 2026).
                    else if (live && item != null && (item.streams.isEmpty() || item.streams.any { s -> !s.label.startsWith("Free ") }) && screensAllowed.let { n -> n != null && TimedService.now(context).size >= n }) {
                        clash = Playing(items, index, true)
                    }
                    else playing = Playing(items, index, live)
                },
                onEdit = { editing = true },
                onReload = { reload++ },
                onDriveSignIn = { driveSignIn = true },
                onAddOns = { addOnsOpen = true },
                onSendSetUp = { setUpShare = 1 },
                onTakeSetUp = { setUpShare = 2 },
                onPairOnly = { setUpShare = 3 },
                onReport = { reportOpen = true },
                onCategories = { categoriesOpen = true },
                onAbout = { aboutOpen = true },
                onHealth = { healthOpen = true },
                onFree = { freeOpen = true },
                onAccount = { accountOpen = it },
                onAddLink = { addLinkOpen = true },
            ) }
        }
        if (reminder != null) ReminderPopUp(reminder, onWatch = watchReminded, onClose = { Reminders.showing = null }, Modifier.align(Alignment.TopCenter))
        if (Aerial.offering) AerialPopUp(onWatch = watchAerial, onClose = { Aerial.offering = false }, Modifier.align(Alignment.TopCenter))
        if (VoiceListen.on) VoiceCard(Modifier.align(Alignment.TopCenter))
        // A newer KueTV: the same card as every Kue app, over the main screen at the top (Kevin, 16 December 2026).
        Updates.offer?.let { o -> if (phoneHere && onMain[0] && reminder == null && !Aerial.offering) UpdateOfferCard(o, updateTap, putOffUpdate, Modifier.align(Alignment.TopCenter)) }
    }
}

/**
 * A pop-up at the top takes the remote itself while it is up. Its OK and Back were only heard while something on the
 * screen underneath held the remote; when nothing did (Kevin, 18 December 2026, on Settings after the TV's own "allow"
 * question had been up), OK did nothing at all. Phone: Back puts it away.
 */
@Composable
private fun Modifier.popUpTakesRemote(onClose: () -> Unit): Modifier {
    val phone = LocalPhone.current
    val focus = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    if (phone) return this
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { focus.requestFocus() } }
    return this.focusRequester(focus).focusable()
}

/** KueTV listening: what has been heard so far, and a mic that grows with the sound. The pop-ups' own look. */
@Composable
private fun VoiceCard(modifier: Modifier) {
    val phone = LocalPhone.current
    Row(
        modifier.padding(top = if (phone) 12.dp else 28.dp, start = 12.dp, end = 12.dp).widthIn(min = 320.dp, max = 720.dp)
            .popUpTakesRemote { VoiceListen.stop() }
            .background(Looks.panel.copy(alpha = 0.95f), RoundedCornerShape(16.dp)).border(2.dp, Accent, RoundedCornerShape(16.dp))
            .padding(horizontal = 22.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val grow by androidx.compose.animation.core.animateFloatAsState(1f + VoiceListen.level * 0.35f, label = "mic")
        Box(
            Modifier.size(52.dp).graphicsLayer { scaleX = grow; scaleY = grow }.clip(CircleShape).background(Accent),
            contentAlignment = Alignment.Center,
        ) { KueIcon(Glyph.MIC, Color.Black, Modifier.size(28.dp)) }
        Column(Modifier.weight(1f, fill = false)) {
            Text("Listening…", color = AccentInk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(
                VoiceListen.heard.ifBlank { "Say a channel, film, series or a name" },
                color = if (VoiceListen.heard.isBlank()) Soft else Ink, fontSize = Sizes.ROW, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(if (phone) "Tap away or Back to stop" else "Back to stop", color = Soft, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** The home internet gone: the TV's aerial channels offered, over whatever is on screen, at the top. */
@Composable
private fun AerialPopUp(onWatch: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val phone = LocalPhone.current
    Column(
        modifier.padding(top = if (phone) 12.dp else 28.dp, start = 12.dp, end = 12.dp).widthIn(max = 720.dp)
            .popUpTakesRemote(onClose)
            .background(Looks.panel.copy(alpha = 0.95f), RoundedCornerShape(16.dp)).border(2.dp, Accent, RoundedCornerShape(16.dp))
            .padding(horizontal = 22.dp, vertical = 16.dp),
    ) {
        Text("No internet", color = AccentInk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("Watch the TV's aerial channels?", color = Ink, fontSize = Sizes.ROW, fontWeight = FontWeight.Bold)
        if (phone) {
            // The phone had no buttons on it: nothing to tap.
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Watch", color = Color.Black, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Accent, RoundedCornerShape(22.dp)).clickable(onClick = onWatch).padding(horizontal = 18.dp, vertical = 9.dp),
                )
                Text(
                    "Not now", color = Ink, fontSize = 18.sp,
                    modifier = Modifier.background(Panel, RoundedCornerShape(22.dp)).clickable(onClick = onClose).padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }
        } else Text("OK to watch  ·  Back to put this away", color = Soft, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

/** A reminded programme starting: over whatever is on screen, at the top. */
@Composable
private fun ReminderPopUp(reminder: Reminder, onWatch: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val phone = LocalPhone.current
    val clock = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    val started = System.currentTimeMillis() >= reminder.startMs
    Column(
        modifier.padding(top = if (phone) 12.dp else 28.dp, start = 12.dp, end = 12.dp).widthIn(max = 720.dp)
            .popUpTakesRemote(onClose)
            .background(Looks.panel.copy(alpha = 0.95f), RoundedCornerShape(16.dp)).border(2.dp, Accent, RoundedCornerShape(16.dp))
            .padding(horizontal = 22.dp, vertical = 16.dp),
    ) {
        Text(
            (if (started) "Started at " else "Starting at ") + clock.format(java.util.Date(reminder.startMs)) + " on " + reminder.channel,
            color = AccentInk, fontSize = 17.sp, fontWeight = FontWeight.Bold,
        )
        Text(reminder.title, color = Ink, fontSize = Sizes.ROW, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (phone) {
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Watch", color = Color.Black, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Accent, RoundedCornerShape(22.dp)).clickable(onClick = onWatch).padding(horizontal = 18.dp, vertical = 9.dp),
                )
                Text(
                    "Not now", color = Ink, fontSize = 18.sp,
                    modifier = Modifier.background(Panel, RoundedCornerShape(22.dp)).clickable(onClick = onClose).padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }
        } else {
            Text("OK to watch  ·  Back to put this away", color = Soft, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/**
 * The choices for a programme to come: a reminder, recording it, or recording every showing on its channel, each saying
 * whether it is set and taking it off if it is (Kevin, 21 December 2026).
 */
private fun laterChoices(context: android.content.Context, plan: Timed, remind: Reminder, at: String, channelId: String): List<Pair<String, () -> Unit>> {
    val say: (String) -> Unit = { kueToast(context, it) }
    val reminded = Reminders.all(context).any { it.id == remind.id }
    val recording = TimedStore.all(context).any { it.id == plan.id }
    val linked = SeriesLinks.has(context, plan.channel, plan.title)
    return listOf(
        (if (reminded) "✓ Reminder at $at · take it off" else "Remind me at $at") to {
            if (reminded) { Reminders.remove(context, remind); say("Reminder taken off: " + plan.title) }
            else { Reminders.add(context, remind); say("Reminder set: " + plan.title + ", " + at) }
        },
        (if (recording) "✓ Set to record · take it off" else "Record this showing " + RecordOn.words(RecordOn.newWhere)) to {
            if (recording) { TimedStore.remove(context, plan); say("Recording taken off: " + plan.title) }
            else { TimedStore.add(context, plan); say("Set to record " + RecordOn.words(plan.where) + ": " + plan.title + ", " + at) }
        },
        (if (linked) "✓ Records every showing · take it off" else "Record every showing on " + plan.channel + " " + RecordOn.words(RecordOn.newWhere)) to {
            if (linked) { SeriesLinks.remove(context, plan.channel, plan.title); say("No longer recording every showing of " + plan.title) }
            else { SeriesLinks.add(context, SeriesLinks.Link(channelId, plan.channel, plan.url, plan.title)); say("Set to record every showing of " + plan.title + " on " + plan.channel) }
        },
    )
}

/**
 * OK on a programme that hasn't started steps it along: a reminder, then set to record, then set to record every
 * time it is on that channel, then neither. Says on screen what it is now set to.
 */
private fun stepLater(context: android.content.Context, plan: Timed, remind: Reminder, reminded: Boolean, recording: Boolean, at: String, channelId: String = "") {
    val say: (String) -> Unit = { kueToast(context, it) }
    val linked = SeriesLinks.has(context, plan.channel, plan.title)
    when {
        linked -> {
            SeriesLinks.remove(context, plan.channel, plan.title)
            TimedStore.remove(context, plan)
            say("Nothing set for " + plan.title)
        }
        recording -> {
            SeriesLinks.add(context, SeriesLinks.Link(channelId, plan.channel, plan.url, plan.title))
            say("Set to record every showing of " + plan.title + " on " + plan.channel + ". OK again for nothing.")
        }
        reminded -> {
            Reminders.remove(context, remind)
            TimedStore.add(context, plan)
            say("Set to record: " + plan.title + ", " + at + ". OK again to record every showing.")
        }
        else -> {
            Reminders.add(context, remind)
            say("Reminder set: " + plan.title + ", " + at + ". OK again to record it instead.")
        }
    }
}

// --------------------------------------------------------------------------------------------- pieces

/** How a row looks on a phone, where nothing is focused: a plain row, the main button, or another button. */
private enum class Look { ROW, MAIN, OTHER }

/**
 * One row that takes focus and OK: yellow while focused, a pale bar while it is the chosen one.
 * On a phone a row that is a button is drawn as one, so it reads as something to tap.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun FocusRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    chosen: Boolean = false,
    onFocus: () -> Unit = {},
    onHold: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    look: Look = Look.ROW,
    /** A second, smaller line under the first: what is on a channel, say. */
    below: String? = null,
    textSize: androidx.compose.ui.unit.TextUnit = Sizes.ROW,
    /** The room above and below the words. The side menu uses less, so all of it fits on the screen. */
    padV: Dp = 12.dp,
    /** The channel playing now: edged and named in yellow, so it stands out in its list (Kevin, 23 November 2026). */
    playing: Boolean = false,
    /** One of KueTV's own drawn pictures in front of the words, in place of an emoji (Kevin, 23 November 2026). */
    icon: Glyph? = null,
    /** A drawn Kue icon by its lines (KueSettings.Icons), for the settings groups and profile pictures. */
    drawn: String? = null,
    /** Settings, as in KueSounds and KueVault (Kevin, 25 November 2026): the drawn icon sits in a rounded box of its own. */
    boxed: Boolean = false,
    /** An arrow at the end of the row: pointing right (false) for something that opens, down (true) when it is open. */
    arrow: Boolean? = null,
    /** The words in bold whatever the row's state: a settings group's or section's name. */
    bold: Boolean = false,
    /** The row's own background in place of the usual one, while the remote isn't on it: a section's raised box. */
    fill: Color? = null,
) {
    var focused by remember { mutableStateOf(false) }
    // A tick, cross, star or box written at the start of the words is drawn, never a symbol from the phone's font (Kevin, 24 Nov 2026).
    val (markLines, markFilled, words) = KueSettings.Icons.lead(text)
    // In Settings every row has a drawn icon of its own (Kevin, 29 November 2026), unless it shows a picture already.
    val lines = drawn ?: markLines ?: if (LocalSettingIcons.current && icon == null && leading == null) SettingIcons.forLabel(words) else null
    val phoneRow = LocalPhone.current
    val button = if (phoneRow) look else Look.ROW
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .focusRing(focused)
            .then(if (playing && !focused) Modifier.border(2.dp, Accent, RoundedCornerShape(12.dp)) else Modifier)
            .background(
                when {
                    focused || button == Look.MAIN -> Accent
                    fill != null -> fill
                    chosen -> Looks.faint2
                    playing -> Accent.copy(alpha = 0.16f)
                    button == Look.OTHER -> Panel
                    else -> Color.Transparent
                },
            )
            .onFocusChanged {
                val now = it.isFocused
                if (now && !focused) onFocus()
                focused = now
            }
            .press(onClick, onHold)
            .padding(horizontal = 16.dp, vertical = padV),
        verticalAlignment = Alignment.CenterVertically,
        // Only the main yellow button is centred; every other row lines up on the left, so a list of them is even.
        horizontalArrangement = if (button == Look.MAIN) Arrangement.Center else Arrangement.spacedBy(14.dp),
    ) {
        leading?.invoke()
        if (icon != null) KueIcon(icon, if (focused || button == Look.MAIN) Color.Black else if (playing) Accent else AccentInk, Modifier.size((textSize.value * 1.2f).dp))
        val iconInk = if (focused || button == Look.MAIN) Color.Black else if (playing) Accent else AccentInk
        if (lines != null && boxed) {
            Box(
                Modifier.size(if (phoneRow) 42.dp else 46.dp).clip(RoundedCornerShape(12.dp)).background(if (focused) Color.Black.copy(alpha = 0.12f) else Looks.faint),
                contentAlignment = Alignment.Center,
            ) { KueSettings.Icon(lines, if (phoneRow) 24.dp else 26.dp, iconInk, 1.8f) }
        } else if (lines != null) KueSettings.Icon(lines, (textSize.value * 1.25f).dp, iconInk, 2f, filled = drawn == null && markFilled)
        Column(if (arrow != null) Modifier.weight(1f) else Modifier) {
            Text(
                words,
                color = if (focused || button == Look.MAIN) Color.Black else if (playing) Accent else Ink,
                fontSize = textSize,
                fontWeight = if (bold || focused || chosen || playing || button == Look.MAIN) FontWeight.Bold else FontWeight.Normal,
                // A phone has no remote to scroll a long row along, so there the words run onto more lines instead.
                maxLines = if (phoneRow) 3 else 1,
                // Too long for the row: cut short with "…", and while the remote is on it, scrolls along to show the rest.
                overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
                modifier = if (focused) Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1_200) else Modifier,
            )
            if (below != null) {
                Text(
                    // Dark on yellow, light on dark: the main button is yellow even when the remote isn't on it.
                    below, color = if (focused || button == Look.MAIN) Color(0xFF2B2B2B) else Soft, fontSize = Sizes.SUB, maxLines = if (phoneRow) 3 else 1,
                    overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
                    modifier = if (focused) Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1_200) else Modifier,
                )
            }
        }
        if (arrow != null) {
            val turn by androidx.compose.animation.core.animateFloatAsState(if (arrow) 90f else 0f, androidx.compose.animation.core.tween(220), label = "arrow")
            Box(Modifier.graphicsLayer { rotationZ = turn }) {
                KueSettings.Icon(KueSettings.Icons.CHEVRON, if (phoneRow) 18.dp else 20.dp, if (focused || button == Look.MAIN) Color.Black else Soft, 2.2f)
            }
        }
    }
}

/**
 * Holding OK for half a second does [onHold] once, and the release that follows is swallowed so it
 * does not also count as a press.
 */
@Composable
private fun Modifier.holdOk(onHold: (() -> Unit)?): Modifier {
    if (onHold == null) return this
    val held = remember { booleanArrayOf(false) }
    return this.onPreviewKeyEvent { e ->
        if (e.key != Key.DirectionCenter && e.key != Key.Enter && e.key != Key.NumPadEnter) return@onPreviewKeyEvent false
        val native = e.nativeKeyEvent
        when {
            e.type == KeyEventType.KeyDown && native.repeatCount == 0 -> { held[0] = false; false }
            e.type == KeyEventType.KeyDown && !held[0] && native.eventTime - native.downTime >= 500 -> { held[0] = true; onHold(); true }
            e.type == KeyEventType.KeyDown && held[0] -> true
            e.type == KeyEventType.KeyUp && held[0] -> { held[0] = false; true }
            else -> false
        }
    }
}

/** OK or a tap does [onClick]. Holding OK on a TV, or pressing and holding on a phone, does [onHold]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.press(
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
    touch: androidx.compose.foundation.interaction.MutableInteractionSource? = null,
): Modifier {
    val ripple = androidx.compose.foundation.LocalIndication.current
    return if (LocalPhone.current && onHold != null) {
        if (touch != null) this.combinedClickable(interactionSource = touch, indication = ripple, onClick = onClick, onLongClick = onHold)
        else this.combinedClickable(onClick = onClick, onLongClick = onHold)
    } else if (touch != null) this.holdOk(onHold).clickable(interactionSource = touch, indication = ripple, onClick = onClick)
    else this.holdOk(onHold).clickable(onClick = onClick)
}

/** A pill to tap, for the phone's menu and category strips: yellow while it is the chosen one. */
@Composable
private fun Chip(text: String, chosen: Boolean, onHold: (() -> Unit)? = null, icon: Glyph? = null, section: Section? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(if (chosen) Accent else Panel)
            .then(if (onHold != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onHold) else Modifier.clickable(onClick = onClick))
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // KueTV's own drawn picture in front, where the pill has one (Kevin, 23 November 2026).
        if (icon != null) {
            KueIcon(icon, if (chosen) Color.Black else AccentInk, Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
        } else if (section != null) {
            SectionIcon(section, if (chosen) Color.Black else AccentInk, Modifier.size(19.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            color = if (chosen) Color.Black else Ink,
            fontSize = 17.sp,
            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

/**
 * Where a section's screen goes. On a TV it sits to the right of the menu, categories beside the
 * list. On a phone it sits under the menu strip, categories in a strip above the list.
 */
private class Pane(private val row: RowScope?, private val column: ColumnScope?) {
    /** Takes all the room that is left. */
    fun fill(): Modifier = when {
        row != null -> with(row) { Modifier.weight(1f).fillMaxHeight() }
        column != null -> with(column) { Modifier.weight(1f).fillMaxWidth() }
        else -> Modifier
    }
}

@Composable
private fun Heading(text: String) {
    Text(UiLang.tr(text).uppercase(), color = Soft, fontSize = Sizes.HEADING, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
}

@Composable
private fun LoadingScreen(onReport: () -> Unit) {
    // A count of the seconds spent on the present step, and after 15 of them, the report to send.
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(LoadStep.sinceMs) {
        while (true) {
            seconds = ((android.os.SystemClock.uptimeMillis() - LoadStep.sinceMs) / 1000).toInt().coerceAtLeast(0)
            delay(1_000)
        }
    }
    val slow = seconds >= 15
    val first = remember { FocusRequester() }
    LaunchedEffect(slow) { if (slow) { withFrameNanos { }; runCatching { first.requestFocus() } } }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = AccentInk)
        Spacer(Modifier.height(22.dp))
        Text(
            "Loading your channels and movies…", color = Ink, fontSize = Sizes.ROW,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        )
        if (LoadStep.step.isNotEmpty() && seconds >= 5) {
            Text(
                LoadStep.step + " · " + seconds + " s", color = Soft, fontSize = Sizes.HEADING,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
            )
        }
        if (slow) {
            Box(Modifier.width(420.dp)) { FocusRow("Report for Claude", onReport, Modifier.focusRequester(first), look = Look.MAIN) }
        }
    }
}

@Composable
private fun ProblemScreen(message: String, onRetry: () -> Unit, onEdit: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(Modifier.fillMaxSize().padding(horizontal = if (LocalPhone.current) 12.dp else 220.dp), verticalArrangement = Arrangement.Center) {
        Text(message, color = Ink, fontSize = Sizes.ROW, modifier = Modifier.padding(start = 16.dp, bottom = 26.dp))
        FocusRow("Try again", onRetry, Modifier.focusRequester(first), look = Look.MAIN)
        Spacer(Modifier.height(8.dp))
        FocusRow("Change provider details", onEdit, look = Look.OTHER)
    }
}

// --------------------------------------------------------------------------------------------- setup

@Composable
private fun SetupScreen(current: Account, canCancel: Boolean, onCancel: () -> Unit, onCopy: () -> Unit, onSave: (Account) -> Unit, onNoProvider: (() -> Unit)? = null) {
    var server by remember { mutableStateOf(current.server) }
    var user by remember { mutableStateOf(current.user) }
    var pass by remember { mutableStateOf(current.pass) }
    var playlist by remember { mutableStateOf(current.playlist) }
    var warning by remember { mutableStateOf<String?>(null) }
    var phoneAddress by remember { mutableStateOf<String?>(null) }

    val submit: (String, String, String, String) -> Unit = { s, u, p, l ->
        val next = AccountStore.tidy(s, u, p, l)
        if (next.isSet) onSave(next) else warning = "Fill in the server, username and password, or a playlist link."
    }
    val phone = LocalPhone.current
    DisposableEffect(Unit) {
        // Typing from a phone is for the TV. On a phone the boxes are right here.
        val main = Handler(Looper.getMainLooper())
        val server = if (phone) null else PhoneSetup { s, u, p, l -> main.post { submit(s, u, p, l) } }
        phoneAddress = server?.start()
        onDispose { server?.stop() }
    }
    if (canCancel) BackHandler { onCancel() }

    val intro: @Composable () -> Unit = {
        Text("Set up KueTV", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(if (phone) 8.dp else 26.dp))
        val address = phoneAddress
        if (address != null) {
            Text("Easiest: on your phone, open", color = Soft, fontSize = Sizes.BODY)
            Text(address, color = AccentInk, fontSize = Sizes.CODE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 10.dp))
            Text("and type your provider details there. Your phone must be on the same Wi-Fi as this TV.", color = Soft, fontSize = Sizes.BODY)
        } else {
            Text(if (phone) "Type your provider details in the boxes below." else "Type your provider details in the boxes on the right.", color = Soft, fontSize = Sizes.BODY)
        }
        warning?.let { Text(it, color = AccentInk, fontSize = Sizes.BODY, modifier = Modifier.padding(top = if (phone) 10.dp else 26.dp)) }
    }
    val form: @Composable () -> Unit = {
        // The keyboard's own button moves to the next box, and on the last one it saves.
        Field("Server address", server) { server = it }
        Field("Username (or MAC address, for a portal)", user) { user = it }
        Field("Password", pass) { pass = it }
        Field("Or one playlist link", playlist, onDone = { submit(server, user, pass, playlist) }) { playlist = it }
        Spacer(Modifier.height(6.dp))
        FocusRow("Save", { submit(server, user, pass, playlist) }, look = Look.MAIN)
        // Already set up on the TV or the phone: bring it all across instead of typing it again.
        FocusRow("Copy set-up from another device", onCopy, look = Look.OTHER)
        // No provider at all: free channel lists and add-ons can still be used.
        if (onNoProvider != null) FocusRow("Use without a provider", onNoProvider, look = Look.OTHER)
        if (canCancel) FocusRow("Cancel", onCancel, look = Look.OTHER)
    }
    if (phone) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            intro()
            form()
        }
    } else {
        Row(Modifier.fillMaxSize().padding(48.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Column(Modifier.weight(1f)) { intro() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { form() }
        }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onDone: (() -> Unit)? = null,
    /** A password: shown as dots. */
    secret: Boolean = false,
    /** Put on the row a TV shows, so a screen can land the remote on it. */
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    val box: @Composable (Modifier, () -> Unit) -> Unit = { m, finish ->
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label, fontSize = 16.sp) },
            singleLine = true,
            visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                imeAction = if (onDone != null || !LocalPhone.current) ImeAction.Done else ImeAction.Next,
                keyboardType = if (secret) androidx.compose.ui.text.input.KeyboardType.Password else androidx.compose.ui.text.input.KeyboardType.Text,
            ),
            keyboardActions = KeyboardActions(onDone = { finish(); onDone?.invoke() }),
            textStyle = MaterialTheme.typography.titleLarge,
            modifier = m.fillMaxWidth(),
        )
    }
    if (LocalPhone.current) {
        box(Modifier) {}
        return
    }
    // TV: a row showing what has been typed. OK opens the box and the keyboard; Done, Back, up or down closes it.
    var editing by remember { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    val input = remember { FocusRequester() }
    val backToRow = remember { booleanArrayOf(false) }
    if (!editing) {
        FocusRow(
            label + ": " + when { value.isEmpty() -> "not typed yet"; secret -> "•".repeat(minOf(value.length, 12)); else -> value },
            { editing = true },
            modifier.focusRequester(row),
            look = Look.OTHER,
            below = "OK to type",
        )
        LaunchedEffect(Unit) {
            if (!backToRow[0]) return@LaunchedEffect
            backToRow[0] = false
            withFrameNanos { }
            runCatching { row.requestFocus() }
        }
    } else {
        val finish: () -> Unit = {
            backToRow[0] = true
            editing = false
        }
        box(
            Modifier.focusRequester(input).onPreviewKeyEvent { e ->
                when (e.key) {
                    Key.Back, Key.DirectionUp, Key.DirectionDown -> { if (e.type == KeyEventType.KeyUp) finish(); true }
                    else -> false
                }
            },
            finish,
        )
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { input.requestFocus() }
        }
    }
}

// --------------------------------------------------------------------------------------------- main

private enum class Section(val label: String) { HOME("Home"), SEARCH("Search"), LIVE("Live TV"), GUIDE("TV Guide"), CATCHUP("Catch-up"), FILMS("Movies"), SERIES("Series"), RECORDINGS("Recordings"), APPS("TV apps"), SETTINGS("Settings") }

private const val ALL = "\u0000all"
private const val FAVOURITES = "\u0000favourites"
/** Live TV's "Recently watched": the channels watched lately, newest first. */
private const val RECENT = "\u0000recent"
/** Live TV's "Aerial TV": the TV's own aerial channels (Freely, Freeview, Saorview), each opening on the aerial (Kevin, 26 November 2026). */
private const val AERIAL = "\u0000aerial"

// "All" and "Favourites" are known inside the app by marks that can't be written to the device's
// storage as they are, so they are kept under these plain words instead.
private fun keptAs(category: String) = when (category) { ALL -> "*all"; FAVOURITES -> "*favourites"; AERIAL -> "*aerial"; else -> category }

/** The drawn picture in front of a category: All, Favourites, Recently watched, the user's own and Live TV's topics. Null for the provider's own. */
private fun categoryGlyph(id: String): Glyph? = when {
    id == ALL -> Glyph.ALL
    id == FAVOURITES -> Glyph.STAR
    id == RECENT -> Glyph.CLOCK
    id == AERIAL -> Glyph.AERIAL
    id.startsWith(MyCategories.PREFIX) -> Glyph.FOLDER
    id.startsWith(Topics.PREFIX) -> topicGlyph(id.removePrefix(Topics.PREFIX))
    else -> null
}
private fun fromKept(kept: String?) = when (kept) { null, "*all" -> ALL; "*favourites" -> FAVOURITES; "*aerial" -> AERIAL; else -> kept }
@Composable
private fun holdHint() = if (LocalPhone.current) " · press and hold for favourite" else " · hold OK for favourite"

@Composable
private fun menuHint(what: String) = if (LocalPhone.current) " · press and hold a $what for more" else " · hold OK on a $what for more"

/** Above the films or series: how they are sorted, and (films) whether those watched are hidden. OK changes each. */
@Composable
private fun ListingChips(watchedToo: Boolean) {
    val context = LocalContext.current
    val sort = remember(Listing.changes) { Listing.sort(context) }
    val hide = remember(Listing.changes) { Listing.hideWatched(context) }
    // OK on Sort opens the list of ways to sort, to pick one (Kevin, 23 November 2026).
    var choosing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GuideChip("Sort: " + Listing.sorts[sort] + "  ▾", false) { choosing = true }
        if (watchedToo) GuideChip(if (hide) "Watched: hidden" else "Watched: shown", false) { Listing.hideWatched(context, !hide) }
    }
    if (choosing) {
        val first = remember { FocusRequester() }
        androidx.compose.ui.window.Dialog(onDismissRequest = { choosing = false }) { Grab {
            LaunchedEffect(Unit) {
                withFrameNanos { }
                runCatching { first.requestFocus() }
            }
            Column(Modifier.width(360.dp).background(Page, RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Sort by", color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
                Listing.sorts.forEachIndexed { i, name ->
                    FocusRow(
                        (if (i == sort) "● " else "") + name, { Listing.sort(context, i); choosing = false },
                        if (i == sort) Modifier.focusRequester(first) else Modifier,
                        chosen = i == sort, look = Look.OTHER, textSize = 17.sp, padV = 8.dp,
                    )
                }
            }
        } }
    }
}

/**
 * Hold OK on a film: what can be done with it, in a short list. The trailer row shows once the provider has said
 * there is one. Back, or any choice, closes it.
 */
@Composable
private fun TitleMenu(
    name: String,
    favourite: Boolean,
    watched: Boolean,
    trailer: String?,
    askTrailer: (suspend () -> String?)?,
    /** The provider's own copy, for "Play in another player"; empty when there is none. */
    playUrl: String,
    onPlay: () -> Unit,
    onFavourite: () -> Unit,
    onWatched: () -> Unit,
    onClose: () -> Unit,
    /** Opens who is in it and who directed it, each leading to their other films. */
    onPeople: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val found by produceState(trailer, name) {
        if (value == null && askTrailer != null) value = withContext(Dispatchers.IO) { runCatching { askTrailer() }.getOrNull() }
    }
    val first = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) { Grab {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { first.requestFocus() }
        }
        // The OK that opened this is still held down when it appears: its last repeats and its letting go are not
        // a choice. Only a fresh press counts.
        val armed = remember { booleanArrayOf(false) }
        Column(
            Modifier.width(420.dp).background(Page, RoundedCornerShape(18.dp)).padding(14.dp)
                .onPreviewKeyEvent { e ->
                    if (armed[0]) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { armed[0] = true; false } else true
                },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(name, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            FocusRow("Play", { onClose(); onPlay() }, Modifier.focusRequester(first), look = Look.MAIN, textSize = 17.sp, padV = 8.dp)
            FocusRow(if (favourite) "Remove from favourites" else "Add to favourites", { onFavourite(); onClose() }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp, icon = Glyph.STAR)
            FocusRow(if (watched) "Mark as not watched" else "✓ Mark as watched", { onWatched(); onClose() }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
            if (onPeople != null) FocusRow("Cast and director", { onClose(); onPeople() }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp, below = "Their other movies")
            if (playUrl.isNotBlank()) {
                FocusRow("⬇ Download to watch offline", {
                    onClose()
                    kueToast(context, Downloads.start(context, name, playUrl) ?: ("Downloading " + name + ". It will be in Recordings, and carries on with the app closed."))
                }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
                FocusRow("Play in another player", {
                    onClose()
                    if (!openElsewhere(context, playUrl, name)) kueToast(context, "There is no other video player on this device. VLC or MX Player can be installed from the app store.")
                }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
            }
            val t = found
            if (!t.isNullOrBlank()) {
                FocusRow("▶ Watch the trailer", {
                    onClose()
                    if (!openTrailer(context, t)) kueToast(context, "Nothing on this device can play YouTube trailers.")
                }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
            }
            FocusRow("Close", onClose, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
        }
    } }
}

/** Where the browsing screen is: the section, the category in each, how far each list is scrolled. */
private class BrowseState(saved: Map<String, String> = emptyMap()) {
    // The app opens on Home. Each section still opens on the category it was last left on.
    var section by mutableStateOf(Section.HOME)

    /** The section last opened from Home; going back to Home lands on its tile. */
    var cameFrom by mutableStateOf(Section.LIVE)
    var liveCategory by mutableStateOf(fromKept(saved["live"]))
    var filmCategory by mutableStateOf(fromKept(saved["film"]))
    val liveCategoryList = LazyListState()
    val filmCategoryList = LazyListState()
    val channelList = LazyListState()
    val filmGrid = LazyGridState()

    val guide = ChannelPick()
    val catchUp = ChannelPick()

    var query by mutableStateOf("")
    val searchList = LazyListState()

    var showCategory by mutableStateOf(fromKept(saved["show"]))
    val showCategoryList = LazyListState()
    val showGrid = LazyGridState()
    var openShow by mutableStateOf<Show?>(null)

    /** A film's own page, open (Kevin, 25 November 2026); with the catalogue's item when it came from one. */
    var openFilm by mutableStateOf<Film?>(null)
    var openFilmCat by mutableStateOf<CatItem?>(null)
    var filmJustClosed by mutableStateOf(false)

    /** The film and the series the remote is on, for the lines above the posters saying what they are about. */
    var onFilm by mutableStateOf<Film?>(null)
    var onShow by mutableStateOf<Show?>(null)

    /** In Search, the film or series the remote is on, for its poster and details at the side. */
    var searchInfo by mutableStateOf<InfoCard?>(null)

    /** What Search looks for: everything, or only movies, series or live TV (each section's own Search sets it). */
    var searchKind by mutableStateOf(SEARCH_ALL)
    /** How Search's movies and series are put in order: best match, newest, oldest or A to Z (Kevin, 20 December 2026). */
    var searchSort by mutableStateOf(SORT_BEST)
    /** Cam copies (filmed in a cinema) shown in Search: left out unless asked for (Kevin, 20 December 2026). */
    var searchCam by mutableStateOf(false)
    /** The other places a film opened from Search can be watched (a streaming app, the catalogues), by the film's id. */
    var filmPlaces: Pair<String, List<Pair<String, () -> Unit>>>? = null
    /** The same for a series opened from Search, by the series' id. */
    var showPlaces: Pair<String, List<Pair<String, () -> Unit>>>? = null

    /** Someone in films, open on their own sheet (from Search, a film's cast, or favourite people). */
    var personSheet by mutableStateOf<Credits.Person?>(null)

    /** A film's cast and director, open on their sheet: the film's name and who is in it. */
    var castSheet by mutableStateOf<Pair<String, AddOns.People>?>(null)
    /** A film's cast and director from its facts, with their photos and parts: its name and them. */
    var factsCast by mutableStateOf<Pair<String, List<Pair<Credits.Person, String>>>?>(null)

    /** A film page opened from a person's sheet: closing it goes back to the sheet, over what was open before. */
    var sheetFilm by mutableStateOf(false)
    var beforeSheetFilm: Pair<Film?, CatItem?>? = null
    var beforeSheetSection: Section? = null

    /** A film page opened from Search: Back on it goes back to Search. */
    var backToSearch = false

    /** Coming back to Search from something opened from it: its words stay. Any other way in, the box starts empty. */
    var keepSearch = false
    // Watched by the screen, so the panel under the small TV fills in when a film's details arrive.
    val filmAbout = androidx.compose.runtime.mutableStateMapOf<String, About>()
    val episodeList = LazyListState()
    var showJustClosed by mutableStateOf(false)
    val loadedEpisodes = HashMap<String, List<Episode>>()

    /** The row or poster that was sent to the player; focus returns to it. */
    var resumeKey by mutableStateOf<String?>(null)

    /** Set when ◀ in the player comes back to the Live TV list: it is scrolled to the channel that was playing. */
    var jumpLive = false

    /** What has been fetched of each catalogue so far, where each one's grid is scrolled to, and the ones fetched to the end. */
    val catItems = HashMap<String, androidx.compose.runtime.snapshots.SnapshotStateList<CatItem>>()
    val catGrids = HashMap<String, LazyGridState>()
    val catDone = HashSet<String>()

    /** Putting the favourite channels in order: on, and the channel picked up to move (null when none is). */
    var sorting by mutableStateOf(false)
    var picked by mutableStateOf<String?>(null)

    /** The part of Settings open: null for the list of parts. */
    var settingsPage by mutableStateOf<String?>(null)
    /** The Kue settings group open on Settings' first page: KueTV's own, each time (see the eight groups). */
    var settingsGroup by mutableStateOf("KueTV")

    /** The sections open in Settings' parts, as "part|section". */
    val settingsFolds = Folds.open

    /** Picking channels to hide in Live TV: the rows picked so far; null when not picking. */
    var hiding by mutableStateOf<Set<String>?>(null)

    /** The channel the remote is on in Live TV, for the picture and programme details beside the list. */
    var liveOn by mutableStateOf<ChannelGroup?>(null)
}

/** The width of the picture column on the right of a TV screen: the same on every section, and on Home. */
private val SIDE_WIDTH = 300.dp

/** Which of the TV's side columns the remote is in: the menu, the categories, or the list beside them. */
private enum class Zone { MENU, CATEGORIES, CONTENT }

/**
 * The TV's two side columns fold to a thin edge when the remote moves right, past them, and open again
 * when it moves left onto that edge. The menu is open only while the remote is in it. The categories are
 * open while the remote is in them or in the menu, and fold when it moves right into the list.
 */
private class Panels {
    var zone by mutableStateOf(Zone.MENU)
    var menuHas by mutableStateOf(false)
    var catsHas by mutableStateOf(false)
    var anyHas by mutableStateOf(false)

    /** Set when the remote lands on a folded edge: once the column has opened, the remote goes onto its chosen row. */
    var menuWanted by mutableStateOf(false)
    var catsWanted by mutableStateOf(false)

    /** Whether the section on screen has a categories column, so ▶ from the menu goes into it. */
    var catsShown by mutableStateOf(false)

    /** The bar along the top: ▼ from it goes past the categories into the list (Kevin, 23 November 2026). */
    var bar: BarReach? = null
}

/** The side columns on a TV; null on a phone, where nothing folds. */
private val LocalPanels = staticCompositionLocalOf<Panels?> { null }

/** The small TV's way into full screen: what OK on it does, and where the remote lands on it after Back. */
class SmallTvLink(val open: (() -> Unit)?, val back: FocusRequester?)

val LocalSmallTv = staticCompositionLocalOf { SmallTvLink(null, null) }

/**
 * The small TV, drawn by Movies and Series themselves beside the strip about the poster the remote is on, so the rows of
 * posters run the full width under it (Kevin, 25 November 2026). Null when it is turned off or nothing has played.
 */
private val LocalSideTv = staticCompositionLocalOf<(@Composable (Modifier) -> Unit)?> { null }

/** The key the player is opened with from the small TV, so Back lands on the small TV again. */
private const val SMALL_TV_KEY = "smalltv"

/**
 * The bar along the top of a TV screen, as on Freely: KueTV's mark, then the sections by name, with Search and
 * Settings as pictures at the end. The section shown is lit; coming up into the bar lands on it. OK opens one.
 */
@Composable
private fun TopBar(section: Section, focus: FocusRequester, bar: BarReach, onPick: (Section) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // Sized so the whole bar, Settings and the time included, fits across the TV without sliding along. A tap on it
        // (phone, or a touch screen) goes Home, as in every Kue app; the remote doesn't stop on it.
        KueLogo(26.dp, 18.sp, Modifier.pointerInput(Unit) { detectTapGestures { onPick(Section.HOME) } })
        Spacer(Modifier.width(10.dp))
        Row(
            Modifier.weight(1f).focusProperties { onEnter = { runCatching { focus.requestFocus() } } }.focusGroup()
                .onFocusChanged { bar.inside = it.hasFocus }
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val pictures = listOf(Section.SEARCH, Section.SETTINGS)
            (Section.entries.filter { it !in pictures } + pictures).forEach { s ->
                if (s == Section.SEARCH) Spacer(Modifier.width(4.dp))
                // Search with its name beside its picture, so it is easy to find (Kevin, 20 December 2026: "only via the
                // small icon on top bar"); Settings stays a picture.
                BarItem(s, s == section, s == Section.SETTINGS, if (s == section) Modifier.focusRequester(focus) else Modifier, bar) { onPick(s) }
            }
        }
        // The time and the weather, at the right of the bar.
        val time by produceState(barClock()) {
            while (true) {
                value = barClock()
                delay(60_000L - System.currentTimeMillis() % 60_000L)
            }
        }
        LaunchedEffect(time) { Weather.refresh() }
        // Where the TV is decides its aerial list (a TV moved to Ireland gets Saorview's numbers).
        val barContext = LocalContext.current
        LaunchedEffect(Weather.country) { if (Weather.country != null) withContext(Dispatchers.IO) { runCatching { AerialLists.repick(barContext) } } }
        Weather.now?.let {
            // KueTV's own weather picture, then the temperature.
            KueIcon(Weather.sky, Soft, Modifier.padding(start = 10.dp).size(18.dp))
            Text(it, color = Soft, fontSize = 16.sp, maxLines = 1, modifier = Modifier.padding(start = 5.dp, end = 10.dp))
        }
        Text(time, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** When the top bar can take the remote: plain values, read at the moment the remote moves. */
private class BarReach {
    var inside = false
    var up = false
    var placing = false
}

/** One section in the top bar: yellow with the remote on it, a dark pill when it is the one shown. */
@Composable
private fun BarItem(section: Section, chosen: Boolean, picture: Boolean, modifier: Modifier, bar: BarReach, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    val ink = when {
        focused -> Color.Black
        chosen -> AccentInk
        else -> Ink
    }
    val name = UiLang.tr(section.label)
    Row(
        // Asked each time the remote moves: reachable from inside the bar, with ▲, or when KueTV puts the remote there.
        modifier.focusProperties { canFocus = bar.inside || bar.up || bar.placing }.clip(shape).focusRing(focused, shape)
            .background(if (focused) Accent else if (chosen) Panel else Color.Transparent, shape)
            .onFocusChanged { focused = it.isFocused }
            .press(onClick, null)
            .then(if (picture) Modifier.semantics { contentDescription = name } else Modifier)
            .padding(horizontal = 7.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picture) SectionIcon(section, ink, Modifier.size(22.dp))
        else {
            // Each section's own drawn picture in front of its name, as on Home's tiles (Kevin, 23 November 2026).
            SectionIcon(section, if (focused || chosen) ink else AccentInk, Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(section.label, color = ink, fontSize = 14.sp, fontWeight = if (chosen || focused) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
        }
    }
}

/** A folded side column: a thin edge. Moving onto it with the remote opens the column. */
@Composable
private fun PanelEdge(label: String, onLanded: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // The folded column's name runs down the edge, a letter to a line, so it says what opens there.
    Column(
        Modifier.width(28.dp).fillMaxHeight()
            .focusRing(focused, RoundedCornerShape(10.dp))
            .background(if (focused) Accent else Panel, RoundedCornerShape(10.dp))
            .onFocusChanged {
                if (it.isFocused && !focused) onLanded()
                focused = it.isFocused
            }
            .focusable()
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (letter in label.uppercase()) {
            Text(letter.toString(), color = if (focused) Color.Black else Soft, fontSize = 13.sp, fontWeight = FontWeight.Bold, lineHeight = 15.sp, maxLines = 1)
        }
    }
}

/** The KueTV mark and name. */
@Composable
private fun KueLogo(markSize: Dp, textSize: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // Drawn by the device itself from the same picture as the app's icon.
        val context = LocalContext.current
        val px = with(androidx.compose.ui.platform.LocalDensity.current) { markSize.roundToPx() }.coerceAtLeast(1)
        val mark = remember(px) {
            val bitmap = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
            context.getDrawable(R.drawable.kuetv_mark)?.let { d ->
                d.setBounds(0, 0, px, px)
                d.draw(android.graphics.Canvas(bitmap))
            }
            bitmap.asImageBitmap()
        }
        Image(bitmap = mark, contentDescription = null, modifier = Modifier.size(markSize))
        // "Kue" in the page's own ink, "TV" in light blue, as on the Kue apps. A soft shadow keeps the light blue
        // clear: a dark one on the dark look, and a dark blue one close in on the light look.
        val shadow = if (Looks.light) androidx.compose.ui.graphics.Shadow(Color(0xB30E1626), androidx.compose.ui.geometry.Offset(1f, 1.5f), 2f)
        else androidx.compose.ui.graphics.Shadow(Color(0xCC000000), androidx.compose.ui.geometry.Offset(0f, 2f), 6f)
        val words = androidx.compose.ui.text.buildAnnotatedString {
            append("Kue")
            pushStyle(androidx.compose.ui.text.SpanStyle(color = KUE_LIGHT_BLUE, shadow = shadow))
            append("TV")
            pop()
        }
        // The name in Unbounded, the same as every Kue app's (Kevin, 1 December 2026); the rest of the words stay Poppins.
        // Unbounded is wider, so 0.81 of the size keeps the name as wide as it was (measured from the two fonts).
        androidx.compose.material3.Text(words, color = Ink, fontSize = textSize * 0.81f, fontFamily = Unbounded, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** The light blue of the second word in every Kue app's name. */
private val KUE_LIGHT_BLUE = Color(0xFF5CCEFF)

/** Where the TV Guide (or Catch-up) is: the category, the channel opened, and any date-and-time step. */
private class ChannelPick {
    var category by mutableStateOf(ALL)

    /** The TV Guide's day: 0 today, 1 tomorrow, -1 yesterday. */
    var guideDay = 0
    val categoryList = LazyListState()
    val channelList = LazyListState()
    val programmeList = LazyListState()
    var open by mutableStateOf<Channel?>(null)

    /** Catch-up: the show open on a channel's page (its name as [CatchUpApps.plain] writes it), or null for all its shows. */
    var openShow by mutableStateOf<String?>(null)

    /** Null: the programme list. -1: choosing a day. Otherwise: choosing a time on the day that starts then. */
    var pickDay by mutableStateOf<Long?>(null)

    /** Set when a channel's page has just been closed, so focus goes back to that channel's row. */
    var justClosed by mutableStateOf(false)
    val loaded = HashMap<String, List<Programme>>()
}

@Composable
private fun MainScreen(
    library: Library,
    state: BrowseState,
    favourites: Favourites,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    onEdit: () -> Unit,
    onReload: () -> Unit,
    onDriveSignIn: () -> Unit,
    onAddOns: () -> Unit,
    onSendSetUp: () -> Unit,
    onTakeSetUp: () -> Unit,
    onPairOnly: () -> Unit = {},
    onReport: () -> Unit,
    onCategories: () -> Unit,
    onAbout: () -> Unit,
    onHealth: () -> Unit,
    onFree: () -> Unit,
    onAccount: (AddOnAccount) -> Unit,
    onAddLink: () -> Unit,
    extras: SettingsExtras = SettingsExtras(),
) {
    val context = LocalContext.current
    // The category in each section, kept for the next time the app opens.
    LaunchedEffect(state.liveCategory, state.filmCategory, state.showCategory) {
        Place.keep(context, mapOf("live" to keptAs(state.liveCategory), "film" to keptAs(state.filmCategory), "show" to keptAs(state.showCategory)))
    }
    // A category that has just been hidden can't stay the one being shown.
    LaunchedEffect(library) {
        // (A topic such as Sport, and all the free channels, aren't the provider's categories either: they stay, or
        // coming back from a channel in Sport, or the lists changing, put Live TV back on All.)
        if (state.liveCategory != ALL && state.liveCategory != FAVOURITES && state.liveCategory != RECENT && !state.liveCategory.startsWith(MyCategories.PREFIX) &&
            !state.liveCategory.startsWith(Topics.PREFIX) && state.liveCategory != Library.FREE_ALL && state.liveCategory != AERIAL &&
            library.liveCategories.none { it.id == state.liveCategory }
        ) state.liveCategory = ALL
        // A catalogue isn't one of the provider's categories, and is left alone.
        if (state.filmCategory != ALL && state.filmCategory != FAVOURITES && !state.filmCategory.startsWith(Catalogue.PREFIX) && library.filmCategories.none { it.id == state.filmCategory }) state.filmCategory = ALL
        if (state.showCategory != ALL && state.showCategory != FAVOURITES && !state.showCategory.startsWith(Catalogue.PREFIX) && library.showCategories.none { it.id == state.showCategory }) state.showCategory = ALL
        for (pick in listOf(state.guide, state.catchUp)) {
            if (pick.category != ALL && pick.category != FAVOURITES && library.liveCategories.none { it.id == pick.category }) pick.category = ALL
        }
    }
    // With add-ons added, a film or episode asks them for streams first. With none, nothing changes.
    val addOns = remember(AddOnStore.changes) { AddOnStore.all(context) }
    val subtitleLang = remember(Choices.changes) { Langs.of(Choices.subtitleLang(context)) }
    val finder: (String, String, Int?, Int?) -> (suspend () -> Search)? = remember(addOns, subtitleLang) {
        { type, name, season, episode -> streamFinder(addOns, type, name, season, episode, subtitleLang) }
    }
    // The lists of films and series to browse beyond the provider's own: the film index's, and each add-on's.
    val catalogues by produceState(AddOns.lastCatalogues, addOns) {
        value = withContext(Dispatchers.IO) { runCatching { AddOns.catalogues(addOns) }.getOrDefault(AddOns.lastCatalogues) }
    }
    val catCategory: (Catalogue) -> Category = { c -> Category(c.key, "More: " + c.name + if (c.from.isBlank()) "" else " · " + c.from) }
    val filmCatalogues = remember(catalogues) { catalogues.filter { it.type == "movie" } }
    val showCatalogues = remember(catalogues) { catalogues.filter { it.type == "series" } }
    // The provider's films by their plain titles, to tell whether it has a copy of a film found in a catalogue.
    val providerByTitle by produceState<Map<String, List<Film>>>(emptyMap(), library) {
        value = withContext(Dispatchers.Default) { library.films.groupBy { AddOns.titleKey(it.name) } }
    }
    /** OK on a film from a catalogue: with a copy at the provider too, the user gets the choice; otherwise the add-ons play it. */
    val playCat: (CatItem, String) -> Unit = { item, key ->
        val year = item.about.year.take(4).toIntOrNull()
        val mine = providerByTitle[AddOns.titleKey(item.name)]?.firstOrNull { f ->
            val theirs = AddOns.titleYear(f.name)
            theirs == null || year == null || kotlin.math.abs(theirs - year) <= 1
        }
        // Asked for by name and the catalogue's year, so a newer film of the same name isn't taken for it.
        val asked = if (year != null && AddOns.titleYear(item.name) == null) item.name + " (" + year + ")" else item.name
        onPlay(listOf(Playable(item.name, mine?.url.orEmpty(), find = finder("movie", asked, null, null), poster = item.poster)), 0, false, key)
    }
    var section by state::section
    val liveCategory = state.liveCategory
    val filmCategory = state.filmCategory
    val login = library.account != null
    val favs = favourites.keys
    val resumeKey = state.resumeKey
    val scope = rememberCoroutineScope()
    val menuFocus = remember { FocusRequester() }
    val homeFocus = remember { FocusRequester() }
    val panels = remember { Panels() }
    val bar = remember { BarReach() }
    panels.bar = bar
    val resume = remember { FocusRequester() }
    // The section shown before this one; null until the screen has been shown once.
    val before = remember { arrayOfNulls<Section>(1) }
    val shownOnce = remember { booleanArrayOf(false) }
    // The small TV, before anything has been played since KueTV opened: the channel watched last time.
    LaunchedEffect(library) {
        if (LastLive.item != null) return@LaunchedEffect
        Recent.pick(library.groups, Recent.all(context)) { g -> g.versions.map { it.channel.url } }.firstOrNull()
            ?.takeIf { AddOns.showable(it.lightest.url) }?.let { LastLive.item = Playable(it.name, it.lightest.url) }
    }
    // Films and Series always open on Favourites (All when there are none), each list from its top.
    // Live TV opens on the category it was last in (Kevin, 20 Nov 2026: it used to jump back to Favourites).
    // Coming back from the player isn't opening a section, so it stays where it was.
    LaunchedEffect(section) {
        if (before[0] != section && !(!shownOnce[0] && state.resumeKey != null)) {
            // Each section opens on Favourites when there are any (Kevin, 22 November 2026: in place of All, and of
            // Live TV opening on the category it was last in).
            // Worked out away from the screen: done on it, it held the TV up for 9 seconds at switch-on (23 November 2026).
            val favGroups = withContext(Dispatchers.Default) { library.liveIndex.favourites(favs) }
            val liveFavs = favGroups.isNotEmpty()
            // Catch-up only when a favourite has catch-up, so it never opens on an empty list.
            val catchUpFavs = liveFavs
            when (section) {
                Section.LIVE -> if (liveFavs && state.liveCategory != FAVOURITES) {
                    state.liveCategory = FAVOURITES
                    launch { runCatching { state.liveCategoryList.scrollToItem(0) } }
                    launch { runCatching { state.channelList.scrollToItem(0) } }
                }
                Section.GUIDE, Section.CATCHUP -> {
                    val pick = if (section == Section.GUIDE) state.guide else state.catchUp
                    if ((if (section == Section.GUIDE) liveFavs else catchUpFavs) && pick.open == null && pick.category != FAVOURITES) {
                        pick.category = FAVOURITES
                        launch { runCatching { pick.categoryList.scrollToItem(0) } }
                        launch { runCatching { pick.channelList.scrollToItem(0) } }
                    }
                }
                Section.FILMS -> {
                    // Films and Series open on All (Kevin, 24 November 2026); Favourites is a press away.
                    state.filmCategory = ALL
                    launch { runCatching { state.filmCategoryList.scrollToItem(0) } }
                    launch { runCatching { state.filmGrid.scrollToItem(0) } }
                }
                Section.SERIES -> if (state.openShow == null) {
                    state.showCategory = ALL
                    launch { runCatching { state.showCategoryList.scrollToItem(0) } }
                    launch { runCatching { state.showGrid.scrollToItem(0) } }
                }
                else -> Unit
            }
        }
        withFrameNanos { }
        withFrameNanos { }
        val first = !shownOnce[0]
        shownOnce[0] = true
        val previous = before[0]
        before[0] = section
        // Back from the player: onto what was playing. Otherwise (or if that row has gone): Home's tile,
        // or the menu when a section has just been opened from Home.
        if (first && state.resumeKey != null && runCatching { resume.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
        when {
            section == Section.HOME -> runCatching { homeFocus.requestFocus() }
            first || previous == Section.HOME -> {
                // Onto the section's name in the bar along the top.
                panels.zone = Zone.MENU
                withFrameNanos { }
                withFrameNanos { }
                bar.placing = true
                runCatching { menuFocus.requestFocus() }
                bar.placing = false
            }
        }
    }
    // Which column the remote is in, worked out once each move has settled. While a folded edge
    // opens, nothing has focus for a moment; that leaves the column as it was.
    LaunchedEffect(panels.menuHas, panels.catsHas, panels.anyHas) {
        withFrameNanos { }
        panels.zone = when {
            panels.menuHas -> Zone.MENU
            panels.catsHas -> Zone.CATEGORIES
            panels.anyHas -> Zone.CONTENT
            else -> panels.zone
        }
    }
    // Landed on the menu's folded edge: once it has opened, onto the section being shown.
    LaunchedEffect(panels.menuWanted) {
        if (!panels.menuWanted) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        runCatching { menuFocus.requestFocus() }
        // The remote is in the menu now: say so before the "opening" mark goes, or for a moment the menu
        // counts as shut, is taken away with the remote on it, and the remote is lost.
        panels.zone = Zone.MENU
        panels.menuWanted = false
    }
    // Back from any section goes to Home. A page open inside a section (a channel's guide, a series) closes first.
    // As the TV's home screen, Back on Home has nowhere to go: KueTV stays.
    val isHome = remember { Launcher.isHome(context) }
    BackHandler(enabled = section == Section.HOME && isHome) { }
    BackHandler(enabled = section != Section.HOME) {
        state.cameFrom = section
        section = Section.HOME
    }
    // A film or episode from "Carry on watching": a film is found again in the lists, so its add-ons are asked as before.
    val carryOn: (Positions.Watching) -> Unit = { w ->
        val film = library.films.firstOrNull { it.url == w.url }
        val episode = Regex("^(.*) · S(\\d+) E(\\d+)$").find(w.name)
        val item = when {
            film != null -> Playable(film.name, film.url, find = finder("movie", film.name, null, null), poster = film.poster)
            // An episode: the add-ons are asked by its name, as on the series' own page, with your provider's copy (when
            // there is one) among the streams. Before, one from your provider was played from there alone, so when the
            // provider was down (Kevin, 17 December 2026: "Response code: 522" four times) nothing else was tried.
            episode != null ->
                Playable(w.name, if (w.url.startsWith(Playable.NO_ADDRESS)) "" else w.url, find = finder("series", episode.groupValues[1], episode.groupValues[2].toIntOrNull(), episode.groupValues[3].toIntOrNull()), poster = w.poster)
            w.url.startsWith(Playable.NO_ADDRESS) -> Playable(w.name, "", find = finder("movie", w.name, null, null), poster = w.poster)
            else -> Playable(w.name, w.url, poster = w.poster)
        }
        onPlay(listOf(item), 0, false, "carry:" + w.url)
    }
    // A film or episode tapped on KueTV's panel on KuePhone's home screen (19 December 2026).
    LaunchedEffect(KuePanels.carry) {
        val url = KuePanels.carry ?: return@LaunchedEffect
        KuePanels.carry = null
        Positions.watching(context, Int.MAX_VALUE).firstOrNull { it.url == url }?.let { carryOn(it) }
    }
    val openFromHome: (Section) -> Unit = { s ->
        state.cameFrom = s
        section = s
    }

    val phone = LocalPhone.current
    // The chosen section's screen. Where it sits is decided underneath, by TV or phone.
    // A spare button on the remote asked for a part of KueTV.
    LaunchedEffect(SpareKeys.asked) {
        val asked = SpareKeys.asked ?: return@LaunchedEffect
        SpareKeys.asked = null
        Section.entries.firstOrNull { it.label == asked }?.let { section = it }
    }
    // A film's cast, and a person's films, on sheets over whatever is open (Kevin, 18 December 2026). Hidden while a film
    // opened from a person's sheet is on screen; closing that film brings the sheet back.
    val sheetPerson = state.personSheet
    val sheetCast = state.castSheet
    // A cast asked for on a film's page shows even over a film opened from a person's sheet (Kevin, 21 December 2026:
    // "cast and director not showing in films now"); choosing someone there opens their sheet.
    val sheetFactsCast = state.factsCast
    val fromCast: (Credits.Person) -> Unit = { state.castSheet = null; state.factsCast = null; state.sheetFilm = false; state.personSheet = it }
    if (sheetFactsCast != null) FactsCastSheet(sheetFactsCast.first, sheetFactsCast.second, fromCast) { state.factsCast = null }
    else if (sheetCast != null) CastSheet(sheetCast.first, sheetCast.second, onPerson = fromCast) { state.castSheet = null }
    else if (!state.sheetFilm && sheetPerson != null) PersonSheet(sheetPerson, library.films, state) { state.personSheet = null }
    val body: @Composable Pane.() -> Unit = {
        when (section) {
            Section.HOME -> HomeScreen(
                library, state, favourites, homeFocus, resume, onPlay, openFromHome, carryOn, fill(),
                onFilm = { film -> onPlay(listOf(Playable(film.name, film.url, find = finder("movie", film.name, null, null), poster = film.poster)), 0, false, "homefilm:" + film.id) },
                onShow = { show ->
                    state.openShow = show
                    section = Section.SERIES
                },
            )
            Section.LIVE -> {
                var menuChannel by remember { mutableStateOf<ChannelGroup?>(null) }
                var focusNext by remember { mutableStateOf<String?>(null) }
                val nextFocus = remember { FocusRequester() }
                val profileNow = Profiles.changes
                val mine = remember(MyCategories.changes, profileNow) { MyCategories.all(context) }
                // Grouped (the usual): a handful of topics, free channels in with the rest. Otherwise the provider's own list.
                val grouped = remember(Choices.changes) { Choices.groupedLive(context) }
                val index = library.liveIndex
                val categoryTopic = index.categoryTopic
                val topicCats = index.topicCats
                // A topic opened with OK shows the provider's (and free lists') own sections filed under it, each with
                // how many channels it has: "UK | Premier League Hub" under Sport. Hold OK on a section hides it.
                var openTopic by remember(grouped) {
                    mutableStateOf(if (!grouped) null else if (liveCategory.startsWith(Topics.PREFIX)) null else categoryTopic[liveCategory])
                }
                val sectionCounts = index.sectionCounts
                val sections = remember(library, categoryTopic, openTopic) {
                    val topic = openTopic ?: return@remember emptyList()
                    library.liveCategories.filter { categoryTopic[it.id] == topic && (sectionCounts[it.id] ?: 0) > 0 }
                        .map { Category(it.id, "   › " + it.name + " · " + sectionCounts[it.id]) }
                }
                val sectionIds = remember(sections) { sections.mapTo(HashSet()) { it.id } }
                // A section hidden from here, kept a while so it can be brought straight back (id to name).
                var justHidden by remember { mutableStateOf<Pair<String, String>?>(null) }
                /** Hides one of the provider's sections, and shows its topic instead. */
                val hideSection: (String) -> Unit = { id ->
                    val name = library.liveCategories.firstOrNull { it.id == id }?.name ?: id
                    Choices.hidden(context, "live", Choices.hidden(context, "live") + id)
                    if (state.liveCategory == id) state.liveCategory = Topics.PREFIX + (openTopic ?: "")
                    justHidden = id to name
                    Report.note("Lists", "section hidden from Live TV: $name")
                }
                // Holding on a section asks first: it is easy to hold by mistake (Kevin lost Sky Sports that way).
                var askHide by remember { mutableStateOf<String?>(null) }
                askHide?.let { id ->
                    val name = library.liveCategories.firstOrNull { it.id == id }?.name ?: id
                    AskBox(
                        "Hide the section \"$name\"?", "All its channels go from Live TV. Settings › Your provider › Categories brings it back.",
                        yes = "Hide it", no = "Keep it",
                        onYes = { askHide = null; hideSection(id) }, onNo = { askHide = null },
                    )
                }
                val columnCats = if (grouped) topicCats.flatMap { t ->
                    val open = t.id == Topics.PREFIX + openTopic
                    listOf(Category(t.id, t.name + if (open) "  ▾" else "  ▸")) + if (open) sections else emptyList()
                } else library.liveCategories
                // For checking the topics from a computer: each category's name, its topic and how many channels it has.
                LaunchedEffect(library) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val counts = library.channels.groupingBy { it.categoryId }.eachCount()
                            val text = library.liveCategories.joinToString("\n") { c -> (counts[c.id] ?: 0).toString() + "\t" + categoryTopic[c.id] + "\t" + c.id + "\t" + c.name }
                            java.io.File(context.getExternalFilesDir(null), "live-categories.txt").writeText(text)
                        }
                    }
                }
                // TV with an aerial: the aerial's channels are a category of their own, after Recently watched.
                val aerialHere by produceState(false) { value = withContext(Dispatchers.Default) { runCatching { Aerial.available(context) }.getOrDefault(false) } }
                Categories(
                    listOf(Category(RECENT, "Recently watched")) + (if (aerialHere && !phone) listOf(Category(AERIAL, "Aerial TV · free to air")) else emptyList()) + mine.map { Category(it.id, it.name) } + columnCats, liveCategory, state.liveCategoryList,
                    // OK on a topic opens or closes its sections, and shows the whole topic.
                    onPress = { id ->
                        if (grouped && id.startsWith(Topics.PREFIX)) {
                            val topic = id.removePrefix(Topics.PREFIX)
                            openTopic = if (openTopic == topic) null else topic
                        }
                        if (id != state.liveCategory) {
                            state.liveCategory = id
                            scope.launch { state.channelList.scrollToItem(0) }
                        }
                    },
                    onHold = { id -> if (id in sectionIds) askHide = id },
                    search = "Search channels" to { state.query = ""; state.searchKind = "Live TV"; section = Section.SEARCH },
                ) {
                    if (it != state.liveCategory) {
                        state.liveCategory = it
                        scope.launch { state.channelList.scrollToItem(0) }
                    }
                }
                // One row for each channel: its 4K, FHD, HD and SD versions are kept together behind it.
                val recentNow = if (liveCategory == RECENT) Recent.changes else -1
                val shown = remember(library, liveCategory, favs, favourites.order, recentNow, mine, categoryTopic) {
                    val favSet = index.favourites(favs)
                    val isFav: (ChannelGroup) -> Boolean = { g -> g in favSet }
                    val favRank: (ChannelGroup) -> Int = { g -> favourites.rank(g.versions.map { Favourites.key(it.channel, login) }) }
                    when {
                        // One of the user's own categories: its channels in the order they were added.
                        liveCategory.startsWith(MyCategories.PREFIX) -> mine.firstOrNull { it.id == liveCategory }?.channels.orEmpty().mapNotNull { id -> index.byId[id] }
                        // A topic: every channel filed under a category of that topic, the provider's first, then free ones.
                        liveCategory.startsWith(Topics.PREFIX) -> index.byTopic[liveCategory.removePrefix(Topics.PREFIX)].orEmpty()
                        else -> when (liveCategory) {
                        ALL -> library.groups
                        RECENT -> Recent.pick(library.groups, Recent.all(context)) { g -> g.versions.map { it.channel.url } }
                        // Favourites in the user's own order.
                        FAVOURITES -> library.groups.filter(isFav).sortedBy(favRank)
                        Library.FREE_ALL -> index.free
                        else -> index.byCategory[liveCategory].orEmpty()
                        }
                    }.let { list ->
                        // Every other category: its favourite channels first, in the order set in Favourites, then the rest.
                        if (liveCategory == FAVOURITES || liveCategory == RECENT || liveCategory.startsWith(MyCategories.PREFIX)) list
                        else list.partition(isFav).let { (fav, rest) -> fav.sortedBy(favRank) + rest }
                    }
                }
                // Made only when a channel is chosen: making one for every channel in the category (thousands in All) each
                // time the category changed held the screen up, so the list was slow to follow the categories.
                val playables = remember(shown) { lazy { shown.map { livePlayable(it, library.account, library.serverAheadSec) } } }
                // Come from the player with ◀: the list moves to the channel that was playing, and the remote lands on it.
                LaunchedEffect(shown) {
                    if (!state.jumpLive) return@LaunchedEffect
                    state.jumpLive = false
                    val at = shown.indexOfFirst { "live:" + it.id == state.resumeKey }
                    if (at < 0) return@LaunchedEffect
                    runCatching { state.channelList.scrollToItem((at - 3).coerceAtLeast(0)) }
                    withFrameNanos { }
                    withFrameNanos { }
                    runCatching { resume.requestFocus() }
                }
                val channelsList: @Composable (Modifier) -> Unit = { m ->
                    // Favourites can be put in the user's own order: pick one up, move it, put it down.
                    val sortable = liveCategory == FAVOURITES && shown.size > 1
                    val sorting = sortable && state.sorting
                    BackHandler(enabled = sorting) { state.sorting = false; state.picked = null }
                    // Picking channels to hide: Back stops picking, hiding nothing.
                    val hiding = state.hiding
                    BackHandler(enabled = hiding != null) { state.hiding = null }
                    val hideNow: () -> Unit = {
                        val picked = state.hiding.orEmpty()
                        val ids = library.groups.filter { it.id in picked }.flatMap { g -> g.versions.map { it.channel.id } }
                        HiddenChannels.hide(context, ids)
                        state.hiding = null
                        kueToast(context, "Hidden " + picked.size + (if (picked.size == 1) " channel" else " channels") + ". Settings › Categories › Hidden channels brings them back.")
                    }
                    /** Moves the picked channel to [to] in the list, and keeps that as the order. */
                    val moveTo: (Int) -> Unit = { to ->
                        val from = shown.indexOfFirst { it.id == state.picked }
                        if (from >= 0 && to in shown.indices && to != from) {
                            val list = shown.toMutableList()
                            list.add(to, list.removeAt(from))
                            favourites.putInOrder(list.map { Favourites.key(it.versions[0].channel, login) })
                        }
                    }
                    // Hold OK on a channel: what can be done with it, in a short list.
                    menuChannel?.let { ch ->
                        ChannelMenu(
                            ch, login, favourites, mine, onClose = { menuChannel = null }, onPickToHide = { state.hiding = setOf(ch.id) },
                            // Hold OK on a favourite: Move picks it up straight away, in place of a Sort button at the top of the list.
                            onMove = if (sortable) ({ state.sorting = true; state.picked = ch.id }) else null,
                            // Starred (or taken off): the remote moves on to the channel that was under it, wherever the list now puts it.
                            onFavourite = { focusNext = shown.getOrNull(shown.indexOfFirst { it.id == ch.id } + 1)?.id },
                        )
                    }
                    // The channel the remote should move to next, after starring one.
                    LaunchedEffect(focusNext, shown) {
                        val id = focusNext ?: return@LaunchedEffect
                        val at = shown.indexOfFirst { it.id == id }
                        if (at < 0) { focusNext = null; return@LaunchedEffect }
                        val seen = state.channelList.layoutInfo.visibleItemsInfo.map { it.index }
                        if (at !in seen.drop(1).dropLast(1)) state.channelList.scrollToItem((at - 2).coerceAtLeast(0))
                        withFrameNanos { }
                        withFrameNanos { }
                        runCatching { nextFocus.requestFocus() }
                        focusNext = null
                    }
                    // A channel number typed on the remote's number keys: a moment after the last key, the remote goes to that row.
                    var typed by remember { mutableStateOf("") }
                    var jumpTo by remember { mutableIntStateOf(-1) }
                    val jumpFocus = remember { FocusRequester() }
                    LaunchedEffect(typed) {
                        if (typed.isEmpty()) return@LaunchedEffect
                        delay(1_500)
                        val n = typed.toIntOrNull() ?: 0
                        typed = ""
                        if (n in 1..shown.size) {
                            state.channelList.scrollToItem((n - 3).coerceAtLeast(0))
                            jumpTo = n - 1
                            withFrameNanos { }
                            withFrameNanos { }
                            runCatching { jumpFocus.requestFocus() }
                        } else {
                            kueToast(context, "There is no channel $n in this list. It has ${shown.size}.", long = false)
                        }
                    }
                    Column(m) {
                        Heading(
                            when {
                                typed.isNotEmpty() -> "Channel $typed…"
                                hiding != null -> hiding.size.toString() + " picked. " + (if (phone) "Tap" else "OK on") + " a channel to pick it or not. Back to stop."
                                sorting && state.picked != null -> "Moving. " + if (phone) "Tap where it should go." else "▲ ▼ to move it, OK to put it down."
                                sorting -> (if (phone) "Tap a channel to pick it up." else "OK on a channel to pick it up.") + " Back when done."
                                else -> (if (shown.size == 1) "1 channel" else "${shown.size} channels") + menuHint("channel")
                            },
                        )
                        if (hiding != null) {
                            FocusRow("Hide the " + hiding.size + " picked", hideNow, look = Look.MAIN)
                        }
                        // On one of a topic's sections: a plain button to hide it (as well as holding on the section).
                        if (liveCategory in sectionIds && hiding == null) {
                            val name = library.liveCategories.firstOrNull { it.id == liveCategory }?.name ?: ""
                            FocusRow("Hide the section \"$name\"", { askHide = liveCategory }, look = Look.OTHER, below = "Takes all its channels out of Live TV. Settings › Categories brings it back")
                        }
                        // Just hidden: one press brings it back.
                        justHidden?.let { (id, name) ->
                            if (hiding == null && id in Choices.hidden(context, "live")) FocusRow(
                                "Bring back \"$name\"", {
                                    Choices.hidden(context, "live", Choices.hidden(context, "live") - id)
                                    justHidden = null
                                    Report.note("Lists", "section brought back: $name")
                                },
                                look = Look.MAIN, below = "Hidden just now",
                            )
                        }
                        // A new category starts its list afresh: ▶ from the categories lands on its first channel, not on
                        // the place the remote was in the last list (Kevin, 22 November 2026).
                        androidx.compose.runtime.key(liveCategory) {
                        LazyColumn(
                            Modifier.fillMaxSize().focusRestorer().onPreviewKeyEvent { e ->
                                // The number keys: a channel by its place in the list.
                                val digit = digitOf(e.nativeKeyEvent.keyCode)
                                if (digit >= 0 && !sorting) {
                                    if (e.type == KeyEventType.KeyDown && typed.length < 4) typed += digit
                                    return@onPreviewKeyEvent true
                                }
                                // A picked-up channel moves with ▲ ▼, and the remote stays on it.
                                if (!sorting || state.picked == null) return@onPreviewKeyEvent false
                                if (e.key != Key.DirectionUp && e.key != Key.DirectionDown) return@onPreviewKeyEvent false
                                if (e.type == KeyEventType.KeyDown) {
                                    val from = shown.indexOfFirst { it.id == state.picked }
                                    val to = from + if (e.key == Key.DirectionUp) -1 else 1
                                    moveTo(to)
                                    if (to in shown.indices && state.channelList.layoutInfo.visibleItemsInfo.let { v -> v.firstOrNull()?.index ?: 0 >= to || (v.lastOrNull()?.index ?: 0) <= to }) {
                                        scope.launch { state.channelList.scrollToItem((to - 2).coerceAtLeast(0)) }
                                    }
                                }
                                true
                            },
                            state = state.channelList,
                        ) {
                            itemsIndexed(shown, key = { _, c -> c.id }) { i, channel ->
                                val key = "live:" + channel.id
                                val favKeys = channel.versions.map { Favourites.key(it.channel, login) }
                                val isPicked = sorting && state.picked == channel.id
                                val toHide = hiding != null && channel.id in hiding
                                FocusRow(
                                    (if (hiding != null) (if (toHide) "☑ " else "☐ ") else if (isPicked) "↕ " else if (favKeys.any { it in favs }) "★ " else "") + channel.name,
                                    {
                                        when {
                                            hiding != null -> state.hiding = if (toHide) hiding - channel.id else hiding + channel.id
                                            !sorting -> onPlay(playables.value, i, true, key)
                                            state.picked == null -> state.picked = channel.id
                                            // Put down: moving is over.
                                            state.picked == channel.id -> { state.picked = null; state.sorting = false }
                                            // Phone: tapping another channel puts the picked one there.
                                            else -> { moveTo(i); state.picked = null; state.sorting = false }
                                        }
                                    },
                                    (if (key == resumeKey) Modifier.focusRequester(resume) else Modifier).then(if (i == jumpTo) Modifier.focusRequester(jumpFocus) else Modifier)
                                        .then(if (channel.id == focusNext) Modifier.focusRequester(nextFocus) else Modifier),
                                    chosen = isPicked || toHide,
                                    onFocus = { state.liveOn = channel },
                                    onHold = if (sorting || hiding != null) null else ({ menuChannel = channel }),
                                    leading = { Logo(channel.logo) },
                                    below = nowLine(library.account, channel.versions[channel.start].channel.id, channel.name),
                                    playing = LastLive.item.let { l -> l != null && (channel.versions.any { it.channel.url == l.url } || channel.name == l.name) },
                                )
                            }
                        }
                        }
                    }
                }
                // Aerial TV: the aerial's own channels in place of the provider's.
                val list: @Composable (Modifier) -> Unit = { m ->
                    if (liveCategory == AERIAL) AerialChannels(m, library, resume, resumeKey, onFocus = { state.liveOn = it }, onPlayed = { state.resumeKey = it })
                    else channelsList(m)
                }
                if (phone) {
                    list(fill())
                } else {
                    // TV: the list takes the left half; the channel the remote is on plays top right, what is on it below.
                    Row(fill(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        list(Modifier.weight(1f).fillMaxHeight())
                        // With the remote off the list (in the categories), the details are of the channel playing.
                        val playingGroup = remember(LastLive.item, library) { LastLive.item?.let { l -> library.groups.firstOrNull { g -> g.versions.any { it.channel.url == l.url } } ?: library.groups.firstOrNull { it.name == l.name } } }
                        LivePreview(state.liveOn ?: playingGroup, library.account, Modifier.width(SIDE_WIDTH).fillMaxHeight())
                    }
                }
            }
            Section.FILMS -> {
                // A film's own page fills the width; the categories come back with it closed.
                val openFilm = state.openFilm
                if (openFilm == null) Categories(
                    library.filmCategories + filmCatalogues.map(catCategory), filmCategory, state.filmCategoryList,
                    search = "Search movies" to { state.query = ""; state.searchKind = "Movies"; section = Section.SEARCH },
                ) {
                    if (it != state.filmCategory) {
                        state.filmCategory = it
                        scope.launch { state.filmGrid.scrollToItem(0) }
                    }
                }
                val filmCatalogue = filmCatalogues.firstOrNull { it.key == filmCategory }
                if (openFilm == null && filmCatalogue != null) CatalogueGrid(filmCatalogue, state, resume, { item, key ->
                    // A film from a catalogue opens its own page too.
                    state.resumeKey = key
                    state.openFilmCat = item
                    state.openFilm = Film(Catalogue.PREFIX + item.id, item.name, item.poster, filmCatalogue.key, "", rating = ratingOf(item.about.rating))
                }, fill())
                else {
                val sort = remember(Listing.changes) { Listing.sort(context) }
                val hideWatched = remember(Listing.changes) { Listing.hideWatched(context) }
                val watchedNow = Watched.changes
                val shown = remember(library, filmCategory, if (filmCategory == FAVOURITES) favs else null, sort, hideWatched, if (hideWatched) watchedNow else 0) {
                    val inCategory = when (filmCategory) {
                        ALL -> library.films
                        FAVOURITES -> library.films.filter { Favourites.key(it, login) in favs }
                        else -> library.films.filter { it.categoryId == filmCategory }
                    }
                    Listing.sorted(if (hideWatched) inCategory.filter { !Watched.isWatched(context, it.url) } else inCategory, sort, { it.name }, { it.added }, { it.rating }, { it.year })
                }
                // Hold OK on a film: a short list of what can be done with it.
                var menuFilm by remember { mutableStateOf<Film?>(null) }
                // Cast and director: whose films to list (with true for a director), and the lists once found.
                var peopleOf by remember { mutableStateOf<Film?>(null) }
                LaunchedEffect(peopleOf) {
                    val film = peopleOf ?: return@LaunchedEffect
                    kueToast(context, "Asking the movie index who is in it…", long = false)
                    val found = withContext(Dispatchers.IO) { runCatching { AddOns.people("movie", film.name) }.getOrNull() }
                    peopleOf = null
                    if (found == null) { kueToast(context, "The movie index doesn't know who is in " + film.name + "."); return@LaunchedEffect }
                    // On their own sheet, with photos (Kevin, 18 December 2026: the pop-up list was out of spec).
                    state.castSheet = film.name to found
                }
                menuFilm?.let { film ->
                    val favKey = Favourites.key(film, login)
                    TitleMenu(
                        film.name,
                        favourite = favKey in favs,
                        watched = Watched.isWatched(context, film.url),
                        trailer = state.filmAbout[film.id]?.trailer,
                        askTrailer = library.account?.let { account -> suspend { Provider.filmAbout(account, film.id).also { state.filmAbout[film.id] = it }.trailer } },
                        playUrl = film.url,
                        onPlay = { onPlay(listOf(Playable(film.name, film.url, find = finder("movie", film.name, null, null), poster = film.poster)), 0, false, "film:" + film.id) },
                        onFavourite = { favourites.toggle(favKey) },
                        onWatched = { Watched.set(context, film.url, !Watched.isWatched(context, film.url)) },
                        onClose = { menuFilm = null },
                        onPeople = { peopleOf = film },
                    )
                }
                if (openFilm != null) {
                    val cat = state.openFilmCat
                    val playIt = {
                        if (cat != null) playCat(cat, "film:" + openFilm.id)
                        else onPlay(listOf(Playable(openFilm.name, openFilm.url, find = finder("movie", openFilm.name, null, null), poster = openFilm.poster)), 0, false, "film:" + openFilm.id)
                    }
                    // Like it: the provider's films in the same category, the most like it first by rating.
                    val alike = remember(openFilm.id, library) {
                        library.films.filter { it.categoryId == openFilm.categoryId && it.id != openFilm.id }.sortedByDescending { it.rating }.take(24)
                    }
                    // A fresh page for each film (Kevin, 18 December 2026: The Mark of Zorro, opened from "More like this",
                    // showed The Phoenician Scheme's year, plot and picture). produceState doesn't start again from its
                    // first value when its keys change; it kept the film before's, and with it already filled in, never
                    // asked for the new one's.
                    key(openFilm.id) { FilmPage(
                        openFilm, cat?.about ?: state.filmAbout[openFilm.id], library.account, state,
                        favourite = Favourites.key(openFilm, login) in favs,
                        alike = alike,
                        onPlay = playIt,
                        onFavourite = { favourites.toggle(Favourites.key(openFilm, login)) },
                        onPeople = { peopleOf = openFilm },
                        places = state.filmPlaces?.takeIf { it.first == openFilm.id }?.second.orEmpty(),
                        onOpen = { other -> state.openFilmCat = null; state.openFilm = other },
                        modifier = fill(),
                    ) }
                } else Column(fill()) {
                    LaunchedEffect(Unit) {
                        if (!state.filmJustClosed) return@LaunchedEffect
                        state.filmJustClosed = false
                        withFrameNanos { }
                        withFrameNanos { }
                        runCatching { resume.requestFocus() }
                    }
                    Heading((if (shown.size == 1) "1 movie" else "${shown.size} movies") + menuHint("film"))
                    ListingChips(watchedToo = true)
                    // Until the remote is on a film in this list, the first one is told about, so the box is never empty.
                    val onFilm = remember(shown, state.onFilm) { state.onFilm?.takeIf { f -> shown.any { it.id == f.id } } ?: shown.firstOrNull() }
                    val account = library.account
                    if (!phone) {
                        // What the film the remote is on is about, asked for once it has been stayed on for a moment.
                        val about by keyedState(onFilm?.id, { onFilm?.let { state.filmAbout[it.id] } }) {
                            if (value != null || onFilm == null || account == null) return@keyedState
                            delay(600)
                            value = withContext(Dispatchers.IO) { runCatching { Provider.filmAbout(account, onFilm.id) }.getOrDefault(About()) }.also { state.filmAbout[onFilm.id] = it }
                        }
                        StripWithTv { AboutStrip(onFilm?.name, about, onFilm?.poster.orEmpty(), onFilm?.let { f -> if (f.id.startsWith(Catalogue.PREFIX)) "movie" to f.id.removePrefix(Catalogue.PREFIX) else null }) }
                    }
                    val filmRowTop = rowToTop(state.filmGrid)
                    RowsToTop { LazyVerticalGrid(
                        columns = if (LocalPhone.current) GridCells.Adaptive(104.dp) else GridCells.Fixed(5),
                        state = state.filmGrid,
                        modifier = Modifier.fillMaxSize().focusRestorer(),
                        contentPadding = PaddingValues(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        itemsIndexed(shown, key = { _, f -> f.id }) { i, film ->
                            val key = "film:" + film.id
                            val favKey = Favourites.key(film, login)
                            Poster(
                                film.name, film.poster,
                                // OK opens the film's own page; Play is there (Kevin, 25 November 2026).
                                { state.resumeKey = key; state.openFilmCat = null; state.openFilm = film },
                                if (key == resumeKey) Modifier.focusRequester(resume) else Modifier,
                                favourite = favKey in favs,
                                onHold = { menuFilm = film },
                                onFocus = { state.onFilm = film; filmRowTop(i) },
                                rating = film.rating,
                                lookup = "movie",
                                watched = watchedNow >= 0 && Watched.isWatched(context, film.url),
                                progress = Positions.changes.let { Positions.progress(context, film.url) },
                            )
                        }
                    } }
                }
            }
            }
            Section.SERIES -> SeriesPane(library, state, favourites, resume, finder, onPlay, showCatalogues, catCategory)
            Section.GUIDE -> ChannelGuide(library, false, state.guide, state, favs, resume, onPlay, favourites)
            Section.CATCHUP -> ChannelGuide(library, true, state.catchUp, state, favs, resume, onPlay, favourites)
            Section.SEARCH -> SearchPane(library, state, resume, finder, onPlay, playCat, favourites) { show ->
                state.openShow = show
                section = Section.SERIES
            }
            Section.RECORDINGS -> RecordingsPane(state, resume, onPlay)
            Section.APPS -> TvAppsPane()
            Section.SETTINGS -> androidx.compose.runtime.CompositionLocalProvider(LocalSettingIcons provides true) {
                // Settings is split into parts. The first page lists the parts; OK opens one; Back returns to the list.
                val page = state.settingsPage
                val pageFirst = remember { FocusRequester() }
                val backTo = remember { FocusRequester() }
                val leftFrom = remember { arrayOfNulls<String>(1) }
                LaunchedEffect(page) {
                    if (phone) return@LaunchedEffect
                    withFrameNanos { }
                    withFrameNanos { }
                    if (page != null) runCatching { pageFirst.requestFocus() } else if (leftFrom[0] != null) runCatching { backTo.requestFocus() }
                }
                val close: () -> Unit = {
                    leftFrom[0] = state.settingsPage
                    state.settingsPage = null
                }
                BackHandler(enabled = page != null) { close() }
                val drive = remember(Recordings.changes) { Recordings.drive(context) }
                val notWorking = Health.results.count { it.state == Check.DEAD }
                val freeCount = remember(FreeStore.changes) { FreeStore.all(context).size }
                val paired = remember(Sync.changes) { Sync.key(context).isNotEmpty() }
                val savedProviders = remember(Providers.changes) { Providers.all(context) }
                val profile = remember(Profiles.changes) { Profiles.current(context) }
                // Settings in nine parts, the most used first (Kevin, 23 November 2026: it had grown to twelve, out of order).
                val parts = listOf(
                    "Watching" to "Subtitles, pause and rewind, sound and picture, text size",
                    "Your channels" to "Provider details" + (if (savedProviders.size > 1) " (" + savedProviders.size + " saved)" else "") + ", favourites, categories, free channel lists ($freeCount), TV guide",
                    "Movies and series" to "Add-ons (" + addOns.size + "), accounts",
                    *(if (phone) emptyArray() else arrayOf("This TV" to "Aerial TV, quick settings, the TV's own settings, storage, apps")),
                    "Look and feel" to UiLang.name(UiLang.code) + " · " + Looks.schemes[Looks.scheme].name + " · " + Looks.themes[Looks.theme] + " · " + Looks.accents[Looks.accent] + if (Looks.glass > 0) " · Glass look" else "",
                    "Your things" to "History, profiles · using " + profile.name + if (profile.kids) " (kids)" else "",
                    "Backup and sync" to "Google Drive: " + (when { !drive.isSetUp -> "not set up"; drive.signedIn -> "signed in"; else -> "not signed in" }) + " · Devices sync, keep in step: " + if (paired) "on" else "off",
                    "VPN" to remember(Vpn.changes, Vpn.level) { vpnLine(context) },
                    "Help and about" to "Health check" + (if (notWorking == 0) "" else ": $notWorking not working") + ", report, updates · version " + BuildConfig.VERSION_NAME,
                )
                Column(
                    // The rows can run past the bottom of a TV screen, so the list scrolls as the remote moves down it.
                    fill().verticalScroll(rememberScrollState()),
                    // A gap between the cards and rows on the TV too, as in KueSounds and KueVault (25 November 2026).
                    verticalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 6.dp),
                ) {
                    if (page == null) {
                        Heading("Settings")
                        // On the phone: the TV to standby, over the Wi-Fi (Kevin, 23 November 2026).
                        if (phone) {
                            var asleep by remember { mutableStateOf(false) }
                            FocusRow(if (asleep) "Finding the TV…" else "Put the TV to sleep", {
                                if (!asleep) {
                                    asleep = true
                                    scope.launch {
                                        val said = withContext(Dispatchers.IO) { TvRemote.sleepFromPhone(context) }
                                        asleep = false
                                        kueToast(context, said)
                                    }
                                }
                            }, look = Look.OTHER, below = "The TV with KueTV on this Wi-Fi goes to standby")
                            // Voice search for the TV (Kevin, 16 December 2026): said here, searched there.
                            val searchTv = rememberVoice { words ->
                                scope.launch { kueToast(context, withContext(Dispatchers.IO) { TvRemote.searchFromPhone(context, words) }) }
                            }
                            if (searchTv != null) FocusRow("Search the TV by voice", searchTv, look = Look.OTHER,
                                below = "Say a channel, film or series: the TV opens Search with it")
                            // The TV opening KueTV when it comes on (Kevin, 13 December 2026), switched on from here. The steps are
                            // shown in place, so whoever does it knows what to do (Kevin: "Needs to say to do that").
                            var guide by remember { mutableStateOf(false) }
                            var starting by remember { mutableStateOf("") }
                            var outcome by remember { mutableStateOf("") }
                            FocusRow("Make the TV open KueTV", { guide = !guide }, look = Look.OTHER,
                                below = "When the TV comes on, and on its Home button. Once for each TV")
                            if (guide) {
                                for (line in TvStart.stepsOnPhone) Note(line)
                                FocusRow(starting.ifEmpty { "Start" }, {
                                    if (starting.isEmpty()) {
                                        starting = "Finding the TV…"
                                        outcome = ""
                                        scope.launch {
                                            outcome = withContext(Dispatchers.IO) { TvStart.fromPhone(context) { step -> scope.launch { starting = step } } }
                                            starting = ""
                                        }
                                    }
                                }, look = Look.MAIN)
                                if (outcome.isNotEmpty()) Note(outcome)
                            }
                        } else {
                            // On the TV: whether it opens KueTV when it comes on, and the steps to switch it on, in place.
                            var homeOn by remember { mutableStateOf(Launcher.isHome(context)) }
                            var guide by remember { mutableStateOf(false) }
                            // Looked at again while the steps are open: it turns on as soon as the phone has done it.
                            if (guide && !homeOn) LaunchedEffect(Unit) { while (!homeOn) { kotlinx.coroutines.delay(2_000); homeOn = Launcher.isHome(context) } }
                            FocusRow(if (homeOn) "Opens with the TV: on" else "Opens with the TV: off", { if (!homeOn) guide = !guide }, look = Look.OTHER,
                                below = if (homeOn) "KueTV opens when the TV comes on and on the Home button" else "Press OK for the steps")
                            if (guide && !homeOn) {
                                for (line in TvStart.stepsOnTv(isFire(context))) Note(line)
                                FocusRow("Open Developer options", {
                                    if (!Launcher.openTvSettings(context, developer = true)) kueToast(context, TvStart.revealDeveloper(isFire(context)))
                                }, look = Look.OTHER)
                                // Switched on from the TV itself (Kevin, 17 December 2026: it sent him to the phone).
                                var switching by remember { mutableStateOf("") }
                                var switched by remember { mutableStateOf("") }
                                val tvScope = rememberCoroutineScope()
                                FocusRow(switching.ifEmpty { "Switch on" }, {
                                    if (switching.isEmpty()) {
                                        switching = "Asking the TV…"
                                        switched = ""
                                        tvScope.launch {
                                            switched = withContext(Dispatchers.IO) { TvStart.onTv(context) { step -> tvScope.launch { switching = step } } }
                                            switching = ""
                                            homeOn = Launcher.isHome(context)
                                        }
                                    }
                                }, look = Look.MAIN)
                                if (switched.isNotEmpty()) Note(switched)
                                Note("Or from your phone: KueTV › Settings › Make the TV open KueTV › Start.")
                            }
                            // KueTV as the TV's own home screen: the TV opens it whenever it starts, with nothing of KueTV's
                            // needing to run first (Kevin, 18 December 2026). Any Android TV or Google TV; not Fire TV.
                            if (!isFire(context)) TvHomeRows(context, "127.0.0.1")
                        }
                        // Search all settings (Kevin, 25 November 2026): type a word, and every setting it is in is listed with
                        // where it lives; OK goes straight there, with its section open.
                        var settingsQuery by remember { mutableStateOf<String?>(null) }
                        val typedQuery = settingsQuery
                        if (typedQuery == null) {
                            FocusRow("Search all settings", { settingsQuery = "" }, look = Look.OTHER, drawn = KueSettings.Icons.SEARCH, below = "Type a word: subtitles, guide, backup…")
                        } else {
                            Field("Search all settings", typedQuery) { settingsQuery = it }
                            val hits = remember(typedQuery) { SettingsIndex.find(typedQuery) }
                            if (typedQuery.isNotBlank() && hits.isEmpty()) Note("No setting has that word in it.")
                            for (e in hits) {
                                FocusRow(e.label, {
                                    settingsQuery = null
                                    when {
                                        e.page == "VPN" -> Vpn.screenOpen = true
                                        e.page.isEmpty() -> {
                                            state.settingsGroup = e.fold.orEmpty()
                                            if (e.label.startsWith("What leaves")) ("|What leaves this " + if (phone) "phone" else "TV").let { if (!Folds.isOpen(it)) Folds.flip(it) }
                                        }
                                        else -> {
                                            if (e.fold != null) (e.page + "|" + e.fold).let { if (it !in state.settingsFolds) state.settingsFolds.add(it) }
                                            leftFrom[0] = null
                                            state.settingsPage = e.page
                                        }
                                    }
                                }, look = Look.OTHER, below = "Settings › " + e.trail.ifBlank { e.label })
                            }
                            FocusRow("Close the search", { settingsQuery = null }, look = Look.OTHER)
                        }
                        // THE EIGHT KUE GROUPS (Kevin, 24 November 2026): the same order and drawn icons in every Kue app
                        // (KueSettings). KueTV's own parts sit in the KueTV group, which is open every time Settings opens,
                        // so the most used are still first. A group holding one part opens that part straight away.
                        val summaryOf = parts.toMap()
                        val part: @Composable (String, Modifier) -> Unit = { name, extra ->
                            summaryOf[name]?.let { summary ->
                                FocusRow(
                                    // The VPN has a page of its own, opened straight away.
                                    name, { if (name == "VPN") Vpn.screenOpen = true else { leftFrom[0] = null; state.settingsPage = name } },
                                    (if (name == leftFrom[0]) Modifier.focusRequester(backTo) else Modifier).then(extra),
                                    look = Look.OTHER, below = summary, bold = true, arrow = false, fill = Looks.faint2,
                                )
                            }
                        }
                        val inGroup = Modifier
                        // Each group a card, as in KueSounds and KueVault (Kevin, 25 November 2026): its icon in a box, its name
                        // in bold over how it is set, an arrow at the end. Open, its rows sit inside the same card.
                        val groupRow: @Composable (String, String, String, String?, (@Composable () -> Unit)?) -> Unit = { title, lines, summary, opens, inside ->
                            val isOpen = state.settingsGroup == title
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel)) {
                                FocusRow(
                                    title, {
                                        if (opens != null) { leftFrom[0] = null; state.settingsPage = opens }
                                        else state.settingsGroup = if (isOpen) "" else title
                                    },
                                    if (opens != null && opens == leftFrom[0]) Modifier.focusRequester(backTo) else Modifier,
                                    look = Look.OTHER, below = summary, drawn = lines, boxed = true, bold = true,
                                    arrow = if (opens != null) false else isOpen,
                                )
                                if (isOpen && inside != null) Column(
                                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 6.dp),
                                ) { inside() }
                            }
                        }
                        // 1. Account
                        groupRow("Account", KueSettings.Icons.ACCOUNT, summaryOf["Your things"].orEmpty(), "Your things", null)
                        // 2. KueTV
                        groupRow("KueTV", KueSettings.Icons.APP, "Watching, your channels, movies and series" + (if (phone) "" else ", this TV") + ", VPN", null) {
                            for (name in listOf("Watching", "Your channels", "Movies and series", "This TV", "VPN")) part(name, inGroup)
                        }
                        // 3. Look and feel
                        groupRow("Look and feel", KueSettings.Icons.LOOK, summaryOf["Look and feel"].orEmpty(), "Look and feel", null)
                        // 4. Notifications: the programme reminders set in the TV guide
                        val reminders = remember(Reminders.changes) { Reminders.all(context) }
                        groupRow("Notifications", KueSettings.Icons.NOTICES, if (reminders.isEmpty()) "No programme reminders set" else "Programme reminders: " + reminders.size, null) {
                            if (reminders.isEmpty()) Note("None set. In the TV guide, OK on a later programme sets a reminder.")
                            val clock = java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.UK)
                            for (r in reminders) {
                                FocusRow(
                                    r.title, {}, look = Look.OTHER, fill = Looks.faint2, below = r.channel + " · " + clock.format(java.util.Date(r.startMs)) + (if (phone) " · press and hold to take it off" else " · hold OK to take it off"),
                                    onHold = { Reminders.remove(context, r) },
                                )
                            }
                        }
                        // 5. Backup and sync
                        groupRow("Backup and sync", KueSettings.Icons.BACKUP, summaryOf["Backup and sync"].orEmpty(), "Backup and sync", null)
                        // 6. Privacy and storage
                        groupRow("Privacy and storage", KueSettings.Icons.PRIVACY, "What leaves this " + (if (phone) "phone" else "TV") + ", permissions", null) {
                            Fold("|What leaves this " + (if (phone) "phone" else "TV"), "What leaves this " + (if (phone) "phone" else "TV")) {
                            Note(
                                "KueTV talks only to what you see in it: your TV provider, the add-ons, free channel lists and guides you choose, " +
                                    "movie and TV listings, the weather for your rough area, the VPN when it is on, Google Drive for your backup and " +
                                    "recordings, and GitHub for updates. There is no KueTV server.",
                            )
                            }
                            FocusRow("Permissions", { KueSettings.openPermissions(context) }, look = Look.OTHER, bold = true, arrow = false, fill = Looks.faint2, below = "KueTV's page in the " + (if (phone) "phone's" else "TV's") + " own settings")
                            if (!phone) FocusRow("Storage", { leftFrom[0] = null; state.settingsPage = "This TV" }, look = Look.OTHER, bold = true, arrow = false, fill = Looks.faint2, below = "In This TV, with the TV's space and apps")
                        }
                        // 7. Your Kue apps
                        groupRow("Your Kue apps", KueSettings.Icons.KUE, "KueSounds, KueVault", null) {
                            for (app in KueSettings.apps.filter { it.pkg != context.packageName }) {
                                val launch = context.packageManager.getLeanbackLaunchIntentForPackage(app.pkg) ?: context.packageManager.getLaunchIntentForPackage(app.pkg)
                                FocusRow(
                                    app.name, {
                                        val opened = runCatching {
                                            context.startActivity((launch ?: android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(app.download))).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }.isSuccess
                                        if (!opened) kueToast(context, "Get " + app.name + " from " + app.download)
                                    },
                                    look = Look.OTHER, drawn = KueSettings.Icons.APP, boxed = true, bold = true, arrow = false, fill = Looks.faint2, below = if (launch != null) "On this " + (if (phone) "phone" else "TV") + " · OK to open" else "Not on this " + (if (phone) "phone" else "TV") + " · OK to get it",
                                )
                            }
                        }
                        // 8. Help and about
                        groupRow("Help and about", KueSettings.Icons.HELP, summaryOf["Help and about"].orEmpty(), "Help and about", null)
                    } else {
                    Heading("Settings › $page")
                    // The remote lands on the page's first row.
                    var given = false
                    val first: () -> Modifier = { if (given) Modifier else { given = true; Modifier.focusRequester(pageFirst) } }
                    val sub: @Composable (String) -> Unit = { Box(Modifier.padding(top = 14.dp)) { Heading(it) } }
                    // Each part's sections fold away (Kevin, 25 November 2026: too much scrolling): OK on a section's name
                    // opens it in place, OK again closes it. A section opened from Search all settings is open already.
                    val fold: @Composable (String, @Composable () -> Unit) -> Unit = { title, content -> Fold(page + "|" + title, title, first(), content = content) }
                    when (page) {
                        "Your things" -> YourThingsPage(fold) { e ->
                            when (e.kind) {
                                History.LIVE -> {
                                    val group = library.groups.firstOrNull { g -> g.versions.any { it.channel.url == e.key } }
                                    if (group != null) onPlay(listOf(livePlayable(group, library.account, library.serverAheadSec)), 0, true, "history:" + e.key)
                                    else kueToast(context, "That channel isn't in your provider's list any more.")
                                }
                                History.FILM -> carryOn(Positions.Watching(e.key, e.name, e.poster, 0, 0, e.atMs))
                                else -> onPlay(listOf(Playable(e.name, e.key)), 0, false, "history:" + e.key)
                            }
                        }
                        "Your channels" -> {
                            // Other providers used before: OK switches the whole app to one.
                            val inUse = library.account ?: AccountStore.load(context)
                            if (savedProviders.size > 1) {
                                fold("Switch provider") {
                                    for (a in savedProviders) {
                                        val using = a == inUse
                                        FocusRow(
                                            (if (using) "● " else "") + Providers.label(a), { if (!using) extras.switchProvider(a) },
                                            look = Look.OTHER, below = if (using) "In use" else "OK to switch to this one · hold OK to take it off the list",
                                            onHold = if (using) null else ({ Providers.remove(context, a) }),
                                        )
                                    }
                                }
                                fold("Also in your lists") {
                                    for (a in savedProviders) {
                                        if (a == inUse) continue
                                        val on = remember(Combined.changes) { Combined.isOn(context, a) }
                                        FocusRow(
                                            Providers.label(a) + ": " + if (on) "on" else "off", { Combined.setOn(context, a, !on) },
                                            look = Look.OTHER, below = "Its channels, movies and series shown with these ones · OK to change",
                                        )
                                    }
                                }
                            }
                            fold("This provider") {
                            FocusRow("Change provider details", onEdit, look = Look.OTHER)
                            FocusRow("Add another provider", extras.addProvider, look = Look.OTHER, below = "The one in use is kept, to switch back to")
                            FocusRow("Reload channels and movies", onReload, look = Look.OTHER, below = "Fetches everything afresh from your provider")
                            if (inUse?.isLogin == true) {
                                var askAgain by remember { mutableIntStateOf(0) }
                                val plan by produceState<Provider.Subscription?>(null, inUse, askAgain) {
                                    value = withContext(Dispatchers.IO) { runCatching { Provider.subscription(inUse) }.getOrNull() }
                                }
                                FocusRow(
                                    "Subscription: " + (plan?.words(System.currentTimeMillis()) ?: "asking your provider…"), { askAgain++ }, look = Look.OTHER,
                                    below = "What your provider says about this account · OK to ask again",
                                )
                            }
                            val dns = remember(Choices.changes) { KueDns.chosen }
                            FocusRow(
                                "DNS server: " + KueDns.names[dns], { KueDns.set(context, (dns + 1) % KueDns.names.size) }, look = Look.OTHER,
                                below = "If your internet blocks your provider, try another · OK to change",
                            )
                            }
                            fold("Channel names and categories") {
                            // Tidy names: the same words taken off the front, middle or end of every channel's name at once.
                            var tidyWords by remember { mutableStateOf<String?>(null) }
                            val tidyTyped = tidyWords
                            val renamesNow = remember(Renames.changes) { Renames.all(context) }
                            if (tidyTyped == null) {
                                FocusRow(
                                    "Tidy channel names", { tidyWords = "" }, look = Look.OTHER,
                                    below = "Take the same words off every name at once, such as \"UK |\"" + if (renamesNow.isEmpty()) "" else " · " + renamesNow.size + " renamed now",
                                )
                            } else {
                                val cut = tidyTyped.trim()
                                val hits = remember(cut, library, renamesNow) {
                                    if (cut.isEmpty()) emptyList()
                                    else library.channels.mapNotNull { c ->
                                        val now = renamesNow[c.id] ?: c.name
                                        if (!now.contains(cut, ignoreCase = true)) null
                                        else c.id to now.replace(cut, " ", ignoreCase = true).replace(Regex("\\s+"), " ").trim()
                                    }.filter { it.second.isNotEmpty() }
                                }
                                Field("Words to take off every channel name", tidyTyped) { tidyWords = it }
                                FocusRow(
                                    if (hits.isEmpty()) "Type the words to take off" else "Take them off " + hits.size + " channel" + (if (hits.size == 1) "" else "s"), {
                                        if (hits.isNotEmpty()) {
                                            for ((id, name) in hits) Renames.set(context, listOf(id), name)
                                            kueToast(context, "Tidied " + hits.size + " channel names.")
                                            tidyWords = null
                                        }
                                    }, look = Look.MAIN,
                                    below = hits.firstOrNull()?.let { "For example: " + it.second } ?: "",
                                )
                                if (renamesNow.isNotEmpty()) FocusRow("Put back all your provider's names", {
                                    Renames.set(context, renamesNow.keys.toList(), "")
                                    kueToast(context, "Your provider's names are back.")
                                    tidyWords = null
                                }, look = Look.OTHER)
                                FocusRow("Cancel", { tidyWords = null }, look = Look.OTHER)
                            }
                            val hiddenCount = remember(Choices.changes) { listOf("live", "film", "show").sumOf { Choices.hidden(context, it).size } }
                            FocusRow("Categories: show, hide and order" + if (hiddenCount == 0) "" else " ($hiddenCount hidden)", onCategories, look = Look.OTHER)
                            }
                            fold("Free channels") {
                                FocusRow("Free channel lists ($freeCount)", onFree, look = Look.OTHER, below = "Free channels, tried when your provider's won't play")
                            }
                            fold("TV guide") {
                                val offset = remember(Choices.changes) { GuideOffset.minutes(context) }
                                FocusRow(
                                    "Guide times: " + GuideOffset.words(offset), {
                                        val i = GuideOffset.choices.indexOf(offset)
                                        GuideOffset.set(context, GuideOffset.choices[(i + 1) % GuideOffset.choices.size])
                                    }, look = Look.OTHER, below = "For a guide that is out by an hour or more · OK to change",
                                )
                                // Which device records (Kevin, 21 December 2026): the TV unless chosen otherwise.
                                val recordOn = remember(Choices.changes) { RecordOn.choice(context) }
                                val kind = remember { RecordOn.kind(context) }
                                FocusRow(
                                    "Record on: " + RecordOn.choiceWords(recordOn, kind), {
                                        val i = RecordOn.choices.indexOf(recordOn).coerceAtLeast(0)
                                        RecordOn.set(context, RecordOn.choices[(i + 1) % RecordOn.choices.size])
                                    }, look = Look.OTHER,
                                    below = "What you set to record here, and series set to record. With the phone and TV paired, they pass it on to each other when both have KueTV open on the same Wi-Fi · OK to change",
                                )
                                // The cloud recorder's link, pasted once (on the phone); kept in step with the TV.
                                // Kept as soon as a whole link is pasted or typed, so it never hangs on the keyboard's tick.
                                var cloudLink by remember(CloudRecorder.changes) { mutableStateOf(CloudRecorder.link(context)) }
                                val keepCloud: () -> Unit = {
                                    if (CloudRecorder.setLink(context, cloudLink)) kueToast(context, if (cloudLink.isBlank()) "Cloud recorder taken off." else "Cloud recorder set.")
                                    else kueToast(context, "That isn't a cloud recorder link. It looks like http://1.2.3.4:8090/?key=…")
                                }
                                Field("Cloud recorder link", cloudLink, onDone = keepCloud) { typed ->
                                    cloudLink = typed
                                    val got = CloudRecorder.parse(typed.trim())
                                    if (got != null && (got.first != CloudRecorder.address(context) || got.second != CloudRecorder.key(context))) {
                                        CloudRecorder.set(context, got.first, got.second)
                                        kueToast(context, "Cloud recorder set.")
                                    }
                                }
                                if (CloudRecorder.isSet(context)) {
                                    var asked by remember { mutableIntStateOf(0) }
                                    val answer by produceState<String?>(null, CloudRecorder.changes, asked) {
                                        value = null
                                        value = withContext(Dispatchers.IO) {
                                            runCatching { CloudRecorder.status(context) }.fold(
                                                { "Cloud recorder answered · %.0f GB free · %d set to record".format(it.freeGb, it.plans) },
                                                { "Cloud recorder didn't answer · it can take 10 minutes after it is made · OK to ask again" },
                                            )
                                        }
                                    }
                                    FocusRow(answer ?: "Asking the cloud recorder…", { asked++ }, look = Look.OTHER,
                                        below = if (recordOn != RecordOn.CLOUD) "Record on is not set to the cloud recorder yet" else null)
                                }
                            }
                            fold("Free TV guides") {
                                val guidesNow = FreeGuides.changes
                                for (g in FreeGuides.all(context)) {
                                    val on = guidesNow >= 0 && FreeGuides.isOn(context, g.id)
                                    val added = g.id.startsWith("own-")
                                    FocusRow(
                                        g.name + ": " + if (on) "on" else "off", { FreeGuides.setOn(context, g.id, !on) }, look = Look.OTHER,
                                        onHold = if (added) ({ FreeGuides.removeOwn(context, g.id); kueToast(context, g.name + " taken out.") }) else null,
                                        below = if (added) g.url + if (phone) " · press and hold to take it out" else " · hold OK to take it out" else null,
                                    )
                                }
                                var guideAddress by remember { mutableStateOf<String?>(null) }
                                val typedAddress = guideAddress
                                if (typedAddress == null) {
                                    FocusRow("Add a guide by its web address", { guideAddress = "" }, look = Look.OTHER, below = "Any XMLTV guide, plain or .gz")
                                } else {
                                    Field("The guide's web address", typedAddress, onDone = null) { guideAddress = it }
                                    FocusRow("Add this guide", {
                                        if (typedAddress.isNotBlank()) {
                                            val made = FreeGuides.addOwn(context, typedAddress)
                                            kueToast(context, made.name + " added. Its programmes follow in a minute or so.")
                                        }
                                        guideAddress = null
                                    }, look = Look.MAIN)
                                    FocusRow("Cancel", { guideAddress = null }, look = Look.OTHER)
                                }
                                Note(
                                    "Used for channels your provider has no guide for, and for free channels. " +
                                        if (FreeGuides.lastFetchedMs(context) == 0L) "Not read yet." else FreeGuides.matched.toString() + " of your channels have one.",
                                )
                            }
                            fold("Favourites") {
                                val favChannels = library.groups.filter { g -> g.versions.any { Favourites.key(it.channel, login) in favs } }
                                    .sortedBy { g -> favourites.rank(g.versions.map { Favourites.key(it.channel, login) }) }
                                val favFilms = library.films.filter { Favourites.key(it, login) in favs }
                                val favShows = library.shows.filter { Favourites.key(it) in favs }
                                if (favChannels.isEmpty() && favFilms.isEmpty() && favShows.isEmpty()) Note("Nothing starred yet. Hold OK on a channel, movie or series to star it.")
                                var given = false
                                val firstOne: () -> Modifier = { if (given) Modifier else { given = true; first() } }
                                val livePlayables = remember(favChannels) { favChannels.map { livePlayable(it, library.account, library.serverAheadSec) } }
                                if (favChannels.isNotEmpty()) Fold("Your channels|Favourite channels", "Favourite channels", below = favChannels.size.toString()) {
                                    favChannels.forEachIndexed { i, g ->
                                        FocusRow(g.name, { onPlay(livePlayables, i, true, "fav:" + g.id) }, firstOne(), look = Look.OTHER, leading = { Logo(g.logo) },
                                            below = "Hold OK to take off", onHold = { favourites.toggleAll(g.versions.map { Favourites.key(it.channel, login) }) })
                                    }
                                }
                                if (favFilms.isNotEmpty()) Fold("Your channels|Favourite movies", "Favourite movies", below = favFilms.size.toString()) {
                                    for (f in favFilms) {
                                        FocusRow(f.name, { onPlay(listOf(Playable(f.name, f.url, find = finder("movie", f.name, null, null), poster = f.poster)), 0, false, "fav:" + f.id) }, firstOne(),
                                            look = Look.OTHER, below = "Hold OK to take off", onHold = { favourites.toggle(Favourites.key(f, login)) })
                                    }
                                }
                                if (favShows.isNotEmpty()) Fold("Your channels|Favourite series", "Favourite series", below = favShows.size.toString()) {
                                    for (sh in favShows) {
                                        FocusRow(sh.name, { state.openShow = sh; section = Section.SERIES }, firstOne(),
                                            look = Look.OTHER, below = "Hold OK to take off", onHold = { favourites.toggle(Favourites.key(sh)) })
                                    }
                                }
                            }
                        }
                        "Backup and sync" -> {
                            fold("Google Drive") {
                                when {
                                    !drive.isSetUp -> Note("Google Drive isn't set up in this copy of the app.")
                                    drive.signedIn -> FocusRow(
                                        "Sign out of Google Drive", { drive.signOut(); Recordings.changed() }, first(), look = Look.OTHER,
                                        below = drive.email.ifBlank { null },
                                    )
                                    else -> FocusRow("Sign in to Google Drive", onDriveSignIn, first(), look = Look.OTHER, below = "Your backup and recordings are kept there")
                                }
                                if (drive.signedIn) {
                                    fold("Recordings in Drive") {
                                        val keep = remember(Recordings.changes) { Recordings.keep(context) }
                                        FocusRow(
                                            "Keep recordings for: " + Recordings.keeps[keep],
                                            { Recordings.keep(context, (keep + 1) % Recordings.keeps.size); Recordings.wake(context) },
                                            look = Look.OTHER, below = "OK to change",
                                        )
                                        Note("Older ones are deleted for good. KueTV also keeps your Google storage under 80% full, which Gmail and Photos share, by deleting the oldest recordings first.")
                                    }
                                    fold("Backup") {
                                        val last = remember(Backup.changes) { Backup.lastMs(context) }
                                        val how = remember(Backup.changes) { Backup.how(context) }
                                        if (extras.driveNote.isNotEmpty()) StatusBox(
                                            Status(
                                                extras.driveNote,
                                                when {
                                                    extras.driveNote.endsWith("…") -> Status.BUSY
                                                    extras.driveNote.startsWith("Couldn't") || extras.driveNote.startsWith("There is no") || extras.driveNote.startsWith("Sign in") -> Status.FAIL
                                                    else -> Status.OK
                                                },
                                            ),
                                        )
                                        FocusRow(
                                            "Back up now", extras.backUp, look = Look.OTHER,
                                            below = if (last == 0L) "Not backed up yet" else "Last backed up " + java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.UK).format(java.util.Date(last)),
                                        )
                                        FocusRow("Back up by itself: " + Backup.hows[how], { Backup.how(context, (how + 1) % Backup.hows.size) }, look = Look.OTHER, below = "OK to change")
                                        var sure by remember { mutableStateOf(false) }
                                        if (!sure) {
                                            FocusRow("Restore from Google Drive", { sure = true }, look = Look.OTHER, below = "Puts back favourites, add-ons, provider details and choices from the backup")
                                        } else {
                                            FocusRow("Yes, restore: what is here is replaced", { sure = false; extras.restore() }, look = Look.OTHER)
                                            FocusRow("No, keep what is here", { sure = false }, look = Look.OTHER)
                                        }
                                    }
                                }
                            }
                            // Devices sync: three choices, each saying what it does (Kevin, 23 November 2026).
                            val here = if (phone) "phone" else "TV"
                            val other = if (phone) "TV" else "phone"
                            fold("Devices sync") {
                                Note("Copy this $here's set-up to the $other, copy the $other's to here, or keep the two in step from now on.")
                                FocusRow(
                                    (if (phone) "Phone to TV" else "TV to phone") + ": send this $here's set-up", onSendSetUp, first(), look = Look.OTHER,
                                    below = "The $other's provider details, favourites, add-ons and free lists are replaced by this $here's. Turns on keep in step",
                                )
                                FocusRow(
                                    (if (phone) "TV to phone" else "Phone to TV") + ": take the $other's set-up", onTakeSetUp, look = Look.OTHER,
                                    below = "This $here's provider details, favourites, add-ons and free lists are replaced by the $other's. Turns on keep in step",
                                )
                                val met = Sync.lastMetMs
                                if (paired) {
                                    // Stopping asks first: one stray OK on the TV turned it off (Kevin, 21 December 2026).
                                    var sureStop by remember { mutableStateOf(false) }
                                    FocusRow(
                                        "Keep in step: on", { sureStop = !sureStop }, look = Look.OTHER, chosen = true,
                                        below = if (met == 0L) "Not met the $other since opening · OK to stop" else "Last met the $other at " + java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK).format(java.util.Date(met)) + " · OK to stop",
                                    )
                                    if (sureStop) {
                                        FocusRow("Yes, stop keeping in step", {
                                            sureStop = false
                                            Sync.setKey(context, "")
                                            kueToast(context, "Keep in step is off on this $here. Nothing was changed on either device. Press it again to turn it back on.")
                                        }, look = Look.OTHER)
                                        FocusRow("No, keep it on", { sureStop = false }, look = Look.OTHER)
                                    }
                                    // What was last taken from the other device, so it can be seen working.
                                    Note(Sync.lastTook.ifEmpty { "Nothing taken from the $other since opening: the two already match, or haven't met yet." })
                                } else {
                                    FocusRow(
                                        "Keep in step: off", {
                                            // Back on with the key it had; with none, pair with the other device by its code, replacing nothing.
                                            if (Sync.resume(context)) kueToast(context, "Keep in step is on again.") else onPairOnly()
                                        }, look = Look.OTHER,
                                        below = "OK to turn on · nothing is replaced on either device",
                                    )
                                }
                                Note(
                                    "How keep in step works: it goes both ways, by itself. About once a minute, while KueTV is open on both on the same Wi-Fi, " +
                                        "each device checks the other. For each item, the one changed most recently wins and is copied across: add a favourite on the phone " +
                                        "and an add-on on the TV, and both end up with both. Items: provider details, favourites and their order, add-ons, free channel lists, " +
                                        "hidden categories and their order, subtitles, the Stremio sign-in, the VPN details, Carry on watching, watched marks, " +
                                        "Recently watched, your own categories, channel names you changed, and reminders. Text size and the small TV stay each device's own.",
                                )
                                                    }
                            }
                        "Movies and series" -> {
                            // Three jobs, three screens.
                            // "Accounts", the account known by its own name with a tick (Kevin, 4 December 2026: "Stremio" -> "Accounts",
                            // "recognise name of account", "maybe not mention Stremio").
                            fold("Accounts") {
                                // Stremio and Nuvio, each known by its email with a tick once signed in (Kevin, 17 December 2026: "enable nuvio the same way").
                                for (a in AddOnAccounts.all) {
                                    val signedAs = remember(a.changes) { if (a.key(context).isEmpty()) "" else a.email(context) }
                                    FocusRow(
                                        if (signedAs.isEmpty()) "Add your " + a.label + " account" else "✓ $signedAs", { onAccount(a) }, look = Look.OTHER,
                                        below = if (signedAs.isEmpty()) "Sign in once and your add-ons come in" else a.label + " · your add-ons come from here",
                                    )
                                }
                            }
                            fold("Add-ons") {
                                FocusRow("My add-ons (" + addOns.size + ")", onAddOns, look = Look.OTHER, below = addOnsSummary(addOns))
                                FocusRow("Add an add-on or channel list by its link", onAddLink, look = Look.OTHER)
                            }
                        }
                        "Watching" -> {
                            fold("Subtitles") {
                                val subtitlesOn = remember(Choices.changes) { Choices.subtitles(context) }
                                FocusRow("Subtitles: " + if (subtitlesOn) "on" else "off", { Choices.subtitles(context, !subtitlesOn) }, first(), look = Look.OTHER)
                                FocusRow("Subtitle language: " + subtitleLang.name, { Choices.subtitleLang(context, Langs.after(subtitleLang).code) }, look = Look.OTHER)
                                val look = Choices.changes
                                val sSize = if (look >= 0) SubtitleLook.size(context) else 0
                                val sColour = SubtitleLook.colour(context)
                                val sBack = SubtitleLook.background(context)
                                val sHeight = SubtitleLook.height(context)
                                FocusRow("Subtitle size: " + SubtitleLook.sizes[sSize], { SubtitleLook.set(context, "size", (sSize + 1) % SubtitleLook.sizes.size) }, look = Look.OTHER)
                                FocusRow("Subtitle colour: " + SubtitleLook.colours[sColour], { SubtitleLook.set(context, "colour", (sColour + 1) % SubtitleLook.colours.size) }, look = Look.OTHER)
                                FocusRow("Subtitle background: " + SubtitleLook.backgrounds[sBack], { SubtitleLook.set(context, "background", (sBack + 1) % SubtitleLook.backgrounds.size) }, look = Look.OTHER)
                                FocusRow("Subtitle position: " + SubtitleLook.heights[sHeight], { SubtitleLook.set(context, "height", (sHeight + 1) % SubtitleLook.heights.size) }, look = Look.OTHER)
                            }
                            fold("Live TV") {
                                // When KueTV opens: Home, the channel watched last, or one of the favourite channels.
                                val openOn = remember(Choices.changes) { OpenOn.get(context) }
                                val favChannels = remember(library, favs) { library.groups.filter { g -> g.versions.any { Favourites.key(it.channel, true) in favs } } }
                                val openChoices = listOf("", "last") + favChannels.map { it.id }
                                FocusRow(
                                    "When KueTV opens: " + when (openOn) { "" -> "Home"; "last" -> "the channel watched last"; else -> library.groups.firstOrNull { it.id == openOn }?.name ?: "Home" },
                                    { OpenOn.set(context, openChoices[(openChoices.indexOf(openOn) + 1) % openChoices.size]) },
                                    look = Look.OTHER, below = "OK to change: Home, the channel watched last, or one of your favourite channels",
                                )
                                val shiftOn = remember(Choices.changes) { Choices.timeShift(context) }
                                FocusRow("Pause and rewind live TV: " + if (shiftOn) "on" else "off", { Choices.timeShift(context, !shiftOn) }, look = Look.OTHER)
                                val autoNext = remember(Choices.changes) { Choices.autoNext(context) }
                                FocusRow("Play the next episode by itself: " + if (autoNext) "on" else "off", { Choices.autoNext(context, !autoNext) }, look = Look.OTHER, below = "After a 10 second countdown. Off: OK starts it")
                                val appFirst = remember(Choices.changes) { Choices.catchUpAppFirst(context) }
                                FocusRow(
                                    "Catch-up plays: " + if (appFirst) "in the channel's own app first" else "from your provider first", { Choices.catchUpAppFirst(context, !appFirst) },
                                    look = Look.OTHER, below = "OK to switch. When one hasn't got the programme, the other is tried",
                                )
                                if (!phone) {
                                    val smallTv = remember(Choices.changes) { Choices.smallTv(context) }
                                    FocusRow("Small TV while browsing: " + if (smallTv) "on" else "off", { Choices.smallTv(context, !smallTv) }, look = Look.OTHER)
                                    val sounds = remember(Choices.changes) { UiSounds.on(context) }
                                    FocusRow("Sounds as you move around: " + if (sounds) "on" else "off", { UiSounds.on(context, !sounds) }, look = Look.OTHER, below = "Quiet ticks for moving, OK and Back. Never over a programme")
                                }
                            }
                            fold("The remote's spare buttons") {
                                val spareNow = Choices.changes
                                for (k in SpareKeys.keys) {
                                    FocusRow(k.name + ": " + (if (spareNow >= 0) SpareKeys.action(context, k.code) else ""), { SpareKeys.next(context, k.code) }, look = Look.OTHER, below = "OK to change · only on remotes that have it")
                                }
                            }
                            fold("Sound and picture") {
                                val engineNow = Choices.changes
                                val stereo = engineNow >= 0 && Sound.stereoOnly(context)
                                FocusRow(
                                    "Surround sound: " + if (stereo) "off, stereo only" else "on, when your TV or speakers can", { Sound.stereoOnly(context, !stereo) }, look = Look.OTHER,
                                    below = "Dolby and DTS sent on to your TV or sound bar, or made into stereo here",
                                )
                                val night = engineNow >= 0 && Sound.night(context)
                                FocusRow("Night mode: " + if (night) "on" else "off", { Sound.night(context, !night) }, look = Look.OTHER, below = "Loud bangs quieter, speech louder · from the next thing you play")
                                val suit = engineNow >= 0 && SoundProfile.auto(context)
                                FocusRow(
                                    "Sound to suit what's on: " + if (suit) "on" else "off", { SoundProfile.auto(context, !suit) }, look = Look.OTHER,
                                    below = "Sport, Film, Documentary or Music, picked from the channel's list · change it in Options while watching",
                                )
                                // The picture to match (Kevin, 16 December 2026), on KueTV's own picture.
                                val lookOn = engineNow >= 0 && PictureProfile.auto(context)
                                FocusRow(
                                    "Picture to suit what's on: " + if (lookOn) "on" else "off", { PictureProfile.auto(context, !lookOn) }, look = Look.OTHER,
                                    below = "Colour and contrast for Sport, Film, Documentary or Music · from the next thing you play",
                                )
                                val boostNow = if (engineNow >= 0) VolumeBoost.get(context) else 0
                                FocusRow(
                                    "Volume boost: " + VolumeBoost.names[boostNow], { VolumeBoost.set(context, (boostNow + 1) % VolumeBoost.names.size) }, look = Look.OTHER,
                                    below = "Louder than full, for quiet channels · also in Options while watching",
                                )
                                val quality = if (engineNow >= 0) PictureQuality.get(context) else 0
                                FocusRow(
                                    "Picture quality: " + PictureQuality.names[quality], { PictureQuality.set(context, (quality + 1) % PictureQuality.names.size) }, look = Look.OTHER,
                                    below = "Less detail uses less internet, for a slow connection · OK to change",
                                )
                                val engine = if (engineNow >= 0) PlayerEngine.get(context) else 0
                                FocusRow(
                                    "Player: " + PlayerEngine.names[engine], { PlayerEngine.set(context, (engine + 1) % PlayerEngine.names.size) }, look = Look.OTHER,
                                    below = "VLC plays some streams the standard one can't, but without pause and rewind, recording or add-ons",
                                )
                                val smooth = engineNow >= 0 && Smoothing.always(context)
                                FocusRow(
                                    "VLC smooths combed lines: " + if (smooth) "always" else "when the channel says so", { Smoothing.always(context, !smooth) }, look = Look.OTHER,
                                    below = "For broadcast channels whose movement shows fine lines · VLC only",
                                )
                                if (!phone) {
                                    val matchRate = engineNow >= 0 && FrameRate.on(context)
                                    FocusRow(
                                        "Match the TV to the movie: " + if (matchRate) "on" else "off", { FrameRate.on(context, !matchRate) }, look = Look.OTHER,
                                        below = "Smoother movement. The screen may go dark for a second as each one starts",
                                    )
                                }
                            }
                            fold("Screen") {
                                val textSize = remember(Choices.changes) { Choices.textSize(context) }
                                FocusRow("Text size: " + Choices.textSizeNames[textSize], { Choices.textSize(context, (textSize + 1) % 3) }, look = Look.OTHER)
                                FocusRow("Reset text size, subtitles and small TV", { Choices.resetDisplay(context) }, look = Look.OTHER)
                                val pipOn = remember(Choices.changes) { Pip.on(context) }
                                // On a TV, leaving KueTV closes it, so there is no small picture to choose.
                                if (phone) FocusRow(
                                    "Small picture when you leave KueTV: " + if (pipOn) "on" else "off", { Pip.on(context, !pipOn) }, look = Look.OTHER,
                                    below = "What is playing carries on in a corner when you press Home, where the device allows it",
                                )
                            }
                        }
                        "Look and feel" -> {
                            fold("Language") {
                            FocusRow(
                                "Language: " + UiLang.name(UiLang.code), { UiLang.set(context, UiLang.next()) }, look = Look.OTHER,
                                below = "KueTV's own words. OK for the next language",
                            )
                            }
                            fold("Colours") {
                            FocusRow(
                                "Colour scheme: " + Looks.schemes[Looks.scheme].name, { Looks.nextScheme(context) }, look = Look.OTHER,
                                below = Looks.schemes.joinToString(" · ") { it.name } + " · OK for the next",
                            )
                            FocusRow("Colours: " + Looks.themes[Looks.theme], { Looks.set(context, "theme", (Looks.theme + 1) % Looks.themes.size) }, look = Look.OTHER, below = "Dark or light · OK to change")
                            FocusRow("Highlight colour: " + Looks.accents[Looks.accent], { Looks.set(context, "accent", (Looks.accent + 1) % Looks.accents.size) }, look = Look.OTHER, below = "What the remote is on, and the main buttons")
                            FocusRow("Outline round what the remote is on: " + Looks.outlines[Looks.outline], { Looks.set(context, "outline", (Looks.outline + 1) % Looks.outlines.size) }, look = Look.OTHER, below = "Easier to spot from across the room")
                            FocusRow("Glass look: " + Looks.glasses[Looks.glass], { Looks.set(context, "glass", (Looks.glass + 1) % Looks.glasses.size) }, look = Look.OTHER, below = "See-through panels on a soft glow of the highlight colour")
                            FocusRow("Back to the usual look", { Looks.reset(context) }, look = Look.OTHER)
                            }
                        }
                        "This TV" -> {
                            // The TV's own aerial channels, when it has a tuner.
                            val aerialName = remember(Resumes.count) { Aerial.name(context) }
                            if (aerialName != null) {
                                fold("Aerial TV") {
                                    FocusRow("Watch aerial TV", { if (!Aerial.open(context)) kueToast(context, "The TV's aerial channels wouldn't open.") },
                                        first(), look = Look.OTHER, below = "The digital channels from the aerial plugged into the TV. They work with no internet")
                                    // Each TV numbers its aerial channels its own way: the set-up takes them from the viewer (Kevin, 10 December 2026).
                                    val setUp = remember(Aerial.changes) { AerialLists.setUpCount(context) }
                                    FocusRow("Aerial set-up" + if (setUp > 0) " ($setUp set)" else "", { AerialLists.setupOpen = true }, look = Look.OTHER,
                                        below = "Check each channel opens the right one on this TV, and put any wrong number right")
                                    val offer = remember(Aerial.changes) { Aerial.offerWhenOffline(context) }
                                    FocusRow("Offer aerial TV when the internet goes: " + if (offer) "on" else "off", { Aerial.offerWhenOffline(context, !offer) },
                                        look = Look.OTHER, below = "OK to change")
                                    // Which channel numbers the aerial uses here: picked by KueTV from the TV's country, or chosen.
                                    val aerialTick = Aerial.changes
                                    val plan = remember(aerialTick) { AerialLists.current }
                                    val choice = remember(aerialTick) { AerialLists.chosen(context) }
                                    FocusRow("Aerial channel list: " + (plan?.label ?: "none for this TV") + if (choice.isEmpty()) " (" + AerialLists.why(context) + ")" else " (chosen by you)",
                                        {
                                            // OK goes round: picked by KueTV, then each list in turn.
                                            val ids = listOf("") + AerialLists.plans.map { it.id }
                                            AerialLists.choose(context, ids[(ids.indexOf(choice) + 1) % ids.size])
                                        },
                                        look = Look.OTHER,
                                        below = "OK to change. Lets On aerial in the player find each channel. Kept up to date online" +
                                            (AerialLists.updated.takeIf { it.isNotBlank() }?.let { " (list of $it)" } ?: ""))
                                    val own = remember(aerialTick) { AerialLists.own }
                                    FocusRow("Your own aerial numbers" + (own?.let { " (" + it.channels.map { c -> c.number }.distinct().size + ")" } ?: ""),
                                        { AerialLists.ownOpen = true }, look = Look.OTHER,
                                        below = "For a country with no list, or to put a number right. Sent from your phone")
                                    var showAerial by remember { mutableStateOf(false) }
                                    if (plan != null) FocusRow((if (showAerial) "Hide" else "Check") + " the aerial channels (" + plan.channels.map { it.number }.distinct().size + ")",
                                        { showAerial = !showAerial }, look = Look.OTHER, below = "Each opens on the aerial, to check it's the right channel")
                                    if (showAerial && plan != null) {
                                        plan.channels.distinctBy { it.number }.sortedBy { it.number }.forEach { c ->
                                            FocusRow(c.number.toString() + "  " + c.name, {
                                                if (!Aerial.openChannel(context, c.number)) kueToast(context, "Aerial channel " + c.number + " wouldn't open.")
                                            }, look = Look.OTHER)
                                        }
                                    }
                                }
                            }
                            // The TV's own quick panel (Home held) and programme guide. Picture, sound and the sleep timer
                            // can't be opened one by one: Fire TV refuses that to other apps (tried on Kevin's TV, 23 November 2026).
                            fold("Quick settings") {
                                FocusRow("Picture, sound and sleep timer", { if (!Launcher.openTvTool(context, "quick settings")) kueToast(context, "The TV's quick settings wouldn't open.") },
                                    if (aerialName == null) first() else Modifier, look = Look.OTHER, below = "The TV's own quick panel, as when Home is held")
                                FocusRow("Put the TV to sleep", { if (!HomeGuard.sleepTv()) kueToast(context, "The TV didn't go to sleep: the Home button watcher isn't running.") },
                                    look = Look.OTHER, below = "Also from your phone: KueTV's Settings there, or the TV's address with :" + TvRemote.PORT + " in its browser")
                                // Fire TV's quick panel's own entries, one by one where Fire TV lets another app open them.
                                FocusRow("Display mirroring", {
                                    val app = DeviceApps.list(context).firstOrNull { it.name.contains("mirror", ignoreCase = true) }
                                    Report.note("TV tools", "display mirroring: " + (app?.let { it.name + " (" + it.packageName + ")" } ?: "not found among the TV's apps"))
                                    if (app == null || !Launcher.openLeavingHome(context, app.packageName)) kueToast(context, "The TV's display mirroring wouldn't open.")
                                }, look = Look.OTHER, below = "Show your phone's screen on the TV")
                                var showInputs by remember { mutableStateOf(false) }
                                val inputs = remember { TvInputsHere.list(context) }
                                if (inputs.isNotEmpty()) FocusRow((if (showInputs) "Hide" else "Show") + " the TV's inputs (" + inputs.size + ")", { showInputs = !showInputs },
                                    look = Look.OTHER, below = inputs.joinToString(", ") { it.second })
                                if (showInputs) inputs.forEach { (id, label) ->
                                    FocusRow(label, { if (!TvInputsHere.open(context, id)) kueToast(context, "$label wouldn't open.") }, look = Look.OTHER, below = "Switch the TV to this input")
                                }
                                // The TV's own guide only where this device has one to open (Fire TV's livetv:// link), so
                                // other TVs and phones don't show a row that does nothing.
                                val tvGuide = remember { runCatching { context.packageManager.resolveActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("livetv://showEpg")), 0) != null }.getOrDefault(false) }
                                if (tvGuide && aerialName == null) FocusRow("The TV's programme guide", {
                                    HomeGuard.pause()
                                    val ok = runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("livetv://showEpg")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                                    Report.note("TV tools", "programme guide: " + if (ok) "opened" else "refused")
                                    if (!ok) kueToast(context, "The TV's programme guide wouldn't open.")
                                }, look = Look.OTHER, below = "The TV's own guide")
                                if (tvGuide && aerialName != null) FocusRow("The TV's programme guide", {
                                    HomeGuard.pause()
                                    val ok = runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("livetv://showEpg")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                                    if (!ok) kueToast(context, "The TV's programme guide wouldn't open.")
                                }, look = Look.OTHER, below = (if (Aerial.onLabel() == "On Freely") "Freely's guide" else "The TV's own guide") + ", aerial channels included")
                            }
                            fold("The TV's settings") {
                                // The TV's own settings: each opens straight onto that screen, and Back comes back here.
                                val tvParts = remember(Resumes.count) { Launcher.tvSettings(context) }
                                tvParts.forEachIndexed { i, p ->
                                    FocusRow(p.label, { if (!Launcher.open(context, p)) kueToast(context, "That part of the settings wouldn't open.") },
                                        look = Look.OTHER, below = p.below, drawn = p.icon)
                                }
                                // Fire TV's own tools, moved here from Home's Other apps row.
                                val tools = remember(Resumes.count) { Launcher.tvTools(context) }
                                tools.forEach { t ->
                                    FocusRow(t.name, { if (!Launcher.openLeavingHome(context, t.packageName)) kueToast(context, t.name + " wouldn't open.") },
                                        look = Look.OTHER, below = if (t.name.lowercase().contains("quick")) "Also: hold the Home button" else null)
                                }
                                FocusRow("All settings", { Launcher.openTvSettings(context) }, if (tvParts.isEmpty() && aerialName == null) first() else Modifier,
                                    look = Look.OTHER, below = "Everything else, in the device's own settings menu. Home or Back when done comes back to KueTV",
                                    drawn = KueSettings.Icons.GEAR)
                                FocusRow("Get more apps", { if (!Launcher.openAppstore(context)) kueToast(context, "The app store wouldn't open.") },
                                    look = Look.OTHER, below = "The app store. New apps land in the right row on Home by themselves", drawn = KueSettings.Icons.PLUS)
                                // What KueTV keeps on the TV, and clearing what can go: a TV short of storage stutters in every app.
                            }
                            fold("Storage") {
                                var storeChanges by remember { mutableIntStateOf(0) }
                                val store by produceState<Pair<Long, List<Storage.Part>>?>(null, storeChanges, Resumes.count) {
                                    value = withContext(Dispatchers.IO) { runCatching { Storage.free(context) to Storage.parts(context) }.getOrNull() }
                                }
                                store?.let { (free, parts) ->
                                    val kue = parts.sumOf { it.bytes }
                                    Note("Free on this TV: " + Storage.mb(free) + (if (free < 1_024L * 1024 * 1024) " · low: pause and rewind is off until there is more room" else "") +
                                        "\nKueTV is keeping " + Storage.mb(kue) + ": " + parts.filter { it.bytes >= 1024 * 1024 }.joinToString(", ") { it.name.lowercase() + " " + Storage.mb(it.bytes) })
                                    FocusRow("Clear space", {
                                        scope.launch {
                                            withContext(Dispatchers.IO) { Storage.clear(context) }
                                            storeChanges++
                                            kueToast(context, "Cleared. Pictures come back as they are needed.")
                                        }
                                    }, look = Look.OTHER, below = "Pause and rewind copies, downloaded updates, saved pictures and other short-term files. Recordings and your settings stay")
                                } ?: Note("Working out what KueTV keeps…")
                                // The TV's apps, biggest first: each opens the TV's own page for it, to clear its cache or uninstall it.
                            }
                            fold("Apps on this TV, biggest first") {
                                val apps by produceState<List<Storage.App>?>(null, Resumes.count) {
                                    value = withContext(Dispatchers.IO) { runCatching { Storage.apps(context.applicationContext) }.getOrDefault(emptyList()) }
                                }
                                val appList = apps
                                if (appList == null) Note("Measuring the apps on this TV…")
                                else {
                                    if (appList.isNotEmpty() && !appList.first().withData) Note("Sizes are each app's own files; its saved data and cache are shown on its page.")
                                    appList.forEach { a ->
                                        FocusRow(a.name + " · " + Storage.mb(a.bytes), {
                                            if (!Storage.openAppPage(context, a.packageName)) kueToast(context, "That app's page wouldn't open.")
                                        }, look = Look.OTHER, below = if (a.amazon) "Amazon's own: its cache can be cleared, it may not uninstall" else "OK: clear its cache, or uninstall it")
                                    }
                                }
                                // The free channels' own player apps, by country: add a country's missing ones in one go, or
                                // add or remove one at a time. Looked at again each time KueTV comes back to the front.
                            }
                            fold("Channel player apps") {
                                val players by produceState<List<TvAppsOnDevice.Found?>?>(null, Resumes.count) {
                                    value = withContext(Dispatchers.IO) { TvAppsOnDevice.find(context.applicationContext) }
                                }
                                val here = players
                                if (here == null) Note("Looking at the apps on this TV…")
                                else {
                                    val onTv = TvAppList.all.filterIndexed { i, _ -> here.getOrNull(i) != null }.map { it.title }.toSet()
                                    // Adding a country's players: after each visit to the store, the next one opens.
                                    LaunchedEffect(here) {
                                        if (PlayerApps.queue.isNotEmpty()) {
                                            delay(3_000)
                                            PlayerApps.next(context, onTv)
                                        }
                                    }
                                    if (PlayerApps.queue.isNotEmpty()) {
                                        FocusRow("Stop adding · " + PlayerApps.queue.size + " still to go", { PlayerApps.queue = emptyList() },
                                            look = Look.MAIN, below = "Next: " + PlayerApps.queue.first().title)
                                    }
                                    // The UK, Ireland and this TV's own country open; every other country folded away (Kevin, 26 November 2026).
                                    val tvCountry = remember { TvAppList.countryOf(runCatching { context.resources.configuration.locales[0].country }.getOrDefault("")) }
                                    TvAppList.countries.forEach { country ->
                                        val body: @Composable () -> Unit = {
                                        val apps = TvAppList.all.withIndex().filter { it.value.country == country }
                                        val missing = apps.filter { here.getOrNull(it.index) == null }.map { it.value }
                                        FocusRow(
                                            (if (missing.isEmpty()) "✓ " else "") + (if (country == TvAppList.STREAMING) country else "$country channel players") + " · " + (apps.size - missing.size) + " of " + apps.size + " on this TV",
                                            { if (missing.isEmpty()) kueToast(context, "All the $country players are on this TV.") else PlayerApps.addAll(context, missing) },
                                            look = Look.OTHER,
                                            below = if (missing.isEmpty()) "All on this TV" else "OK adds the rest from the app store, one after another",
                                        )
                                        apps.forEach { (i, app) ->
                                            val found = here.getOrNull(i)
                                            FocusRow(
                                                (if (found != null) "✓ " else "+ ") + app.title,
                                                {
                                                    val ok = if (found != null) PlayerApps.remove(context, found.packageName, app.title) else PlayerApps.openStore(context, app)
                                                    if (!ok) kueToast(context, if (found != null) "The TV wouldn't remove it." else "The app store wouldn't open.")
                                                },
                                                look = Look.OTHER,
                                                below = if (found != null) "On this TV · OK to remove it" else "Not on this TV · OK to add it",
                                            )
                                        }
                                    }
                                        if (country == TvAppList.UK || country == TvAppList.IRELAND || country == TvAppList.STREAMING || country == tvCountry) body() else fold("$country channel players", body)
                                    }
                                }
                            }
                        }
                        "Help and about" -> {
                            fold("Checks") {
                                FocusRow("Health check" + if (notWorking == 0) "" else " · $notWorking not working", onHealth, look = Look.OTHER, below = "Tries every source the app uses")
                                FocusRow("Report for Claude", onReport, look = Look.OTHER)
                            }
                            fold("Version and updates") {
                                FocusRow("About and updates · version " + BuildConfig.VERSION_NAME, onAbout, look = Look.OTHER)
                            }
                        }
                    }
                    FocusRow("‹ Back to Settings", close, if (given) Modifier else Modifier.focusRequester(pageFirst), look = Look.OTHER)
                    }
                }
            }
        }
    }
    // The small TV, wherever it shows: OK on it (a tap on a phone) plays its channel full screen; Back comes
    // back to this section, onto the small TV.
    SharedMini.account = library.account
    val smallTv = SmallTvLink(
        open = {
            LastLive.item?.let { small ->
                val group = library.groups.firstOrNull { g -> g.versions.any { it.channel.url == small.url } }
                    ?: library.groups.firstOrNull { it.name == small.name }
                if (group == null) onPlay(listOf(small), 0, true, SMALL_TV_KEY)
                else {
                    // Full screen with the channels around it, so ▲ ▼ change channel there: alone in its list, they did
                    // nothing (Kevin, 22 November 2026). A favourite: the favourites, in their order; else its category.
                    val favSet = library.liveIndex.favourites(favs)
                    val around = if (group in favSet) library.groups.filter { it in favSet }.sortedBy { g -> favourites.rank(g.versions.map { Favourites.key(it.channel, login) }) }
                        else library.liveIndex.byCategory[group.versions[0].channel.categoryId].orEmpty()
                    val list = around.ifEmpty { listOf(group) }
                    val at = list.indexOf(group).coerceAtLeast(0)
                    onPlay(list.map { livePlayable(it, library.account, library.serverAheadSec) }, at, true, SMALL_TV_KEY)
                }
            }
        },
        back = if (state.resumeKey == SMALL_TV_KEY) resume else null,
    )
    CompositionLocalProvider(LocalSmallTv provides smallTv) {
    if (phone) {
        // Phone: the menu is a strip across the top that slides sideways; the section fills the rest.
        Column(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Home has its own tiles for the sections, so the strip is left off it.
            if (section != Section.HOME) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Section.entries.forEach { s -> Chip(s.label, s == section, section = s) { section = s } }
                }
            }
            Pane(null, this).body()
        }
    } else if (section == Section.HOME) {
        // TV: Home fills the screen, with no menu down the side.
        Pane(null, null).body()
    } else {
        Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalPanels provides panels) {
        // As on Freely: the sections in a bar across the top, and below it the section itself, with at most
        // one column down the left (the categories). ▲ from the top of a list goes up into the bar.
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp).onFocusChanged { panels.anyHas = it.hasFocus }
                // Which key is being pressed: only ▲ goes up into the bar, so ◀ ▶ never jump up into it.
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown) bar.up = e.key == Key.DirectionUp
                    false
                },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        TopBar(section, menuFocus, bar) { section = it }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // The small TV: on every section the same size and place as Live TV's, on the right, with what is on
            // that channel underneath. Live TV draws its own, which follows the remote down the list. The TV Guide's
            // grid also draws its own, in its top right corner, so the grid can run the full width of the screen.
            // Movies and Series draw it themselves, beside the strip above the posters (Kevin, 25 November 2026).
            val small = LastLive.item
            val wanted = remember(Choices.changes) { Choices.smallTv(context) }
            val sideTv: (@Composable (Modifier) -> Unit)? = if (small != null && wanted) ({ m -> MiniTv(small, m.focusProperties { canFocus = !bar.inside }, nameOnPicture = true) }) else null
            CompositionLocalProvider(LocalSideTv provides sideTv) { Pane(this, null).body() }
            val guideGrid = section == Section.GUIDE && state.guide.open == null
            // A series open: what it is about goes under the small TV, in place of the channel's programme details.
            // In Search, the same for the film or series the remote is on.
            // In Films and Series the panel is the channel's programme again, as in every other section; the film or
            // series the remote is on is told about in the bigger strip above the posters (Kevin, 23 November 2026).
            val seriesOpen = if (section == Section.SERIES) state.openShow?.let { InfoCard(it.name, "", it.about, if (it.id.startsWith(Catalogue.PREFIX)) "series" to it.id.removePrefix(Catalogue.PREFIX) else null) }
                else if (section == Section.SEARCH) state.searchInfo else null
            val ownTv = section == Section.FILMS || section == Section.SERIES
            if (!ownTv && ((small != null && wanted && section != Section.LIVE && !guideGrid) || seriesOpen != null)) {
                val group = remember(small?.url, library) { small?.let { s -> library.groups.firstOrNull { g -> g.versions.any { it.channel.url == s.url } } } }
                val narrow = section == Section.FILMS || section == Section.SERIES
                Column(Modifier.width(if (narrow) 220.dp else SIDE_WIDTH).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // ▼ from the bar along the top goes into the section, never onto the small TV (Kevin, 22 November 2026).
                    // In Search the details have the whole side to themselves (Kevin, 17 December 2026).
                    if (small != null && wanted && !(section == Section.SEARCH && seriesOpen != null)) MiniTv(small, Modifier.fillMaxWidth().focusProperties { canFocus = !bar.inside })
                    if (seriesOpen != null) InfoBox(seriesOpen, Modifier.fillMaxWidth().weight(1f))
                    else if (group != null) ProgrammeDetails(group, library.account, Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
        }
        }
        }
    }
    }
}

/**
 * The category column: "All", then Favourites, then the provider's own in its order. Moving onto one
 * shows it. Coming into the column always lands on the one being shown, so arriving never changes it.
 */
@Composable
private fun Categories(
    categories: List<Category>,
    chosen: String,
    list: LazyListState,
    /** OK (or a tap) on a category, where that does more than show it; the usual is to show it. */
    onPress: ((String) -> Unit)? = null,
    /** Hold OK on a category, for those that have something to do then. */
    onHold: ((String) -> Unit)? = null,
    /** The section's own Search ("Search movies"), above the categories. */
    search: Pair<String, () -> Unit>? = null,
    onChoose: (String) -> Unit,
) {
    val press: (String) -> Unit = { id -> if (onPress != null) onPress(id) else onChoose(id) }
    if (LocalPhone.current) {
        // Phone: a strip of categories that slides sideways. A tap shows that category.
        LazyRow(Modifier.fillMaxWidth(), state = list, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (search != null) item(key = "__search") { Chip("Search", false, section = Section.SEARCH) { search.second() } }
            item(key = ALL) { Chip("All", chosen == ALL, icon = Glyph.ALL) { onChoose(ALL) } }
            item(key = FAVOURITES) { Chip("Favourites", chosen == FAVOURITES, icon = Glyph.STAR) { onChoose(FAVOURITES) } }
            itemsIndexed(categories, key = { _, c -> c.id }) { _, c -> Chip(c.name, chosen == c.id, onHold = onHold?.let { h -> { h(c.id) } }, icon = categoryGlyph(c.id)) { press(c.id) } }
        }
        return
    }
    val chosenFocus = remember { FocusRequester() }
    val panels = LocalPanels.current
    // Landed on the folded edge: once the column has opened, onto the category being shown.
    LaunchedEffect(panels?.catsWanted) {
        if (panels == null || !panels.catsWanted) return@LaunchedEffect
        withFrameNanos { }
        val at = when (chosen) { ALL -> 0; FAVOURITES -> 1; else -> 2 + categories.indexOfFirst { it.id == chosen }.coerceAtLeast(0) }
        if (list.layoutInfo.visibleItemsInfo.none { it.index == at }) list.scrollToItem(at)
        withFrameNanos { }
        withFrameNanos { }
        runCatching { chosenFocus.requestFocus() }
        // The remote is in the categories now: say so before the "opening" mark goes (see the menu's own).
        panels.zone = Zone.CATEGORIES
        panels.catsWanted = false
    }
    if (panels != null) {
        DisposableEffect(panels) {
            panels.catsShown = true
            onDispose { panels.catsShown = false }
        }
    }
    // The categories column is always open: it is the one column down the left.
    // The remote resting on a category shows it; moving quickly past categories doesn't fetch each one's list,
    // which made going down a long column slow.
    var landed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(landed) {
        val id = landed ?: return@LaunchedEffect
        delay(350)
        if (id != chosen) {
            Report.note("Lists", "remote rested on a category: showing " + (categories.firstOrNull { it.id == id }?.name ?: id))
            onChoose(id)
        }
    }
    val row: @Composable (String, String) -> Unit = { id, name ->
        FocusRow(
            name, { press(id) },
            (if (chosen == id) Modifier.focusRequester(chosenFocus) else Modifier)
                // ▼ from the top bar lands in the list beside the categories, not on them (Kevin, 23 November 2026).
                .focusProperties { canFocus = panels?.bar?.inside != true },
            chosen = chosen == id, onFocus = { landed = id }, textSize = 19.sp,
            onHold = onHold?.let { h -> { h(id) } },
            icon = categoryGlyph(id),
        )
    }
    Column(
        Modifier.width(240.dp * LocalTextScale.current).fillMaxHeight().onFocusChanged { panels?.catsHas = it.hasFocus }
            // Coming into the column (with the section's Search above it) always lands on the category being shown;
            // the Search row is reached by going up from the first category.
            .then(if (search != null) Modifier.focusProperties { onEnter = { if (panels?.bar?.inside != true) runCatching { chosenFocus.requestFocus() } } }.focusGroup() else Modifier)
            .background(Panel, RoundedCornerShape(18.dp)).padding(vertical = 18.dp, horizontal = 8.dp),
    ) {
        if (search != null) FocusRow(search.first, search.second, Modifier.focusProperties { canFocus = panels?.bar?.inside != true }, look = Look.OTHER, drawn = KueSettings.Icons.SEARCH, textSize = 19.sp)
        Heading("Categories")
        LazyColumn(
            Modifier.fillMaxSize()
                .focusProperties { onEnter = { if (panels?.bar?.inside != true) runCatching { chosenFocus.requestFocus() } } }
                .focusGroup(),
            state = list,
        ) {
            item(key = ALL) { row(ALL, "All") }
            item(key = FAVOURITES) { row(FAVOURITES, "Favourites") }
            itemsIndexed(categories, key = { _, c -> c.id }) { _, c -> row(c.id, c.name) }
        }
    }
}

/** A catalogue film's own page, opened from Search; Back on it comes back to Search. */
private fun openCatFilm(state: BrowseState, item: CatItem) {
    state.openFilmCat = item
    state.openFilm = Film(Catalogue.PREFIX + item.id, item.name, item.poster, "", "", rating = ratingOf(item.about.rating))
    state.backToSearch = true
    state.section = Section.FILMS
}

/** A film's page, opened from a person's sheet: the page or section open before is kept, to come back to. */
private fun openFromSheet(state: BrowseState, film: Film?, cat: CatItem?) {
    if (!state.sheetFilm) {
        state.beforeSheetFilm = state.openFilm to state.openFilmCat
        state.beforeSheetSection = state.section
    }
    state.sheetFilm = true
    state.openFilmCat = cat
    state.openFilm = film ?: cat?.let { Film(Catalogue.PREFIX + it.id, it.name, it.poster, "", "", rating = ratingOf(it.about.rating)) }
    state.section = Section.FILMS
}

/** A film's page closing (Back, or its back button): to the sheet it came from, Search, or the films. */
private fun closeFilmPage(state: BrowseState) {
    state.filmJustClosed = true
    if (state.sheetFilm) {
        state.sheetFilm = false
        val (film, cat) = state.beforeSheetFilm ?: (null to null)
        state.openFilm = film
        state.openFilmCat = cat
        state.beforeSheetFilm = null
        state.beforeSheetSection?.let { if (it == Section.SEARCH) state.keepSearch = true; state.section = it }
        state.beforeSheetSection = null
        return
    }
    state.openFilm = null
    state.openFilmCat = null
    if (state.backToSearch) { state.backToSearch = false; state.keepSearch = true; state.section = Section.SEARCH }
}

/** Closes a series' page: back to Search when it was opened from there, as a film's page does. */
private fun closeShowPage(state: BrowseState) {
    state.showJustClosed = true
    state.openShow = null
    if (state.backToSearch) { state.backToSearch = false; state.keepSearch = true; state.section = Section.SEARCH }
}

/**
 * A picture from Wikimedia (a person's photo), asked for with KueTV's own name: Wikimedia turns away picture requests
 * that don't say who is asking (Kevin, 18 December 2026: Tom Hanks's photo didn't show).
 */
private fun wikiPicture(context: android.content.Context, url: String): coil3.request.ImageRequest =
    coil3.request.ImageRequest.Builder(context).data(url)
        .httpHeaders(coil3.network.NetworkHeaders.Builder().set("User-Agent", "KueTV/1.0 (https://github.com/kevinquinnart-bit/Kue)").build())
        .build()

/** A search result's poster, small, beside its name; looked up by name when the place it came from gave none. */
@Composable
private fun SearchPoster(poster: String, name: String, kind: String) {
    val picture = if (poster.isNotBlank()) poster
    else produceState("", name, kind) { value = withContext(Dispatchers.IO) { runCatching { PosterLookup.poster(kind, name) }.getOrDefault("") } }.value
    Box(Modifier.size(width = 52.dp, height = 78.dp).clip(RoundedCornerShape(6.dp)).background(Looks.faint), contentAlignment = Alignment.Center) {
        if (picture.isNotBlank()) AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun Logo(url: String) {
    Box(Modifier.size(width = 64.dp, height = 40.dp).clip(RoundedCornerShape(6.dp)).background(Looks.faint), contentAlignment = Alignment.Center) {
        if (url.isNotBlank()) AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp))
    }
}

@Composable
private fun Poster(
    name: String,
    poster: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    favourite: Boolean = false,
    onHold: (() -> Unit)? = null,
    onFocus: () -> Unit = {},
    /** Watched to the end: a ✓ in the corner. */
    watched: Boolean = false,
    /** Part way through: how far, 0 to 1, as a bar along the bottom of the picture. */
    progress: Float? = null,
    /** The rating out of 10, shown in the bottom corner of the picture; 0 for none. */
    rating: Float = 0f,
    /** "movie" or "series": with no [poster] from the provider, one is found by name in the film index. */
    lookup: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    // Phone: the yellow edge while a finger is on it too, as the remote gives it (Kevin, 18 December 2026: "border when tapped").
    val touch = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val touched by touch.collectIsPressedAsState()
    val picture = if (poster.isNotBlank() || lookup == null) poster
    else produceState("", name, lookup) { value = withContext(Dispatchers.IO) { PosterLookup.poster(lookup, name) } }.value
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .border((3 + Looks.outlineWidth).dp, if (focused || touched) Accent else Color.Transparent, RoundedCornerShape(12.dp))
            .onFocusChanged {
                if (it.isFocused && !focused) onFocus()
                focused = it.isFocused
            }
            .press(onClick, onHold, touch)
            .padding(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(Panel)) {
            if (picture.isNotBlank()) AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Text(name, color = Soft, fontSize = 15.sp, maxLines = 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.Center).padding(8.dp))
            if (favourite) {
                Box(Modifier.align(Alignment.TopStart).padding(6.dp).background(Looks.page.copy(alpha = 0.8f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 4.dp)
                    .semantics { contentDescription = "Favourite" }) {
                    KueSettings.Icon(KueSettings.Icons.STAR, 20.dp, AccentInk, filled = true)
                }
            }
            if (watched) {
                Box(Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color(0xFF6BD08A), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 4.dp)
                    .semantics { contentDescription = "Watched" }) {
                    KueSettings.Icon(KueSettings.Icons.TICK, 18.dp, Color.Black, 2.6f)
                }
            }
            if (rating > 0f) {
                // The rating, with KueTV's own star, in the bottom right of the picture (Kevin, 23 November 2026).
                Row(
                    Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 10.dp).background(Color(0xCC0E1626), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueIcon(Glyph.STAR, Color(0xFFFFC53D), Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(String.format(java.util.Locale.UK, "%.1f", rating), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            if (progress != null && !watched) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(6.dp).background(Color(0x99000000))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).fillMaxHeight().background(Accent))
                }
            }
        }
        Text(
            name,
            color = if (focused) AccentInk else Ink,
            fontSize = 17.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            minLines = 2,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

// --------------------------------------------------------------------------------------------- guide and catch-up

private const val DAY_MS = 24L * 60 * 60 * 1000
private const val CHOOSING_DAY = -1L

@Composable
private fun Note(text: String) {
    Text(text, color = Soft, fontSize = Sizes.BODY, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp))
}

/**
 * TV Guide and Catch-up share one screen. Pick a channel (OK) and its page opens in place of the lists:
 * the guide shows what is on now and next, and OK watches the channel; catch-up shows what has been on,
 * newest first, under "Pick a date and time", and OK plays from the start. Back returns to the channels.
 */
@Composable
private fun Pane.ChannelGuide(
    library: Library,
    catchUp: Boolean,
    pick: ChannelPick,
    state: BrowseState,
    favs: Set<String>,
    resume: FocusRequester,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    favourites: Favourites? = null,
) {
    val account = library.account
    if (account == null) {
        Column(fill()) { Note("The guide and catch-up need a login: server address, username and password. A playlist link on its own doesn't give them.") }
        return
    }
    // One row for each channel, as in Live TV. Catch-up has every channel too (Kevin, 24 November 2026): past programmes
    // are shown from the guide, and play in the channel's own app or from the provider, whichever has them.
    val channels = library.groups
    if (channels.isEmpty()) {
        Column(fill()) { Note(if (catchUp) "Your provider marks no channel as having catch-up." else "Your provider listed no channels.") }
        return
    }
    val opened = pick.open
    if (opened != null) {
        // Watching from here plays the channel the same way Live TV does: best version first, moving down if it must.
        val watch = remember(opened.id) { library.groupOf[opened.id]?.let { livePlayable(it, account, library.serverAheadSec) } ?: Playable(opened.name, opened.url) }
        val rowKey = "pick:" + (library.groupOf[opened.id]?.id ?: opened.id)
        ProgrammePage(opened, watch, rowKey, catchUp, account, library.serverAheadSec, pick, state, resume, onPlay)
        return
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Catch-up's categories are Live TV's: its topics (Sport, News, …) when Live TV is grouped, otherwise the provider's own.
    val grouped = remember(Choices.changes) { Choices.groupedLive(context) }
    val index = library.liveIndex
    val categories = remember(library, channels, catchUp, grouped) {
        if (catchUp && grouped) index.topicCats
        else {
            val used = channels.flatMapTo(HashSet()) { g -> g.versions.map { it.channel.categoryId } }
            library.liveCategories.filter { it.id in used }
        }
    }
    // The guide's own Search, above its categories as in Live TV (Kevin, 20 December 2026: a search in each section).
    val search = (if (catchUp) "Search catch-up" else "Search the guide") to { state.query = ""; state.searchKind = "Live TV"; state.section = Section.SEARCH }
    Categories(categories, pick.category, pick.categoryList, search = search) {
        if (it != pick.category) {
            pick.category = it
            scope.launch { pick.channelList.scrollToItem(0) }
        }
    }
    val shown = remember(channels, pick.category, favs, favourites?.order) {
        val isFav: (ChannelGroup) -> Boolean = { g -> g.versions.any { Favourites.key(it.channel, true) in favs } }
        // In the order set in Live TV's Favourites.
        val rank: (ChannelGroup) -> Int = { g -> favourites?.rank(g.versions.map { Favourites.key(it.channel, true) }) ?: 0 }
        when {
            pick.category == ALL -> channels
            pick.category == FAVOURITES -> channels.filter(isFav)
            pick.category.startsWith(Topics.PREFIX) -> index.byTopic[pick.category.removePrefix(Topics.PREFIX)].orEmpty()
            else -> channels.filter { g -> g.versions.any { it.channel.categoryId == pick.category } }
        }.let { list ->
            // Favourites first, in that order, in every category; the rest as before.
            list.partition(isFav).let { (fav, rest) -> fav.sortedBy(rank) + rest }
        }
    }
    LaunchedEffect(Unit) {
        if (!pick.justClosed) return@LaunchedEffect
        pick.justClosed = false
        withFrameNanos { }
        withFrameNanos { }
        runCatching { resume.requestFocus() }
    }
    /** Opens a channel's own page: its programmes one under another. */
    val openPage: (ChannelGroup) -> Unit = { channel ->
        state.resumeKey = "pick:" + channel.id
        pick.pickDay = null
        pick.openShow = null
        scope.launch { pick.programmeList.scrollToItem(0) }
        // The version asked about: for catch-up the best one the provider keeps, else the one that plays first.
        val version = if (catchUp) channel.versions.firstOrNull { it.channel.catchupDays > 0 } ?: channel.versions[channel.start] else channel.versions[channel.start]
        pick.open = version.channel.copy(name = channel.name)
    }
    if (!catchUp && !LocalPhone.current) {
        // On a TV the guide is a grid: channels down the side, the day running across.
        GuideGrid(library, account, shown, pick, state, favs, resume, onPlay, openPage)
        return
    }
    Column(fill()) {
        Heading(if (catchUp) "Pick a channel to catch up on" else "Pick a channel to see its guide")
        LazyColumn(Modifier.fillMaxSize().focusRestorer(), state = pick.channelList) {
            itemsIndexed(shown, key = { _, c -> c.id }) { _, channel ->
                val key = "pick:" + channel.id
                FocusRow(
                    (if (channel.versions.any { Favourites.key(it.channel, true) in favs }) "★ " else "") + channel.name,
                    { openPage(channel) },
                    if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                    leading = { Logo(channel.logo) },
                    below = if (catchUp) null else nowLine(account, channel.versions[channel.start].channel.id, channel.name),
                )
            }
        }
    }
}

@Composable
private fun Pane.ProgrammePage(
    channel: Channel,
    watch: Playable,
    /** The channel's row in the list behind this page; closing the page lands back on it. */
    rowKey: String,
    catchUp: Boolean,
    account: Account,
    serverAheadSec: Int,
    pick: ChannelPick,
    state: BrowseState,
    resume: FocusRequester,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
) {
    val now = remember(channel.id) { System.currentTimeMillis() }
    val windowMs = channel.catchupDays * DAY_MS
    val dayText = remember { java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault()) }
    val timeText = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    val day: (Long) -> String = { dayText.format(java.util.Date(it)) }
    val time: (Long) -> String = { timeText.format(java.util.Date(it)) }
    val step = pick.pickDay
    // Record by time: a start and a length picked here, for a channel with no guide or a time the guide doesn't show.
    var byTime by remember(channel.id) { mutableStateOf(false) }
    var startAt by remember(channel.id) { mutableLongStateOf((now / QUARTER_MS + 1) * QUARTER_MS) }
    var lengthMin by remember(channel.id) { mutableIntStateOf(60) }

    BackHandler {
        when (step) {
            null -> { state.resumeKey = rowKey; pick.justClosed = true; pick.open = null }
            CHOOSING_DAY -> pick.pickDay = null
            else -> pick.pickDay = CHOOSING_DAY
        }
    }
    BackHandler(enabled = byTime) { byTime = false }

    // null while loading; a failure carries the sentence to show.
    val loaded by produceState<Result<List<Programme>>?>(pick.loaded[channel.id]?.let { Result.success(it) }, channel.id) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                Result.success(Provider.guide(account, channel.id))
            } catch (e: ProviderProblem) {
                Result.failure(e)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Result.failure(ProviderProblem("Couldn't load the guide for this channel."))
            }
        }
        value?.getOrNull()?.let { pick.loaded[channel.id] = it }
    }

    val first = remember { FocusRequester() }
    LaunchedEffect(loaded != null, step) {
        if (loaded == null) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        val back = step == null && state.resumeKey?.startsWith("prog:") == true && runCatching { resume.requestFocus() }.getOrDefault(false)
        if (!back) runCatching { first.requestFocus() }
    }

    val context = LocalContext.current
    val timed = remember(TimedStore.changes) { TimedStore.all(context) }
    val reminders = remember(Reminders.changes) { Reminders.all(context) }
    val linksNow = SeriesLinks.changes
    // Catch-up: where a past programme plays. The channel's own app when it can open the programme, and the provider when
    // it keeps it, in the order set in Settings › Watching; failing both, the app on its home page (Kevin, 24 November 2026).
    if (catchUp) LaunchedEffect(Unit) { RteCatchUp.load() }
    val appFirst = remember(Choices.changes) { Choices.catchUpAppFirst(context) }
    val app = remember(channel.name) { CatchUpApps.appFor(channel.name) }
    val rteNow = RteCatchUp.list
    val providerHas: (Programme) -> Boolean = { p -> channel.catchupDays > 0 && p.startMs >= now - windowMs }
    // Links and pictures found for this channel's shows (ITVX asks ITV's search), by show; filled in as they arrive.
    val found = remember(channel.id) { androidx.compose.runtime.mutableStateMapOf<String, Pair<Pair<String, String>?, String>>() }
    val inApp: (Programme) -> Boolean = { p -> rteNow.size >= 0 && (found[CatchUpApps.plain(p.title)]?.first ?: CatchUpApps.knownLink(channel.name, p.title)) != null }
    val scope = rememberCoroutineScope()
    // The show open on this page (catch-up): its showings, newest first. Back returns to the shows. Kept in [pick], so
    // coming back from watching one lands on the same show.
    val openShow = pick.openShow
    BackHandler(enabled = openShow != null && step == null && !byTime) { pick.openShow = null }
    val whereText: (Programme) -> String = { p ->
        val appName = app?.title?.substringBefore(" (").orEmpty()
        when {
            appFirst && inApp(p) -> "in " + appName
            providerHas(p) -> "from your provider"
            inApp(p) -> "in " + appName
            app != null -> "in " + appName + " (find it there)"
            else -> "not kept anywhere"
        }
    }
    val playPast: (Programme, String) -> Unit = { p, key ->
        scope.launch {
            val link = withContext(Dispatchers.IO) { CatchUpApps.programmeLink(channel.name, p.title) }
            val provider = { onPlay(listOf(catchupPlayable(channel.name, account, channel.id, p, serverAheadSec)), 0, false, key) }
            when {
                appFirst && link != null && CatchUpApps.open(context, link) -> Unit
                providerHas(p) -> provider()
                link != null && CatchUpApps.open(context, link) -> Unit
                app != null -> {
                    kueToast(context, "Opening " + app.title.substringBefore(" (") + ". Find \"" + p.title.ifBlank { "the programme" } + "\" there.")
                    withContext(Dispatchers.IO) { CatchUpApps.openApp(context, app) }
                }
                else -> kueToast(context, "Your provider doesn't keep this channel, and it has no app to watch it in.")
            }
        }
    }
    Column(fill()) {
        Heading(
            channel.name + when {
                byTime -> " · record by time"
                catchUp -> " · catch-up" + if (channel.catchupDays > 0) " · hold OK on one from your provider to save it to Recordings" else ""
                else -> " · guide · OK on a later programme: ◆ reminder, then ● record, then neither"
            },
        )
        val result = loaded
        when {
            result == null -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AccentInk) }

            // Record by time: when it starts and how long for, then set.
            byTime -> {
                val earliest = (System.currentTimeMillis() / QUARTER_MS) * QUARTER_MS
                val lengthWords = (if (lengthMin >= 60) (lengthMin / 60).toString() + " h" else "") + (if (lengthMin % 60 != 0) " " + (lengthMin % 60) + " min" else "")
                LazyColumn(Modifier.fillMaxSize()) {
                    item(key = "start") {
                        FocusRow(
                            "Starts: " + day(startAt) + "  " + time(startAt), { startAt += QUARTER_MS }, Modifier.focusRequester(first), look = Look.OTHER,
                            onHold = { startAt = (startAt - QUARTER_MS).coerceAtLeast(earliest) },
                            below = if (LocalPhone.current) "Tap 15 min later · press and hold 15 min earlier" else "OK 15 min later · hold OK 15 min earlier",
                        )
                    }
                    item(key = "length") {
                        FocusRow(
                            "Lasts: " + lengthWords.trim(), { lengthMin = (lengthMin + 15).coerceAtMost(6 * 60) }, look = Look.OTHER,
                            onHold = { lengthMin = (lengthMin - 15).coerceAtLeast(15) },
                            below = if (LocalPhone.current) "Tap 15 min longer · press and hold 15 min shorter" else "OK 15 min longer · hold OK 15 min shorter",
                        )
                    }
                    item(key = "set") {
                        FocusRow("● Set to record " + time(startAt) + " to " + time(startAt + lengthMin * 60_000L), {
                            val plan = Timed.make(channel.name, "recorded by time", channel.url, startAt, startAt + lengthMin * 60_000L)
                            TimedStore.add(context, plan)
                            kueToast(context, "Set to record " + channel.name + ", " + day(startAt) + " " + time(startAt) + " to " + time(plan.stopMs) + ". It's in Recordings.")
                            byTime = false
                        })
                    }
                }
            }

            // Choosing a day: today back to the oldest day the provider keeps.
            step == CHOOSING_DAY -> {
                val today = startOfDay(now)
                val days = (0..channel.catchupDays).map { startOfDay(today - it * DAY_MS + DAY_MS / 2) }.filter { it + DAY_MS > now - windowMs }
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(days) { i, start ->
                        val label = when (i) { 0 -> "Today"; 1 -> "Yesterday"; else -> day(start) }
                        FocusRow(label, { pick.pickDay = start }, if (i == 0) Modifier.focusRequester(first) else Modifier)
                    }
                }
            }

            // Choosing a time on that day: every half hour that has already gone and is still kept, latest first.
            step != null -> {
                val slots = (47 downTo 0).map { step + it * 30L * 60 * 1000 }.filter { it < now - 60_000 && it >= now - windowMs }
                if (slots.isEmpty()) Note("Nothing is kept for that day.")
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(slots) { i, at ->
                        FocusRow(
                            day(at) + "  " + time(at),
                            {
                                val minutes = ((now - at) / 60_000).toInt().coerceIn(5, 240)
                                val url = Provider.catchupUrlAt(account, channel.id, at, minutes, serverAheadSec)
                                state.resumeKey = null
                                onPlay(listOf(Playable(channel.name + " · " + day(at) + " " + time(at), url)), 0, false, "time:$at")
                            },
                            if (i == 0) Modifier.focusRequester(first) else Modifier,
                        )
                    }
                }
            }

            else -> {
                val all = result.getOrNull()
                val rows = when {
                    all == null -> emptyList()
                    // Every past programme in the guide, kept by the provider or not (at most a week back).
                    catchUp -> all.filter { it.startMs < now && it.startMs >= now - maxOf(windowMs, 7 * DAY_MS) }.sortedByDescending { it.startMs }
                    else -> all.filter { it.stopMs > now }
                }
                // Catch-up shows each show once, newest showing first, with its picture; OK on one with several showings
                // opens them, newest first (Kevin, 25 November 2026: pick the show, then the episode).
                val groups = remember(rows, catchUp) { if (!catchUp) emptyList() else rows.groupBy { CatchUpApps.plain(it.title).ifEmpty { "-" + it.startMs } }.values.toList() }
                LaunchedEffect(groups) {
                    for (g in groups) {
                        val t = g.first().title
                        val k = CatchUpApps.plain(t)
                        if (t.isBlank() || k in found) continue
                        val link = withContext(Dispatchers.IO) { runCatching { CatchUpApps.programmeLink(channel.name, t) }.getOrNull() }
                        val pic = withContext(Dispatchers.IO) { runCatching { CatchUpApps.picture(channel.name, t) }.getOrDefault("") }
                        found[k] = link to pic
                    }
                }
                val openGroup = openShow?.let { o -> groups.firstOrNull { CatchUpApps.plain(it.first().title) == o } }
                // What the list shows: every programme (the guide), each show once (catch-up), or one show's showings.
                val listed: List<Pair<Programme, List<Programme>?>> = when {
                    !catchUp -> rows.map { it to null }
                    openGroup != null -> openGroup.map { it to null }
                    else -> groups.map { g -> g.first() to g.takeIf { it.size > 1 } }
                }
                // Opening or closing a show puts the remote on the top row (not when coming back from the player).
                var openedBefore by remember(channel.id) { mutableStateOf(openShow) }
                LaunchedEffect(openShow) {
                    if (openedBefore == openShow) return@LaunchedEffect
                    openedBefore = openShow
                    withFrameNanos { }
                    runCatching { pick.programmeList.scrollToItem(0) }
                    withFrameNanos { }
                    runCatching { first.requestFocus() }
                }
                val pictureOf: (Programme) -> String? = { p -> if (!catchUp) null else found[CatchUpApps.plain(p.title)]?.second.orEmpty() }
                val lead = if (catchUp && openGroup == null && channel.catchupDays > 0) 1 else if (openGroup != null) 1 else 0
                LazyColumn(Modifier.fillMaxSize(), state = pick.programmeList) {
                    // One show open: its name, and the show itself in its app when there is a link.
                    if (openGroup != null) item(key = "show") {
                        val t = openGroup.first().title
                        val link = found[CatchUpApps.plain(t)]?.first
                        FocusRow(
                            if (link != null) "Open " + t + " in " + (app?.title?.substringBefore(" (") ?: "its app") else t + " · " + openGroup.size + " showings",
                            { if (link != null && !CatchUpApps.open(context, link)) kueToast(context, "Couldn't open " + (app?.title ?: "the app") + ".") },
                            Modifier.focusRequester(first), look = Look.OTHER,
                            below = if (link != null) openGroup.size.toString() + " showings below · Back for all the shows" else "Back for all the shows",
                        )
                    }
                    // Picking a time needs the provider's own catch-up.
                    if (catchUp && openGroup == null && channel.catchupDays > 0) item(key = "pick") {
                        FocusRow("Pick a date and time", { pick.pickDay = CHOOSING_DAY }, Modifier.focusRequester(first))
                    }
                    if (!catchUp) item(key = "bytime") {
                        FocusRow("● Record by time", { startAt = maxOf(startAt, (System.currentTimeMillis() / QUARTER_MS + 1) * QUARTER_MS); byTime = true }, look = Look.OTHER, below = "Pick when it starts and how long it lasts")
                    }
                    if (all == null) item(key = "problem") { Note(result.exceptionOrNull()?.message ?: "Couldn't load the guide for this channel.") }
                    else if (rows.isEmpty()) item(key = "none") {
                        Note(
                            if (!catchUp) "Your provider sent no guide for this channel."
                            else if (channel.catchupDays > 0) "Your provider sent no past programmes for this channel. Pick a date and time instead."
                            else "The guide has no past programmes for this channel.",
                        )
                    }
                    if (!catchUp && rows.isEmpty()) item(key = "watch") {
                        FocusRow("Watch " + channel.name, { onPlay(listOf(watch), 0, true, rowKey) }, Modifier.focusRequester(first))
                    }
                    itemsIndexed(listed, key = { _, (p, _) -> p.startMs }) { i, (programme, group) ->
                        val key = "prog:" + programme.startMs
                        val onNow = programme.startMs <= now && programme.stopMs > now
                        val later = !catchUp && programme.startMs > System.currentTimeMillis()
                        val plan = Timed.make(channel.name, programme.title.ifBlank { "Programme" }, channel.url, programme.startMs, programme.stopMs)
                        val set = timed.any { it.id == plan.id }
                        val remind = Reminder.make(channel.id, channel.name, programme.title.ifBlank { "Programme" }, programme.startMs, programme.stopMs)
                        val reminded = reminders.any { it.id == remind.id }
                        ProgrammeRow(
                            whenText = if (group != null) group.size.toString() + " showings · latest " + day(programme.startMs) + " " + time(programme.startMs) + " · " + whereText(programme)
                            else (if (linksNow >= 0 && SeriesLinks.has(context, channel.name, programme.title)) "●● Every showing · " else if (set) "● Will record · " else "") + (if (reminded) "◆ Reminder · " else "") + (if (onNow) "Now · " else day(programme.startMs) + " · ") + time(programme.startMs) + " to " + time(programme.stopMs) +
                                (if (catchUp) " · " + whereText(programme) else ""),
                            title = programme.title.ifBlank { "No title" },
                            description = programme.description,
                            picture = pictureOf(programme),
                            onClick = {
                                if (group != null) {
                                    pick.openShow = CatchUpApps.plain(programme.title)
                                } else if (catchUp) {
                                    playPast(programme, key)
                                } else if (later) {
                                    // A programme that hasn't started: OK sets a reminder, again sets it to record, again sets neither.
                                    stepLater(context, plan, remind, reminded, set, day(programme.startMs) + " " + time(programme.startMs), channel.id)
                                } else {
                                    onPlay(listOf(watch), 0, true, key)
                                }
                            },
                            modifier = (if (i == 0 && lead == 0) Modifier.focusRequester(first) else Modifier)
                                .then(if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier),
                            // Catch-up: holding OK saves the whole programme to Recordings, without watching it.
                            onHold = if (!catchUp || group != null || !providerHas(programme)) null else ({
                                val p = catchupPlayable(channel.name, account, channel.id, programme, serverAheadSec)
                                TimedStore.add(context, Timed.whole(channel.name, programme.title.ifBlank { "Programme" }, p.url, programme.startMs, programme.stopMs - programme.startMs, System.currentTimeMillis()))
                                kueToast(context, "Saving \"" + programme.title.ifBlank { "this programme" } + "\" to Recordings. It carries on with the app closed.")
                            }),
                        )
                    }
                }
            }
        }
    }
}

/** A quarter of an hour, the step for record by time. */
private const val QUARTER_MS = 15 * 60_000L

private fun startOfDay(ms: Long): Long {
    val c = java.util.Calendar.getInstance()
    c.timeInMillis = ms
    c.set(java.util.Calendar.HOUR_OF_DAY, 0)
    c.set(java.util.Calendar.MINUTE, 0)
    c.set(java.util.Calendar.SECOND, 0)
    c.set(java.util.Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

/** A programme: when it is on, its title, and its description while the row is focused. */
@Composable
private fun ProgrammeRow(
    whenText: String, title: String, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null,
    /** Catch-up: the show's picture on the left (empty while it is being found). Null for none. */
    picture: String? = null,
) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .focusRing(focused)
            .background(if (focused) Accent else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .press(onClick, onHold)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picture != null) {
            Box(Modifier.size(width = 128.dp, height = 72.dp).clip(RoundedCornerShape(8.dp)).background(Looks.faint)) {
                if (picture.isNotBlank()) AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
        Text(whenText, color = if (focused) Color.Black else Soft, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(title, color = if (focused) Color.Black else Ink, fontSize = Sizes.ROW, fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (focused && description.isNotBlank()) {
            Text(description, color = Color.Black, fontSize = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        }
        }
    }
}

// --------------------------------------------------------------------------------------------- series

/**
 * Series: posters by category, like Films. OK on one opens its page in place of the posters: its
 * episodes under a heading for each season. OK plays an episode, and the next one follows when it
 * ends. Back returns to the posters.
 */
@Composable
private fun Pane.SeriesPane(
    library: Library,
    state: BrowseState,
    favourites: Favourites,
    resume: FocusRequester,
    finder: (String, String, Int?, Int?) -> (suspend () -> Search)?,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    catalogues: List<Catalogue>,
    catCategory: (Catalogue) -> Category,
) {
    val favs = favourites.keys
    val account = library.account
    val opened = state.openShow
    if (opened != null && (account != null || opened.id.startsWith(Catalogue.PREFIX))) {
        // Keyed by the series: Compose's produceState keeps its last value when its keys change, so a page opened
        // from "More like this" showed the series before's words and pictures. A fresh page for each one.
        key(opened.id) { EpisodePage(opened, account, state, resume, finder, onPlay, library.shows, favourites) }
        return
    }
    if ((account == null || library.shows.isEmpty()) && catalogues.isEmpty()) {
        Column(fill()) {
            Note(if (account == null) "Series need a login: server address, username and password. A playlist link on its own doesn't list them." else "Your provider listed no series.")
        }
        return
    }
    val scope = rememberCoroutineScope()
    Categories(
        library.showCategories + catalogues.map(catCategory), state.showCategory, state.showCategoryList,
        search = "Search series" to { state.query = ""; state.searchKind = "Series"; state.section = Section.SEARCH },
    ) {
        if (it != state.showCategory) {
            state.showCategory = it
            scope.launch { state.showGrid.scrollToItem(0) }
        }
    }
    val catalogue = catalogues.firstOrNull { it.key == state.showCategory }
    if (catalogue != null) {
        // A series from a catalogue opens its episodes the same way as one of the provider's.
        CatalogueGrid(catalogue, state, resume, { item, key ->
            state.resumeKey = key
            scope.launch { state.episodeList.scrollToItem(0) }
            state.openShow = catShow(item)
        }, fill())
        return
    }
    val context = LocalContext.current
    val sort = remember(Listing.changes) { Listing.sort(context) }
    val shown = remember(library, state.showCategory, if (state.showCategory == FAVOURITES) favs else null, sort) {
        val inCategory = when (state.showCategory) {
            ALL -> library.shows
            FAVOURITES -> library.shows.filter { Favourites.key(it) in favs }
            else -> library.shows.filter { it.categoryId == state.showCategory }
        }
        // The rating and year read once each, not at every comparison.
        val rated = inCategory.associate { it.id to ratingOf(it.about.rating) }
        val years = inCategory.associate { it.id to (it.about.year.take(4).toIntOrNull() ?: 0) }
        Listing.sorted(inCategory, sort, { it.name }, { it.added }, { rated[it.id] ?: 0f }, { years[it.id] ?: 0 })
    }
    // A series with an episode part way through: how far through that episode, as a bar on its poster.
    val partWay = remember(Positions.changes) {
        Positions.watching(context).filter { it.lengthMs > 0 }.mapNotNull { w ->
            w.name.substringBefore(" · S", "").takeIf { it.isNotEmpty() }?.let { it to (w.positionMs.toFloat() / w.lengthMs).coerceIn(0f, 1f) }
        }.distinctBy { it.first }.toMap()
    }
    LaunchedEffect(Unit) {
        if (!state.showJustClosed) return@LaunchedEffect
        state.showJustClosed = false
        withFrameNanos { }
        withFrameNanos { }
        runCatching { resume.requestFocus() }
    }
    Column(fill()) {
        Heading((if (shown.size == 1) "1 series" else "${shown.size} series") + holdHint())
        ListingChips(watchedToo = false)
        // Until the remote is on a series in this list, the first one is told about, so the box is never empty.
        if (!LocalPhone.current) remember(shown, state.onShow) { state.onShow?.takeIf { s -> shown.any { it.id == s.id } } ?: shown.firstOrNull() }.let { sh ->
            StripWithTv { AboutStrip(sh?.name, sh?.about, sh?.poster.orEmpty(), sh?.let { if (it.id.startsWith(Catalogue.PREFIX)) "series" to it.id.removePrefix(Catalogue.PREFIX) else null }) }
        }
        val showRowTop = rowToTop(state.showGrid)
        RowsToTop { LazyVerticalGrid(
            columns = if (LocalPhone.current) GridCells.Adaptive(104.dp) else GridCells.Fixed(5),
            state = state.showGrid,
            modifier = Modifier.fillMaxSize().focusRestorer(),
            contentPadding = PaddingValues(4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(shown, key = { _, s -> s.id }) { i, show ->
                val key = "show:" + show.id
                Poster(
                    show.name, show.poster,
                    {
                        state.resumeKey = key
                        scope.launch { state.episodeList.scrollToItem(0) }
                        state.openShow = show
                    },
                    if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                    favourite = Favourites.key(show) in favs,
                    onHold = { favourites.toggle(Favourites.key(show)) },
                    onFocus = { state.onShow = show; showRowTop(i) },
                    progress = partWay[show.name],
                    rating = ratingOf(show.about.rating),
                    lookup = "series",
                )
            }
        } }
    }
}

@Composable
private fun Pane.EpisodePage(
    show: Show,
    account: Account?,
    state: BrowseState,
    resume: FocusRequester,
    finder: (String, String, Int?, Int?) -> (suspend () -> Search)?,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    /** The provider's series, so another series an actor was in opens the provider's own copy when it has one. */
    shows: List<Show> = emptyList(),
    /** For the star on the series' page. */
    favourites: Favourites? = null,
) {
    BackHandler { closeShowPage(state) }
    // Cast: who is in it (from TVmaze), then the other series one of them was in.
    val castContext = LocalContext.current
    var castAsked by remember(show.id) { mutableStateOf(false) }
    var castList by remember(show.id) { mutableStateOf<List<Credits.Role>?>(null) }
    var castPerson by remember(show.id) { mutableStateOf<Credits.Role?>(null) }
    // The asks are put back to nothing only after the answer comes, as on a film's page. Putting them back first
    // stopped the asking before TVmaze answered, so "Asking TVmaze who is in it…" was all that ever showed
    // (Kevin, 17 December 2026: "doesn't work").
    LaunchedEffect(castAsked) {
        if (!castAsked) return@LaunchedEffect
        kueToast(castContext, "Asking TVmaze who is in it…", long = false)
        val imdb = if (show.id.startsWith(Catalogue.PREFIX)) show.id.removePrefix(Catalogue.PREFIX) else null
        val cast = withContext(Dispatchers.IO) {
            runCatching { Credits.seriesCast(show.name, imdb ?: AddOns.idFor("series", show.name)) }.getOrNull()
        }
        castAsked = false
        when {
            cast == null -> kueToast(castContext, "Couldn't reach TVmaze, where the cast is listed. Try again in a minute.")
            cast.isEmpty() -> kueToast(castContext, "TVmaze doesn't list the cast of " + show.name + ".")
            else -> castList = cast
        }
    }
    // The cast on its own sheet, with TVmaze's photos, and each person's other series on theirs (Kevin, 18 December 2026:
    // "the cast is just a list of names without photos"; the same sheets as a film's cast).
    val castNow = castList
    val personNow = castPerson
    if (personNow != null) SeriesPersonSheet(personNow, show, shows, state) { castPerson = null }
    else if (castNow != null) SeriesCastSheet(show.name, castNow, onPerson = { castPerson = it }) { castList = null }

    val loaded by produceState<Result<List<Episode>>?>(state.loadedEpisodes[show.id]?.let { Result.success(it) }, show.id) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                when {
                    // A series from a catalogue: its episodes come from the film index. When your provider has the same
                    // series, each episode it has plays from your provider (Kevin, 18 December 2026, A Place in the Sun:
                    // "Provider does have it ... but it is not picking up"); the add-ons are still asked first.
                    show.id.startsWith(Catalogue.PREFIX) -> {
                        val index = AddOns.episodes(show.id.removePrefix(Catalogue.PREFIX)).orEmpty()
                        // The same name and a year within two of it: by name alone, the provider's A Place in the Sun (the
                        // 2000 property show) was joined to an Italian drama of that name from 1996 (seen on Kevin's TV).
                        val twin = if (account == null) null else shows.firstOrNull { !it.id.startsWith(Catalogue.PREFIX) && Credits.plain(it.name) == Credits.plain(show.name) && closeYears(it.about.year, show.about.year) }
                        val own = if (twin == null || account == null) emptyList() else runCatching { Provider.episodes(account, twin.id) }.getOrDefault(emptyList())
                        if (twin != null) Report.note("Series", show.name + ": your provider has it too, " + own.size + " episodes")
                        val byNumber = own.associateBy { it.season to it.number }
                        val joined = index.map { e -> byNumber[e.season to e.number]?.let { o -> e.copy(url = o.url) } ?: e }
                        val merged = joined + own.filter { o -> index.none { it.season == o.season && it.number == o.number } }
                        when {
                            merged.isNotEmpty() -> Result.success(merged.sortedWith(compareBy({ it.season }, { it.number })))
                            else -> Result.failure(ProviderProblem("Couldn't load the episodes for this series. Check the internet and try again."))
                        }
                    }
                    account == null -> Result.failure(ProviderProblem("Couldn't load the episodes for this series."))
                    else -> {
                        // Your provider gives no episodes (some series it lists only point at streams): the film index's
                        // episodes for the same series, played from the add-ons.
                        val own = runCatching { Provider.episodes(account, show.id) }.getOrDefault(emptyList())
                        if (own.isNotEmpty()) Result.success(own)
                        else AddOns.seriesByName(show.name)?.let { AddOns.episodes(it.id) }?.takeIf { it.isNotEmpty() }
                            ?.also { Report.note("Series", show.name + ": no episodes from the provider; " + it.size + " from the movie index") }
                            ?.let { Result.success(it) }
                            ?: Result.success(own)
                    }
                }
            } catch (e: ProviderProblem) {
                Result.failure(e)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Result.failure(ProviderProblem("Couldn't load the episodes for this series."))
            }
        }
        value?.getOrNull()?.let { state.loadedEpisodes[show.id] = it }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(loaded != null) {
        if (loaded == null) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        val back = state.resumeKey?.startsWith("episode:") == true && runCatching { resume.requestFocus() }.getOrDefault(false)
        if (!back) runCatching { first.requestFocus() }
    }

    // The series' own page (Kevin, 25 November 2026, from his pictures of another app): its wide picture across the top,
    // its name, rating, what it is about and the buttons; under them a row of episode pictures for each season, then
    // more like it. Order, cast and downloading the next episodes are under the "more" button.
    val context = LocalContext.current
    val result = loaded
    val episodes = result?.getOrNull().orEmpty()
    val watchedNow = Watched.changes
    val placesNow = Positions.changes
    val playables = remember(episodes, finder) {
        episodes.map { Playable(show.name + " · S" + it.season + " E" + it.number, it.url, find = finder("series", show.name, it.season, it.number), poster = show.poster) }
    }
    val seriesPoster by produceState(show.poster, show.id) {
        if (value.isBlank()) value = withContext(Dispatchers.IO) { PosterLookup.poster("series", show.name) }
    }
    val indexPictures by produceState(emptyMap<Pair<Int, Int>, String>(), show.id, episodes) {
        if (episodes.any { it.image.isBlank() }) value = withContext(Dispatchers.IO) { PosterLookup.episodePictures(show.name) }
    }
    // When no list has a picture for an episode, the series' own wide picture stands in, before its poster (Kevin, 18
    // December 2026, A Place in the Sun: neither the film index nor TVmaze has a picture for any of its episodes).
    val seriesWide by produceState("", show.id) {
        value = withContext(Dispatchers.IO) {
            val url = Backdrops.of("series", show.name, if (show.id.startsWith(Catalogue.PREFIX)) show.id.removePrefix(Catalogue.PREFIX) else null)
            // Only a picture that is really there: an address with nothing behind it left the episodes blank.
            if (url.isBlank()) "" else runCatching {
                Provider.http.newCall(okhttp3.Request.Builder().url(url).head().build()).execute().use { if (it.isSuccessful) url else "" }
            }.getOrDefault("")
        }
    }
    val pictureOf: (Episode) -> String = { e -> e.image.ifBlank { indexPictures[e.season to e.number].orEmpty() }.ifBlank { seriesWide }.ifBlank { seriesPoster } }
    val newest = remember(Listing.changes, show.id) { EpisodeOrder.newestFirst(context, show.id) }
    // Seasons newest first or oldest first, as chosen for the series; the episodes in each in their own order.
    val seasons = remember(episodes, newest) {
        episodes.withIndex().groupBy { it.value.season }.toList().sortedBy { if (newest) -it.first else it.first }
    }
    // Play: the first episode not watched yet, in the series' own order; the first of all when every one is.
    val next = remember(episodes, watchedNow) { episodes.indexOfFirst { !Watched.isWatched(context, it.url) }.takeIf { it >= 0 } ?: 0 }
    val isFavourite = favourites?.let { Favourites.key(show) in it.keys } == true
    // Everything that was under "more", on the page itself, as on a film's page (Kevin, 20 December 2026: "Series should
    // obviously work in the same way as films ... They should be consistent").
    val toFetch = episodes.filter { it.url.isNotBlank() && !Watched.isWatched(context, it.url) }.take(5)
    val places = state.showPlaces?.takeIf { it.first == show.id }?.second.orEmpty()
    // Play asks how when there is more than one way, as on a film's page: the next episode here, or the other places.
    var seriesChoosing by remember(show.id) { mutableStateOf(false) }
    if (seriesChoosing) OptionsBox(
        show.name,
        listOfNotNull(episodes.getOrNull(next)?.let { e -> ("Play S" + e.season + " E" + e.number + " here") to { onPlay(playables, next, false, "episode:" + e.id) } }) +
            places.map { placeChoice(it.first) to it.second },
    ) { seriesChoosing = false }
    // Wikipedia's facts for the series, with its ratings first.
    val page = rememberFacts(
        show.id, if (show.id.startsWith(Catalogue.PREFIX)) show.id.removePrefix(Catalogue.PREFIX) else null, show.name,
        Regex("\\d{4}").find(show.about.year)?.value?.toIntOrNull() ?: yearInName(show.name), series = true, shown = ratingOf(show.about.rating),
    )
    val facts = page.facts
    val alike = remember(show.id, shows) { shows.filter { it.categoryId == show.categoryId && it.id != show.id }.sortedByDescending { ratingOf(it.about.rating) }.take(24) }
    TitlePage(
        name = show.name,
        badge = certificateIn(facts),
        scores = page.scores,
        about = show.about,
        type = "series",
        imdb = if (show.id.startsWith(Catalogue.PREFIX)) show.id.removePrefix(Catalogue.PREFIX) else null,
        poster = seriesPoster,
        catalogue = if (show.id.startsWith(Catalogue.PREFIX)) "series" to show.id.removePrefix(Catalogue.PREFIX) else null,
        modifier = fill(),
        first = first,
        buttons = { focusFirst ->
            HeroButton(KueSettings.Icons.BACK, null, { closeShowPage(state) }, if (episodes.isEmpty()) focusFirst else Modifier)
            if (episodes.isNotEmpty()) {
                val e = episodes[next]
                val playNext = { onPlay(playables, next, false, "episode:" + e.id) }
                HeroButton(KueSettings.Icons.PLAY, "Play S" + e.season + " E" + e.number, { if (places.isEmpty()) playNext() else seriesChoosing = true }, focusFirst, main = true)
            } else if (places.isNotEmpty()) HeroButton(KueSettings.Icons.PLAY, "Play", { seriesChoosing = true }, focusFirst, main = true)
            val trailer = show.about.trailer
            if (!trailer.isNullOrBlank()) HeroButton(KueSettings.Icons.VIDEO, "Trailer", { if (!openTrailer(context, trailer)) kueToast(context, "Nothing on this device can play YouTube trailers.") })
            if (favourites != null) HeroButton(KueSettings.Icons.STAR, null, { favourites.toggle(Favourites.key(show)) }, filled = isFavourite)
            HeroButton(KueSettings.Icons.ACCOUNT, "Cast", { castAsked = true })
        },
    ) {
        item(key = "actions") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                // Only with more than one season: it orders the seasons, so with one it changed nothing to see.
                if (seasons.size >= 2) item(key = "order") { KindChip("Seasons " + (if (newest) "newest first" else "oldest first"), false) { EpisodeOrder.set(context, show.id, !newest) } }
                if (toFetch.isNotEmpty()) item(key = "download") {
                    KindChip("⬇ Download the next " + (if (toFetch.size == 1) "episode" else toFetch.size.toString()), false) {
                        val problems = toFetch.mapNotNull { e -> Downloads.start(context, show.name + " · S" + e.season + " E" + e.number, e.url) }
                        kueToast(context, if (problems.size == toFetch.size) problems.first() else "Downloading " + (toFetch.size - problems.size) + " episodes, one after another. They will be in Recordings.")
                    }
                }
            }
        }
        when {
            result == null -> item(key = "loading") { Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AccentInk) } }
            result.getOrNull() == null -> item(key = "problem") { Note(result.exceptionOrNull()?.message ?: "Couldn't load the episodes for this series.") }
            episodes.isEmpty() -> item(key = "none") { Note(if (show.id.startsWith(Catalogue.PREFIX)) "No episodes are listed for this series." else "Your provider listed no episodes for this series.") }
        }
        for ((season, list) in seasons) {
            item(key = "season:$season") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Season $season", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, top = 8.dp))
                    val inOrder = if (newest) list.sortedByDescending { it.value.number } else list
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
                        items(inOrder, key = { it.value.id }) { (i, e) ->
                            val key = "episode:" + e.id
                            val watched = watchedNow >= 0 && Watched.isWatched(context, e.url)
                            EpisodeCard(
                                e, pictureOf(e), watched, if (placesNow >= 0) Positions.progress(context, e.url) else null,
                                { onPlay(playables, i, false, key) },
                                {
                                    Watched.set(context, e.url, !watched)
                                    kueToast(context, if (watched) "Marked as not watched." else "Marked as watched.", long = false)
                                },
                                if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                            )
                        }
                    }
                }
            }
        }
        if (alike.isNotEmpty()) item(key = "alike") {
            AlikeRow(alike.map { Triple(it.name, it.poster, ratingOf(it.about.rating)) }, lookup = "series") { i -> state.openShow = alike[i] }
        }
        factsItems(facts, "About the series") { state.personSheet = it }
    }
}

// --------------------------------------------------------------------------------------------- search

/**
 * Search: one box, and under it what matches in channels, films and series, in that order. OK on a
 * channel or film plays it; OK on a series opens its episodes.
 */
/**
 * KueTV's own keyboard for Search on a TV: the letters and numbers in a block, then Space, Delete and Clear. Each key
 * types the moment OK is pressed on it; what has been typed shows above, in the box.
 *
 * A cursor in the box (Kevin, 20 December 2026: "insert the cursor so that instead of clearing the whole thing I could
 * just put the James in before the surname"): Start, ◀ and ▶ move it, letters go in where it is, and Delete takes the
 * letter before it. Words put in from elsewhere (voice, a recent search) leave it at the end. Go searches at once and
 * takes the remote to the first result.
 */
@Composable
private fun TvKeyboard(text: String, onText: (String) -> Unit, modifier: Modifier, firstKey: FocusRequester? = null, onGo: (() -> Unit)? = null) {
    val rows = remember { listOf("abcdef", "ghijkl", "mnopqr", "stuvwx", "yz1234", "567890") }
    // Where the cursor is, for the words this keyboard last put in; other words have it at their end.
    var mine by remember { mutableStateOf(text) }
    var cursor by remember { mutableIntStateOf(text.length) }
    val at = if (text == mine) cursor.coerceIn(0, text.length) else text.length
    val put: (String, Int) -> Unit = { t, c -> mine = t; cursor = c; onText(t) }
    val move: (Int) -> Unit = { c -> mine = text; cursor = c.coerceIn(0, text.length) }
    val keyCap: @Composable RowScope.(String, Float, () -> Unit) -> Unit = { label, weight, act ->
        var focused by remember { mutableStateOf(false) }
        Box(
            Modifier.weight(weight).height(38.dp)
                .then(if (label == "A" && firstKey != null) Modifier.focusRequester(firstKey) else Modifier)
                .clip(RoundedCornerShape(10.dp))
                .background(if (focused) Accent else Panel)
                .onFocusChanged { focused = it.isFocused }
                .clickable(onClick = act),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, color = if (focused) Color.Black else Ink, fontSize = if (label.length == 1) 17.sp else 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(12.dp)).background(Panel).padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) Text("Search channels, movies, series and people", color = Soft, fontSize = 16.sp, maxLines = 2)
            else {
                // The cursor as a yellow bar; with the words too long for the box, the part around it shows.
                val before = text.substring(0, at)
                val after = text.substring(at)
                val shownBefore = if (before.length > 14 && after.length < 4) "…" + before.takeLast(14) else before
                androidx.compose.material3.Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        append(shownBefore)
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = Accent))
                        append("|")
                        pop()
                        append(after)
                    },
                    color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(Modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for (r in rows) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                for (c in r) keyCap(c.uppercase(), 1f) { put(text.substring(0, at) + c + text.substring(at), at + 1) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                // No space at the start, and never two together.
                keyCap("Space", 2f) {
                    if (at > 0 && text[at - 1] != ' ' && (at == text.length || text[at] != ' ')) put(text.substring(0, at) + " " + text.substring(at), at + 1)
                }
                keyCap("Delete", 2f) { if (at > 0) put(text.removeRange(at - 1, at), at - 1) }
                keyCap("Clear", 2f) { put("", 0) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                keyCap("Start", 2f) { move(0) }
                keyCap("◀", 1.5f) { move(at - 1) }
                keyCap("▶", 1.5f) { move(at + 1) }
                // Go: search now and go to the results (Kevin, 20 December 2026: "needs a go button when input finish").
                if (onGo != null) keyCap("Go", 2f) { onGo() }
            }
        }
    }
}

@Composable
private fun Pane.SearchPane(
    library: Library,
    state: BrowseState,
    resume: FocusRequester,
    finder: (String, String, Int?, Int?) -> (suspend () -> Search)?,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    onCat: (CatItem, String) -> Unit,
    favourites: Favourites,
    onOpenShow: (Show) -> Unit,
) {
    val login = library.account != null
    val favs = favourites.keys
    // Hold OK on a result: what can be done with it (favourites among them).
    var menuChannel by remember { mutableStateOf<ChannelGroup?>(null) }
    var menu by remember { mutableStateOf<Pair<String, List<Pair<String, () -> Unit>>>?>(null) }
    // What has been set for programmes to come, so their rows show it (Kevin, 21 December 2026: "Give colour to show set").
    val setContext = LocalContext.current
    val reminded = remember(Reminders.changes) { Reminders.all(setContext).map { it.id }.toSet() }
    val recorded = remember(TimedStore.changes) { TimedStore.all(setContext).map { it.id }.toSet() }
    val linksNow = SeriesLinks.changes
    val searchContext = LocalContext.current
    val mine = remember(MyCategories.changes) { MyCategories.all(searchContext) }
    menuChannel?.let { ch -> ChannelMenu(ch, login, favourites, mine, onClose = { menuChannel = null }) }
    menu?.let { (title, options) -> OptionsBox(title, options) { menu = null } }
    // Leaving Search: nothing of it stays at the side.
    DisposableEffect(Unit) { onDispose { state.searchInfo = null; state.searchKind = SEARCH_ALL } }
    // A finished search doesn't wait in the box for the next one (Kevin, 18 December 2026: "When it's completed a search
    // the box should clear for the next one"); it is kept in Recent searches. Coming back from a film or a person opened
    // from the results keeps them.
    LaunchedEffect(Unit) {
        if (!state.keepSearch && state.query.isNotEmpty()) state.query = ""
        state.keepSearch = false
    }
    val kind = state.searchKind
    // The words as someone in films, asked of Wikidata once typing stops. Only who they are is waited for here (two
    // quick look-ups); their films are found on their own sheet. Before, the films were found first, one list after
    // the other, and the person showed only when all four answers were in (Kevin, 18 December 2026: about a minute).
    // People whose name fits what is typed so far, narrowing as each letter goes in: those that no longer fit go at once,
    // and Wikidata is asked again once the typing pauses (Kevin, 18 December 2026: "tom hank" didn't show Tom Hanks).
    val people by produceState(emptyList<Credits.Person>(), state.query) {
        val q = state.query.trim()
        if (q.length < 3) { value = emptyList(); return@produceState }
        val words = Credits.nameWords(q)
        value = value.filter { p -> words.all { w -> Credits.nameWords(p.name).any { it.startsWith(w) } } }
        delay(450)
        val began = System.currentTimeMillis()
        val got = withContext(Dispatchers.IO) { runCatching { Credits.findPeople(q) } }
        got.getOrNull()?.let { value = it }
        Report.note("Search", "people for \"" + q + "\": " + (got.getOrNull()?.size ?: "failed") + " in " + (System.currentTimeMillis() - began) + " ms")
    }
    val personFound = people.isNotEmpty() && (kind == SEARCH_ALL || kind == "Movies")
    val wantLive = kind == SEARCH_ALL || kind == "Live TV"
    val wantFilms = kind == SEARCH_ALL || kind == "Movies"
    val wantShows = kind == SEARCH_ALL || kind == "Series"
    // Looked for once the typing pauses, away from the screen's own work: searching thousands of channels, films,
    // series and guide entries at each letter held the screen up while typing, and the TV could close KueTV.
    var settled by remember { mutableStateOf(state.query) }
    LaunchedEffect(state.query) {
        if (state.query.trim().length >= 2) delay(350)
        settled = state.query
    }
    val found by produceState(Found(emptyList(), emptyList(), emptyList()), library, settled) {
        value = withContext(Dispatchers.Default) { runCatching { Finder.search(library, settled) }.getOrDefault(Found(emptyList(), emptyList(), emptyList())) }
    }
    val asked = settled.trim()
    // The catalogues are asked too, once the typing has stopped for a moment. Null while they are being asked.
    val more by produceState<Pair<List<CatItem>, List<CatItem>>?>(null, asked) {
        value = null
        if (asked.length < 3) { value = emptyList<CatItem>() to emptyList(); return@produceState }
        delay(700)
        value = withContext(Dispatchers.IO) { runCatching { AddOns.search("movie", asked).take(20) to AddOns.search("series", asked).take(20) }.getOrDefault(emptyList<CatItem>() to emptyList()) }
    }
    // The streaming apps too: which of them has it, from JustWatch (Kevin, 16 December 2026). Null while asked.
    val appContext = LocalContext.current.applicationContext
    val streaming by produceState<List<StreamingSearch.Offer>?>(null, asked) {
        value = null
        if (asked.length < 3) { value = emptyList(); return@produceState }
        delay(700)
        value = withContext(Dispatchers.IO) { runCatching { StreamingSearch.search(appContext, asked) }.getOrDefault(emptyList()) }
    }
    // The same title from two catalogues shows once (twice, it would crash the list).
    val moreFilms = remember(more) { more?.first.orEmpty().distinctBy { it.id } }
    val moreShows = remember(more) { more?.second.orEmpty().distinctBy { it.id } }
    // One row for each channel found, as in Live TV, whichever of its versions matched.
    val channelsFound = remember(found) { found.channels.mapNotNull { library.groupOf[it.id] }.distinctBy { it.id } }
    // Programmes on TV by their title: in the guides read so far (your provider's, and the free ones). The same
    // programme in two guides shows once (twice, it crashed the list).
    val onTv by produceState(emptyList<Pair<ChannelGroup, Programme>>(), library, asked, FreeGuides.changes) {
        value = withContext(Dispatchers.Default) {
            runCatching { searchGuides(library, asked, System.currentTimeMillis()).distinctBy { (g, p) -> g.id + ":" + p.startMs } }.getOrDefault(emptyList())
        }
    }
    // Cam copies left out unless asked for (Kevin, 20 December 2026: "cam streams should be default excluded from searches").
    val filmsAll = remember(found) { found.films.distinctBy { it.id } }
    val showsAll = remember(found) { found.shows.distinctBy { it.id } }
    val filmsFound = remember(filmsAll, state.searchCam) { if (state.searchCam) filmsAll else filmsAll.filterNot { isCam(it.name) } }
    val showsFound = remember(showsAll, state.searchCam) { if (state.searchCam) showsAll else showsAll.filterNot { isCam(it.name) } }
    val camsLeftOut = (filmsAll.size - filmsFound.size) + (showsAll.size - showsFound.size)
    val context = LocalContext.current
    // People go above everything when the words are someone's name, unless a channel, film or series is called exactly
    // that (Kevin, 20 December 2026: "Best guesses should be at top").
    val peopleFirst = remember(people, asked, found, more) {
        val wanted = Credits.plain(asked)
        val titled = channelsFound.any { Credits.plain(it.name) == wanted } || filmsFound.any { Credits.plain(it.name) == wanted } ||
            showsFound.any { Credits.plain(it.name) == wanted } || moreFilms.any { Credits.plain(it.name) == wanted } || moreShows.any { Credits.plain(it.name) == wanted }
        wantFilms && people.isNotEmpty() && Credits.namesAll(people[0].name, asked) && !titled
    }
    // The best guess's films are found while the results are looked at, so their sheet opens with them at once.
    LaunchedEffect(people.firstOrNull()?.id) {
        val id = people.firstOrNull()?.id ?: return@LaunchedEffect
        delay(400)
        withContext(Dispatchers.IO) { runCatching { Credits.filmsOf(id) } }
    }
    val firstResult = remember { FocusRequester() }
    val goScope = rememberCoroutineScope()
    // Go: look now, without waiting for the typing to pause, and take the remote to the first result once there is one.
    val go: () -> Unit = {
        val q = state.query.trim()
        if (q.length >= 2) {
            settled = state.query
            SearchHistory.add(context, state.query)
            goScope.launch {
                runCatching { state.searchList.scrollToItem(0) }
                // The results may still be on their way: tried for a few seconds.
                var landed = false
                for (n in 0 until 40) {
                    withFrameNanos { }
                    if (runCatching { firstResult.requestFocus() }.isSuccess) { landed = true; break }
                    delay(100)
                }
                if (!landed) kueToast(context, "Nothing found yet for \"" + q + "\".")
            }
        }
    }
    // A new search starts at the top of its results; while typing, results arriving keep it there.
    LaunchedEffect(asked) { runCatching { state.searchList.scrollToItem(0) } }
    // Kept in Search's history once the typing has stopped for a couple of seconds.
    LaunchedEffect(settled) {
        if (settled.trim().length < 2) return@LaunchedEffect
        delay(2_500)
        SearchHistory.add(context, settled)
    }
    val clockFmt = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK) }
    val dayFmt = remember { java.text.SimpleDateFormat("EEE", java.util.Locale.UK) }
    // TV: KueTV's own keyboard beside the results, so a letter goes in the moment OK is pressed. The TV's keyboard was
    // slow to come up and took the OK that opened it as an "a" (Kevin, 26 November 2026). The phone keeps its own.
    val phonePane = LocalPhone.current
    val phoneFocus = androidx.compose.ui.platform.LocalFocusManager.current
    // The mic, where this device listens for apps (a phone, a Google TV); Fire TV keeps its mic for Alexa.
    val listen = rememberVoice { state.query = it }
    // TV: the keyboard folds away to a narrow strip once the remote goes into the results, so they and their details
    // have the screen (Kevin, 17 December 2026: "The search page is dominated by the keyboard"). Left from the results
    // lands on the strip, which opens the keyboard again on its first key.
    var typing by remember { mutableStateOf(true) }
    LaunchedEffect(people, found, more, streaming) { if (typing || phonePane) runCatching { state.searchList.scrollToItem(0) } }
    val firstKey = remember { FocusRequester() }
    var reopen by remember { mutableStateOf(false) }
    LaunchedEffect(typing, reopen) {
        if (!typing || !reopen) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        runCatching { firstKey.requestFocus() }
        withFrameNanos { }
        reopen = false
    }
    Row(fill()) {
        if (!phonePane) {
            if (typing) TvKeyboard(state.query, { state.query = it }, Modifier.width(236.dp).fillMaxHeight().padding(end = 14.dp), firstKey, onGo = go)
            else {
                var onStrip by remember { mutableStateOf(false) }
                Column(
                    Modifier.width(64.dp).fillMaxHeight().padding(end = 12.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (onStrip) Accent else Panel)
                        .onFocusChanged { onStrip = it.isFocused; if (it.isFocused) { typing = true; reopen = true } }
                        .clickable(onClickLabel = "Type") { typing = true; reopen = true },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                ) {
                    SectionIcon(Section.SEARCH, if (onStrip) Color.Black else AccentInk, Modifier.size(26.dp))
                    Text("Type", color = if (onStrip) Color.Black else Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        // While the keyboard is opening, the results don't fold it away again. The strip goes as the keyboard comes, and
        // the TV handed the remote's place to the results in between, which folded the keyboard straight back into the
        // strip (Kevin, 18 December 2026: "it flickers but doesn't expand out").
        Column(Modifier.weight(1f).fillMaxHeight().onFocusChanged { if (it.hasFocus && !phonePane && !reopen) typing = false }) {
        // What to look for: everything, or only movies, series or live TV (each section's own Search starts on its kind).
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (k in SEARCH_KINDS) KindChip(k, k == kind) { state.searchKind = k }
            // The order of the movies and series found (Kevin, 20 December 2026: "results should be sortable IE new to old").
            Text("Sort", color = Soft, fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp))
            for (o in SEARCH_SORTS) KindChip(o, o == state.searchSort) { state.searchSort = o }
        }
        if (phonePane) OutlinedTextField(
            value = state.query,
            onValueChange = { state.query = it },
            label = { Text("Channels, movies, series, actors, directors", fontSize = 16.sp) },
            trailingIcon = if (listen != null) { { androidx.compose.material3.IconButton(onClick = listen) { KueIcon(Glyph.MIC, Ink, Modifier.size(26.dp)) } } } else null,
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge,
            // The phone keyboard's own Search key: looks now and puts the keyboard away.
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { phoneFocus.clearFocus(); go() }),
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        )
        when {
            state.query.trim().length < 2 -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Search finds people too, by name (Kevin, 18 December 2026: "Search needs to show you can search by name too").
                if (phonePane) Note("Type a channel, film or series, or an actor's or director's name: their films come up with their photo. Or tap the mic.") else {
                    if (listen != null) FocusRow("Search by voice", listen, look = Look.OTHER, below = "Say a channel, film or series")
                    Note("Type a channel, film or series, or an actor's or director's name: their films come up with their photo" + if (listen == null) ". Or say it into KueTV on your phone: Settings › Search the TV by voice." else ".")
                }
                // Favourite people: OK opens their sheet (Kevin, 18 December 2026: "add as favourite").
                val people = remember(FavouritePeople.changes) { FavouritePeople.all(context) }
                if (people.isNotEmpty()) {
                    Box(Modifier.padding(top = 14.dp)) { Heading("Your people") }
                    people.forEach { p ->
                        FocusRow(p.name, { state.personSheet = p }, leading = { PersonPhoto(p.photo) }, below = p.about.replaceFirstChar { it.uppercase() }.ifBlank { null })
                    }
                }
                // The searches made lately: OK searches again; the cross clears one, Clear all clears them all (Kevin, 17 December 2026).
                val history = remember(SearchHistory.changes) { SearchHistory.all(context) }
                if (history.isNotEmpty()) {
                    Box(Modifier.padding(top = 14.dp)) { Heading("Recent searches") }
                    history.forEach { q ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FocusRow(q, { state.query = q }, Modifier.weight(1f), look = Look.OTHER)
                            Spacer(Modifier.width(6.dp))
                            var onCross by remember(q) { mutableStateOf(false) }
                            Box(
                                Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).focusRing(onCross).background(if (onCross) Accent else Color.Transparent)
                                    .onFocusChanged { onCross = it.isFocused }.clickable(onClickLabel = "Clear") { SearchHistory.remove(context, q) },
                                contentAlignment = Alignment.Center,
                            ) { KueSettings.Icon(KueSettings.Icons.CROSS, 18.dp, if (onCross) Color.Black else Soft, 2.2f) }
                        }
                    }
                    FocusRow("Clear all", { SearchHistory.clear(context) }, look = Look.OTHER)
                }
            }
            !personFound && found.isEmpty && onTv.isEmpty() && more == null -> Note("Nothing in your provider's lists matches. Looking in the catalogues…")
            !personFound && found.isEmpty && onTv.isEmpty() && moreFilms.isEmpty() && moreShows.isEmpty() && streaming.orEmpty().isEmpty() -> Note("Nothing matches \"" + state.query.trim() + "\".")
            kind == "Live TV" && channelsFound.isEmpty() && onTv.isEmpty() -> Note("No channels or programmes match \"" + state.query.trim() + "\". Try All.")
            !personFound && kind == "Movies" && filmsFound.isEmpty() && more != null && moreFilms.isEmpty() && streaming != null && streaming.orEmpty().none { !it.show } -> Note("No movies match \"" + state.query.trim() + "\". Try All.")
            kind == "Series" && showsFound.isEmpty() && more != null && moreShows.isEmpty() && streaming != null && streaming.orEmpty().none { it.show } -> Note("No series match \"" + state.query.trim() + "\". Try All.")
            else -> LazyColumn(Modifier.fillMaxSize(), state = state.searchList) {
                // One row for each title, wherever it is: your provider, the catalogues and the streaming apps together,
                // its places under it, and OK choosing among them when there is more than one (Kevin, 16 December 2026:
                // "A grouping of results could be better displayed. The same show but from different places").
                val filmHits = LinkedHashMap<String, SearchHit>()
                val showHits = LinkedHashMap<String, SearchHit>()
                // The same title and year is one row; a title with no year joins the one row of that title that has.
                fun hit(into: LinkedHashMap<String, SearchHit>, name: String, year: String, info: InfoCard): SearchHit {
                    val t = StreamingSearch.titleKey(name)
                    // A series is one row when the years are within two of each other: the lists date a series
                    // differently (your provider's A Place in the Sun said 2002, the catalogues 2000, and it showed as
                    // two rows, so its episodes were looked for in the add-ons only; Kevin, 18 December 2026).
                    if (into === showHits && year.isNotBlank()) into.entries.firstOrNull { (key, h) -> key.substringBeforeLast('|') == t && h.year.isNotBlank() && closeYears(h.year, year) }
                        ?.let { return it.value }
                    // Matched on the year the row has now, not the one it started with: a row that started with no year
                    // and took 1952 from one catalogue no longer takes in another film of that name from 1958 (Kevin,
                    // 18 December 2026: The Quiet Man offered "The catalogues" twice, one of them a different film).
                    val k = "$t|$year".takeIf { it in into }
                        ?: into.entries.firstOrNull { (key, h) -> key.substringBeforeLast('|') == t && (year.isBlank() || h.year.isBlank() || h.year == year) }?.key
                        ?: "$t|$year"
                    return into.getOrPut(k) { SearchHit(StreamingSearch.bareTitle(name), year, info) }.also { if (it.year.isBlank()) it.year = year }
                }
                filmsFound.forEach { film ->
                    val key = "film:" + film.id
                    val favKey = Favourites.key(film, login)
                    val h = hit(filmHits, film.name, if (film.year > 0) film.year.toString() else "", InfoCard(film.name, film.poster, state.filmAbout[film.id] ?: About()))
                    // The add-ons are asked for the film of the row's year, when it has one: by name alone, "The Quiet Man"
                    // was taken for a 1958 film of that name (tt13857546), and the add-ons found nothing for it.
                    val play = {
                        val asked = if (h.year.isNotBlank() && !Regex("\\(\\d{4}\\)").containsMatchIn(film.name)) film.name + " (" + h.year + ")" else film.name
                        onPlay(listOf(Playable(film.name, film.url, find = finder("movie", asked, null, null), poster = film.poster)), 0, false, key)
                    }
                    // A second copy from your provider (another quality or language) is named, not "Your provider" again.
                    h.places += (if (h.places.any { it.first.startsWith("Your provider") }) "Your provider · " + film.name else "Your provider") to play
                    h.details = h.details ?: { state.resumeKey = key; state.openFilmCat = null; state.openFilm = film; state.backToSearch = true; state.section = Section.FILMS }
                    h.favourite = h.favourite || favKey in favs
                    h.resumeKey = h.resumeKey ?: key
                    h.hold = listOf("▶ Play" to play, (if (favKey in favs) "★ Remove from favourites" else "★ Add to favourites") to { favourites.toggle(favKey) })
                }
                showsFound.forEach { show ->
                    val favKey = Favourites.key(show)
                    val open = { state.resumeKey = "show:" + show.id; onOpenShow(show) }
                    val h = hit(showHits, show.name, show.about.year, InfoCard(show.name, show.poster, show.about))
                    h.places += (if (h.places.any { it.first.startsWith("Your provider") }) "Your provider · " + show.name else "Your provider") to open
                    h.favourite = h.favourite || favKey in favs
                    h.hold = listOf("Episodes" to open, (if (favKey in favs) "★ Remove from favourites" else "★ Add to favourites") to { favourites.toggle(favKey) })
                }
                moreFilms.forEach { film ->
                    val key = Catalogue.PREFIX + film.id
                    val h = hit(filmHits, film.name, film.about.year, InfoCard(film.name, film.poster, film.about, "movie" to film.id))
                    if (h.places.none { it.first == "The catalogues" }) h.places += "The catalogues" to { onCat(film, key) }
                    // The page opens on the film itself (before, only the catalogue's copy was set and no page opened).
                    h.details = h.details ?: { state.resumeKey = key; openCatFilm(state, film) }
                    h.resumeKey = h.resumeKey ?: key
                }
                moreShows.forEach { show ->
                    val h = hit(showHits, show.name, show.about.year, InfoCard(show.name, show.poster, show.about, "series" to show.id))
                    if (h.places.none { it.first == "The catalogues" }) h.places += "The catalogues" to { state.resumeKey = Catalogue.PREFIX + show.id; onOpenShow(catShow(show)) }
                }
                streaming.orEmpty().forEach { o ->
                    val h = hit(if (o.show) showHits else filmHits, o.title, o.year, InfoCard(o.title, o.poster, About(year = o.year)))
                    val service = StreamingSearch.serviceBase(o.service)
                    // Each app says whether it is on this device (Kevin, 20 December 2026: "Should say installed or not installed").
                    if (h.places.none { it.first.startsWith(service) }) h.places += (service + if (o.pkg != null) " (installed)" else " (not installed)") to { StreamingSearch.open(context, o) }
                }
                // A series the catalogues also list as a film, with no year or picture of its own as one, is the series:
                // its film row goes, so it shows once (Kevin, 21 December 2026, MobLand: "These should be linked").
                val seriesTitles = showHits.entries.associate { (k, h) -> k.substringBeforeLast('|') to h.year }
                filmHits.entries.removeAll { (k, h) ->
                    val seriesYear = seriesTitles[k.substringBeforeLast('|')] ?: return@removeAll false
                    h.places.all { it.first == "The catalogues" } && (h.year.isBlank() || seriesYear.isBlank() || closeYears(h.year, seriesYear))
                }
                // Where Go puts the remote: the first row shown.
                val firstBlock = when {
                    peopleFirst -> "people"
                    wantLive && channelsFound.isNotEmpty() -> "live"
                    wantLive && onTv.isNotEmpty() -> "tv"
                    wantFilms && people.isNotEmpty() -> "people"
                    wantFilms && filmHits.isNotEmpty() -> "Movies"
                    wantShows && showHits.isNotEmpty() -> "Series"
                    else -> ""
                }
                // Someone in films, when the words name them: their photo, what they are, and their films to pick from
                // (Kevin, 18 December 2026: "I like to sometimes search films by actor"). At the top when the words are
                // someone's name (Kevin, 20 December 2026: James Cameron was half way down).
                val peopleRows: () -> Unit = {
                    item(key = "h:people") { Box(Modifier.padding(top = if (peopleFirst) 0.dp else 14.dp)) { Heading("People") } }
                    itemsIndexed(people, key = { _, p -> "person:" + p.id }) { i, p ->
                        FocusRow(
                            p.name,
                            { state.personSheet = p },
                            if (i == 0 && firstBlock == "people") Modifier.focusRequester(firstResult) else Modifier,
                            leading = { PersonPhoto(p.photo) },
                            below = listOf(p.about.replaceFirstChar { it.uppercase() }, "OK for their films").filter { it.isNotBlank() }.joinToString(" · "),
                        )
                    }
                }
                if (peopleFirst && wantFilms) peopleRows()
                if (wantLive && channelsFound.isNotEmpty()) item(key = "h:live") { Heading("Channels") }
                itemsIndexed(if (wantLive) channelsFound else emptyList(), key = { _, c -> "live:" + c.id }) { i, channel ->
                    val key = "live:" + channel.id
                    FocusRow(
                        (if (channel.versions.any { Favourites.key(it.channel, login) in favs }) "★ " else "") + channel.name,
                        { onPlay(listOf(livePlayable(channel, library.account, library.serverAheadSec)), 0, true, key) },
                        (if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier).then(if (i == 0 && firstBlock == "live") Modifier.focusRequester(firstResult) else Modifier),
                        onFocus = { state.searchInfo = null },
                        onHold = { menuChannel = channel },
                        leading = { Logo(channel.logo) },
                    )
                }
                if (wantLive && onTv.isNotEmpty()) item(key = "h:tv") { Box(Modifier.padding(top = 14.dp)) { Heading("On TV") } }
                itemsIndexed(if (wantLive) onTv else emptyList(), key = { _, (g, p) -> "tv:" + g.id + ":" + p.startMs }) { i, (group, programme) ->
                    val now = System.currentTimeMillis()
                    val key = "tv:" + group.id + ":" + programme.startMs
                    val first = group.versions[group.start].channel
                    val onNow = programme.startMs <= now && programme.stopMs > now
                    val plan = Timed.make(group.name, programme.title.ifBlank { "Programme" }, first.url, programme.startMs, programme.stopMs)
                    val remind = Reminder.make(first.id, group.name, programme.title.ifBlank { "Programme" }, programme.startMs, programme.stopMs)
                    val setTo = when {
                        programme.startMs <= now -> ""
                        linksNow >= 0 && SeriesLinks.has(context, plan.channel, plan.title) -> "● Records every showing"
                        plan.id in recorded -> "● Set to record"
                        remind.id in reminded -> "● Reminder set"
                        else -> ""
                    }
                    val whenText = when {
                        onNow -> "On now"
                        dayName(now, ((midnightOf(programme.startMs, 0) - midnightOf(now, 0)) / DAY_MS).toInt()).let { it == "Today" || it == "Tomorrow" || it == "Yesterday" } ->
                            dayName(now, ((midnightOf(programme.startMs, 0) - midnightOf(now, 0)) / DAY_MS).toInt()) + " " + clockFmt.format(java.util.Date(programme.startMs))
                        else -> dayFmt.format(java.util.Date(programme.startMs)) + " " + clockFmt.format(java.util.Date(programme.startMs))
                    }
                    FocusRow(
                        programme.title,
                        {
                            val account = library.account
                            val kept = group.versions.firstOrNull { it.channel.catchupDays > 0 }?.channel
                            when {
                                onNow -> onPlay(listOf(livePlayable(group, account, library.serverAheadSec)), 0, true, key)
                                // Programmes to come: OK (or holding it) shows the choices, each saying whether it is set
                                // (Kevin, 21 December 2026: no more stepping through them by pressing OK again).
                                programme.startMs > now -> menu = programme.title to laterChoices(context, plan, remind, clockFmt.format(java.util.Date(programme.startMs)), first.id)
                                account != null && kept != null && programme.startMs >= now - kept.catchupDays * DAY_MS ->
                                    onPlay(listOf(catchupPlayable(group.name, account, kept.id, programme, library.serverAheadSec)), 0, false, key)
                                else -> kueToast(context, "Your provider keeps no catch-up for this.")
                            }
                        },
                        (if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier).then(if (i == 0 && firstBlock == "tv") Modifier.focusRequester(firstResult) else Modifier),
                        chosen = setTo.isNotEmpty(),
                        onHold = if (programme.startMs > now) ({ menu = programme.title to laterChoices(context, plan, remind, clockFmt.format(java.util.Date(programme.startMs)), first.id) }) else null,
                        leading = { Logo(group.logo) },
                        below = (if (setTo.isNotEmpty()) "$setTo · " else "") + group.name + " · " + whenText +
                            if (onNow) "" else if (programme.startMs > now) (if (setTo.isEmpty()) " · OK to set a reminder or record" else " · OK to change") else " · OK for catch-up",
                    )
                }
                if (!peopleFirst && wantFilms && people.isNotEmpty()) peopleRows()
                val sorted: (LinkedHashMap<String, SearchHit>) -> List<Map.Entry<String, SearchHit>> = { m -> sortHits(m.entries.toList(), state.searchSort, { it.value.title }, { it.value.year }) }
                for ((heading, hits) in listOf("Movies" to (if (wantFilms) sorted(filmHits) else emptyList()), "Series" to (if (wantShows) sorted(showHits) else emptyList()))) {
                    if (hits.isNotEmpty()) item(key = "h:" + heading) { Box(Modifier.padding(top = 14.dp)) { Heading(heading) } }
                    itemsIndexed(hits, key = { _, e -> heading + ":" + e.key }) { i, e ->
                        val h = e.value
                        val resumeHere = h.resumeKey
                        val places = h.places.map { it.first.substringBefore(" · ") }.distinct().joinToString(" · ") + if (h.places.size > 1) " · OK to choose" else ""
                        // Each result with its poster, and on a phone what it is too (Kevin, 17 December 2026: "bring up
                        // posters and info for search results"). The TV shows the rest beside the list.
                        val about = h.info.about
                        val info = if (!LocalPhone.current) "" else listOf(
                            about.line.ifBlank { h.year },
                            about.plot.trim().let { if (it.length > 140) it.take(140).substringBeforeLast(' ') + "…" else it },
                        ).filter { it.isNotBlank() }.joinToString("\n")
                        FocusRow(
                            (if (h.favourite) "★ " else "") + h.title + if (h.year.isBlank()) "" else " (" + h.year + ")",
                            {
                                val details = h.details
                                if (heading == "Movies" && details != null) {
                                    // The film's own page first, with everything about it; Play there looks for the streams
                                    // (Kevin, 20 December 2026: "The film splash screen should come up before the search for
                                    // stream"). The other places it can be watched go on the page.
                                    details()
                                    val id = state.openFilm?.id
                                    if (id != null) {
                                        val playsHere = if (id.startsWith(Catalogue.PREFIX)) "The catalogues" else "Your provider"
                                        state.filmPlaces = id to h.places.filter { it.first != playsHere }
                                    }
                                } else if (heading == "Series" && h.places.any { it.first == "Your provider" || it.first == "The catalogues" }) {
                                    // A series likewise: its own page first, your provider's copy before the catalogues', the
                                    // other places on the page.
                                    val here = h.places.firstOrNull { it.first == "Your provider" } ?: h.places.first { it.first == "The catalogues" }
                                    here.second()
                                    state.backToSearch = true
                                    state.openShow?.id?.let { id -> state.showPlaces = id to h.places.filter { it !== here } }
                                } else if (h.places.size == 1) h.places[0].second()
                                else menu = h.title to (h.places.toList() + listOfNotNull(details?.let { "Details, cast and director" to it }))
                            },
                            (if (resumeHere != null && resumeHere == state.resumeKey) Modifier.focusRequester(resume) else Modifier)
                                .then(if (i == 0 && firstBlock == heading) Modifier.focusRequester(firstResult) else Modifier),
                            onFocus = { state.searchInfo = InfoCard(h.title, h.info.poster, h.info.about, h.info.catalogue, if (heading == "Movies") "movie" else "series", h.places.map { it.first }) },
                            onHold = h.hold?.let { list -> { menu = h.title to list } },
                            leading = {
                                val open = h.details ?: if (heading == "Series") h.places.firstOrNull { it.first == "Your provider" || it.first == "The catalogues" }?.second else null
                                Box(if (open != null) Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = "Details", onClick = open) else Modifier) {
                                    SearchPoster(h.info.poster, h.title, if (heading == "Movies") "movie" else "series")
                                }
                            },
                            below = if (info.isEmpty()) places else info + "\n" + places,
                        )
                    }
                }
                if ((wantFilms || wantShows) && (camsLeftOut > 0 || state.searchCam)) item(key = "cam") {
                    Box(Modifier.padding(top = 14.dp)) {
                        FocusRow(
                            if (state.searchCam) "Leave out cam copies" else if (camsLeftOut == 1) "1 cam copy left out" else "$camsLeftOut cam copies left out",
                            { state.searchCam = !state.searchCam },
                            look = Look.OTHER,
                            below = if (state.searchCam) "Cam copies are filmed in a cinema" else "Filmed in a cinema. OK to show them",
                        )
                    }
                }
                if ((wantFilms || wantShows) && (more == null || streaming == null)) item(key = "h:looking") { Box(Modifier.padding(top = 14.dp)) { Heading("Looking in the catalogues and streaming apps…") } }
            }
        }
    }
    }
}

/** One of Search's kinds (All, Movies, Series, Live TV): yellow while the remote is on it, outlined while chosen. */
@Composable
private fun KindChip(text: String, chosen: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.clip(RoundedCornerShape(20.dp))
            .background(if (focused) Accent else if (chosen) Looks.nowCell else Panel)
            .border(if (chosen && !focused) 2.dp else 0.dp, if (chosen && !focused) Accent else Color.Transparent, RoundedCornerShape(20.dp))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (focused) Color.Black else Ink, fontSize = 16.sp, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal, maxLines = 1) }
}

/** One title in Search's results, with every place it was found: your provider, the catalogues, the streaming apps. */
private class SearchHit(val title: String, var year: String, val info: InfoCard) {
    val places = ArrayList<Pair<String, () -> Unit>>()
    var favourite = false
    /** Its own page: the details, the cast and the director (Kevin, 18 December 2026: tap the poster for them). */
    var details: (() -> Unit)? = null
    var hold: List<Pair<String, () -> Unit>>? = null
    var resumeKey: String? = null
}

/**
 * Programmes whose title has [asked] in it, in the guides read so far: the provider's, and the free UK and Irish ones.
 * From the start of yesterday to a week ahead, soonest first, each channel's showing once; at most 40.
 */
internal fun searchGuides(library: Library, asked: String, now: Long): List<Pair<ChannelGroup, Programme>> {
    if (asked.trim().length < 3) return emptyList()
    val word = asked.trim()
    val from = midnightOf(now, -1)
    val out = ArrayList<Pair<ChannelGroup, Programme>>()
    for ((id, list) in NowNext.everyKept()) {
        val group = library.groupOf[id] ?: continue
        list.filter { it.title.contains(word, ignoreCase = true) && it.stopMs > from }.forEach { out += group to it }
    }
    val byKey = library.groups.groupBy { FreeGuides.key(it.name) }
    for ((key, list) in FreeGuides.everything()) {
        val group = byKey[key]?.firstOrNull() ?: continue
        list.filter { it.title.contains(word, ignoreCase = true) && it.stopMs > from }.forEach { out += group to it }
    }
    // Showings now and later first, then those already gone (for catch-up).
    return out.distinctBy { it.first.id + ":" + it.second.startMs }
        .sortedWith(compareBy({ it.second.stopMs <= now }, { if (it.second.stopMs <= now) -it.second.startMs else it.second.startMs }))
        .take(40)
}

// --------------------------------------------------------------------------------------------- TV apps

/**
 * TV apps: the free UK and Irish players. Each row says whether the app is on this TV. OK opens it
 * if it is, or the TV's app store on a search for it if not. Back in the other app returns here.
 */
@Composable
private fun Pane.TvAppsPane() {
    val context = LocalContext.current
    // Looked at again each time KueTV comes back to the front, so an app just installed shows as installed.
    val found by produceState<List<TvAppsOnDevice.Found?>?>(null, Resumes.count) {
        value = withContext(Dispatchers.IO) { TvAppsOnDevice.find(context.applicationContext) }
    }
    Column(fill()) {
        val here = remember(Weather.country) { TvAppList.countryOf(AerialLists.country(context)) }
        Heading("TV apps · these play in their own apps" + (here?.let { " · in your country ($it) first" } ?: ""))
        val apps = found
        if (apps == null) {
            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AccentInk) }
            return@Column
        }
        // In the order of where this device is (Kevin, 20 December 2026: "The app order should be down to your location"):
        // its country's players, then the streaming services, then every other country's; in each, those installed first.
        // Where it is: its rough location (as for the weather), else where it was last found, else its country setting.
        val order = remember(apps, here) {
            TvAppList.all.indices.sortedWith(compareBy({ i ->
                when (val c = TvAppList.all[i].country) {
                    here -> 0
                    TvAppList.STREAMING -> 1
                    else -> 2 + TvAppList.countries.indexOf(c)
                }
            }, { i -> if (apps.getOrNull(i) != null) 0 else 1 }))
        }
        LazyColumn(Modifier.fillMaxSize().focusRestorer()) {
            items(order, key = { TvAppList.all[it].title }) { i ->
                val app = TvAppList.all[i]
                val installed = apps.getOrNull(i)
                TvAppRow(
                    title = app.title,
                    line = (if (installed != null) "Installed · OK opens it" else "Not installed · OK finds it in the app store") + if (app.country == here) "" else " · " + app.country,
                    icon = installed?.icon,
                    onClick = {
                        val opened = if (installed != null) TvAppsOnDevice.open(context, installed.packageName) else { HomeGuard.pause(); TvAppsOnDevice.openStore(context, app) }
                        if (!opened) kueToast(context, "Couldn't open the app or the app store.")
                    },
                )
            }
        }
    }
}

@Composable
private fun TvAppRow(title: String, line: String, icon: android.graphics.Bitmap?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .focusRing(focused)
            .background(if (focused) Accent else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Looks.faint), contentAlignment = Alignment.Center) {
            if (icon != null) {
                val picture = remember(icon) { icon.asImageBitmap() }
                Image(bitmap = picture, contentDescription = null, modifier = Modifier.fillMaxSize())
            } else {
                Text("▶", color = if (focused) Color.Black else Soft, fontSize = 24.sp)
            }
        }
        Column {
            Text(title, color = if (focused) Color.Black else Ink, fontSize = Sizes.ROW, fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, color = if (focused) Color.Black else Soft, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// --------------------------------------------------------------------------------------------- recordings

private fun sizeText(bytes: Long): String =
    if (bytes >= 1024L * 1024 * 1024) String.format(java.util.Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    else (bytes / (1024 * 1024)).coerceAtLeast(1).toString() + " MB"

/**
 * Recordings: the ones still on this TV or phone first, then the ones in Google Drive. OK plays one.
 * Each row says where the recording is and, while it is being copied to Drive, how far it has got.
 */
@Composable
private fun Pane.RecordingsPane(
    state: BrowseState,
    resume: FocusRequester,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    val changes = Recordings.changes
    val drive = remember(changes) { Recordings.drive(context) }
    val canCopy = drive.isSetUp && drive.signedIn
    val here = remember(changes, Resumes.count) { Recordings.here(context) }
    // null while loading; a failure carries the sentence to show.
    val inDrive by produceState<Result<List<Drive.Saved>>?>(null, changes, Resumes.count) {
        value = if (!canCopy) Result.success(emptyList()) else withContext(Dispatchers.IO) {
            try {
                Result.success(drive.list())
            } catch (e: DriveProblem) {
                Result.failure(e)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Result.failure(DriveProblem("Couldn't list the recordings in Google Drive."))
            }
        }
    }
    val copying = Recordings.copying
    val saved = inDrive?.getOrNull().orEmpty()
    val title: (String) -> String = { it.removeSuffix(".ts") }
    // Deleting is a mode of its own, switched on by its own row, so a recording is never deleted by a slip.
    var deleting by remember { mutableStateOf(false) }
    if (deleting) BackHandler { deleting = false }
    val tell: (String) -> Unit = { kueToast(context, it) }
    val toCome = remember(TimedStore.changes, changes, Resumes.count) { TimedStore.all(context) }
    // Clearing out in one go (Kevin, 24 November 2026): every plan to record, series included, and every recording.
    // Each asks for a second OK, so one press never clears the lot.
    val links = remember(SeriesLinks.changes, deleting) { SeriesLinks.all(context) }
    var confirm by remember(deleting) { mutableStateOf("") }
    fun many(n: Int, one: String, more: String) = n.toString() + " " + if (n == 1) one else more
    val whenText = remember { java.text.SimpleDateFormat("EEE d MMM HH:mm", java.util.Locale.getDefault()) }
    val endText = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    // Videos other apps put on this device, playable here (Kevin, 21 December 2026). KueTV asks to see them the first
    // time the row is chosen.
    var allowed by remember { mutableStateOf(DeviceVideos.allowed(context)) }
    var showDevice by remember { mutableStateOf(false) }
    // The cloud recorder's recordings and what it is recording now, asked for each time Recordings is shown.
    var cloudAsk by remember { mutableIntStateOf(0) }
    val cloud by produceState<Result<Pair<List<CloudRecorder.Recording>, CloudRecorder.Status>>?>(null, CloudRecorder.changes, Resumes.count, changes, cloudAsk) {
        value = if (!CloudRecorder.isSet(context)) null
        else withContext(Dispatchers.IO) { runCatching { CloudRecorder.recordings(context) to CloudRecorder.status(context) } }
    }
    var cloudMenu by remember { mutableStateOf<Pair<String, List<Pair<String, () -> Unit>>>?>(null) }
    cloudMenu?.let { (t, o) -> OptionsBox(t, o) { cloudMenu = null } }
    var showNet by remember { mutableStateOf(false) }
    var videoMenu by remember { mutableStateOf<Pair<String, List<Pair<String, () -> Unit>>>?>(null) }
    videoMenu?.let { (t, o) -> OptionsBox(t, o) { videoMenu = null } }
    // Media servers on the Wi-Fi (a NAS's): found when asked, browsed on a sheet that remembers where it was.
    var servers by remember { mutableStateOf<List<Dlna.Server>?>(null) }
    var looking by remember { mutableStateOf(false) }
    var netServer by remember { mutableStateOf<Dlna.Server?>(null) }
    var netOpen by remember { mutableStateOf(false) }
    val netStack = remember { mutableStateListOf<Pair<String, String>>() }
    val lookForServers: () -> Unit = {
        if (!looking) {
            looking = true
            scope.launch {
                servers = withContext(Dispatchers.IO) { runCatching { Dlna.find(context) }.getOrDefault(emptyList()) }
                looking = false
            }
        }
    }
    val server = netServer
    if (netOpen && server != null) NetworkSheet(
        server, netStack,
        onPlay = { videos, i ->
            netOpen = false
            onPlay(videos.map { Playable(it.title, it.url) }, i, false, "net:" + videos[i].id)
        },
        onToTv = { v -> scope.launch { tell(withContext(Dispatchers.IO) { TvRemote.videoFromPhone(context, v.url, v.title) }) } },
    ) { netOpen = false }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        allowed = ok
        if (!ok) tell("KueTV wasn't allowed to see the videos. It can be allowed in the TV's settings, under Apps › KueTV › Permissions.")
    }
    val onDevice by produceState(emptyList<DeviceVideos.Video>(), allowed, Resumes.count, changes) {
        value = if (!allowed) emptyList() else withContext(Dispatchers.IO) { runCatching { DeviceVideos.list(context) }.getOrDefault(emptyList()) }
    }

    Column(fill()) {
        Heading("Recordings")
        when {
            !drive.isSetUp -> Note("Google Drive isn't set up in this copy of the app. Recordings stay here.")
            !drive.signedIn -> Note("Google Drive isn't signed in, so recordings stay here. Sign in under Settings.")
        }
        Recordings.problem?.let { Note(it) }
        Recordings.tidied?.let { Note(it) }
        inDrive?.exceptionOrNull()?.let { Note(it.message ?: "Couldn't list the recordings in Google Drive.") }
        if (here.isEmpty() && saved.isEmpty() && toCome.isEmpty() && inDrive != null) {
            Note(if (phone) "No recordings yet. While watching a live channel, tap the picture, then Record." else "No recordings yet. While watching a live channel, press ≡ on the remote to record it.")
        }
        if (deleting) Note((if (phone) "Tap a recording to delete it." else "OK on a recording deletes it.") + " Ones in Google Drive are deleted for good, so the space is freed straight away.")
        LazyColumn(Modifier.fillMaxSize().focusRestorer()) {
            // Videos on this device and on the network, at the top where they are seen, each opened when chosen (Kevin,
            // 21 December 2026: at the bottom, under every planned recording, they couldn't be found).
            if (!deleting) {
                item(key = "device:h") {
                    FocusRow((if (showDevice) "▾ " else "▸ ") + "Videos on this device", { showDevice = !showDevice }, look = Look.OTHER,
                        below = if (showDevice) "OK to fold away" else "Films and episodes other apps downloaded, or copied on")
                }
                if (PhoneShare.sharing.isNotEmpty()) item(key = "device:lending") {
                    FocusRow("Stop lending to the TV", { PhoneShare.stop(context) }, look = Look.OTHER, below = "The TV is playing " + PhoneShare.sharing + " from this phone")
                }
                if (showDevice) {
                if (!allowed) item(key = "device:ask") {
                    FocusRow("See the videos on this device", { ask.launch(DeviceVideos.permission) }, look = Look.OTHER,
                        below = "Films and episodes downloaded by other apps, or copied on. KueTV asks first.")
                } else if (onDevice.isEmpty()) item(key = "device:none") { Note("No videos on this device.") }
                else itemsIndexed(onDevice, key = { _, v -> "device:" + v.id }) { i, v ->
                    val playHere = { onPlay(onDevice.map { Playable(DeviceVideos.title(it.name), it.uri) }, i, false, "device:" + v.id) }
                    FocusRow(
                        DeviceVideos.title(v.name),
                        // On a phone: here, or on the TV (the phone lends the file over the Wi-Fi).
                        {
                            if (!phone) playHere() else videoMenu = DeviceVideos.title(v.name) to listOf(
                                "Play on this phone" to playHere,
                                "Play on the TV" to { scope.launch { tell(withContext(Dispatchers.IO) { PhoneShare.playOnTv(context, v.uri, DeviceVideos.title(v.name)) }) } },
                            )
                        },
                        below = listOf(
                            if (v.minutes > 0) "${v.minutes} min" else "",
                            if (v.bytes > 0) String.format(java.util.Locale.UK, "%.1f GB", v.bytes / 1e9) else "",
                            v.folder,
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                    )
                }
                }
                // A NAS or other media server on the Wi-Fi.
                item(key = "net:h") {
                    FocusRow((if (showNet) "▾ " else "▸ ") + "On your network (NAS)", { showNet = !showNet; if (!showNet) Unit else if (servers == null) lookForServers() }, look = Look.OTHER,
                        below = if (showNet) "OK to fold away" else "Videos on a NAS or computer on the Wi-Fi")
                }
                val found = servers
                if (showNet) item(key = "net:look") {
                    FocusRow(
                        if (looking) "Looking for media servers…" else if (found == null) "Look for media servers" else "Look again", lookForServers, look = Look.OTHER,
                        below = "A NAS or computer sharing its videos (its media server or DLNA switched on)",
                    )
                }
                if (showNet && found != null && found.isEmpty() && !looking) item(key = "net:none") {
                    Note("No media server found. On the NAS, switch on its media server (Synology: Media Server; others: DLNA or UPnP), on the same Wi-Fi.")
                }
                items(if (showNet) found.orEmpty() else emptyList(), key = { "net:" + it.control }) { sv ->
                    FocusRow(sv.name, {
                        if (netServer?.control != sv.control) { netStack.clear(); netStack.add("0" to sv.name) }
                        netServer = sv
                        netOpen = true
                    }, below = "OK to see its folders")
                }
            }
            // Recorded in the cloud: played straight from the cloud recorder, here or away.
            val c = cloud
            if (!deleting && c != null) {
                item(key = "cloud:h") { Box(Modifier.padding(top = 14.dp)) { Heading("In the cloud") } }
                val got = c.getOrNull()
                if (got == null) item(key = "cloud:fail") {
                    FocusRow("The cloud recorder didn't answer", { cloudAsk++ }, look = Look.OTHER, below = (c.exceptionOrNull()?.message ?: "") + " · OK to ask again")
                } else {
                    val (recs, status) = got
                    items(status.recording, key = { "cloud:now:" + it.id }) { n ->
                        FocusRow(n.title, { onPlay(listOf(Playable(n.title, CloudRecorder.videoUrl(context, n.id))), 0, false, "cloud:" + n.id) },
                            chosen = true, below = "● Recording in the cloud now · until " + endText.format(java.util.Date(n.untilMs)) + " · " + n.channel + " · OK to watch so far")
                    }
                    if (recs.isEmpty() && status.recording.isEmpty()) item(key = "cloud:none") {
                        Note("Nothing recorded in the cloud yet. " + status.plans + " set to record · " + status.freeGb + " GB free")
                    }
                    itemsIndexed(recs, key = { _, r -> "cloud:" + r.id }) { i, r ->
                        val play = {
                            scope.launch { withContext(Dispatchers.IO) { CloudRecorder.watched(context, r.id) } }
                            onPlay(recs.map { Playable(it.title, CloudRecorder.videoUrl(context, it.id)) }, i, false, "cloud:" + r.id)
                        }
                        val remove = {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { CloudRecorder.delete(context, r.id) }
                                tell(if (ok) "Deleted from the cloud: " + r.title else "The cloud recorder didn't delete it. Try again.")
                                cloudAsk++
                            }
                            Unit
                        }
                        FocusRow(
                            (if (r.watched) "" else "● ") + r.title, play,
                            onHold = { cloudMenu = r.title to listOf("Play" to play, "Delete from the cloud" to remove) },
                            below = "In the cloud · " + whenText.format(java.util.Date(r.startMs)) + " · " + r.channel +
                                (if (r.bytes > 0) String.format(java.util.Locale.UK, " · %.1f GB", r.bytes / 1e9) else "") + (if (phone) " · press and hold to delete" else " · hold OK to delete"),
                        )
                    }
                    if (status.failed.isNotEmpty()) item(key = "cloud:failed") { Note("Couldn't record: " + status.failed.takeLast(3).joinToString(", ")) }
                }
            }
            if (here.isNotEmpty() || saved.isNotEmpty() || toCome.isNotEmpty() || links.isNotEmpty()) item(key = "deleting") {
                FocusRow(if (deleting) "Finish deleting" else "Delete recordings", { deleting = !deleting }, look = Look.OTHER)
            }
            if (deleting) {
                val plans = toCome.filter { p -> !(if (p.whole) p.id == TimedService.wholeNow else p.id in TimedService.running) }
                if (plans.isNotEmpty() || links.isNotEmpty()) item(key = "all-plans") {
                    val what = listOfNotNull(
                        plans.size.takeIf { it > 0 }?.let { many(it, "planned recording", "planned recordings") },
                        links.size.takeIf { it > 0 }?.let { many(it, "series set to record", "series set to record") },
                    ).joinToString(" and ")
                    FocusRow(if (confirm == "plans") "OK again to take off $what" else "Take off every plan to record ($what)", {
                        if (confirm != "plans") confirm = "plans" else {
                            plans.forEach { TimedStore.remove(context, it) }
                            links.forEach { SeriesLinks.remove(context, it.channelName, it.title) }
                            confirm = ""
                            tell("Taken off: $what")
                        }
                    }, look = Look.OTHER)
                }
                // Not one being recorded or copied to Google Drive right now: those finish first.
                val doneHere = here.filter { it != Recordings.recordingNow && it !in Recordings.timedNow && Recordings.copying?.first != it.name }
                if (doneHere.isNotEmpty() || saved.isNotEmpty()) item(key = "all-recordings") {
                    val n = doneHere.size + saved.size
                    FocusRow(if (confirm == "recordings") "OK again to delete all " + many(n, "recording", "recordings") else "Delete all " + many(n, "recording", "recordings"), {
                        if (confirm != "recordings") confirm = "recordings" else {
                            confirm = ""
                            doneHere.forEach { it.delete() }
                            Recordings.changed()
                            if (saved.isNotEmpty()) scope.launch {
                                val failed = withContext(Dispatchers.IO) { saved.count { r -> runCatching { drive.remove(r.id) }.isFailure } }
                                tell(if (failed == 0) "All deleted." else many(failed, "recording", "recordings") + " in Google Drive couldn't be deleted. Try again in a minute.")
                                Recordings.changed()
                            } else tell("All deleted.")
                        }
                    }, look = Look.OTHER)
                }
            }
            // Programmes set to record that haven't been recorded yet. They are set from the TV Guide.
            itemsIndexed(toCome, key = { _, t -> "timed:" + t.id }) { _, plan ->
                val going = if (plan.whole) plan.id == TimedService.wholeNow else plan.id in TimedService.running
                ProgrammeRow(
                    whenText = if (plan.whole) (if (going) "Downloading now" else "Waiting to download") + (if (plan.title.isBlank()) "" else " · " + plan.channel) else (if (going) "Recording now · until " + endText.format(java.util.Date(plan.stopMs)) else "Will record" + (if (RecordOn.forHere(context, plan.where)) "" else " " + RecordOn.words(plan.where)) + " · " + whenText.format(java.util.Date(plan.startMs)) + " to " + endText.format(java.util.Date(plan.stopMs))) + " · " + plan.channel,
                    title = plan.title.ifBlank { plan.channel },
                    description = "",
                    onClick = {
                        when {
                            going -> tell("That one is being recorded now. It will be here when it finishes.")
                            deleting -> TimedStore.remove(context, plan)
                            else -> tell("That hasn't been recorded yet. To take it off, use Delete recordings.")
                        }
                    },
                )
            }
            itemsIndexed(here, key = { _, f -> "here:" + f.name }) { _, file ->
                val key = "rec:" + file.name
                val where = when {
                    file == Recordings.recordingNow || file in Recordings.timedNow -> "Recording now"
                    copying?.first == file.name -> "Copying to Google Drive · " + (copying?.second ?: 0) + "%"
                    canCopy -> "Waiting to copy to Google Drive"
                    else -> if (phone) "On this phone" else "On this TV"
                }
                ProgrammeRow(
                    whenText = where + " · " + sizeText(file.length()),
                    title = title(file.name),
                    description = "",
                    onClick = {
                        when {
                            !deleting -> onPlay(listOf(Playable(title(file.name), android.net.Uri.fromFile(file).toString())), 0, false, key)
                            file in Recordings.timedNow -> tell("That one is being recorded now.")
                            Recordings.copying?.first == file.name -> tell("That one is being copied to Google Drive. Delete it once it is there.")
                            else -> { file.delete(); Recordings.changed() }
                        }
                    },
                    modifier = if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                )
            }
            itemsIndexed(saved, key = { _, s -> "drive:" + s.id }) { _, recording ->
                val key = "rec:" + recording.id
                ProgrammeRow(
                    whenText = "In Google Drive · " + sizeText(recording.size),
                    title = title(recording.name),
                    description = "",
                    onClick = {
                        if (deleting) scope.launch {
                            val gone = withContext(Dispatchers.IO) { runCatching { drive.remove(recording.id) } }
                            if (gone.isFailure) tell((gone.exceptionOrNull() as? DriveProblem)?.message ?: "Couldn't delete that recording.")
                            Recordings.changed()
                        } else scope.launch {
                            val pass = withContext(Dispatchers.IO) { runCatching { drive.token() } }
                            val token = pass.getOrNull()
                            if (token != null) {
                                onPlay(listOf(Playable(title(recording.name), drive.playUrl(recording.id), headers = mapOf("Authorization" to "Bearer $token"))), 0, false, key)
                            } else {
                                val why = (pass.exceptionOrNull() as? DriveProblem)?.message ?: "Couldn't open Google Drive."
                                kueToast(context, why)
                                Recordings.changed()
                            }
                        }
                    },
                    modifier = if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                )
            }
        }
    }
}

/**
 * Signing in to Google Drive. The screen shows a short code; the user opens google.com/device on a
 * phone or computer, types it, and picks the Google account the recordings should go to.
 */
@Composable
private fun DriveSignInScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val drive = remember { Recordings.drive(context) }
    var attempt by remember { mutableIntStateOf(0) }
    var code by remember { mutableStateOf<Drive.Code?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    BackHandler { onDone() }

    LaunchedEffect(attempt) {
        code = null
        problem = null
        try {
            val asked = withContext(Dispatchers.IO) { drive.beginSignIn() }
            code = asked
            while (true) {
                delay((asked.intervalSec + 1) * 1000L)
                if (System.currentTimeMillis() > asked.expiresAtMs) throw DriveProblem("That code ran out of time. Start again.")
                // Google not answering one check is not the end of the sign-in: the code is still good, so keep
                // checking. It happens while KueTV sits behind the web page the code is being typed into.
                val finished = try {
                    withContext(Dispatchers.IO) { drive.checkSignIn(asked) }
                } catch (e: DriveProblem) {
                    if (!e.offline) throw e
                    false
                }
                if (finished) break
            }
            done = true
            Recordings.changed()
            Recordings.wake(context)
        } catch (e: CancellationException) {
            throw e
        } catch (e: DriveProblem) {
            Report.note("Drive", "sign-in stopped: " + e.message)
            problem = e.message
        } catch (e: Exception) {
            Report.note("Drive", "sign-in stopped: " + e.javaClass.name + " · " + e.message)
            problem = "Something went wrong signing in. Try again."
        }
        if (done) Report.note("Drive", "signed in")
    }

    val first = remember { FocusRequester() }
    val shown = code
    LaunchedEffect(done, problem, shown != null) {
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = if (phone) 12.dp else 220.dp), verticalArrangement = Arrangement.Center) {
        val line: @Composable (String) -> Unit = { Text(it, color = Soft, fontSize = Sizes.BODY, modifier = Modifier.padding(start = 16.dp)) }
        val big: @Composable (String) -> Unit = {
            Text(it, color = AccentInk, fontSize = Sizes.CODE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 14.dp))
        }
        Text("Google Drive", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, bottom = 22.dp))
        when {
            done -> {
                line("Signed in" + if (drive.email.isBlank()) "." else " as " + drive.email + ".")
                line("Recordings will be copied to the folder \"" + Drive.FOLDER + "\".")
                Spacer(Modifier.height(22.dp))
                FocusRow("Done", onDone, Modifier.focusRequester(first), look = Look.MAIN)
            }
            problem != null -> {
                Text(problem.orEmpty(), color = Ink, fontSize = Sizes.ROW, modifier = Modifier.padding(start = 16.dp, bottom = 26.dp))
                FocusRow("Try again", { attempt++ }, Modifier.focusRequester(first), look = Look.MAIN)
                Spacer(Modifier.height(8.dp))
                FocusRow("Back", onDone, look = Look.OTHER)
            }
            shown == null -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AccentInk) }
            else -> {
                line(if (phone) "The button below copies this code and opens this page:" else "On your phone or computer, open")
                big(shown.url.removePrefix("https://").removePrefix("www."))
                line(if (phone) "Paste the code there:" else "and type this code:")
                big(shown.userCode)
                line("Then choose the Google account your recordings should go to." + if (phone) " Come back here afterwards." else " This screen moves on by itself.")
                Spacer(Modifier.height(22.dp))
                if (phone) {
                    FocusRow("Copy the code and open the page", {
                        runCatching {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("KueTV code", shown.userCode))
                        }
                        runCatching {
                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(shown.url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }, look = Look.MAIN)
                    Spacer(Modifier.height(8.dp))
                }
                FocusRow("Cancel", onDone, Modifier.focusRequester(first), look = Look.OTHER)
            }
        }
    }
}

// --------------------------------------------------------------------------------------------- add-ons

/** What a film or episode uses to ask the add-ons for streams; null when no add-on gives streams. */
private fun streamFinder(addOns: List<AddOn>, type: String, name: String, season: Int?, episode: Int?, lang: Lang, knownId: String? = null): (suspend () -> Search)? {
    if (addOns.none { it.streams }) return null
    return { withContext(Dispatchers.IO) { AddOns.streamsFor(addOns, type, name, season, episode, lang, knownId) } }
}

/**
 * Before a provider's channel plays while recordings take every screen the provider allows: what is recording, and
 * the choice of stopping it to watch, watching anyway (it may keep stopping), or not.
 */
@Composable
private fun ScreenClashScreen(name: String, recs: List<Timed>, screens: Int, onStop: (List<Timed>) -> Unit, onWatch: () -> Unit, onCancel: () -> Unit) {
    val phone = LocalPhone.current
    BackHandler { onCancel() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
    }
    val what = recs.joinToString(", ") { it.channel + if (it.title.isNotBlank() && it.title != "recorded by time") " · " + it.title else "" }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("● Recording now", color = Accent, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
        Note(
            what + (if (recs.size == 1) " is" else " are") + " being recorded. Your provider allows " + (if (screens == 1) "1 screen" else "$screens screens") +
                " at once, and the recording is using " + (if (screens == 1) "it" else "them") + ", so $name may keep stopping and starting.",
        )
        Spacer(Modifier.height(8.dp))
        FocusRow("Stop the recording and watch $name", { onStop(recs) }, Modifier.focusRequester(first), look = Look.MAIN, below = "What it has recorded so far is kept in Recordings")
        FocusRow("Watch anyway", onWatch, look = Look.OTHER, below = "The recording carries on; both may stop and start")
        FocusRow("Cancel", onCancel, look = Look.OTHER)
        Note("What is set to record is in Recordings. In the TV Guide, OK on a later programme sets a reminder; OK again records it; a third time records every showing; a fourth sets nothing.")
    }
}

/** A film or episode that can play from two places: the user picks which. It opens on the one picked last time. */
@Composable
private fun CopyChoiceScreen(name: String, onAddOn: () -> Unit, onProvider: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    BackHandler { onCancel() }
    val last = remember { Choices.copyPick(context) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(name, color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp))
        Note("Which copy do you want to play?")
        Spacer(Modifier.height(8.dp))
        FocusRow("Add-on stream", onAddOn, if (last == 0) Modifier.focusRequester(first) else Modifier, look = if (last == 0) Look.MAIN else Look.OTHER)
        FocusRow("Your provider's copy", onProvider, if (last == 1) Modifier.focusRequester(first) else Modifier, look = if (last == 1) Look.MAIN else Look.OTHER)
        FocusRow("Cancel", onCancel, look = Look.OTHER)
        Note("The add-on stream tries the best one with subtitles first. If none of its streams play, it moves to your provider's copy by itself.")
    }
}

/**
 * Add-ons: the ones added, each with a row that removes it, and a box to add another by its link.
 * On a TV the link can be pasted on a phone instead: the TV shows an address to open on the same Wi-Fi.
 */
@Composable
private fun AddOnsScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    val addOns = remember(AddOnStore.changes) { AddOnStore.all(context) }
    var status by remember { mutableStateOf<Status?>(null) }
    // The add-on opened, by its link; null for the list.
    var opened by remember { mutableStateOf<String?>(null) }
    val backTo = remember { arrayOfNulls<String>(1) }
    BackHandler { onDone() }
    val checkAll: () -> Unit = { if (!Health.running) scope.launch(Dispatchers.IO) { runCatching { Health.runAddOns(context) } } }
    // Checked once when the screen opens.
    LaunchedEffect(Unit) { checkAll() }

    val one = addOns.firstOrNull { it.base == opened }
    if (one != null) {
        AddOnPage(one, onBack = { backTo[0] = one.base; opened = null }, onRemoved = { said -> status = said; opened = null })
        return
    }
    val first = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!phone) runCatching { if (backTo[0] != null) back.requestFocus() else first.requestFocus() }
    }
    Page("My add-ons", "Each add-on and how it did when last checked. OK on one opens it.", status) {
        FocusRow(
            if (Health.running) "Checking each add-on…" else "Check them all again", checkAll, Modifier.focusRequester(first), look = Look.OTHER,
            below = "Tick: working · !: answers, with a gap · Cross: not working",
        )
        if (addOns.isEmpty()) Note("No add-ons yet. Add an account, or add one by its link, from Settings › Movies and series › Accounts.")
        addOns.forEach { addOn ->
            val check = Health.results.firstOrNull { it.name == Health.addOnName(addOn) }
            FocusRow(
                markOf(check) + addOn.name, { opened = addOn.base },
                if (addOn.base == backTo[0]) Modifier.focusRequester(back) else Modifier,
                look = Look.OTHER, below = gives(addOn) + "  ·  " + verdict(check),
            )
        }
        FocusRow("‹ Back", onDone, look = Look.OTHER)
    }
}

/** One add-on on a page of its own: what it gives, each part's state, check it again, remove it. */
@Composable
private fun AddOnPage(addOn: AddOn, onBack: () -> Unit, onRemoved: (Status) -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Status?>(null) }
    BackHandler { if (confirming) confirming = false else onBack() }
    val check = Health.results.firstOrNull { it.name == Health.addOnName(addOn) }
    val inStremio = remember(Stremio.changes) { Stremio.key(context).isNotEmpty() }
    val first = remember { FocusRequester() }
    LaunchedEffect(confirming) {
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
    }
    Page(addOn.name, "Gives: " + gives(addOn) + ".", status) {
        if (confirming) {
            Note("Remove " + addOn.name + "?" + if (inStremio) " It also comes off your add-ons account, so it won't come back." else "")
            FocusRow("Yes, remove it", {
                confirming = false
                status = Status("Removing…", Status.BUSY)
                removeAddOn(context, scope, addOn) { said -> onRemoved(Status(said, if (said.startsWith("Couldn't") || said.contains("Couldn't")) Status.FAIL else Status.OK)) }
            }, Modifier.focusRequester(first), look = Look.MAIN)
            FocusRow("No, keep it", { confirming = false }, look = Look.OTHER)
            return@Page
        }
        Heading("How each part did when last checked")
        when {
            check == null && Health.running -> PartLine(Status.BUSY, "Being checked now…")
            check == null -> PartLine(Status.BUSY, "Not checked yet. Press Check again.")
            else -> check.detail.lines().filter { it.isNotBlank() }.forEach { line ->
                val kind = when { line.startsWith("✗") -> Status.FAIL; line.startsWith("!") -> Status.WARN; else -> Status.OK }
                PartLine(kind, line.drop(2))
            }
        }
        Spacer(Modifier.height(8.dp))
        FocusRow(
            if (Health.running) "Checking…" else "Check again",
            { if (!Health.running) scope.launch(Dispatchers.IO) { runCatching { Health.runAddOns(context) } } },
            Modifier.focusRequester(first), look = Look.OTHER,
        )
        // Its TV channels, tested one by one, then kept all, in part, or not at all (Kevin, 4 December 2026).
        AddOnChannelTest(addOn) { status = it }
        FocusRow("Remove " + addOn.name, { confirming = true }, look = Look.OTHER, below = if (inStremio) "From KueTV and from your add-ons account" else "From KueTV")
        FocusRow("‹ Back to my add-ons", onBack, look = Look.OTHER)
    }
}

/**
 * An add-on's TV channels on its page: test them all, then keep them all, keep only the ones that play, or pick
 * one by one (OK on a channel leaves it out or lets it back in). Shown only for an add-on that lists TV channels.
 */
@Composable
private fun AddOnChannelTest(addOn: AddOn, say: (Status) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hasTv = remember(addOn) { addOn.catalogues.any { AddOns.catalogueOf(addOn, it)?.type == "tv" } }
    if (!hasTv) return
    var channels by remember(addOn.base) { mutableStateOf<List<Channel>?>(null) }
    var results by remember(addOn.base) { mutableStateOf<List<AddOnChannels.Result>?>(null) }
    var done by remember(addOn.base) { mutableStateOf(0) }
    var testing by remember(addOn.base) { mutableStateOf(false) }
    val out = remember(AddOnChannels.changes) { AddOnChannels.hidden(context) }
    Spacer(Modifier.height(8.dp))
    Heading("Its TV channels")
    val total = channels?.size
    FocusRow(
        when {
            testing && total == null -> "Reading its channels…"
            testing -> "Testing… $done of $total"
            results == null -> "Test all its channels"
            else -> "Test them all again"
        },
        {
            if (!testing) {
                testing = true; done = 0
                say(Status("Testing each channel. This can take a minute or two.", Status.BUSY))
                scope.launch {
                    val list = withContext(Dispatchers.IO) { runCatching { AddOnChannels.channelsOf(addOn) }.getOrDefault(emptyList()) }
                    channels = list
                    val got = AddOnChannels.test(addOn, list) { n -> scope.launch { done = n } }
                    results = got
                    testing = false
                    say(
                        if (got.isEmpty()) Status("No TV channels came back from this add-on.", Status.WARN)
                        else Status(
                            got.count { it.works == true }.toString() + " play · " + got.count { it.works == false } + " don't" +
                                (got.count { it.works == null }.takeIf { it > 0 }?.let { " · $it not testable here" } ?: ""),
                            if (got.any { it.works == true }) Status.OK else Status.FAIL,
                        ),
                    )
                }
            }
        },
        look = Look.OTHER,
        below = "Asks the add-on for each channel and checks it starts",
    )
    val got = results ?: return
    if (got.isEmpty()) return
    val bad = got.filter { it.works == false }.map { it.key }
    FocusRow("Keep them all", {
        AddOnChannels.setOut(context, got.map { it.key }, false)
        say(Status("All " + got.size + " channels are in Live TV.", Status.OK))
    }, look = Look.OTHER, below = got.size.toString() + " channels in Live TV")
    if (bad.isNotEmpty()) FocusRow("Keep only the ones that play", {
        AddOnChannels.setOut(context, got.map { it.key }, false)
        AddOnChannels.setOut(context, bad, true)
        say(Status((got.size - bad.size).toString() + " kept, " + bad.size + " left out of Live TV.", Status.OK))
    }, look = Look.OTHER, below = "Leaves out the " + bad.size + " that don't play")
    Note("Or pick: OK on a channel leaves it out of Live TV, or lets it back in.")
    got.sortedWith(compareBy<AddOnChannels.Result> { when (it.works) { true -> 0; null -> 1; false -> 2 } }.thenBy { it.name.lowercase() }).forEach { r ->
        val isOut = r.key in out
        FocusRow(
            (when (r.works) { true -> "✓ "; false -> "✗ "; null -> "? " }) + r.name,
            { AddOnChannels.setOut(context, listOf(r.key), !isOut) },
            look = Look.OTHER,
            below = r.why + "  ·  " + if (isOut) "left out" else "in Live TV",
        )
    }
}

/** Adding an add-on (its manifest.json link) or a free channel list (.m3u) by its link. */
@Composable
private fun AddLinkScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Status?>(null) }
    var phoneAddress by remember { mutableStateOf<String?>(null) }
    BackHandler { onDone() }
    val add: (String) -> Unit = { typed ->
        if (!busy) {
            busy = true
            status = Status("Reading the link…", Status.BUSY)
            scope.launch {
                val result = withContext(Dispatchers.IO) { Links.add(context, typed) }
                if (result.ok) link = ""
                status = Status(result.said, if (result.ok) Status.OK else Status.FAIL)
                // An add-on added here goes into the Stremio account too, when signed in.
                val added = result.addOn
                if (added != null && AddOnAccounts.signedIn(context).isNotEmpty()) {
                    val more = withContext(Dispatchers.IO) { addToAccounts(context, added) }
                    status = Status(result.said + " " + more, if (more.contains("Couldn't")) Status.WARN else Status.OK)
                }
                busy = false
            }
        }
    }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val server = if (phone) null else PhoneSetup(onAddOn = { typed -> main.post { add(typed) } }) { _, _, _, _ -> }
        phoneAddress = server?.start()
        onDispose { server?.stop() }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
    }
    Page("Add by link", "An add-on's link (it ends in manifest.json) or a channel list's (it ends in .m3u).", status) {
        phoneAddress?.let { address -> InfoPanel("Easiest: on your phone, on the same Wi-Fi, open " + address + " and paste the link there.") }
        Field("Link", link, onDone = { add(link) }, modifier = Modifier.focusRequester(first)) { link = it }
        FocusRow(if (busy) "Adding…" else "Add", { add(link) }, look = Look.MAIN)
        FocusRow("‹ Back", onDone, look = Look.OTHER)
    }
}

// --------------------------------------------------------------------------------------------- page parts

/** A message about what has just happened, shown in one place near the top of a page. */
private class Status(val text: String, val kind: Int) {
    companion object {
        const val OK = 0
        const val WARN = 1
        const val FAIL = 2
        const val BUSY = 3
        const val INFO = 4
    }
}

private fun statusColour(kind: Int) = when (kind) {
    Status.OK -> Color(0xFF4CAF50)
    Status.WARN -> Color(0xFFFFB300)
    Status.FAIL -> Color(0xFFFF6B5E)
    Status.INFO -> Color(0xFFB9C2D3)
    else -> Color(0xFF64B5F6)
}

/** A page: its title, one line saying what it is for, the message box when there is something to say, then its rows. */
@Composable
private fun Page(title: String, intro: String, status: Status?, rows: @Composable ColumnScope.() -> Unit) {
    val phone = LocalPhone.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 12.dp else 200.dp, vertical = if (phone) 12.dp else 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp))
        Text(intro, color = Soft, fontSize = Sizes.BODY, modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
        if (status != null) StatusBox(status)
        rows()
    }
}

/** The message box: white words on the dark panel, with a coloured dot for how it went. */
@Composable
private fun StatusBox(status: Status) {
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = 6.dp).size(12.dp).background(statusColour(status.kind), CircleShape))
        Spacer(Modifier.width(12.dp))
        Text(status.text, color = Ink, fontSize = Sizes.BODY)
    }
}

/** A plain panel of information (not a message about something that happened). */
@Composable
private fun InfoPanel(text: String) {
    Text(text, color = Ink, fontSize = Sizes.BODY, modifier = Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 12.dp))
}

/** One part of an add-on, with a coloured dot for how it did. */
@Composable
private fun PartLine(kind: Int, text: String) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 7.dp).size(10.dp).background(statusColour(kind), CircleShape))
        Spacer(Modifier.width(12.dp))
        Text(text, color = Ink, fontSize = 18.sp)
    }
}

/** "✓ ", "! " or "✗ " for an add-on's last check; nothing when it hasn't been checked. */
private fun markOf(check: Check?) = when (check?.state) { Check.WORKING -> "✓  "; Check.DOUBT -> "!  "; Check.DEAD -> "✗  "; else -> "" }

/** In a few words, how an add-on did: "All working", "Not working: streams", "Has a gap: subtitles". */
private fun verdict(check: Check?): String {
    if (check == null) return if (Health.running) "Being checked…" else "Not checked yet"
    val lines = check.detail.lines()
    val part: (String) -> String = { it.drop(2).substringBefore(':').lowercase() }
    val dead = lines.filter { it.startsWith("✗") }.map(part)
    val gaps = lines.filter { it.startsWith("!") }.map(part)
    return when {
        dead.isNotEmpty() -> "Not working: " + dead.joinToString(", ")
        gaps.isNotEmpty() -> "Has a gap: " + gaps.joinToString(", ")
        else -> "All working"
    }
}

/** For the Settings row: "4 working, 1 not working". */
private fun addOnsSummary(addOns: List<AddOn>): String {
    if (addOns.isEmpty()) return "None yet"
    val checks = addOns.mapNotNull { a -> Health.results.firstOrNull { it.name == Health.addOnName(a) } }
    if (checks.isEmpty()) return addOns.size.toString() + " added, not checked yet"
    return listOfNotNull(
        checks.count { it.state == Check.WORKING }.takeIf { it > 0 }?.let { "$it working" },
        checks.count { it.state == Check.DOUBT }.takeIf { it > 0 }?.let { "$it with a gap" },
        checks.count { it.state == Check.DEAD }.takeIf { it > 0 }?.let { "$it not working" },
    ).joinToString(", ")
}

// --------------------------------------------------------------------------------------------- copying a set-up

/** What a set-up holds, in plain words with counts: "provider details, 42 favourites, 3 add-ons and 1 free channel list". */
private fun setUpWords(up: SetUp): String {
    val count: (Int, String, String) -> String = { n, one, many -> "$n " + if (n == 1) one else many }
    val parts = listOfNotNull(
        if (up.account.isSet) "provider details" else null,
        count(up.favourites.size, "favourite", "favourites"),
        count(up.addOns.size, "add-on", "add-ons"),
        count(up.free.size, "free channel list", "free channel lists"),
        if (up.hidden.values.any { it.isNotEmpty() }) "hidden categories" else null,
    )
    return if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
}

/**
 * Sending this device's set-up: the screen shows a four-figure code, and while it is open the other
 * device, on the same Wi-Fi, can copy the provider details, favourites and add-ons by giving that code.
 */
@Composable
private fun SendSetUpScreen(account: Account, favourites: Favourites, onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val code = remember { (1000 + java.security.SecureRandom().nextInt(9000)).toString() }
    var taken by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf<Boolean?>(null) }
    // What was sent, in plain words, for the message once the other device has it.
    var sentNote by remember { mutableStateOf("") }
    BackHandler { onDone() }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val app = context.applicationContext
        val sender = SetUpSender(
            code,
            {
                val up = SetUp(account, favourites.keys, AddOnStore.all(app), Choices.smallTv(app), listOf("live", "film", "show").associateWith { Choices.hidden(app, it) }, FreeStore.all(app), Sync.keyOrMake(app))
                val other = if (phone) "TV" else "phone"
                val note = "Sent. The $other now has this device's " + setUpWords(up) + ", in place of its own. Keep in step is on: from now on a change on either " +
                    "goes across to the other within about a minute, while KueTV is open on both on the same Wi-Fi."
                main.post { sentNote = note }
                up.pack()
            },
            { main.post { taken = true } },
        )
        ready = PhoneSetup.localAddress() != null && sender.start() != null
        onDispose { sender.stop() }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = if (phone) 12.dp else 220.dp), verticalArrangement = Arrangement.Center) {
        Text("Send this set-up", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, bottom = 18.dp))
        when {
            ready == false -> Note("This device isn't on a home network, so it can't send its set-up. Join the Wi-Fi and try again.")
            taken -> Note(sentNote)
            else -> {
                Note("On the other device, on the same Wi-Fi, open KueTV › Settings › Backup and sync › Devices sync and choose to take the set-up. Then type this code there:")
                Text(code, color = AccentInk, fontSize = Sizes.CODE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 10.dp))
                Note("Keep this screen open until it says Sent.")
            }
        }
        Spacer(Modifier.height(22.dp))
        FocusRow(if (taken) "Done" else "Cancel", onDone, Modifier.focusRequester(first), look = if (taken) Look.MAIN else Look.OTHER)
    }
}

/** Copying another device's set-up to here: type the code its screen shows, and this device finds it on the Wi-Fi. */
@Composable
private fun TakeSetUpScreen(onDone: () -> Unit, onTaken: (SetUp) -> Unit, pairOnly: Boolean = false) {
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    BackHandler { onDone() }

    val copy: () -> Unit = {
        val typed = code.filter { it.isDigit() }
        if (!busy && typed.length != 4) said = "Type the four figures shown on the other device."
        else if (!busy) {
            busy = true
            said = "Looking for the other device…"
            scope.launch {
                // null: this device isn't on a network. Empty: nothing is sending. Otherwise the set-up, or null inside for a wrong code.
                val result = withContext(Dispatchers.IO) {
                    val mine = PhoneSetup.localAddress() ?: return@withContext null
                    val senders = SetUpTaker.find(mine)
                    if (senders.isEmpty()) emptyList() else listOf(senders.firstNotNullOfOrNull { SetUpTaker.take(it, typed) })
                }
                busy = false
                val taken = result?.firstOrNull()
                when {
                    result == null -> said = "This device isn't on a home network. Join the Wi-Fi and try again."
                    result.isEmpty() -> said = "Couldn't find the other device. Check it is on the same Wi-Fi and still showing its code."
                    taken == null -> said = "That code wasn't right. Check it and try again."
                    else -> { onTaken(taken); onDone() }
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = if (phone) 12.dp else 220.dp), verticalArrangement = Arrangement.Center) {
        Text(if (pairOnly) "Turn on keep in step" else "Copy set-up from another device", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, bottom = 18.dp))
        Note("On the other device, open KueTV › Settings › Phone and TV › Keep in step and choose to send its set-up. It shows a code. Type it here.")
        Note(
            if (pairOnly) "Nothing on either device is replaced: this only pairs the two, and from then on they keep in step by themselves."
            else "This replaces the provider details, favourites, add-ons and free lists on this device, and turns on keep in step.",
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { typed -> code = typed.filter { it.isDigit() }.take(4) },
            label = { Text("Code", fontSize = 16.sp) },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge,
            keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { copy() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        FocusRow(if (busy) "Looking…" else if (pairOnly) "Pair" else "Copy", copy, look = Look.MAIN)
        // What happened, in the message box: white words, never yellow on yellow.
        said?.let { Box(Modifier.padding(top = 10.dp)) { StatusBox(Status(it, Status.INFO)) } }
        Spacer(Modifier.height(8.dp))
        FocusRow("Cancel", onDone, look = Look.OTHER)
    }
}

/**
 * A channel ready for the player: every version behind it, the one to start on, where to ask what is on,
 * and, when the provider keeps one of its versions for catch-up, how to play the programme on now from its start.
 */
private fun livePlayable(group: ChannelGroup, account: Account?, serverAheadSec: Int = 0): Playable {
    val first = group.versions[group.start].channel
    // An add-on's TV channel: played through the add-ons.
    if (first.url.startsWith(AddOns.TV)) return AddOns.tvPlayable(group.name, first.url, AddOns.lang)
    val kept = group.versions.firstOrNull { it.channel.catchupDays > 0 }?.channel
    return Playable(
        group.name, first.url, group.versions.map { Stream(it.label, it.channel.url) }, group.start,
        guide = Combined.accountFor(account, first.id)?.let { a -> { NowNext.get(a, first.id, group.name) } },
        fromStart = kept?.let { k -> Combined.accountFor(account, k.id) }?.let { a ->
            { programme -> catchupPlayable(group.name, a, kept.id, programme, serverAheadSec) }
        },
        kind = ChannelLists.byChannel[first.id].orEmpty(),
    )
}

/**
 * A programme played through catch-up. Once it ends, the programme that followed it on the channel plays on,
 * if that one has finished airing too; one still on air is left, as the provider can't give all of it yet.
 */
internal fun catchupPlayable(channelName: String, account: Account, channelId: String, programme: Programme, serverAheadSec: Int): Playable =
    Playable(
        channelName + " · " + programme.title.ifBlank { "No title" },
        // The provider's archive goes by its own times, before any move made to the guide in Settings.
        Provider.catchupUrl(account, channelId, GuideOffset.ms.let { off -> if (off == 0L) programme else programme.copy(startMs = programme.startMs - off, stopMs = programme.stopMs - off) }, serverAheadSec),
        airedFromMs = programme.startMs,
        kind = ChannelLists.byChannel[channelId].orEmpty(),
        then = {
            val listing = NowNext.get(account, channelId)
            val next = listing.filter { it.startMs >= programme.stopMs - 60_000 && it.startMs > programme.startMs }.minByOrNull { it.startMs }
            if (next == null || next.stopMs > System.currentTimeMillis()) null else catchupPlayable(channelName, account, channelId, next, serverAheadSec)
        },
    )

/**
 * What is on a channel now and next, for the line under its name in a list; null until it is known, and
 * when the provider has no guide for it. A row has to stay on screen for half a second before it asks,
 * so rows that are only passing by while the list is scrolled don't.
 */
@Composable
private fun nowLine(primary: Account?, channelId: String, name: String = ""): String? {
    val account = Combined.accountFor(primary, channelId)
    // With no provider login, only the free guides can say what is on.
    if (account == null) return remember(channelId, FreeGuides.changes) { NowNext.line(FreeGuides.lookup(name), System.currentTimeMillis()) }
    val line by keyedState(channelId, { NowNext.cached(channelId)?.let { NowNext.line(it, System.currentTimeMillis()) } }) {
        if (value != null) return@keyedState
        delay(500)
        value = try {
            NowNext.line(NowNext.get(account, channelId, name), System.currentTimeMillis())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    return line
}

// --------------------------------------------------------------------------------------------- the guide as a grid

private const val GRID_DP_PER_MIN = 6
private const val GRID_EARLIER_MIN = 120
private const val GRID_SPAN_MIN = 26 * 60

/**
 * The TV Guide on a TV: channels down the left, the day running across, from two hours ago to a day
 * ahead. Every row moves sideways together, so a column is one moment on every channel. OK on what is
 * on now watches it; on a later programme sets it to record (and again takes that off); on an earlier
 * one plays it from catch-up, where the provider keeps it. OK on a channel's name opens its own page.
 * The programme the remote is on is described underneath.
 */
@Composable
private fun Pane.GuideGrid(
    library: Library,
    account: Account,
    shown: List<ChannelGroup>,
    pick: ChannelPick,
    state: BrowseState,
    favs: Set<String>,
    resume: FocusRequester,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    onOpen: (ChannelGroup) -> Unit,
) {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val scale = LocalTextScale.current
    val opened = remember { System.currentTimeMillis() }
    // The day shown: 0 today, from two hours ago; another day from its midnight. Up to a week ahead.
    var day by remember { mutableIntStateOf(pick.guideDay) }
    var toNow by remember { mutableIntStateOf(0) }
    val start = remember(day) { guideStart(opened, day) }
    val end = start + GRID_SPAN_MIN * 60_000L
    val total = (GRID_SPAN_MIN * GRID_DP_PER_MIN).dp
    val across: (Long) -> Dp = { ms -> (ms / 60_000f * GRID_DP_PER_MIN).dp }
    val strip = rememberScrollState()
    LaunchedEffect(day, toNow) {
        pick.guideDay = day
        // Once the grid has been laid out (until then it can't be moved along): today opens on now, with a little
        // of what came before showing; another day at the same time of day.
        withFrameNanos { }
        withFrameNanos { }
        val target = if (day == 0) opened - start - 20 * 60_000L else (opened - midnightOf(opened, 0)) - 20 * 60_000L
        strip.scrollTo(with(density) { across(target.coerceAtLeast(0L)).roundToPx() })
    }
    val timed = remember(TimedStore.changes) { TimedStore.all(context) }
    val reminders = remember(Reminders.changes) { Reminders.all(context) }
    val linksNow = SeriesLinks.changes
    val clock = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    val time: (Long) -> String = { clock.format(java.util.Date(it)) }
    var about by remember { mutableStateOf<Pair<String, Programme>?>(null) }
    // The channel row the remote is on: its picture plays in the top right corner.
    var onChannel by remember { mutableStateOf<ChannelGroup?>(null) }
    val nameWidth = 230.dp * scale
    // The channel playing now: first in the guide, edged in yellow as in Live TV's list (Kevin, 23 November 2026).
    // Until the remote moves onto something, the box along the top tells what is on it.
    val playingItem = LastLive.item
    val isPlaying: (ChannelGroup) -> Boolean = { g -> playingItem != null && (g.versions.any { it.channel.url == playingItem.url } || g.name == playingItem.name) }
    val rows = remember(shown, playingItem?.url, playingItem?.name) {
        val at = shown.indexOfFirst(isPlaying)
        if (at <= 0) shown else listOf(shown[at]) + shown.filterIndexed { i, _ -> i != at }
    }
    val playingGroup = rows.firstOrNull()?.takeIf(isPlaying)
    // On opening, and when another channel starts playing, the list starts at the top, where that channel now is.
    LaunchedEffect(playingItem?.url) { if (playingGroup != null) runCatching { pick.channelList.scrollToItem(0) } }
    val tell: (String) -> Unit = { kueToast(context, it) }

    Column(fill()) {
        // The standard guide layout: what the remote is on, described along the top, with the channel's picture in
        // the top right corner. The grid runs the full width of the screen underneath.
        Row(Modifier.fillMaxWidth().height(GUIDE_PICTURE_WIDTH * 9f / 16f + 41.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            GuideDetails(about, onChannel ?: playingGroup ?: rows.firstOrNull(), account, time, Modifier.weight(1f).fillMaxHeight())
            PreviewPicture(onChannel, Modifier.width(GUIDE_PICTURE_WIDTH).testTag("guide picture"))
        }
        Spacer(Modifier.height(8.dp))
        // Jump to now, and the days: yesterday (for catch-up) to six days ahead.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GuideChip("Jump to now", false) { day = 0; toNow++ }
            for (d in GUIDE_DAYS) GuideChip(dayName(opened, d), d == day) { day = d }
        }
        Row {
            // The day at the left edge of the grid, as it moves sideways: Today, Tomorrow, or the day's name.
            val leftMs = start + (with(density) { strip.value.toDp() }.value / GRID_DP_PER_MIN * 60_000L).toLong()
            val dayOf: (Long) -> Long = { ms -> (ms + java.util.TimeZone.getDefault().getOffset(ms)) / DAY_MS }
            val day = when (dayOf(leftMs) - dayOf(opened)) {
                0L -> "Today"
                1L -> "Tomorrow"
                -1L -> "Yesterday"
                else -> java.text.SimpleDateFormat("EEEE", java.util.Locale.UK).format(java.util.Date(leftMs))
            }
            Text(day, color = Soft, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.width(nameWidth).padding(start = 8.dp))
            Box(Modifier.weight(1f).horizontalScroll(strip, enabled = false)) {
                Row(Modifier.width(total)) {
                    for (i in 0 until GRID_SPAN_MIN / 30) {
                        Text(time(start + i * 30 * 60_000L), color = Soft, fontSize = 15.sp, maxLines = 1, modifier = Modifier.width((30 * GRID_DP_PER_MIN).dp).padding(start = 8.dp))
                    }
                }
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("guide grid"), state = pick.channelList) {
            itemsIndexed(rows, key = { _, c -> c.id }) { _, channel ->
                val first = channel.versions[channel.start].channel
                // null while it is being asked for. A row asks only after staying on screen for half a second.
                val guide by keyedState(first.id, { NowNext.cached(first.id) }) {
                    if (value != null) return@keyedState
                    delay(500)
                    value = try {
                        NowNext.get(account, first.id, channel.name)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptyList()
                    }
                }
                Row(Modifier.fillMaxWidth().height(62.dp * scale)) {
                    val nameKey = "pick:" + channel.id
                    GridCell(
                        (if (channel.versions.any { Favourites.key(it.channel, true) in favs }) "★ " else "") + channel.name, "",
                        nameWidth, false, { onOpen(channel) }, { about = null; onChannel = channel },
                        if (nameKey == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                        logo = channel.logo,
                        playing = isPlaying(channel),
                    )
                    Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(strip)) {
                        Row(Modifier.width(total).fillMaxHeight()) {
                            val listing = guide?.filter { it.stopMs > start && it.startMs < end }
                            if (listing == null || listing.isEmpty()) {
                                Text(
                                    if (listing == null) "…" else "No guide for this channel", color = Soft, fontSize = 16.sp,
                                    modifier = Modifier.padding(start = across(opened - start - 15 * 60_000L), top = 16.dp),
                                )
                            } else {
                                var at = start
                                for (programme in listing) {
                                    val from = maxOf(programme.startMs, at)
                                    val to = minOf(programme.stopMs, end)
                                    if (to <= from) continue
                                    if (from > at) Spacer(Modifier.width(across(from - at)))
                                    at = to
                                    val key = "cell:" + channel.id + ":" + programme.startMs
                                    val plan = Timed.make(channel.name, programme.title.ifBlank { "Programme" }, first.url, programme.startMs, programme.stopMs)
                                    val set = timed.any { it.id == plan.id }
                                    val remind = Reminder.make(first.id, channel.name, programme.title.ifBlank { "Programme" }, programme.startMs, programme.stopMs)
                                    val reminded = reminders.any { it.id == remind.id }
                                    val every = linksNow >= 0 && SeriesLinks.has(context, channel.name, programme.title)
                                    GridCell(
                                        (if (every) "●● " else if (set) "● " else "") + (if (reminded) "◆ " else "") + programme.title.ifBlank { "No title" }, time(programme.startMs),
                                        across(to - from), programme.startMs <= opened && programme.stopMs > opened,
                                        {
                                            val now = System.currentTimeMillis()
                                            val kept = channel.versions.firstOrNull { it.channel.catchupDays > 0 }?.channel
                                            when {
                                                programme.startMs <= now && programme.stopMs > now -> onPlay(listOf(livePlayable(channel, account, library.serverAheadSec)), 0, true, key)
                                                programme.startMs > now -> stepLater(context, plan, remind, reminded, set, time(programme.startMs), first.id)
                                                kept == null || programme.startMs < now - kept.catchupDays * DAY_MS -> tell("Your provider keeps no catch-up for this.")
                                                else -> onPlay(
                                                    listOf(catchupPlayable(channel.name, account, kept.id, programme, library.serverAheadSec)), 0, false, key,
                                                )
                                            }
                                        },
                                        { about = channel.name to programme; onChannel = channel },
                                        if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                                        strip = strip, startsAt = with(density) { across(from - start).roundToPx() },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The days the TV Guide offers, from today: yesterday, for catch-up, to six days ahead. */
private val GUIDE_DAYS = -1..6

/** Where the TV Guide's grid starts for [day] (0 today): today two hours before now, on the half hour; another day at its midnight. */
internal fun guideStart(now: Long, day: Int): Long =
    if (day == 0) now - now % (30 * 60_000L) - GRID_EARLIER_MIN * 60_000L else midnightOf(now, day)

/** Midnight at the start of the day [day] days from the one [now] is in, on this device's clock. */
internal fun midnightOf(now: Long, day: Int): Long {
    return java.util.Calendar.getInstance().apply {
        timeInMillis = now
        set(java.util.Calendar.HOUR_OF_DAY, 0)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
        add(java.util.Calendar.DAY_OF_YEAR, day)
    }.timeInMillis
}

/** "Yesterday", "Today", "Tomorrow", or "Fri 20". */
internal fun dayName(now: Long, day: Int): String = when (day) {
    -1 -> "Yesterday"
    0 -> "Today"
    1 -> "Tomorrow"
    else -> java.text.SimpleDateFormat("EEE d", java.util.Locale.UK).format(java.util.Date(midnightOf(now, day)))
}

/** A small button above the TV Guide's grid: a day, or Jump to now. */
@Composable
private fun GuideChip(text: String, chosen: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // The Kue second row (Kevin, 25 November 2026, the same in every Kue app): chosen is dark with yellow words, the
    // rest an outline; the one the remote is on is yellow with black words.
    val raised = if (Looks.theme == 0) Color(0xFF263A63) else Panel
    Text(
        text,
        color = if (focused) Color.Black else if (chosen) AccentInk else Soft,
        fontSize = 15.sp,
        fontWeight = if (focused || chosen) FontWeight.Bold else FontWeight.Normal,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .focusRing(focused, RoundedCornerShape(16.dp))
            .then(if (!focused && !chosen) Modifier.border(1.dp, raised, RoundedCornerShape(16.dp)) else Modifier)
            .background(if (focused) Accent else if (chosen) raised else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 5.dp),
    )
}

/** The width of the picture in the TV Guide's top right corner. */
private val GUIDE_PICTURE_WIDTH = 256.dp

/**
 * Along the top of the TV Guide: the programme the remote is on, in full. On a channel's name: what is on
 * that channel now and next. The keys' meanings sit underneath, on one line.
 */
@Composable
private fun GuideDetails(about: Pair<String, Programme>?, channel: ChannelGroup?, account: Account, time: (Long) -> String, modifier: Modifier) {
    Column(modifier) {
        val panel = Modifier.fillMaxWidth().weight(1f)
        when {
            about != null -> {
                val (name, programme) = about
                Column(panel.background(Panel, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(name, color = Soft, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(time(programme.startMs) + " to " + time(programme.stopMs), color = AccentInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(programme.title.ifBlank { "No title" }, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (programme.description.isNotBlank()) {
                        Text(programme.description, color = Soft, fontSize = 16.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).padding(top = 2.dp))
                    }
                }
            }
            channel != null -> ProgrammeDetails(channel, account, panel)
            else -> Box(panel.background(Panel, RoundedCornerShape(14.dp)).padding(16.dp)) {
                Text("Move onto a programme to see what it is about.", color = Soft, fontSize = 17.sp)
            }
        }
        Text(
            "OK: watch what is on now · on a later one, ◆ reminder, then ● record, then neither · catch up on an earlier one",
            color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, top = 4.dp),
        )
    }
}

/** One box in the guide's grid: a channel's name, or a programme as wide as it is long. */
@Composable
private fun GridCell(
    title: String, sub: String, width: Dp, onNow: Boolean, onClick: () -> Unit, onFocus: () -> Unit, modifier: Modifier = Modifier, logo: String? = null,
    strip: androidx.compose.foundation.ScrollState? = null, startsAt: Int = 0,
    /** A channel's name, for the channel playing now: edged and named in yellow, as in Live TV's list. */
    playing: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    // A channel's name: its logo beside it.
    if (logo != null) {
        Row(
            modifier.width(width).fillMaxHeight().padding(1.dp).clip(RoundedCornerShape(8.dp))
                .focusRing(focused, RoundedCornerShape(8.dp))
                .then(if (playing && !focused) Modifier.border(2.dp, Accent, RoundedCornerShape(8.dp)) else Modifier)
                .background(if (focused) Accent else if (playing) Accent.copy(alpha = 0.16f) else Panel)
                .onFocusChanged {
                    if (it.isFocused && !focused) onFocus()
                    focused = it.isFocused
                }
                .clickable(onClick = onClick)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Logo(logo)
            Text(title, color = if (focused) Color.Black else if (playing) Accent else Ink, fontSize = 16.sp, fontWeight = if (focused || playing) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        return
    }
    Column(
        modifier
            .width(width)
            .fillMaxHeight()
            .padding(1.dp)
            .clip(RoundedCornerShape(8.dp))
            .focusRing(focused, RoundedCornerShape(8.dp))
            .background(if (focused) Accent else if (onNow) Looks.nowCell else Panel)
            .onFocusChanged {
                if (it.isFocused && !focused) onFocus()
                focused = it.isFocused
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        // A programme that began before the left edge of the guide: its name slides along to stay in view.
        val keep = with(androidx.compose.ui.platform.LocalDensity.current) { 70.dp.roundToPx() }
        Column(
            Modifier.layout { m, c ->
                val shift = if (strip == null) 0 else (strip.value - startsAt).coerceIn(0, (c.maxWidth - keep).coerceAtLeast(0))
                val p = m.measure(c.copy(minWidth = 0, maxWidth = (c.maxWidth - shift).coerceAtLeast(0)))
                layout(c.maxWidth, p.height) { p.place(shift, 0) }
            },
        ) {
            Text(title, color = if (focused) Color.Black else Ink, fontSize = 17.sp, fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, color = if (focused) Color.Black else Soft, fontSize = 13.sp, maxLines = 1)
        }
    }
}

// --------------------------------------------------------------------------------------------- the report

/**
 * The report: what the app did and what went wrong, to copy and send. A phone copies it with a button.
 * A TV shows an address to open on a phone on the same Wi-Fi, where the same report can be copied.
 */
/** The report with the lines saying what it came from, as it stands right now. */
private fun reportText(context: android.content.Context, phone: Boolean): String {
    val drive = Recordings.drive(context)
    return Report.text(
        listOf(
            "KueTV, version " + BuildConfig.VERSION_NAME,
            (if (phone) "Phone" else "TV") + ": " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ", Android " + android.os.Build.VERSION.RELEASE,
            "Add-ons: " + AddOnStore.all(context).size + " · Google Drive: " + (if (!drive.isSetUp) "no keys in this copy" else if (drive.signedIn) "signed in" else "not signed in") +
                " · Set to record: " + TimedStore.all(context).size + " · Recordings here: " + Recordings.here(context).size,
        ) + runCatching { TvProbe.lines(context) }.getOrDefault(listOf("TV inputs: couldn't be asked")),
    )
}

/**
 * The report's page for the phone, on a TV. It is open whenever KueTV is running, so the address works at any time:
 * tied to the Report screen, it shut whenever the screen went, and only worked after opening that screen (Kevin,
 * 22 November 2026). Each visit gets the report as it is then. If it ever stops, opening the Report screen opens it again.
 */
private object ReportPage {
    private var server: PageServer? = null

    /** Opens the page (if it isn't already) and gives its address, or null when it can't be opened. */
    @Synchronized
    fun open(context: android.content.Context): String? {
        val ip = PhoneSetup.localAddress() ?: return null
        if (server == null) {
            val app = context.applicationContext
            val fresh = PageServer { PageServer.copyPage("KueTV report", reportText(app, false)) }
            if (fresh.start() == null) return null
            server = fresh
        }
        return "http://$ip:" + PageServer.PORT
    }
}

@Composable
private fun ReportScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val text = remember { reportText(context, phone) }
    var address by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }
    var pageFailed by remember { mutableStateOf(false) }
    BackHandler { onDone() }
    LaunchedEffect(Unit) {
        if (phone) return@LaunchedEffect
        address = withContext(Dispatchers.IO) { ReportPage.open(context) }
        pageFailed = address == null && PhoneSetup.localAddress() != null
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = if (phone) 12.dp else 120.dp, vertical = if (phone) 12.dp else 30.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Report for Claude", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
        Note("What the app did and what went wrong, most recent last. It holds no addresses, usernames or passwords.")
        if (phone) {
            FocusRow(if (copied) "Copied. Paste it into your chat with Claude." else "Copy the report", {
                runCatching {
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("KueTV report", text))
                    copied = true
                }
            }, look = Look.MAIN)
        } else if (address != null) {
            Note("To send it: on your phone, on the same Wi-Fi, open")
            Text(address.orEmpty(), color = AccentInk, fontSize = Sizes.CODE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
            Note("and tap Copy there. This address works whenever KueTV is on.")
        } else if (pageFailed) {
            Note("The page for your phone couldn't open this time. Press Done and open this screen again.")
        } else {
            Note("This TV isn't on a home network, so the report can only be read here.")
        }
        FocusRow("Done", onDone, Modifier.focusRequester(first), look = Look.OTHER)
        // The last of it, to read here.
        Text(
            text.lines().takeLast(if (phone) 40 else 9).joinToString("\n"),
            color = Soft, fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        )
    }
}

/**
 * Above the posters on a TV: the poster of the film or series the remote is on, its name, its year, kind,
 * rating and length, and what it is about, four lines of it. Details the list didn't have are asked of the
 * film index. It keeps its height whether or not there is anything to say, so the posters don't jump about.
 * Made bigger when the panel at the side went back to the channel's programme (Kevin, 23 November 2026).
 */
@Composable
private fun AboutStrip(name: String?, about: About?, poster: String = "", catalogue: Pair<String, String>? = null) {
    val fetched by produceState<CatItem?>(null, name, catalogue) {
        val (type, id) = catalogue ?: return@produceState
        if (about != null && about.plot.isNotBlank() && poster.isNotBlank()) return@produceState
        value = withContext(Dispatchers.IO) { runCatching { AddOns.meta(type, id) }.getOrNull() }
    }
    val shown = if (about == null || about.plot.isBlank()) fetched?.about ?: about else about
    val picture = poster.ifBlank { fetched?.poster.orEmpty() }
    val tall = 138.dp * LocalTextScale.current
    Row(
        Modifier.fillMaxWidth().height(tall).padding(horizontal = 4.dp, vertical = 2.dp).clip(RoundedCornerShape(14.dp))
            .then(if (name != null) Modifier.background(Panel) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (name == null) return@Row
        if (picture.isNotBlank()) {
            Box(Modifier.fillMaxHeight().aspectRatio(2f / 3f).background(Looks.faint)) {
                AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(name, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (shown != null && shown.line.isNotBlank()) Text(shown.line, color = AccentInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Four lines, and the rest scrolls up slowly by itself instead of being cut off (Kevin, 24 November 2026).
            if (shown != null && shown.plot.isNotBlank()) {
                Box(Modifier.padding(top = 2.dp).weight(1f, fill = false)) { AutoScrollText(shown.plot, Soft, 15.sp, 4, msPerDot = 45) }
            }
        }
    }
}

// --------------------------------------------------------------------------------------------- categories to show

/** One kind of thing with categories (live channels, films, series): its categories and how much is filed under each. */
private class Kind(val key: String, val title: String, val categories: List<Category>, val counts: Map<String, Int>)

/**
 * The categories, in one place: which show, and the order they come in. One list: Live TV's categories, then
 * Films', then Series'. OK on a category hides it or shows it again. "Put in order" turns that kind's list into
 * one where OK picks a category up, ▲ ▼ moves it, and OK puts it down; Live TV, the guide, Films and Series
 * then list them in that order. Nothing is deleted: a hidden category shown again brings it all back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CategoriesScreen(library: Library, onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    val changes = Choices.changes
    // The kind being put in order, and the category picked up to move (null when none is).
    var sorting by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    BackHandler {
        when {
            picked != null -> picked = null
            sorting != null -> sorting = null
            else -> onDone()
        }
    }
    val kinds = remember(library, changes) {
        listOf(
            Kind("live", "Live TV", Library.ordered(library.liveCategories, Choices.order(context, "live")), library.channels.groupingBy { it.categoryId }.eachCount()),
            Kind("film", "Movies", Library.ordered(library.filmCategories, Choices.order(context, "film")), library.films.groupingBy { it.categoryId }.eachCount()),
            Kind("show", "Series", Library.ordered(library.showCategories, Choices.order(context, "show")), library.shows.groupingBy { it.categoryId }.eachCount()),
        ).filter { it.categories.isNotEmpty() }
    }
    val hidden = remember(changes) { kinds.associate { it.key to Choices.hidden(context, it.key) } }
    @Suppress("UNUSED_VARIABLE") val hiddenChannelsNow = HiddenChannels.changes
    val list = remember { LazyListState() }
    /** Moves the picked category to [to] within its kind, and keeps that order. */
    val moveTo: (Kind, Int) -> Unit = { kind, to ->
        val from = kind.categories.indexOfFirst { it.id == picked }
        if (from >= 0 && to in kind.categories.indices && to != from) {
            val ids = kind.categories.map { it.id }.toMutableList()
            ids.add(to, ids.removeAt(from))
            Choices.order(context, kind.key, ids)
        }
    }
    val first = remember { FocusRequester() }
    val firstOfSort = remember { FocusRequester() }
    LaunchedEffect(sorting) {
        withFrameNanos { }
        withFrameNanos { }
        if (!phone) runCatching { if (sorting != null) firstOfSort.requestFocus() else first.requestFocus() }
    }
    val status = when {
        sorting != null && picked != null -> Status("Moving. " + if (phone) "Tap where it should go." else "▲ ▼ to move it, OK to put it down.", Status.INFO)
        sorting != null -> Status((if (phone) "Tap" else "OK on") + " a category to pick it up. Back when done.", Status.INFO)
        else -> null
    }
    Column(Modifier.fillMaxSize().padding(horizontal = if (phone) 12.dp else 160.dp, vertical = if (phone) 12.dp else 30.dp)) {
        Text("Categories", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
        Text(
            "Which show, and their order. " + (if (phone) "Tap" else "OK on") + " a category to hide it or show it again.",
            color = Soft, fontSize = 18.sp, modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
        )
        if (status != null) StatusBox(status)
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).focusRestorer().onPreviewKeyEvent { e ->
                // A picked-up category moves with ▲ ▼, and the remote stays on it.
                val kind = kinds.firstOrNull { it.key == sorting }
                if (kind == null || picked == null || (e.key != Key.DirectionUp && e.key != Key.DirectionDown)) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    val from = kind.categories.indexOfFirst { it.id == picked }
                    moveTo(kind, from + if (e.key == Key.DirectionUp) -1 else 1)
                }
                true
            },
            state = list,
            verticalArrangement = if (phone) Arrangement.spacedBy(6.dp) else Arrangement.Top,
        ) {
            item(key = "done") {
                FocusRow(if (sorting != null) "Done putting in order" else "Done", { if (sorting != null) { sorting = null; picked = null } else onDone() }, Modifier.focusRequester(first), look = Look.MAIN)
            }
            kinds.forEach { kind ->
                // While one kind is being put in order, the others are out of the way.
                if (sorting != null && sorting != kind.key) return@forEach
                val off = hidden[kind.key].orEmpty()
                // Each kind folds away (Kevin, 25 November 2026); open while its categories are being put in order.
                val foldId = "Categories|" + kind.key
                val kindOpen = sorting == kind.key || Folds.isOpen(foldId)
                item(key = "h:" + kind.key) {
                    FocusRow(
                        kind.title, { if (sorting == null) Folds.flip(foldId) }, look = Look.OTHER, arrow = kindOpen, bold = true, fill = Looks.faint2,
                        below = (kind.categories.size - kind.categories.count { it.id in off }).toString() + " of " + kind.categories.size + " showing" + if (kindOpen && sorting == null) " · OK to close" else "",
                    )
                }
                if (!kindOpen) return@forEach
                if (sorting == null && kind.key == "live") {
                    item(key = "group:live") {
                        val on = Choices.groupedLive(context)
                        FocusRow(
                            "Group by topic: " + if (on) "On" else "Off", { Choices.groupedLive(context, !on) }, look = Look.OTHER,
                            below = if (on) "Sport, News, Entertainment and so on, free channels in with the rest" else "Your provider's own categories, and each free list's",
                        )
                    }
                }
                if (sorting == null) {
                    item(key = "sort:" + kind.key) {
                        FocusRow("Put " + kind.title + "'s categories in order", { sorting = kind.key; picked = null }, look = Look.OTHER, below = if (Choices.order(context, kind.key).isEmpty()) "In the order your provider sends them" else "In your own order")
                    }
                    item(key = "all:" + kind.key) { FocusRow("Show all of " + kind.title, { Choices.hidden(context, kind.key, emptySet()) }, look = Look.OTHER) }
                    item(key = "none:" + kind.key) { FocusRow("Hide all of " + kind.title, { Choices.hidden(context, kind.key, kind.categories.mapTo(HashSet()) { it.id }) }, look = Look.OTHER) }
                } else {
                    item(key = "reset:" + kind.key) {
                        FocusRow("Back to the order your provider sends", { Choices.order(context, kind.key, emptyList()); picked = null }, look = Look.OTHER)
                    }
                }
                itemsIndexed(kind.categories, key = { _, c -> kind.key + ":" + c.id }) { i, category ->
                    val isOff = category.id in off
                    if (sorting == kind.key) {
                        val isPicked = picked == category.id
                        FocusRow(
                            (if (isPicked) "↕  " else "") + category.name,
                            {
                                when {
                                    picked == null -> picked = category.id
                                    picked == category.id -> picked = null
                                    // Phone: tapping another category puts the picked one there.
                                    else -> { moveTo(kind, i); picked = null }
                                }
                            },
                            if (i == 0) Modifier.focusRequester(firstOfSort) else Modifier,
                            chosen = isPicked,
                        )
                    } else {
                        FocusRow(
                            (if (isOff) "✗  " else "✓  ") + category.name + " · " + (kind.counts[category.id] ?: 0) + if (isOff) " · hidden" else "",
                            { Choices.hidden(context, kind.key, if (isOff) off - category.id else off + category.id) },
                        )
                    }
                }
            }
            // Channels hidden one by one in Live TV: each can be brought back, or all at once.
            if (sorting == null) {
                val hiddenIds = HiddenChannels.all(context)
                val hiddenNames = library.channels.filter { it.id in hiddenIds }.groupBy { it.name }
                val hiddenOpen = Folds.isOpen("Categories|hidden")
                item(key = "h:channels") {
                    FocusRow("Hidden channels", { Folds.flip("Categories|hidden") }, look = Look.OTHER, arrow = hiddenOpen, bold = true, fill = Looks.faint2,
                        below = hiddenNames.size.toString() + " hidden" + if (hiddenOpen) " · OK to close" else "")
                }
                if (!hiddenOpen) Unit else if (hiddenNames.isEmpty()) {
                    item(key = "none:channels") { Note(if (phone) "None. Press and hold a channel in Live TV to hide it." else "None. Hold OK on a channel in Live TV to hide it.") }
                } else {
                    item(key = "all:channels") { FocusRow("Show all hidden channels again", { HiddenChannels.show(context, hiddenIds) }, look = Look.OTHER) }
                    hiddenNames.entries.sortedBy { it.key.lowercase() }.forEach { (name, list) ->
                        item(key = "ch:" + name) { FocusRow("✗  " + name + " · hidden", { HiddenChannels.show(context, list.map { it.id }) }) }
                    }
                }
            }
        }
    }
}

/** For the automatic checks only: the Categories screen as a TV shows it. */
@Composable
internal fun CategoriesForChecks(library: Library) {
    CategoriesScreen(library, onDone = {})
}

// --------------------------------------------------------------------------------------------- home

/**
 * Home, where the app opens. On a TV, like the Fire TV's own home: a tile for each section in a row
 * across the screen (◀ ▶ to move, OK to open), and under it a row of favourite channels to play
 * straight away. The channel last watched carries on at the top. On a phone the tiles sit three to a row.
 */
@Composable
private fun HomeScreen(
    library: Library,
    state: BrowseState,
    favourites: Favourites,
    homeFocus: FocusRequester,
    resume: FocusRequester,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    onOpen: (Section) -> Unit,
    onCarryOn: (Positions.Watching) -> Unit,
    modifier: Modifier = Modifier,
    onFilm: (Film) -> Unit = {},
    onShow: (Show) -> Unit = {},
) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val login = library.account != null
    val favs = favourites.keys
    val tiles = Section.entries.filter { it != Section.HOME }
    val channels = remember(library, favs, favourites.order) {
        library.groups.filter { g -> g.versions.any { Favourites.key(it.channel, login) in favs } }
            .sortedBy { g -> favourites.rank(g.versions.map { Favourites.key(it.channel, login) }) }
    }
    val playables = remember(channels) { channels.map { livePlayable(it, library.account, library.serverAheadSec) } }
    val clock by produceState(homeClock()) {
        while (true) {
            delay(10_000)
            value = homeClock()
        }
    }
    // TV: everything down to the section tiles stays put; the rows below scroll in their own space, so
    // nothing is pushed off the top. The margins keep clear of the edges a TV can cut off.
    Column(
        modifier.fillMaxSize().then(if (phone) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            // TV: a little tighter at the top than the bottom, so there is room for the next row to peek in below.
            .padding(start = if (phone) 8.dp else 48.dp, end = if (phone) 8.dp else 48.dp, top = if (phone) 8.dp else 14.dp, bottom = if (phone) 8.dp else 22.dp),
        verticalArrangement = Arrangement.spacedBy(if (phone) 14.dp else 6.dp),
    ) {
        // The top. Phone: the app's name and the time. TV, as on Freely: what the remote is on (or the channel last
        // watched) in big letters on the left, and the channel last watched still playing on the right.
        val last = LastLive.item
        val smallTv = remember(Choices.changes) { Choices.smallTv(context) }
        var hero by remember { mutableStateOf<HomeHero?>(null) }
        if (phone) {
            Column(Modifier.fillMaxWidth()) {
                KueLogo(36.dp, 30.sp)
                Text(clock, color = Soft, fontSize = 17.sp)
            }
        } else {
            val lastGroup = remember(library, last) {
                last?.let { l -> library.groups.firstOrNull { g -> g.versions.any { it.channel.url == l.url } } ?: library.groups.firstOrNull { it.name == l.name } }
            }
            val shownHero = hero ?: (lastGroup ?: channels.firstOrNull())?.let { HomeHero.OnChannel(it) }
            // The banner of what is trending on Netflix, Prime Video, iPlayer and the rest, in place of Amazon's.
            // Until it has been fetched (or with no internet): the channel last watched, as before.
            LaunchedEffect(Unit) { Trending.load(context) }
            val slides = Trending.slides
            // 222 tall (Kevin, 25 November 2026: at 256 the row under the tiles was pushed off the screen, with room
            // spare under the words). The same lines of words as at 256: the clock and the service share one line now.
            if (slides.isNotEmpty()) TrendingBanner(slides, clock, Modifier.fillMaxWidth().height(222.dp))
            else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KueLogo(30.dp, 24.sp)
                        Spacer(Modifier.width(18.dp))
                        Text(clock, color = Soft, fontSize = 16.sp, maxLines = 1)
                    }
                    Spacer(Modifier.height(10.dp))
                    if (shownHero != null) HeroWords(shownHero, library.account)
                }
                if (last != null && smallTv) MiniTv(last, Modifier.width(SIDE_WIDTH))
                else if (shownHero != null) HeroPicture(shownHero, Modifier.width(SIDE_WIDTH))
            }
        }

        // TV: a clear gap under the banner before the section tiles (Kevin, 21 November 2026).
        if (!phone) Spacer(Modifier.height(8.dp))
        if (phone) {
            tiles.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { s ->
                        Tile({ onOpen(s) }, Modifier.weight(1f).aspectRatio(1.1f)) { focused ->
                            SectionIcon(s, if (focused) Color.Black else AccentInk, Modifier.size(40.dp))
                            Spacer(Modifier.height(8.dp))
                            Text(s.label, color = if (focused) Color.Black else Ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    // A short last row keeps its tiles the same size as the others.
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else {
            // All the tiles are drawn, so the one to land on can always take focus, even when it is off to the right.
            Row(
                Modifier.fillMaxWidth().focusRestorer().focusGroup().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                tiles.forEach { s ->
                    // Shorter than before, the picture beside the name, so the banner above can be taller (Kevin, 23 November 2026).
                    Tile(
                        { onOpen(s) },
                        Modifier.size(width = 150.dp, height = 54.dp).then(if (s == state.cameFrom) Modifier.focusRequester(homeFocus) else Modifier),
                    ) { focused ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionIcon(s, if (focused) Color.Black else AccentInk, Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(s.label, color = if (focused) Color.Black else Ink, fontSize = 15.sp, fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        // The rows below the tiles, each with its heading, as on Freely: pictures with their names under them.
        // On a TV they show whole: a row that would be cut off at the bottom stays hidden until the remote moves
        // down to it, and the rows then move up a row at a time.
        val blockSpacing = Arrangement.spacedBy(if (phone) 14.dp else 4.dp)
        val rowGap = Arrangement.spacedBy(if (phone) 12.dp else 18.dp)
        val rowPadding = PaddingValues(horizontal = 10.dp, vertical = if (phone) 6.dp else 4.dp)
        // The TV's apps for the app rows, read once each time KueTV comes to the front, sorted into the rows in
        // the person's order. Hold OK on one to move it; Back or OK puts it down.
        val deviceApps by produceState(emptyList<DeviceApps.App>(), Resumes.count) { value = withContext(Dispatchers.IO) { DeviceApps.list(context) } }
        val arrangedApps = remember(deviceApps, AppOrder.changes) { AppOrder.arrange(context, deviceApps) }
        var movingApp by remember { mutableStateOf<String?>(null) }
        val moveFocus = remember { FocusRequester() }
        BackHandler(enabled = movingApp != null) { movingApp = null }
        SideEffect { HomeMove.active = movingApp != null }
        val rows: List<@Composable () -> Unit> = listOf(
        { Column(verticalArrangement = blockSpacing) {
        Heading("Favourite channels")
        if (channels.isEmpty()) {
            Note(if (phone) "Press and hold a channel in Live TV to make it a favourite. Favourites show here." else "Hold OK on a channel in Live TV to make it a favourite. Favourites show here.")
        } else {
            // Opens on the channel that was playing, so coming back from the player lands on it.
            val list = remember { LazyListState(channels.indexOfFirst { "home:" + it.id == state.resumeKey }.coerceAtLeast(0)) }
            LazyRow(Modifier.fillMaxWidth().focusRestorer(), state = list, contentPadding = rowPadding, horizontalArrangement = rowGap) {
                itemsIndexed(channels, key = { _, c -> c.id }) { i, channel ->
                    val key = "home:" + channel.id
                    val onNow = guideFor(library.account, channel.versions[channel.start].channel.id, channel.name)
                        ?.let { g -> val at = System.currentTimeMillis(); g.firstOrNull { it.startMs <= at && it.stopMs > at } }
                    HomeCard(
                        { onPlay(playables, i, true, key) },
                        Modifier.width(if (phone) 150.dp else 152.dp).then(if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier),
                        16f / 9f,
                        onNow?.title?.ifBlank { null } ?: channel.name,
                        if (onNow?.title.isNullOrBlank()) null else channel.name,
                        onHold = { favourites.toggleAll(channel.versions.map { Favourites.key(it.channel, login) }) },
                        onFocus = { hero = HomeHero.OnChannel(channel) },
                        bar = onNow?.let { ((System.currentTimeMillis() - it.startMs).toFloat() / (it.stopMs - it.startMs).coerceAtLeast(1)).coerceIn(0f, 1f) },
                    ) {
                        if (channel.logo.isNotBlank()) AsyncImage(model = channel.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(14.dp))
                        else Text(channel.name, color = Soft, fontSize = 15.sp, maxLines = 2, modifier = Modifier.padding(8.dp))
                    }
                }
            }
        }
        } },
        { Column(verticalArrangement = blockSpacing) {
        // The channels watched lately, newest first, as Live TV's "Recently watched" (Kevin, 16 December 2026:
        // "Can't see a recently played").
        val recentNow = Recent.changes
        val recent = remember(library, recentNow) { Recent.pick(library.groups, Recent.all(context)) { g -> g.versions.map { it.channel.url } } }
        if (recent.isNotEmpty()) {
            val recentPlay = remember(recent) { recent.map { livePlayable(it, library.account, library.serverAheadSec) } }
            Heading("Recently watched")
            val recentList = remember { LazyListState(recent.indexOfFirst { "recent:" + it.id == state.resumeKey }.coerceAtLeast(0)) }
            LazyRow(Modifier.fillMaxWidth().focusRestorer(), state = recentList, contentPadding = rowPadding, horizontalArrangement = rowGap) {
                itemsIndexed(recent, key = { _, c -> c.id }) { i, channel ->
                    val key = "recent:" + channel.id
                    val onNow = guideFor(library.account, channel.versions[channel.start].channel.id, channel.name)
                        ?.let { g -> val at = System.currentTimeMillis(); g.firstOrNull { it.startMs <= at && it.stopMs > at } }
                    HomeCard(
                        { onPlay(recentPlay, i, true, key) },
                        Modifier.width(if (phone) 150.dp else 152.dp).then(if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier),
                        16f / 9f,
                        onNow?.title?.ifBlank { null } ?: channel.name,
                        if (onNow?.title.isNullOrBlank()) null else channel.name,
                        onHold = { favourites.toggleAll(channel.versions.map { Favourites.key(it.channel, login) }) },
                        onFocus = { hero = HomeHero.OnChannel(channel) },
                        bar = onNow?.let { ((System.currentTimeMillis() - it.startMs).toFloat() / (it.stopMs - it.startMs).coerceAtLeast(1)).coerceIn(0f, 1f) },
                    ) {
                        if (channel.logo.isNotBlank()) AsyncImage(model = channel.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(14.dp))
                        else Text(channel.name, color = Soft, fontSize = 15.sp, maxLines = 2, modifier = Modifier.padding(8.dp))
                    }
                }
            }
        }
        } },
        { Column(verticalArrangement = blockSpacing) {
        // Films and episodes left part way through: OK carries on from where it was left.
        val carry = remember(Positions.changes) { Positions.watching(context) }
        if (carry.isNotEmpty()) {
            Heading("Carry on watching")
            val carryList = remember { LazyListState(carry.indexOfFirst { "carry:" + it.url == state.resumeKey }.coerceAtLeast(0)) }
            LazyRow(Modifier.fillMaxWidth().focusRestorer(), state = carryList, contentPadding = rowPadding, horizontalArrangement = rowGap) {
                itemsIndexed(carry, key = { _, w -> w.url }) { _, w ->
                    val key = "carry:" + w.url
                    val left = ((w.lengthMs - w.positionMs) / 60_000).coerceAtLeast(1).toString() + " min left"
                    HomeCard(
                        { onCarryOn(w) },
                        Modifier.width(if (phone) 150.dp else 152.dp).then(if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier),
                        16f / 9f,
                        w.name,
                        left,
                        onFocus = { hero = HomeHero.Plain(w.name, left, "", w.poster) },
                        // How far through.
                        bar = if (w.lengthMs > 0) (w.positionMs.toFloat() / w.lengthMs).coerceIn(0f, 1f) else 0f,
                    ) {
                        if (w.poster.isNotBlank()) AsyncImage(model = w.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Text(w.name, color = Soft, fontSize = 14.sp, maxLines = 3, modifier = Modifier.padding(8.dp))
                    }
                }
            }
        }
        } },
        // TV: live channels that open straight into their own app's live player, as Freely does.
        { if (!phone) Column(verticalArrangement = blockSpacing) {
            val liveHere = LiveInApps.all
            val aerial by produceState(false) { value = withContext(Dispatchers.Default) { Aerial.available(context) } }
            Heading("Live in their own apps")
            LazyRow(Modifier.fillMaxWidth().focusRestorer(), contentPadding = rowPadding, horizontalArrangement = rowGap) {
                // The TV's own aerial channels, first: they work with no internet.
                // Each card filled with one of the Kue colour blends, in turn, so the names stand out (Kevin, 23 November 2026).
                if (aerial) item(key = "aerial") {
                    val look = CARD_FILLS[0]
                    HomeCard({ if (!Aerial.open(context)) kueToast(context, "The TV's aerial channels wouldn't open.") },
                        Modifier.width(136.dp), 16f / 9f, "Aerial TV", "This TV", fill = look.first) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            KueIcon(Glyph.AERIAL, look.second, Modifier.size(26.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Aerial", color = look.second, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
                itemsIndexed(liveHere, key = { _, c -> c.link }) { i, c ->
                    val look = CARD_FILLS[(i + if (aerial) 1 else 0) % CARD_FILLS.size]
                    HomeCard({ LiveInApps.open(context, c) }, Modifier.width(136.dp), 16f / 9f, c.name, c.app, fill = look.first) {
                        Text(c.name, color = look.second, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp))
                    }
                }
            }
        } },
        // TV: RTÉ Player catch-up, one row: everything RTÉ One and RTÉ2 showed. Programmes RTÉ keeps to Ireland
        // may not play away from Ireland; Kevin chose to have them all in the one row anyway (20 November 2026).
        { if (!phone) Column(verticalArrangement = blockSpacing) {
            LaunchedEffect(Unit) { RteCatchUp.load() }
            val shows = RteCatchUp.list
            if (shows.isNotEmpty()) {
                Heading("RTÉ Player catch-up")
                LazyRow(Modifier.fillMaxWidth().focusRestorer(), contentPadding = rowPadding, horizontalArrangement = rowGap) {
                    itemsIndexed(shows, key = { _, c -> c.guid }) { _, c ->
                        HomeCard({ RteCatchUp.open(context, c) }, Modifier.width(136.dp), 16f / 9f, c.title, "RTÉ Player") {
                            if (c.image.isNotBlank()) AsyncImage(model = c.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Text(c.title, color = Ink, fontSize = 16.sp, maxLines = 2, modifier = Modifier.padding(8.dp))
                        }
                    }
                }
            }
        } },
        // TV: Pluto TV's live channels, each opening straight into Pluto TV playing it.
        { if (!phone) Column(verticalArrangement = blockSpacing) {
            LaunchedEffect(Unit) { PlutoChannels.load() }
            val pluto = PlutoChannels.list
            if (pluto.isNotEmpty()) {
                Heading("Pluto TV")
                LazyRow(Modifier.fillMaxWidth().focusRestorer(), contentPadding = rowPadding, horizontalArrangement = rowGap) {
                    itemsIndexed(pluto, key = { _, c -> c.slug }) { _, c ->
                        HomeCard({ PlutoChannels.open(context, c) }, Modifier.width(136.dp), 16f / 9f, c.name, null) {
                            if (c.logo.isNotBlank()) AsyncImage(model = c.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(12.dp))
                            else Text(c.name, color = Ink, fontSize = 16.sp, maxLines = 2, modifier = Modifier.padding(8.dp))
                        }
                    }
                }
            }
        } },
        // TV: every app on the TV, with the TV's own settings at the end, as on Freely. KueTV can be the TV's
        // home screen, so this is the way to Freely, Prime Video and the rest.
        // TV: the TV's apps, each sorted into its row by what it is: an app installed later lands in the right row
        // by itself, the next time Home shows. The TV's own settings at the end of the last row.
        *(AppOrder.rows.zip(listOf("TV channel apps", "Movies and series apps", "Music apps", "Other apps")).map { (kind, title) ->
        @Composable { if (!phone) {
            var rowFocused by remember { mutableStateOf(false) }
            Column(Modifier.onFocusChanged { rowFocused = it.hasFocus }, verticalArrangement = blockSpacing) {
            val these = arrangedApps[kind].orEmpty()
            if (these.isNotEmpty()) {
            val moving = these.firstOrNull { it.packageName == movingApp }
            Heading(
                when {
                    moving != null -> "Moving " + moving.name + " · ◀ ▶ along · ▲ ▼ another row · OK to put it down"
                    rowFocused && movingApp == null -> "$title · hold OK on one to move it"
                    else -> title
                },
            )
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            // The app being moved stays in sight and keeps the remote, in this row or the one it moved to.
            LaunchedEffect(movingApp, AppOrder.changes) {
                val at = these.indexOfFirst { it.packageName == movingApp }
                if (at < 0) return@LaunchedEffect
                val seen = listState.layoutInfo.visibleItemsInfo.map { it.index }
                if (at !in seen.dropLast(1)) listState.scrollToItem((at - 1).coerceAtLeast(0))
                withFrameNanos { }
                runCatching { moveFocus.requestFocus() }
            }
            LazyRow(Modifier.fillMaxWidth().focusRestorer(), state = listState, contentPadding = rowPadding, horizontalArrangement = rowGap) {
                itemsIndexed(these, key = { _, a -> a.packageName }) { _, a ->
                    val isMoving = a.packageName == movingApp
                    // Amazon's own apps can pass through Amazon's home screen as they open: it is let be for a moment.
                    HomeCard({ if (a.packageName.startsWith("com.amazon.")) Launcher.openLeavingHome(context, a.packageName) else TvAppsOnDevice.open(context, a.packageName) },
                        Modifier.width(136.dp).then(
                            if (!isMoving) Modifier
                            else Modifier.focusRequester(moveFocus).onPreviewKeyEvent { e ->
                                val down = e.type == KeyEventType.KeyDown
                                when (e.key) {
                                    Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> {
                                        if (down) {
                                            val dx = if (e.key == Key.DirectionLeft) -1 else if (e.key == Key.DirectionRight) 1 else 0
                                            val dy = if (e.key == Key.DirectionUp) -1 else if (e.key == Key.DirectionDown) 1 else 0
                                            AppOrder.move(context, deviceApps, a.packageName, dx, dy)
                                        }
                                        true
                                    }
                                    // OK puts it down. Held-down repeats (from the hold that picked it up) are passed over.
                                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                        if (down && e.nativeKeyEvent.repeatCount == 0) movingApp = null
                                        true
                                    }
                                    else -> false
                                }
                            },
                        ),
                        16f / 9f, a.name, if (isMoving) "Moving" else null,
                        onHold = { movingApp = a.packageName },
                    ) {
                        a.picture?.let { androidx.compose.foundation.Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp)) }
                            ?: Text(a.name, color = Soft, fontSize = 14.sp, maxLines = 2, modifier = Modifier.padding(8.dp))
                    }
                }
            }
            }
            }
        } }
        }).toTypedArray(),
        // Favourite films and series, each in a row of posters. Hold OK takes one off.
        { Column(verticalArrangement = blockSpacing) {
            val favFilms = remember(library, favs) { library.films.filter { Favourites.key(it, login) in favs } }
            PosterRow("Favourite movies", favFilms, { "homefilm:" + it.id }, { it.name }, { it.poster }, state, resume, onFilm,
                hero = { f -> val about = state.filmAbout[f.id]; HomeHero.Plain(f.name, about?.line.orEmpty(), about?.plot.orEmpty(), f.poster) },
                onHero = { hero = it }) { favourites.toggle(Favourites.key(it, login)) }
        } },
        { Column(verticalArrangement = blockSpacing) {
            val favShows = remember(library, favs) { library.shows.filter { Favourites.key(it) in favs } }
            PosterRow("Favourite series", favShows, { "homeshow:" + it.id }, { it.name }, { it.poster }, state, resume, onShow,
                hero = { sh -> HomeHero.Plain(sh.name, sh.about.line, sh.about.plot, sh.poster) },
                onHero = { hero = it }) { favourites.toggle(Favourites.key(it)) }
        } },
        )
        if (phone) Column(verticalArrangement = blockSpacing) { rows.forEach { it() } }
        else WholeRows(rows, Modifier.fillMaxWidth().weight(1f), peekBelow = 22.dp)
    }
}

/** Whether an app on Home is being moved with the remote. */
private object HomeMove {
    @Volatile var active = false
}

/**
 * Rows stacked down the screen, shown whole: a row that would be cut off at the bottom is hidden until the
 * remote moves down to it; then the rows move up so it shows in full. Moving up brings rows back.
 *
 * The first row below the whole ones peeks in at the bottom, faded out downwards, so it is plain there are
 * more rows below (Kevin, 20 November 2026). It may run [peekBelow] into the space under the rows.
 */
@Composable
private fun WholeRows(rows: List<@Composable () -> Unit>, modifier: Modifier = Modifier, peekBelow: Dp = 0.dp) {
    var focusedRow by remember { mutableIntStateOf(-1) }
    val top = remember { intArrayOf(0) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val gap = with(density) { 6.dp.roundToPx() }
    val extra = with(density) { peekBelow.roundToPx() }
    // Too little of a row to be worth showing.
    val least = with(density) { 24.dp.roundToPx() }
    // The row peeking in, and how much of it shows (in pixels).
    var peek by remember { mutableStateOf(-1 to 0f) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = rememberCoroutineScope()
    // Each row's height at the last layout: rows with nothing in them (0) are passed over going up.
    val heightsSeen = remember { arrayOf(IntArray(0)) }
    androidx.compose.ui.layout.Layout(
        content = {
            rows.forEachIndexed { i, row ->
                Box(
                    Modifier
                        .onFocusChanged { if (it.hasFocus) focusedRow = i }
                        // Up from the top row shown: the rows above sit out of sight, where the remote went past them
                        // to the section tiles. So the row above is put back in place first, then the remote moves up.
                        .onPreviewKeyEvent { e ->
                            // (Not while an app is being moved: then Up moves the app, not the remote.)
                            if (e.key != Key.DirectionUp || i == 0 || i != top[0] || HomeMove.active) return@onPreviewKeyEvent false
                            if (e.type == KeyEventType.KeyDown) {
                                var above = i - 1
                                while (above > 0 && heightsSeen[0].getOrElse(above) { 1 } == 0) above--
                                focusedRow = above
                                scope.launch {
                                    withFrameNanos { }
                                    withFrameNanos { }
                                    focusManager.moveFocus(androidx.compose.ui.focus.FocusDirection.Up)
                                }
                            }
                            true
                        }
                        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            val (row, shows) = peek
                            // Its heading clear, then fading away to nothing by the bottom of the screen.
                            if (row == i && shows > 0f) drawRect(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    0f to Color.Black, 0.3f to Color.Black.copy(alpha = 0.8f), 1f to Color.Transparent, startY = 0f, endY = shows,
                                ),
                                blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                            )
                        },
                ) { row() }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)) }
        val heights = placeables.map { if (it.height > 0) it.height + gap else 0 }
        heightsSeen[0] = placeables.map { it.height }.toIntArray()
        val room = constraints.maxHeight
        val f = focusedRow
        var t = top[0].coerceIn(0, (placeables.size - 1).coerceAtLeast(0))
        if (f in placeables.indices) {
            if (f < t) t = f
            while (t < f && (t..f).sumOf { heights[it] } - gap > room) t++
        }
        top[0] = t
        // Which row peeks in: the first one below the whole ones, when enough of it would show.
        var nowPeek = -1 to 0f
        run {
            var y = -(0 until t).sumOf { heights[it] }
            placeables.forEachIndexed { i, p ->
                val whole = y >= 0 && y + p.height <= room
                if (!whole && i != t && y >= 0 && nowPeek.first < 0) {
                    val shows = room + extra - y
                    if (shows >= least && p.height > 0) nowPeek = i to shows.toFloat()
                    return@run
                }
                y += heights[i]
            }
        }
        if (nowPeek != peek) peek = nowPeek
        layout(constraints.maxWidth, room) {
            var y = -(0 until t).sumOf { heights[it] }
            placeables.forEachIndexed { i, p ->
                val whole = y >= 0 && y + p.height <= room
                p.placeWithLayer(0, y) { alpha = if (whole || i == t || i == nowPeek.first) 1f else 0f }
                y += heights[i]
            }
        }
    }
}

/** A row on Home of favourite films or series: their posters; OK plays the film or opens the series. */
@Composable
private fun <T> PosterRow(
    title: String, items: List<T>, key: (T) -> String, name: (T) -> String, poster: (T) -> String, state: BrowseState, resume: FocusRequester,
    onOpen: (T) -> Unit, hero: (T) -> HomeHero = { HomeHero.Plain(name(it), "", "", poster(it)) }, onHero: (HomeHero) -> Unit = {}, onHold: (T) -> Unit,
) {
    if (items.isEmpty()) return
    val phone = LocalPhone.current
    Heading(title)
    LazyRow(
        Modifier.fillMaxWidth().focusRestorer(),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(if (phone) 12.dp else 18.dp),
    ) {
        itemsIndexed(items, key = { _, it -> key(it) }) { _, item ->
            HomeCard(
                { state.resumeKey = key(item); onOpen(item) },
                Modifier.width(if (phone) 110.dp else 76.dp).then(if (key(item) == state.resumeKey) Modifier.focusRequester(resume) else Modifier),
                2f / 3f,
                name(item),
                null,
                onHold = { onHold(item) },
                onFocus = { onHero(hero(item)) },
            ) {
                if (poster(item).isNotBlank()) AsyncImage(model = poster(item), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Text(name(item), color = Soft, fontSize = 14.sp, maxLines = 4, modifier = Modifier.padding(8.dp))
            }
        }
    }
}

/**
 * The banner across the top of Home on a TV, in place of Amazon's: what is trending on each streaming service,
 * a title at a time, with its picture. It moves on by itself every eight seconds; with the remote on it,
 * ◀ ▶ go back and on, and OK opens that service's app.
 */
@Composable
private fun TrendingBanner(slides: List<Trending.Slide>, clock: String, modifier: Modifier) {
    val context = LocalContext.current
    var at by remember { mutableIntStateOf(0) }
    var focused by remember { mutableStateOf(false) }
    var moved by remember { mutableIntStateOf(0) }
    LaunchedEffect(slides.size, moved) {
        while (true) {
            // Long enough for words that scroll to be read to the end.
            delay(12_000)
            at = (at + 1) % slides.size
        }
    }
    val slide = slides[at.coerceIn(0, slides.size - 1)]
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.clip(shape).background(Panel)
            .then(if (focused) Modifier.border(3.dp, Accent, shape) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (!focused || (e.key != Key.DirectionLeft && e.key != Key.DirectionRight)) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    at = (at + if (e.key == Key.DirectionLeft) slides.size - 1 else 1) % slides.size
                    moved++
                }
                true
            }
            .press({ Trending.open(context, slide.service) }, null),
    ) {
        androidx.compose.animation.Crossfade(slide, label = "banner") { s ->
            Box(Modifier.fillMaxSize()) {
                // The picture fills the right two thirds and fades into the panel on its left.
                // Cropped from the top, so heads and the tops of pictures are kept (cut from the middle, they were lost).
                AsyncImage(model = s.picture, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxHeight().fillMaxWidth(0.66f).align(Alignment.CenterEnd))
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Panel, 0.36f to Panel, 0.62f to Panel.copy(alpha = 0f))))
                Column(Modifier.fillMaxHeight().fillMaxWidth(0.52f).padding(start = 20.dp, top = 10.dp, bottom = 8.dp, end = 8.dp)) {
                    Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true), verticalAlignment = Alignment.CenterVertically) {
                        KueLogo(24.dp, 17.sp)
                        Spacer(Modifier.width(14.dp))
                        Text(clock, color = Soft, fontSize = 14.sp, maxLines = 1)
                        Spacer(Modifier.width(14.dp))
                        // Whole, never cut short (Kevin, 25 November 2026: "Trending · BBC iPla..."): the line may run on
                        // past the words' column, over the dark edge of the picture.
                        Text(
                            (if (s.popular) "Most popular · " else "Trending · ") + s.service, color = AccentInk, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f)),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    // Nothing cut off (Kevin, 23 November 2026): a long name takes two lines, and words that don't fit
                    // scroll up by themselves.
                    Text(s.title, color = Ink, fontSize = 24.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    // The words take all the room down to the bottom, in whole lines, up to 7 (Kevin, 24 November 2026:
                    // 2 or 3 more lines, and a touch slower), and scroll up by themselves when there are more.
                    if (s.about.isNotBlank()) {
                        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(top = 2.dp).weight(1f).fillMaxWidth()) {
                            val line = with(androidx.compose.ui.platform.LocalDensity.current) { (15.sp * 1.3f).toDp() }
                            AutoScrollText(s.about, Soft, 15.sp, (maxHeight / line).toInt().coerceIn(1, 7), msPerDot = 45)
                        }
                    } else Spacer(Modifier.weight(1f))
                    if (focused) Text("◀ ▶ more · OK opens the app", color = Soft, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
        // Where this one is among them: a dot for each, along the bottom right.
        Row(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            slides.indices.forEach { i ->
                Box(Modifier.size(if (i == at) 7.dp else 5.dp).clip(RoundedCornerShape(50)).background(if (i == at) Accent else Ink.copy(alpha = 0.5f)))
            }
        }
    }
}

/** What the big space at the top of Home tells about: a channel (what is on it), or a film, series or thing to carry on. */
private sealed interface HomeHero {
    class OnChannel(val group: ChannelGroup) : HomeHero
    class Plain(val title: String, val line: String, val about: String, val picture: String) : HomeHero
}

/** The words at the top of Home: a channel's name, what is on now in big letters, its times and what it is about. */
@Composable
private fun HeroWords(hero: HomeHero, account: Account?) {
    var kicker = ""
    var title = ""
    var line = ""
    var about = ""
    when (hero) {
        is HomeHero.OnChannel -> {
            val g = hero.group
            val guide = guideFor(account, g.versions[g.start].channel.id, g.name)
            val at = System.currentTimeMillis()
            val onNow = guide?.firstOrNull { it.startMs <= at && it.stopMs > at }
            val clock = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
            kicker = g.name
            title = onNow?.title?.ifBlank { null } ?: g.name
            line = if (onNow == null) "" else "Now · " + clock.format(java.util.Date(onNow.startMs)) + " to " + clock.format(java.util.Date(onNow.stopMs))
            about = onNow?.description.orEmpty()
        }
        is HomeHero.Plain -> {
            title = hero.title
            line = hero.line
            about = hero.about
        }
    }
    Column(Modifier.fillMaxWidth()) {
        if (kicker.isNotBlank() && kicker != title) Text(kicker, color = Soft, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(title, color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (line.isNotBlank()) Text(line, color = AccentInk, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        if (about.isNotBlank()) Text(about, color = Soft, fontSize = 16.sp, lineHeight = 21.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

/** With the small TV turned off: the picture of what the remote is on, top right of Home. */
@Composable
private fun HeroPicture(hero: HomeHero, modifier: Modifier) {
    val picture = when (hero) {
        is HomeHero.OnChannel -> hero.group.logo
        is HomeHero.Plain -> hero.picture
    }
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(Panel), contentAlignment = Alignment.Center) {
        if (picture.isNotBlank()) AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(if (hero is HomeHero.OnChannel) 24.dp else 0.dp))
    }
}

/**
 * A picture on Home with its name under it, as on Freely. The remote on it: a yellow edge round the picture,
 * which grows a little, and the name turns yellow. [bar] is how far through, when there is one to show.
 */
@Composable
private fun HomeCard(
    onClick: () -> Unit,
    modifier: Modifier,
    ratio: Float,
    title: String,
    below: String?,
    onHold: (() -> Unit)? = null,
    onFocus: () -> Unit = {},
    bar: Float? = null,
    /** A colour fill in place of the plain grey, for cards with words rather than a picture. */
    fill: Brush? = null,
    picture: @Composable BoxScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Column(modifier.onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }.press(onClick, onHold)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(ratio).scale(if (focused) 1.05f else 1f).clip(shape)
                // The same Kue box as the tiles and KueSounds' boxes (Kevin, 30 November 2026: "check colours and shades
                // match between the apps"); it was a grey wash.
                .then(if (fill != null) Modifier.background(fill) else Modifier.background(Brush.verticalGradient(listOf(Looks.nowCell, Panel))))
                .then(if (focused) Modifier.border(3.dp, Accent, shape) else if (fill == null) Modifier.border(1.dp, Soft.copy(alpha = 0.45f), shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) { picture() }
        if (bar != null) {
            Box(Modifier.padding(top = 5.dp).fillMaxWidth().height(3.dp).background(Looks.faint2, RoundedCornerShape(2.dp))) {
                Box(Modifier.fillMaxWidth(bar).fillMaxHeight().background(Accent, RoundedCornerShape(2.dp)))
            }
        }
        Text(
            title, color = if (focused) AccentInk else Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        if (below != null) Text(below, color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
    }
}

/** What is on a channel, as far as is known: the provider's guide, or with no login the free guides. Null while it is being found. */
@Composable
private fun guideFor(primary: Account?, channelId: String, name: String): List<Programme>? {
    val account = Combined.accountFor(primary, channelId)
    if (account == null) return remember(channelId, FreeGuides.changes) { FreeGuides.lookup(name) }
    val guide by keyedState(channelId, { NowNext.cached(channelId) }) {
        if (value != null) return@keyedState
        delay(500)
        value = try {
            NowNext.get(account, channelId, name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    return guide
}

/** A film or series to show at the side: its name, poster and details; [catalogue] is its kind and number in the film index, to ask for details missing. */
internal class InfoCard(
    val name: String, val poster: String, val about: About, val catalogue: Pair<String, String>? = null,
    /** "movie" or "series", so details missing from where it came from can be looked up by its name. */
    val kind: String? = null,
    /** Where it can be watched: your provider, the catalogues, the streaming apps. */
    val places: List<String> = emptyList(),
)

internal const val SEARCH_ALL = "All"
internal const val SORT_BEST = "Best match"

/** A copy filmed in a cinema, by its name: "CAM Focker In-Law", "Film (2026) HDCAM", "[CAMRip] Film". Capitals only, so "Cam" the film isn't one. */
internal fun isCam(name: String): Boolean = Regex("(^|[^A-Za-z])(HD)?CAM(RIP|Rip)?([^A-Za-z]|$)").containsMatchIn(name)
internal val SEARCH_SORTS = listOf(SORT_BEST, "Newest", "Oldest", "A–Z")

/**
 * Search's movies or series in the order picked: as found (best match), by year newest or oldest first (those without a
 * year last), or by title A to Z with a leading "The" or "A" not counted. Plain Kotlin, so it can be checked.
 */
internal fun <T> sortHits(list: List<T>, sort: String, title: (T) -> String, year: (T) -> String): List<T> {
    val yearOf: (T) -> Int? = { Regex("\\d{4}").find(year(it))?.value?.toIntOrNull() }
    return when (sort) {
        "Newest" -> list.sortedWith(compareBy<T> { yearOf(it) == null }.thenByDescending { yearOf(it) ?: 0 })
        "Oldest" -> list.sortedWith(compareBy<T> { yearOf(it) == null }.thenBy { yearOf(it) ?: 0 })
        "A–Z" -> list.sortedBy { title(it).lowercase().removePrefix("the ").removePrefix("a ").trim() }
        else -> list
    }
}
internal val SEARCH_KINDS = listOf(SEARCH_ALL, "Movies", "Series", "Live TV")

/**
 * Beside an open series, or a film or series in Search, on a TV: the poster (when there is one), the name, the year,
 * kind and rating, and what it is about, scrolling up by itself when long. Details the list didn't have are asked of
 * the film index.
 */
@Composable
private fun InfoBox(card: InfoCard, modifier: Modifier) {
    // What the place it came from didn't say is asked of the film index: by its number when known, else by its name
    // (Kevin, 17 December 2026: Search had "a lack of info about the programme the way it has in their native panels").
    val fetched by produceState<CatItem?>(null, card.name, card.catalogue, card.kind) {
        if (card.about.plot.isNotBlank() && card.poster.isNotBlank() && card.about.backdrop.isNotBlank()) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val (type, id) = card.catalogue ?: card.kind?.let { k -> AddOns.idFor(k, card.name)?.let { k to it } } ?: return@runCatching null
                AddOns.meta(type, id)
            }.getOrNull()
        }
    }
    val got = fetched?.about
    val about = card.about.copy(
        plot = card.about.plot.ifBlank { got?.plot.orEmpty() },
        genre = card.about.genre.ifBlank { got?.genre.orEmpty() },
        year = card.about.year.ifBlank { got?.year.orEmpty() },
        rating = card.about.rating.ifBlank { got?.rating.orEmpty() },
        minutes = if (card.about.minutes > 0) card.about.minutes else got?.minutes ?: 0,
        backdrop = card.about.backdrop.ifBlank { got?.backdrop.orEmpty() },
    )
    val poster = card.poster.ifBlank { fetched?.poster.orEmpty() }
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // The wide picture when there is one, as a TV's own panels show; the poster otherwise.
        if (about.backdrop.isNotBlank()) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Looks.faint)) {
                AsyncImage(model = about.backdrop, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        } else if (poster.isNotBlank()) {
            Box(Modifier.fillMaxWidth(0.5f).aspectRatio(2f / 3f).clip(RoundedCornerShape(10.dp)).background(Looks.faint).align(Alignment.CenterHorizontally)) {
                AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Text(card.name, color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (about.line.isNotBlank()) Text(about.line, color = AccentInk, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (card.places.isNotEmpty()) Text("Watch on: " + card.places.joinToString(" · ") { it.substringBefore(" · ") }, color = Ink, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (about.plot.isNotBlank()) AutoScrollText(about.plot, Soft, 15.sp, 12)
        else if ((card.catalogue == null && card.kind == null) || fetched != null) Text("No details for this one.", color = Soft, fontSize = 14.sp)
    }
}

/** An episode's picture, beside its name. */
@Composable
private fun EpisodePicture(url: String) {
    Box(Modifier.size(width = 112.dp, height = 63.dp).clip(RoundedCornerShape(6.dp)).background(Looks.faint)) {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

private fun barClock(): String = java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK).format(java.util.Date())

private fun homeClock(): String = java.text.SimpleDateFormat("EEEE d MMMM · HH:mm", java.util.Locale.UK).format(java.util.Date())

/**
 * The colour blends for Home's "Live in their own apps" cards, from KueTV's motion colours: sky blue, turf green
 * and gold, each running corner to corner, with the colour its words are drawn in.
 */
private val CARD_FILLS: List<Pair<Brush, Color>> = listOf(
    Brush.linearGradient(listOf(Color(0xFF2B7FD6), Color(0xFF5AB0FF))) to Color.White,
    Brush.linearGradient(listOf(Color(0xFF0C9F5F), Color(0xFF2FCF86))) to Color.White,
    Brush.linearGradient(listOf(Color(0xFF2B7FD6), Color(0xFF2FCF86))) to Color.White,
    Brush.linearGradient(listOf(Color(0xFFC98A00), Color(0xFFFFC53D))) to Color(0xFF1A1300),
    Brush.linearGradient(listOf(Color(0xFF0C9F5F), Color(0xFF5AB0FF))) to Color.White,
)

/** A tile on Home: dark until the remote lands on it, then yellow and a little bigger. */
@Composable
private fun Tile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHold: (() -> Unit)? = null,
    content: @Composable ColumnScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier
            .scale(if (focused) 1.06f else 1f)
            .clip(RoundedCornerShape(16.dp))
            .focusRing(focused, RoundedCornerShape(16.dp))
            // The Kue box (Kevin, 30 November 2026, the same in every Kue app): a fade from the raised shade (#263A63 in
            // the Kue blue look, as in KueSounds) down to the panel, with the thin edge. Yellow when the remote is on it.
            .then(
                if (focused) Modifier.background(Accent)
                else Modifier.background(Brush.verticalGradient(listOf(Looks.nowCell, Panel)))
                    .border(1.dp, Soft.copy(alpha = 0.45f), RoundedCornerShape(16.dp)),
            )
            .onFocusChanged { focused = it.isFocused }
            .press(onClick, onHold)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) { content(focused) }
}

/** A plain drawn picture for each section, so the tiles read at a glance from the sofa. */
@Composable
private fun SectionIcon(section: Section, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val line = w * 0.08f
        val stroke = Stroke(width = line, cap = StrokeCap.Round)
        when (section) {
            Section.SEARCH -> {
                drawCircle(color, radius = w * 0.27f, center = Offset(w * 0.42f, h * 0.42f), style = stroke)
                drawLine(color, Offset(w * 0.62f, h * 0.62f), Offset(w * 0.88f, h * 0.88f), strokeWidth = line * 1.3f, cap = StrokeCap.Round)
            }
            Section.LIVE -> {
                drawRoundRect(color, topLeft = Offset(w * 0.08f, h * 0.3f), size = Size(w * 0.84f, h * 0.58f), cornerRadius = CornerRadius(w * 0.08f), style = stroke)
                drawLine(color, Offset(w * 0.34f, h * 0.08f), Offset(w * 0.5f, h * 0.28f), strokeWidth = line, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.66f, h * 0.08f), Offset(w * 0.5f, h * 0.28f), strokeWidth = line, cap = StrokeCap.Round)
            }
            Section.GUIDE -> for (i in 0..2) {
                val y = h * (0.25f + 0.25f * i)
                drawLine(color, Offset(w * 0.1f, y), Offset(w * 0.24f, y), strokeWidth = line, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.38f, y), Offset(w * 0.9f, y), strokeWidth = line, cap = StrokeCap.Round)
            }
            Section.CATCHUP -> {
                drawArc(color, startAngle = -50f, sweepAngle = 290f, useCenter = false, topLeft = Offset(w * 0.12f, h * 0.12f), size = Size(w * 0.76f, h * 0.76f), style = stroke)
                drawLine(color, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.5f, h * 0.3f), strokeWidth = line, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.5f, h * 0.5f), Offset(w * 0.36f, h * 0.6f), strokeWidth = line, cap = StrokeCap.Round)
                val tip = Path().apply {
                    moveTo(w * 0.62f, h * 0.06f)
                    lineTo(w * 0.86f, h * 0.2f)
                    lineTo(w * 0.62f, h * 0.32f)
                    close()
                }
                drawPath(tip, color)
            }
            Section.FILMS -> {
                drawRoundRect(color, topLeft = Offset(w * 0.08f, h * 0.18f), size = Size(w * 0.84f, h * 0.64f), cornerRadius = CornerRadius(w * 0.08f), style = stroke)
                val play = Path().apply {
                    moveTo(w * 0.42f, h * 0.36f)
                    lineTo(w * 0.64f, h * 0.5f)
                    lineTo(w * 0.42f, h * 0.64f)
                    close()
                }
                drawPath(play, color)
            }
            Section.SERIES -> {
                drawRoundRect(color, topLeft = Offset(w * 0.3f, h * 0.1f), size = Size(w * 0.6f, h * 0.48f), cornerRadius = CornerRadius(w * 0.06f), style = stroke)
                drawRoundRect(color, topLeft = Offset(w * 0.1f, h * 0.32f), size = Size(w * 0.6f, h * 0.5f), cornerRadius = CornerRadius(w * 0.06f))
            }
            Section.RECORDINGS -> {
                drawCircle(color, radius = w * 0.42f, center = center, style = stroke)
                drawCircle(color, radius = w * 0.24f, center = center)
            }
            Section.APPS -> for (x in 0..1) for (y in 0..1) {
                drawRoundRect(color, topLeft = Offset(w * (0.1f + 0.44f * x), h * (0.1f + 0.44f * y)), size = Size(w * 0.36f, h * 0.36f), cornerRadius = CornerRadius(w * 0.07f))
            }
            Section.SETTINGS -> {
                for (i in 0 until 8) rotate(45f * i) {
                    drawRoundRect(color, topLeft = Offset(w * 0.43f, h * 0.06f), size = Size(w * 0.14f, h * 0.18f), cornerRadius = CornerRadius(w * 0.03f))
                }
                drawCircle(color, radius = w * 0.25f, center = center, style = Stroke(width = line * 1.6f))
            }
            Section.HOME -> {
                val house = Path().apply {
                    moveTo(w * 0.5f, h * 0.1f)
                    lineTo(w * 0.9f, h * 0.48f)
                    lineTo(w * 0.78f, h * 0.48f)
                    lineTo(w * 0.78f, h * 0.88f)
                    lineTo(w * 0.22f, h * 0.88f)
                    lineTo(w * 0.22f, h * 0.48f)
                    lineTo(w * 0.1f, h * 0.48f)
                    close()
                }
                drawPath(house, color)
            }
        }
    }
}

// --------------------------------------------------------------------------------------------- updates

/**
 * A newer KueTV is ready: the same card as every Kue app (Kevin, 16 December 2026: "Make the Kue TV update pop up the same
 * as in the rest of the apps"), as KueSounds draws it: one rounded card at the top, the words on the left, Update in yellow
 * with a ring growing out of it until it is pressed, and a cross for Not now. On a TV, OK is Update and Back is Not now.
 * What happens after Update is said in the card itself.
 */
@Composable
private fun UpdateOfferCard(latest: Updates.Latest, tap: Array<(() -> Unit)?>, onLater: () -> Unit, modifier: Modifier) {
    val phone = LocalPhone.current
    val u = rememberUpdateGo(latest)
    SideEffect { tap[0] = u.go }
    Row(
        modifier.padding(top = if (phone) 12.dp else 28.dp, start = 12.dp, end = 12.dp).widthIn(max = 720.dp).fillMaxWidth()
            .clip(RoundedCornerShape(14.dp)).background(Looks.panel.copy(alpha = 1f)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            u.said ?: ("KueTV " + latest.name + " is ready."),
            color = Ink, fontSize = if (phone) 15.sp else 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        if (!u.busy) {
            Spacer(Modifier.width(10.dp))
            // As KueSounds' Update: yellow words in bold, no filled box, the ring growing out of it (Kevin, 17 December 2026:
            // "different from others, app spec").
            Box(
                Modifier.pingRing().height(44.dp).clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = "Update", onClick = u.go).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Text("Update", color = Accent, fontSize = if (phone) 16.sp else 18.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Not now", onClick = onLater),
                contentAlignment = Alignment.Center,
            ) { KueSettings.Icon(KueSettings.Icons.CROSS, 18.dp, Soft, 2.2f) }
        }
    }
}

/** KueSounds' live pulse: a ring keeps growing out of the button and fading, until it is pressed. Still when the device's animations are off. */
private fun Modifier.pingRing(): Modifier = composed {
    val context = LocalContext.current
    val still = remember {
        runCatching { android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    if (still) return@composed Modifier
    val ease = androidx.compose.animation.core.Easing { t -> 1f - (1f - t) * (1f - t) * (1f - t) }
    val t by androidx.compose.animation.core.rememberInfiniteTransition(label = "ping").animateFloat(
        0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1600, easing = ease)), label = "pingT",
    )
    val ring = Accent
    drawBehind {
        val grow = 9.dp.toPx() * t
        drawRoundRect(
            ring.copy(alpha = (1f - t) * 0.7f), topLeft = Offset(-grow, -grow), size = Size(size.width + grow * 2f, size.height + grow * 2f),
            cornerRadius = CornerRadius(22.dp.toPx() + grow), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()),
        )
    }
}

/** On a TV: shown on opening when a newer version is on the download (Kevin, 16 December 2026: the TV stays as it was). */
@Composable
private fun UpdateOfferScreen(latest: Updates.Latest, onLater: () -> Unit) {
    val phone = LocalPhone.current
    BackHandler { onLater() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("A newer KueTV is ready", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
        Note("You have version " + BuildConfig.VERSION_NAME + ". Version " + latest.name + " is on the download.")
        Spacer(Modifier.height(8.dp))
        UpdateNow(latest, Modifier.focusRequester(first))
        FocusRow("Not now", onLater, look = Look.OTHER)
    }
}

/** Settings › About: the version, and checking for a newer one by hand. */
@Composable
private fun AboutScreen(onDone: () -> Unit) {
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    BackHandler { onDone() }
    var checking by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<Updates.Latest?>(null) }
    val check: () -> Unit = {
        if (!checking) {
            checking = true
            said = null
            found = null
            scope.launch {
                try {
                    val latest = withContext(Dispatchers.IO) { Updates.check() }
                    if (Updates.isNewer(latest, BuildConfig.VERSION_CODE)) found = latest
                    else said = "You have the newest version."
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Report.note("Updates", "check by hand failed: " + e.message)
                    said = "Couldn't reach the download. Check the internet and try again."
                } finally {
                    checking = false
                }
            }
        }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("About KueTV", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
        Note("Version " + BuildConfig.VERSION_NAME + ". It also checks for a newer version each time it opens.")
        Spacer(Modifier.height(8.dp))
        FocusRow(if (checking) "Checking…" else "Check for updates", check, Modifier.focusRequester(first), look = Look.MAIN)
        said?.let { Note(it) }
        found?.let { latest ->
            Note("Version " + latest.name + " is ready.")
            UpdateNow(latest)
        }
        FocusRow("Done", onDone, look = Look.OTHER)
    }
}

/**
 * The row that puts a newer version on: it downloads the app, then hands it to the device's installer,
 * which asks before it installs over this one. The first time, the device has to be told KueTV may do this.
 */
@Composable
private fun UpdateNow(latest: Updates.Latest, modifier: Modifier = Modifier) {
    val u = rememberUpdateGo(latest)
    FocusRow(
        when {
            u.busy -> "Downloading…"
            u.downloaded -> "Install version " + latest.name + " now"
            else -> "Update now to version " + latest.name
        },
        // The ring growing out of it, as in KueSounds (Kevin, 16 December 2026: "the blinking update as in sounds").
        u.go, if (LocalPhone.current && !u.busy) modifier.pingRing() else modifier, look = Look.MAIN,
    )
    u.said?.let { Note(it) }
}

/** Putting a newer version on, and what to say while it does: shared by Settings › About and the update card. */
private class UpdateGo(val go: () -> Unit, val busy: Boolean, val said: String?, val downloaded: Boolean)

@Composable
private fun rememberUpdateGo(latest: Updates.Latest): UpdateGo {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    val go: () -> Unit = {
        when {
            busy -> {}
            !Updates.mayInstall(context) -> {
                val opened = Updates.openInstallPermission(context)
                Report.note("Updates", "not yet allowed to install; settings page " + if (opened) "opened" else "not found")
                said = if (opened) "First, on the page that opened, turn on KueTV. Then come back and choose Update now again."
                else "First allow KueTV to install apps. On a Fire TV: Settings › My Fire TV › Developer options › Install unknown apps › KueTV › On. Then choose Update now again."
            }
            // Already downloaded in the background: straight to the installer, once it is sure no newer one is out
            // (23 November 2026: an offer from before the TV slept put 0.1.201 on, then 0.1.202 came straight after).
            // Asked within the last 5 minutes: straight to the installer, no second asking (25 November 2026).
            Updates.readyFor(latest.code) && android.os.SystemClock.elapsedRealtime() - Updates.lastChecked < 5 * 60_000L -> {
                said = "Opening the TV's installer…"
                Report.note("Updates", "installing " + latest.name + ", checked " + (android.os.SystemClock.elapsedRealtime() - Updates.lastChecked) / 1000 + " s ago")
                Updates.installNow(context)
            }
            Updates.readyFor(latest.code) -> {
                busy = true
                said = "Checking it's the newest…"
                scope.launch {
                    val newest = withContext(Dispatchers.IO) { runCatching { Updates.check() }.getOrNull() }
                    busy = false
                    if (newest != null && newest.code > Updates.readyCode) {
                        Report.note("Updates", "offer of " + latest.name + " was out of date: " + newest.name + " is out; getting that instead")
                        said = "A newer version is out. Getting it now…"
                        Updates.dropOffer()
                        withContext(Dispatchers.IO) { Updates.checkAndFetch(context) }
                    } else {
                        said = "Opening the TV's installer…"
                        Report.note("Updates", "installing " + latest.name + " downloaded in the background")
                        Updates.installNow(context)
                    }
                }
            }
            else -> {
                busy = true
                said = "Downloading · 0%"
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { Updates.downloadNow(context) { p -> scope.launch { said = "Downloading · $p%" } } }
                        said = "Downloaded. Opening the TV's installer…"
                        Report.note("Updates", "downloaded " + latest.name + ", handing to the installer")
                        Updates.installNow(context)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Report.note("Updates", "update failed: " + e.javaClass.simpleName + " · " + e.message)
                        said = "Couldn't put the update on. Check the internet and try again."
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }
    return UpdateGo(go, busy, said, Updates.readyFor(latest.code))
}

// --------------------------------------------------------------------------------------------- live TV picture

/**
 * Beside the Live TV list on a TV: the channel the remote is on, playing in the top right, and what is
 * on it underneath. It changes channel once the remote has stayed on a row for a moment, so running down
 * the list doesn't open a connection for every row passed. It plays the channel's lightest version.
 * OK on the row opens the channel full screen.
 */
@Composable
private fun LivePreview(on: ChannelGroup?, account: Account?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PreviewPicture(on, Modifier.fillMaxWidth())
        // What is on follows the remote straight away; only the picture waits, to save connections.
        if (on != null) ProgrammeDetails(on, account, Modifier.fillMaxWidth().weight(1f))
    }
}

/**
 * The small picture: the channel last watched, still playing. It doesn't follow the remote down the list.
 */
@Composable
private fun PreviewPicture(on: ChannelGroup?, modifier: Modifier) {
    // The channel being watched keeps playing here: moving along the list only changes the details beside it.
    val item = LastLive.item
    if (item != null) {
        MiniTv(item, modifier)
    } else {
        Box(modifier.aspectRatio(16f / 9f).background(Panel, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Text("OK on a channel to watch it.", color = Soft, fontSize = 18.sp, modifier = Modifier.padding(16.dp))
        }
    }
}

/** What is on a channel now (with the whole description, as far as there is room) and what is on next. */
@Composable
private fun ProgrammeDetails(group: ChannelGroup, primary: Account?, modifier: Modifier) {
    val id = group.versions[group.start].channel.id
    val account = Combined.accountFor(primary, id)
    val guide by keyedState(id, { NowNext.cached(id) }) {
        if (value != null || account == null) return@keyedState
        value = try {
            NowNext.get(account, id, group.name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    val clock = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    val at = System.currentTimeMillis()
    val listing = guide.orEmpty()
    val onNow = listing.firstOrNull { it.startMs <= at && it.stopMs > at }
    val next = listing.firstOrNull { it.startMs >= (onNow?.stopMs ?: at) }
    Column(modifier.background(Panel, RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) {
        // Whose details these are, so they can't be taken for another channel's.
        Text(group.name, color = Soft, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.dp))
        when {
            account == null -> Text("Programme details need a login: server address, username and password.", color = Soft, fontSize = 17.sp)
            guide == null -> Text("Finding what is on…", color = Soft, fontSize = 17.sp)
            onNow == null && next == null -> Text("No programme details for this channel.", color = Soft, fontSize = 17.sp)
        }
        if (onNow != null) {
            Text(
                "Now · " + clock.format(java.util.Date(onNow.startMs)) + " to " + clock.format(java.util.Date(onNow.stopMs)),
                color = AccentInk, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            )
            Text(onNow.title.ifBlank { "No title" }, color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (onNow.description.isNotBlank()) {
                // Too long for the space above the next programme: it scrolls up slowly by itself, waits, and starts again.
                val scroll = remember(onNow.description) { ScrollState(0) }
                val density = androidx.compose.ui.platform.LocalDensity.current
                LaunchedEffect(onNow.description, scroll.maxValue) {
                    while (scroll.maxValue > 0) {
                        delay(4_000)
                        val ms = (with(density) { scroll.maxValue.toDp().value } * 45).toInt().coerceAtLeast(1_000)
                        scroll.animateScrollTo(scroll.maxValue, androidx.compose.animation.core.tween(ms, easing = androidx.compose.animation.core.LinearEasing))
                        delay(3_000)
                        scroll.scrollTo(0)
                    }
                }
                Box(Modifier.weight(1f, fill = false).padding(top = 4.dp).verticalScroll(scroll, enabled = false)) {
                    Text(onNow.description, color = Soft, fontSize = 16.sp, lineHeight = 22.sp)
                }
            }
        }
        if (next != null) {
            Text(
                "Next · " + clock.format(java.util.Date(next.startMs)) + " · " + next.title.ifBlank { "No title" },
                color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
            )
            // A line or two about what is on next.
            if (next.description.isNotBlank()) Text(next.description, color = Soft, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// --------------------------------------------------------------------------------------------- health check

/** Settings › Health check: every outside source the app depends on, tried, with a tick or a cross and why. */
@Composable
private fun HealthScreen(account: Account, library: Library?, onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    BackHandler { onDone() }
    val running = Health.running
    val results = Health.results
    val check: () -> Unit = {
        if (!Health.running) scope.launch { withContext(Dispatchers.IO) { runCatching { Health.run(context, account, library) } } }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
        // Always checked afresh on opening, so what it shows is how things are now (the last results show meanwhile).
        check()
    }
    val at = remember(Health.lastRunMs) {
        if (Health.lastRunMs == 0L) "" else java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.UK).format(java.util.Date(Health.lastRunMs))
    }
    Column(Modifier.fillMaxSize().padding(horizontal = if (phone) 12.dp else 140.dp, vertical = if (phone) 12.dp else 30.dp)) {
        Text("Health check", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
        Note(if (running) "Checking everything. This takes up to a minute…" else Health.summary(results) + if (at.isEmpty()) "" else " · checked " + at)
        Spacer(Modifier.height(10.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(1f).focusRestorer(), verticalArrangement = if (phone) Arrangement.spacedBy(6.dp) else Arrangement.Top) {
            item(key = "check") { FocusRow(if (running) "Checking…" else "Check now", check, Modifier.focusRequester(first), look = Look.MAIN) }
            item(key = "done") { FocusRow("Done", onDone, look = Look.OTHER) }
            itemsIndexed(results, key = { i, c -> i.toString() + c.name }) { _, c ->
                val mark = when (c.state) { Check.WORKING -> "✓  "; Check.DOUBT -> "!  "; else -> "✗  NOT WORKING · " }
                HealthRow(mark + c.name, c.detail, c.state)
            }
        }
    }
}

/** One result: its name with a tick, a mark or a cross, and underneath, in full, what was found. */
@Composable
private fun HealthRow(title: String, detail: String, state: Int) {
    var focused by remember { mutableStateOf(false) }
    val (markLines, _, words) = KueSettings.Icons.lead(title)
    val ink = when (state) { Check.WORKING -> Ink; Check.DOUBT -> AccentInk; else -> Color(0xFFFF6B5E) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (focused) Looks.faint2 else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (markLines != null) KueSettings.Icon(markLines, (Sizes.ROW.value * 1.2f).dp, ink, 2.2f)
            Text(words, color = ink, fontSize = Sizes.ROW, fontWeight = FontWeight.Bold)
        }
        Text(detail, color = Soft, fontSize = 16.sp)
    }
}

// --------------------------------------------------------------------------------------------- catalogues

/** A series from a catalogue, as the series screens know one. */
private fun catShow(item: CatItem) = Show(Catalogue.PREFIX + item.id, item.name, item.poster, "", item.about)

/**
 * One catalogue's films or series as posters. The first page is fetched when it is opened, and the next
 * each time the remote nears the end of what has been fetched so far.
 */
@Composable
private fun CatalogueGrid(catalogue: Catalogue, state: BrowseState, resume: FocusRequester, onOk: (CatItem, String) -> Unit, modifier: Modifier) {
    val phone = LocalPhone.current
    val items = remember(catalogue.key) { state.catItems.getOrPut(catalogue.key) { mutableStateListOf() } }
    val grid = remember(catalogue.key) { state.catGrids.getOrPut(catalogue.key) { LazyGridState() } }
    var wanted by remember(catalogue.key) { mutableIntStateOf(0) }
    var problem by remember(catalogue.key) { mutableStateOf(false) }
    var busy by remember(catalogue.key) { mutableStateOf(false) }
    var on by remember(catalogue.key) { mutableStateOf<CatItem?>(null) }
    LaunchedEffect(catalogue.key, wanted) {
        if (catalogue.key in state.catDone) return@LaunchedEffect
        if (wanted == 0 && items.isNotEmpty()) return@LaunchedEffect
        busy = true
        try {
            val page = withContext(Dispatchers.IO) { runCatching { AddOns.page(catalogue, items.size) }.getOrNull() }
            if (page == null) {
                problem = items.isEmpty()
            } else {
                problem = false
                val have = items.mapTo(HashSet()) { it.id }
                val fresh = page.filter { have.add(it.id) }
                // A page with nothing new is the end of the catalogue.
                if (fresh.isEmpty()) state.catDone += catalogue.key else items.addAll(fresh)
            }
        } finally {
            busy = false
        }
    }
    Column(modifier) {
        Heading(catalogue.name + " · " + items.size + (if (catalogue.key in state.catDone) "" else "+") + (if (catalogue.type == "movie") " movies" else " series") + " from the catalogue")
        // Like Movies' and Series' own lists: the small TV beside the strip, 5 posters across (Kevin, 25 November 2026).
        if (!phone) StripWithTv { AboutStrip(on?.name, on?.about) }
        val catRowTop = rowToTop(grid)
        when {
            problem -> Note("This catalogue didn't answer. Check the internet, or see Settings › Health check.")
            items.isEmpty() && busy -> Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = AccentInk) }
            items.isEmpty() -> Note("This catalogue is empty.")
            else -> RowsToTop { LazyVerticalGrid(
                columns = if (phone) GridCells.Adaptive(104.dp) else GridCells.Fixed(5),
                state = grid,
                modifier = Modifier.fillMaxSize().focusRestorer(),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(items, key = { _, f -> f.id }) { i, item ->
                    val key = Catalogue.PREFIX + item.id
                    // On a phone nothing takes focus, so the next page is asked for as the end scrolls into view.
                    if (phone && i >= items.size - 6) LaunchedEffect(items.size) { wanted = items.size }
                    Poster(
                        item.name, item.poster,
                        { onOk(item, key) },
                        if (key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                        onFocus = {
                            on = item
                            catRowTop(i)
                            if (i >= items.size - 8) wanted = items.size
                        },
                        rating = ratingOf(item.about.rating),
                    )
                }
            } }
        }
    }
}

// --------------------------------------------------------------------------------------------- free channel lists

/**
 * Free channel lists: playlists of channels that are free to watch on the internet, added by their links.
 * A free channel with the same name as one of the provider's becomes that channel's backup. The rest show
 * in Live TV under categories that start "Free:". KueTV comes with none.
 */
@Composable
private fun FreeListsScreen(channelCount: Int, onDone: () -> Unit, onWatch: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    val lists = remember(FreeStore.changes) { FreeStore.all(context) }
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var phoneAddress by remember { mutableStateOf<String?>(null) }
    BackHandler { onDone() }

    val add: (String) -> Unit = { typed ->
        if (!busy) {
            busy = true
            said = null
            scope.launch {
                // A channel list or an add-on, whichever the link is. It is read before it is kept, so a dead link is never added.
                val result = withContext(Dispatchers.IO) { Links.add(context, typed) }
                if (result.ok) link = ""
                said = result.said
                // An add-on added here goes into the Stremio account too, when signed in.
                val added = result.addOn
                if (added != null && AddOnAccounts.signedIn(context).isNotEmpty()) {
                    val more = withContext(Dispatchers.IO) { addToAccounts(context, added) }
                    said = result.said + " " + more
                }
                busy = false
            }
        }
    }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val server = if (phone) null else PhoneSetup(onAddOn = { typed -> main.post { add(typed) } }, freeList = true) { _, _, _, _ -> }
        phoneAddress = server?.start()
        onDispose { server?.stop() }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 36.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Free channel lists", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
        Note("A backup for your provider. If a channel from your provider won't play, a free channel of the same name is tried next.")
        // What has been added can be watched straight away.
        if (lists.isNotEmpty()) {
            FocusRow(
                if (channelCount > 0) "Watch the free channels ($channelCount)" else "Watch the free channels (still loading)",
                onWatch, look = Look.MAIN,
                below = "Also in Live TV, at the top of the categories, under \"Free:\"",
            )
        }
        // One press adds a ready-made list.
        val ready = FreeStore.ready.filter { it.second !in lists }
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            if (!phone) runCatching { first.requestFocus() }
        }
        if (ready.isNotEmpty()) Fold("Free lists|Add with one press", "Add with one press", below = ready.size.toString() + " ready-made lists") {
            ready.forEach { (name, address) -> FocusRow("Add " + name, { add(address) }, look = Look.OTHER) }
        }
        Fold("Free lists|Add any list by its link", "Add any list by its link", Modifier.focusRequester(first)) {
        phoneAddress?.let { address ->
            Note("Easiest: on your phone, on the same Wi-Fi, open")
            Text(address, color = AccentInk, fontSize = Sizes.CODE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
            Note("and paste the link there.")
        }
        Field("Channel list or add-on link", link, onDone = { add(link) }) { link = it }
        FocusRow(if (busy) "Reading the list…" else "Add", { add(link) }, look = Look.MAIN)
        }
        said?.let { StatusBox(Status(it, if (it.startsWith("Added") || it.startsWith("Removed")) Status.OK else Status.INFO)) }
        if (lists.isNotEmpty()) Fold("Free lists|Added", "Added", below = lists.size.toString() + " lists") {
        lists.forEach { list ->
            val health = when (Health.stateOf("Free list: " + FreeStore.label(list))) {
                Check.WORKING -> "✓ working · "
                Check.DOUBT -> "! look at Health check · "
                Check.DEAD -> "✗ NOT WORKING · "
                else -> ""
            }
            FocusRow(health + "Remove " + FreeStore.label(list), { FreeStore.remove(context, list); said = "Removed." }, look = Look.OTHER, below = list)
        }
        }
        FocusRow("Done", onDone, look = Look.OTHER)
    }
}

// --------------------------------------------------------------------------------------------- Own aerial numbers

/**
 * The viewer's own aerial channel numbers: sent from the phone (lines of "number name", or a link to a file of them),
 * or a link typed here. They come before the list's numbers, so On aerial works in a country KueTV has no list for.
 */
@Composable
private fun AerialOwnScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf(AerialLists.ownLink(context)) }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var phoneAddress by remember { mutableStateOf<String?>(null) }
    val tick = Aerial.changes
    val own = remember(tick) { AerialLists.own }
    BackHandler { onDone() }
    val keep: (String, String) -> Unit = { text, l ->
        if (!busy) {
            busy = true
            said = null
            scope.launch {
                said = withContext(Dispatchers.IO) { AerialLists.keepOwn(context, text, l) }
                busy = false
            }
        }
    }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val server = if (phone) null else PhoneSetup(onAerial = { t, l -> main.post { keep(t, l) } }) { _, _, _, _ -> }
        phoneAddress = server?.start()
        onDispose { server?.stop() }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 36.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Your own aerial numbers", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
        Note("For a country KueTV has no aerial list for, or to put a number right. Each channel's number on your TV and its name. " +
            "Then On aerial in the player finds it, and a channel with no sound or picture moves to the aerial by itself.")
        phoneAddress?.let { address ->
            Note("Easiest: on your phone, on the same Wi-Fi, open")
            Text(address, color = AccentInk, fontSize = Sizes.CODE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
            Note("and type the channels there, one a line, like: 101 BBC One. Or paste a link to a file of them.")
        }
        Field("Or a link to a file of them", link, onDone = { keep("", link) }) { link = it }
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            if (!phone) runCatching { first.requestFocus() }
        }
        FocusRow(if (busy) "Reading…" else "Add from the link", { keep("", link) }, Modifier.focusRequester(first), look = Look.MAIN,
            below = "Lines of number and name, KueTV's own channel file, or a channel list (.m3u) with channel numbers. Read again every day")
        said?.let { StatusBox(Status(it, if (it.startsWith("Added")) Status.OK else Status.INFO)) }
        if (own != null) {
            Fold("Aerial own|In use", "In use (" + own.channels.map { it.number }.distinct().size + ")") {
            FocusRow("Remove your own numbers", { AerialLists.clearOwn(context); link = ""; said = "Removed. The list's numbers are used again." }, look = Look.OTHER)
            own.channels.distinctBy { it.number }.sortedBy { it.number }.forEach { c ->
                FocusRow(c.number.toString() + "  " + c.name, {
                    if (!Aerial.openChannel(context, c.number)) kueToast(context, "Aerial channel " + c.number + " wouldn't open.")
                }, look = Look.OTHER, below = "OK to check it on the aerial")
            }
            }
        }
        FocusRow("Done", onDone, look = Look.OTHER)
    }
}

// --------------------------------------------------------------------------------------------- Aerial set-up

/**
 * Aerial set-up (Kevin, 10 December 2026): each TV numbers its aerial channels its own way, and a TV like the JVC
 * won't show KueTV its list. So each channel of the list in use is opened on the aerial here, and the viewer puts any
 * wrong number right. The numbers are kept on this TV and come before the list's. One channel put right can show the
 * TV numbers the way another list does (BBC One on 1 is Freely's way), and that list is offered for every channel.
 */
@Composable
private fun AerialSetupScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val tick = Aerial.changes
    val plan = remember(tick) { AerialLists.current }
    val own = remember(tick) { AerialLists.own }
    // Each channel of the list once: its number in the list, and every name it goes by.
    val channels = remember(plan) {
        plan?.channels.orEmpty().groupBy { it.number }.toSortedMap().map { (n, cs) -> n to cs.map { it.name }.distinct() }
    }
    var open by remember { mutableStateOf<Int?>(null) }
    var typed by remember { mutableStateOf("") }
    var said by remember { mutableStateOf<String?>(null) }
    var offer by remember { mutableStateOf<AerialLists.Plan?>(null) }
    BackHandler { onDone() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 36.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Aerial set-up", color = Ink, fontSize = Sizes.TITLE, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp))
        Note("Every TV numbers its aerial channels its own way. Press OK on a channel, then Watch it. " +
            "If the TV shows the wrong channel, come back and type the right number. It is kept on this TV only.")
        if (plan == null) {
            Note("KueTV has no aerial list for this country. Add your own numbers instead, in Settings › This TV.")
        }
        FocusRow("Done", onDone, Modifier.focusRequester(first), look = Look.MAIN,
            below = "Using the " + (plan?.label ?: "no") + " numbers, with yours first")
        said?.let { StatusBox(Status(it, if (it.startsWith("Saved")) Status.OK else Status.INFO)) }
        offer?.let { other ->
            FocusRow("Use the " + other.label + " numbers for every channel", {
                AerialLists.choose(context, other.id)
                said = "Now using the " + other.label + " numbers. Check a few more to be sure."
                offer = null
                open = null
            }, look = Look.MAIN, below = "This TV looks like it numbers its channels that way")
        }
        channels.forEach { (listNumber, names) ->
            val name = names.first()
            val number = own?.numbers?.get(Aerial.key(name)) ?: listNumber
            val mine = remember(tick, name) { AerialLists.setUp(context, name) }
            FocusRow((if (mine) "✓ " else "") + number.toString() + "  " + name, {
                open = if (open == listNumber) null else listNumber
                typed = number.toString()
                said = null
            }, look = Look.OTHER, arrow = open == listNumber, below = if (mine) "Set on this TV" else null)
            if (open == listNumber) {
                FocusRow("Watch it on $number", {
                    if (!Aerial.openChannel(context, number)) kueToast(context, "Aerial channel $number wouldn't open.")
                }, look = Look.OTHER, below = "Back comes here again")
                FocusRow("It's right", {
                    AerialLists.setNumber(context, names, number)
                    said = "Saved: $name is $number on this TV."
                    open = null
                }, look = Look.OTHER)
                Field("The right number for $name", typed, onDone = null) { typed = it.filter { c -> c.isDigit() }.take(4) }
                FocusRow("Save this number", {
                    val n = typed.toIntOrNull()
                    if (n == null || n <= 0) {
                        said = "Type the number the TV shows for $name."
                    } else {
                        AerialLists.setNumber(context, names, n)
                        said = "Saved: $name is $n on this TV."
                        // Another list giving this channel the same number: offered for all of them.
                        offer = if (n != listNumber) AerialLists.listsWith(name, n).firstOrNull() else null
                        open = null
                    }
                }, look = Look.OTHER)
            }
        }
        if (remember(tick) { AerialLists.setUpCount(context) } > 0) {
            FocusRow("Clear this TV's set-up", { AerialLists.clearSetup(context); said = "Cleared. The list's numbers are used again." }, look = Look.OTHER)
        }
    }
}

// --------------------------------------------------------------------------------------------- Stremio

/**
 * An add-ons account (Stremio or Nuvio), on its own page. Signed out: sign in, typing here or on the phone. Signed in: who, bring
 * the add-ons in now, sign out, and how it works. Which add-ons work is on the My add-ons page.
 */
@Composable
private fun AccountScreen(account: AddOnAccount, onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    val key = remember(account, account.changes) { account.key(context) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Status?>(null) }
    var phoneAddress by remember { mutableStateOf<String?>(null) }
    BackHandler { onDone() }
    val run: (String, suspend () -> String) -> Unit = { doing, work ->
        if (!busy) {
            busy = true
            status = Status(doing, Status.BUSY)
            scope.launch {
                status = try {
                    Status(work(), Status.OK)
                } catch (x: CancellationException) {
                    throw x
                } catch (x: AddOnProblem) {
                    Status(x.message.orEmpty(), Status.FAIL)
                }
                busy = false
                // Then each add-on is checked, for the My add-ons page.
                scope.launch(Dispatchers.IO) { runCatching { Health.runAddOns(context) } }
            }
        }
    }
    val bring: () -> Unit = { run("Asking the account…") { withContext(Dispatchers.IO) { Stremio.say(account.bringIn(context), account.label) } } }
    val signIn: (String, String) -> Unit = { e, p ->
        run("Signing in…") {
            withContext(Dispatchers.IO) {
                account.signIn(context, e, p)
                "Signed in. " + Stremio.say(account.bringIn(context), account.label)
            }.also { password = "" }
        }
    }
    // While signed out, a TV also answers the phone, so the email and password can be typed there.
    DisposableEffect(key.isEmpty()) {
        val main = Handler(Looper.getMainLooper())
        val server = if (phone || key.isNotEmpty()) null else PhoneSetup(onStremio = { e, p -> main.post { signIn(e, p) } }, accountName = account.label) { _, _, _, _ -> }
        phoneAddress = server?.start()
        onDispose { server?.stop() }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(key) {
        withFrameNanos { }
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
    }
    if (key.isNotEmpty()) {
        Page("✓ " + account.email(context), "Your add-ons account. Add-ons added or removed here change there too.", status) {
            FocusRow(if (busy) "Asking the account…" else "Bring in my add-ons now", bring, Modifier.focusRequester(first), look = Look.MAIN)
            FocusRow("Sign out of this account", {
                account.signOut(context)
                status = Status("Signed out. The add-ons already here stay.", Status.OK)
            }, look = Look.OTHER)
            Fold(account.label + "|How it works", "How it works") {
            InfoPanel(
                "This account holds the list of add-ons.\n" +
                    "Adding or removing one in KueTV does the same on the account.\n" +
                    "Changes made elsewhere come into KueTV each time KueTV opens.\n" +
                    if (account === Nuvio) "Your TV and phone share the list when they keep in step. Each signs in to Nuvio for itself." else "Your TV and phone share the list and this sign-in when they keep in step.",
            )
            Note("Which add-ons work: Settings › Movies and series › My add-ons.")
            }
            FocusRow("‹ Back", onDone, look = Look.OTHER)
        }
    } else {
        Page("Add your " + account.label + " account", "Sign in once with your " + account.label + " email and password, and every add-on on that account comes in. The password isn't kept.", status) {
            phoneAddress?.let { address -> InfoPanel("Easiest: on your phone, on the same Wi-Fi, open " + address + " and type them there.") }
            Field("Email", email, modifier = Modifier.focusRequester(first)) { email = it }
            Field("Password", password, secret = true) { password = it }
            FocusRow(if (busy) "Signing in…" else "Sign in", { signIn(email, password) }, look = Look.MAIN)
            FocusRow("‹ Back", onDone, look = Look.OTHER)
        }
    }
}

/** The engine's step while connecting, in plain words. Empty for a step with nothing useful to say. */
private fun vpnStep(step: String): String = when (step) {
    "RESOLVE" -> "looking up the server"
    "TCP_CONNECT", "CONNECTING" -> "reaching the server"
    "WAIT" -> "waiting for the server to answer"
    "AUTH" -> "checking the username and password"
    "GET_CONFIG" -> "getting settings from the server"
    "ASSIGN_IP", "ADD_ROUTES" -> "setting up the connection"
    "RECONNECTING", "CONNECTRETRY" -> "trying again"
    "NONETWORK" -> "waiting for the internet"
    else -> ""
}

/** VPN Jantit's free Dublin server (Ireland 1): the link to its OpenVPN file. */
private const val JANTIT_IRELAND = "https://www.vpnjantit.com/download-openvpn.php?server=ie1"

/** The VPN in a few words, for the Settings list. */
private fun vpnLine(context: android.content.Context): String = when {
    Vpn.details(context).isEmpty -> "Not set up"
    Vpn.isOn -> "On"
    Vpn.isTrying -> "Connecting…"
    else -> "Off"
} + if (Vpn.connectOnOpen(context)) " · connects when KueTV opens" else ""

/** How the VPN is, in plain words, and whether that is good, under way, or a problem. */
private fun vpnStatus(level: de.blinkt.openvpn.core.ConnectionStatus): Status = when (level) {
    de.blinkt.openvpn.core.ConnectionStatus.LEVEL_CONNECTED -> Status("VPN on.", Status.OK)
    de.blinkt.openvpn.core.ConnectionStatus.LEVEL_START,
    de.blinkt.openvpn.core.ConnectionStatus.LEVEL_CONNECTING_NO_SERVER_REPLY_YET,
    de.blinkt.openvpn.core.ConnectionStatus.LEVEL_CONNECTING_SERVER_REPLIED -> {
        val doing = vpnStep(Vpn.step)
        val stuck = Vpn.startedMs > 0 && System.currentTimeMillis() - Vpn.startedMs > 45_000
        Status(
            "Connecting" + (if (doing.isEmpty()) "…" else ": $doing…") +
                if (stuck) "\nStill not connected after 45 seconds. Send the Report lines starting \"VPN\" so the cause can be found." else "",
            if (stuck) Status.WARN else Status.BUSY,
        )
    }
    de.blinkt.openvpn.core.ConnectionStatus.LEVEL_WAITING_FOR_USER_INPUT -> Status("The VPN is asking for a username and password. Add them with the file.", Status.WARN)
    de.blinkt.openvpn.core.ConnectionStatus.LEVEL_AUTH_FAILED ->
        Status("The VPN refused the username or password. If the account has run out, make a new one and add it here again.", Status.FAIL)
    de.blinkt.openvpn.core.ConnectionStatus.LEVEL_NONETWORK -> Status("Waiting for the internet.", Status.WARN)
    de.blinkt.openvpn.core.ConnectionStatus.LEVEL_VPNPAUSED -> Status("The VPN is paused.", Status.WARN)
    else -> Status("VPN off.", Status.INFO)
}

/**
 * Settings › VPN. With no details yet: where to get them, and the boxes for them (easiest from the phone).
 * With details: Connect or Disconnect, where the device appears to be, connecting on opening, and changing
 * or removing the details. The box at the top always says how the VPN is.
 */
@Composable
private fun VpnScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    val details = remember(Vpn.changes) { Vpn.details(context) }
    var editing by remember { mutableStateOf(false) }
    val adding = details.isEmpty || editing
    var link by remember { mutableStateOf("") }
    var user by remember(details) { mutableStateOf(details.user) }
    var pass by remember(details) { mutableStateOf(details.pass) }
    var said by remember { mutableStateOf<Status?>(null) }
    var busy by remember { mutableStateOf(false) }
    var where by remember { mutableStateOf<String?>(null) }
    var phoneAddress by remember { mutableStateOf<String?>(null) }
    BackHandler { if (editing) editing = false else onDone() }

    /** Keeps a file's text, or a link's, with the login, and says whether it could be read. */
    val keep: (String, String, String, String) -> Unit = { config, typedLink, u, p ->
        if (!busy) {
            busy = true
            said = Status("Reading the file…", Status.BUSY)
            scope.launch {
                said = try {
                    val text = withContext(Dispatchers.IO) { if (config.isNotBlank()) config else Vpn.fetch(typedLink) }
                    val reading = Vpn.keep(context, text, u, p)
                    editing = false
                    link = ""
                    Report.note("VPN", "details added: server " + reading.server + if (reading.wantsLogin) ", with a login" else "")
                    if (reading.wantsLogin && (u.isBlank() || p.isBlank())) {
                        Status("Kept the file for " + reading.server + ". It needs a username and password too: add them before connecting.", Status.WARN)
                    } else {
                        Status("Kept. Server: " + reading.server + ". Choose Connect.", Status.OK)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Vpn.VpnProblem) {
                    Status(e.message.orEmpty(), Status.FAIL)
                }
                busy = false
            }
        }
    }
    val connect: () -> Unit = {
        try {
            Vpn.start(context)
            said = null
            where = null
        } catch (e: Vpn.VpnProblem) {
            said = Status(e.message.orEmpty(), Status.FAIL)
        }
    }
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) connect()
        else said = Status("The device wasn't given permission for KueTV's VPN, so it can't connect. Choose Connect to be asked again.", Status.FAIL)
    }
    val connectOrAsk: () -> Unit = {
        val ask = Vpn.permissionAsk(context)
        if (ask != null) {
            said = Status("The device asks once whether KueTV may run a VPN. Choose OK.", Status.INFO)
            permission.launch(ask)
        } else {
            connect()
        }
    }
    // Phone: the file can be picked from the phone itself.
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching { Vpn.fromFile(context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }) }
                .onSuccess { keep(it, "", user, pass) }
                .onFailure { said = Status(it.message ?: "Couldn't read that file.", Status.FAIL) }
        }
    }
    val checkWhere: () -> Unit = {
        if (!busy) {
            busy = true
            where = "Checking…"
            scope.launch {
                val found = withContext(Dispatchers.IO) {
                    runCatching { Vpn.where().toString() }.getOrElse { "Couldn't check: " + (it.message ?: "no answer") }
                }
                where = found
                Report.note("VPN", "where this device appears to be: $found")
                busy = false
            }
        }
    }
    // When the VPN comes on, check where the device now appears to be.
    LaunchedEffect(Vpn.level) { if (Vpn.isOn) checkWhere() }
    // A TV also answers the phone while the details are being added, so they can be sent from there.
    DisposableEffect(adding) {
        val main = Handler(Looper.getMainLooper())
        val server = if (phone || !adding) null else PhoneSetup(onVpn = { c, l, u, p -> main.post { user = u; pass = p; keep(c, l, u, p) } }) { _, _, _, _ -> }
        phoneAddress = server?.start()
        onDispose { server?.stop() }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(adding) {
        withFrameNanos { }
        withFrameNanos { }
        if (!phone) runCatching { first.requestFocus() }
    }
    val device = if (phone) "phone" else "TV"
    if (adding) {
        Page(
            "VPN",
            "Add the OpenVPN file from your VPN company, and the username and password that go with it. While the VPN is on it covers the whole $device.",
            // KueTV's answer shows by the buttons instead, where it is seen.
            if (said != null || details.isEmpty) null else vpnStatus(Vpn.level),
        ) {
            phoneAddress?.let { address -> InfoPanel("Easiest: on your phone, on the same Wi-Fi, open $address. Choose the file there and type the username and password.") }
            Field("VPN username", user, modifier = Modifier.focusRequester(first)) { user = it }
            Field("VPN password", pass, secret = true) { pass = it }
            // One press: KueTV fetches the Dublin server's file itself and keeps it with the login above.
            FocusRow(
                if (busy) "Reading…" else "Use VPN Jantit's Dublin server with this login", { keep("", JANTIT_IRELAND, user, pass) }, look = Look.MAIN,
                below = "Free server in Dublin. Make the login on their page first (below).",
            )
            // KueTV's answer, here by the buttons, so it is seen without going back to the top.
            said?.let { StatusBox(it) }
            Fold("VPN|Another VPN", "Another VPN") {
            if (phone) FocusRow("Choose its OpenVPN file on this phone", { pick.launch("*/*") }, look = Look.OTHER)
            Field("Or a link to its OpenVPN file", link) { link = it }
            FocusRow(if (busy) "Reading…" else "Add that link with this login", { keep("", link, user, pass) }, look = Look.OTHER)
            if (!details.isEmpty) FocusRow("Keep the file I have, with this username and password", { keep(details.config, "", user, pass) }, look = Look.OTHER)
            }
            Fold("VPN|Where to get a free Irish one", "Where to get a free Irish one") {
            InfoPanel(
                "VPN Jantit has a free server in Dublin. On their page, make an account for the server called Ireland 1:\n" +
                    "https://www.vpnjantit.com/create-free-account?server=ie1&type=OpenVPN\n" +
                    "Type the username and password above exactly as their page shows them (they add -vpnjantit.com to the username), then choose \"Use VPN Jantit's Dublin server\".\n" +
                    "A free account there lasts 7 days. When it runs out, KueTV says so: make a new one and add it here again.",
            )
            }
            FocusRow(if (details.isEmpty) "‹ Back" else "‹ Back, without changing anything", { if (editing) editing = false else onDone() }, look = Look.OTHER)
        }
    } else {
        val server = remember(details) { runCatching { Vpn.read(details.config).server }.getOrDefault("?") }
        val auto = remember(Vpn.changes) { Vpn.connectOnOpen(context) }
        // While connecting, the box is looked at again every few seconds, so a connection that is stuck is said to be.
        var tick by remember { mutableIntStateOf(0) }
        LaunchedEffect(Vpn.isTrying) { while (Vpn.isTrying) { delay(5_000); tick++ } }
        val shown = remember(tick, Vpn.level, Vpn.step) { vpnStatus(Vpn.level) }
        Page("VPN", "Server: $server. While the VPN is on it covers the whole $device.", said ?: shown) {
            if (Vpn.isOn || Vpn.isTrying) {
                FocusRow("Disconnect", { Vpn.stop(context); said = null }, Modifier.focusRequester(first), look = Look.MAIN)
            } else {
                FocusRow("Connect", connectOrAsk, Modifier.focusRequester(first), look = Look.MAIN)
            }
            FocusRow("Where the $device appears to be: " + (where ?: "press to check"), checkWhere, look = Look.OTHER)
            FocusRow("Connect when KueTV opens: " + if (auto) "on" else "off", { Vpn.connectOnOpen(context, !auto) }, look = Look.OTHER)
            FocusRow("Change the VPN file or login", { editing = true; said = null }, look = Look.OTHER)
            FocusRow("Remove the VPN details", {
                if (Vpn.isOn || Vpn.isTrying) Vpn.stop(context)
                Vpn.forget(context)
                said = Status("Removed.", Status.OK)
            }, look = Look.OTHER)
            Fold("VPN|How it works", "How it works") {
            InfoPanel(
                "While the VPN is on, everything on this $device goes through it, not just KueTV.\n" +
                    "Your home Wi-Fi stays reachable, so the phone page and keeping in step still work.\n" +
                    "A free account that runs out shows here as refused: make a new one and add it again.",
            )
            }
            FocusRow("‹ Back", onDone, look = Look.OTHER)
        }
    }
}

/** For the automatic checks only: the VPN page as a TV shows it. */
@Composable
internal fun VpnForChecks() {
    VpnScreen(onDone = {})
}

/**
 * Like produceState, but the starting value is worked out again for each [key]. (produceState keeps the
 * first key's value when the key changes, so a check for "already have it" saw the old one and stopped.)
 */
@Composable
private fun <T> keyedState(key: Any?, initial: () -> T, producer: suspend androidx.compose.runtime.MutableState<T>.() -> Unit): androidx.compose.runtime.State<T> {
    val state = remember(key) { mutableStateOf(initial()) }
    LaunchedEffect(key) { state.producer() }
    return state
}

/** For the automatic checks only: Live TV as a TV shows it, with the lists given. */
@Composable
internal fun LiveTvForChecks(library: Library, favourites: Favourites) {
    val state = remember { BrowseState().apply { section = Section.LIVE } }
    MainScreen(library, state, favourites, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
}

/** What Settings needs from the app around it: switching provider, and the Google Drive backup. */
internal class SettingsExtras(
    val switchProvider: (Account) -> Unit = {},
    val addProvider: () -> Unit = {},
    val backUp: () -> Unit = {},
    val restore: () -> Unit = {},
    /** What the last backup or restore said. */
    val driveNote: String = "",
)

/** For the automatic checks only: Home as a TV shows it. */
@Composable
internal fun HomeForChecks(library: Library, favourites: Favourites) {
    val state = remember { BrowseState().apply { section = Section.HOME } }
    MainScreen(library, state, favourites, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
}

/** For the automatic checks only: Films as a TV shows it. [onPlay] is told each time something is played. */
@Composable
internal fun FilmsForChecks(library: Library, favourites: Favourites, onPlay: () -> Unit) {
    val state = remember { BrowseState().apply { section = Section.FILMS } }
    MainScreen(library, state, favourites, { _, _, _, _ -> onPlay() }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
}

/** For the automatic checks only: the TV Guide as a TV shows it. */
@Composable
internal fun GuideForChecks(library: Library, favourites: Favourites) {
    val state = remember { BrowseState().apply { section = Section.GUIDE } }
    MainScreen(library, state, favourites, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
}

/** What an add-on gives, in a few words. */
private fun gives(addOn: AddOn): String {
    val films = addOn.catalogues.any { !it.startsWith("tv|") }
    val tv = addOn.catalogues.any { it.startsWith("tv|") }
    return listOfNotNull(
        "streams".takeIf { addOn.streams }, "subtitles".takeIf { addOn.subtitles },
        "movies and series to browse".takeIf { films }, "TV channels".takeIf { tv },
    ).joinToString(", ").ifEmpty { "nothing KueTV uses" }
}


/**
 * Removes an add-on from KueTV and, when signed in to Stremio, from the Stremio account too, so it doesn't come
 * back next time. [say] is told what happened, then told again once Stremio has answered.
 */
private fun removeAddOn(context: android.content.Context, scope: kotlinx.coroutines.CoroutineScope, addOn: AddOn, say: (String) -> Unit) {
    AddOnStore.remove(context, addOn)
    val accounts = AddOnAccounts.signedIn(context)
    if (accounts.isEmpty()) {
        say("Removed " + addOn.name + ".")
        return
    }
    say("Removed " + addOn.name + " from KueTV. Removing it from your add-ons account…")
    scope.launch {
        val more = withContext(Dispatchers.IO) {
            accounts.joinToString(" ") { a ->
                try {
                    a.removeFromAccount(context, addOn.base, addOn.name)
                } catch (e: AddOnProblem) {
                    "Couldn't remove it from your " + a.label + " account, so it will come back. " + e.message
                }
            }
        }
        say("Removed " + addOn.name + " from KueTV. " + more)
    }
}

/** Puts an add-on added in KueTV into every add-ons account signed in to, and says what happened. Call off the main thread. */
private fun addToAccounts(context: android.content.Context, added: AddOn): String = AddOnAccounts.signedIn(context).joinToString(" ") { a ->
    try { a.addToAccount(context, added) } catch (e: AddOnProblem) { "Couldn't add it to your " + a.label + " account. " + e.message }
}

/** For the automatic checks only: the My add-ons page as a TV shows it. */
@Composable
internal fun AddOnsForChecks() {
    AddOnsScreen(onDone = {})
}

// --------------------------------------------------------------------------------------------- your things

/**
 * Settings › Your things: History (everything played, newest first; OK plays it again) and Profiles (switch, add,
 * a PIN, a kids profile). [first] lands the remote on the page's first row.
 */
@Composable
private fun YourThingsPage(fold: @Composable (String, @Composable () -> Unit) -> Unit, play: (History.Entry) -> Unit) {
    val first: () -> Modifier = { Modifier }
    val context = LocalContext.current
    val profiles = remember(Profiles.changes) { Profiles.all(context) }
    val current = remember(Profiles.changes) { Profiles.current(context) }
    // Switching to a profile with a PIN: the PIN is asked for first.
    var pinFor by remember { mutableStateOf<Profiles.Profile?>(null) }
    var typedPin by remember { mutableStateOf("") }
    var said by remember { mutableStateOf<Status?>(null) }
    // Adding a profile: its name, and whether it is a kids profile.
    var adding by remember { mutableStateOf<Boolean?>(null) }
    var newName by remember { mutableStateOf("") }
    var settingPin by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }

    fold("Profiles") {
    said?.let { StatusBox(it) }
    val asking = pinFor
    when {
        asking != null -> {
            Field("PIN for " + asking.name, typedPin, secret = true, modifier = first()) { typedPin = it.filter(Char::isDigit).take(8) }
            FocusRow("Switch to " + asking.name, {
                if (typedPin == asking.pin) {
                    Profiles.switchTo(context, asking.id)
                    pinFor = null
                } else {
                    said = Status("That isn't the PIN for " + asking.name + ".", Status.FAIL)
                }
                typedPin = ""
            }, look = Look.MAIN)
            FocusRow("Cancel", { pinFor = null; typedPin = "" }, look = Look.OTHER)
        }
        adding != null -> {
            Field("Name", newName, modifier = first()) { newName = it.take(24) }
            FocusRow("Kids profile: " + if (adding == true) "on, hides adult categories" else "off", { adding = adding != true }, look = Look.OTHER)
            FocusRow("Add this profile", {
                val made = Profiles.add(context, newName, adding == true)
                said = Status("Added " + made.name + ". Choose it below to switch to it.", Status.OK)
                adding = null
                newName = ""
            }, look = Look.MAIN)
            FocusRow("Cancel", { adding = null; newName = "" }, look = Look.OTHER)
        }
        settingPin -> {
            Field("New PIN for " + current.name + " (numbers only; leave empty for none)", newPin, secret = true, modifier = first()) { newPin = it.filter(Char::isDigit).take(8) }
            FocusRow("Save the PIN", {
                Profiles.setPin(context, current.id, newPin)
                said = Status(if (newPin.isEmpty()) current.name + " has no PIN now." else current.name + " now asks for its PIN.", Status.OK)
                settingPin = false
                newPin = ""
            }, look = Look.MAIN)
            FocusRow("Cancel", { settingPin = false; newPin = "" }, look = Look.OTHER)
        }
        else -> {
            var given = false
            for (p in profiles) {
                val using = p.id == current.id
                FocusRow(
                    (if (using) "● " else "") + p.name + (if (p.kids) " · kids" else "") + (if (p.pin.isNotEmpty()) " · PIN" else ""),
                    {
                        when {
                            using -> Unit
                            p.pin.isEmpty() -> Profiles.switchTo(context, p.id)
                            else -> { pinFor = p; said = null }
                        }
                    },
                    if (!given) { given = true; first() } else Modifier,
                    look = Look.OTHER,
                    drawn = KueSettings.Icons.pictures[p.picture]?.second,
                    below = when {
                        using -> "In use"
                        p.id.isEmpty() -> "OK to switch to it"
                        else -> "OK to switch to it · hold OK to remove it and everything kept for it"
                    },
                    onHold = if (using || p.id.isEmpty()) null else ({ Profiles.remove(context, p.id); said = Status("Removed " + p.name + ".", Status.OK) }),
                )
            }
            FocusRow(
                "Picture for " + current.name + ": " + (KueSettings.Icons.pictures[current.picture]?.first ?: "none"), { Profiles.nextPicture(context, current.id) },
                look = Look.OTHER, below = "OK for the next one", drawn = KueSettings.Icons.pictures[current.picture]?.second,
            )
            FocusRow("Add a profile", { adding = false; said = null }, look = Look.OTHER)
            FocusRow("Add a kids profile", { adding = true; newName = "Kids"; said = null }, look = Look.OTHER)
            FocusRow(if (current.pin.isEmpty()) "Set a PIN for " + current.name else "Change or remove " + current.name + "'s PIN", { settingPin = true; said = null }, look = Look.OTHER)
        }
    }
    }

    val history = remember(History.changes, Profiles.changes) { History.all(context) }
    fold("History") {
    if (history.isEmpty()) Note("Nothing played yet in this profile.")
    val clock = remember { java.text.SimpleDateFormat("EEE d MMM, HH:mm", java.util.Locale.UK) }
    for (e in history.take(40)) {
        FocusRow(
            e.name, { play(e) }, look = Look.OTHER,
            below = when (e.kind) { History.LIVE -> "Live TV"; History.FILM -> "Movie or episode"; else -> "Catch-up or recording" } + " · " + clock.format(java.util.Date(e.atMs)),
        )
    }
    if (history.isNotEmpty()) FocusRow("Clear history", { History.clear(context) }, look = Look.OTHER, below = "Only this profile's")
    }
}

/**
 * Hold OK on a channel in Live TV: what can be done with it. Favourite or not; in or out of each of the user's own
 * categories, or a new one made with it; or a name of the user's own. Back, or a choice, closes it.
 */
/** A short list of things to do with one film or series, from holding OK on it. */
@Composable
private fun OptionsBox(title: String, options: List<Pair<String, () -> Unit>>, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) { Grab {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { first.requestFocus() }
        }
        // The OK that opened this is still held down when it appears: only a fresh press counts.
        val armed = remember { booleanArrayOf(false) }
        Column(
            Modifier.width(420.dp).background(Page, RoundedCornerShape(18.dp)).padding(14.dp)
                .verticalScroll(rememberScrollState())
                .onPreviewKeyEvent { e ->
                    if (armed[0]) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { armed[0] = true; false } else true
                },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            options.forEachIndexed { i, (label, act) ->
                FocusRow(label, { onClose(); act() }, if (i == 0) Modifier.focusRequester(first) else Modifier, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
            }
            FocusRow("Close", onClose, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
        }
    } }
}

/** A short question with two answers: the first is where the remote starts. A held OK that opened it doesn't count as an answer. */
@Composable
private fun AskBox(question: String, below: String, yes: String, no: String, onYes: () -> Unit, onNo: () -> Unit) {
    val first = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onNo) { Grab {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { first.requestFocus() }
        }
        val armed = remember { booleanArrayOf(false) }
        Column(
            Modifier.width(420.dp).background(Page, RoundedCornerShape(18.dp)).padding(14.dp)
                .onPreviewKeyEvent { e ->
                    if (armed[0]) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { armed[0] = true; false } else true
                },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(question, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 3, modifier = Modifier.padding(start = 8.dp))
            Text(below, color = Soft, fontSize = Sizes.SUB, maxLines = 4, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            FocusRow(no, onNo, Modifier.focusRequester(first), look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
            FocusRow(yes, onYes, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
        }
    } }
}

/**
 * Live TV › Aerial TV: the channels from the aerial plugged into the TV, in the TV's own numbers (Freely, Freeview,
 * Saorview), from the list in Settings › This TV › Aerial TV. OK opens the channel on the aerial: free, no internet
 * needed. The channel's logo and what is on come from the provider's channel of the same name, when there is one.
 */
@Composable
private fun AerialChannels(
    m: Modifier, library: Library, resume: FocusRequester, resumeKey: String?,
    onFocus: (ChannelGroup?) -> Unit, onPlayed: (String) -> Unit,
) {
    val context = LocalContext.current
    val tick = Aerial.changes
    val plan = remember(tick) { AerialLists.current }
    // One row for each number: the user's own numbers first, then the list's. Its first name is the one shown.
    val rows = remember(tick) {
        (AerialLists.own?.channels.orEmpty() + plan?.channels.orEmpty()).distinctBy { it.number }.sortedBy { it.number }
    }
    val names = remember(tick) {
        (AerialLists.own?.channels.orEmpty() + plan?.channels.orEmpty()).groupBy({ it.number }, { Aerial.key(it.name) })
    }
    // Each aerial number's provider channel (for its logo and what is on), worked out away from the screen: there are thousands.
    val matched by produceState(emptyMap<Int, ChannelGroup>(), library, names) {
        value = withContext(Dispatchers.Default) {
            val byKey = HashMap<String, ChannelGroup>()
            library.groups.forEach { g -> byKey.putIfAbsent(Aerial.key(g.name), g) }
            names.mapNotNull { (n, keys) -> keys.firstNotNullOfOrNull { byKey[it] }?.let { n to it } }.toMap()
        }
    }
    Column(m) {
        Heading((if (rows.size == 1) "1 aerial channel" else "${rows.size} aerial channels") + " · free, no internet needed" + (plan?.let { " · " + it.label } ?: ""))
        if (rows.isEmpty()) {
            Note("There is no aerial channel list for this TV yet. Settings › This TV › Aerial TV picks one, or takes your own numbers.")
        }
        LazyColumn(Modifier.fillMaxSize().focusRestorer()) {
            item(key = "guide") {
                FocusRow("The TV's own aerial channels and guide", { if (!Aerial.open(context)) kueToast(context, "The TV's aerial channels wouldn't open.") },
                    look = Look.OTHER, icon = Glyph.AERIAL, below = (if (Aerial.onLabel() == "On Freely") "Freely's own list" else "The TV's own list") + ", every channel the aerial picks up", onFocus = { onFocus(null) })
            }
            items(rows, key = { it.number }) { c ->
                val key = "aerial:" + c.number
                val group = matched[c.number]
                FocusRow(
                    c.number.toString() + "   " + c.name,
                    {
                        onPlayed(key)
                        if (!Aerial.openChannel(context, c.number)) kueToast(context, "Aerial channel " + c.number + " wouldn't open.")
                    },
                    if (key == resumeKey) Modifier.focusRequester(resume) else Modifier,
                    onFocus = { onFocus(group) },
                    leading = { Logo(group?.logo.orEmpty()) },
                    below = group?.let { g -> nowLine(library.account, g.versions[g.start].channel.id, g.name) } ?: "On the aerial",
                )
            }
        }
    }
}

@Composable
private fun ChannelMenu(
    channel: ChannelGroup, login: Boolean, favourites: Favourites, mine: List<MyCategories.Mine>, onClose: () -> Unit, onPickToHide: () -> Unit = {},
    /** In Favourites: picks the channel up, to move it to another place in the list. */
    onMove: (() -> Unit)? = null,
    /** After the channel is made a favourite or taken off: so the list can move on to the next channel. */
    onFavourite: () -> Unit = {},
) {
    val context = LocalContext.current
    val favKeys = channel.versions.map { Favourites.key(it.channel, login) }
    val favourite = favKeys.any { it in favourites.keys }
    // TV: where else this channel plays free. Only what is really on this TV is offered.
    val phone = LocalPhone.current
    val aerialHere = remember { !phone && runCatching { Aerial.available(context) }.getOrDefault(false) }
    val aerialNumber = remember(channel.name) { if (aerialHere) Aerial.numberFor(channel.name) else null }
    val ownApp = remember(channel.name) {
        if (phone) null else LiveInApps.forChannel(channel.name)?.takeIf { c -> runCatching { context.packageManager.getPackageInfo(c.pkg, 0) }.isSuccess }
    }
    // The channel's player app when it has no live link (BBC iPlayer for BBC One, 5 for Channel 5).
    val playerApp = remember(channel.name) { if (phone || ownApp != null) null else CatchUpApps.appFor(channel.name) }
    // Typing a name: for a new category (true), or for the channel (false); null while not typing.
    var naming by remember { mutableStateOf<Boolean?>(null) }
    var typed by remember { mutableStateOf("") }
    // Matching this channel to a channel in the free TV guides, by hand.
    var matching by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) { Grab {
        LaunchedEffect(naming, matching) {
            withFrameNanos { }
            runCatching { first.requestFocus() }
        }
        // The OK that opened this is still held down when it appears: only a fresh press counts.
        val armed = remember { booleanArrayOf(false) }
        Column(
            Modifier.width(420.dp).background(Page, RoundedCornerShape(18.dp)).padding(14.dp)
                .verticalScroll(rememberScrollState())
                .onPreviewKeyEvent { e ->
                    if (armed[0]) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { armed[0] = true; false } else true
                },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(channel.name, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            if (matching) {
                val wanted = FreeGuides.key(typed)
                val found = remember(typed, FreeGuides.changes) {
                    if (wanted.isEmpty()) emptyList() else FreeGuides.guideNames.filter { FreeGuides.key(it).contains(wanted) }.take(12)
                }
                Field("Search the guides' channels", typed, modifier = Modifier.focusRequester(first)) { typed = it }
                if (FreeGuides.guideNames.isEmpty()) Note("No free guide has been read yet. Turn one on in Settings › Your provider › Free TV guides.")
                else if (wanted.isNotEmpty() && found.isEmpty()) Note("No guide channel has that in its name.")
                for (name in found) {
                    FocusRow(name, {
                        FreeGuides.match(context, channel.versions.map { it.channel.id }, name)
                        kueToast(context, channel.name + " now uses " + name + " from the free guides.")
                        onClose()
                    }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
                }
                FocusRow("Back to matching by name", {
                    FreeGuides.match(context, channel.versions.map { it.channel.id }, null)
                    onClose()
                }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
                FocusRow("Cancel", { matching = false }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
            } else when (naming) {
                null -> {
                    // Moving comes first in Favourites, where it is what holding is mostly for (Kevin, 22 November 2026).
                    if (onMove != null) FocusRow("↕ Move", { onClose(); onMove() }, Modifier.focusRequester(first), look = Look.OTHER, textSize = 17.sp, padV = 8.dp, below = "▲ ▼ to move it, OK to put it down")
                    FocusRow(if (favourite) "Remove from favourites" else "Add to favourites", { favourites.toggleAll(favKeys); onClose(); onFavourite() }, if (onMove == null) Modifier.focusRequester(first) else Modifier, look = Look.OTHER, textSize = 17.sp, padV = 8.dp, icon = Glyph.STAR)
                    // The same channel free: on the TV's aerial (Freely), or in its own app (ITVX, Channel 4).
                    // On a TV with an aerial, always there: straight to the channel when its aerial number is known,
                    // else the TV's own aerial list, to pick it there (Kevin, 26 November 2026: "the pop up link is not there").
                    if (aerialNumber != null) {
                        FocusRow(if (Aerial.onLabel() == "On Freely") "Watch on Freely" else "Watch on the aerial", { onClose(); if (!Aerial.openChannel(context, aerialNumber)) kueToast(context, "Aerial channel $aerialNumber wouldn't open.") },
                            look = Look.OTHER, textSize = 17.sp, padV = 8.dp, icon = Glyph.AERIAL, below = "Channel $aerialNumber, free, no internet needed")
                    } else if (aerialHere) {
                        FocusRow("Find it on the aerial", { onClose(); if (!Aerial.open(context)) kueToast(context, "The TV's aerial channels wouldn't open.") },
                            look = Look.OTHER, textSize = 17.sp, padV = 8.dp, icon = Glyph.AERIAL, below = "Opens the TV's own aerial channels, free")
                    }
                    if (ownApp != null) {
                        FocusRow("Watch in " + ownApp.app, { onClose(); LiveInApps.open(context, ownApp) }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp, icon = Glyph.TV, below = "Live in its own app, free")
                    } else if (playerApp != null) {
                        // An app that takes no link to a live channel: it opens on its own page, the channel picked there.
                        val appName = playerApp.title.substringBefore(" (")
                        FocusRow("Watch in $appName", {
                            onClose()
                            kueToast(context, "Opening $appName. Pick " + channel.name + " under Live there.")
                            Thread { CatchUpApps.openApp(context, playerApp) }.start()
                        }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp, icon = Glyph.TV, below = "Opens $appName, free. Pick the channel there")
                    }
                    for (m in mine) {
                        val inIt = channel.id in m.channels
                        FocusRow((if (inIt) "Take out of " else "Add to ") + m.name, { MyCategories.toggle(context, m.id, channel.id); onClose() }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp, icon = Glyph.FOLDER)
                    }
                    FocusRow("New category with this channel", { typed = ""; naming = true }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
                    FocusRow("Rename this channel", { typed = channel.name; naming = false }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
                    FocusRow(
                        "Match to a TV guide channel", { typed = channel.name.replace(Regex("^[A-Z]{2,3}\\s*[:|]\\s*"), ""); matching = true }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp,
                        below = "When the free guide shows the wrong programmes",
                    )
                    FocusRow("Hide this channel", { HiddenChannels.hide(context, channel.versions.map { it.channel.id }); onClose() }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
                    FocusRow("Pick channels to hide", { onPickToHide(); onClose() }, look = Look.OTHER, below = "OK picks each one; then hide them all at once", textSize = 17.sp, padV = 8.dp)
                    FocusRow("Close", onClose, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
                }
                else -> {
                    val forCategory = naming == true
                    Field(if (forCategory) "The new category's name" else "The channel's name (empty puts your provider's back)", typed, modifier = Modifier.focusRequester(first)) { typed = it.take(40) }
                    FocusRow(if (forCategory) "Make the category" else "Save the name", {
                        if (forCategory) {
                            val made = MyCategories.make(context, typed, channel.id)
                            kueToast(context, "Made " + made.name + ". It is in Live TV's categories.")
                        } else {
                            Renames.set(context, channel.versions.map { it.channel.id }, typed)
                        }
                        onClose()
                    }, look = Look.MAIN, textSize = 17.sp, padV = 8.dp)
                    FocusRow("Cancel", { naming = null }, look = Look.OTHER, textSize = 17.sp, padV = 8.dp)
                }
            }
        }
    } }
}

/**
 * The TV's own inputs (HDMI 1, HDMI 2, the old composite one), each opened straight to it, as Fire TV's
 * quick panel's Inputs does.
 */
private object TvInputsHere {
    fun list(context: android.content.Context): List<Pair<String, String>> = runCatching {
        val tim = context.getSystemService(android.content.Context.TV_INPUT_SERVICE) as android.media.tv.TvInputManager
        tim.tvInputList.filter { it.isPassthroughInput }.map { it.id to (it.loadLabel(context)?.toString().orEmpty().ifBlank { it.id }) }
            .sortedBy { it.second }
    }.getOrDefault(emptyList())

    fun open(context: android.content.Context, id: String): Boolean {
        HomeGuard.pauseFor(10_000)
        val ok = runCatching {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.media.tv.TvContract.buildChannelUriForPassthroughInput(id))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        Report.note("TV tools", "input $id: " + (if (ok.isSuccess) "opened" else "refused: " + ok.exceptionOrNull()?.javaClass?.simpleName))
        return ok.isSuccess
    }
}

/**
 * Sections that fold away (Kevin, 25 November 2026: "everything that can be closed up and filed, do it"): a heading
 * is a row with an arrow; OK opens its rows underneath, OK again closes them. All closed until opened; Search all
 * settings opens the one it goes to. [id] must be unique on its screen: "Screen|Heading".
 */
internal object Folds {
    val open = androidx.compose.runtime.mutableStateListOf<String>()
    fun isOpen(id: String) = id in open
    fun flip(id: String) { if (id in open) open.remove(id) else open.add(id) }
}

@Composable
private fun Fold(id: String, title: String, modifier: Modifier = Modifier, below: String? = null, content: @Composable () -> Unit) {
    val phone = LocalPhone.current
    val open = Folds.isOpen(id)
    // Drawn as KueSounds' and KueVault's sections (Kevin, 25 November 2026): a raised box, the name in bold, an arrow at
    // the end that turns down when it is open; the rows inside sit under it, set in a little.
    FocusRow(title, { Folds.flip(id) }, modifier, look = Look.OTHER, below = below, arrow = open, bold = true, fill = Looks.faint2)
    if (open) Column(Modifier.padding(start = if (phone) 12.dp else 20.dp), verticalArrangement = if (phone) Arrangement.spacedBy(8.dp) else Arrangement.Top) { content() }
}

// --------------------------------------------------------------------------------------------- a film's or series' own page

/** Movies' and Series' strip about the poster the remote is on, with the small TV beside it (Kevin, 25 November 2026). */
@Composable
private fun StripWithTv(strip: @Composable () -> Unit) {
    val tv = LocalSideTv.current
    if (tv == null || LocalPhone.current) { strip(); return }
    val tall = 138.dp * LocalTextScale.current
    Row(Modifier.fillMaxWidth().height(tall), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f)) { strip() }
        tv(Modifier.fillMaxHeight().aspectRatio(16f / 9f))
    }
}

/** A button on a film's or series' page: a drawn icon, and words when it needs them. Yellow under the remote. */
@Composable
private fun HeroButton(icon: String, label: String?, onClick: () -> Unit, modifier: Modifier = Modifier, main: Boolean = false, filled: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    val ink = if (focused || main) Color.Black else Ink
    // Phone: a smaller button, and only the main one (Play) keeps its word, so the row fits across the screen.
    val phone = LocalPhone.current
    val word = if (phone && !main) null else label
    Row(
        modifier.height(if (phone) 46.dp else 52.dp).clip(RoundedCornerShape(12.dp)).focusRing(focused)
            .background(if (focused) Accent else if (main) Accent.copy(alpha = 0.85f) else Panel.copy(alpha = 0.85f))
            .onFocusChanged { focused = it.isFocused }
            .press(onClick, null)
            .semantics { if (label != null) contentDescription = label }
            .padding(horizontal = if (word == null) (if (phone) 12.dp else 14.dp) else (if (phone) 16.dp else 20.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        KueSettings.Icon(icon, if (phone) 22.dp else 24.dp, ink, 2.2f, filled = filled || icon == KueSettings.Icons.PLAY)
        if (word != null) Text(word, color = ink, fontSize = if (phone) 17.sp else 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** The rating out of 10 as five of KueTV's own stars, halves included. */
@Composable
private fun Stars(rating: Float) {
    val five = (rating / 2f).coerceIn(0f, 5f)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 5) {
            val part = (five - i).coerceIn(0f, 1f)
            Box(Modifier.size(24.dp)) {
                KueSettings.Icon(KueSettings.Icons.STAR, 24.dp, Ink.copy(alpha = 0.45f), 1.8f)
                if (part >= 0.75f) KueSettings.Icon(KueSettings.Icons.STAR, 24.dp, Ink, 1.8f, filled = true)
                else if (part >= 0.25f) Box(Modifier.width(12.dp).height(24.dp).clipToBounds()) {
                    Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true)) { KueSettings.Icon(KueSettings.Icons.STAR, 24.dp, Ink, 1.8f, filled = true) }
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(String.format(java.util.Locale.UK, "%.1f", rating), color = Soft, fontSize = 15.sp)
    }
}

/**
 * A film's or series' own page (Kevin, 25 November 2026, from pictures of another app he likes): its wide picture
 * across the whole page, its name, what kind it is, its stars and what it is about, then the buttons; under them
 * [rows] (a series' seasons, more like it). The picture dims once the remote goes down to the rows.
 */
@Composable
private fun TitlePage(
    name: String,
    about: About?,
    type: String,
    imdb: String?,
    poster: String,
    catalogue: Pair<String, String>?,
    modifier: Modifier,
    first: FocusRequester,
    rating: Float = ratingOf(about?.rating.orEmpty()),
    /** Its certificate ("12A", "PG-13"), in the top right; empty for none. */
    badge: String = "",
    /** Other sites' scores (Rotten Tomatoes, TMDB…), under its line. */
    scores: List<Ratings.Score> = emptyList(),
    buttons: @Composable RowScope.(Modifier) -> Unit,
    rows: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val phone = LocalPhone.current
    val fetched by produceState<CatItem?>(null, name, catalogue) {
        val (kind, id) = catalogue ?: return@produceState
        if (about != null && about.plot.isNotBlank()) return@produceState
        value = withContext(Dispatchers.IO) { runCatching { AddOns.meta(kind, id) }.getOrNull() }
    }
    val shown = if (about == null || about.plot.isBlank()) fetched?.about ?: about else about
    val picture = poster.ifBlank { fetched?.poster.orEmpty() }
    val wide by produceState(about?.backdrop.orEmpty(), name) {
        if (value.isBlank()) value = withContext(Dispatchers.IO) { Backdrops.of(type, name, imdb) }
    }
    var heroFocused by remember { mutableStateOf(true) }
    // With the remote on the first row of buttons, the page sits at its top, so the name is never cut off above
    // (Kevin, 21 December 2026: "The name of the film or series is being cut off at the top").
    val pageList = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(heroFocused) { if (heroFocused) runCatching { pageList.animateScrollToItem(0) } }
    val shade by androidx.compose.animation.core.animateFloatAsState(if (heroFocused) 1f else 0.35f, label = "hero")
    Box(modifier.clip(RoundedCornerShape(16.dp)).background(Page)) {
        // The poster first, then the wide picture over it: a wide picture that isn't found leaves the poster showing.
        if (picture.isNotBlank()) AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shade * 0.6f })
        if (wide.isNotBlank()) AsyncImage(model = wide, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shade })
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(0f to Page.copy(alpha = 0.94f), 0.5f to Page.copy(alpha = 0.6f), 1f to Page.copy(alpha = 0.1f))))
        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0.45f to Color.Transparent, 1f to Page.copy(alpha = 0.95f))))
        LazyColumn(
            Modifier.fillMaxSize(),
            state = pageList,
            contentPadding = PaddingValues(start = if (phone) 14.dp else 32.dp, end = if (phone) 14.dp else 20.dp, top = if (phone) 12.dp else 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 14.dp),
        ) {
            item(key = "hero") {
                Column(
                    Modifier.fillMaxWidth(if (phone) 1f else 0.66f).onFocusChanged { heroFocused = it.hasFocus },
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Phone: smaller, and the stars left out (the line has the rating), so the buttons and "More like
                    // this" fit on the screen without scrolling (Kevin, 18 December 2026: "condense to remove need for scroll").
                    // Clear of the certificate in the corner on a phone, where the name runs the width of the screen.
                    Text(name, color = Ink, fontSize = if (phone) 22.sp else 34.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = if (phone && badge.isNotBlank()) 64.dp else 0.dp))
                    val line = shown?.line.orEmpty()
                    if (line.isNotBlank()) Text(line, color = AccentInk, fontSize = if (phone) 15.sp else 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (rating > 0f && !phone) Stars(rating)
                    if (scores.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        scores.forEach { sc ->
                            Row(
                                Modifier.background(Panel.copy(alpha = 0.85f), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(sc.site + " ", color = Soft, fontSize = if (phone) 13.sp else 15.sp, maxLines = 1)
                                Text(sc.score, color = Ink, fontSize = if (phone) 14.sp else 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                        }
                    }
                    val plot = shown?.plot.orEmpty()
                    if (plot.isNotBlank()) Box(Modifier.padding(top = 2.dp)) { AutoScrollText(plot, Ink, if (phone) 15.sp else 17.sp, if (phone) 3 else 4, msPerDot = 45) }
                    if (!phone) Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        buttons(Modifier.focusRequester(first))
                    }
                }
            }
            rows()
        }
        // The certificate, top right over the picture (Kevin, 20 December 2026).
        if (badge.isNotBlank()) Text(
            badge, color = Color.Black, fontSize = if (phone) 15.sp else 18.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.align(Alignment.TopEnd).padding(if (phone) 10.dp else 18.dp)
                .background(Accent, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** One episode: its picture with "Episode 3" across the bottom, a tick when watched, a bar when part way through. */
@Composable
private fun EpisodeCard(e: Episode, picture: String, watched: Boolean, progress: Float?, onPlay: () -> Unit, onHold: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val wide = if (LocalPhone.current) 168.dp else 208.dp
    Column(Modifier.width(wide), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
                .border((3 + Looks.outlineWidth).dp, if (focused) Accent else Color.Transparent, RoundedCornerShape(10.dp))
                .background(Looks.faint)
                .onFocusChanged { focused = it.isFocused }
                .press(onPlay, onHold),
        ) {
            if (picture.isNotBlank()) AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xCC000000))))
            Text("Episode " + e.number, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = if (progress != null && !watched) 12.dp else 8.dp))
            if (watched) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color(0xFF6BD08A), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 4.dp)) {
                KueSettings.Icon(KueSettings.Icons.TICK, 16.dp, Color.Black, 2.6f)
            }
            if (progress != null && !watched) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color(0x99000000))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).fillMaxHeight().background(Accent))
            }
        }
        val plain = "Episode " + e.number
        if (e.title.isNotBlank() && !e.title.equals(plain, ignoreCase = true)) {
            Text(e.title, color = if (focused) AccentInk else Soft, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** More like it: a row of posters; OK on one opens its own page. */
@Composable
private fun AlikeRow(items: List<Triple<String, String, Float>>, lookup: String = "movie", onOpen: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val phone = LocalPhone.current
        Text("More like this", color = Ink, fontSize = if (phone) 19.sp else 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, top = if (phone) 4.dp else 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(if (phone) 6.dp else 10.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
            itemsIndexed(items) { i, (name, poster, rating) ->
                Box(Modifier.width(if (phone) 100.dp else 150.dp)) { Poster(name, poster, { onOpen(i) }, rating = rating, lookup = lookup) }
            }
        }
    }
}

/** A film's own page: Play, the trailer, the star, everything else under "more", and more films like it. */
@Composable
private fun FilmPage(
    film: Film,
    about: About?,
    account: Account?,
    state: BrowseState,
    favourite: Boolean,
    alike: List<Film>,
    onPlay: () -> Unit,
    onFavourite: () -> Unit,
    /** Opens who is in it and who directed it. */
    onPeople: () -> Unit,
    /** Other places it can be watched, when opened from Search: a streaming app, the catalogues. */
    places: List<Pair<String, () -> Unit>>,
    onOpen: (Film) -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    BackHandler { closeFilmPage(state) }
    val watched = remember(Watched.changes, film.url) { film.url.isNotBlank() && Watched.isWatched(context, film.url) }
    // Play asks how, when there is more than one way (Kevin, 21 December 2026: Play and a second row of play choices was
    // the same thing twice): here first, then the other places.
    var choosing by remember(film.id) { mutableStateOf(false) }
    if (choosing) OptionsBox(
        film.name,
        listOf((if (film.id.startsWith(Catalogue.PREFIX)) "Play from the catalogues" else "Play from your provider") to onPlay) + places.map { placeChoice(it.first) to it.second },
    ) { choosing = false }
    val told by produceState(about, film.id) {
        if (value != null || account == null || film.id.startsWith(Catalogue.PREFIX)) return@produceState
        value = withContext(Dispatchers.IO) { runCatching { Provider.filmAbout(account, film.id) }.getOrDefault(About()) }.also { state.filmAbout[film.id] = it }
    }
    val poster by produceState(film.poster, film.id) {
        if (value.isBlank()) value = withContext(Dispatchers.IO) { PosterLookup.poster("movie", film.name) }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(film.id) {
        withFrameNanos { }
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    val imdb = if (film.id.startsWith(Catalogue.PREFIX)) film.id.removePrefix(Catalogue.PREFIX) else null
    // Wikipedia's facts for it: by its IMDb number when known, else by its name and year; its ratings first.
    val heroRating = if (film.rating > 0f) film.rating else ratingOf(told?.rating.orEmpty())
    val page = rememberFacts(film.id, imdb, film.name, film.year.takeIf { it > 0 } ?: yearInName(film.name), series = false, shown = heroRating)
    val facts = page.facts
    TitlePage(
        name = film.name, about = told, type = "movie", imdb = imdb, poster = poster, badge = certificateIn(facts), scores = page.scores,
        catalogue = imdb?.let { "movie" to it },
        modifier = modifier, first = first,
        rating = if (film.rating > 0f) film.rating else ratingOf(told?.rating.orEmpty()),
        buttons = { focusFirst ->
            HeroButton(KueSettings.Icons.BACK, null, { closeFilmPage(state) })
            HeroButton(KueSettings.Icons.PLAY, "Play", { if (places.isEmpty()) onPlay() else choosing = true }, focusFirst, main = true)
            val trailer = told?.trailer
            if (!trailer.isNullOrBlank()) HeroButton(KueSettings.Icons.VIDEO, "Trailer", { if (!openTrailer(context, trailer)) kueToast(context, "Nothing on this device can play YouTube trailers.") })
            HeroButton(KueSettings.Icons.STAR, null, onFavourite, filled = favourite)
            // Cast and director beside the star, on the page's first row (Kevin, 21 December 2026).
            HeroButton(KueSettings.Icons.ACCOUNT, "Cast", {
                // From the film's facts when they are in, with photos, at once; else the movie index is asked.
                val crew = facts.filter { it.people.isNotEmpty() && it.label in listOf("Directed by", "Starring", "Written by") }
                    .flatMap { f -> f.people.map { it to f.label } }
                if (crew.isNotEmpty()) state.factsCast = film.name to crew else onPeople()
            })
        },
    ) {
        // Everything that was under "more", on the page itself (Kevin, 20 December 2026: "no need for a more button").
        item(key = "actions") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 2.dp)) {
                if (film.url.isNotBlank() && !film.id.startsWith(Catalogue.PREFIX)) {
                    item(key = "watched") { KindChip(if (watched) "Mark as not watched" else "✓ Mark as watched", false) { Watched.set(context, film.url, !watched) } }
                    item(key = "download") {
                        KindChip("⬇ Download", false) {
                            kueToast(context, Downloads.start(context, film.name, film.url) ?: ("Downloading " + film.name + ". It will be in Recordings, and carries on with the app closed."))
                        }
                    }
                    item(key = "elsewhere") {
                        KindChip("Another player", false) {
                            if (!openElsewhere(context, film.url, film.name)) kueToast(context, "There is no other video player on this device. VLC or MX Player can be installed from the app store.")
                        }
                    }
                }
            }
        }
        if (alike.isNotEmpty()) item(key = "alike") {
            AlikeRow(alike.map { Triple(it.name, it.poster, it.rating) }) { i -> onOpen(alike[i]) }
        }
        // Wikipedia's facts for the film, under it (Kevin, 20 December 2026), its ratings first.
        factsItems(facts, "About the film") { state.personSheet = it }
    }
}

/** A film's or series' facts and its scores from the rating sites, for its page. */
private class PageFacts(val facts: List<FilmFacts.Fact> = emptyList(), val scores: List<Ratings.Score> = emptyList())

/**
 * A film's or series' facts for its page, looked up once: Wikipedia's (from Wikidata), and the rating sites' scores
 * (Rotten Tomatoes, TMDB, JustWatch from JustWatch; Metacritic and others from Wikidata), shown at the top beside its
 * own rating (Kevin, 21 December 2026: "The rating doesn't need to be written again at the bottom but I'd like a couple
 * of other ratings shown"). IMDb's only when the page shows no rating of its own ([shown]).
 */
@Composable
private fun rememberFacts(key: String, imdb: String?, name: String, year: Int, series: Boolean, shown: Float): PageFacts {
    val page by produceState(PageFacts(), key) {
        val began = System.currentTimeMillis()
        val got = withContext(Dispatchers.IO) { runCatching { FilmFacts.of(imdb, name, year, series) } }
        Report.note(if (series) "Series facts" else "Film facts", name + ": " + (got.exceptionOrNull()?.let { "failed: " + it.message } ?: (got.getOrNull()?.facts?.size.toString() + " facts in " + (System.currentTimeMillis() - began) + " ms")))
        val found = got.getOrNull() ?: FilmFacts.Found(emptyList())
        // Wikidata's review sites ("Metacritic 70/100"), read back from its line.
        val fromWiki = found.facts.firstOrNull { it.label == "Ratings" }?.value.orEmpty().split(" · ").filter { it.contains(' ') }
            .map { Ratings.Score(it.substringBeforeLast(' '), it.substringAfterLast(' ')) }
        value = PageFacts(found.facts.filter { it.label != "Ratings" }, fromWiki)
        val number = imdb?.takeIf { it.startsWith("tt") } ?: found.imdb.takeIf { it.startsWith("tt") }
        val sites = withContext(Dispatchers.IO) { runCatching { Ratings.of(name, year, series, number) } }
        Report.note("Ratings", name + ": " + (sites.exceptionOrNull()?.let { "failed: " + it.message } ?: sites.getOrNull()?.joinToString { it.site }))
        val all = (sites.getOrDefault(emptyList()) + fromWiki).distinctBy { it.site }.filter { shown <= 0f || it.site != "IMDb" }
        value = PageFacts(found.facts.filter { it.label != "Ratings" }, all.take(5))
    }
    return page
}


/** What a place to watch is called in the Play choices: "Watch on Netflix (installed)", "Play from the catalogues". */
private fun placeChoice(label: String): String =
    if (label == "The catalogues") "Play from the catalogues" else if (label.startsWith("Your provider")) label.replace(" · ", ": ") else "Watch on $label"

/** The certificate among the facts ("12A"), for the corner of the page; empty when there is none. */
private fun certificateIn(facts: List<FilmFacts.Fact>): String =
    facts.firstOrNull { it.label == "Certificate" }?.value?.substringBefore(",")?.trim()?.removePrefix("BBFC ")?.removePrefix("MPA ").orEmpty()

/**
 * A film's or series' facts on its page (Kevin, 20 December 2026: "too small and looks too narrow"): across the page in
 * two columns on a TV, larger; then each kind of people (directed by, starring…) as a row of photos, OK on one opening
 * their films.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.factsItems(facts: List<FilmFacts.Fact>, title: String, onPerson: (Credits.Person) -> Unit) {
    if (facts.isEmpty()) return
    val words = facts.filter { it.people.isEmpty() }
    item(key = "facts") { FactsWords(title, words) }
    facts.filter { it.people.isNotEmpty() }.forEach { f ->
        item(key = "people:" + f.label) { PeopleRow(f.label, f.people, onPerson) }
    }
}

/** The facts that are words (ratings, dates, money…), label over answer; two columns on a TV. The remote can stop on it. */
@Composable
private fun FactsWords(title: String, facts: List<FilmFacts.Fact>) {
    val phone = LocalPhone.current
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(if (focused) 3.dp else 0.dp, if (focused) Accent else Color.Transparent, RoundedCornerShape(16.dp))
            .background(Panel.copy(alpha = 0.88f))
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .padding(horizontal = if (phone) 16.dp else 24.dp, vertical = if (phone) 14.dp else 18.dp),
        verticalArrangement = Arrangement.spacedBy(if (phone) 10.dp else 14.dp),
    ) {
        Text(title, color = Ink, fontSize = if (phone) 21.sp else 26.sp, fontWeight = FontWeight.Bold)
        val cell: @Composable (FilmFacts.Fact, Modifier) -> Unit = { f, m ->
            Column(m) {
                Text(f.label, color = AccentInk, fontSize = if (phone) 14.sp else 16.sp, fontWeight = FontWeight.Bold)
                Text(f.value, color = Ink, fontSize = if (phone) 17.sp else 20.sp)
            }
        }
        if (phone) facts.forEach { cell(it, Modifier.fillMaxWidth()) }
        else facts.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                cell(pair[0], Modifier.weight(1f))
                if (pair.size > 1) cell(pair[1], Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
            }
        }
        Text("From Wikidata, as on Wikipedia", color = Soft, fontSize = 12.sp)
    }
}

/** One kind of people in a film or series ("Starring"): their photos and names in a row; OK on one opens their films. */
@Composable
private fun PeopleRow(label: String, people: List<Credits.Person>, onPerson: (Credits.Person) -> Unit) {
    val phone = LocalPhone.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = Ink, fontSize = if (phone) 19.sp else 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, top = 4.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(if (phone) 8.dp else 12.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)) {
            items(people, key = { it.id }) { p ->
                var focused by remember { mutableStateOf(false) }
                Column(
                    Modifier.width(if (phone) 92.dp else 120.dp).clip(RoundedCornerShape(10.dp))
                        .border(if (focused) 3.dp else 0.dp, if (focused) Accent else Color.Transparent, RoundedCornerShape(10.dp))
                        .onFocusChanged { focused = it.isFocused }
                        .clickable(onClickLabel = "Their films") { onPerson(p) }
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PersonPhoto(p.photo, if (phone) 84.dp else 108.dp, if (phone) 112.dp else 144.dp)
                    Text(p.name, color = if (focused) AccentInk else Ink, fontSize = if (phone) 14.sp else 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

/**
 * TV: the row of posters the remote is on moves to the top of the list, so the names under the row above don't hang
 * along the top (Kevin, 25 November 2026). Done by [RowsToTop] around the grid, in the one scroll the remote's move
 * makes. Before 29 November 2026 a second, animated scroll was started here after Compose's own one, on every move:
 * the two pulled the list one way then the other, and holding the remote restarted it each time (Kevin: "constantly
 * overshoot and then overshoot back the other way"). Kept so the posters' calls stay as they are.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
private fun rowToTop(grid: androidx.compose.foundation.lazy.grid.LazyGridState, across: Int = 5): (Int) -> Unit = remember { { _: Int -> } }

/** On the TV, the poster the remote moves onto is scrolled to the top of the grid, in one move. A phone scrolls as usual. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun RowsToTop(content: @Composable () -> Unit) {
    if (LocalPhone.current) { content(); return }
    CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides TopOfGrid, content = content)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private object TopOfGrid : androidx.compose.foundation.gestures.BringIntoViewSpec {
    // The poster's top edge to the top of the grid; the grid stops by itself at its first and last rows.
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset
}

/**
 * Words on screen can be held to select and copy, on the phone (Kevin, 6 December 2026: "enable text grab in all kue apps
 * until completion then they can be disabled"). A pop-up is a window of its own, so each one is wrapped too. Not on the
 * TV: no touch there, and the remote's buttons stay as they are.
 */
@androidx.compose.runtime.Composable
fun Grab(content: @androidx.compose.runtime.Composable () -> Unit) {
    if (LocalPhone.current) androidx.compose.foundation.text.selection.SelectionContainer { content() } else content()
}


/** A person's photo, the size of a search result's poster. */
@Composable
private fun PersonPhoto(photo: String, width: Dp = 52.dp, height: Dp = 78.dp) {
    val context = LocalContext.current
    Box(Modifier.size(width = width, height = height).clip(RoundedCornerShape(6.dp)).background(Looks.faint), contentAlignment = Alignment.Center) {
        if (photo.isNotBlank()) AsyncImage(model = wikiPicture(context, photo), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else KueSettings.Icon(KueSettings.Icons.ACCOUNT, 26.dp, Soft, 1.8f)
    }
}

/**
 * A sheet over the screen, the app's page colour, with a handle at the top: pulled down, it closes (Kevin, 18 December
 * 2026: "pull down to close"). Back closes it too. On the TV the remote moves through it as through any list; an OK
 * still held from the press that opened it doesn't count.
 */
@Composable
private fun Sheet(onClose: () -> Unit, header: @Composable ColumnScope.() -> Unit, body: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val phone = LocalPhone.current
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) { Grab {
        val armed = remember { booleanArrayOf(false) }
        var pulled by remember { mutableStateOf(0f) }
        val density = androidx.compose.ui.platform.LocalDensity.current
        val far = with(density) { 110.dp.toPx() }
        Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier
                    .then(if (phone) Modifier.fillMaxWidth().fillMaxHeight(0.94f) else Modifier.fillMaxHeight(0.92f).width(720.dp))
                    .graphicsLayer { translationY = pulled }
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(Page)
                    .onPreviewKeyEvent { e ->
                        if (armed[0]) return@onPreviewKeyEvent false
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) { armed[0] = true; false } else true
                    },
            ) {
                // The top: the handle and the header. A drag down here moves the sheet; far enough, it closes.
                Column(
                    Modifier.fillMaxWidth().pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = { if (pulled >= far) onClose() else pulled = 0f },
                            onDragCancel = { pulled = 0f },
                        ) { _, by -> pulled = (pulled + by).coerceAtLeast(0f) }
                    }.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
                ) {
                    Box(Modifier.align(Alignment.CenterHorizontally).size(width = 44.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(Soft.copy(alpha = 0.6f)))
                    Spacer(Modifier.height(12.dp))
                    header()
                }
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    content = body,
                )
            }
        }
    } }
}

/** A film's cast and director: each with their photo and what they are; OK opens their sheet. */
@Composable
private fun CastSheet(title: String, people: AddOns.People, onPerson: (Credits.Person) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    val rows = remember(people) { people.cast.map { it to "Actor" } + people.directors.map { it to "Director" } }
    // Every one looked up at once, not one after another.
    val found by produceState<Map<String, Credits.Person?>>(emptyMap(), people) {
        withContext(Dispatchers.IO) {
            kotlinx.coroutines.coroutineScope {
                rows.map { (name, _) -> async { name to runCatching { Credits.findPerson(name) }.getOrNull() } }
                    .forEach { job -> val (name, p) = job.await(); value = value + (name to p) }
            }
        }
    }
    LaunchedEffect(Unit) { withFrameNanos { }; withFrameNanos { }; runCatching { first.requestFocus() } }
    Sheet(onClose, header = {
        Text("Cast and director", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(title, color = Soft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }) {
        itemsIndexed(rows, key = { _, r -> r.second + ":" + r.first }) { i, (name, role) ->
            val p = found[name]
            val looked = name in found
            FocusRow(
                name,
                {
                    when {
                        p != null -> onPerson(p)
                        looked -> kueToast(context, "Wikidata has no page for $name, so their movies can't be listed.")
                        else -> scope.launch {
                            val now = withContext(Dispatchers.IO) { runCatching { Credits.findPerson(name) }.getOrNull() }
                            if (now != null) onPerson(now) else kueToast(context, "Wikidata has no page for $name, so their movies can't be listed.")
                        }
                    }
                },
                if (i == 0) Modifier.focusRequester(first) else Modifier,
                leading = { PersonPhoto(p?.photo.orEmpty()) },
                below = role + (p?.about?.takeIf { it.isNotBlank() }?.let { " · " + it.replaceFirstChar { c -> c.uppercase() } } ?: ""),
            )
        }
    }
}

/**
 * A media server's folders, one at a time: OK on a folder opens it, Back goes up one, and from the top closes. OK on a
 * video plays it here; on a phone it can go to the TV instead, played there straight from the server.
 */
@Composable
private fun NetworkSheet(
    server: Dlna.Server,
    stack: androidx.compose.runtime.snapshots.SnapshotStateList<Pair<String, String>>,
    onPlay: (List<Dlna.Entry>, Int) -> Unit,
    onToTv: (Dlna.Entry) -> Unit,
    onClose: () -> Unit,
) {
    val phone = LocalPhone.current
    if (stack.isEmpty()) stack.add("0" to server.name)
    val here = stack.last()
    val got by produceState<Result<List<Dlna.Entry>>?>(null, server.control, here.first) {
        value = null
        value = withContext(Dispatchers.IO) { runCatching { Dlna.browse(server, here.first) } }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(got) { if (got != null) { withFrameNanos { }; withFrameNanos { }; runCatching { first.requestFocus() } } }
    var choose by remember { mutableStateOf<Dlna.Entry?>(null) }
    val entries = got?.getOrNull().orEmpty()
    val videos = entries.filter { !it.folder }
    choose?.let { v ->
        OptionsBox(v.title, listOf("Play on this phone" to { onPlay(videos, videos.indexOf(v).coerceAtLeast(0)) }, "Play on the TV" to { onToTv(v) })) { choose = null }
    }
    Sheet({ if (stack.size > 1) stack.removeAt(stack.size - 1) else onClose() }, header = {
        Text(here.second, color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (stack.size > 1) server.name + " · Back goes up a folder" else server.name, color = Soft, fontSize = 15.sp, maxLines = 1)
    }) {
        val now = got
        when {
            now == null -> item(key = "wait") { Note("Asking " + server.name + "…") }
            now.isFailure -> item(key = "fail") { Note(server.name + " didn't answer: " + (now.exceptionOrNull()?.message ?: "try again")) }
            entries.isEmpty() -> item(key = "empty") { Note("Nothing here to play.") }
            else -> itemsIndexed(entries, key = { _, e -> (if (e.folder) "f:" else "v:") + e.id }) { i, e ->
                FocusRow(
                    (if (e.folder) "▸ " else "") + e.title,
                    {
                        if (e.folder) stack.add(e.id to e.title)
                        else if (phone) choose = e
                        else onPlay(videos, videos.indexOf(e))
                    },
                    if (i == 0) Modifier.focusRequester(first) else Modifier,
                    below = if (e.folder) "Folder" else listOf(
                        if (e.minutes > 0) "${e.minutes} min" else "",
                        if (e.bytes > 0) String.format(java.util.Locale.UK, "%.1f GB", e.bytes / 1e9) else "",
                    ).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Video" },
                )
            }
        }
    }
}

/** A film's director, writers and cast from its facts, each with their photo and part; OK opens their films. */
@Composable
private fun FactsCastSheet(title: String, people: List<Pair<Credits.Person, String>>, onPerson: (Credits.Person) -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; withFrameNanos { }; runCatching { first.requestFocus() } }
    Sheet(onClose, header = {
        Text("Cast and director", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(title, color = Soft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }) {
        itemsIndexed(people, key = { _, (p, part) -> part + ":" + p.id }) { i, (p, part) ->
            FocusRow(
                p.name, { onPerson(p) },
                if (i == 0) Modifier.focusRequester(first) else Modifier,
                leading = { PersonPhoto(p.photo) },
                below = part.removeSuffix(" by").let { if (it == "Starring") "Actor" else if (it == "Directed") "Director" else "Writer" } + " · OK for their films",
            )
        }
    }
}

/**
 * Someone in films, on their own sheet: their photo, what they are, the star to keep them, and their films, each with its
 * poster and a line of what it's about. OK on a film opens its own page (Play is there), not straight to playing
 * (Kevin, 18 December 2026: "bring up movie info 1st not the play links").
 */
@Composable
private fun PersonSheet(person: Credits.Person, films: List<Film>, state: BrowseState, onClose: () -> Unit) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    val star = remember { FocusRequester() }
    val kept = remember(FavouritePeople.changes, person.id) { FavouritePeople.has(context, person.id) }
    val mine = remember(films) { films.groupBy { Credits.plain(it.name) } }
    // Their films: null while being asked, and an empty pair when Wikidata couldn't be reached.
    val lists by produceState<Pair<List<Credits.Film>, List<Credits.Film>>?>(null, person.id) {
        val began = System.currentTimeMillis()
        val got = withContext(Dispatchers.IO) { runCatching { Credits.filmsOf(person.id) } }
        Report.note("People", person.name + ": films from Wikidata in " + (System.currentTimeMillis() - began) + " ms" + (got.exceptionOrNull()?.let { " (failed: " + it.message + ")" } ?: ""))
        val films = got.getOrNull() ?: (emptyList<Credits.Film>() to emptyList())
        value = films
        // Their kinds after, so the films show first; the kind buttons come once they are known.
        if (films.first.isEmpty() && films.second.isEmpty()) return@produceState
        val kinds = withContext(Dispatchers.IO) { runCatching { Credits.withGenres(person.id, films) } }
        Report.note("People", person.name + ": kinds " + (kinds.exceptionOrNull()?.let { "failed: " + it.message } ?: "in " + (System.currentTimeMillis() - began) + " ms"))
        kinds.getOrNull()?.let { value = it }
    }
    var failed by remember(person.id) { mutableStateOf(false) }
    // The kind of film picked, so their serious films can be had apart from their comedies (Kevin, 20 December 2026).
    var kind by remember(person.id) { mutableStateOf<String?>(null) }
    // The remote is put on the first film once, when they arrive; their kinds coming after don't move it.
    var placed by remember(person.id) { mutableStateOf(false) }
    LaunchedEffect(lists) {
        withFrameNanos { }
        withFrameNanos { }
        val l = lists
        if (l != null && !placed) {
            placed = true
            runCatching { if (l.first.isNotEmpty() || l.second.isNotEmpty()) first.requestFocus() else star.requestFocus() }
        }
        failed = l != null && l.first.isEmpty() && l.second.isEmpty()
    }
    Sheet(onClose, header = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PersonPhoto(person.photo, 84.dp, 112.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(person.name, color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (person.about.isNotBlank()) androidx.compose.material3.Text(person.about.replaceFirstChar { it.uppercase() }, color = Soft, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroButton(KueSettings.Icons.STAR, if (kept) "Favourite" else "Add as favourite", {
                        val now = FavouritePeople.toggle(context, person)
                        kueToast(context, if (now) person.name + " is in your people, at the top of Search." else person.name + " taken out of your people.", long = false)
                    }, Modifier.focusRequester(star), main = kept, filled = kept)
                    HeroButton(KueSettings.Icons.CROSS, "Close", onClose)
                }
            }
        }
    }) {
        val l = lists
        when {
            l == null -> item(key = "wait") { Note("Finding " + person.name + "'s movies…") }
            failed -> item(key = "none") { Note("No movies listed for " + person.name + ", or Wikidata couldn't be reached. Try again in a minute.") }
            else -> {
                val kinds = Credits.kindsIn((l.first + l.second).distinctBy { it.imdb }.map { it.genres })
                if (kinds.isNotEmpty()) item(key = "kinds") { KindChips(kinds, kind) { kind = it } }
                val acted = l.first.filter { Credits.fitsKind(it.genres, kind) }
                val made = l.second.filter { Credits.fitsKind(it.genres, kind) }
                if (acted.isEmpty() && made.isEmpty()) item(key = "nokind") { Note("None of " + person.name + "'s movies are listed as " + kind.orEmpty().lowercase() + ".") }
                for ((heading, list) in listOf("Films" to acted, "Directed" to made)) {
                if (list.isEmpty()) continue
                item(key = "h:$heading") { Box(Modifier.padding(top = 8.dp)) { Heading(heading + " · " + list.size) } }
                itemsIndexed(list, key = { _, c -> heading + ":" + c.imdb }) { i, c ->
                    val ours = mine[Credits.plain(c.title)]?.firstOrNull()
                    val year = c.year?.let { " ($it)" } ?: ""
                    val meta by produceState<CatItem?>(null, c.imdb) { value = withContext(Dispatchers.IO) { runCatching { AddOns.meta("movie", c.imdb) }.getOrNull() } }
                    val plot = meta?.about?.plot.orEmpty().trim().let { if (it.length > 110) it.take(110).substringBeforeLast(' ') + "…" else it }
                    FocusRow(
                        c.title + year,
                        {
                            if (ours != null) openFromSheet(state, ours, null)
                            else openFromSheet(state, null, meta ?: CatItem(c.imdb, "movie", c.title, "", About(year = c.year?.toString().orEmpty())))
                        },
                        if (heading == "Films" && i == 0 || heading == "Directed" && i == 0 && acted.isEmpty()) Modifier.focusRequester(first) else Modifier,
                        // Its poster straight away by its IMDb number, the same picture store the add-ons use (Kevin, 20
                        // December 2026: none of James Cameron's films had a picture).
                        leading = { SearchPoster(meta?.poster?.takeIf { it.isNotBlank() } ?: ours?.poster?.takeIf { it.isNotBlank() } ?: imdbPoster(c.imdb), c.title, "movie") },
                        below = listOf(c.genres.take(3).joinToString(", "), if (ours != null) "In your movies" else "", plot).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "From the add-ons" },
                    )
                }
                }
            }
        }
    }
}

/**
 * The kinds of a person's films or series to pick from, in a row: All, then each kind with how many it has. OK on one
 * shows only those; OK on All shows them all again.
 */
@Composable
private fun KindChips(kinds: List<Pair<String, Int>>, picked: String?, onPick: (String?) -> Unit) {
    androidx.compose.foundation.lazy.LazyRow(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "all") { KindChip("All", picked == null) { onPick(null) } }
        items(kinds, key = { it.first }) { (k, n) -> KindChip("$k · $n", picked == k) { onPick(if (picked == k) null else k) } }
    }
}


/**
 * Settings rows: make KueTV the TV's home screen, or give the TV's own back. [tv] is "127.0.0.1" on the TV itself;
 * null on the phone, which finds the TV with KueTV on the same Wi-Fi first.
 */
@Composable
private fun TvHomeRows(context: android.content.Context, tv: String?) {
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(tv != null && (TvHome.isOn(context) || TvHome.switchedOff(context))) }
    var busy by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf("") }
    fun go(want: Boolean) {
        if (busy.isNotEmpty()) return
        busy = if (want) "Making KueTV the home screen…" else "Giving back the TV's home screen…"
        outcome = ""
        scope.launch {
            outcome = withContext(Dispatchers.IO) {
                val address = tv ?: PhoneSetup.localAddress()?.let { TvRemote.findTv(context, it) }
                if (address == null) "No TV found. Open KueTV on the TV, phone and TV on the same Wi-Fi, then try again."
                else TvHome.set(context, address, want) { step -> scope.launch { busy = step } }
            }
            busy = ""
            if (tv != null) on = TvHome.isOn(context) || TvHome.switchedOff(context) else if (outcome.startsWith("Done")) on = want
        }
    }
    FocusRow(
        busy.ifEmpty { if (on) "Give back the TV's own home screen" else "Make KueTV the TV's home screen" },
        { go(!on) },
        look = Look.OTHER,
        below = if (on) "KueTV is the TV's home screen. OK puts the TV's own back. Do that before ever removing KueTV."
        else "The TV opens KueTV whenever it comes on, and on Home. Needs USB debugging on, as Switch on does. The TV's own home screen can be put back here.",
    )
    if (outcome.isNotEmpty()) Note(outcome)
}


/** A series' cast, with TVmaze's photos and who they play; OK opens their other series. */
@Composable
private fun SeriesCastSheet(title: String, cast: List<Credits.Role>, onPerson: (Credits.Role) -> Unit, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; withFrameNanos { }; runCatching { first.requestFocus() } }
    Sheet(onClose, header = {
        Text("Cast", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(title, color = Soft, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }) {
        itemsIndexed(cast, key = { _, r -> r.personId }) { i, r ->
            FocusRow(
                r.person,
                { onPerson(r) },
                if (i == 0) Modifier.focusRequester(first) else Modifier,
                leading = { PersonPhoto(r.photo) },
                below = (if (r.character.isBlank()) "" else "As " + r.character + " · ") + "OK for their other series",
            )
        }
    }
}

/** Someone in a series: their photo and their other series, each with its poster; OK opens that series' page. */
@Composable
private fun SeriesPersonSheet(who: Credits.Role, show: Show, shows: List<Show>, state: BrowseState, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    val list by produceState<List<Credits.Series>?>(null, who.personId) {
        value = withContext(Dispatchers.IO) { runCatching { Credits.seriesOf(who.personId) }.getOrDefault(emptyList()) }
            .filter { Credits.plain(it.name) != Credits.plain(show.name) }
    }
    val mine = remember(shows) { shows.groupBy { Credits.plain(it.name) } }
    // The kind of series picked (Kevin, 20 December 2026: see a person's work by kind).
    var kind by remember(who.personId) { mutableStateOf<String?>(null) }
    LaunchedEffect(list) { withFrameNanos { }; withFrameNanos { }; runCatching { first.requestFocus() } }
    Sheet(onClose, header = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PersonPhoto(who.photo, 84.dp, 112.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(who.person, color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (who.character.isNotBlank()) Text("As " + who.character + " in " + show.name, color = Soft, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                HeroButton(KueSettings.Icons.CROSS, "Close", onClose)
            }
        }
    }) {
        val l = list
        when {
            l == null -> item(key = "wait") { Note("Finding " + who.person + "'s other series…") }
            l.isEmpty() -> item(key = "none") { Note("No other series of " + who.person + "'s are listed.") }
            else -> {
                val kinds = Credits.kindsIn(l.map { it.genres })
                if (kinds.isNotEmpty()) item(key = "kinds") { KindChips(kinds, kind) { kind = it } }
                val shown = l.filter { Credits.fitsKind(it.genres, kind) }
                if (shown.isEmpty()) item(key = "nokind") { Note("None of " + who.person + "'s other series are listed as " + kind.orEmpty().lowercase() + ".") }
                else item(key = "h") { Box(Modifier.padding(top = 8.dp)) { Heading("Series · " + shown.size) } }
                itemsIndexed(shown, key = { _, s -> s.name + s.year }) { i, s ->
                    val ours = mine[Credits.plain(s.name)]?.firstOrNull()
                    FocusRow(
                        s.name + (s.year?.let { " ($it)" } ?: ""),
                        {
                            when {
                                ours != null -> { onClose(); state.openShow = ours }
                                s.imdb.startsWith("tt") -> { onClose(); state.openShow = Show(Catalogue.PREFIX + s.imdb, s.name, s.poster, "") }
                                else -> Unit
                            }
                        },
                        if (i == 0) Modifier.focusRequester(first) else Modifier,
                        leading = { SearchPoster(s.poster.replace("http://", "https://").ifBlank { if (s.imdb.startsWith("tt")) imdbPoster(s.imdb) else "" }, s.name, "series") },
                        below = listOf(
                            s.genres.take(3).joinToString(", "),
                            when {
                                ours != null -> "In your series"
                                s.imdb.startsWith("tt") -> "From the add-ons"
                                else -> "Not in the lists KueTV can play from"
                            },
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                    )
                }
            }
        }
    }
}


/** A film's or series' poster by its IMDb number, from the picture store the add-ons use. */
internal fun imdbPoster(imdb: String): String = "https://images.metahub.space/poster/small/$imdb/img"

/** Two years, as the lists write them ("2000", "1996–", "2002-2024"), within two of each other. False when either is missing. */
internal fun closeYears(a: String, b: String): Boolean {
    val x = Regex("\\d{4}").find(a)?.value?.toIntOrNull() ?: return false
    val y = Regex("\\d{4}").find(b)?.value?.toIntOrNull() ?: return false
    return kotlin.math.abs(x - y) <= 2
}
