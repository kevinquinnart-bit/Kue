// v2026.12.31
package art.kquinn.kuetv

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The report

/** The report with the lines saying what it came from, as it stands right now. */
private fun reportText(context: Context, phone: Boolean): String {
    val drive = Recordings.drive(context)
    return Report.text(
        listOf(
            "KueTV, version " + BuildConfig.VERSION_NAME,
            (if (phone) "Phone" else "TV") +
                ": " +
                Build.MANUFACTURER +
                " " +
                Build.MODEL +
                ", Android " +
                Build.VERSION.RELEASE,
            "Add-ons: " +
                AddOnStore.all(context).size +
                " · Google Drive: " +
                (if (!drive.isSetUp) "no keys in this copy" else if (drive.signedIn) "signed in" else "not signed in") +
                " · Set to record: " +
                TimedStore.all(context).size +
                " · Recordings here: " +
                Recordings.here(context).size,
        ) + runCatching { TvProbe.lines(context) }.getOrDefault(listOf("TV inputs: couldn't be asked"))
    )
}

/**
 * The report's page for the phone, on a TV. It is open whenever KueTV is running, so the address works at any time:
 * tied to the Report screen, it shut whenever the screen went, and only worked after opening that screen. Each visit
 * gets the report as it is then. If it ever stops, opening the Report screen opens it again.
 */
internal object ReportPage {
    private var server: PageServer? = null

    /** Opens the page (if it isn't already) and gives its address, or null when it can't be opened. */
    @Synchronized
    fun open(context: Context): String? {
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

/**
 * The report: what the app did and what went wrong, to copy and send. A phone copies it with a button. A TV shows an
 * address to open on a phone on the same Wi-Fi, where the same report can be copied.
 */
@Composable
internal fun ReportScreen(onDone: () -> Unit) {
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
        withFrameNanos {}
        if (!phone) runCatching { first.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize()
            .padding(horizontal = if (phone) 12.dp else 120.dp, vertical = if (phone) 12.dp else 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Problem report",
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp),
        )
        Note("Newest last. No passwords or addresses.")
        if (phone) {
            FocusRow(
                if (copied) "Copied." else "Copy the report",
                {
                    runCatching {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("KueTV report", text))
                        copied = true
                    }
                },
                look = Look.MAIN,
            )
        } else if (address != null) {
            Note("To send it: on your phone, on the same Wi-Fi, open")
            Text(
                address.orEmpty(),
                color = AccentInk,
                fontSize = Sizes.CODE,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp),
            )
            Note("and tap Copy there. This address works whenever KueTV is on.")
        } else if (pageFailed) {
            Note("Couldn't open. Press Done and try again.")
        } else {
            Note("Not on Wi-Fi: read it here.")
        }
        FocusRow("Done", onDone, Modifier.focusRequester(first), look = Look.OTHER)
        // The last of it, to read here.
        Text(
            text.lines().takeLast(if (phone) 40 else 9).joinToString("\n"),
            color = Soft,
            fontSize = 14.sp,
            modifier =
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        )
    }
}

// Updates

/**
 * A newer KueTV is ready: the same card as every Kue app, as KueSounds draws it: one rounded card at the top, the words
 * on the left, Update in yellow with a ring growing out of it until it is pressed, and a cross for Not now. On a TV, OK
 * is Update and Back is Not now. What happens after Update is said in the card itself.
 */
@Composable
internal fun UpdateOfferCard(
    latest: Updates.Latest,
    tap: Array<(() -> Unit)?>,
    onLater: () -> Unit,
    modifier: Modifier,
) {
    val phone = LocalPhone.current
    val context = LocalContext.current
    // Asked again when the switch in Settings is turned, so that the words follow it.
    val quiet = Choices.changes.let { phone && KueUpdate.quiet(context) }
    val u = rememberUpdateGo(latest)
    SideEffect { tap[0] = u.go }
    Row(
        modifier
            .padding(top = if (phone) 12.dp else 24.dp, start = 12.dp, end = 12.dp)
            .widthIn(max = 720.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Looks.panel.copy(alpha = 1f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            u.said
                ?: ("KueTV " +
                    latest.name +
                    " is ready." +
                    if (quiet) " Update now, or it goes on soon after you leave." else ""),
            color = Ink,
            fontSize = if (phone) 15.sp else 18.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        if (!u.busy) {
            Spacer(Modifier.width(10.dp))
            // As KueSounds' Update: yellow words in bold, no filled box, the ring growing out of it.
            Box(
                Modifier.pingRing()
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = "Update", onClick = u.go)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Update", color = Accent, fontSize = if (phone) 15.sp else 18.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = "Not now", onClick = onLater),
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(KueSettings.Icons.CROSS, 18.dp, Soft, 2.2f)
            }
        }
    }
}

/** The switch for updates going on by themselves: on a phone once KueTV is left, on a TV while it is off. */
object UpdateSwitch {
    const val LABEL = "Auto update"

    private fun suitsPhone(context: Context) = !isTv(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** Whether there is a choice here: before Android 12 the device asks about every update. */
    fun suits(context: Context): Boolean = Prepared.suits(context) || suitsPhone(context)

    @Composable
    fun Row() {
        val context = LocalContext.current
        val changes = Choices.changes
        if (Prepared.suits(context)) {
            val on = remember(changes) { Prepared.on(context) }
            val below = "On: while the TV is in standby. Off: only when you press Update."
            FocusRow(LABEL, { Prepared.on(context, !on) }, look = Look.OTHER, below = below, switch = on)
        } else if (suitsPhone(context)) {
            val on = remember(changes) { KueUpdate.byItself(context) }
            val turn = {
                KueUpdate.byItself(context, !on)
                Choices.touch()
            }
            val below = "On: a few minutes after you leave KueTV. Off: only when you tap Update."
            FocusRow(LABEL, turn, look = Look.OTHER, below = below, switch = on)
        }
    }
}

/**
 * KueSounds' live pulse: a ring keeps growing out of the button and fading, until it is pressed. Still when the
 * device's animations are off.
 */
private fun Modifier.pingRing(): Modifier = composed {
    val context = LocalContext.current
    val still = remember {
        runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                ) == 0f
            }
            .getOrDefault(false)
    }
    if (still) return@composed Modifier
    val ease = Easing { t -> 1f - (1f - t) * (1f - t) * (1f - t) }
    val t by
        rememberInfiniteTransition(label = "ping")
            .animateFloat(
                0f,
                1f,
                infiniteRepeatable(tween(KueMotion.RING, easing = ease)),
                label = "pingT",
            )
    val ring = Accent
    drawBehind {
        val grow = 9.dp.toPx() * t
        drawRoundRect(
            ring.copy(alpha = (1f - t) * 0.7f),
            topLeft = Offset(-grow, -grow),
            size = Size(size.width + grow * 2f, size.height + grow * 2f),
            cornerRadius = CornerRadius(24.dp.toPx() + grow),
            style = Stroke(2.dp.toPx()),
        )
    }
}

/** On a TV: shown on opening when a newer version is on the download. */
@Composable
internal fun UpdateOfferScreen(latest: Updates.Latest, onLater: () -> Unit) {
    val phone = LocalPhone.current
    BackHandler { onLater() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        if (!phone) runCatching { first.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "A newer KueTV is ready",
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp),
        )
        Note("You have version " + BuildConfig.VERSION_NAME + ". Version " + latest.name + " is on the download.")
        Spacer(Modifier.height(8.dp))
        UpdateNow(latest, Modifier.focusRequester(first))
        FocusRow("Not now", onLater, look = Look.OTHER)
    }
}

/** Settings › About: the version, and checking for a newer one by hand. */
@Composable
internal fun AboutScreen(onDone: () -> Unit) {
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
        withFrameNanos {}
        if (!phone) runCatching { first.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "About KueTV",
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp),
        )
        Note("Version " + BuildConfig.VERSION_NAME + ". It also checks for a newer version each time it opens.")
        Spacer(Modifier.height(8.dp))
        FocusRow(
            if (checking) "Checking…" else "Check for updates",
            check,
            Modifier.focusRequester(first),
            look = Look.MAIN,
        )
        said?.let { Note(it) }
        found?.let { latest ->
            Note("Version " + latest.name + " is ready.")
            UpdateNow(latest)
        }
        FocusRow("Done", onDone, look = Look.OTHER)
    }
}

/**
 * The row that puts a newer version on: it downloads the app, then hands it to the device's installer, which asks
 * before it installs over this one. The first time, the device has to be told KueTV may do this.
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
        // The ring growing out of it, as in KueSounds.
        u.go,
        if (LocalPhone.current && !u.busy) modifier.pingRing() else modifier,
        look = Look.MAIN,
    )
    u.said?.let { Note(it) }
}

/** Putting a newer version on, and what to say while it does: shared by Settings › About and the update card. */
internal class UpdateGo(val go: () -> Unit, val busy: Boolean, val said: String?, val downloaded: Boolean)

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
                Report.note(
                    "Updates",
                    "not yet allowed to install; settings page " + if (opened) "opened" else "not found",
                )
                said =
                    if (opened)
                        "First, on the page that opened, turn on KueTV. Then come back and choose Update now again."
                    else
                        "First allow KueTV to install apps. On a Fire TV: Settings › My Fire TV › Developer options › Install unknown apps › KueTV › On. Then choose Update now again."
            }
            // Already downloaded in the background: straight to the installer, once it is sure no newer one is out.
            // Asked within the last 5 minutes: straight to the installer, no second asking.
            Updates.readyFor(latest.code) && SystemClock.elapsedRealtime() - Updates.lastChecked < 5 * 60_000L -> {
                said = "Opening the TV's installer…"
                Report.note(
                    "Updates",
                    "installing " +
                        latest.name +
                        ", checked " +
                        (SystemClock.elapsedRealtime() - Updates.lastChecked) / 1000 +
                        " s ago",
                )
                Updates.installNow(context)
            }
            Updates.readyFor(latest.code) -> {
                busy = true
                said = "Checking it's the newest…"
                scope.launch {
                    val newest = withContext(Dispatchers.IO) { runCatching { Updates.check() }.getOrNull() }
                    busy = false
                    if (newest != null && newest.code > Updates.readyCode) {
                        Report.note(
                            "Updates",
                            "offer of " +
                                latest.name +
                                " was out of date: " +
                                newest.name +
                                " is out; getting that instead",
                        )
                        said = "A newer version is out. Getting it now…"
                        Updates.dropOffer()
                        withContext(Dispatchers.IO) { Updates.checkAndFetch(context, byHand = true) }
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
                        withContext(Dispatchers.IO) {
                            Updates.downloadNow(context) { p -> scope.launch { said = "Downloading · $p%" } }
                        }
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

// Health check

/** Settings › Health check: every outside source the app depends on, tried, with a tick or a cross and why. */
@Composable
internal fun HealthScreen(account: Account, library: Library?, onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    BackHandler { onDone() }
    val running = Health.running
    val results = Health.results
    val check: () -> Unit = {
        if (!Health.running)
            scope.launch { withContext(Dispatchers.IO) { runCatching { Health.run(context, account, library) } } }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        if (!phone) runCatching { first.requestFocus() }
        // Always checked afresh on opening, so what it shows is how things are now (the last results show meanwhile).
        check()
    }
    val at =
        remember(Health.lastRunMs) {
            if (Health.lastRunMs == 0L) ""
            else SimpleDateFormat("EEE d MMM, HH:mm", Locale.UK).format(Date(Health.lastRunMs))
        }
    Column(
        Modifier.fillMaxSize()
            .padding(horizontal = if (phone) 12.dp else 140.dp, vertical = if (phone) 12.dp else 24.dp)
    ) {
        Text(
            "Health check",
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
        )
        Note(
            if (running) "Checking everything. This takes up to a minute…"
            else Health.summary(results) + if (at.isEmpty()) "" else " · checked " + at
        )
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).focusRestorer(),
            verticalArrangement = if (phone) Arrangement.spacedBy(6.dp) else Arrangement.Top,
        ) {
            item(key = "check") {
                FocusRow(
                    if (running) "Checking…" else "Check now",
                    check,
                    Modifier.focusRequester(first),
                    look = Look.MAIN,
                )
            }
            item(key = "done") { FocusRow("Done", onDone, look = Look.OTHER) }
            itemsIndexed(results, key = { i, c -> i.toString() + c.name }) { _, c ->
                val mark =
                    when (c.state) {
                        Check.WORKING -> "✓  "
                        Check.DOUBT -> "!  "
                        else -> "✗  NOT WORKING · "
                    }
                HealthRow(mark + c.name, c.detail, c.state)
            }
        }
    }
}

/** One result: its name with a tick, a mark or a cross, and underneath, in full, what was found. */
@Composable
private fun HealthRow(title: String, detail: String, state: Int) {
    var focused by remember { mutableStateOf(false) }
    val (mark, words) = Signs.lead(title)
    val ink =
        when (state) {
            Check.WORKING -> Ink
            Check.DOUBT -> AccentInk
            else -> Bad
        }
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (focused) Looks.faint2 else Color.Transparent)
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (mark != null) KueSettings.Icon(mark.lines, (Sizes.ROW.value * 1.25f).dp, ink, 2f)
            Text(words, color = ink, fontSize = Sizes.ROW, fontWeight = FontWeight.Bold)
        }
        Text(detail, color = Soft, fontSize = 16.sp)
    }
}
