// v2026.12.31
package art.kquinn.kuetv

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Rational
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.ui.PlayerView
import art.kquinn.kuetv.TrText as Text
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One version of a channel: its quality as the user reads it ("FHD") and its address. */
data class Stream(
    val label: String,
    val url: String,
    /** Sent with every request for it, when the place it plays from asks for them. */
    val headers: Map<String, String> = emptyMap(),
    /** English subtitles kept in a file of their own, for a stream that may carry none. */
    val subtitle: String? = null,
    /** What its add-on says about it (how sharp, the sound, the size…), for the Streams list. */
    val info: StreamInfo? = null,
    /** Whose version of a channel it is ("IRE", "UK"), for one that comes in more than one country's. */
    val place: String = "",
    /** For a version from another country than the channel starts on: its own guide and catch-up. */
    val elsewhere: Elsewhere? = null,
    /** For the report: how the provider lists it, by name and list. */
    val from: String = "",
) {
    /** Said for it: "IRE HD". */
    val said: String
        get() = if (place.isEmpty()) label else "$place $label"
}

/** Another country's version of a channel has its own programmes: what is on it, and the one on now from its start. */
class Elsewhere(val guide: (suspend () -> List<Programme>)?, val fromStart: ((Programme) -> Playable)?)

/** How an episode's name ends ("Show · S1 E2"), to tell it from a film. */
private val EPISODE = Regex("""· S\d+ E\d+""")

/** The last thing tried for a film when add-ons are in use: the copy the provider itself lists. */
const val PROVIDER_COPY = "Your provider's copy"

/** A film that hasn't started after this long on one stream moves to the next. A torrent is given longer. */
private const val SLOW_START_MS = 25_000L
private const val SLOW_TORRENT_MS = 80_000L

/** Sends the player's reading to the torrent engine for a torrent's address, and to the internet for any other. */
@OptIn(UnstableApi::class)
private class Either(private val web: DataSource, private val torrent: DataSource, private val shift: DataSource) :
    DataSource {
    private var using: DataSource = web

    override fun addTransferListener(transferListener: TransferListener) {
        web.addTransferListener(transferListener)
        torrent.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        // A torrent, the copy kept for pause and rewind, or the internet.
        using =
            when (dataSpec.uri.scheme) {
                "magnet" -> torrent
                "shift" -> shift
                else -> web
            }
        return using.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = using.read(buffer, offset, length)

    override fun getUri(): Uri? = using.uri

    override fun getResponseHeaders(): Map<String, List<String>> = using.responseHeaders

    override fun close() = using.close()
}

/**
 * One thing the player can show: a channel or a film. A channel the provider lists in several versions carries them in
 * [streams], best picture first, and starts on [startStream].
 */
data class Playable(
    val name: String,
    val url: String,
    val streams: List<Stream> = emptyList(),
    val startStream: Int = 0,
    /** Sent with every request for it; a recording in Google Drive needs its pass. */
    val headers: Map<String, String> = emptyMap(),
    /** For a live channel: asks the provider what is on it, for the now-and-next lines in the name box. */
    val guide: (suspend () -> List<Programme>)? = null,
    /**
     * For a film or episode when the user has add-ons: asks them where it can be played from. The player asks when it
     * gets to this item, tries what comes back in order, and keeps [url] for last.
     */
    val find: (suspend () -> Search)? = null,
    /** For a live channel the provider keeps for catch-up: the programme on now, played from its start. */
    val fromStart: ((Programme) -> Playable)? = null,
    /**
     * For a film or episode: its picture (empty if it has none). Set only on those, which go on Home's "Carry on
     * watching".
     */
    val poster: String? = null,
    /**
     * For catch-up: what plays once this has finished, the next programme on the channel; null when there is none yet.
     */
    val then: (suspend () -> Playable?)? = null,
    /** For catch-up: when it first went out, so the player can say what time it was on air at each moment. */
    val airedFromMs: Long? = null,
    /**
     * For a live channel or catch-up: the name of the list the channel is in ("UK | Sports"), for the sound to suit it.
     */
    val kind: String = "",
) {
    /**
     * What it is known by when its place is kept: its address, or, with no address of its own (add-on only), its name.
     */
    val key: String
        get() = url.ifEmpty { NO_ADDRESS + name }

    companion object {
        const val NO_ADDRESS = "kue:"
    }
}

/** One button along the bottom of the live name box. */
private class Control(
    /** Said under the button. */
    val label: String,
    val icon: Icon,
    /** -1 or 1 for the buttons that wind back or on; holding one down winds faster. */
    val seek: Int = 0,
    /** Written inside the button, for the picture's quality. */
    val badge: String = "",
    /** How things stand for this button, written just above it: "Paused", "No subtitles on this channel". */
    val status: String = "",
    /** What the button is, whatever it says at the time, so the remote stays on it as others come and go. */
    val id: String = label,
    val act: () -> Unit,
)

/** The pictures drawn on the player's buttons. */
private enum class Icon {
    BACK,
    PLAY,
    PAUSE,
    ON,
    FROM_START,
    RECORD,
    STOP,
    PICTURE,
    SUBS_ON,
    SUBS_OFF,
    OPTIONS,
    LIST,
    MULTI,
    PREVIOUS,
    LIVE,
    SAID,
}

/** How much one key-repeat of a held wind button adds: faster the longer it is held. Public for the tests. */
fun windSpeed(repeats: Int): Int =
    when {
        repeats < 15 -> 1
        repeats < 35 -> 2
        repeats < 70 -> 4
        else -> 8
    }

/** "2 min 30 s", "45 s". */
fun windWords(ms: Long): String {
    val sec = abs(ms) / 1000
    return if (sec < 60) "$sec s"
    else (sec / 60).toString() + " min" + if (sec % 60 == 0L) "" else " " + sec % 60 + " s"
}

/** Recording needs this much room to start. */
private const val ROOM_TO_RECORD = 500L * 1024 * 1024

/** Sits between the player and the internet and shows [recorder] everything the player is sent. */
@OptIn(UnstableApi::class)
private class Tap(private val upstream: DataSource, private val recorder: Recorder) : DataSource {
    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        recorder.newConnection()
        return upstream.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val count = upstream.read(buffer, offset, length)
        if (count > 0) recorder.take(buffer, offset, count)
        return count
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()
}

/** Notes the provider's own count of its screens in use, for the report. */
private fun askScreens(where: String) {
    val account = SharedMini.account ?: return
    Thread {
        val sub = runCatching { Provider.subscription(account) }.getOrNull()
        Report.note(
            where,
            "provider says: " +
                (sub?.let { "screens allowed " + (it.screens ?: "?") + ", in use now " + (it.inUse ?: "?") }
                    ?: "couldn't ask"),
        )
    }
        .start()
}

private const val MAX_TRIES = 6

/** How far back "What was that?" goes. */
private const val SAID_BACK_MS = 12_000L

/** The words stay this long after getting back to where it was. */
private const val SAID_AFTER_MS = 4_000L

/** A picture that stays stopped this long moves down to the next version. */
private const val LONG_STOP_MS = 12_000L
// A live channel playing its picture with no sound for this long is left for the next version, or its own app.
private const val NO_SOUND_MS = 10_000L

/** A live picture with no new frame for this long, while playing and not loading, has frozen. */
private const val FROZEN_MS = 8_000L

/**
 * A place in a recording not found: this much has come in, looked at this often, with nothing for the place. The next
 * look is this much earlier, this many times.
 */
private const val LOST_BYTES = 20 * 1_048_576
private const val LOST_MS = 5_000L
private const val LOST_BACK_MS = 20_000L
private const val LOST_TRIES = 3

/** A recording that hasn't started by now is looked into: they start in two or three seconds. */
private const val NOT_STARTED_MS = 8_000L

/** A channel or stream changed again within this long waits this long, in case it is only being passed. */
private const val QUICK_MS = 900L
private const val SETTLE_MS = 450L

/** The longest a new connection waits for the last one to end. */
private const val HANG_UP_MS = 1_500L

/** This many short stops inside [STOPS_WINDOW_MS] also moves down. */
private const val STOPS_TO_MOVE = 3
/** Broken pictures in this many of the last 60 seconds also moves down. */
private const val BROKEN_SECONDS = 8
private const val STOPS_WINDOW_MS = 90_000L

/** How long a channel stays on the version it last played well on, before the best is tried again. */
private const val SETTLED_MS = 30 * 60_000L

/** The version each channel last played on, and when; kept only while the app is open. */
private object Settled {
    private val last = HashMap<String, Pair<Int, Long>>()

    fun startFor(item: Playable, count: Int = item.streams.size): Int {
        val kept = last[item.key] ?: return item.startStream
        return if (System.currentTimeMillis() - kept.second < SETTLED_MS && kept.first in 0 until count) kept.first
        else item.startStream
    }

    fun played(item: Playable, stream: Int, count: Int) {
        if (count > 1) last[item.key] = stream to System.currentTimeMillis()
    }
}

/**
 * The full-screen player.
 *
 * Live: ▲ / CH+ is the next channel, ▼ / CH− the one before, OK shows the channel's name, Back closes. On a phone:
 * swipe up for the next channel, down for the one before, tap for the name. A film or an episode: the player's own bar
 * handles play, pause and skipping; Back closes. When an episode ends, the next one in the list starts.
 *
 * English audio and English subtitles are chosen whenever the stream carries them. When a stream drops, the player
 * reconnects by itself and says so; after [MAX_TRIES] failures in a row it says the stream isn't playing instead of
 * leaving a black screen.
 *
 * A channel with several versions starts on its best that is not 4K. If the picture stays stopped for [LONG_STOP_MS],
 * or stops [STOPS_TO_MOVE] times in [STOPS_WINDOW_MS], it moves down one version and says so. If a version won't play
 * at all, the next is tried. It never moves back up by itself, because each move interrupts the picture. ◀ is a better
 * version, ▶ a lighter one; on a phone, swipe sideways.
 *
 * A film or episode with add-ons in use: the add-ons are asked where it can be played from, and what they give is tried
 * in order, best first, with the provider's own copy last. One that won't start is left for the next, and the screen
 * says so. Once one has started playing it is kept: a drop part way through reconnects to the same one, at the same
 * place.
 *
 * Live: the ≡ (menu) button starts recording the channel and ends it; on a phone, a button in the name box does.
 * Changing channel or closing the player also ends it. The recording is a copy of what the player is being sent, so it
 * uses no second connection to the provider.
 */
@OptIn(UnstableApi::class, ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(
    firstItems: List<Playable>,
    startIndex: Int,
    live: Boolean,
    onClose: () -> Unit,
    /** Plays the programme on now from its start, through catch-up, in place of the live channel. */
    onFromStart: ((Playable) -> Unit)? = null,
    /** Live: opens Multiview on these channels, starting with the one playing. */
    onMultiview: ((List<Playable>, Int) -> Unit)? = null,
    /** Live: other lists of channels to pick from in the list over the picture (Favourites, Recently watched, All). */
    lists: List<Pair<String, () -> List<Playable>>> = emptyList(),
    /** Plays these with VLC instead, from this one. */
    onVlc: ((List<Playable>, Int) -> Unit)? = null,
    /** Live: ◀ leaves full screen for the Live TV list, on this channel. */
    onChannels: ((Playable) -> Unit)? = null,
) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    // The small TV stops at once: one picture at a time.
    remember { SharedMini.stop() }
    // What is to be played: those given, and for catch-up, each next programme added as the one before it ends.
    val items = remember { mutableStateListOf<Playable>().apply { addAll(firstItems) } }
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))) }
    var stream by remember { mutableIntStateOf(items.getOrNull(index)?.let { Settled.startFor(it) } ?: 0) }
    var note by remember { mutableStateOf<String?>(null) }
    // Why the version was changed for the user, shown with the channel's name for a few seconds.
    var moved by remember { mutableStateOf<String?>(null) }
    var stopped by remember { mutableStateOf(false) }
    // A film or episode none of whose streams would play: said briefly, then back to where it was chosen.
    var givenUp by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(givenUp) {
        val said = givenUp ?: return@LaunchedEffect
        delay(2500)
        Toast.makeText(context, said, Toast.LENGTH_LONG).show()
        onClose()
    }
    val stops = remember { ArrayList<Long>() }
    val hasPlayed = remember { booleanArrayOf(false) }
    // What the add-ons gave for each film or episode asked about so far, with the provider's copy at the end.
    val found = remember { HashMap<Int, List<Stream>>() }
    val streamsAt: (Int) -> List<Stream> = { i -> found[i] ?: items.getOrNull(i)?.streams.orEmpty() }
    // True once this stream has shown a picture. Until then a failure means "try the next", after it "reconnect".
    val started = remember { booleanArrayOf(false) }
    // Streams whose separate subtitle file has been left off, because they wouldn't play with it.
    val withoutSubtitles = remember { HashSet<String>() }
    // A film or episode playing from the provider's copy alone: a subtitle file from the subtitle add-ons, once asked.
    val addOnSubtitles = remember { HashMap<Int, String?>() }
    var reload by remember { mutableIntStateOf(0) }
    // Whether a torrent has been played in this sitting: only then is there a torrent to stop or tidy away.
    val usedTorrent = remember { booleanArrayOf(false) }
    // Films and episodes already carried on from where they were left, so a change of stream doesn't do it twice over.
    val carriedOn = remember { HashSet<Int>() }
    val nextStream: (List<Stream>, Int) -> String = { all, next ->
        if (all[next].label == PROVIDER_COPY) "That stream isn't playing. Trying your provider's copy."
        else "That stream isn't playing. Trying the next one (" + (next + 1) + " of " + all.size + ")."
    }
    var showName by remember { mutableIntStateOf(0) }
    var tries by remember { mutableIntStateOf(0) }
    var retryTick by remember { mutableIntStateOf(0) }

    var recording by remember { mutableStateOf(false) }
    // The next episode (or programme), counting down to start: its place in the list, or -1 with none waiting.
    var upNext by remember { mutableIntStateOf(-1) }
    // Skip intro and Skip recap: the episode's parts to skip, and the one playing now.
    var skipParts by remember { mutableStateOf<List<SkipTimes.Part>>(emptyList()) }
    var skipNow by remember { mutableStateOf<SkipTimes.Part?>(null) }
    // Carrying on from where it was left: for a few seconds, a button to start from the beginning instead.
    var offerStart by remember { mutableStateOf(false) }
    LaunchedEffect(offerStart) {
        if (offerStart) {
            delay(12_000)
            offerStart = false
        }
    }
    // A film or episode left part way through: asked first, with the picture held at the place. The place in minutes,
    // or null.
    var resumeAsk by remember { mutableStateOf<Long?>(null) }
    // Where a button was last pressed before it played on alone, offered with the rest; and the way back to it.
    var nod by remember { mutableStateOf<Nod.Spot?>(null) }
    var nodTo by remember { mutableStateOf<Nod.Spot?>(null) }
    var resumeRow by remember { mutableIntStateOf(0) }
    var upNextIn by remember { mutableIntStateOf(0) }
    // The Options panel: the sound, the picture's shape and the sound sync. Which row the remote is on.
    var options by remember { mutableStateOf(false) }
    // The Streams list: each stream of a film with its details, to pick one.
    var streamsOpen by remember { mutableStateOf(false) }
    var streamsPick by remember { mutableIntStateOf(0) }
    var optionRow by remember { mutableIntStateOf(0) }
    var sounds by remember { mutableStateOf<List<SoundChoice>>(emptyList()) }
    var shape by remember { mutableIntStateOf(PictureShape.saved(context)) }
    var syncMs by remember { mutableIntStateOf(0) }
    // Subtitles moved sooner or later, kept for each channel and film.
    var subSyncMs by remember { mutableIntStateOf(0) }
    // The picture to suit what's on, as the sound is: picked by itself, or chosen in Options for this one.
    var pictureAuto by remember { mutableStateOf(PictureProfile.auto(context)) }
    var pictureChosen by remember { mutableStateOf<SoundStyle?>(null) }
    // Volume boost, as last chosen; the picture's details as the stream gives them; a film's speed.
    var boost by remember {
        VolumeBoost.load(context)
        mutableIntStateOf(VolumeBoost.get(context))
    }
    // The sound to suit what's on: picked by itself (Settings › Sound and picture), or chosen in Options for this one.
    var styleAuto by remember { mutableStateOf(SoundProfile.auto(context)) }
    var styleChosen by remember { mutableStateOf<SoundStyle?>(null) }
    var stylePicked by remember { mutableStateOf(SoundStyle.NORMAL) }
    var pictureNow by remember { mutableStateOf("not known yet") }
    var speed by remember { mutableFloatStateOf(1f) }
    // Live: the list of channels over the picture (◀ opens it), and the row the remote is on in it.
    var channelList by remember { mutableStateOf(false) }
    var listPick by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    // Which list the list over the picture shows: -1 the one playing from, or one of [lists].
    var shownList by remember { mutableIntStateOf(-1) }
    val shownItems: List<Playable> =
        if (shownList < 0) items
        else remember(shownList) { runCatching { lists[shownList].second() }.getOrDefault(emptyList()) }
    // Above the channels, a row for each list to switch to.
    val headerRows = if (lists.isEmpty()) 0 else lists.size + 1
    // A channel number being typed on the remote's number keys; it is gone to a moment after the last key.
    var typed by remember { mutableStateOf("") }
    // Live: the channel watched before this one, for 0 (or the Last channel button) to go back to.
    var previous by remember { mutableIntStateOf(-1) }
    // Sound only: the picture turned off, the sound kept (for a match's commentary, say).
    var soundOnly by remember { mutableStateOf(false) }
    // The control buttons in the name box: brought up by OK on a TV (◀ ▶ then move along them), always there on a
    // phone.
    var controls by remember { mutableStateOf(false) }
    // The button the remote is on, by its id, and where along the row it last was.
    var picked by remember { mutableStateOf("") }
    val pickedAt = remember { intArrayOf(0) }
    // When the remote last moved along the buttons, or changed channel, with its arrow held down.
    val steppedAt = remember { longArrayOf(0L) }
    var paused by remember { mutableStateOf(false) }
    TellsThePhone(items.getOrNull(index)?.name.orEmpty(), live, paused)
    // A wind button held down: how far it has wound so far (back is negative), and how fast.
    var held by remember { mutableLongStateOf(0L) }
    // The channel and version the box was last brought up for.
    val shownFor = remember { intArrayOf(-1, -1) }
    var heldSpeed by remember { mutableIntStateOf(1) }
    val heldKey = remember { arrayOfNulls<Key>(1) }
    // When a channel, or a version of it, was last asked for; and since when a live one has been stopped to catch up.
    val openedAt = remember { longArrayOf(-QUICK_MS) }
    val stoppedAt = remember { longArrayOf(0L) }
    val windScope = rememberCoroutineScope()
    // Paused at some point since this channel started, so the picture is behind live.
    var behind by remember { mutableStateOf(false) }
    // Pause and rewind: the copy of this channel being kept on the device, if it is playing through one.
    val shiftWanted = remember { Choices.timeShift(context) }
    val shiftHolder = remember { arrayOfNulls<ShiftBuffer>(1) }
    val shiftUrl = remember { arrayOfNulls<String>(1) }
    var shifting by remember { mutableStateOf(false) }
    // When the place the player was last started at in the copy arrived from the provider.
    var shiftBase by remember { mutableLongStateOf(0L) }
    var tick by remember { mutableIntStateOf(0) }
    val main = remember { Handler(Looper.getMainLooper()) }
    /** Says [text] on screen for a few seconds, with the channel's name. */
    val say: (String) -> Unit = { text ->
        moved = text
        showName += 1
    }
    /** Ends the recording, if there is one. The file stays in Recordings and goes to Drive from there. */
    val recorderHolder = remember { arrayOfNulls<Recorder>(1) }
    val finishRecording: () -> Boolean = {
        val was = recording
        val made = recorderHolder[0]?.stop()
        if (was)
            Report.note(
                "Recording",
                "ended: " + (made?.let { it.name + ", " + it.length() / (1024 * 1024) + " MB" } ?: "no file"),
            )
        Recordings.recordingNow = null
        recording = false
        if (was) Recordings.changed()
        was
    }
    val recorder = remember {
        // A problem writing the file arrives from the player's own thread; the screen is told on the main one.
        Recorder(
                onProblem = { why ->
                    main.post {
                        finishRecording()
                        say(why)
                    }
                }
            )
            .also { recorderHolder[0] = it }
    }
    // Through the DNS server chosen in Settings, when there is one.
    val http = remember { KueDns.playerHttp() }
    val subs = remember { PlayerSubtitles(context, live) }
    // What is held in hand of what is playing.
    val hand = remember { DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE) }
    // When a place in a film or recording began to be looked for, for the report; 0 with none.
    val soughtAt = remember { longArrayOf(0L) }
    val player = remember {
        val load =
            DefaultLoadControl.Builder()
                .setAllocator(hand)
                // Holds more picture in hand than the default before and during play, to ride out short stalls, and
                // never more than this device has room for.
                .setBufferDurationsMs(20_000, 60_000, 2_500, 6_000)
                .setTargetBufferBytes(InHand.most(context))
                .build()
        ExoPlayer.Builder(context, SyncedRenderers(context))
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                        DataSource.Factory {
                            Either(
                                Tap(DefaultDataSource.Factory(context, http).createDataSource(), recorder),
                                TorrentSource(context.applicationContext),
                                ShiftSource(),
                            )
                        },
                        InHand.extractors(),
                    )
                    .setDrmSessionManagerProvider(Drm.provider(http))
                    .setSubtitleParserFactory(subs.parsers)
            )
            .setLoadControl(load)
            .build()
            .apply {
                trackSelectionParameters =
                    trackSelectionParameters
                        .buildUpon()
                        .setPreferredAudioLanguage(SoundLanguage.get(context))
                        .apply(subs::choose)
                        // The most detail chosen in Settings; and with stereo only, two-channel sound when the stream
                        // has it.
                        .apply {
                            PictureQuality.size(PictureQuality.get(context)).let { (w, h) -> setMaxVideoSize(w, h) }
                        }
                        .setMaxAudioChannelCount(if (Sound.stereoOnly(context)) 2 else Int.MAX_VALUE)
                        .build()
                // The picture's path for Picture to suit, set before anything is opened (it can't be set up later).
                PictureProfile.setUp(context, this)
                playWhenReady = true
            }
    }

    // The same place again, for a film or recording; a live channel at live.
    val reopen: () -> Unit = {
        if (live) reload += 1
        else {
            player.stop()
            player.prepare()
        }
    }
    /** Notes how far into a film the player has got, so it can carry on from there next time. */
    val keepPlace: () -> Unit = {
        val item = items.getOrNull(index)
        if (!live && item != null && started[0] && player.duration > 0)
            Positions.keep(context, item.key, player.currentPosition, player.duration, item.name, item.poster)
    }
    /** Another channel, film or episode: start it on the version it should start on. */
    val go: (Int) -> Unit = { next ->
        keepPlace()
        val wasRecording = finishRecording()
        upNext = -1
        channelList = false
        if (live && next != index) previous = index
        // A speed picked for one film or episode doesn't carry on to the next.
        if (speed != 1f) {
            speed = 1f
            player.setPlaybackSpeed(1f)
        }
        // A sound picked for the last one doesn't carry over: the next starts on its own first choice.
        player.trackSelectionParameters =
            player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO).build()
        index = next
        stream = items.getOrNull(next)?.let { Settled.startFor(it) } ?: 0
        controls = false
        tries = 0
        note = null
        moved = if (wasRecording) "Recording saved." else null
    }
    val toggleRecording: () -> Unit = {
        val item = items.getOrNull(index) ?: Playable("", "")
        val url = item.streams.getOrNull(stream)?.url ?: item.url
        when {
            url.isEmpty() -> Unit
            recording -> {
                finishRecording()
                say("Recording saved.")
            }
            // Only a stream that arrives as one unbroken run can be copied as it plays.
            url.substringBefore('?').let {
                it.endsWith(".m3u8", ignoreCase = true) || it.endsWith(".mpd", ignoreCase = true)
            } || Drm.of(url) != null -> say("This channel can't be recorded.")
            Recordings.folder(context).usableSpace < ROOM_TO_RECORD -> say("Not enough storage here to record.")
            else ->
                try {
                    val file = Recordings.newFile(context, item.name)
                    recorder.start(file)
                    Recordings.recordingNow = file
                    recording = true
                    Report.note("Recording", "started: " + item.name)
                    say(
                        if (phone) "Recording. Tap the picture, then Stop, to finish."
                        else "Recording. Press ≡ again to finish."
                    )
                } catch (e: IOException) {
                    say("Couldn't start recording.")
                }
        }
    }
    /** Another version of the same channel. [why] is said on screen; null when the user chose it. */
    val change: (Int, String?) -> Unit = { next, why ->
        if (why != null) Report.note("Player", items.getOrNull(index)?.name.orEmpty() + ": " + why)
        moved = why
        note = null
        stream = next
    }

    // A channel that won't play well here, whose own app can't be sent to it: offered, not opened by itself, as the
    // channel has to be picked there.
    var appOffer by remember { mutableStateOf<TvAppList.TvApp?>(null) }
    val offered = remember { HashSet<String>() }
    LaunchedEffect(index) { appOffer = null }

    // Channels already handed to their own app in this sitting: once each, so coming Back doesn't send it off again.
    val sentToApp = remember { HashSet<String>() }
    // True from handing a channel to the aerial or its own app until KueTV is on screen again: nothing here starts
    // playing by itself meanwhile, or its sound would play over the aerial's.
    val handedOff = remember { booleanArrayOf(false) }
    // Stops KueTV's picture and sound entirely, and the pause-and-rewind copy, so the TV's decoder and the
    // provider's one screen are free for whatever plays instead.
    val letGo: () -> Unit = {
        handedOff[0] = true
        player.stop()
        shiftHolder[0]?.close()
        shiftHolder[0] = null
    }
    // Whether this TV has an aerial tuner to hand a channel to.
    val aerialHere = remember { !phone && Aerial.available(context) }
    /**
     * The last version of a live channel won't do: the channel's own app plays it instead when it is on the TV. True
     * when it was handed over.
     */
    val toOwnApp: (String) -> Boolean = handOff@{ why ->
        val name = items.getOrNull(index)?.name ?: return@handOff false
        if (name in sentToApp) return@handOff false
        // The order once every version here has been tried (the provider's, then the add-ons' free ones): the channel's
        // own app first, and the aerial only as the last resort.
        val ch =
            LiveInApps.forChannel(name)?.takeIf { c ->
                runCatching { context.packageManager.getPackageInfo(c.pkg, 0) }.isSuccess
            }
        if (ch != null) {
            sentToApp += name
            Report.note("Player", "$name: $why Opening it in ${ch.app}.")
            letGo()
            moved = "$why Opening it in ${ch.app}."
            note = "Playing in ${ch.app}. Pick another channel, or press Play to try here again."
            LiveInApps.open(context, ch)
            return@handOff true
        }
        // No link straight to the channel (iPlayer, 5, U…): its app is offered when it is on this device.
        val app = CatchUpApps.appFor(name)
        if (app != null && offered.add(name)) {
            val at = index
            windScope.launch {
                val here =
                    withContext(Dispatchers.IO) {
                        CatchUpApps.installed(context, app)
                    } != null
                Report.note(
                    "Player",
                    "$name: $why " + if (here) "Offering ${app.title}." else "${app.title} isn't on this device.",
                )
                if (here && index == at) {
                    resumeRow = 0
                    appOffer = app
                }
            }
            return@handOff false
        }
        if (appOffer != null) return@handOff false
        val aerial = Aerial.numberFor(name)?.takeIf { !phone && Aerial.available(context) } ?: return@handOff false
        sentToApp += name
        Report.note("Player", "$name: $why Opening it on the aerial ($aerial).")
        letGo()
        moved = "$why Opening it on the aerial."
        note = "Playing on the aerial. Pick another channel, or press Play to try here again."
        if (Aerial.openChannel(context, aerial)) return@handOff true
        handedOff[0] = false
        false
    }

    // The TV switched to the picture's own frame rate, when that is chosen; back to its usual one after.
    // The picture's details for Options are kept up to date at the same time.
    DisposableEffect(player) {
        val rate =
            object : Player.Listener {
                override fun onTracksChanged(tracks: Tracks) {
                    pictureNow = PictureDetails.words(player.videoFormat)
                    val fps = player.videoFormat?.frameRate ?: return
                    if (fps > 0f) FrameRate.match(context, fps)
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    pictureNow = PictureDetails.words(player.videoFormat)
                }
            }
        player.addListener(rate)
        onDispose {
            player.removeListener(rate)
            FrameRate.release(context)
        }
    }

    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    stopped = state == Player.STATE_BUFFERING
                    val item = items.getOrNull(index)
                    val versions = streamsAt(index)
                    if (state == Player.STATE_READY) {
                        tries = 0
                        note = null
                        hasPlayed[0] = true
                        if (stoppedAt[0] > 0) {
                            val copy = shiftHolder[0]
                            Report.note(
                                "Player",
                                item?.name.orEmpty() +
                                    " (stream " +
                                    (stream + 1) +
                                    " of " +
                                    versions.size.coerceAtLeast(1) +
                                    "): stopped for " +
                                    (SystemClock.uptimeMillis() - stoppedAt[0]) / 1000 +
                                    " s to catch up" +
                                    if (copy != null)
                                        "; " + copy.arrived(10_000) * 8 / 10_000_000 + " Mbps arriving in the last 10 s"
                                    else "",
                            )
                            stoppedAt[0] = 0L
                        }
                        if (soughtAt[0] > 0) {
                            Report.note(
                                "Player",
                                item?.name.orEmpty() +
                                    ": found the place in " +
                                    (SystemClock.uptimeMillis() - soughtAt[0]) / 1000 +
                                    " seconds",
                            )
                            soughtAt[0] = 0L
                        }
                        if (!live && !started[0] && item != null) {
                            // A film that was left part way through carries on from there, on whichever stream is
                            // playing it.
                            val back = nodTo?.takeIf { it.key == item.key }
                            val last = Nod.last(context)
                            val place =
                                back?.ms
                                    ?: Positions.of(context, item.key).takeIf { it > 0 }
                                    // Played right to its end with nobody pressing anything: their own last place.
                                    ?: last
                                        ?.takeIf {
                                            Nod.ranOut(it, item.key, player.duration, System.currentTimeMillis())
                                        }
                                        ?.ms
                                    ?: 0L
                            Report.note(
                                "Player",
                                item.name +
                                    ": " +
                                    PictureDetails.words(player.videoFormat) +
                                    ", sound " +
                                    (player.audioFormat?.sampleMimeType?.substringAfter('/') ?: "none") +
                                    ", " +
                                    player.duration.coerceAtLeast(0) / 60_000 +
                                    " minutes long" +
                                    if (place > 0) ", left at " + place / 60_000 + " minutes" else "",
                            )
                            if (back != null) {
                                nodTo = null
                                carriedOn.add(index)
                                soughtAt[0] = SystemClock.uptimeMillis()
                                player.seekTo(place)
                            } else if (
                                place > 0 && player.duration > 0 && place < player.duration && carriedOn.add(index)
                            ) {
                                soughtAt[0] = SystemClock.uptimeMillis()
                                player.seekTo(place)
                                player.pause()
                                resumeRow = 0
                                nod = last?.takeIf { n ->
                                    Nod.offer(n, item.key, place, items.map { it.key }, System.currentTimeMillis())
                                }
                                resumeAsk = place
                            } else if (place > 0 && index in carriedOn) {
                                // Another stream of the same film, after the first gave up: back to the same place.
                                player.seekTo(place)
                            }
                        }
                        // The first time this film, episode, catch-up or recording plays: it goes on History.
                        if (!live && !started[0] && item != null)
                            History.add(
                                context,
                                if (item.poster != null) History.FILM else History.OTHER,
                                item.name,
                                item.key,
                                item.poster,
                            )
                        started[0] = true
                        if (item != null) Settled.played(item, stream, versions.size)
                        // The small TV carries on with the version playing here, not one this player has moved off.
                        if (live && item != null)
                            versions
                                .getOrNull(stream)
                                ?.url
                                ?.takeIf { AddOns.showable(it) }
                                ?.let { LastLive.item = Playable(item.name, it) }
                    }
                    // The picture was playing and has stopped to catch up. Too many of those: move down a version.
                    if (state == Player.STATE_BUFFERING && live && hasPlayed[0]) {
                        val now = System.currentTimeMillis()
                        stops.removeAll { now - it > STOPS_WINDOW_MS }
                        stops += now
                        if (stoppedAt[0] == 0L) stoppedAt[0] = SystemClock.uptimeMillis()
                        if (stops.size == 2) askScreens("Player")
                        if (stops.size >= STOPS_TO_MOVE) {
                            // The last version has nowhere below it: the channel's own app.
                            if (stream >= versions.size - 1) {
                                stops.clear()
                                toOwnApp("This channel keeps stopping here.")
                            } else
                                change(
                                    stream + 1,
                                    "Kept stopping on " +
                                        versions[stream].said +
                                        ". Now on " +
                                        versions[stream + 1].said +
                                        ".",
                                )
                        }
                    }
                    // A live channel the provider has closed: the picture holds its last frame with no loading circle
                    // and no error, so neither the stop watcher nor the frozen-picture watcher sees it. It moves down a
                    // version as a freeze does, and from the last to the channel's own app.
                    if (state == Player.STATE_ENDED && live && !handedOff[0]) {
                        if (shifting) {
                            // Playing from the pause-and-rewind copy, which has run out: start again at its newest end.
                            reload += 1
                        } else {
                            Report.note(
                                "Player",
                                item?.name.orEmpty() +
                                    " (stream " +
                                    (stream + 1) +
                                    " of " +
                                    versions.size.coerceAtLeast(1) +
                                    ") the provider ended the stream",
                            )
                            if (stream < versions.size - 1) {
                                change(
                                    stream + 1,
                                    "Picture stopped on " +
                                        versions[stream].said +
                                        ". Now on " +
                                        versions[stream + 1].said +
                                        ".",
                                )
                            } else if (!toOwnApp("This channel keeps stopping here.")) {
                                if (versions.size > 1) change(0, "Picture stopped. Trying the first version again.")
                                else {
                                    note = "Reconnecting…"
                                    retryTick += 1
                                }
                            }
                        }
                    }
                    if (state == Player.STATE_ENDED && !live && item != null) {
                        Positions.forget(context, item.key)
                        // Anything played to the end is watched.
                        Watched.set(context, item.key, true)
                    }
                    // An episode has finished and another follows it in the list: count down to it. Catch-up: the
                    // programme that followed, once it has finished airing.
                    if (state == Player.STATE_ENDED && !live && upNext < 0) {
                        if (index < items.size - 1) {
                            upNext = index + 1
                        } else {
                            val more = items.getOrNull(index)?.then
                            if (more != null)
                                windScope.launch {
                                    val following =
                                        try {
                                            more()
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            null
                                        }
                                    if (following != null) {
                                        items.add(following)
                                        upNext = items.size - 1
                                    }
                                }
                        }
                    }
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    paused = !playWhenReady
                }

                override fun onTracksChanged(tracks: Tracks) {
                    sounds = soundChoices(tracks)
                    subs.list(tracks)
                    if (!live && SoundPath.silenced(context, tracks)) reopen()
                }

                override fun onPlayerError(error: PlaybackException) {
                    hasPlayed[0] = false
                    // A device that can't shape the picture: Picture to suit goes off, for next time.
                    PictureProfile.giveUp(context, error)
                    // Handed to the aerial or the channel's app: no trying again behind it.
                    if (handedOff[0]) {
                        Report.note(
                            "Player",
                            items.getOrNull(index)?.name.orEmpty() +
                                ": stopped here while it plays elsewhere (" +
                                error.errorCodeName +
                                ")",
                        )
                        return
                    }
                    val versions = streamsAt(index)
                    val kind =
                        when {
                            versions.getOrNull(stream)?.url?.startsWith("magnet:") == true -> "torrent"
                            live -> "live channel"
                            else -> "movie or recording"
                        }
                    Report.note(
                        "Player",
                        items.getOrNull(index)?.name.orEmpty() +
                            " (" +
                            kind +
                            ", stream " +
                            (stream + 1) +
                            " of " +
                            versions.size.coerceAtLeast(1) +
                            "): " +
                            error.errorCodeName +
                            " · " +
                            (error.cause?.message ?: error.message ?: "no detail"),
                    )
                    // What actually went wrong, and where: the player's own words for it are often only "Unexpected
                    // runtime error".
                    Report.note("Player", "the cause: " + ErrorDetail.words(error))
                    val addOnSub = addOnSubtitles[index]
                    val plainUrl = versions.getOrNull(stream)?.url ?: items.getOrNull(index)?.url.orEmpty()
                    if (!live && !started[0] && addOnSub != null && withoutSubtitles.add(plainUrl)) {
                        // The provider's copy with the subtitle add-on's file didn't start: try it again without them.
                        reload += 1
                        return
                    } else if (!live && versions.size > 1 && !started[0]) {
                        // A film's stream that never started. First without its separate subtitles, in case they are
                        // the fault.
                        val now = versions.getOrNull(stream)
                        when {
                            now?.subtitle != null && withoutSubtitles.add(now.url) -> reload += 1
                            stream < versions.size - 1 -> change(stream + 1, nextStream(versions, stream + 1))
                            else -> {
                                note = "None of the " + versions.size + " streams would play. Going back."
                                givenUp =
                                    "None of the " +
                                        versions.size +
                                        " streams for " +
                                        items.getOrNull(index)?.name.orEmpty() +
                                        " would play."
                            }
                        }
                        return
                    }
                    tries += 1
                    if (tries >= maxOf(MAX_TRIES, versions.size * 2)) {
                        if (!(live && toOwnApp("This channel isn't playing here."))) {
                            note =
                                if (live) "This channel isn't playing right now."
                                else "This movie isn't playing right now. Going back."
                            if (!live) givenUp = items.getOrNull(index)?.name.orEmpty() + " isn't playing right now."
                        }
                    } else if (live && versions.size > 1 && tries % 2 == 0) {
                        // Two failures in a row on this version: try the next one, going round to the first after the
                        // last.
                        val next = (stream + 1) % versions.size
                        change(next, versions[stream].said + " isn't playing. Trying " + versions[next].said + ".")
                    } else {
                        note = "Reconnecting…"
                        retryTick += 1
                    }
                }
            }
        player.addListener(listener)
        // Copying recordings to Google Drive waits while anything is playing.
        Recordings.playing = true
        onDispose {
            keepPlace()
            player.removeListener(listener)
            // A live channel goes on in the small TV as it is, picture and sound, with no restart. Not while pause and
            // rewind, a recording or a torrent is using this player: those close with it.
            val playingUrl = streamsAt(index).getOrNull(stream)?.url
            val handOver =
                live &&
                    shiftHolder[0] == null &&
                    !recording &&
                    !usedTorrent[0] &&
                    player.playerError == null &&
                    playingUrl != null &&
                    AddOns.showable(playingUrl) &&
                    !Stalker.isLink(playingUrl)
            if (live)
                Report.note(
                    "Small TV",
                    if (handOver) "taking over full screen's channel"
                    else
                        "not taking over full screen's channel: " +
                            listOfNotNull(
                                    "pause and rewind on".takeIf { shiftHolder[0] != null },
                                    "recording".takeIf { recording },
                                    "torrent".takeIf { usedTorrent[0] },
                                    "player error".takeIf { player.playerError != null },
                                    "no address".takeIf { playingUrl == null },
                                    "add-on channel".takeIf { playingUrl != null && !AddOns.showable(playingUrl) },
                                    "portal channel".takeIf { playingUrl != null && Stalker.isLink(playingUrl) },
                                )
                                .joinToString(", "),
                )
            if (handOver) {
                if (speed != 1f) player.setPlaybackSpeed(1f)
                SharedMini.adopt(player, playingUrl)
            } else player.release()
            PictureProfile.done(context)
            shiftHolder[0]?.close()
            shiftHolder[0] = null
            finishRecording()
            Recordings.playing = false
            Recordings.wake(context)
            // Any torrent that was playing is stopped and what it fetched is removed. That can take a moment.
            if (usedTorrent[0]) {
                val app = context.applicationContext
                Thread({ TorrentLink.close(app) }, "kuetv-torrent-close").start()
            }
        }
    }

    // A new channel (or film), or another version of this channel: start it clean.
    LaunchedEffect(index, stream, reload) {
        val item = items.getOrNull(index) ?: return@LaunchedEffect
        // Channels or streams passed quickly: only the one settled on is opened. A provider with one screen answers a
        // run of openings with nothing that plays, and the channel stalls.
        val asked = SystemClock.uptimeMillis()
        val quick = live && asked - openedAt[0] < QUICK_MS
        openedAt[0] = asked
        if (quick) delay(SETTLE_MS)
        if (stoppedAt[0] > 0) {
            Report.note("Player", "had been stopped for " + (asked - stoppedAt[0]) / 1000 + " s when it was changed")
            stoppedAt[0] = 0L
        }
        val search = item.find
        if (search != null && index !in found) {
            // The add-ons haven't been asked about this one yet.
            player.stop()
            note = "Finding the best stream…"
            val result =
                try {
                    search()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
            val theirs = result?.streams.orEmpty()
            Report.note(
                "Add-ons",
                item.name +
                    ": " +
                    if (result == null) "asking them failed"
                    else
                        theirs.size.toString() +
                            " streams, " +
                            theirs.count { it.url.startsWith("magnet:") } +
                            " of them torrents",
            )
            // Something with no copy at the provider plays from the add-ons alone.
            found[index] =
                if (item.url.isEmpty()) theirs
                else theirs + Stream(PROVIDER_COPY, item.url, subtitle = result?.subtitle)
            note = null
            if (theirs.isEmpty() && item.url.isEmpty()) {
                // Not from the add-ons: the streaming apps are asked who has it, and the one on this TV opens on it.
                note =
                    (if (result == null) "Couldn't ask your add-ons." else "Your add-ons have nothing for this.") +
                        " Looking in your TV apps…"
                val title = item.name.substringBefore(" · ").replace(Regex("\\s*\\(\\d{4}\\)$"), "").trim()
                val offers =
                    withContext(Dispatchers.IO) {
                            runCatching { StreamingSearch.search(context, title) }.getOrDefault(emptyList())
                        }
                        .filter { Credits.nameWords(it.title) == Credits.nameWords(title) }
                val here = offers.firstOrNull { it.pkg != null }
                Report.note(
                    "Add-ons",
                    item.name +
                        ": streaming apps with it: " +
                        offers
                            .joinToString(", ") { it.service + if (it.pkg != null) " (on this TV)" else "" }
                            .ifEmpty { "none" },
                )
                when {
                    here != null -> {
                        note = (if (here.sure) "It's on " else "It may be on ") + here.service + ". Opening it…"
                        delay(1_500)
                        StreamingSearch.open(context, here)
                        onClose()
                    }
                    offers.isNotEmpty() ->
                        note =
                            "Not on your add-ons. It's on " +
                                offers.map { it.service }.distinct().take(3).joinToString(", ") +
                                ", which isn't on this TV."
                    else -> note = "Neither your add-ons nor your TV apps have this one."
                }
                return@LaunchedEffect
            }
            if (theirs.isEmpty()) moved = "Nothing from your add-ons for this one. Playing your provider's copy."
            val start = Settled.startFor(item, found[index].orEmpty().size)
            if (start != stream) {
                stream = start
                return@LaunchedEffect
            }
        }
        val now = streamsAt(index).getOrNull(stream)
        stops.clear()
        hasPlayed[0] = false
        started[0] = false
        subs.opening("$index:$stream", item.name, now?.url ?: item.url)
        val torrent = (now?.url ?: item.url).startsWith("magnet:")
        if (torrent && moved == null) moved = "This one is a torrent. It can take a minute to start."
        if (torrent) usedTorrent[0] = true
        else if (usedTorrent[0]) Thread({ TorrentLink.stop() }, "kuetv-torrent-stop").start()
        http.setDefaultRequestProperties(now?.headers?.takeIf { it.isNotEmpty() } ?: item.headers)
        // Live, with pause and rewind on: the channel is fetched into a copy here and played from that.
        // A stream that comes in many small files (.m3u8) can't be copied this way, so it plays as before.
        var address = now?.url ?: item.url
        if (Stalker.isLink(address)) {
            // A portal's channel: the portal gives a fresh link to play it from.
            val link =
                withContext(Dispatchers.IO) {
                    runCatching { Stalker.resolve(address) }
                }
            address = link.getOrElse {
                note = it.message ?: "The portal didn't give a link for this channel."
                return@LaunchedEffect
            }
        }
        var playFrom = address
        // Streams in many small files (.m3u8, .mpd), and protected ones, can't be copied as they play.
        val pieces =
            address.substringBefore('?').let {
                it.endsWith(".m3u8", ignoreCase = true) || it.endsWith(".mpd", ignoreCase = true)
            } || Drm.of(address) != null
        if (live && shiftWanted && !torrent && !pieces) {
            var copy = shiftHolder[0]
            if (copy == null || copy.closed || shiftUrl[0] != address) {
                // The last one's connection ends before the next is opened: the provider may allow only one.
                copy?.let { last ->
                    last.close()
                    var waited = 0L
                    while (!last.gone && waited < HANG_UP_MS) {
                        delay(25)
                        waited += 25
                    }
                }
                copy = ShiftBuffer.begin(context, address, now?.headers?.takeIf { it.isNotEmpty() } ?: item.headers)
                shiftHolder[0] = copy
                shiftUrl[0] = address
                if (copy != null) {
                    // Recording copies what arrives from the provider, as it arrives: the channel live, whatever is on
                    // screen.
                    copy.onJoined = { recorder.newConnection() }
                    copy.onBytes = { b, o, n -> recorder.take(b, o, n) }
                    copy.onResumed = { at -> main.post { shiftBase = at } }
                    Report.note(
                        "Pause and rewind",
                        "keeping a copy of " + item.name + ", up to " + copy.capBytes / (1024 * 1024) + " MB",
                    )
                } else {
                    Report.note("Pause and rewind", "not enough storage here; " + item.name + " plays without it")
                }
            }
            if (copy != null) {
                playFrom = ShiftBuffer.address(copy, copy.head)
                shiftBase = System.currentTimeMillis()
            }
            shifting = copy != null
        } else {
            shiftHolder[0]?.close()
            shiftHolder[0] = null
            shiftUrl[0] = null
            shifting = false
        }
        // The provider's copy of a film or episode, with no add-on streams: its subtitles from the subtitle add-ons.
        if (
            !live &&
                subs.on &&
                now?.subtitle == null &&
                item.find == null &&
                item.poster != null &&
                index !in addOnSubtitles &&
                AddOns.inUse.any { it.subtitles }
        ) {
            note = "Finding subtitles…"
            addOnSubtitles[index] =
                withTimeoutOrNull(10_000) {
                    withContext(Dispatchers.IO) {
                        runCatching { AddOns.subtitleFor(AddOns.inUse, item.name, subs.lang) }.getOrNull()
                    }
                }
            note = null
            Report.note(
                "Add-ons",
                item.name +
                    ": " +
                    if (addOnSubtitles[index] != null) "subtitles from a subtitle add-on"
                    else "no subtitles from the subtitle add-ons",
            )
        }
        val media = MediaItem.Builder().setUri(playFrom)
        val subtitle =
            now?.subtitle?.takeIf { now.url !in withoutSubtitles }
                ?: addOnSubtitles[index]?.takeIf { (now?.url ?: item.url) !in withoutSubtitles }
        if (subtitle != null) {
            val kind =
                if (subtitle.substringBefore('?').endsWith(".vtt", ignoreCase = true)) MimeTypes.TEXT_VTT
                else MimeTypes.APPLICATION_SUBRIP
            media.setSubtitleConfigurations(
                listOf(
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle))
                        .setMimeType(kind)
                        .setLanguage(subs.lang.code)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build()
                )
            )
        }
        player.setMediaItem(media.build())
        player.prepare()
        // A new channel, or back to live: playing, and at live. The box comes up for a new channel or version only,
        // not each time the player reconnects to the same one by itself.
        player.playWhenReady = true
        behind = false
        if (shownFor[0] != index || shownFor[1] != stream) {
            shownFor[0] = index
            shownFor[1] = stream
            showName += 1
        }
    }
    // A recording that doesn't start: what is wrong is found out and said, in place of a loading circle and no word.
    LaunchedEffect(index, stream, reload) {
        val item = items.getOrNull(index) ?: return@LaunchedEffect
        val address = streamsAt(index).getOrNull(stream)?.url ?: item.url
        if (live || !RecordingCheck.isRecording(context, address)) return@LaunchedEffect
        delay(NOT_STARTED_MS)
        if (started[0]) return@LaunchedEffect
        val found = withContext(Dispatchers.IO) { RecordingCheck.look(address) }
        Report.note(
            "Player",
            item.name +
                ": not started after " +
                NOT_STARTED_MS / 1000 +
                " s. The recording: " +
                found.details +
                ". The player: " +
                (if (player.playbackState == Player.STATE_BUFFERING) "waiting" else "state " + player.playbackState) +
                (if (player.isLoading) ", loading, " else ", not loading, ") +
                hand.totalBytesAllocated / 1024 +
                " KB in hand, " +
                player.totalBufferedDuration / 1000 +
                " s of it, picture " +
                PictureDetails.words(player.videoFormat).ifEmpty { "none" } +
                ", sound " +
                (player.audioFormat?.sampleMimeType?.substringAfter('/') ?: "none") +
                "; pictures " +
                RecordingCheck.counts(player.videoDecoderCounters) +
                ", sound " +
                RecordingCheck.counts(player.audioDecoderCounters),
        )
        if (!started[0])
            note =
                found.said.ifEmpty {
                    // Plenty has gone in to be played, and neither a picture nor a sound has come out.
                    if (
                        player.totalBufferedDuration > 5_000 &&
                            RecordingCheck.nothingOut(player.videoDecoderCounters) &&
                            RecordingCheck.nothingOut(player.audioDecoderCounters)
                    )
                        "This can't be played. It was recorded from a locked version of the channel."
                    else "Still loading…"
                }
    }
    // A place in a recording that isn't found: plenty has come in, and none of it is for there. Looked for again from a
    // little earlier, which starts the search somewhere else.
    LaunchedEffect(stopped, index, stream, reload) {
        val address = streamsAt(index).getOrNull(stream)?.url ?: items.getOrNull(index)?.url.orEmpty()
        if (live || !stopped || !address.substringBefore('?').endsWith(".ts", ignoreCase = true)) return@LaunchedEffect
        var looks = 0
        while (looks < LOST_TRIES) {
            delay(LOST_MS)
            if (!started[0] || hand.totalBytesAllocated < LOST_BYTES || player.totalBufferedDuration >= 1_000) continue
            looks++
            val at = player.currentPosition
            Report.note(
                "Player",
                items.getOrNull(index)?.name.orEmpty() +
                    ": " +
                    hand.totalBytesAllocated / 1_048_576 +
                    " MB in and nothing for " +
                    at / 60_000 +
                    " minutes; looking from a little earlier",
            )
            player.seekTo((at - LOST_BACK_MS).coerceAtLeast(0))
        }
    }
    // The picture has stayed stopped too long, at the start or part way through: move down a version.
    LaunchedEffect(stopped, index, stream, reload) {
        if (!stopped) return@LaunchedEffect
        val versions = streamsAt(index)
        if (live) {
            delay(LONG_STOP_MS)
            if (stream < versions.size - 1) {
                change(
                    stream + 1,
                    "Kept stopping on " + versions[stream].said + ". Now on " + versions[stream + 1].said + ".",
                )
            } else {
                toOwnApp("This channel keeps stopping here.")
            }
        } else if (versions.size > 1 && !started[0]) {
            // A film's stream that is taking too long to start: the next one may be quicker.
            delay(
                if (versions.getOrNull(stream)?.url?.startsWith("magnet:") == true) SLOW_TORRENT_MS else SLOW_START_MS
            )
            if (!started[0] && stream < versions.size - 1) change(stream + 1, nextStream(versions, stream + 1))
        }
    }
    // A live picture that has stopped without the player saying it is loading. The pictures actually put on screen are
    // counted: none new for [FROZEN_MS] while it should be playing, and it moves down a version as a stop does, from
    // the last to the channel's own app.
    LaunchedEffect(index, stream, reload) {
        if (!live) return@LaunchedEffect
        var shown = -1
        var since = System.currentTimeMillis()
        while (true) {
            delay(1_000)
            val now = System.currentTimeMillis()
            val counters = player.videoDecoderCounters
            // Paused, loading (the stop watcher's job), not started, or no picture in this stream: no judging.
            if (
                !player.playWhenReady ||
                    player.playbackState != Player.STATE_READY ||
                    !started[0] ||
                    player.videoFormat == null ||
                    counters == null
            ) {
                shown = -1
                since = now
                continue
            }
            counters.ensureUpdated()
            val n = counters.renderedOutputBufferCount
            if (n != shown) {
                shown = n
                since = now
                continue
            }
            if (now - since < FROZEN_MS) continue
            val versions = streamsAt(index)
            Report.note(
                "Player",
                items.getOrNull(index)?.name.orEmpty() +
                    " (stream " +
                    (stream + 1) +
                    " of " +
                    versions.size.coerceAtLeast(1) +
                    ") picture froze: no new picture for " +
                    FROZEN_MS / 1000 +
                    " seconds, not loading",
            )
            if (stream < versions.size - 1) {
                change(
                    stream + 1,
                    "Picture froze on " + versions[stream].said + ". Now on " + versions[stream + 1].said + ".",
                )
            } else if (!toOwnApp("This channel's picture keeps freezing here.")) {
                change(0, "Picture froze. Trying the first version again.")
            }
            break
        }
    }
    // A live picture breaking into blocks: pieces of the channel lost before they reached here, in [BROKEN_SECONDS] of
    // the last minute. A version down, and from the last the channel's own app.
    LaunchedEffect(index, stream, shifting) {
        if (!live || !shifting) return@LaunchedEffect
        delay(15_000)
        while (true) {
            delay(3_000)
            if (handedOff[0] || !started[0]) continue
            val broken = shiftHolder[0]?.damagedSeconds(60_000) ?: 0
            if (broken < BROKEN_SECONDS) continue
            val versions = streamsAt(index)
            Report.note(
                "Player",
                items.getOrNull(index)?.name.orEmpty() +
                    " (stream " +
                    (stream + 1) +
                    " of " +
                    versions.size.coerceAtLeast(1) +
                    ") picture breaking up: pieces missing in " +
                    broken +
                    " of the last 60 seconds",
            )
            if (stream < versions.size - 1)
                change(
                    stream + 1,
                    "Picture breaking up on " + versions[stream].said + ". Now on " + versions[stream + 1].said + ".",
                )
            else toOwnApp("This channel's picture keeps breaking up here.")
            break
        }
    }
    // Pictures lost while subtitles are being made here: the subtitles stop, as the picture comes first.
    DisposableEffect(player) {
        val lost =
            object : AnalyticsListener {
                private var since = 0L
                private var count = 0

                override fun onDroppedVideoFrames(
                    eventTime: AnalyticsListener.EventTime,
                    droppedFrames: Int,
                    elapsedMs: Long,
                ) {
                    val now = System.currentTimeMillis()
                    if (now - since > 15_000) {
                        since = now
                        count = 0
                    }
                    count += droppedFrames
                    if (count >= 100) {
                        count = 0
                        Report.note("Player", "100 pictures dropped in 15 seconds")
                        AutoSubs.giveWay()
                    }
                }
            }
        player.addAnalyticsListener(lost)
        onDispose { player.removeAnalyticsListener(lost) }
    }
    // A live channel with a picture and no sound: no sound in the stream, or only silence for [NO_SOUND_MS]. It moves
    // to the next version, and from the last to the channel's own app, as it does when there is no picture.
    LaunchedEffect(index, stream, reload) {
        if (!live) return@LaunchedEffect
        SoundLevel.reset()
        var quietFrom = System.currentTimeMillis()
        while (true) {
            delay(1_000)
            val now = System.currentTimeMillis()
            // Paused, stopped, not yet started, or turned right down in KueTV: no judging.
            if (!player.isPlaying || !started[0] || player.volume <= 0f) {
                quietFrom = now
                continue
            }
            val audio = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            val noTrack = !player.currentTracks.isEmpty && audio.none { it.isSelected }
            val silent = SoundLevel.measuring && now - maxOf(SoundLevel.lastHeardAt, quietFrom) > NO_SOUND_MS
            if (!(noTrack && now - quietFrom > NO_SOUND_MS) && !silent) continue
            val versions = streamsAt(index)
            val what = if (noTrack) "has no sound track" else "is silent"
            Report.note(
                "Player",
                items.getOrNull(index)?.name.orEmpty() +
                    " (stream " +
                    (stream + 1) +
                    " of " +
                    versions.size.coerceAtLeast(1) +
                    ") " +
                    what,
            )
            if (stream < versions.size - 1) {
                change(
                    stream + 1,
                    "No sound on " + versions[stream].said + ". Now on " + versions[stream + 1].said + ".",
                )
            } else if (!toOwnApp("No sound on this channel here.")) {
                say("No sound on this channel right now.")
            }
            break
        }
    }
    // Somebody pressed something: they are awake, and this is where. Only while it plays, as answering a question
    // before it does is no place in it.
    val awake: () -> Unit = {
        if (!live && resumeAsk == null && player.isPlaying)
            items.getOrNull(index)?.let { Nod.touched(context, it.key, it.name, player.currentPosition) }
    }
    // Every few seconds, note how far in a film has got.
    LaunchedEffect(index) {
        while (!live) {
            delay(8_000)
            keepPlace()
        }
    }
    // A live channel stayed on for a little while goes on Live TV's "Recently watched".
    LaunchedEffect(index) {
        if (!live) return@LaunchedEffect
        val key = items.getOrNull(index)?.key ?: return@LaunchedEffect
        delay(RECENT_AFTER_MS)
        Recent.add(context, key)
        History.add(context, History.LIVE, items.getOrNull(index)?.name.orEmpty(), key, null)
    }
    // The sleep timer: a minute's warning, then what is playing stops and the player closes.
    LaunchedEffect(SleepTimer.endAtMs) {
        val end = SleepTimer.endAtMs
        if (end == 0L) return@LaunchedEffect
        delay((end - System.currentTimeMillis() - 60_000L).coerceAtLeast(0L))
        say("Sleep timer: stopping in a minute. Options › Sleep timer to keep watching.")
        delay((end - System.currentTimeMillis()).coerceAtLeast(0L))
        SleepTimer.endAtMs = 0L
        onClose()
    }
    // Sound only: the picture isn't fetched or shown.
    LaunchedEffect(soundOnly) {
        player.trackSelectionParameters =
            player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, soundOnly).build()
    }
    // A number typed on the remote: a moment after the last key, that channel in the list.
    LaunchedEffect(typed) {
        if (typed.isEmpty()) return@LaunchedEffect
        delay(TYPED_WAIT_MS)
        val n = typed.toIntOrNull() ?: 0
        val zero = typed == "0"
        typed = ""
        when {
            // 0 on its own: back to the channel watched before.
            zero -> if (previous in items.indices) go(previous) else say("There is no channel before this one yet.")
            n in 1..items.size -> go(n - 1)
            else -> say("There is no channel $n in this list. It has " + items.size + ".")
        }
    }
    // The list of channels follows the remote, keeping a few rows above the one it is on.
    LaunchedEffect(channelList, listPick, shownList) {
        if (!channelList) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.isEmpty() || listPick <= visible.first().index || listPick >= visible.last().index)
            listState.scrollToItem((listPick - 3).coerceAtLeast(0))
    }
    // An episode's opening titles and "previously on", from IntroDB, asked for as it starts.
    LaunchedEffect(index) {
        skipParts = emptyList()
        skipNow = null
        if (live) return@LaunchedEffect
        val name = items.getOrNull(index)?.name ?: return@LaunchedEffect
        skipParts = withContext(Dispatchers.IO) { SkipTimes.forName(name) }
    }
    // While one of them plays, the button to skip it shows; it goes when the part is over.
    LaunchedEffect(skipParts) {
        if (skipParts.isEmpty()) return@LaunchedEffect
        while (true) {
            val at = player.currentPosition
            skipNow = skipParts.firstOrNull { at >= it.startMs && at < it.endMs - 2_000 }
            delay(500)
        }
    }
    val skip: () -> Unit = {
        skipNow?.let { part ->
            player.seekTo(part.endMs)
            Report.note("Skip", (items.getOrNull(index)?.name ?: "") + ": " + part.kind + " skipped")
        }
        skipNow = null
    }
    // The next episode or programme: a few seconds to see what it is, then it starts. OK starts it now, Back stays
    // here.
    LaunchedEffect(upNext) {
        if (upNext < 0) return@LaunchedEffect
        // Settings › Watching › Play the next one by itself: off waits for OK.
        if (!Choices.autoNext(context)) {
            upNextIn = 0
            return@LaunchedEffect
        }
        for (s in UP_NEXT_SECONDS downTo 1) {
            upNextIn = s
            delay(1_000)
        }
        val n = upNext
        if (n in items.indices) go(n)
    }
    // Each channel and film keeps its own sound sync.
    LaunchedEffect(index) {
        val key = items.getOrNull(index)?.key ?: return@LaunchedEffect
        syncMs = SoundSync.saved(context, key)
        SoundSync.offsetUs = syncMs * 1_000L
        subSyncMs = SubtitleSync.saved(context, key)
        SubtitleSync.offsetUs = subSyncMs * 1_000L
    }
    DisposableEffect(Unit) {
        onDispose {
            SoundSync.offsetUs = 0L
            SubtitleSync.offsetUs = 0L
        }
    }
    // While something plays, leaving KueTV (Home) can shrink it to a small picture in the corner, where the device
    // allows.
    DisposableEffect(Unit) {
        Pip.wanted = Pip.on(context)
        onDispose { Pip.wanted = false }
    }
    // After a drop: wait a moment, then pick the stream up again.
    LaunchedEffect(retryTick) {
        if (retryTick == 0) return@LaunchedEffect
        delay(1_500)
        if (handedOff[0]) return@LaunchedEffect
        if (shifting) {
            // Playing from the copy: start again at its newest end.
            reload += 1
            return@LaunchedEffect
        }
        if (live) player.seekToDefaultPosition()
        player.prepare()
    }
    // What is on each channel watched so far, asked for once the channel has been stayed on for a moment.
    // Whether the name box is up. Back, or the box's own timer, puts it away.
    var nameVisible by remember { mutableStateOf(false) }
    // Another country's version has other programmes, so each country's is kept apart.
    val guides = remember { mutableStateMapOf<Pair<Int, String>, List<Programme>>() }
    val versionNow = streamsAt(index).getOrNull(stream)
    val elsewhere = versionNow?.elsewhere
    val guideOf = index to if (elsewhere != null) versionNow?.place.orEmpty() else ""
    // For the report: each version of the channel, in the order it plays them, and how the provider lists it.
    LaunchedEffect(index) {
        val all = streamsAt(index)
        if (live && all.any { it.place.isNotEmpty() })
            Report.note(
                "Player",
                items.getOrNull(index)?.name.orEmpty() +
                    ": " +
                    all.take(12).withIndex().joinToString(" | ") { (i, s) -> "${i + 1} ${s.said} (${s.from})" },
            )
    }
    LaunchedEffect(guideOf) {
        val ask = (if (elsewhere != null) elsewhere.guide else items.getOrNull(index)?.guide) ?: return@LaunchedEffect
        if (!live || guideOf in guides) return@LaunchedEffect
        delay(700)
        val listing =
            try {
                ask()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@LaunchedEffect
            }
        guides[guideOf] = listing
        // If the name box is still up, keep it up long enough to read what has just arrived. If it has been
        // put away (Back), it stays away: the guide arriving must not bring it back up.
        if (listing.isNotEmpty() && nameVisible) showName += 1
    }
    LaunchedEffect(showName, paused) {
        if (showName == 0 && !paused) return@LaunchedEffect
        nameVisible = true
        // While paused the box stays up, saying so.
        if (paused) return@LaunchedEffect
        // Longer when there is something to read: why the stream changed, what the programme is about, or the buttons.
        delay(if (controls || moved != null || (live && guideOf in guides)) 9_000 else 4_000)
        nameVisible = false
        // With a message still to read ("Reconnecting…") the box stays, and so do its buttons.
        if (note == null) controls = false
        moved = null
    }
    LaunchedEffect(note) { if (note == null && !nameVisible) controls = false }

    // The sound to suit what's on: worked out again each minute, as a programme ends and the next begins.
    LaunchedEffect(index) {
        styleChosen = null
        pictureChosen = null
    }
    LaunchedEffect(index, guides[guideOf], styleAuto, styleChosen, pictureAuto, pictureChosen) {
        var said: SoundStyle? = null
        var shown: SoundStyle? = null
        while (true) {
            val item = items.getOrNull(index)
            val at = System.currentTimeMillis()
            val now = if (live) guides[guideOf].orEmpty().firstOrNull { it.startMs <= at && it.stopMs > at } else null
            val title = now?.title ?: item?.name.orEmpty().substringAfter(" · ", "")
            val film = !live && item != null && item.poster != null && !EPISODE.containsMatchIn(item.name)
            stylePicked =
                if (item == null) SoundStyle.NORMAL
                else
                    withContext(Dispatchers.Default) {
                        SoundProfile.pick(item.name, item.kind, title, now?.description.orEmpty(), film)
                    }
            val use = styleChosen ?: if (styleAuto) stylePicked else SoundStyle.NORMAL
            SoundProfile.current = use
            if (use != said) {
                said = use
                Report.note(
                    "Sound",
                    item?.name.orEmpty() +
                        " (" +
                        item?.kind.orEmpty().ifEmpty { "no list" } +
                        "): " +
                        use.label +
                        if (styleChosen != null) ", chosen" else "",
                )
            }
            // The picture: the same kind as the sound would pick, or as chosen.
            val look = pictureChosen ?: if (pictureAuto) stylePicked else SoundStyle.NORMAL
            if (look != shown) {
                shown = look
                PictureProfile.use(player, look)
                if (PictureProfile.active)
                    Report.note(
                        "Picture",
                        item?.name.orEmpty() + ": " + look.label + if (pictureChosen != null) ", chosen" else "",
                    )
            }
            delay(60_000)
        }
    }
    DisposableEffect(Unit) { onDispose { SoundProfile.current = SoundStyle.NORMAL } }

    // What is on now and next on this channel, for the name box and the "From the start" button.
    val clockNow = System.currentTimeMillis()
    val listing = if (live) guides[guideOf].orEmpty() else emptyList()
    val onNow = listing.firstOrNull { it.startMs <= clockNow && it.stopMs > clockNow }
    val nextUp = listing.firstOrNull { it.startMs >= (onNow?.stopMs ?: clockNow) }
    val versions = streamsAt(index)
    val fromStart: (() -> Unit)? =
        (if (elsewhere != null) elsewhere.fromStart else items.getOrNull(index)?.fromStart)?.let { make ->
            if (onNow == null || onFromStart == null) null
            else
                ({
                    Report.note("Player", items.getOrNull(index)?.name.orEmpty() + ": from the start, through catch-up")
                    onFromStart(make(onNow))
                })
        }
    // How far behind live the picture is, when playing from the copy. Refreshed each second while the box is up.
    LaunchedEffect(nameVisible, shifting) {
        // Also for a film, whose place along its bar moves on.
        while (nameVisible && (shifting || !live)) {
            delay(1_000)
            tick += 1
        }
    }
    val behindMs =
        if (!shifting) 0L
        else {
            tick
            (System.currentTimeMillis() - (shiftBase + player.currentPosition)).coerceAtLeast(0L)
        }
    // Starting up takes a few seconds, so only past this is the picture counted as behind.
    val isBehind = if (shifting) behindMs > 15_000 else behind
    /** Moves the picture [byMs] through the copy: back is negative. Past the newest end, it goes back to live. */
    val jump: (Long) -> Unit = jump@{ byMs ->
        val copy = shiftHolder[0]
        if (!shifting || copy == null) return@jump
        val showing = shiftBase + player.currentPosition
        val target = (showing + byMs).coerceAtLeast(copy.oldestTime())
        if (target >= System.currentTimeMillis() - 5_000) {
            reload += 1
        } else {
            val offset = copy.offsetAt(target)
            shiftBase = copy.timeAt(offset)
            // Finding the new place isn't the channel stopping: three winds used to move it down a version.
            hasPlayed[0] = false
            player.setMediaItem(MediaItem.fromUri(ShiftBuffer.address(copy, offset)))
            player.prepare()
        }
        showName += 1
    }
    val togglePause: () -> Unit = {
        if (player.playWhenReady) {
            player.pause()
            behind = true
        } else {
            player.play()
        }
    }
    // Winding: a live channel through the copy kept on the device, 30 seconds a press; anything else through itself,
    // 10.
    val windStep = if (live) 30_000L else 10_000L
    val canWind = if (live) shifting else true
    val windBy: (Long) -> Unit = { ms ->
        if (live) {
            jump(ms)
        } else {
            val length = player.duration
            val target =
                (player.currentPosition + ms).coerceAtLeast(0L).let {
                    if (length > 0) it.coerceAtMost(length - 1_000) else it
                }
            player.seekTo(target)
            showName += 1
        }
    }
    // Its own subtitles; or, when it sends none, the cloud recorder's, or made here if that is on in Settings.
    val from = streamsAt(index).getOrNull(stream)?.url ?: items.getOrNull(index)?.url.orEmpty()
    val makesSubs = subtitlesAtWork(subs, player, index, from, paused, say)
    // "What was that?": back a little with the words showing, and the words away again once it is past.
    // How much of that is still to play, or 0: nothing lent.
    var saidLeft by remember { mutableLongStateOf(0L) }
    val subsButton =
        Control(
            if (subs.on) "Subtitles on" else "Subtitles off",
            if (subs.on) Icon.SUBS_ON else Icon.SUBS_OFF,
            status = subs.status(makesSubs),
            id = "Subtitles",
            act = {
                // Chosen by hand now, whatever was lent for a moment.
                saidLeft = 0L
                subs.press(player, say, reopen)
            },
        )
    val whatTheySaid: () -> Unit = {
        // Pressed again before it is past: further back, and the words for longer.
        if (saidLeft > 0) saidLeft += SAID_BACK_MS
        else if (!subs.on) {
            saidLeft = SAID_BACK_MS + SAID_AFTER_MS
            subs.lend(player, true)
        }
        windBy(-SAID_BACK_MS)
        val back = "Back " + SAID_BACK_MS / 1_000 + " seconds"
        say(if (subs.none && !makesSubs) "$back. It sends no words to show." else "$back, with the words")
    }
    LaunchedEffect(saidLeft > 0) {
        // Only what is played counts, so the words are still there after a pause.
        while (saidLeft > 0) {
            delay(500)
            if (!player.isPlaying) continue
            saidLeft -= 500
            if (saidLeft == 0L) subs.lend(player, false)
        }
    }
    val saidButton = Control("What was that?", Icon.SAID, act = whatTheySaid)
    val pictureButton =
        if (versions.size > 1 && stream in versions.indices) {
            Control(
                if (live) "Picture" else "Stream",
                Icon.PICTURE,
                badge = versions[stream].label,
                status = versions[stream].said.take(14) + " · " + (stream + 1) + " of " + versions.size,
            ) {
                if (!live && versions.any { it.info != null }) {
                    streamsPick = stream
                    streamsOpen = true
                    controls = false
                } else change((stream + 1) % versions.size, null)
            }
        } else null
    // Above the wind-back button: how far back the copy goes, or how far behind live the picture is.
    val copyNow = shiftHolder[0]
    val backStatus =
        when {
            !shifting || copyNow == null -> ""
            isBehind ->
                (if (behindMs < 60_000) (behindMs / 1000).toString() + " s"
                else (behindMs / 60_000).toString() + " min") + " behind live"
            else -> {
                tick
                "Can go back " + ((System.currentTimeMillis() - copyNow.oldestTime()) / 60_000) + " min"
            }
        }
    // The Options panel's rows: the sound, the picture's shape, the sound sync.
    val soundNow = sounds.indexOfFirst { it.selected }
    val optionRows =
        listOf(
            "Sound: " +
                when {
                    sounds.isEmpty() -> "not known yet"
                    sounds.size == 1 -> sounds[0].label + " (the only one)"
                    else ->
                        sounds.getOrNull(soundNow)?.label.orEmpty().ifEmpty { "first choice" } +
                            " · " +
                            (soundNow.coerceAtLeast(0) + 1) +
                            " of " +
                            sounds.size
                },
            "Picture shape: " + PictureShape.names[shape],
            "Sound sync: " + SoundSync.words(syncMs),
            "Play in another player",
            "Sleep timer: " + SleepTimer.words(),
            "Picture: " + if (soundOnly) "off, sound only" else "on",
            "Play with VLC, inside KueTV",
            "Picture details: " + pictureNow,
            "Volume boost: " + VolumeBoost.names[boost],
            "Sound to suit: " +
                (styleChosen?.label ?: if (styleAuto) stylePicked.label + " (picked for you)" else "off"),
            "Subtitle sync: " + SubtitleSync.words(subSyncMs),
            "Picture to suit: " +
                when {
                    !PictureProfile.active -> "off"
                    pictureChosen != null -> pictureChosen!!.label
                    pictureAuto -> stylePicked.label + " (picked for you)"
                    else -> "Normal"
                },
        ) + if (live) emptyList() else listOf("Speed: " + PlaySpeed.words(speed))
    val optionHints =
        listOf(
            if (phone) "Tap for the next sound" else "OK for the next sound",
            if (phone) "Tap for the next shape: Fit, Stretch, Zoom" else "OK for the next shape: Fit, Stretch, Zoom",
            if (phone) "− sound earlier · + sound later · tap the words for on time"
            else "◀ sound earlier · ▶ sound later · OK back to on time",
            "VLC, MX Player or another video app, if one is on this device",
            if (phone) "Tap for 15 min, 30 min … 2 hours, then off" else "OK for 15 min, 30 min … 2 hours, then off",
            "Off keeps the sound only, for a commentary or the news",
            "For a stream that won't play here",
            "What your provider is sending now",
            if (phone) "Tap for louder: 125%, 150%, 200%, then off" else "OK for louder: 125%, 150%, 200%, then off",
            (if (phone) "Tap" else "OK") + " for Normal, Sport, Film, Documentary, Music, then picked for you",
            (if (phone) "− sooner · + later · tap the words for on time"
            else "◀ subtitles sooner · ▶ later · OK on time") + if (live) ". Live: wind back first" else "",
            if (!PictureProfile.active) "Turn on in Settings › Watching, then open the channel again"
            else (if (phone) "Tap" else "OK") + " for Normal, Sport, Film, Documentary, Music, then picked for you",
        ) +
            if (live) emptyList()
            else
                listOf(
                    if (phone) "Tap for 1.25×, 1.5×, 2×, 0.5×, 0.75×, then normal"
                    else "OK for 1.25×, 1.5×, 2×, 0.5×, 0.75×, then normal"
                )
    val nextSound: () -> Unit = {
        if (sounds.size > 1) {
            val n = sounds[(soundNow.coerceAtLeast(0) + 1) % sounds.size]
            player.trackSelectionParameters =
                player.trackSelectionParameters
                    .buildUpon()
                    .setOverrideForType(TrackSelectionOverride(n.group, n.track))
                    .build()
        }
    }
    val setSync: (Int) -> Unit = { ms ->
        syncMs = ms.coerceIn(-SoundSync.MOST_MS, SoundSync.MOST_MS)
        SoundSync.offsetUs = syncMs * 1_000L
        items.getOrNull(index)?.let { SoundSync.save(context, it.key, syncMs) }
    }
    val setSubSync: (Int) -> Unit = { ms ->
        subSyncMs = ms.coerceIn(-SubtitleSync.MOST_MS, SubtitleSync.MOST_MS)
        SubtitleSync.offsetUs = subSyncMs * 1_000L
        items.getOrNull(index)?.let { SubtitleSync.save(context, it.key, subSyncMs) }
    }
    // A press sooner (+) or later (−): the step grows the further from on time it is.
    val subSooner: (Boolean) -> Unit = { sooner ->
        val step = SubtitleSync.step(subSyncMs)
        val next = subSyncMs + if (sooner) step else -step
        // Passing on time stops there, so on time is never stepped over.
        setSubSync(if ((subSyncMs > 0 && next < 0) || (subSyncMs < 0 && next > 0)) 0 else next)
    }
    val optionAct: (Int) -> Unit = { row ->
        when (row) {
            0 -> {
                nextSound()
                sounds.getOrNull((soundNow.coerceAtLeast(0) + 1) % sounds.size.coerceAtLeast(1))?.let {
                    SoundLanguage.set(context, it.language)
                }
            }
            1 -> {
                shape = (shape + 1) % PictureShape.names.size
                PictureShape.save(context, shape)
            }
            2 -> setSync(0)
            3 -> {
                val item = items.getOrNull(index)
                val url = streamsAt(index).getOrNull(stream)?.url ?: item?.url.orEmpty()
                // It plays there instead, so KueTV lets go of the provider's connection.
                if (item != null && openElsewhere(context, url, item.name)) onClose()
                else
                    say(
                        if (url.startsWith("magnet:")) "A torrent can't be played in another player."
                        else
                            "There is no other video player on this device. VLC or MX Player can be installed from the app store."
                    )
                options = false
            }
            4 -> SleepTimer.next()
            5 -> soundOnly = !soundOnly
            6 ->
                if (onVlc != null) {
                    keepPlace()
                    onVlc(items.toList(), index)
                } else say("VLC isn't available here.")
            7 -> pictureNow = PictureDetails.words(player.videoFormat)
            8 -> {
                boost = (boost + 1) % VolumeBoost.names.size
                VolumeBoost.set(context, boost)
            }
            9 -> {
                // Picked for you → each style in turn → picked for you again. Picking for you turns it on in Settings
                // too.
                val all = SoundStyle.values()
                val chosen = styleChosen
                if (chosen == null) styleChosen = all[0]
                else if (chosen.ordinal + 1 < all.size) styleChosen = all[chosen.ordinal + 1]
                else {
                    styleChosen = null
                    if (!styleAuto) {
                        SoundProfile.auto(context, true)
                        styleAuto = true
                    }
                }
            }
            10 -> setSubSync(0)
            11 -> {
                // Picked for you → each kind in turn → picked for you again, as the sound.
                if (PictureProfile.active) {
                    val all = SoundStyle.values()
                    val chosen = pictureChosen
                    if (chosen == null) pictureChosen = all[0]
                    else if (chosen.ordinal + 1 < all.size) pictureChosen = all[chosen.ordinal + 1]
                    else {
                        pictureChosen = null
                        if (!pictureAuto) {
                            PictureProfile.auto(context, true)
                            pictureAuto = true
                        }
                    }
                } else say("Picture to suit is off. Turn it on in Settings › Watching, then open the channel again.")
            }
            12 -> {
                speed = PlaySpeed.next(speed)
                player.setPlaybackSpeed(speed)
            }
        }
    }
    // OK on a row of the list over the picture: a list's row shows that list; a channel's row watches it.
    val pickInList: (Int) -> Unit = { row ->
        if (row < headerRows) {
            shownList = row - 1
            listPick = headerRows + if (shownList < 0) index else 0
        } else {
            val i = row - headerRows
            if (shownList < 0) {
                if (i == index) channelList = false else go(i)
            } else {
                // Another list: it becomes the one ▲ ▼ move along.
                val chosen = shownItems
                if (i in chosen.indices) {
                    items.clear()
                    items.addAll(chosen)
                    previous = -1
                    shownList = -1
                    if (i == index) {
                        // The same place in the new list: the new channel starts there, and its name shows.
                        channelList = false
                        shownFor[0] = -1
                        stream = Settled.startFor(items[i])
                        reload += 1
                    } else {
                        go(i)
                    }
                }
            }
        }
    }
    val openList: () -> Unit = {
        channelList = true
        shownList = -1
        listPick = headerRows + index
        controls = false
        nameVisible = false
    }
    // Live: the Live TV list itself, on the channel playing, when there is one to go to; else the list over the
    // picture.
    val toChannels: () -> Unit = {
        val here = items.getOrNull(index)
        if (onChannels != null && here != null) onChannels(here) else openList()
    }
    val openOptions: () -> Unit = {
        options = true
        optionRow = 0
        controls = false
        nameVisible = false
    }
    // The buttons along the bottom of the box, left to right.
    val buttons = buildList {
        if (live) {
            if (shifting) add(Control("Back 30 s", Icon.BACK, seek = -1, status = backStatus) { windBy(-windStep) })
            add(
                Control(
                    if (paused) "Play" else "Pause",
                    if (paused) Icon.PLAY else Icon.PAUSE,
                    status = if (paused) "Paused" else "",
                    id = "Pause",
                    act = togglePause,
                )
            )
            if (shifting && isBehind) add(Control("On 30 s", Icon.ON, seek = 1) { windBy(windStep) })
            if (fromStart != null) add(Control("From the start", Icon.FROM_START, act = fromStart))
            add(
                Control(
                    if (recording) "Stop recording" else "Record",
                    if (recording) Icon.STOP else Icon.RECORD,
                    status = if (recording) "● Recording" else "",
                    id = "Record",
                    act = toggleRecording,
                )
            )
            pictureButton?.let { add(it) }
            add(subsButton)
            add(Control("Options", Icon.OPTIONS, act = openOptions))
            if (shifting) add(saidButton)
            if (items.size > 1 || onChannels != null) add(Control("Channels", Icon.LIST, act = toChannels))
            // The same channel from the TV's aerial, through Freely: free, and no internet needed.
            if (live && !phone)
                items
                    .getOrNull(index)
                    ?.let { Aerial.numberFor(it.name) }
                    ?.takeIf { aerialHere }
                    ?.let { n ->
                        add(
                            Control(Aerial.onLabel(), Icon.LIVE) {
                                player.pause()
                                if (!Aerial.openChannel(context, n)) say("The aerial wouldn't open.")
                            }
                        )
                    }
            // This channel in its own app's live player (ITVX for ITV1, Channel 4's app for Channel 4…), as Freely
            // does. Apps that take no link to a live channel (BBC iPlayer, 5, U, TG4…) open on their own page, where
            // the channel is picked.
            items.getOrNull(index)?.name?.let { name ->
                val liveApp = LiveInApps.forChannel(name)
                if (liveApp != null) {
                    add(
                        Control("In " + liveApp.app, Icon.PLAY) {
                            player.pause()
                            LiveInApps.open(context, liveApp)
                        }
                    )
                } else {
                    CatchUpApps.appFor(name)?.let { app ->
                        val appName = app.title.substringBefore(" (")
                        add(
                            Control("In $appName", Icon.PLAY) {
                                player.pause()
                                say("Opening $appName…")
                                Thread { CatchUpApps.openChannel(context, app, name) }.start()
                            }
                        )
                    }
                }
            }
            if (previous in items.indices) add(Control("Last channel", Icon.PREVIOUS) { go(previous) })
            if (items.size > 1 && onMultiview != null)
                add(Control("Multiview", Icon.MULTI) { onMultiview(items.toList(), index) })
            // Always last: LIVE, drawn on the right of the box. Behind live, it jumps to what is on now.
            add(
                Control(if (isBehind || paused) "GO LIVE" else "● LIVE", Icon.LIVE, id = "LIVE") {
                    if (isBehind || paused) {
                        player.play()
                        reload += 1
                    }
                }
            )
        } else {
            add(
                Control("Start again", Icon.FROM_START) {
                    player.seekTo(0)
                    showName += 1
                }
            )
            add(Control("Back 10 s", Icon.BACK, seek = -1) { windBy(-windStep) })
            add(
                Control(
                    if (paused) "Play" else "Pause",
                    if (paused) Icon.PLAY else Icon.PAUSE,
                    status = if (paused) "Paused" else "",
                    id = "Pause",
                    act = togglePause,
                )
            )
            add(Control("On 10 s", Icon.ON, seek = 1) { windBy(windStep) })
            pictureButton?.let { add(it) }
            add(subsButton)
            add(Control("Options", Icon.OPTIONS, act = openOptions))
            add(saidButton)
        }
    }
    // Where the remote is along the buttons: on the same button as before, wherever that is now ("On 30 s" comes and
    // goes beside Pause as the picture falls behind and catches up). If that button has gone, the one in its place.
    val pickNow: () -> Int = {
        buttons.indexOfFirst { it.id == picked }.takeIf { it >= 0 }
            ?: pickedAt[0].coerceIn(0, (buttons.size - 1).coerceAtLeast(0))
    }
    val pickAt: (Int) -> Unit = { i ->
        pickedAt[0] = i
        picked = buttons.getOrNull(i)?.id.orEmpty()
    }
    SideEffect { pickedAt[0] = pickNow() }
    // Brings the buttons up, with the remote on Pause, whichever buttons come before it.
    val showButtons: () -> Unit = {
        controls = true
        pickAt(buttons.indexOfFirst { it.id == "Pause" }.coerceAtLeast(0))
    }

    // The choices when a film or episode was left part way: carry on, from the beginning, or another stream.
    val resumeChoices: List<Pair<String, () -> Unit>> =
        appOffer?.let { app ->
            val name = items.getOrNull(index)?.name.orEmpty()
            listOfNotNull<Pair<String, () -> Unit>>(
                "Open " + app.title.substringBefore(" (") to
                    {
                        appOffer = null
                        letGo()
                        note =
                            "Playing in " +
                                app.title.substringBefore(" (") +
                                ". Pick another channel, or press Play to try here again."
                        Thread { CatchUpApps.openChannel(context, app, name) }.start()
                    },
                if (aerialHere)
                    Aerial.numberFor(name)?.let { n ->
                        "Watch on the aerial" to
                            {
                                appOffer = null
                                letGo()
                                if (!Aerial.openChannel(context, n)) say("The aerial wouldn't open.")
                            }
                    }
                else null,
                "Stay here" to { appOffer = null },
            )
        }
            ?: resumeAsk
                ?.let { place ->
                    val all = streamsAt(index)
                    // Whoever answers is awake, at the place they chose.
                    val from: (Long) -> Unit = { ms ->
                        items.getOrNull(index)?.let { Nod.touched(context, it.key, it.name, ms) }
                    }
                    listOfNotNull(
                        "Carry on from " + placeText(place) to
                            {
                                from(place)
                                resumeAsk = null
                                player.play()
                            },
                        nod?.let { n ->
                            val at = items.indexOfFirst { it.key == n.key }
                            ("Nodded off? Back to " + placeText(n.ms) + if (at == index) "" else " of " + n.name) to
                                {
                                    resumeAsk = null
                                    if (at == index || at < 0) {
                                        player.seekTo(n.ms)
                                        player.play()
                                    } else {
                                        // It carries on from there by itself as that one opens.
                                        nodTo = n
                                        go(at)
                                    }
                                }
                        },
                        "Start from the beginning" to
                            {
                                from(0)
                                resumeAsk = null
                                player.seekTo(0)
                                player.play()
                            },
                        if (all.size > 1)
                            ("Choose another stream" to
                                {
                                    resumeAsk = null
                                    player.play()
                                    if (all.any { it.info != null }) {
                                        streamsPick = stream
                                        streamsOpen = true
                                        controls = false
                                    } else change((stream + 1) % all.size, null)
                                })
                        else null,
                    )
                }
                .orEmpty()

    // Back hides the buttons first; with them gone, Back closes the player.
    BackHandler {
        // The next episode counting down, or the Options panel: Back puts that away and stays here.
        // With the box up (the buttons or not), Back only puts it away. With it gone, Back closes the player.
        if (appOffer != null) {
            appOffer = null
        } else if (resumeAsk != null) {
            // Back on the question: carry on from the place.
            resumeAsk = null
            player.play()
        } else if (upNext >= 0) {
            upNext = -1
        } else if (channelList) {
            channelList = false
        } else if (streamsOpen) {
            streamsOpen = false
        } else if (options) {
            options = false
        } else if (nameVisible) {
            controls = false
            nameVisible = false
        } else {
            onClose()
        }
    }

    // KueTV has left the screen (Home was pressed, or another app opened): stop the picture and sound,
    // unless a recording is being made from it. Back on screen: carry on, a live channel from now.
    val leftScreen = remember { booleanArrayOf(false) }
    val visible = Screen.visible
    LaunchedEffect(visible) {
        if (!visible && !recording) {
            leftScreen[0] = true
            player.pause()
            // Away from KueTV, the copy stops too, so nothing holds the connection to the provider.
            shiftHolder[0]?.close()
            shiftHolder[0] = null
        } else if (visible && leftScreen[0]) {
            leftScreen[0] = false
            handedOff[0] = false
            if (live && shiftWanted) reload += 1
            else if (live) {
                player.seekToDefaultPosition()
                player.prepare()
            }
            player.play()
        }
    }

    // Phone: the picture takes the whole screen while playing. A swipe from the edge brings the bars back.
    if (phone) {
        DisposableEffect(Unit) {
            val window = (context as? Activity)?.window
            if (window != null) {
                if (Build.VERSION.SDK_INT >= 30) {
                    window.insetsController?.let {
                        it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        it.hide(WindowInsets.Type.systemBars())
                    }
                } else {
                    @Suppress("DEPRECATION")
                    window.decorView.systemUiVisibility =
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                            View.SYSTEM_UI_FLAG_FULLSCREEN or
                            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                }
            }
            onDispose {
                if (window != null) {
                    if (Build.VERSION.SDK_INT >= 30) {
                        window.insetsController?.show(WindowInsets.Type.navigationBars())
                    } else {
                        @Suppress("DEPRECATION")
                        window.decorView.systemUiVisibility = 0
                    }
                }
            }
        }
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // A held ◀ or ▶ winds a film, with none of its repeats left out, unless it is moving along the buttons.
    SideEffect { HeldKeys.fast = !live && !controls }
    DisposableEffect(Unit) { onDispose { HeldKeys.fast = false } }

    Box(
        Modifier.fillMaxSize()
            .background(Color.Black)
            .then(
                Modifier.testTag("player").focusRequester(focus).focusable().onPreviewKeyEvent { e ->
                    val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    // Sent again by the remote because the button is still down.
                    val again = e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount > 0
                    if (!again && e.type == KeyEventType.KeyDown) awake()
                    // Carry on, start again or another stream: ▲ ▼ along them, OK picks.
                    if ((resumeAsk != null || appOffer != null) && resumeChoices.isNotEmpty()) {
                        val dpad =
                            ok ||
                                e.key in
                                    listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
                        if (!dpad) return@onPreviewKeyEvent false
                        if (e.type == KeyEventType.KeyDown)
                            when (e.key) {
                                Key.DirectionUp -> resumeRow = (resumeRow - 1).coerceAtLeast(0)
                                Key.DirectionDown -> resumeRow = (resumeRow + 1).coerceAtMost(resumeChoices.size - 1)
                                Key.DirectionLeft,
                                Key.DirectionRight -> {}
                                else -> if (!again) resumeChoices.getOrNull(resumeRow)?.second?.invoke()
                            }
                        return@onPreviewKeyEvent true
                    }
                    // The next episode counting down: OK starts it now.
                    if (upNext >= 0 && ok) {
                        if (e.type == KeyEventType.KeyDown && !again) go(upNext)
                        return@onPreviewKeyEvent true
                    }
                    // Carrying on, nothing else up: OK starts from the beginning instead.
                    if (offerStart && skipNow == null && ok && !controls && !options) {
                        if (e.type == KeyEventType.KeyDown) {
                            player.seekTo(0)
                            offerStart = false
                        }
                        return@onPreviewKeyEvent true
                    }
                    // Skip intro / Skip recap showing, nothing else up: OK skips it.
                    if (skipNow != null && ok && !controls && !options) {
                        if (e.type == KeyEventType.KeyDown) skip()
                        return@onPreviewKeyEvent true
                    }
                    // The Streams list: ▲ ▼ along it, OK plays that one.
                    if (streamsOpen) {
                        val dpad =
                            ok ||
                                e.key in
                                    listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
                        if (!dpad) return@onPreviewKeyEvent false
                        if (e.type == KeyEventType.KeyDown) {
                            val all = streamsAt(index)
                            when (e.key) {
                                Key.DirectionUp -> streamsPick = (streamsPick - 1).coerceAtLeast(0)
                                Key.DirectionDown -> streamsPick = (streamsPick + 1).coerceAtMost(all.size - 1)
                                Key.DirectionLeft,
                                Key.DirectionRight -> {}
                                else ->
                                    if (!again) {
                                        if (streamsPick != stream) change(streamsPick, null)
                                        streamsOpen = false
                                    }
                            }
                        }
                        return@onPreviewKeyEvent true
                    }
                    // The Options panel: ▲ ▼ move along its rows, OK changes the row, ◀ ▶ move the sound sync.
                    if (options) {
                        val dpad =
                            ok ||
                                e.key in
                                    listOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
                        if (!dpad) return@onPreviewKeyEvent false
                        if (e.type == KeyEventType.KeyDown) {
                            when (e.key) {
                                Key.DirectionUp -> optionRow = (optionRow - 1).coerceAtLeast(0)
                                Key.DirectionDown -> optionRow = (optionRow + 1).coerceAtMost(optionRows.size - 1)
                                Key.DirectionLeft,
                                Key.DirectionRight ->
                                    if (optionRow == 2)
                                        setSync(
                                            syncMs +
                                                if (e.key == Key.DirectionRight) SoundSync.STEP_MS
                                                else -SoundSync.STEP_MS
                                        )
                                    else if (optionRow == 10) subSooner(e.key == Key.DirectionLeft)
                                else -> if (!again) optionAct(optionRow)
                            }
                        }
                        return@onPreviewKeyEvent true
                    }
                    // The remote's number keys: a channel by its number in the list, live only.
                    val digit = digitOf(e.nativeKeyEvent.keyCode)
                    if (live && digit >= 0) {
                        if (e.type == KeyEventType.KeyDown && typed.length < 4) typed += digit
                        return@onPreviewKeyEvent true
                    }
                    // The list of channels: ▲ ▼ along it, CH+ CH− a page at a time, OK watches, ▶ puts it away.
                    if (channelList) {
                        val moves =
                            listOf(
                                Key.DirectionUp,
                                Key.DirectionDown,
                                Key.DirectionLeft,
                                Key.DirectionRight,
                                Key.ChannelUp,
                                Key.ChannelDown,
                            )
                        if (!ok && e.key !in moves) return@onPreviewKeyEvent false
                        if (e.type == KeyEventType.KeyDown) {
                            val last = headerRows + shownItems.size - 1
                            when (e.key) {
                                Key.DirectionUp -> listPick = (listPick - 1).coerceAtLeast(0)
                                Key.DirectionDown -> listPick = (listPick + 1).coerceAtMost(last)
                                Key.ChannelUp -> listPick = (listPick - LIST_PAGE).coerceAtLeast(0)
                                Key.ChannelDown -> listPick = (listPick + LIST_PAGE).coerceAtMost(last)
                                Key.DirectionRight -> channelList = false
                                Key.DirectionLeft -> {}
                                else -> if (!again) pickInList(listPick)
                            }
                        }
                        return@onPreviewKeyEvent true
                    }
                    val buttonsUp = controls && (nameVisible || note != null) && buttons.isNotEmpty()
                    // Held down, OK presses a button once. Pressed again and again, Picture ran through every stream
                    // of a channel in a second. Only winding goes on for as long as OK is held.
                    if (ok && again && heldKey[0] != e.key) return@onPreviewKeyEvent true
                    // Winding: the rewind and fast-forward keys, OK on a wind button, and for a film left and right.
                    // A press winds one step when it is let go; held down, it winds faster and faster until let go.
                    val windDir =
                        when {
                            !canWind -> 0
                            e.key == Key.MediaRewind -> -1
                            e.key == Key.MediaFastForward -> 1
                            buttonsUp && e.key in listOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter) ->
                                buttons[pickNow()].seek
                            !live && !buttonsUp && e.key == Key.DirectionLeft -> -1
                            !live && !buttonsUp && e.key == Key.DirectionRight -> 1
                            else -> 0
                        }
                    if (windDir != 0 || (e.type == KeyEventType.KeyUp && heldKey[0] == e.key)) {
                        if (e.type == KeyEventType.KeyDown) {
                            val repeats = e.nativeKeyEvent.repeatCount
                            if (repeats == 0) {
                                heldKey[0] = e.key
                                held = 0L
                                heldSpeed = 1
                            } else if (heldKey[0] == e.key) {
                                heldSpeed = windSpeed(repeats)
                                held += windDir * (windStep / 4) * heldSpeed
                                showName += 1
                            }
                        } else if (e.type == KeyEventType.KeyUp && heldKey[0] == e.key) {
                            val dir = if (windDir != 0) windDir else if (held < 0) -1 else 1
                            windBy(if (held == 0L) dir * windStep else held)
                            heldKey[0] = null
                            held = 0L
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        // Live: up and down change channel. Anything else: they bring up the buttons.
                        Key.DirectionUp,
                        Key.ChannelUp,
                        Key.DirectionDown,
                        Key.ChannelDown -> {
                            if (live) {
                                // Held down, a few channels a second, so it can be stopped on one.
                                val now = SystemClock.uptimeMillis()
                                if (again && now - steppedAt[0] < 300) return@onPreviewKeyEvent true
                                steppedAt[0] = now
                                if (items.size > 1)
                                    go(
                                        if (e.key == Key.DirectionUp || e.key == Key.ChannelUp) (index + 1) % items.size
                                        else (index - 1 + items.size) % items.size
                                    )
                            } else {
                                if (!buttonsUp) showButtons()
                                showName += 1
                            }
                            true
                        }
                        // OK brings up the buttons; with them up, OK presses the one the remote is on.
                        Key.DirectionCenter,
                        Key.Enter,
                        Key.NumPadEnter -> {
                            if (buttonsUp) buttons[pickNow()].act() else showButtons()
                            // Options opens its own panel, in place of the box.
                            if (!options) showName += 1
                            true
                        }
                        Key.Menu,
                        Key.MediaRecord -> {
                            if (live) toggleRecording()
                            live
                        }
                        Key.MediaPlayPause,
                        Key.MediaPlay,
                        Key.MediaPause -> {
                            togglePause()
                            showName += 1
                            true
                        }
                        // Rewind on a live channel with no copy kept: the programme from its start, through catch-up.
                        Key.MediaRewind -> {
                            fromStart?.invoke()
                            true
                        }
                        Key.MediaFastForward -> true
                        Key.MediaPrevious -> {
                            if (live) fromStart?.invoke()
                            else {
                                player.seekTo(0)
                                showName += 1
                            }
                            true
                        }
                        // With the buttons up, left and right move along them.
                        Key.DirectionLeft,
                        Key.DirectionRight ->
                            if (buttonsUp) {
                                pickAt(
                                    (pickNow() + if (e.key == Key.DirectionLeft) -1 else 1).coerceIn(
                                        0,
                                        buttons.size - 1,
                                    )
                                )
                                showName += 1
                                true
                            } else {
                                // Live: ◀ goes to the Live TV list, on this channel; ▶ brings up the buttons.
                                if (live && e.key == Key.DirectionRight) {
                                    if (!again) {
                                        showButtons()
                                        showName += 1
                                    }
                                } else if (live && !again && (items.size > 1 || onChannels != null)) toChannels()
                                true
                            }
                        else -> false
                    }
                }
            )
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                pictureView(ctx).apply {
                    this.player = player
                    isFocusable = false
                    // Nothing inside the picture may take the remote from KueTV's own keys.
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    keepScreenOn = true
                    // Subtitles: as chosen in Settings › Watching (large white letters on a dark band to begin with).
                    subs.put(this)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                }
            },
            update = { it.resizeMode = PictureShape.mode(shape) },
        )
        // Sound only: the picture is off.
        if (soundOnly) {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                Text("Sound only  ·  Options › Picture to bring it back", color = Color(0xFFB9C2D3), fontSize = 21.sp)
            }
        }
        if (phone && !live) {
            // A tap on the picture brings up the box and its buttons. A long swipe down makes it a small picture in the
            // corner; a long swipe up closes it.
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        var up = 0f
                        var across = 0f
                        detectDragGestures(
                            onDragStart = {
                                up = 0f
                                across = 0f
                            },
                            onDragEnd = {
                                val far = size.height / 4f
                                if (abs(up) > abs(across) * 1.5f) {
                                    if (up >= far) Pip.shrink(context) else if (up <= -far) onClose()
                                }
                            },
                        ) { _, by ->
                            up += by.y
                            across += by.x
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                awake()
                                if (nameVisible) {
                                    nameVisible = false
                                    controls = false
                                } else {
                                    controls = true
                                    showName += 1
                                }
                            }
                        )
                    }
            )
        }
        if (phone && live) {
            // A clear sheet over the picture that takes the touches: swipe to change channel, tap for the name.
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(items.size) {
                        var up = 0f
                        var across = 0f
                        detectDragGestures(
                            onDragStart = {
                                up = 0f
                                across = 0f
                            },
                            onDragEnd = {
                                val far = 60.dp.toPx()
                                val versions = items.getOrNull(index)?.streams?.size ?: 0
                                if (abs(up) >= abs(across)) {
                                    // Up and down: the next channel, or the one before.
                                    if (items.size > 1 && up <= -far) go((index + 1) % items.size)
                                    else if (items.size > 1 && up >= far) go((index - 1 + items.size) % items.size)
                                } else {
                                    // Sideways: right for a better version, left for a lighter one.
                                    if (across >= far && stream > 0) change(stream - 1, null)
                                    else if (across <= -far && stream < versions - 1) change(stream + 1, null)
                                }
                            },
                        ) { _, by ->
                            up += by.y
                            across += by.x
                        }
                    }
                    // A tap brings the box up, or puts it away when it is up.
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                if (nameVisible) {
                                    nameVisible = false
                                    controls = false
                                } else showName += 1
                            }
                        )
                    }
            )
        }
        // In the small picture-in-picture window: the picture only.
        if (!Pip.inPip) {
            val title = items.getOrNull(index)?.name.orEmpty()
            if (nameVisible || note != null) {
                Column(
                    Modifier.align(Alignment.BottomStart)
                        .padding(if (phone) 16.dp else 36.dp)
                        .belowSubtitles(subs)
                        .fillMaxWidth()
                        .background(Color(0xE60E1626), RoundedCornerShape(12.dp))
                        // Phone: a tap on the box (not on a button) puts it away.
                        .then(
                            if (phone)
                                Modifier.pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = {
                                            nameVisible = false
                                            controls = false
                                        }
                                    )
                                }
                            else Modifier
                        )
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
                    val soft = Color(0xFFB9C2D3)
                    // The name across the box, with the time at the far right. The keys are on a line of their own
                    // under it, so the name has the room.
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                title,
                                color = Color.White,
                                fontSize = if (phone) 20.sp else 26.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            // Whose version is playing, for a channel that comes in more than one country's.
                            versionNow
                                ?.place
                                ?.ifEmpty { null }
                                ?.let { place ->
                                    Text(
                                        place,
                                        color = Color.Black,
                                        fontSize = if (phone) 15.sp else 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier =
                                            Modifier.padding(start = 12.dp)
                                                .background(Color(0xFFFFD23F), RoundedCornerShape(6.dp))
                                                .padding(horizontal = 8.dp, vertical = 1.dp),
                                    )
                                }
                        }
                        // Catch-up: the time it was on air at this point in the programme.
                        items.getOrNull(index)?.airedFromMs?.let { aired ->
                            Text(
                                "  ·  aired " + clock.format(Date(aired + player.currentPosition)),
                                color = soft,
                                fontSize = 18.sp,
                                maxLines = 1,
                            )
                        }
                        Text(
                            "   " + clock.format(Date(clockNow)),
                            color = soft,
                            fontSize = if (phone) 17.sp else 21.sp,
                            maxLines = 1,
                        )
                    }
                    // The keys, small, on a TV while the buttons aren't in use.
                    if (!phone && !controls) {
                        Text(
                            if (live)
                                "OK buttons  ·  ▲ ▼ channel" +
                                    (if (items.size > 1 || onChannels != null) "  ·  ◀ channels" else "") +
                                    "  ·  ≡ record"
                            else "OK buttons  ·  ◀ ▶ wind, hold to go faster",
                            color = soft,
                            fontSize = 14.sp,
                            maxLines = 1,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    // TV: what is on now and what is on next side by side, so the box is less tall. A long title
                    // scrolls along, and a long description scrolls up through three lines by itself.
                    if (!phone && (onNow != null || nextUp != null)) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            listOf("Now" to onNow, "Next" to nextUp).forEach { (word, p) ->
                                Column(Modifier.weight(1f)) {
                                    if (p != null) {
                                        Text(
                                            word +
                                                " · " +
                                                clock.format(Date(p.startMs)) +
                                                " to " +
                                                clock.format(Date(p.stopMs)),
                                            color = Color(0xFFFFD23F),
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                        )
                                        Text(
                                            p.title.ifBlank { "No title" },
                                            color = Color.White,
                                            fontSize = 21.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            modifier =
                                                Modifier.basicMarquee(
                                                    iterations = Int.MAX_VALUE,
                                                    initialDelayMillis = 2_000,
                                                ),
                                        )
                                        if (p.description.isNotBlank()) AutoScrollText(p.description, soft, 18.sp, 3)
                                    }
                                }
                            }
                        }
                    }
                    // Phone: smaller, and cut short, so the box doesn't fill the screen upright or on its side. The
                    // plain Text here, because KueTV's own text lets lines run on uncut on a phone.
                    val sideways =
                        phone &&
                            LocalConfiguration.current.let {
                                it.screenWidthDp > it.screenHeightDp
                            }
                    if (phone && onNow != null) {
                        androidx.compose.material3.Text(
                            "Now · " +
                                clock.format(Date(onNow.startMs)) +
                                " to " +
                                clock.format(Date(onNow.stopMs)) +
                                " · " +
                                onNow.title.ifBlank { "No title" },
                            color = Color(0xFFFFD23F),
                            fontSize = Sizes.here(16.sp),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        if (onNow.description.isNotBlank())
                            androidx.compose.material3.Text(
                                onNow.description,
                                color = soft,
                                fontSize = Sizes.here(14.sp),
                                lineHeight = 1.25.em,
                                maxLines = if (sideways) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                    }
                    if (phone && nextUp != null) {
                        androidx.compose.material3.Text(
                            "Next · " +
                                clock.format(Date(nextUp.startMs)) +
                                " · " +
                                nextUp.title.ifBlank { "No title" },
                            color = Color.White,
                            fontSize = Sizes.here(14.sp),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    // A film, a recording or catch-up: how far through, along a bar. On a phone the bar can be tapped
                    // or dragged.
                    if (!live) {
                        tick
                        val length = player.duration.takeIf { it > 0 }
                        val at =
                            (player.currentPosition + held).coerceAtLeast(0L).let {
                                if (length != null) it.coerceAtMost(length) else it
                            }
                        val clockOf: (Long) -> String = { ms ->
                            val sec = ms / 1000
                            if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60)
                            else "%d:%02d".format(sec / 60, sec % 60)
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(clockOf(at), color = Color.White, fontSize = 16.sp)
                            Box(
                                Modifier.weight(1f)
                                    .padding(horizontal = 12.dp)
                                    .height(if (phone) 22.dp else 8.dp)
                                    .then(
                                        if (phone && length != null)
                                            Modifier.pointerInput(length) {
                                                detectTapGestures { p ->
                                                    player.seekTo((length * (p.x / size.width)).toLong())
                                                    showName += 1
                                                }
                                            }
                                        else Modifier
                                    ),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Box(
                                    Modifier.fillMaxWidth()
                                        .height(8.dp)
                                        .background(Color(0x44FFFFFF), RoundedCornerShape(4.dp))
                                )
                                if (length != null)
                                    Box(
                                        Modifier.fillMaxWidth((at.toFloat() / length).coerceIn(0f, 1f))
                                            .height(8.dp)
                                            .background(Color(0xFFFFD23F), RoundedCornerShape(4.dp))
                                    )
                            }
                            Text(
                                if (length != null) "-" + clockOf((length - at).coerceAtLeast(0)) else "",
                                color = soft,
                                fontSize = 16.sp,
                            )
                        }
                    }
                    moved?.let {
                        Text(it, color = Color(0xFFFFD23F), fontSize = 21.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                    note?.let {
                        Text(it, color = Color(0xFFFFD23F), fontSize = 21.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                    // The bottom of the box, across its whole width: the buttons, each with how things stand for it
                    // written just above it, and the LIVE button on the right. On a TV the remote moves onto them with
                    // OK.
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                        Row(
                            Modifier.weight(1f)
                                .then(if (phone) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                            horizontalArrangement = Arrangement.spacedBy(if (phone) 14.dp else 6.dp),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            // Names too wide for their button go on two lines, on all of them alike.
                            val lines =
                                if (if (phone) buttons.any { it.label.length > 10 } else buttons.size > 8) 2 else 1
                            buttons.forEachIndexed { i, b ->
                                if (b.icon == Icon.LIVE) return@forEachIndexed
                                val on = !phone && controls && i == pickNow()
                                val touch =
                                    if (!phone) Modifier
                                    else
                                        Modifier.pointerInput(b.label) {
                                            if (b.seek == 0) {
                                                detectTapGestures(
                                                    onTap = {
                                                        b.act()
                                                        if (!options) showName += 1
                                                    }
                                                )
                                            } else {
                                                detectTapGestures(
                                                    onPress = {
                                                        // Held: wind faster and faster until let go. A quick tap winds
                                                        // one step.
                                                        held = 0L
                                                        val winding = windScope.launch {
                                                            delay(400)
                                                            var n = 0
                                                            while (true) {
                                                                heldSpeed = windSpeed(n)
                                                                held += b.seek * (windStep / 4) * heldSpeed
                                                                showName += 1
                                                                n++
                                                                delay(50)
                                                            }
                                                        }
                                                        tryAwaitRelease()
                                                        winding.cancel()
                                                        if (held == 0L) b.act() else windBy(held)
                                                        held = 0L
                                                    }
                                                )
                                            }
                                        }
                                // Winding with this button held: how far, and how fast, in place of its usual note.
                                val winding = held != 0L && b.seek != 0 && (held < 0) == (b.seek < 0)
                                val status =
                                    if (winding) windWords(held) + if (heldSpeed > 1) " ×$heldSpeed" else ""
                                    else b.status
                                Column(
                                    (if (phone) Modifier.width(84.dp) else Modifier.weight(1f)).then(touch),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    // Kept the same height on every button, so the pictures line up.
                                    Box(
                                        Modifier.fillMaxWidth().height(34.dp),
                                        contentAlignment = Alignment.BottomCenter,
                                    ) {
                                        if (status.isNotEmpty()) {
                                            Text(
                                                status,
                                                color =
                                                    if (winding) Color(0xFFFFD23F)
                                                    else if (b.icon == Icon.STOP) Color(0xFFE5534B) else soft,
                                                fontSize = 12.sp,
                                                fontWeight = if (winding) FontWeight.Bold else FontWeight.Normal,
                                                lineHeight = 1.25.em,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }
                                    Box(
                                        Modifier.padding(top = 4.dp)
                                            .size(if (phone) 50.dp else 52.dp)
                                            .background(if (on) Color(0xFFFFD23F) else Color(0xFF16213A), CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        ButtonIcon(b, if (on) Color.Black else Color.White)
                                    }
                                    Text(
                                        b.label,
                                        color = if (on) Color(0xFFFFD23F) else Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                                        lineHeight = 1.15.em,
                                        minLines = lines,
                                        maxLines = lines,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                            }
                        }
                        // LIVE: red while at live; behind live it says GO LIVE, and choosing it jumps to what is on
                        // now.
                        val liveControl = buttons.lastOrNull { it.icon == Icon.LIVE }
                        if (liveControl != null) {
                            Spacer(Modifier.width(16.dp))
                            val atLive = !(isBehind || paused)
                            val liveOn = !phone && controls && pickNow() == buttons.indexOf(liveControl)
                            Text(
                                liveControl.label,
                                color = if (liveOn) Color.Black else Color.White,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier =
                                    Modifier.padding(bottom = 20.dp)
                                        .background(
                                            when {
                                                liveOn -> Color(0xFFFFD23F)
                                                atLive -> OnAir
                                                else -> Raised
                                            },
                                            RoundedCornerShape(12.dp),
                                        )
                                        .then(
                                            if (phone)
                                                Modifier.clickable {
                                                    liveControl.act()
                                                    showName += 1
                                                }
                                            else Modifier
                                        )
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    }
                    if (phone && live && items.size > 1)
                        Text(
                            "Swipe up or down to change channel",
                            color = soft,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    if (phone && !live)
                        androidx.compose.material3.Text(
                            "Swipe down for a small picture  ·  up to close",
                            color = soft,
                            fontSize = Sizes.here(14.sp),
                            maxLines = 1,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                }
            }
            // Phone: Close, and Small (the picture in a corner), at the top right of the screen, away from the box.
            if (phone && (nameVisible || note != null)) {
                Row(
                    Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (Pip.can(context)) TopPill(null, "Small") { Pip.shrink(context) }
                    TopPill(KueSettings.Icons.CROSS, "Close", onClose)
                }
            }
            // A channel number being typed, large, in the top right corner.
            if (typed.isNotEmpty()) {
                Text(
                    typed,
                    color = Color.White,
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Bold,
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .padding(if (phone) 16.dp else 36.dp)
                            .background(Color(0xE60E1626), RoundedCornerShape(12.dp))
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            // The list of channels, down the left of the picture.
            if (channelList) {
                Column(
                    Modifier.align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .padding(if (phone) 12.dp else 24.dp)
                        .width(if (phone) 300.dp else 440.dp)
                        .background(Color(0xF00E1626), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
                    ) {
                        Text(
                            "Channels",
                            color = Color.White,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        if (phone) PlayerChip("Close") { channelList = false }
                    }
                    if (!phone)
                        Text(
                            "▲ ▼ move  ·  CH+ CH− a page  ·  OK watch  ·  ▶ close",
                            color = Color(0xFFB9C2D3),
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
                        )
                    LazyColumn(Modifier.fillMaxWidth().weight(1f), state = listState) {
                        // The lists to switch to.
                        this.items(headerRows) { h ->
                            val on = !phone && h == listPick
                            val name = if (h == 0) "This list" else lists[h - 1].first
                            Text(
                                (if (shownList == h - 1) "● " else "") + name,
                                color = if (on) Color.Black else Color(0xFFFFD23F),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .padding(vertical = 2.dp)
                                        .background(
                                            if (on) Color(0xFFFFD23F) else Color.Transparent,
                                            RoundedCornerShape(8.dp),
                                        )
                                        .then(if (phone) Modifier.clickable { pickInList(h) } else Modifier)
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                        this.items(shownItems.size) { i ->
                            val on = !phone && headerRows + i == listPick
                            val playing = shownList < 0 && i == index
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .background(
                                        if (on) Color(0xFFFFD23F) else if (playing) Raised else Color.Transparent,
                                        RoundedCornerShape(8.dp),
                                    )
                                    .then(if (phone) Modifier.clickable { pickInList(headerRows + i) } else Modifier)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    (i + 1).toString(),
                                    color = if (on) Color.Black else Color(0xFFB9C2D3),
                                    fontSize = 16.sp,
                                    modifier = Modifier.width(52.dp),
                                )
                                Text(
                                    (if (playing) "▶ " else "") + shownItems[i].name,
                                    color = if (on) Color.Black else Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = if (on || playing) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            // Left part way through: carry on, from the beginning, or another stream.
            if ((resumeAsk != null || appOffer != null) && resumeChoices.isNotEmpty()) {
                Column(
                    Modifier.align(Alignment.Center)
                        .padding(16.dp)
                        .then(if (phone) Modifier.fillMaxWidth() else Modifier.width(520.dp))
                        .background(Color(0xF00E1626), RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        items.getOrNull(index)?.name.orEmpty(),
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                    )
                    Text(
                        if (appOffer != null) "Not playing well here."
                        else if (nod != null)
                            "You were part way through this, but nobody had pressed a button for a good while before."
                        else "You were part way through this.",
                        color = Color(0xFFB9C2D3),
                        fontSize = 16.sp,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    resumeChoices.forEachIndexed { i, (label, act) ->
                        val lit = !phone && i == resumeRow
                        Text(
                            label,
                            color = if (lit) Color.Black else Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (lit) Color(0xFFFFD23F) else Color(0x22FFFFFF))
                                    .clickable(onClick = act)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }
            // Start from the beginning, on the right, for a few seconds after carrying on.
            if (offerStart && skipNow == null && upNext < 0 && !options) {
                Row(
                    Modifier.align(Alignment.CenterEnd)
                        .padding(end = if (phone) 16.dp else 48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFFFFD23F))
                        .clickable(onClickLabel = "Start from the beginning") {
                            player.seekTo(0)
                            offerStart = false
                        }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Start from the beginning",
                        color = Color.Black,
                        fontSize = if (phone) 17.sp else 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    if (!phone && !controls)
                        Text(
                            "  ·  OK",
                            color = SoftOnYellow,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                }
            }
            // Skip intro / Skip recap, on the right, clear of the controls.
            skipNow?.let { part ->
                if (upNext < 0 && !options) {
                    Row(
                        Modifier.align(Alignment.CenterEnd)
                            .padding(end = if (phone) 16.dp else 48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFFFFD23F))
                            .clickable(onClickLabel = part.label, onClick = skip)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            part.label,
                            color = Color.Black,
                            fontSize = if (phone) 17.sp else 21.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        if (!phone && !controls)
                            Text(
                                "  ·  OK",
                                color = SoftOnYellow,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                    }
                }
            }
            // The next episode or programme, counting down in the top right corner.
            if (upNext >= 0) {
                Column(
                    Modifier.align(Alignment.TopEnd)
                        .padding(if (phone) 16.dp else 36.dp)
                        .widthIn(max = 460.dp)
                        .background(Color(0xF00E1626), RoundedCornerShape(12.dp))
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Text("Next", color = Color(0xFFFFD23F), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        items.getOrNull(upNext)?.name.orEmpty(),
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (upNextIn > 0) "Starts in $upNextIn s" else "OK to play it",
                        color = Color(0xFFB9C2D3),
                        fontSize = 18.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    if (phone) {
                        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PlayerChip("Play now", main = true) { go(upNext) }
                            PlayerChip("Stay here") { upNext = -1 }
                        }
                    } else {
                        Text(
                            "OK play now  ·  BACK stay here",
                            color = Color(0xFFB9C2D3),
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
            // Streams: every stream of the film with what its add-on says about it, the one playing marked.
            if (streamsOpen) {
                val all = streamsAt(index)
                Column(
                    Modifier.align(if (phone) Alignment.BottomCenter else Alignment.CenterEnd)
                        .padding(if (phone) 16.dp else 36.dp)
                        .then(
                            if (phone)
                                Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())
                            else Modifier.width(560.dp)
                        )
                        .background(Color(0xF00E1626), RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Streams",
                            color = Color.White,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f).padding(start = 6.dp, bottom = 4.dp),
                        )
                        if (phone) PlayerChip("Close") { streamsOpen = false }
                    }
                    val window = 5
                    val first =
                        if (phone) 0 else (streamsPick - window / 2).coerceIn(0, (all.size - window).coerceAtLeast(0))
                    val shown = if (phone) all.indices else first until minOf(all.size, first + window)
                    if (!phone && first > 0)
                        Text(
                            "▲ more",
                            color = Color(0xFFB9C2D3),
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    for (i in shown) {
                        val s = all[i]
                        val info = s.info
                        val on = !phone && i == streamsPick
                        val ink = if (on) Color.Black else Color.White
                        val soft = if (on) SoftOnYellow else Color(0xFFB9C2D3)
                        Column(
                            Modifier.fillMaxWidth()
                                .background(if (on) Color(0xFFFFD23F) else Color(0xFF16213A), RoundedCornerShape(12.dp))
                                .then(
                                    if (phone)
                                        Modifier.clickable {
                                            if (i != stream) change(i, null)
                                            streamsOpen = false
                                        }
                                    else Modifier
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (i == stream)
                                    Text(
                                        "▶",
                                        color = if (on) Color.Black else Color(0xFFFFD23F),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                val badges = info?.badges.orEmpty().ifEmpty { listOf(s.label) }
                                // Badges in a line, as many as fit; the first one, how sharp it is, stands out.
                                Row(
                                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    badges.forEachIndexed { b, text ->
                                        Text(
                                            text,
                                            color = if (b == 0) Color.Black else ink,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            modifier =
                                                Modifier.background(
                                                        if (b == 0) (if (on) Color.White else Color(0xFFFFD23F))
                                                        else if (on) Color(0x33000000) else Raised,
                                                        RoundedCornerShape(6.dp),
                                                    )
                                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                            val line = info?.line.orEmpty()
                            if (line.isNotBlank())
                                Text(
                                    line,
                                    color = soft,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            if (info != null && info.file.isNotBlank())
                                Text(
                                    info.file,
                                    color = soft,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                        }
                    }
                    if (!phone && first + window < all.size)
                        Text(
                            "▼ more",
                            color = Color(0xFFB9C2D3),
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    if (!phone)
                        Text(
                            "OK play this one  ·  BACK close",
                            color = Color(0xFFB9C2D3),
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 6.dp, top = 2.dp),
                        )
                }
            }
            // Options: the sound, the picture's shape and the sound sync, on the right of the screen.
            if (options) {
                Column(
                    Modifier.align(if (phone) Alignment.BottomCenter else Alignment.CenterEnd)
                        .padding(if (phone) 16.dp else 36.dp)
                        .then(
                            if (phone)
                                Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState())
                            else Modifier.width(480.dp)
                        )
                        .background(Color(0xF00E1626), RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "Options",
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 6.dp, bottom = 4.dp),
                    )
                    // On a TV, seven rows at a time, moving with the remote; on a phone, all of them, scrolling.
                    val window = 7
                    val first =
                        if (phone) 0
                        else (optionRow - window / 2).coerceIn(0, (optionRows.size - window).coerceAtLeast(0))
                    val shownRows =
                        if (phone) optionRows.indices else first until minOf(optionRows.size, first + window)
                    if (!phone && first > 0)
                        Text(
                            "▲ more",
                            color = Color(0xFFB9C2D3),
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    for (i in shownRows) {
                        val words = optionRows[i]
                        val on = !phone && i == optionRow
                        Column(
                            Modifier.fillMaxWidth()
                                .testTag(if (on) "option on" else "option")
                                .background(if (on) Color(0xFFFFD23F) else Color(0xFF16213A), RoundedCornerShape(12.dp))
                                .then(if (phone) Modifier.clickable { optionAct(i) } else Modifier)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    words,
                                    color = if (on) Color.Black else Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (phone && i == 2) {
                                    PlayerChip("−") { setSync(syncMs - SoundSync.STEP_MS) }
                                    Spacer(Modifier.width(8.dp))
                                    PlayerChip("+") { setSync(syncMs + SoundSync.STEP_MS) }
                                }
                                if (phone && i == 10) {
                                    PlayerChip("−") { subSooner(true) }
                                    Spacer(Modifier.width(8.dp))
                                    PlayerChip("+") { subSooner(false) }
                                }
                            }
                            Text(
                                optionHints[i],
                                color = if (on) Color.Black else Color(0xFFB9C2D3),
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (!phone && first + window < optionRows.size)
                        Text(
                            "▼ more",
                            color = Color(0xFFB9C2D3),
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    if (!phone)
                        Text(
                            "BACK close",
                            color = Color(0xFFB9C2D3),
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 6.dp, top = 2.dp),
                        )
                    else PlayerChip("Close") { options = false }
                }
            }
            if (recording) {
                Text(
                    "● REC",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier =
                        Modifier.align(Alignment.TopEnd)
                            .padding(if (phone) 16.dp else 36.dp)
                            .background(OnAir.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/**
 * The small TV's one player, shared by every place the small TV shows, so it plays on while moving between sections.
 * Stopped when the full-screen player opens or no small TV has shown for a moment; replaced when the channel changes.
 */
@OptIn(UnstableApi::class)
object SharedMini {
    private var player: ExoPlayer? = null
    private var address: String? = null
    private var users = 0
    // The full-screen player, taken over: once stopped it can't simply start again (its pause-and-rewind and recording
    // parts are closed), so it is let go instead.
    private var adopted = false
    /** Goes up when the player is let go, so a small TV still showing takes a fresh one. */
    var generation by mutableIntStateOf(0)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val idle = Runnable { halt() }

    /** The provider in use, so a small TV with no picture can say how many of its screens are in use. */
    @Volatile var account: Account? = null

    private fun halt() {
        if (adopted) Report.note("Small TV", "let go of full screen's player")
        if (adopted) {
            player?.release()
            player = null
            address = null
            adopted = false
            generation++
        } else player?.stop()
    }

    fun take(context: Context, url: String): ExoPlayer {
        main.removeCallbacks(idle)
        users++
        val now = player
        if (now != null && address == url) return now
        if (now != null && adopted)
            Report.note("Small TV", "full screen's player not used: the small TV wants another address")
        now?.release()
        adopted = false
        return lightPlayer(context.applicationContext, url).also {
            player = it
            address = url
        }
    }

    /** Takes over the full-screen player as it plays [url], so the small TV carries on with it. */
    fun adopt(full: ExoPlayer, url: String) {
        main.removeCallbacks(idle)
        if (player !== full) player?.release()
        player = full
        address = url
        adopted = true
        // A small TV already on screen picked its player before this ran (the screen is drawn before full screen's
        // player is closed), and that one has just been let go: every small TV takes this one instead.
        generation++
        // Why a taken-over player stops, for the Report.
        full.addListener(
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    if (player === full)
                        Report.note(
                            "Small TV",
                            "full screen's player stopped: " + error.errorCodeName + " · " + ErrorDetail.words(error),
                        )
                }
            }
        )
        // Nothing showing it until the small TV appears: stopped if none does in a moment.
        if (users == 0) main.postDelayed(idle, 3_000)
    }

    fun give() {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) {
            main.removeCallbacks(idle)
            main.postDelayed(idle, 1_500)
        }
    }

    fun stop() {
        main.removeCallbacks(idle)
        halt()
    }

    /**
     * The taken-over full-screen player has stopped (it can't start again: its other parts are closed). It is let go,
     * so the small TV takes a fresh player of its own. True when there was one to let go.
     */
    fun dropIfDeadAdopted(p: ExoPlayer): Boolean {
        if (!adopted || player !== p || p.playbackState != Player.STATE_IDLE) return false
        halt()
        return true
    }
}

/**
 * The small TV: a live channel playing in a corner while the lists are browsed, on [SharedMini]'s player, which stops
 * when the full-screen one opens and when KueTV leaves the screen.
 */
@OptIn(UnstableApi::class)
@Composable
fun MiniTv(item: Playable, modifier: Modifier = Modifier, nameOnPicture: Boolean = false) {
    val context = LocalContext.current
    // The cloud recorder is on the provider's one connection: the small picture keeps off it.
    if (CloudRecorder.keepOff(context, item.url)) {
        Box(
            modifier.aspectRatio(16f / 9f).background(Looks.panel, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("● Recording", color = Looks.soft, fontSize = 18.sp)
        }
        return
    }
    val address = resolvedAddress(item.url) ?: return
    var retry by remember(address) { mutableIntStateOf(0) }
    // One small TV player shared by every section, so moving between them doesn't stop and restart it.
    val player = remember(address, SharedMini.generation) { SharedMini.take(context, address) }
    DisposableEffect(player) {
        // What the small TV's picture does, for the Report: it lost its picture (sound on) after taking over from full
        // screen, and these lines show where it stops.
        val tookOver = player.playbackState != Player.STATE_IDLE
        var frames = false
        if (tookOver)
            Report.note(
                "Small TV",
                "carrying on what was playing: " +
                    (player.videoFormat?.let { it.sampleMimeType + " " + it.width + "x" + it.height }
                        ?: "no picture format"),
            )
        val listener =
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    retry += 1
                }

                override fun onRenderedFirstFrame() {
                    if (!frames) Report.note("Small TV", "picture showing")
                    frames = true
                }

                override fun onSurfaceSizeChanged(width: Int, height: Int) {
                    Report.note("Small TV", "picture area now ${width}x$height")
                }
            }
        // Carried on from full screen: once the small area is ready, the picture decoder is started again onto it, or
        // the sound would carry on with no picture. The sound carries on throughout.
        val main0 = Handler(Looper.getMainLooper())
        val restartPicture = Runnable {
            if (player.playbackState == Player.STATE_IDLE) return@Runnable
            val before = player.trackSelectionParameters
            player.trackSelectionParameters = before.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
            // Back on a moment later: done at once, the player would only see the last of the two.
            main0.postDelayed(
                {
                    if (player.playbackState != Player.STATE_IDLE) {
                        player.trackSelectionParameters =
                            player.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                                .build()
                        Report.note("Small TV", "picture decoder started again onto the small TV")
                    }
                },
                300,
            )
        }
        if (tookOver) main0.postDelayed(restartPicture, 400)
        val details =
            object : AnalyticsListener {
                override fun onVideoDecoderInitialized(
                    eventTime: AnalyticsListener.EventTime,
                    decoderName: String,
                    initializedTimestampMs: Long,
                    initializationDurationMs: Long,
                ) {
                    Report.note("Small TV", "picture decoder started: $decoderName")
                }

                override fun onVideoCodecError(
                    eventTime: AnalyticsListener.EventTime,
                    videoCodecError: Exception,
                ) {
                    Report.note("Small TV", "picture decoder error: " + ErrorDetail.words(videoCodecError))
                }

                override fun onDroppedVideoFrames(
                    eventTime: AnalyticsListener.EventTime,
                    droppedFrames: Int,
                    elapsedMs: Long,
                ) {
                    if (!frames) Report.note("Small TV", "$droppedFrames pictures dropped in $elapsedMs ms")
                }
            }
        player.addListener(listener)
        player.addAnalyticsListener(details)
        val main = Handler(Looper.getMainLooper())
        val check = Runnable {
            if (!frames) {
                Report.note(
                    "Small TV",
                    "no picture 5 seconds after showing (" +
                        (if (tookOver) "carried on from full screen" else "started here") +
                        "); playing " +
                        player.isPlaying +
                        ", state " +
                        player.playbackState +
                        ", picture " +
                        (player.videoSize.width.toString() + "x" + player.videoSize.height) +
                        ", format " +
                        (player.videoFormat?.sampleMimeType ?: "none") +
                        ", loading " +
                        player.isLoading +
                        ", buffered " +
                        player.totalBufferedDuration / 1000 +
                        " s",
                )
                // In case the small TV is being turned away.
                askScreens("Small TV")
            }
        }
        main.postDelayed(check, 5_000)
        onDispose {
            main0.removeCallbacks(restartPicture)
            main.removeCallbacks(check)
            player.removeListener(listener)
            player.removeAnalyticsListener(details)
            SharedMini.give()
        }
    }
    val visible = Screen.visible
    LaunchedEffect(player, visible, retry) {
        if (!visible) {
            SharedMini.stop()
            return@LaunchedEffect
        }
        // Full screen's player, taken over but already stopped: a fresh one in its place (this one is let go).
        if (SharedMini.dropIfDeadAdopted(player)) return@LaunchedEffect
        // A few tries after a drop, a little apart, then it is left quiet rather than hammering the provider.
        if (retry > 5) return@LaunchedEffect
        if (retry > 0) delay(3_000)
        // Already playing (shown in another section a moment ago): it carries on as it is.
        if (retry == 0 && player.playbackState != Player.STATE_IDLE) return@LaunchedEffect
        player.seekToDefaultPosition()
        player.prepare()
        // The provider allows one screen, and counts the full-screen one as still in use for a few seconds after it
        // closes, so a small TV started then can sit waiting with nothing coming. Still nothing after 8 seconds: it
        // asks again, a few times, a little apart.
        delay(8_000)
        if (
            player.videoFormat == null &&
                player.audioFormat == null &&
                player.playbackState != Player.STATE_READY &&
                retry < 5
        ) {
            Report.note("Small TV", "nothing has come after 8 seconds; asking again (" + (retry + 1) + ")")
            player.stop()
            retry += 1
        }
    }
    // The remote can move onto it: OK plays the channel full screen, and Back comes back here.
    val link = LocalSmallTv.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .width(380.dp)
            .then(if (link.back != null) Modifier.focusRequester(link.back) else Modifier)
            .background(if (focused) Looks.accentColour else Color(0xFF16213A), shape)
            .onFocusChanged { focused = it.isFocused }
            .then(if (link.open != null) Modifier.clickable { link.open.invoke() } else Modifier)
            .padding(6.dp)
    ) {
        val picture: @Composable (Modifier) -> Unit = { m ->
            AndroidView(
                modifier = m,
                factory = { ctx ->
                    pictureView(ctx).apply {
                        isFocusable = false
                    }
                },
                update = { it.player = player },
                // Let go of the shared player when this small TV goes, so the next one shows the picture.
                onRelease = { it.player = null },
            )
        }
        if (nameOnPicture) {
            // Beside Movies' and Series' strip there is no room under the picture, so the channel's name sits across
            // the bottom of it.
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(8.dp))) {
                picture(Modifier.fillMaxSize())
                Text(
                    if (focused) "OK: full screen" else item.name,
                    color = Color.White,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold,
                    modifier =
                        Modifier.align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    1f to Color(0xCC000000),
                                )
                            )
                            .padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
                )
            }
        } else {
            picture(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            Text(
                if (focused) "OK: full screen" else item.name,
                color = if (focused) Color.Black else Color.White,
                fontSize = 18.sp,
                maxLines = 1,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/** The picture on one of the player's buttons, drawn plainly so it reads from across the room. */
@Composable
private fun ButtonIcon(b: Control, color: Color) {
    when (b.icon) {
        Icon.PICTURE,
        Icon.SUBS_ON,
        Icon.SUBS_OFF -> {
            // A word in a box: the picture's quality, or CC for subtitles (crossed through when off).
            val word = if (b.icon == Icon.PICTURE) b.badge.take(4).ifBlank { "HD" } else "CC"
            Box(contentAlignment = Alignment.Center) {
                Text(
                    word,
                    color = color,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier =
                        Modifier.border(2.dp, color, RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                )
                if (b.icon == Icon.SUBS_OFF) {
                    Canvas(Modifier.size(34.dp, 22.dp)) {
                        drawLine(
                            color,
                            Offset(0f, size.height),
                            Offset(size.width, 0f),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
        else ->
            Canvas(Modifier.size(26.dp)) {
                val w = size.width
                val h = size.height
                fun triangle(left: Float, right: Float, pointRight: Boolean) {
                    val path =
                        Path().apply {
                            if (pointRight) {
                                moveTo(left, h * 0.18f)
                                lineTo(right, h * 0.5f)
                                lineTo(left, h * 0.82f)
                            } else {
                                moveTo(right, h * 0.18f)
                                lineTo(left, h * 0.5f)
                                lineTo(right, h * 0.82f)
                            }
                            close()
                        }
                    drawPath(path, color)
                }
                when (b.icon) {
                    Icon.PLAY -> triangle(w * 0.24f, w * 0.86f, true)
                    Icon.SAID -> {
                        // What somebody says, as in a comic: a bubble with its tail, and two lines of words in it.
                        val bubble =
                            Path().apply {
                                moveTo(w * 0.2f, h * 0.12f)
                                lineTo(w * 0.8f, h * 0.12f)
                                quadraticTo(w * 0.94f, h * 0.12f, w * 0.94f, h * 0.26f)
                                lineTo(w * 0.94f, h * 0.56f)
                                quadraticTo(w * 0.94f, h * 0.7f, w * 0.8f, h * 0.7f)
                                lineTo(w * 0.48f, h * 0.7f)
                                lineTo(w * 0.24f, h * 0.92f)
                                lineTo(w * 0.24f, h * 0.7f)
                                lineTo(w * 0.2f, h * 0.7f)
                                quadraticTo(w * 0.06f, h * 0.7f, w * 0.06f, h * 0.56f)
                                lineTo(w * 0.06f, h * 0.26f)
                                quadraticTo(w * 0.06f, h * 0.12f, w * 0.2f, h * 0.12f)
                                close()
                            }
                        drawPath(bubble, color, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
                        val thick = 2.dp.toPx()
                        drawLine(
                            color,
                            Offset(w * 0.26f, h * 0.33f),
                            Offset(w * 0.74f, h * 0.33f),
                            thick,
                            StrokeCap.Round,
                        )
                        drawLine(
                            color,
                            Offset(w * 0.26f, h * 0.5f),
                            Offset(w * 0.58f, h * 0.5f),
                            thick,
                            StrokeCap.Round,
                        )
                    }
                    Icon.PAUSE -> {
                        drawRect(color, Offset(w * 0.22f, h * 0.18f), Size(w * 0.2f, h * 0.64f))
                        drawRect(color, Offset(w * 0.58f, h * 0.18f), Size(w * 0.2f, h * 0.64f))
                    }
                    Icon.BACK -> {
                        triangle(w * 0.02f, w * 0.5f, false)
                        triangle(w * 0.48f, w * 0.96f, false)
                    }
                    Icon.ON -> {
                        triangle(w * 0.04f, w * 0.52f, true)
                        triangle(w * 0.5f, w * 0.98f, true)
                    }
                    Icon.FROM_START -> {
                        drawRect(color, Offset(w * 0.14f, h * 0.18f), Size(w * 0.13f, h * 0.64f))
                        triangle(w * 0.3f, w * 0.86f, false)
                    }
                    Icon.RECORD -> drawCircle(Color(0xFFE5534B), radius = w * 0.34f)
                    Icon.STOP -> drawRect(Color(0xFFE5534B), Offset(w * 0.2f, h * 0.2f), Size(w * 0.6f, h * 0.6f))
                    Icon.OPTIONS ->
                        for (x in listOf(0.18f, 0.5f, 0.82f)) drawCircle(
                            color,
                            radius = w * 0.1f,
                            center = Offset(w * x, h * 0.5f),
                        )
                    Icon.LIST ->
                        for (y in listOf(0.22f, 0.5f, 0.78f)) drawRect(
                            color,
                            Offset(w * 0.12f, h * y - h * 0.06f),
                            Size(w * 0.76f, h * 0.12f),
                        )
                    Icon.PREVIOUS -> {
                        val p =
                            Path().apply {
                                moveTo(w * 0.08f, h * 0.5f)
                                lineTo(w * 0.46f, h * 0.2f)
                                lineTo(w * 0.46f, h * 0.8f)
                                close()
                            }
                        val q =
                            Path().apply {
                                moveTo(w * 0.48f, h * 0.5f)
                                lineTo(w * 0.86f, h * 0.2f)
                                lineTo(w * 0.86f, h * 0.8f)
                                close()
                            }
                        drawPath(p, color)
                        drawPath(q, color)
                    }
                    Icon.MULTI ->
                        for (x in listOf(0.1f, 0.54f)) for (y in listOf(0.14f, 0.54f)) drawRect(
                            color,
                            Offset(w * x, h * y),
                            Size(w * 0.36f, h * 0.32f),
                        )
                    else -> {}
                }
            }
    }
}

/** How long the next episode or programme waits before it starts. */
private const val UP_NEXT_SECONDS = 10

/** A small button on the phone, in the player's boxes. */
@Composable
private fun PlayerChip(text: String, main: Boolean = false, onClick: () -> Unit) {
    Text(
        text,
        color = if (main) Color.Black else Color.White,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        modifier =
            Modifier.background(if (main) Color(0xFFFFD23F) else Raised, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** How long a live channel is watched before it goes on "Recently watched". */
private const val RECENT_AFTER_MS = 10_000L

/** How long after the last number key the channel typed is gone to. */
private const val TYPED_WAIT_MS = 1_500L

/** How many rows CH+ and CH− move the list of channels by. */
private const val LIST_PAGE = 8

/** A button at the top of the phone player: a dark pill with its word (and a cross for Close). */
@Composable
private fun TopPill(icon: String?, word: String, onClick: () -> Unit) {
    Row(
        Modifier.height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(Raised.copy(alpha = 0.9f))
            .clickable(onClickLabel = word, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) KueSettings.Icon(icon, 16.dp, Color.White, 2.6f)
        androidx.compose.material3.Text(
            word,
            color = Color.White,
            fontSize = Sizes.here(16.sp),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** Picture-in-picture: whether leaving KueTV now should shrink what is playing to a corner, and whether it has. */
object Pip {
    @Volatile var wanted = false
    var inPip by mutableStateOf(false)

    private fun activity(context: Context): Activity? {
        var c: Context? = context
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    /** Whether this phone can show the picture small in a corner. Never on a TV. */
    fun can(context: Context): Boolean =
        !isTv(context) && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** The picture, small, in a corner of the screen, asked for by a swipe or the Small button. */
    fun shrink(context: Context) {
        val a = activity(context)
        if (a == null || !can(context)) {
            kueToast(context, "This phone can't show a small picture.")
            return
        }
        runCatching {
            a.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
        }
            .onFailure {
                Report.note("Player", "couldn't go to a small picture: " + it.message)
                kueToast(context, "Couldn't make the picture small.")
            }
    }

    private fun prefs(context: Context) = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    fun on(context: Context): Boolean = prefs(context).getBoolean("pip", true)

    fun on(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("pip", value).apply()
        Choices.touch()
    }
}

/**
 * Words in at most [lines] lines. When there are more, they scroll up slowly by themselves, wait at the end, and start
 * again from the top. [msPerDot]: how slowly.
 */
@Composable
internal fun AutoScrollText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    lines: Int,
    msPerDot: Int = 30,
) {
    val scroll = rememberScrollState()
    val lineHeight = fontSize * 1.3f
    val most = with(LocalDensity.current) { lineHeight.toDp() } * lines
    Box(Modifier.heightIn(max = most).verticalScroll(scroll, enabled = false)) {
        Text(text, color = color, fontSize = fontSize, lineHeight = lineHeight)
    }
    LaunchedEffect(text, scroll.maxValue) {
        scroll.scrollTo(0)
        if (scroll.maxValue <= 0) return@LaunchedEffect
        while (true) {
            delay(3_000)
            scroll.animateScrollTo(
                scroll.maxValue,
                tween(
                    durationMillis = (scroll.maxValue * msPerDot).coerceAtLeast(1_500),
                    easing = LinearEasing,
                ),
            )
            delay(3_000)
            scroll.scrollTo(0)
        }
    }
}

/** A place in a film, as said in "Carry on from …": "42 min", "1 h 05 min". */
internal fun placeText(ms: Long): String {
    val m = ms / 60_000
    return if (m >= 60) (m / 60).toString() + " h " + (m % 60).toString().padStart(2, '0') + " min" else "$m min"
}
