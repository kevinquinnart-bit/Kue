// v2026.12.26
package art.kquinn.kuetv

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The engine's step while connecting, in plain words. Empty for a step with nothing useful to say. */
private fun vpnStep(step: String): String =
    when (step) {
        "RESOLVE" -> "looking up the server"
        "TCP_CONNECT",
        "CONNECTING" -> "reaching the server"
        "WAIT" -> "waiting for the server to answer"
        "AUTH" -> "checking the username and password"
        "GET_CONFIG" -> "getting settings from the server"
        "ASSIGN_IP",
        "ADD_ROUTES" -> "setting up the connection"
        "RECONNECTING",
        "CONNECTRETRY" -> "trying again"
        "NONETWORK" -> "waiting for the internet"
        else -> ""
    }

/** VPN Jantit's free Dublin server (Ireland 1): the link to its OpenVPN file. */
private const val JANTIT_IRELAND = "https://www.vpnjantit.com/download-openvpn.php?server=ie1"

/** The VPN in a few words, for the Settings list. */
internal fun vpnLine(context: Context): String =
    when {
        PhoneLink.isOn(context) -> "Phone's connection: on"
        Vpn.details(context).isEmpty -> "Not set up"
        Vpn.isOn -> "On"
        Vpn.isTrying -> "Connecting…"
        else -> "Off"
    } + if (Vpn.connectOnOpen(context)) " · connects when KueTV opens" else ""

/** The phone's connection, for the Irish players on the TV: the same switch on the phone and on the TV. */
@Composable
private fun PhoneLinkRow(modifier: Modifier) {
    val context = LocalContext.current
    val on = remember(PhoneLink.changes) { PhoneLink.isOn(context) }
    val players = remember {
        TvAppList.all.filter { it.country == TvAppList.IRELAND }.joinToString(", ") { it.title }
    }
    // Looked at again as the page opens, so it says how things are now.
    LaunchedEffect(Unit) { PhoneLink.knock() }
    FocusRow(
        PhoneLink.NAME,
        { PhoneLink.turn(context, !on) },
        modifier,
        look = Look.OTHER,
        switch = on,
        below = if (on) PhoneLink.stands.ifEmpty { "Looking…" } else players,
    )
}

/** Whether [context]'s own screen is the one in front: KueTV can have a second one open behind it. */
private fun inFront(context: Context): Boolean =
    (context as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: TvRemote.inFront

/** The phone lending the TV its connection: the TV asks, once, whether KueTV may run a VPN. */
@Composable
internal fun PhoneLinkQuestion() {
    val context = LocalContext.current
    val question =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            PhoneLink.answered(context, it.resultCode == Activity.RESULT_OK)
        }
    LaunchedEffect(PhoneLink.asking) {
        if (!PhoneLink.asking) return@LaunchedEffect
        // With this screen in front, never before: KueTV opened after its question closes it unanswered.
        snapshotFlow { Resumes.count }.first { inFront(context) }
        PhoneLink.ask(context) { question.launch(it) }
    }
    LaunchedEffect(Unit) { PhoneLink.resume(context, ask = true) }
}

/** How the VPN is, in plain words, and whether that is good, under way, or a problem. */
private fun vpnStatus(level: de.blinkt.openvpn.core.ConnectionStatus): Status =
    when (level) {
        de.blinkt.openvpn.core.ConnectionStatus.LEVEL_CONNECTED -> Status("VPN on.", Status.OK)
        de.blinkt.openvpn.core.ConnectionStatus.LEVEL_START,
        de.blinkt.openvpn.core.ConnectionStatus.LEVEL_CONNECTING_NO_SERVER_REPLY_YET,
        de.blinkt.openvpn.core.ConnectionStatus.LEVEL_CONNECTING_SERVER_REPLIED -> {
            val doing = vpnStep(Vpn.step)
            val stuck = Vpn.startedMs > 0 && System.currentTimeMillis() - Vpn.startedMs > 45_000
            Status(
                "Connecting" +
                    (if (doing.isEmpty()) "…" else ": $doing…") +
                    if (stuck)
                        "\nStill not connected after 45 seconds. Send the Report lines starting \"VPN\" so the cause can be found."
                    else "",
                if (stuck) Status.WARN else Status.BUSY,
            )
        }
        de.blinkt.openvpn.core.ConnectionStatus.LEVEL_WAITING_FOR_USER_INPUT ->
            Status("The VPN is asking for a username and password. Add them with the file.", Status.WARN)
        de.blinkt.openvpn.core.ConnectionStatus.LEVEL_AUTH_FAILED ->
            Status(
                "The VPN refused the username or password. If the account has run out, make a new one and add it here again.",
                Status.FAIL,
            )
        de.blinkt.openvpn.core.ConnectionStatus.LEVEL_NONETWORK -> Status("Waiting for the internet.", Status.WARN)
        de.blinkt.openvpn.core.ConnectionStatus.LEVEL_VPNPAUSED -> Status("The VPN is paused.", Status.WARN)
        else -> Status("VPN off.", Status.INFO)
    }

/**
 * Settings › VPN. First the phone's connection for the TV, then the device's own VPN. With no details for that yet:
 * where to get them, and the boxes for them (easiest from the phone). With details: Connect or Disconnect, where the
 * device appears to be, connecting on opening, and changing or removing the details. The box above them always says how
 * the VPN is.
 */
@Composable
internal fun VpnScreen(onDone: () -> Unit) {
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
                said =
                    try {
                        val text =
                            withContext(Dispatchers.IO) { if (config.isNotBlank()) config else Vpn.fetch(typedLink) }
                        val reading = Vpn.keep(context, text, u, p)
                        editing = false
                        link = ""
                        Report.note(
                            "VPN",
                            "details added: server " +
                                reading.server +
                                if (reading.wantsLogin) ", with a login" else "",
                        )
                        if (reading.wantsLogin && (u.isBlank() || p.isBlank())) {
                            Status(
                                "Kept the file for " +
                                    reading.server +
                                    ". It needs a username and password too: add them before connecting.",
                                Status.WARN,
                            )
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
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) connect()
            else
                said =
                    Status(
                        "The device wasn't given permission for KueTV's VPN, so it can't connect. Choose Connect to be asked again.",
                        Status.FAIL,
                    )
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
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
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
                val found =
                    withContext(Dispatchers.IO) {
                        runCatching { Vpn.where().toString() }
                            .getOrElse { "Couldn't check: " + (it.message ?: "no answer") }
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
        val server =
            if (phone || !adding) null
            else
                PhoneSetup(
                    onVpn = { c, l, u, p ->
                        main.post {
                            user = u
                            pass = p
                            keep(c, l, u, p)
                        }
                    }
                ) { _, _, _, _ ->
                }
        phoneAddress = server?.start()
        onDispose { server?.stop() }
    }
    // The remote starts at the top of the page, and goes to the next thing to do once details are added or changed.
    val first = remember { FocusRequester() }
    val next = remember { FocusRequester() }
    var opened by remember { mutableStateOf(false) }
    LaunchedEffect(adding) {
        withFrameNanos {}
        withFrameNanos {}
        if (!phone) runCatching { (if (opened) next else first).requestFocus() }
        opened = true
    }
    val device = if (phone) "phone" else "TV"
    // The same headed boxes as the rest of Settings: the phone's connection first, then the device's own VPN.
    val boxes: @Composable (@Composable () -> Unit) -> Unit = { own ->
        SectionFlow(12.dp, Modifier) {
            SettingsPanel("Irish players on the TV") { PhoneLinkRow(Modifier.focusRequester(first)) }
            SettingsPanel("VPN on this $device", own)
        }
    }
    // The main button is yellow on the phone. On the TV it is a line like the rest: yellow is where the remote is.
    val main = if (phone) Look.MAIN else Look.OTHER
    if (adding) {
        Page("VPN", "", null) {
            boxes {
                Note("Covers the whole $device while it's on.")
                // KueTV's answer shows by the buttons instead, where it is seen.
                if (said == null && !details.isEmpty) StatusBox(vpnStatus(Vpn.level))
                phoneAddress?.let { Note("Easier from your phone: open $it") }
                Field("VPN username", user, modifier = Modifier.focusRequester(next)) { user = it }
                Field("VPN password", pass, secret = true) { pass = it }
                // One press: KueTV fetches the Dublin server's file itself and keeps it with the login above.
                FocusRow(
                    if (busy) "Reading…" else "Use VPN Jantit's Dublin server",
                    { keep("", JANTIT_IRELAND, user, pass) },
                    look = main,
                    below = "Free · make the login on their page first",
                )
                // KueTV's answer, here by the buttons, so it is seen without going back to the top.
                said?.let { StatusBox(it) }
                Fold("VPN|Another VPN", "Another VPN") {
                    if (phone)
                        FocusRow("Choose its OpenVPN file on this phone", { pick.launch("*/*") }, look = Look.OTHER)
                    Field("Or a link to its OpenVPN file", link) { link = it }
                    FocusRow(
                        if (busy) "Reading…" else "Add that link with this login",
                        { keep("", link, user, pass) },
                        look = Look.OTHER,
                    )
                    if (!details.isEmpty)
                        FocusRow(
                            "Keep the file I have, with this username and password",
                            { keep(details.config, "", user, pass) },
                            look = Look.OTHER,
                        )
                }
                Fold("VPN|Where to get a free Irish one", "Where to get a free Irish one") {
                    InfoPanel(
                        "VPN Jantit has a free server in Dublin. On their page, make an account for the server called Ireland 1:\n" +
                            "https://www.vpnjantit.com/create-free-account?server=ie1&type=OpenVPN\n" +
                            "Type the username and password above exactly as their page shows them (they add -vpnjantit.com to the username), then choose \"Use VPN Jantit's Dublin server\".\n" +
                            "A free account there lasts 7 days. When it runs out, KueTV says so: make a new one and add it here again."
                    )
                }
            }
            FocusRow(
                if (details.isEmpty) "‹ Back" else "‹ Back, without changing anything",
                { if (editing) editing = false else onDone() },
                look = Look.OTHER,
            )
        }
    } else {
        val server = remember(details) { runCatching { Vpn.read(details.config).server }.getOrDefault("?") }
        val auto = remember(Vpn.changes) { Vpn.connectOnOpen(context) }
        // While connecting, the box is looked at again every few seconds, so a connection that is stuck is said to be.
        var tick by remember { mutableIntStateOf(0) }
        LaunchedEffect(Vpn.isTrying) {
            while (Vpn.isTrying) {
                delay(5_000)
                tick++
            }
        }
        val shown = remember(tick, Vpn.level, Vpn.step) { vpnStatus(Vpn.level) }
        Page("VPN", "", null) {
            boxes {
                Note("Server: $server")
                StatusBox(said ?: shown)
                if (Vpn.isOn || Vpn.isTrying) {
                    FocusRow(
                        "Disconnect",
                        {
                            Vpn.stop(context)
                            said = null
                        },
                        Modifier.focusRequester(next),
                        look = main,
                    )
                } else {
                    FocusRow("Connect", connectOrAsk, Modifier.focusRequester(next), look = main)
                }
                FocusRow(
                    "Where the $device appears to be",
                    checkWhere,
                    look = Look.OTHER,
                    value = where ?: "Press to check",
                )
                FocusRow(
                    "Connect when KueTV opens",
                    { Vpn.connectOnOpen(context, !auto) },
                    look = Look.OTHER,
                    switch = auto,
                )
                FocusRow(
                    "Change the VPN file or login",
                    {
                        editing = true
                        said = null
                    },
                    look = Look.OTHER,
                )
                FocusRow(
                    "Remove the VPN details",
                    {
                        if (Vpn.isOn || Vpn.isTrying) Vpn.stop(context)
                        Vpn.forget(context)
                        said = Status("Removed.", Status.OK)
                    },
                    look = Look.OTHER,
                )
                Fold("VPN|How it works", "How it works") {
                    InfoPanel(
                        "While the VPN is on, everything on this $device goes through it, not just KueTV.\n" +
                            "Your home Wi-Fi stays reachable, so the phone page and keeping in step still work.\n" +
                            "A free account that runs out shows here as refused: make a new one and add it again."
                    )
                }
            }
            FocusRow("‹ Back", onDone, look = Look.OTHER)
        }
    }
}
