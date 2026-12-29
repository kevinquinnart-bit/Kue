// v2026.12.29.2
package art.kquinn.kuetv

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Recordings

private fun sizeText(bytes: Long): String =
    if (bytes >= 1024L * 1024 * 1024) String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
    else (bytes / (1024 * 1024)).coerceAtLeast(1).toString() + " MB"

/**
 * Recordings: the ones still on this TV or phone first, then the ones in Google Drive. OK plays one. Each row says
 * where the recording is and, while it is being copied to Drive, how far it has got.
 */
@Composable
internal fun Pane.RecordingsPane(
    library: Library,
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
    val inDrive by
        produceState<Result<List<Drive.Saved>>?>(null, changes, Resumes.count) {
            value =
                if (!canCopy) Result.success(emptyList())
                else
                    withContext(Dispatchers.IO) {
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
    // "Channel 4 A Place in the Sun" is the channel, then the programme.
    val stations =
        remember(library) { library.groups.map { it.name }.filter { it.length > 2 }.sortedByDescending { it.length } }
    val byChannel: (String) -> Pair<String, String> = { n ->
        stations
            .firstOrNull { n.startsWith("$it ", ignoreCase = true) }
            ?.let { it to n.substring(it.length + 1).trim() } ?: ("" to n)
    }
    val tell: (String) -> Unit = { kueToast(context, it) }
    val toCome = remember(TimedStore.changes, changes, Resumes.count) { TimedStore.all(context) }
    // Clearing out in one go: every plan to record, series included, and every recording. Each asks for a second OK, so
    // one press never clears the lot.
    val links = remember(SeriesLinks.changes) { SeriesLinks.all(context) }
    var ask2 by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
    ask2?.let { (q, yes, act) ->
        AskBox(
            q,
            "",
            yes,
            "Cancel",
            {
                ask2 = null
                act()
            },
            { ask2 = null },
        )
    }
    fun many(n: Int, one: String, more: String) = n.toString() + " " + if (n == 1) one else more
    val whenText = remember { SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault()) }
    val endText = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    // Videos other apps put on this device, playable here. KueTV asks to see them the first time the row is chosen.
    var allowed by remember { mutableStateOf(DeviceVideos.allowed(context)) }
    var showDevice by remember { mutableStateOf(false) }
    // The cloud recorder's recordings and what it is recording now, asked for each time Recordings is shown and every
    // few seconds after, so one deleted on the TV goes from the phone too, and the other way round.
    var cloudAsk by remember { mutableIntStateOf(0) }
    val cloud by
        produceState<Result<Pair<List<CloudRecorder.Recording>, CloudRecorder.Status>>?>(
            null,
            CloudRecorder.changes,
            CloudRecorder.shareChanges,
            Resumes.count,
            changes,
            cloudAsk,
        ) {
            if (!CloudRecorder.isSet(context)) {
                value = null
                return@produceState
            }
            var first = true
            while (true) {
                if (first || TvRemote.inFront) {
                    val now =
                        withContext(Dispatchers.IO) {
                            runCatching { CloudRecorder.recordings(context) to CloudRecorder.status(context) }
                        }
                    // One missed answer doesn't empty a list that is showing.
                    if (first || now.isSuccess) value = now
                }
                first = false
                delay(CLOUD_AGAIN_MS)
            }
        }
    // OK on one: what it is, and what can be done with it.
    var recMenu by remember { mutableStateOf<Pair<Rec, List<Pair<String, () -> Unit>>>?>(null) }
    recMenu?.let { (r, o) -> OptionsBox(r.title, o, head = { RecordingHead(r, library) }) { recMenu = null } }
    DisposableEffect(Unit) { onDispose { state.recShown = null } }
    var showNet by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    // Ticked, to delete together. On a phone every recording has its box; on a TV they come with "Choose which" under
    // Delete, and OK ticks.
    val ticked = remember { mutableStateMapOf<String, Boolean>() }
    var choosing by remember { mutableStateOf(false) }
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
    if (netOpen && server != null)
        NetworkSheet(
            server,
            netStack,
            onPlay = { videos, i ->
                netOpen = false
                onPlay(videos.map { Playable(it.title, it.url) }, i, false, "net:" + videos[i].id)
            },
            onToTv = { v ->
                scope.launch { tell(withContext(Dispatchers.IO) { TvRemote.videoFromPhone(context, v.url, v.title) }) }
            },
        ) {
            netOpen = false
        }
    val ask =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            allowed = ok
            if (!ok)
                tell(
                    "KueTV wasn't allowed to see the videos. It can be allowed in the TV's settings, under Apps › KueTV › Permissions."
                )
        }
    val onDevice by
        produceState(emptyList<DeviceVideos.Video>(), allowed, Resumes.count, changes) {
            value =
                if (!allowed) emptyList()
                else
                    withContext(Dispatchers.IO) { runCatching { DeviceVideos.list(context) }.getOrDefault(emptyList()) }
        }

    val c = cloud
    val got = c?.getOrNull()
    val nowHere = toCome.filter { p ->
        if (p.whole) p.id == TimedService.wholeNow else p.id in TimedService.running
    }
    val nowCloud = got?.second?.recording.orEmpty()
    val every: (String, String) -> Boolean = { ch, t -> SeriesLinks.has(context, ch, t) }
    // Everything recorded, wherever it is kept, newest first.
    val recs = got?.first.orEmpty().sortedByDescending { it.startMs }
    // Not one being recorded or copied to Google Drive right now: those finish first.
    val doneHere = here.filter {
        it != Recordings.recordingNow && it !in Recordings.timedNow && Recordings.copying?.first != it.name
    }
    val total = recs.size + here.size + saved.size
    val bytes = recs.sumOf { it.bytes } + here.sumOf { it.length() } + saved.sumOf { it.size }
    val plans = toCome.filter { it !in nowHere && nowCloud.none { n -> n.planId == it.id } }
    // Everything that can be deleted now, each with how.
    val deletable: List<Pair<String, () -> Boolean>> =
        recs.map { r -> "cloud:" + r.id to { CloudRecorder.delete(context, r.id) } } +
            doneHere.map { f -> "rec:" + f.name to { f.delete() || !f.exists() } } +
            saved.map { s -> "rec:" + s.id to { runCatching { drive.remove(s.id) }.isSuccess } }
    val chosen = deletable.filter { it.first in ticked }
    BackHandler(enabled = choosing || chosen.isNotEmpty()) {
        choosing = false
        ticked.clear()
    }
    val canTick = if (phone || choosing) deletable.map { it.first }.toSet() else emptySet()
    val deleteThese: (List<Pair<String, () -> Boolean>>) -> Unit = { these ->
        scope.launch {
            if (these.size > 3) tell("Deleting…")
            val failed = withContext(Dispatchers.IO) { these.count { !it.second() } }
            these.forEach { ticked.remove(it.first) }
            choosing = false
            tell(
                if (failed == 0) "Deleted " + many(these.size, "recording", "recordings")
                else many(failed, "recording", "recordings") + " couldn't be deleted. Try again."
            )
            Recordings.changed()
            cloudAsk++
        }
    }
    val askToDelete = {
        val these = chosen
        ask2 = Triple("Delete " + many(these.size, "recording", "recordings") + "?", "Delete") { deleteThese(these) }
    }
    val tickAll = { deletable.forEach { ticked[it.first] = true } }
    val boxFor: (String) -> TickBox? = { k ->
        if (k !in canTick) null
        else TickBox(k in ticked, choosing || chosen.isNotEmpty()) { if (ticked.remove(k) == null) ticked[k] = true }
    }
    // On a TV while choosing: OK held says what to do with the ticked ones, from anywhere in the list.
    val chooseMenu = {
        videoMenu =
            many(chosen.size, "recording", "recordings") + " ticked" to
                listOfNotNull(
                    if (chosen.isNotEmpty()) "Delete " + chosen.size to askToDelete else null,
                    "Select all" to tickAll,
                    "Select none" to { ticked.clear() },
                    "Done" to
                        {
                            choosing = false
                            ticked.clear()
                        },
                )
    }
    // The menu under Delete, whatever part of the list is on screen. It waits for the recorder's first answer.
    if (clearing && (c != null || !CloudRecorder.isSet(context))) {
        val ones: (List<CloudRecorder.Recording>) -> List<Pair<String, () -> Boolean>> = { list ->
            val keys = list.map { "cloud:" + it.id }.toSet()
            deletable.filter { it.first in keys }
        }
        val seen = ones(recs.filter { Watched.isWatched(context, CloudRecorder.videoUrl(context, it.id)) })
        val dead = ones(recs.filter { it.locked })
        val off = plans.filter { !it.whole }
        LaunchedEffect(Unit) {
            clearing = false
            videoMenu =
                (if (deletable.isNotEmpty() || plans.isNotEmpty() || links.isNotEmpty()) "Delete"
                else "Nothing to delete") to
                    listOfNotNull(
                        if (!phone && deletable.isNotEmpty()) "Choose which" to { choosing = true } else null,
                        if (seen.isNotEmpty())
                            "Delete watched (" + seen.size + ")" to
                                {
                                    ask2 =
                                        Triple(
                                            "Delete " +
                                                many(seen.size, "watched recording", "watched recordings") +
                                                "?",
                                            "Delete",
                                        ) {
                                            deleteThese(seen)
                                        }
                                }
                        else null,
                        if (dead.isNotEmpty())
                            "Delete what can't be played (" + dead.size + ")" to
                                {
                                    ask2 =
                                        Triple(
                                            "Delete " + many(dead.size, "recording", "recordings") + "?",
                                            "Delete",
                                        ) {
                                            deleteThese(dead)
                                        }
                                }
                        else null,
                        if (deletable.isNotEmpty())
                            "Delete all recordings (" + deletable.size + ")" to
                                {
                                    ask2 =
                                        Triple(
                                            "Delete all " + many(deletable.size, "recording", "recordings") + "?",
                                            "Delete all",
                                        ) {
                                            deleteThese(deletable)
                                        }
                                }
                        else null,
                        if (plans.isNotEmpty() || links.isNotEmpty())
                            "Take off everything set to record" to
                                {
                                    ask2 =
                                        Triple(
                                            "Take off " +
                                                many(off.size, "programme", "programmes") +
                                                " and " +
                                                many(links.size, "series", "series") +
                                                "?",
                                            "Take off",
                                        ) {
                                            links.forEach {
                                                SeriesLinks.remove(context, it.channelName, it.title)
                                            }
                                            Wishes.replaceAll(context, emptyList())
                                            plans.forEach { TimedStore.remove(context, it) }
                                            tell("Nothing is set to record")
                                        }
                                }
                        else null,
                    )
        }
    }

    Column(fill()) {
        Heading("Recordings")
        when {
            !drive.isSetUp -> Note("Google Drive isn't set up. Recordings stay here.")
            !drive.signedIn -> Note("Not signed in to Google Drive. Recordings stay here.")
        }
        Recordings.problem?.let { Note(it) }
        Recordings.tidied?.let { Note(it) }
        inDrive?.exceptionOrNull()?.let { Note(it.message ?: "Couldn't list the recordings in Google Drive.") }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).focusRestorer()) {
            // Videos on this device and on the network, at the top where they are seen, each opened when chosen.
            item(key = "tools") {
                TileFlow(3, 0.dp, 8.dp) {
                    ToolTile("Device", if (showDevice) "Open" else "Videos", KueSettings.Icons.VIDEO) {
                        showDevice = !showDevice
                    }
                    ToolTile("Network", if (showNet) "Open" else "NAS", KueSettings.Icons.HUB) {
                        showNet = !showNet
                        if (showNet && servers == null) lookForServers()
                    }
                    ToolTile("Delete", "Watched or all", KueSettings.Icons.BIN) { clearing = true }
                    if (PhoneShare.sharing.isNotEmpty())
                        ToolTile("Stop lending to the TV", PhoneShare.sharing, KueSettings.Icons.CAST) {
                            PhoneShare.stop(context)
                        }
                }
            }
            run {
                if (showDevice) {
                    if (!allowed)
                        item(key = "device:ask") {
                            FocusRow(
                                "See the videos on this device",
                                { ask.launch(DeviceVideos.permission) },
                                look = Look.OTHER,
                                below = "Videos from other apps",
                            )
                        }
                    else if (onDevice.isEmpty()) item(key = "device:none") { Note("No videos on this device.") }
                    else
                        itemsIndexed(onDevice, key = { _, v -> "device:" + v.id }) { i, v ->
                            val playHere = {
                                onPlay(
                                    onDevice.map { Playable(DeviceVideos.title(it.name), it.uri) },
                                    i,
                                    false,
                                    "device:" + v.id,
                                )
                            }
                            FocusRow(
                                DeviceVideos.title(v.name),
                                // On a phone: here, or on the TV (the phone lends the file over the Wi-Fi).
                                {
                                    if (!phone) playHere()
                                    else
                                        videoMenu =
                                            DeviceVideos.title(v.name) to
                                                listOf(
                                                    "Play on this phone" to playHere,
                                                    "Play on the TV" to
                                                        {
                                                            scope.launch {
                                                                tell(
                                                                    withContext(Dispatchers.IO) {
                                                                        PhoneShare.playOnTv(
                                                                            context,
                                                                            v.uri,
                                                                            DeviceVideos.title(v.name),
                                                                        )
                                                                    }
                                                                )
                                                            }
                                                        },
                                                )
                                },
                                below =
                                    listOf(
                                            if (v.minutes > 0) "${v.minutes} min" else "",
                                            if (v.bytes > 0) String.format(Locale.UK, "%.1f GB", v.bytes / 1e9) else "",
                                            v.folder,
                                        )
                                        .filter { it.isNotBlank() }
                                        .joinToString(" · "),
                                value = playedOf(v.uri).words,
                            )
                        }
                }
                val found = servers
                if (showNet)
                    item(key = "net:look") {
                        FocusRow(
                            if (looking) "Looking for media servers…"
                            else if (found == null) "Look for media servers" else "Look again",
                            lookForServers,
                            look = Look.OTHER,
                            below = "A NAS or computer on the Wi-Fi",
                        )
                    }
                if (showNet && found != null && found.isEmpty() && !looking)
                    item(key = "net:none") {
                        Note("No media server found. Turn on DLNA on the NAS.")
                    }
                items(if (showNet) found.orEmpty() else emptyList(), key = { "net:" + it.control }) { sv ->
                    FocusRow(
                        sv.name,
                        {
                            if (netServer?.control != sv.control) {
                                netStack.clear()
                                netStack.add("0" to sv.name)
                            }
                            netServer = sv
                            netOpen = true
                        },
                        below = "OK to see its folders",
                    )
                }
            }
            if (c != null && got == null)
                item(key = "cloud:fail") {
                    FocusRow(
                        "The cloud recorder didn't answer",
                        { cloudAsk++ },
                        look = Look.OTHER,
                        below = (c.exceptionOrNull()?.message ?: "") + " · OK to ask again",
                    )
                }

            // Being recorded now, each with a way to stop it.
            if (nowCloud.isNotEmpty() || nowHere.isNotEmpty())
                item(key = "now:h") { Box(Modifier.padding(top = 14.dp)) { Heading("Recording now") } }
            items(nowCloud, key = { "cloud:now:" + it.id }) { n ->
                val plan = Timed(n.planId, n.channel, n.title, "", n.startMs, n.untilMs)
                val rec =
                    Rec(
                        "cloud:" + n.id,
                        n.title,
                        n.channel,
                        n.startMs,
                        n.untilMs,
                        "● Recording until " + endText.format(Date(n.untilMs)),
                        about = toCome.firstOrNull { it.id == n.planId }?.about.orEmpty(),
                    )
                val stop: (Boolean) -> Unit = { keep ->
                    RecordPlans.takeOff(context, plan, keep)
                    tell(if (keep) "Stopped: " + n.title else "Stopped and deleted: " + n.title)
                    scope.launch {
                        delay(5_000)
                        cloudAsk++
                    }
                }
                RecordingRow(
                    rec,
                    library,
                    state,
                    chosen = true,
                    {
                        recMenu =
                            rec to
                                listOfNotNull(
                                    "Watch from the start" to
                                        {
                                            onPlay(
                                                listOf(Playable(n.title, CloudRecorder.videoUrl(context, n.id))),
                                                0,
                                                false,
                                                "cloud:" + n.id,
                                            )
                                        },
                                    "Stop, keep it" to { stop(true) },
                                    "Stop, delete it" to { stop(false) },
                                    if (every(n.channel, n.title))
                                        "Stop, and no more showings" to
                                            {
                                                RecordPlans.stopEvery(context, n.channel, n.title)
                                                stop(false)
                                            }
                                    else null,
                                )
                    },
                )
            }
            items(nowHere, key = { "timed:now:" + it.id }) { p ->
                val rec =
                    Rec(
                        "timed:" + p.id,
                        p.title.ifBlank { p.channel },
                        p.channel,
                        p.startMs,
                        p.stopMs,
                        if (p.whole) "Downloading now" else "● Recording until " + endText.format(Date(p.stopMs)),
                        about = p.about,
                    )
                RecordingRow(
                    rec,
                    library,
                    state,
                    chosen = true,
                    {
                        recMenu =
                            rec to
                                listOf(
                                    "Stop, keep it" to
                                        {
                                            TimedService.stop(p.id)
                                            tell("Stopped: " + rec.title)
                                        }
                                )
                    },
                )
            }

            item(key = "done:h") {
                Column(Modifier.padding(top = 14.dp)) {
                    Heading("Recorded" + if (total > 0) " · " + total + " · " + sizeText(bytes) else "")
                    if (canTick.isNotEmpty())
                        Row(
                            Modifier.padding(start = 8.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GuideChip("Select all", chosen.size == deletable.size, tickAll)
                            GuideChip("Select none", false) { ticked.clear() }
                            if (!phone) {
                                if (chosen.isNotEmpty()) GuideChip("Delete " + chosen.size, true, askToDelete)
                                GuideChip("Done", false) {
                                    choosing = false
                                    ticked.clear()
                                }
                            }
                        }
                }
            }
            if (total == 0)
                item(key = "done:none") {
                    Note("Nothing recorded yet." + (got?.second?.let { " " + it.freeGb.toInt() + " GB free" } ?: ""))
                }
            itemsIndexed(recs, key = { _, r -> "cloud:" + r.id }) { i, r ->
                val rec =
                    Rec(
                        "cloud:" + r.id,
                        r.title,
                        r.channel,
                        r.startMs,
                        r.stopMs,
                        if (r.locked) "Can't be played: locked channel"
                        else
                            "Cloud · " +
                                sizeText(r.bytes) +
                                (if (r.subtitles) " · Subtitles" else "") +
                                if (r.sharedUntil > 0) " · Shared" else "",
                        r.about,
                        CloudRecorder.photoUrl(context, r.id),
                        playUrl = if (r.locked) "" else CloudRecorder.videoUrl(context, r.id),
                    )
                // Watched to the end: the server is told, as the watched ones go first when it runs short of room.
                if (!r.watched && playedOf(rec.playUrl).watched)
                    LaunchedEffect(r.id) { withContext(Dispatchers.IO) { CloudRecorder.watched(context, r.id) } }
                val play = {
                    val good = recs.filterNot { it.locked }
                    onPlay(
                        good.map { Playable(it.title, CloudRecorder.videoUrl(context, it.id)) },
                        good.indexOf(r).coerceAtLeast(0),
                        false,
                        rec.key,
                    )
                }
                val remove: (List<CloudRecorder.Recording>) -> Unit = { list ->
                    scope.launch {
                        val failed =
                            withContext(Dispatchers.IO) { list.count { !CloudRecorder.delete(context, it.id) } }
                        tell(if (failed == 0) "Deleted: " + r.title else "The recorder didn't delete it. Try again.")
                        cloudAsk++
                    }
                }
                val same = recs.filter { it.title.equals(r.title, true) }
                RecordingRow(
                    rec,
                    library,
                    state,
                    false,
                    {
                        recMenu =
                            rec to
                                listOfNotNull(
                                    if (r.locked) null else "Play" to play,
                                    if (r.locked) null
                                    else "Share" to { Share.recording(context, r.id, r.title, rec.line) },
                                    if (r.sharedUntil > 0) "Stop sharing" to { Share.stop(context, r.id, r.title) }
                                    else null,
                                    "Delete" to { remove(listOf(r)) },
                                    if (r.locked) null
                                    else
                                        Watched.isWatched(context, rec.playUrl).let { w ->
                                            (if (w) "Mark as unplayed" else "Mark as watched") to
                                                {
                                                    Watched.set(context, rec.playUrl, !w)
                                                }
                                        },
                                    if (same.size > 1)
                                        "Delete all " + same.size + " of " + r.title to
                                            {
                                                ask2 =
                                                    Triple(
                                                        "Delete all " + same.size + " of " + r.title + "?",
                                                        "Delete all",
                                                    ) {
                                                        remove(same)
                                                    }
                                            }
                                    else null,
                                    if (every(r.channel, r.title))
                                        "Record no more showings" to
                                            {
                                                RecordPlans.stopEvery(context, r.channel, r.title)
                                                tell("No more showings recorded: " + r.title)
                                            }
                                    else null,
                                )
                    },
                    modifier = if (rec.key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                    box = boxFor(rec.key),
                    onHold = if (choosing) chooseMenu else null,
                )
            }
            itemsIndexed(here, key = { _, f -> "here:" + f.name }) { _, file ->
                val going = file == Recordings.recordingNow || file in Recordings.timedNow
                val moving = copying?.first == file.name
                val (station, name) = byChannel(title(file.name))
                val rec =
                    Rec(
                        "rec:" + file.name,
                        name,
                        station,
                        file.lastModified(),
                        0,
                        when {
                            going -> "Recording now"
                            moving -> "Copying to Google Drive · " + copying.second + "%"
                            canCopy -> "Waiting to copy to Google Drive"
                            else -> if (phone) "On this phone" else "On this TV"
                        } + " · " + sizeText(file.length()),
                        playUrl = Uri.fromFile(file).toString(),
                    )
                RecordingRow(
                    rec,
                    library,
                    state,
                    false,
                    {
                        recMenu =
                            rec to
                                listOfNotNull(
                                    "Play" to
                                        {
                                            onPlay(
                                                listOf(Playable(rec.title, Uri.fromFile(file).toString())),
                                                0,
                                                false,
                                                rec.key,
                                            )
                                        },
                                    if (going || !phone) null
                                    else "Share the video" to { Share.file(context, file, rec.title) },
                                    if (going || moving) null
                                    else
                                        "Delete" to
                                            {
                                                file.delete()
                                                Recordings.changed()
                                                tell("Deleted: " + rec.title)
                                            },
                                )
                    },
                    modifier = if (rec.key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                    box = boxFor(rec.key),
                    onHold = if (choosing) chooseMenu else null,
                )
            }
            itemsIndexed(saved, key = { _, s -> "drive:" + s.id }) { _, recording ->
                val (station, name) = byChannel(title(recording.name))
                val rec =
                    Rec(
                        "rec:" + recording.id,
                        name,
                        station,
                        recording.createdMs,
                        0,
                        "Google Drive · " + sizeText(recording.size),
                        playUrl = drive.playUrl(recording.id),
                    )
                RecordingRow(
                    rec,
                    library,
                    state,
                    false,
                    {
                        recMenu =
                            rec to
                                listOf(
                                    "Play" to
                                        {
                                            scope.launch {
                                                val pass = withContext(Dispatchers.IO) { runCatching { drive.token() } }
                                                val token = pass.getOrNull()
                                                if (token != null)
                                                    onPlay(
                                                        listOf(
                                                            Playable(
                                                                rec.title,
                                                                drive.playUrl(recording.id),
                                                                headers = mapOf("Authorization" to "Bearer $token"),
                                                            )
                                                        ),
                                                        0,
                                                        false,
                                                        rec.key,
                                                    )
                                                else {
                                                    tell(
                                                        (pass.exceptionOrNull() as? DriveProblem)?.message
                                                            ?: "Couldn't open Google Drive."
                                                    )
                                                    Recordings.changed()
                                                }
                                            }
                                        },
                                    "Delete" to
                                        {
                                            scope.launch {
                                                val gone =
                                                    withContext(Dispatchers.IO) {
                                                        runCatching { drive.remove(recording.id) }
                                                    }
                                                tell(
                                                    if (gone.isSuccess) "Deleted: " + rec.title
                                                    else
                                                        (gone.exceptionOrNull() as? DriveProblem)?.message
                                                            ?: "Couldn't delete that recording."
                                                )
                                                Recordings.changed()
                                            }
                                        },
                                )
                    },
                    modifier = if (rec.key == state.resumeKey) Modifier.focusRequester(resume) else Modifier,
                    box = boxFor(rec.key),
                    onHold = if (choosing) chooseMenu else null,
                )
            }
            got?.second
                ?.failed
                ?.takeIf { it.isNotEmpty() }
                ?.let { f ->
                    item(key = "cloud:failed") {
                        Note("Couldn't record: " + f.distinct().takeLast(3).joinToString(", "))
                    }
                }

            // Wished for, and in no guide yet.
            val waiting =
                Wishes.changes
                    .let { Wishes.all(context) }
                    .filter { w ->
                        toCome.none { Wishes.fits(it.title, w) } && nowCloud.none { Wishes.fits(it.title, w) }
                    }
            if (waiting.isNotEmpty())
                item(key = "wishes:h") {
                    Box(Modifier.padding(top = 14.dp)) { Heading("Waiting to be listed · " + waiting.size) }
                }
            items(waiting, key = { "wish:$it" }) { w ->
                val rec = Rec("wish:$w", w, "", 0, 0, "Records when a guide lists it · any channel")
                RecordingRow(
                    rec,
                    library,
                    state,
                    false,
                    {
                        recMenu =
                            rec to
                                listOf(
                                    "Don't record it" to
                                        {
                                            Wishes.remove(context, w)
                                            tell("Taken off: $w")
                                        }
                                )
                    },
                )
            }

            // Set to record, still to come.
            if (plans.isNotEmpty())
                item(key = "plans:h") {
                    Box(Modifier.padding(top = 14.dp)) { Heading("Set to record · " + plans.size) }
                }
            val have = got?.second?.have.orEmpty()
            items(plans, key = { "timed:" + it.id }) { p ->
                val linked = every(p.channel, p.title)
                val rec =
                    Rec(
                        "timed:" + p.id,
                        p.title.ifBlank { p.channel },
                        p.channel,
                        if (p.whole) 0 else p.startMs,
                        p.stopMs,
                        if (p.whole) "Waiting to download"
                        else if (p.id in have) "Already recorded · skips"
                        else (if (linked) "Every showing" else "This showing") + " · " + RecordOn.words(p.where),
                        p.about,
                    )
                RecordingRow(
                    rec,
                    library,
                    state,
                    false,
                    {
                        recMenu =
                            rec to
                                listOfNotNull(
                                    (if (p.whole) "Don't download it" else "Don't record this one") to
                                        {
                                            RecordPlans.takeOff(context, p)
                                            tell("Taken off: " + rec.title)
                                        },
                                    if (linked)
                                        "Record no more showings" to
                                            {
                                                RecordPlans.stopEvery(context, p.channel, p.title)
                                                tell("No more showings recorded: " + rec.title)
                                            }
                                    else
                                        Wishes.all(context)
                                            .firstOrNull { p.series && Wishes.fits(p.title, it) }
                                            ?.let { w ->
                                                "Record no more of it" to
                                                    {
                                                        Wishes.remove(context, w)
                                                        tell("No more showings recorded: $w")
                                                    }
                                            },
                                )
                    },
                )
            }
        }
        // Phone: always in reach while anything is ticked, however far down the list.
        if (phone && chosen.isNotEmpty())
            Row(
                Modifier.fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Accent)
                    .press(askToDelete, null)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            ) {
                KueSettings.Icon(KueSettings.Icons.BIN, 22.dp, Color.Black)
                Text(
                    "Delete " + chosen.size,
                    color = Color.Black,
                    fontSize = if (phone) 17.sp else 18.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
    }
}

/** How often the recorder is asked again while Recordings is shown. */
private const val CLOUD_AGAIN_MS = 10_000L

/** A recording's tick box: whether it is ticked, whether others are being ticked now, and what ticks it. */
private class TickBox(val on: Boolean, val busy: Boolean, val flip: () -> Unit)

@Composable
private fun Tick(on: Boolean, focused: Boolean = false) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.size(26.dp)
            .clip(shape)
            .background(if (on) (if (focused) Color.Black else Accent) else Color.Transparent)
            .border(2.dp, if (focused) Color.Black else if (on) Accent else Soft, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (on) KueSettings.Icon(KueSettings.Icons.TICK, 20.dp, if (focused) Accent else Color.Black, 3f)
    }
}

/** One recording, or one to come, for its row, its box and the panel at the side. */
internal class Rec(
    val key: String,
    val title: String,
    val channel: String,
    val startMs: Long,
    val stopMs: Long,
    /** How it stands: where it is kept, or when it will be recorded. */
    val state: String,
    val about: String = "",
    val photo: String? = null,
    /** What it plays from, for its watched mark; empty for one not made yet. */
    val playUrl: String = "",
) {
    /** "Wed 23 Dec 15:00 · 60 min · Channel 4" */
    val line: String
        get() =
            listOf(
                    if (startMs > 0) SimpleDateFormat("EEE d MMM HH:mm", Locale.UK).format(Date(startMs)) else "",
                    if (startMs > 0 && stopMs > startMs) ((stopMs - startMs) / 60_000).toString() + " min" else "",
                    channel,
                )
                .filter { it.isNotBlank() }
                .joinToString(" · ")
}

/** What the guide says about it: kept with the recording, or looked up in the channel's guide. */
@Composable
private fun aboutOf(rec: Rec, library: Library): String {
    val found by
        produceState(rec.about, rec.key, rec.about) {
            value = rec.about
            if (value.isNotBlank() || rec.channel.isBlank() || rec.startMs <= 0) return@produceState
            delay(300)
            val account = library.account ?: return@produceState
            val group = library.groups.firstOrNull { it.name.equals(rec.channel, true) } ?: return@produceState
            val listing = runCatching {
                NowNext.get(account, group.versions[group.start].channel.id, group.guideName)
            }
                .getOrDefault(emptyList())
            value = listing.firstOrNull { it.startMs / 60_000 == rec.startMs / 60_000 }?.description.orEmpty()
        }
    return found
}

/** Its own photo, taken from the recording; the show's picture until there is one; its first letter failing both. */
@Composable
private fun RecPicture(rec: Rec, modifier: Modifier) {
    var failed by remember(rec.key, rec.photo) { mutableStateOf(rec.photo == null) }
    val show by
        produceState("", rec.key, failed) {
            if (failed)
                value =
                    withContext(Dispatchers.IO) {
                        runCatching { CatchUpApps.picture(rec.channel, rec.title) }.getOrDefault("")
                    }
        }
    Box(modifier.background(LocalTone.current.fill), contentAlignment = Alignment.Center) {
        Text(
            rec.title.take(1).uppercase(),
            color = LocalTone.current.sign,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
        )
        if (!failed)
            AsyncImage(
                model = rec.photo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { failed = true },
            )
        else if (show.isNotBlank())
            AsyncImage(
                model = show,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        if (rec.playUrl.isNotEmpty()) PlayedBar(playedOf(rec.playUrl))
    }
}

@Composable
private fun RecordingRow(
    rec: Rec,
    library: Library,
    state: BrowseState,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    box: TickBox? = null,
    onHold: (() -> Unit)? = null,
) {
    val phone = LocalPhone.current
    var focused by remember { mutableStateOf(false) }
    val about = aboutOf(rec, library)
    // Once one is ticked, the whole row ticks. On a phone a held row is ticked too.
    val press = if (box != null && box.busy) box.flip else onClick
    val hold = onHold ?: if (phone && box != null) box.flip else press
    // On a TV the panel beside the list says where it is kept and its size, so the row has room for bigger words.
    val stateLine = phone || !rec.state.startsWith("Cloud · ")
    Row(
        modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .focusRing(focused, RoundedCornerShape(16.dp))
            .background(if (focused) Accent else if (chosen || box?.on == true) Accent.copy(alpha = 0.16f) else Panel)
            .onFocusChanged {
                if (it.isFocused && !focused) state.recShown = rec
                focused = it.isFocused
            }
            .press(press, hold)
            .padding(10.dp),
        verticalAlignment = if (phone && box != null) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!phone && box != null) Tick(box.on, focused)
        Column {
            // Over the picture, with room for a finger around it.
            if (phone && box != null)
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp))
                        .toggleable(box.on, role = Role.Checkbox) { box.flip() }
                        .semantics { contentDescription = "Select " + rec.title }
                        .padding(start = 4.dp, top = 4.dp, end = 60.dp, bottom = 12.dp)
                ) {
                    Tick(box.on)
                }
            RecPicture(
                rec,
                (if (phone) Modifier.size(width = 120.dp, height = 68.dp)
                    else Modifier.size(width = 150.dp, height = 84.dp))
                    .clip(RoundedCornerShape(12.dp)),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    rec.title,
                    color = if (focused) Color.Black else Ink,
                    fontSize = if (phone) 17.sp else Sizes.ROW,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (rec.playUrl.isNotEmpty()) PlayedMark(playedOf(rec.playUrl), small = true)
            }
            Text(
                rec.line,
                color = if (focused) Color.Black else Soft,
                fontSize = if (phone) 13.sp else 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (stateLine)
                Text(
                    rec.state,
                    color = if (focused) Color.Black else AccentInk,
                    fontSize = if (phone) 13.sp else 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            if (about.isNotBlank()) {
                if (phone)
                    Text(
                        about,
                        color = if (focused) Color.Black else Soft,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                // The one the remote is on scrolls through all of it by itself.
                else if (focused) AutoScrollText(about, Color.Black, Sizes.ABOUT, 2, msPerDot = 45)
                else
                    Text(
                        about,
                        color = Soft,
                        fontSize = Sizes.ABOUT,
                        lineHeight = Sizes.ABOUT * 1.3f,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
            }
        }
    }
}

/** At the top of a recording's box: its picture, when it was on and what it is about. */
@Composable
private fun RecordingHead(rec: Rec, library: Library) {
    val about = aboutOf(rec, library)
    Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RecPicture(
            rec,
            Modifier.fillMaxWidth().height(if (LocalPhone.current) 180.dp else 120.dp).clip(RoundedCornerShape(12.dp)),
        )
        Text(
            rec.title,
            color = Ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp, top = 4.dp),
        )
        Text(
            rec.line + " · " + rec.state,
            color = AccentInk,
            fontSize = 14.sp,
            maxLines = 2,
            modifier = Modifier.padding(start = 8.dp),
        )
        if (about.isNotBlank())
            Text(
                about,
                color = Soft,
                fontSize = 14.sp,
                maxLines = if (LocalPhone.current) 6 else 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp),
            )
    }
}

/** Beside the list on a TV: everything known about the recording the remote is on. */
@Composable
internal fun RecordingPanel(rec: Rec, library: Library, modifier: Modifier) {
    val about = aboutOf(rec, library)
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Panel).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RecPicture(rec, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)))
        Text(
            rec.title,
            color = Ink,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(rec.line, color = AccentInk, fontSize = 18.sp, maxLines = 2)
        Text(rec.state, color = Soft, fontSize = 18.sp, maxLines = 2)
        // All the room that is left; more than fits scrolls up by itself.
        if (about.isNotBlank())
            Box(Modifier.weight(1f, fill = false)) { AutoScrollText(about, Soft, Sizes.ABOUT, 30, msPerDot = 45) }
        else Text("The guide sent no details.", color = Soft, fontSize = 18.sp)
    }
}
