// v2026.12.31
package art.kquinn.kuetv

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.delay

/**
 * Whether the subtitles a stream lists are of any use. A channel can list them and send none: through its adverts, for
 * a whole programme, or ever; and a recording lists what its channel did. Told by the words that come and by the gaps
 * between them, in playing time, seen coming as far ahead as the stream has been read. [silent] to begin with: for a
 * track that is listed without knowing whether there is one.
 */
internal class OwnWords(silent: Boolean = false) {
    private var played = 0L
    /** Where, in the time played, the last of them ended. */
    private var last = 0L
    /** How far the stream has been read, and the stretches of it, not yet played, that have some of them in. */
    private var readTo = 0L
    private val due = ArrayDeque<LongRange>()
    private var some = false
    private var shown = false
    private var onScreen = false
    /** After a move to another place, there may be some ahead that were read before it. */
    private var sureFrom = 0L

    /** None now, and none for a while: not to be waited for. */
    var silent = silent
        private set

    /** Another place in the same one. What was found out about it holds. */
    fun moved() {
        last = played
        readTo = played
        due.clear()
        onScreen = false
        sureFrom = played + HELD_MS
    }

    /** What is on the screen has changed: to some of them, or to nothing. */
    fun screen(words: Boolean) {
        if (words || onScreen) last = maxOf(last, played)
        onScreen = words
        if (!words) return
        some = true
        shown = true
        silent = false
    }

    /**
     * [ms] more has been played, with [aheadMs] after it in hand. [read]: what has come since last time has some in it.
     */
    fun tick(ms: Long, aheadMs: Long, read: Boolean) {
        played += ms
        val end = played + aheadMs
        if (read) {
            some = true
            due.addLast(minOf(readTo, end)..end)
        }
        readTo = maxOf(readTo, end)
        while (due.isNotEmpty() && due.first().last <= played) last = maxOf(last, due.removeFirst().last)
        val clearTo = if (some && played < sureFrom) played else due.firstOrNull()?.first ?: end
        if (!onScreen && clearTo - last >= (if (shown) AGAIN_MS else FIRST_MS)) silent = true
    }

    companion object {
        /** A gap this long before any of them have shown. */
        const val FIRST_MS = 25_000L
        /** And after some have: longer than a film goes without a word being said. */
        const val AGAIN_MS = 120_000L
        /** No more than this is held of what is to come. */
        private const val HELD_MS = 60_000L
    }
}

/**
 * Whether there is anything to read in it. A broadcast clears the screen with a picture that has nothing drawn on it.
 */
@OptIn(UnstableApi::class)
internal fun Cue.says(): Boolean =
    !text.isNullOrBlank() || bitmap?.let { runCatching { drawnOn(it) }.getOrDefault(true) } == true

private fun drawnOn(picture: Bitmap): Boolean {
    val row = IntArray(picture.width)
    return (0 until picture.height).any { y ->
        picture.getPixels(row, 0, row.size, 0, y, row.size, 1)
        row.any { it ushr 24 > FAINT }
    }
}

/** Less of a colour than this, of 255, can't be read. */
private const val FAINT = 40

/** A track's own name, whether or not its stream is played together with a subtitle file. */
private fun nameOf(format: Format): String = format.id.orEmpty().substringAfterLast(':')

/** What a track came as, whether or not it has been taken apart on the way. */
private fun kindOf(format: Format): String =
    (if (format.sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES) format.codecs else format.sampleMimeType).orEmpty()

/**
 * Takes subtitles apart as the player does, and tells [read] the track of each that says something, before it is due.
 */
@OptIn(UnstableApi::class)
internal class ToldParsers(private val read: (String) -> Unit) : SubtitleParser.Factory {
    private val usual = DefaultSubtitleParserFactory()

    override fun supportsFormat(format: Format): Boolean = usual.supportsFormat(format)

    override fun getCueReplacementBehavior(format: Format): Int = usual.getCueReplacementBehavior(format)

    override fun create(format: Format): SubtitleParser {
        val parser = usual.create(format)
        val track = nameOf(format)
        return object : SubtitleParser {
            override fun parse(
                data: ByteArray,
                offset: Int,
                length: Int,
                outputOptions: SubtitleParser.OutputOptions,
                output: Consumer<CuesWithTiming>,
            ) =
                parser.parse(data, offset, length, outputOptions) { made ->
                    if (made.cues.any { it.says() }) read(track)
                    output.accept(made)
                }

            override fun reset() = parser.reset()

            override fun getCueReplacementBehavior(): Int = parser.cueReplacementBehavior
        }
    }
}

/**
 * The channels that sent no subtitles of their own when they were last watched. The next time, theirs are made from the
 * start, and not after a wait to see whether any come.
 */
internal object SilentChannels {
    private const val MOST = 300

    private fun prefs(context: Context) = context.getSharedPreferences("player", Context.MODE_PRIVATE)

    private fun all(context: Context) = prefs(context).getString("silentChannels", "").orEmpty().split('\n')

    /** Its name and the last part of its address: another version of the same channel may well have some. */
    fun nameOf(name: String, address: String): String =
        name.replace('\n', ' ') + " " + address.substringBefore('?').substringAfterLast('/')

    fun has(context: Context, channel: String): Boolean = channel.isNotEmpty() && channel in all(context)

    fun set(context: Context, channel: String, silent: Boolean) {
        val was = all(context)
        if (channel.isEmpty() || silent == channel in was) return
        val now = if (silent) (was + channel).takeLast(MOST) else was - channel
        prefs(context).edit().putString("silentChannels", now.filter { it.isNotEmpty() }.joinToString("\n")).apply()
    }
}

/**
 * The subtitles of what is playing: the stream's own, or, when it sends none, words made here from its sound. Those
 * have a view of their own over the picture, in the same place and look.
 */
@Stable
@OptIn(UnstableApi::class)
internal class PlayerSubtitles(val context: Context, val live: Boolean) {
    private enum class Listed {
        NOT_KNOWN,
        WANTED,
        NONE,
        OTHERS,
    }

    val lang = Langs.of(Choices.subtitleLang(context))
    val english = lang.code.startsWith("en")

    /** For this sitting, as set in Settings to begin with; the Subtitles button changes it here only. */
    var on by mutableStateOf(Choices.subtitles(context))
        private set

    /** Being made here now. */
    var making by mutableStateOf(false)
    /** Those the cloud recorder made are showing. */
    var written by mutableStateOf(false)

    private var listed by mutableStateOf(Listed.NOT_KNOWN)
    /** Listed, and none are coming. */
    private var silent by mutableStateOf(false)

    private var stream = ""
    private var name = ""
    /** Which channel it is, to know it by the next time; empty for anything else. */
    private var channel = ""
    private var own = OwnWords()
    /** The stream and track [own] is about. */
    private var about = ""
    /** The track showing, when it is of a kind that can be listed and never sent. */
    private var watched: String? = null
    private var readsAhead = false
    private val reads = ConcurrentHashMap<String, Int>()
    private var readsSeen = 0
    /** Where the stream's own words are shown, and those made here. */
    private var theirs: SubtitleView? = null
    private var ours: SubtitleView? = null
    /** Where in the window something covers the foot of the picture from, or null. */
    private var covered: Float? = null
    /** The stream's own words are in the upper half of the picture now, clear of what covers its foot. */
    private var highUp = false
    /** Those already said to have none, so it is said once for each stream. */
    private val told = HashSet<String>()

    /** Whether the stream sends none in the language wanted. False too while that isn't known. */
    val none: Boolean
        get() = listed != Listed.NOT_KNOWN && (listed != Listed.WANTED || silent)

    val parsers: SubtitleParser.Factory = ToldParsers { track -> reads.merge(track, 1) { a, b -> a + b } }

    /**
     * The player's choice of subtitles. Those that don't say which language they are in are taken to be the one wanted.
     */
    fun choose(choices: TrackSelectionParameters.Builder) {
        choices
            .setPreferredTextLanguage(lang.code)
            .setSelectUndeterminedTextLanguage(true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !on)
    }

    /** Puts the look chosen in Settings on the stream's own subtitles, and a view for those made here over them. */
    fun put(on: PlayerView) {
        theirs = on.subtitleView ?: return
        ours = SubtitleView(on.context)
        val whole = ViewGroup.LayoutParams.MATCH_PARENT
        (theirs?.parent as? ViewGroup)?.addView(ours, whole, whole)
        listOfNotNull(theirs, ours).forEach { SubtitleLook.apply(on.context, it) }
    }

    fun show(words: String) = SubtitleLook.show(ours, words)

    /** Something stands over the foot of the picture, from [top] of the window down: the words go above it. */
    fun clear(top: Float?) {
        covered = top
        listOfNotNull(theirs, ours).forEach { v ->
            val at = IntArray(2).also(v::getLocationInWindow)
            val foot = at[1] - v.translationY + v.height
            val stays = top == null || v === theirs && highUp
            v.translationY = if (stays) 0f else -(foot - top!!).coerceAtLeast(0f)
        }
    }

    /** [name] is opening, from [stream]; or opening again, with what was found out about it still good. */
    fun opening(stream: String, name: String, address: String = "") {
        if (stream != this.stream) SoundPath.asItCame = false
        this.stream = stream
        this.name = name
        channel = if (live) SilentChannels.nameOf(name, address) else ""
        listed = Listed.NOT_KNOWN
        watched = null
        reads.clear()
        readsSeen = 0
        own.moved()
    }

    /** What the stream lists, once the player has found out. */
    fun list(tracks: Tracks) {
        val text = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
        val showing = text.firstOrNull { it.isSelected }
        listed =
            when {
                tracks.isEmpty -> Listed.NOT_KNOWN
                showing != null -> Listed.WANTED
                text.isEmpty() -> Listed.NONE
                else -> Listed.OTHERS
            }
        val track = showing?.let { g -> (0 until g.length).firstOrNull(g::isTrackSelected)?.let(g::getTrackFormat) }
        watched = track?.takeIf { live || kindOf(it) in AS_IT_GOES }?.let(::nameOf)
        if (track == null || about == stream + " " + nameOf(track)) return
        about = stream + " " + nameOf(track)
        readsAhead = track.sampleMimeType == MimeTypes.APPLICATION_MEDIA3_CUES
        // The player lists one with no language for every .m3u8 that doesn't say whether it has any. A channel that
        // sent none the last time isn't waited for either.
        val unsure = kindOf(track) == MimeTypes.APPLICATION_CEA608 && track.language == null
        own = OwnWords(silent = unsure || SilentChannels.has(context, channel))
        silent = watched != null && own.silent
        Report.note("Subtitles", "$name lists " + kindOf(track).substringAfter('/') + ", " + (track.language ?: "?"))
    }

    /** [ms] more has been played, with [aheadMs] after it in hand. */
    fun played(ms: Long, aheadMs: Long) {
        val read = reads[watched ?: return] ?: 0
        own.tick(ms, if (readsAhead) aheadMs else 0, read != readsSeen)
        readsSeen = read
        if (own.silent && !silent) {
            Report.note("Subtitles", "$name has sent none for a while")
            SilentChannels.set(context, channel, true)
        }
        silent = own.silent
    }

    /** What the player says as it plays. */
    val listener =
        object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                val words = cueGroup.cues.any { it.says() }
                own.screen(words)
                val high = cueGroup.cues.any { it.lineType == Cue.LINE_TYPE_FRACTION && it.line in 0f..0.5f }
                if (high != highUp) {
                    highUp = high
                    clear(covered)
                }
                if (!words || !silent) return
                show("")
                silent = false
                SilentChannels.set(context, channel, false)
                Report.note("Subtitles", "$name is sending its own")
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) = own.moved()
        }

    /**
     * The Subtitles button. None sent, and making them is off: it makes them. [reopen] opens the stream again, for one
     * whose sound is being sent on as it came, where it can't be heard here.
     */
    fun press(player: Player, say: (String) -> Unit, reopen: () -> Unit) {
        if (on && none && english && !written && !AutoSubs.on(context)) {
            AutoSubs.set(context, true)
            say(if (AutoSubs.ready(context)) "Making subtitles" else "Getting subtitles ready. About a minute.")
            if (SoundPath.sentOn) reopen()
        } else on = !on
        player.trackSelectionParameters =
            player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !on).build()
    }

    /** Shown for a moment whatever the choice is ([lend]), and put back as they were. */
    fun lend(player: Player, show: Boolean) {
        on = show
        player.trackSelectionParameters =
            player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !on).build()
    }

    /**
     * What to say of a film or recording that has none and isn't having them made; null once said for this stream.
     * [coming]: the recorder is still at them.
     */
    fun missing(coming: Boolean): String? =
        when {
            !told.add(stream + coming) -> null
            coming -> "Subtitles: your recorder is still making them"
            !english -> "No " + lang.name + " subtitles found for this one."
            AutoSubs.progress >= 0 -> "Subtitles: getting ready, " + AutoSubs.progress + "%"
            AutoSubs.on(context) -> {
                AutoSubs.carryOn(context)
                "Subtitles: getting ready"
            }
            else -> "No subtitles sent. Press Subtitles to make them here."
        }

    /** How things stand, over the Subtitles button. [makes]: whether this device makes them. */
    fun status(makes: Boolean): String =
        when {
            !on -> "Subtitles off"
            written -> "Made by your recorder"
            making -> "Subtitles made here"
            listed == Listed.WANTED && !silent -> "Subtitles showing"
            AutoSubs.progress >= 0 -> "Getting ready " + AutoSubs.progress + "%"
            makes && SoundPath.asItCame -> "Can't make them from Dolby"
            makes && AutoSubs.tooSlow ->
                if (AutoSubs.givenUp) "Too slow to make subtitles" else "Subtitles back in a moment"
            listed == Listed.OTHERS -> "No " + lang.name + " subtitles"
            none -> if (live) "No subtitles on this channel" else "No subtitles"
            else -> ""
        }

    private companion object {
        /** Broadcast subtitles: sent as the programme goes, if at all. A film's come as a whole file of them. */
        val AS_IT_GOES =
            setOf(
                MimeTypes.APPLICATION_DVBSUBS,
                MimeTypes.APPLICATION_CEA608,
                MimeTypes.APPLICATION_CEA708,
                MimeTypes.APPLICATION_MP4CEA608,
            )
    }
}

/**
 * Keeps [subs] going while [player] plays number [index] of its list, from [address]: finds out whether the stream's
 * own words come, and when they don't shows those the cloud recorder made, or has them made here. Returns whether this
 * device makes them.
 */
@Composable
internal fun subtitlesAtWork(
    subs: PlayerSubtitles,
    player: Player,
    index: Int,
    address: String,
    paused: Boolean,
    say: (String) -> Unit,
): Boolean {
    val context = subs.context
    val makes =
        remember(Choices.changes, AutoSubs.progress < 0) {
            AutoSubs.on(context) && AutoSubs.ready(context) && subs.english
        }
    // Paused, the words being read stay up. Left like that, it stops listening.
    var left by remember { mutableStateOf(false) }
    LaunchedEffect(paused) {
        left = false
        if (paused) {
            delay(AutoSubs.KEEP_MS)
            left = true
        }
    }
    val wanted = subs.on && subs.none
    val written = if (subs.live) null else recorderWords(subs, address)
    FollowWords(written, player)
    val shown = wanted && written?.showing == true
    // The recorder is asked first: getting ready to make them here is a lot of work for a TV.
    val here = !shown && written?.answered != false
    val making = makes && wanted && here && !left && !AutoSubs.tooSlow && !SoundPath.asItCame
    SideEffect {
        AutoSubs.held = paused
        subs.making = making
        subs.written = shown
    }
    LaunchedEffect(index) { AutoSubs.fresh() }
    LaunchedEffect(making) { AutoSubs.listen(context, making) }
    LaunchedEffect(AutoSubs.tooSlow) {
        if (AutoSubs.tooSlow) {
            delay(AutoSubs.REST_MS)
            AutoSubs.again()
        }
    }
    DisposableEffect(player) {
        player.addListener(subs.listener)
        onDispose {
            player.removeListener(subs.listener)
            AutoSubs.listen(context, false)
            AutoSubs.held = false
        }
    }
    LaunchedEffect(player) {
        var before = SystemClock.elapsedRealtime()
        while (true) {
            // Often while a recording is being read, minutes of it in a moment, to know where in it the words are.
            delay(if (player.isLoading && !subs.live) 100 else 500)
            val now = SystemClock.elapsedRealtime()
            val playing = player.isPlaying
            if (playing || player.playbackState == Player.STATE_BUFFERING)
                subs.played(if (playing) now - before else 0, player.totalBufferedDuration)
            before = now
        }
    }
    MadeWords(subs, making, written.takeIf { shown })
    val missing = !subs.live && wanted && here && !makes
    val coming = written?.coming == true
    LaunchedEffect(missing, coming) { if (missing) subs.missing(coming)?.let(say) }
    return makes
}

/**
 * Puts the words on the screen: those made here as they are made, the recorder's as they are said. By itself, so that
 * nothing else is worked out again for each.
 */
@Composable
private fun MadeWords(subs: PlayerSubtitles, making: Boolean, written: RecorderWords?) {
    val words = if (making) AutoSubs.words else written?.now.orEmpty()
    LaunchedEffect(words) { subs.show(words) }
}

/** For what stands over the foot of the picture: while it is there, the subtitles are above it. */
@Composable
internal fun Modifier.belowSubtitles(subs: PlayerSubtitles): Modifier {
    DisposableEffect(subs) { onDispose { subs.clear(null) } }
    return onGloballyPositioned { subs.clear(it.positionInWindow().y) }
}
