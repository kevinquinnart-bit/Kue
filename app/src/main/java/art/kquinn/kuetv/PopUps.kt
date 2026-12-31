// v2026.12.31.2
package art.kquinn.kuetv

import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import art.kquinn.kuetv.TrText as Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A pop-up at the top takes the remote itself while it is up, so its OK and Back are heard whatever is underneath.
 * Phone: Back puts it away.
 */
@Composable
private fun Modifier.popUpTakesRemote(onClose: () -> Unit): Modifier {
    val phone = LocalPhone.current
    val focus = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    if (phone) return this
    LaunchedEffect(Unit) {
        withFrameNanos {}
        runCatching { focus.requestFocus() }
    }
    return this.focusRequester(focus).focusable()
}

/**
 * For a question at the top on a TV: OK is [yes] and Back is [no], heard before anything underneath. Any other button
 * goes where it would.
 */
internal fun answered(e: KeyEvent, yes: () -> Unit, no: () -> Unit): Boolean {
    val answer =
        when (e.key) {
            Key.DirectionCenter,
            Key.Enter,
            Key.NumPadEnter -> yes
            Key.Back -> no
            else -> return false
        }
    if (e.type == KeyEventType.KeyUp) answer()
    return true
}

/** KueTV listening: what has been heard so far, and a mic that grows with the sound. The pop-ups' own look. */
@Composable
internal fun VoiceCard(modifier: Modifier) {
    val phone = LocalPhone.current
    Row(
        modifier
            .padding(top = if (phone) 12.dp else 24.dp, start = 12.dp, end = 12.dp)
            .widthIn(min = 320.dp, max = 720.dp)
            .popUpTakesRemote { VoiceListen.stop() }
            .background(Looks.panel.copy(alpha = 0.95f), RoundedCornerShape(16.dp))
            .border(2.dp, Accent, RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val grow by animateFloatAsState(1f + VoiceListen.level * 0.35f, label = "mic")
        Box(
            Modifier.size(52.dp)
                .graphicsLayer {
                    scaleX = grow
                    scaleY = grow
                }
                .clip(CircleShape)
                .background(Accent),
            contentAlignment = Alignment.Center,
        ) {
            KueIcon(Glyph.MIC, Color.Black, Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f, fill = false)) {
            Text("Listening…", color = AccentInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                VoiceListen.heard.ifBlank { "Say a channel, film, series or a name" },
                color = if (VoiceListen.heard.isBlank()) Soft else Ink,
                fontSize = Sizes.ROW,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (phone) "Tap away or Back to stop" else "Back to stop",
                color = Soft,
                fontSize = 16.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** The home internet gone: the TV's aerial channels offered, over whatever is on screen, at the top. */
@Composable
internal fun AerialPopUp(onWatch: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val phone = LocalPhone.current
    Column(
        modifier
            .padding(top = if (phone) 12.dp else 24.dp, start = 12.dp, end = 12.dp)
            .widthIn(max = 720.dp)
            .popUpTakesRemote(onClose)
            .background(Looks.panel.copy(alpha = 0.95f), RoundedCornerShape(16.dp))
            .border(2.dp, Accent, RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Text("No internet", color = AccentInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Watch the TV's aerial channels?", color = Ink, fontSize = Sizes.ROW, fontWeight = FontWeight.Bold)
        if (phone) {
            // On a phone, buttons to tap.
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Watch",
                    color = Color.Black,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier =
                        Modifier.background(Accent, RoundedCornerShape(24.dp))
                            .clickable(onClick = onWatch)
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                )
                Text(
                    "Not now",
                    color = Ink,
                    fontSize = 18.sp,
                    modifier =
                        Modifier.background(Panel, RoundedCornerShape(24.dp))
                            .clickable(onClick = onClose)
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        } else
            Text(
                "OK to watch  ·  Back to put this away",
                color = Soft,
                fontSize = 16.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
    }
}

/**
 * The TV's own home screen has come back in place of KueTV: whether KueTV should be it again. Then what the TV asks of
 * the viewer, or what went wrong. On a TV only, at the top.
 */
@Composable
internal fun TvHomePopUp(modifier: Modifier) {
    val context = LocalContext.current
    Column(
        modifier
            .padding(top = 24.dp, start = 12.dp, end = 12.dp)
            .widthIn(max = 720.dp)
            .popUpTakesRemote { TvHome.no(context) }
            .background(Looks.panel.copy(alpha = 0.95f), RoundedCornerShape(16.dp))
            .border(2.dp, Accent, RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Text("The TV's own home screen is back", color = AccentInk, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(
            TvHome.wrong.ifEmpty { TvHome.doing.ifEmpty { "Make KueTV the home screen again?" } },
            color = Ink,
            fontSize = Sizes.ROW,
            fontWeight = FontWeight.Bold,
        )
        if (TvHome.doing.isEmpty())
            Text(
                if (TvHome.wrong.isEmpty()) "OK to do it  ·  Back to leave it" else "Back to put this away",
                color = Soft,
                fontSize = 16.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
    }
}

/** A reminded programme starting: over whatever is on screen, at the top. */
@Composable
internal fun ReminderPopUp(reminder: Reminder, onWatch: () -> Unit, onClose: () -> Unit, modifier: Modifier) {
    val phone = LocalPhone.current
    val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val started = System.currentTimeMillis() >= reminder.startMs
    Column(
        modifier
            .padding(top = if (phone) 12.dp else 24.dp, start = 12.dp, end = 12.dp)
            .widthIn(max = 720.dp)
            .popUpTakesRemote(onClose)
            .background(Looks.panel.copy(alpha = 0.95f), RoundedCornerShape(16.dp))
            .border(2.dp, Accent, RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Text(
            (if (started) "Started at " else "Starting at ") +
                clock.format(Date(reminder.startMs)) +
                " on " +
                reminder.channel,
            color = AccentInk,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            reminder.title,
            color = Ink,
            fontSize = Sizes.ROW,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (phone) {
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Watch",
                    color = Color.Black,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier =
                        Modifier.background(Accent, RoundedCornerShape(24.dp))
                            .clickable(onClick = onWatch)
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                )
                Text(
                    "Not now",
                    color = Ink,
                    fontSize = 18.sp,
                    modifier =
                        Modifier.background(Panel, RoundedCornerShape(24.dp))
                            .clickable(onClick = onClose)
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        } else {
            Text(
                "OK to watch  ·  Back to put this away",
                color = Soft,
                fontSize = 16.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/**
 * The choices for a programme to come: a reminder, recording it, or recording every showing on its channel, each saying
 * whether it is set and taking it off if it is.
 */
internal fun laterChoices(
    context: Context,
    plan: Timed,
    remind: Reminder,
    at: String,
    channelId: String,
): List<Pair<String, () -> Unit>> {
    val say: (String) -> Unit = { kueToast(context, it) }
    val reminded = Reminders.all(context).any { it.id == remind.id }
    val mine = RecordPlans.find(context, plan.channel, plan.startMs)
    val linked = SeriesLinks.has(context, plan.channel, plan.title)
    return listOf(
        (if (mine != null) "✓ Set to record · take it off" else "Record this showing") to
            {
                if (mine != null) {
                    RecordPlans.takeOff(context, mine)
                    say("Taken off: " + plan.title)
                } else {
                    RecordPlans.set(context, plan)
                    say("Set to record " + RecordOn.words(plan.where) + ": " + plan.title + ", " + at)
                }
            },
        everyChoice(context, plan, channelId, linked),
        (if (reminded) "✓ Reminder at $at · take it off" else "Remind me at $at") to
            {
                if (reminded) {
                    Reminders.remove(context, remind)
                    say("Reminder taken off: " + plan.title)
                } else {
                    Reminders.add(context, remind)
                    say("Reminder set: " + plan.title + ", " + at)
                }
            },
        shareChoice(context, plan),
    )
}

private fun shareChoice(context: Context, plan: Timed): Pair<String, () -> Unit> =
    "Share" to { Share.programme(context, plan.channel, plan.title, plan.startMs) }

private fun everyChoice(
    context: Context,
    plan: Timed,
    channelId: String,
    linked: Boolean,
): Pair<String, () -> Unit> =
    (if (linked) "✓ Records every showing · take it off" else "Record every showing") to
        {
            if (linked) {
                RecordPlans.stopEvery(context, plan.channel, plan.title)
                kueToast(context, "No more showings recorded: " + plan.title)
            } else {
                SeriesLinks.add(context, SeriesLinks.Link(channelId, plan.channel, plan.url, plan.title))
                kueToast(context, "Records every showing: " + plan.title + " on " + plan.channel)
            }
        }

/** Whether a programme on now is being recorded, in the cloud or here. */
internal fun recordingNow(channel: String, startMs: Long): Boolean = CloudRecorder.nowOf(channel, startMs) != null

/** The choices for a programme on now: watch it, stop recording it, or record the rest of it. */
internal fun nowChoices(
    context: Context,
    plan: Timed,
    channelId: String,
    watch: () -> Unit,
    play: (String) -> Unit,
): List<Pair<String, () -> Unit>> {
    val cloud = CloudRecorder.nowOf(plan.channel, plan.startMs)
    val mine = RecordPlans.find(context, plan.channel, plan.startMs)
    val linked = SeriesLinks.has(context, plan.channel, plan.title)
    val off = if (cloud != null) plan.copy(id = cloud.planId, title = cloud.title) else mine ?: plan
    return listOfNotNull(
        "Watch" to watch,
        cloud?.let { "Watch from the start" to { play(CloudRecorder.videoUrl(context, it.id)) } },
        if (cloud != null || mine != null)
            "Stop recording, keep it" to
                {
                    RecordPlans.takeOff(context, off, keep = true)
                    kueToast(context, "Stopped: " + off.title)
                }
        else
            "Record the rest" to
                {
                    RecordPlans.set(context, plan)
                    kueToast(context, "Recording " + RecordOn.words(plan.where) + ": " + plan.title)
                },
        if (cloud != null)
            "Stop recording, delete it" to
                {
                    RecordPlans.takeOff(context, off, keep = false)
                    kueToast(context, "Stopped and deleted: " + off.title)
                }
        else null,
        everyChoice(context, plan, channelId, linked),
        shareChoice(context, plan),
    )
}

@Composable
internal fun holdHint() = if (LocalPhone.current) " · press and hold for favourite" else " · hold OK for favourite"

@Composable internal fun menuHint() = if (LocalPhone.current) " · press and hold for more" else " · hold OK for more"

/** Above the films or series: how they are sorted, and (films) whether those watched are hidden. OK changes each. */
@Composable
internal fun ListingChips(
    watchedToo: Boolean,
    focus: FocusRequester,
    /** One more after them: its name, and what it does. */
    more: Pair<String, () -> Unit>? = null,
    onDown: () -> Boolean,
) {
    val context = LocalContext.current
    val sort = remember(Listing.changes) { Listing.sort(context) }
    val hide = remember(Listing.changes) { Listing.hideWatched(context) }
    // OK on Sort opens the list of ways to sort, to pick one.
    var choosing by remember { mutableStateOf(false) }
    Row(
        Modifier.focusRequester(focus)
            .onArrow(Key.DirectionDown, onDown)
            .focusRestorer()
            .focusGroup()
            .fillMaxWidth()
            .padding(start = 12.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GuideChip("Sort: " + Listing.sorts[sort] + "  ▾", false) { choosing = true }
        if (watchedToo)
            GuideChip(if (hide) "Watched: hidden" else "Watched: shown", false) { Listing.hideWatched(context, !hide) }
        if (more != null) GuideChip(more.first, false, more.second)
    }
    if (choosing) {
        val first = remember { FocusRequester() }
        Dialog(onDismissRequest = { choosing = false }) {
            Grab {
                LaunchedEffect(Unit) {
                    withFrameNanos {}
                    runCatching { first.requestFocus() }
                }
                Column(
                    Modifier.width(360.dp).background(Page, RoundedCornerShape(16.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "Sort by",
                        color = Ink,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 8.dp, bottom = 4.dp),
                    )
                    Listing.sorts.forEachIndexed { i, name ->
                        FocusRow(
                            (if (i == sort) "● " else "") + name,
                            {
                                Listing.sort(context, i)
                                choosing = false
                            },
                            if (i == sort) Modifier.focusRequester(first) else Modifier,
                            chosen = i == sort,
                            look = Look.OTHER,
                            textSize = 18.sp,
                            padV = 8.dp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Hold OK on a film: what can be done with it, in a short list. The trailer row shows once the provider has said there
 * is one. Back, or any choice, closes it.
 */
@Composable
internal fun TitleMenu(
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
    val found by
        produceState(trailer, name) {
            if (value == null && askTrailer != null)
                value = withContext(Dispatchers.IO) { runCatching { askTrailer() }.getOrNull() }
        }
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose) {
        Grab {
            LaunchedEffect(Unit) {
                withFrameNanos {}
                runCatching { first.requestFocus() }
            }
            // The OK that opened this is still held down when it appears: its last repeats and its letting go are not
            // a choice. Only a fresh press counts.
            val armed = remember { booleanArrayOf(false) }
            Column(
                Modifier.width(420.dp).background(Page, RoundedCornerShape(16.dp)).padding(14.dp).onPreviewKeyEvent { e
                    ->
                    if (armed[0]) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                        armed[0] = true
                        false
                    } else true
                },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    name,
                    color = Ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
                )
                FocusRow(
                    "Play",
                    {
                        onClose()
                        onPlay()
                    },
                    Modifier.focusRequester(first),
                    look = Look.MAIN,
                    textSize = 18.sp,
                    padV = 8.dp,
                )
                FocusRow(
                    if (favourite) "Remove from favourites" else "Add to favourites",
                    {
                        onFavourite()
                        onClose()
                    },
                    look = Look.OTHER,
                    textSize = 18.sp,
                    padV = 8.dp,
                    icon = Glyph.STAR,
                )
                FocusRow(
                    if (watched) "Mark as not watched" else "✓ Mark as watched",
                    {
                        onWatched()
                        onClose()
                    },
                    look = Look.OTHER,
                    textSize = 18.sp,
                    padV = 8.dp,
                )
                if (onPeople != null)
                    FocusRow(
                        "Cast and director",
                        {
                            onClose()
                            onPeople()
                        },
                        look = Look.OTHER,
                        textSize = 18.sp,
                        padV = 8.dp,
                        below = "Their other movies",
                    )
                if (playUrl.isNotBlank()) {
                    FocusRow(
                        "⬇ Download to watch offline",
                        {
                            onClose()
                            kueToast(
                                context,
                                Downloads.start(context, name, playUrl)
                                    ?: ("Downloading " +
                                        name +
                                        ". It will be in Recordings, and carries on with the app closed."),
                            )
                        },
                        look = Look.OTHER,
                        textSize = 18.sp,
                        padV = 8.dp,
                    )
                    FocusRow(
                        "Play in another player",
                        {
                            onClose()
                            if (!openElsewhere(context, playUrl, name))
                                kueToast(context, "No other video player here. Get VLC from the app store.")
                        },
                        look = Look.OTHER,
                        textSize = 18.sp,
                        padV = 8.dp,
                    )
                }
                val t = found
                if (!t.isNullOrBlank()) {
                    FocusRow(
                        "▶ Watch the trailer",
                        {
                            onClose()
                            if (!openTrailer(context, t))
                                kueToast(context, "Nothing on this device can play YouTube trailers.")
                        },
                        look = Look.OTHER,
                        textSize = 18.sp,
                        padV = 8.dp,
                    )
                }
                FocusRow("Close", onClose, look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
            }
        }
    }
}

/** A short list of things to do with one film or series, from holding OK on it. */
@Composable
internal fun OptionsBox(
    title: String,
    options: List<Pair<String, () -> Unit>>,
    head: (@Composable () -> Unit)? = null,
    onClose: () -> Unit,
) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose) {
        Grab {
            LaunchedEffect(Unit) {
                withFrameNanos {}
                runCatching { first.requestFocus() }
            }
            // The OK that opened this is still held down when it appears: only a fresh press counts.
            val armed = remember { booleanArrayOf(false) }
            Column(
                Modifier.width(420.dp)
                    .background(Page, RoundedCornerShape(16.dp))
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState())
                    .onPreviewKeyEvent { e ->
                        if (armed[0]) return@onPreviewKeyEvent false
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                            armed[0] = true
                            false
                        } else true
                    },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (head != null) head()
                else
                    Text(
                        title,
                        color = Ink,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
                    )
                options.forEachIndexed { i, (label, act) ->
                    FocusRow(
                        label,
                        {
                            onClose()
                            act()
                        },
                        if (i == 0) Modifier.focusRequester(first) else Modifier,
                        look = Look.OTHER,
                        textSize = 18.sp,
                        padV = 8.dp,
                    )
                }
                FocusRow("Close", onClose, look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
            }
        }
    }
}

/**
 * A short question with two answers: the first is where the remote starts. A held OK that opened it doesn't count as an
 * answer.
 */
@Composable
internal fun AskBox(question: String, below: String, yes: String, no: String, onYes: () -> Unit, onNo: () -> Unit) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onNo) {
        Grab {
            LaunchedEffect(Unit) {
                withFrameNanos {}
                runCatching { first.requestFocus() }
            }
            val armed = remember { booleanArrayOf(false) }
            Column(
                Modifier.width(420.dp).background(Page, RoundedCornerShape(16.dp)).padding(14.dp).onPreviewKeyEvent { e
                    ->
                    if (armed[0]) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                        armed[0] = true
                        false
                    } else true
                },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    question,
                    color = Ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    modifier = Modifier.padding(start = 8.dp),
                )
                Text(
                    below,
                    color = Soft,
                    fontSize = Sizes.SUB,
                    maxLines = 4,
                    modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
                )
                FocusRow(no, onNo, Modifier.focusRequester(first), look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
                FocusRow(yes, onYes, look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
            }
        }
    }
}

/**
 * Hold OK on a channel in Live TV: what can be done with it. Favourite or not; in or out of each of the user's own
 * categories, or a new one made with it; or a name of the user's own. Back, or a choice, closes it.
 */
@Composable
internal fun ChannelMenu(
    channel: ChannelGroup,
    login: Boolean,
    favourites: Favourites,
    mine: List<MyCategories.Mine>,
    onClose: () -> Unit,
    onPickToHide: () -> Unit = {},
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
    val ownApp =
        remember(channel.name) {
            if (phone) null
            else
                LiveInApps.forChannel(channel.name)?.takeIf { c ->
                    runCatching { context.packageManager.getPackageInfo(c.pkg, 0) }.isSuccess
                }
        }
    // The channel's player app when it has no live link (BBC iPlayer for BBC One, 5 for Channel 5).
    val playerApp = remember(channel.name) { if (phone || ownApp != null) null else CatchUpApps.appFor(channel.name) }
    // Typing a name: for a new category (true), or for the channel (false); null while not typing.
    var naming by remember { mutableStateOf<Boolean?>(null) }
    var typed by remember { mutableStateOf("") }
    // Matching this channel to a channel in the free TV guides, by hand.
    var matching by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose) {
        Grab {
            LaunchedEffect(naming, matching) {
                withFrameNanos {}
                runCatching { first.requestFocus() }
            }
            // The OK that opened this is still held down when it appears: only a fresh press counts.
            val armed = remember { booleanArrayOf(false) }
            Column(
                Modifier.width(420.dp)
                    .background(Page, RoundedCornerShape(16.dp))
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState())
                    .onPreviewKeyEvent { e ->
                        if (armed[0]) return@onPreviewKeyEvent false
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                            armed[0] = true
                            false
                        } else true
                    },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    channel.name,
                    color = Ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
                )
                if (matching) {
                    val wanted = FreeGuides.key(typed)
                    val found =
                        remember(typed, FreeGuides.changes) {
                            if (wanted.isEmpty()) emptyList()
                            else FreeGuides.guideNames.filter { FreeGuides.key(it).contains(wanted) }.take(12)
                        }
                    Field("Search the guides' channels", typed, modifier = Modifier.focusRequester(first)) {
                        typed = it
                    }
                    if (FreeGuides.guideNames.isEmpty()) Note("No free guide yet. Settings › Channels and guide.")
                    else if (wanted.isNotEmpty() && found.isEmpty()) Note("No guide channel has that in its name.")
                    for (name in found) {
                        FocusRow(
                            name,
                            {
                                FreeGuides.match(context, channel.versions.map { it.channel.id }, name)
                                kueToast(context, channel.name + " now uses " + name + " from the free guides.")
                                onClose()
                            },
                            look = Look.OTHER,
                            textSize = 18.sp,
                            padV = 8.dp,
                        )
                    }
                    FocusRow(
                        "Back to matching by name",
                        {
                            FreeGuides.match(context, channel.versions.map { it.channel.id }, null)
                            onClose()
                        },
                        look = Look.OTHER,
                        textSize = 18.sp,
                        padV = 8.dp,
                    )
                    FocusRow("Cancel", { matching = false }, look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
                } else
                    when (naming) {
                        null -> {
                            // Moving comes first in Favourites, where it is what holding is mostly for.
                            if (onMove != null)
                                FocusRow(
                                    "↕ Move",
                                    {
                                        onClose()
                                        onMove()
                                    },
                                    Modifier.focusRequester(first),
                                    look = Look.OTHER,
                                    textSize = 18.sp,
                                    padV = 8.dp,
                                    below = "▲ ▼ to move it, OK to put it down",
                                )
                            FocusRow(
                                if (favourite) "Remove from favourites" else "Add to favourites",
                                {
                                    favourites.toggleAll(favKeys)
                                    onClose()
                                    onFavourite()
                                },
                                if (onMove == null) Modifier.focusRequester(first) else Modifier,
                                look = Look.OTHER,
                                textSize = 18.sp,
                                padV = 8.dp,
                                icon = Glyph.STAR,
                            )
                            // The same channel free: on the TV's aerial (Freely), or in its own app (ITVX, Channel 4).
                            // On a TV with an aerial, always there: straight to the channel when its aerial number is
                            // known, else the TV's own aerial list, to pick it there.
                            if (aerialNumber != null) {
                                FocusRow(
                                    if (Aerial.onLabel() == "On Freely") "Watch on Freely" else "Watch on the aerial",
                                    {
                                        onClose()
                                        if (!Aerial.openChannel(context, aerialNumber))
                                            kueToast(context, "Aerial channel $aerialNumber wouldn't open.")
                                    },
                                    look = Look.OTHER,
                                    textSize = 18.sp,
                                    padV = 8.dp,
                                    icon = Glyph.AERIAL,
                                    below = "Channel $aerialNumber, free, no internet needed",
                                )
                            } else if (aerialHere) {
                                FocusRow(
                                    "Find it on the aerial",
                                    {
                                        onClose()
                                        if (!Aerial.open(context))
                                            kueToast(context, "The TV's aerial channels wouldn't open.")
                                    },
                                    look = Look.OTHER,
                                    textSize = 18.sp,
                                    padV = 8.dp,
                                    icon = Glyph.AERIAL,
                                    below = "Opens the TV's own aerial channels, free",
                                )
                            }
                            if (ownApp != null) {
                                FocusRow(
                                    "Watch in " + ownApp.app,
                                    {
                                        onClose()
                                        LiveInApps.open(context, ownApp)
                                    },
                                    look = Look.OTHER,
                                    textSize = 18.sp,
                                    padV = 8.dp,
                                    icon = Glyph.TV,
                                    below = "Live in its own app, free",
                                )
                            } else if (playerApp != null) {
                                // An app that takes no link to a live channel: it opens on its own page, the channel
                                // picked there.
                                val appName = playerApp.title.substringBefore(" (")
                                FocusRow(
                                    "Watch in $appName",
                                    {
                                        onClose()
                                        kueToast(
                                            context,
                                            "Opening $appName. Pick " + channel.name + " under Live there.",
                                        )
                                        Thread { CatchUpApps.openApp(context, playerApp) }.start()
                                    },
                                    look = Look.OTHER,
                                    textSize = 18.sp,
                                    padV = 8.dp,
                                    icon = Glyph.TV,
                                    below = "Opens $appName, free. Pick the channel there",
                                )
                            }
                            for (m in mine) {
                                val inIt = channel.id in m.channels
                                FocusRow(
                                    (if (inIt) "Take out of " else "Add to ") + m.name,
                                    {
                                        MyCategories.toggle(context, m.id, channel.id)
                                        onClose()
                                    },
                                    look = Look.OTHER,
                                    textSize = 18.sp,
                                    padV = 8.dp,
                                    icon = Glyph.FOLDER,
                                )
                            }
                            FocusRow(
                                "New category with this channel",
                                {
                                    typed = ""
                                    naming = true
                                },
                                look = Look.OTHER,
                                textSize = 18.sp,
                                padV = 8.dp,
                            )
                            FocusRow(
                                "Rename this channel",
                                {
                                    typed = channel.name
                                    naming = false
                                },
                                look = Look.OTHER,
                                textSize = 18.sp,
                                padV = 8.dp,
                            )
                            FocusRow(
                                "Match to a TV guide channel",
                                {
                                    typed = channel.name.replace(Regex("^[A-Z]{2,3}\\s*[:|]\\s*"), "")
                                    matching = true
                                },
                                look = Look.OTHER,
                                textSize = 18.sp,
                                padV = 8.dp,
                                below = "When the free guide shows the wrong programmes",
                            )
                            FocusRow(
                                "Hide this channel",
                                {
                                    HiddenChannels.hide(context, channel.versions.map { it.channel.id })
                                    onClose()
                                },
                                look = Look.OTHER,
                                textSize = 18.sp,
                                padV = 8.dp,
                            )
                            FocusRow(
                                "Pick channels to hide",
                                {
                                    onPickToHide()
                                    onClose()
                                },
                                look = Look.OTHER,
                                below = "OK picks each one; then hide them all at once",
                                textSize = 18.sp,
                                padV = 8.dp,
                            )
                            FocusRow("Close", onClose, look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
                        }
                        else -> {
                            val forCategory = naming == true
                            Field(
                                if (forCategory) "The new category's name"
                                else "The channel's name (empty puts your provider's back)",
                                typed,
                                modifier = Modifier.focusRequester(first),
                            ) {
                                typed = it.take(40)
                            }
                            FocusRow(
                                if (forCategory) "Make the category" else "Save the name",
                                {
                                    if (forCategory) {
                                        val made = MyCategories.make(context, typed, channel.id)
                                        kueToast(context, "Made " + made.name + ". It is in Live TV's categories.")
                                    } else {
                                        Renames.set(context, channel.versions.map { it.channel.id }, typed)
                                    }
                                    onClose()
                                },
                                look = Look.MAIN,
                                textSize = 18.sp,
                                padV = 8.dp,
                            )
                            FocusRow("Cancel", { naming = null }, look = Look.OTHER, textSize = 18.sp, padV = 8.dp)
                        }
                    }
            }
        }
    }
}

/**
 * The TV's own inputs (HDMI 1, HDMI 2, the old composite one), each opened straight to it, as Fire TV's quick panel's
 * Inputs does.
 */
internal object TvInputsHere {
    fun list(context: Context): List<Pair<String, String>> = runCatching {
        val tim = context.getSystemService(Context.TV_INPUT_SERVICE) as TvInputManager
        tim.tvInputList
            .filter { it.isPassthroughInput }
            .map { it.id to (it.loadLabel(context)?.toString().orEmpty().ifBlank { it.id }) }
            .sortedBy { it.second }
    }
        .getOrDefault(emptyList())

    fun open(context: Context, id: String): Boolean {
        HomeGuard.pauseFor(10_000)
        val ok = runCatching {
            context.startActivity(
                Intent(
                        Intent.ACTION_VIEW,
                        TvContract.buildChannelUriForPassthroughInput(id),
                    )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Report.note(
            "TV tools",
            "input $id: " + (if (ok.isSuccess) "opened" else "refused: " + ok.exceptionOrNull()?.javaClass?.simpleName),
        )
        return ok.isSuccess
    }
}
