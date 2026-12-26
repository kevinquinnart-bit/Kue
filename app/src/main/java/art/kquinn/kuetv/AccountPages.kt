// v2026.12.26.2
package art.kquinn.kuetv

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import art.kquinn.kuetv.TrText as Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Setup

@Composable
internal fun SetupScreen(
    current: Account,
    canCancel: Boolean,
    onCancel: () -> Unit,
    onSave: (Account) -> Unit,
    onNoProvider: (() -> Unit)? = null,
) {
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
            Text(
                address,
                color = AccentInk,
                fontSize = Sizes.CODE,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 10.dp),
            )
            Text("and type your provider details. Same Wi-Fi as this TV.", color = Soft, fontSize = Sizes.BODY)
        } else {
            Text(
                if (phone) "Type your provider details in the boxes below."
                else "Type your provider details in the boxes on the right.",
                color = Soft,
                fontSize = Sizes.BODY,
            )
        }
        warning?.let {
            Text(
                it,
                color = AccentInk,
                fontSize = Sizes.BODY,
                modifier = Modifier.padding(top = if (phone) 10.dp else 26.dp),
            )
        }
    }
    val form: @Composable () -> Unit = {
        // The keyboard's own button moves to the next box, and on the last one it saves.
        Field("Server address", server) { server = it }
        Field("Username (or MAC address, for a portal)", user) { user = it }
        Field("Password", pass) { pass = it }
        Field("Or one playlist link", playlist, onDone = { submit(server, user, pass, playlist) }) { playlist = it }
        Spacer(Modifier.height(6.dp))
        FocusRow("Save", { submit(server, user, pass, playlist) }, look = Look.MAIN)
        // Set up on another device already: the two find each other and share it all by themselves ([Sync]).
        if (!canCancel)
            Note(
                "On your other device already? Open KueTV there, on the same Wi-Fi, and it all comes across by itself."
            )
        // No provider at all: free channel lists and add-ons can still be used.
        if (onNoProvider != null) FocusRow("Use without a provider", onNoProvider, look = Look.OTHER)
        if (canCancel) FocusRow("Cancel", onCancel, look = Look.OTHER)
    }
    if (phone) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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

/**
 * Signing in to Google Drive. The screen shows a short code; the user opens google.com/device on a phone or computer,
 * types it, and picks the Google account the recordings should go to.
 */
@Composable
internal fun DriveSignInScreen(onDone: () -> Unit) {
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
                if (System.currentTimeMillis() > asked.expiresAtMs)
                    throw DriveProblem("That code ran out of time. Start again.")
                // Google not answering one check is not the end of the sign-in: the code is still good, so keep
                // checking. It happens while KueTV sits behind the web page the code is being typed into.
                val finished =
                    try {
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
        withFrameNanos {}
        runCatching { first.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = if (phone) 12.dp else 220.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        val line: @Composable (String) -> Unit = {
            Text(it, color = Soft, fontSize = Sizes.BODY, modifier = Modifier.padding(start = 16.dp))
        }
        val big: @Composable (String) -> Unit = {
            Text(
                it,
                color = AccentInk,
                fontSize = Sizes.CODE,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 14.dp),
            )
        }
        Text(
            "Google Drive",
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, bottom = 20.dp),
        )
        when {
            done -> {
                line("Signed in" + if (drive.email.isBlank()) "." else " as " + drive.email + ".")
                line("Recordings will be copied to the folder \"" + Drive.FOLDER + "\".")
                Spacer(Modifier.height(20.dp))
                FocusRow("Done", onDone, Modifier.focusRequester(first), look = Look.MAIN)
            }
            problem != null -> {
                Text(
                    problem.orEmpty(),
                    color = Ink,
                    fontSize = Sizes.ROW,
                    modifier = Modifier.padding(start = 16.dp, bottom = 26.dp),
                )
                FocusRow("Try again", { attempt++ }, Modifier.focusRequester(first), look = Look.MAIN)
                Spacer(Modifier.height(8.dp))
                FocusRow("Back", onDone, look = Look.OTHER)
            }
            shown == null ->
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentInk)
                }
            else -> {
                line(
                    if (phone) "The button below copies this code and opens this page:"
                    else "On your phone or computer, open"
                )
                big(shown.url.removePrefix("https://").removePrefix("www."))
                line(if (phone) "Paste the code there:" else "and type this code:")
                big(shown.userCode)
                line(
                    "Then choose the Google account your recordings should go to." +
                        if (phone) " Come back here afterwards." else " This screen moves on by itself."
                )
                Spacer(Modifier.height(20.dp))
                if (phone) {
                    FocusRow(
                        "Copy the code and open the page",
                        {
                            runCatching {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("KueTV code", shown.userCode))
                            }
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(shown.url))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        },
                        look = Look.MAIN,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                FocusRow("Cancel", onDone, Modifier.focusRequester(first), look = Look.OTHER)
            }
        }
    }
}

// Add-ons

/** What a film or episode uses to ask the add-ons for streams; null when no add-on gives streams. */
internal fun streamFinder(
    addOns: List<AddOn>,
    type: String,
    name: String,
    season: Int?,
    episode: Int?,
    lang: Lang,
    knownId: String? = null,
): (suspend () -> Search)? {
    if (addOns.none { it.streams }) return null
    return { withContext(Dispatchers.IO) { AddOns.streamsFor(addOns, type, name, season, episode, lang, knownId) } }
}

/**
 * Before a provider's channel plays while recordings take every screen the provider allows: what is recording, and the
 * choice of stopping it to watch, watching anyway (it may keep stopping), or not.
 */
@Composable
internal fun ScreenClashScreen(
    name: String,
    recs: List<Timed>,
    screens: Int,
    onStop: (List<Timed>) -> Unit,
    onWatch: () -> Unit,
    onCancel: () -> Unit,
) {
    val phone = LocalPhone.current
    BackHandler { onCancel() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        if (!phone) runCatching { first.requestFocus() }
    }
    val what =
        recs.joinToString(", ") {
            it.channel + if (it.title.isNotBlank() && it.title != "recorded by time") " · " + it.title else ""
        }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "● Recording now",
            color = Accent,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp),
        )
        Note(
            what +
                (if (recs.size == 1) " is" else " are") +
                " being recorded. Your provider allows " +
                (if (screens == 1) "1 screen" else "$screens screens") +
                " at once, and the recording is using " +
                (if (screens == 1) "it" else "them") +
                ", so $name may keep stopping and starting."
        )
        Spacer(Modifier.height(8.dp))
        FocusRow(
            "Stop the recording and watch $name",
            { onStop(recs) },
            Modifier.focusRequester(first),
            look = Look.MAIN,
            below = "What it has recorded so far is kept in Recordings",
        )
        FocusRow(
            "Watch anyway",
            onWatch,
            look = Look.OTHER,
            below = "The recording carries on; both may stop and start",
        )
        FocusRow("Cancel", onCancel, look = Look.OTHER)
    }
}

/** The cloud recorder is on the provider's one connection. The recording comes first unless the user says otherwise. */
@Composable
internal fun CloudClashScreen(title: String, onWatch: () -> Unit, onCancel: () -> Unit) {
    val phone = LocalPhone.current
    BackHandler { onCancel() }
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
            "● Recording " + title,
            color = Accent,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp),
        )
        Note("It needs your provider's one connection.")
        FocusRow("Keep the recording clean", onCancel, Modifier.focusRequester(first), look = Look.MAIN)
        FocusRow("Watch anyway", onWatch, look = Look.OTHER, below = "Both may stop and start")
    }
}

/** A film or episode that can play from two places: the user picks which. It opens on the one picked last time. */
@Composable
internal fun CopyChoiceScreen(name: String, onAddOn: () -> Unit, onProvider: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    BackHandler { onCancel() }
    val last = remember { Choices.copyPick(context) }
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
            name,
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp),
        )
        Note("Which copy do you want to play?")
        Spacer(Modifier.height(8.dp))
        FocusRow(
            "Add-on stream",
            onAddOn,
            if (last == 0) Modifier.focusRequester(first) else Modifier,
            look = if (last == 0) Look.MAIN else Look.OTHER,
        )
        FocusRow(
            "Your provider's copy",
            onProvider,
            if (last == 1) Modifier.focusRequester(first) else Modifier,
            look = if (last == 1) Look.MAIN else Look.OTHER,
        )
        FocusRow("Cancel", onCancel, look = Look.OTHER)
        Note("Best stream with subtitles first, then your provider's.")
    }
}

// Free channel lists

/**
 * Free channel lists: playlists of channels that are free to watch on the internet, added by their links. A free
 * channel with the same name as one of the provider's becomes that channel's backup. The rest show in Live TV under
 * categories that start "Free:". KueTV comes with none.
 */
@Composable
internal fun FreeListsScreen(channelCount: Int, onDone: () -> Unit, onWatch: () -> Unit) {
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
                // A channel list or an add-on, whichever the link is. It is read before it is kept, so a dead link is
                // never added.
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
        val server =
            if (phone) null
            else PhoneSetup(onAddOn = { typed -> main.post { add(typed) } }, freeList = true) { _, _, _, _ -> }
        phoneAddress = server?.start()
        onDispose { server?.stop() }
    }

    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 36.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Free channel lists",
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp),
        )
        Note("Tried when your provider's channel won't play.")
        // What has been added can be watched straight away.
        if (lists.isNotEmpty()) {
            FocusRow(
                if (channelCount > 0) "Watch the free channels ($channelCount)"
                else "Watch the free channels (still loading)",
                onWatch,
                look = Look.MAIN,
                below = "Also in Live TV, at the top of the categories, under \"Free:\"",
            )
        }
        // One press adds a ready-made list.
        val ready = FreeStore.ready.filter { it.second !in lists }
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            withFrameNanos {}
            if (!phone) runCatching { first.requestFocus() }
        }
        if (ready.isNotEmpty())
            Fold(
                "Free lists|Add with one press",
                "Add with one press",
                below = ready.size.toString() + " ready-made lists",
            ) {
                ready.forEach { (name, address) -> FocusRow("Add " + name, { add(address) }, look = Look.OTHER) }
            }
        Fold("Free lists|Add any list by its link", "Add any list by its link", Modifier.focusRequester(first)) {
            phoneAddress?.let { address ->
                Note("Easiest: on your phone, on the same Wi-Fi, open")
                Text(
                    address,
                    color = AccentInk,
                    fontSize = Sizes.CODE,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp),
                )
                Note("and paste the link there.")
            }
            Field("Channel list or add-on link", link, onDone = { add(link) }) { link = it }
            FocusRow(if (busy) "Reading the list…" else "Add", { add(link) }, look = Look.MAIN)
        }
        said?.let {
            StatusBox(Status(it, if (it.startsWith("Added") || it.startsWith("Removed")) Status.OK else Status.INFO))
        }
        if (lists.isNotEmpty())
            Fold("Free lists|Added", "Added", below = lists.size.toString() + " lists") {
                lists.forEach { list ->
                    val health =
                        when (Health.stateOf("Free list: " + FreeStore.label(list))) {
                            Check.WORKING -> "✓ working · "
                            Check.DOUBT -> "! look at Health check · "
                            Check.DEAD -> "✗ NOT WORKING · "
                            else -> ""
                        }
                    FocusRow(
                        health + "Remove " + FreeStore.label(list),
                        {
                            FreeStore.remove(context, list)
                            said = "Removed."
                        },
                        look = Look.OTHER,
                        below = list,
                    )
                }
            }
        FocusRow("Done", onDone, look = Look.OTHER)
    }
}

// Own aerial numbers

/**
 * The viewer's own aerial channel numbers: sent from the phone (lines of "number name", or a link to a file of them),
 * or a link typed here. They come before the list's numbers, so On aerial works in a country KueTV has no list for.
 */
@Composable
internal fun AerialOwnScreen(onDone: () -> Unit) {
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
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 36.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Your own aerial numbers",
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp),
        )
        Note("Each channel's number on your TV and its name.")
        phoneAddress?.let { address ->
            Note("Easiest: on your phone, on the same Wi-Fi, open")
            Text(
                address,
                color = AccentInk,
                fontSize = Sizes.CODE,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp),
            )
            Note("and type them, one a line: 101 BBC One")
        }
        Field("Or a link to a file of them", link, onDone = { keep("", link) }) { link = it }
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            withFrameNanos {}
            if (!phone) runCatching { first.requestFocus() }
        }
        FocusRow(
            if (busy) "Reading…" else "Add from the link",
            { keep("", link) },
            Modifier.focusRequester(first),
            look = Look.MAIN,
            below = "A text or .m3u file",
        )
        said?.let { StatusBox(Status(it, if (it.startsWith("Added")) Status.OK else Status.INFO)) }
        if (own != null) {
            Fold("Aerial own|In use", "In use (" + own.channels.map { it.number }.distinct().size + ")") {
                FocusRow(
                    "Remove your own numbers",
                    {
                        AerialLists.clearOwn(context)
                        link = ""
                        said = "Removed. The list's numbers are used again."
                    },
                    look = Look.OTHER,
                )
                own.channels
                    .distinctBy { it.number }
                    .sortedBy { it.number }
                    .forEach { c ->
                        FocusRow(
                            c.number.toString() + "  " + c.name,
                            {
                                if (!Aerial.openChannel(context, c.number))
                                    kueToast(context, "Aerial channel " + c.number + " wouldn't open.")
                            },
                            look = Look.OTHER,
                            below = "OK to check it on the aerial",
                        )
                    }
            }
        }
        FocusRow("Done", onDone, look = Look.OTHER)
    }
}

// Aerial set-up

/**
 * Aerial set-up: each TV numbers its aerial channels its own way, and some won't show KueTV their list. So each channel
 * of the list in use is opened on the aerial here, and the viewer puts any wrong number right. The numbers are kept on
 * this TV and come before the list's. One channel put right can show the TV numbers the way another list does (BBC One
 * on 1 is Freely's way), and that list is offered for every channel.
 */
@Composable
internal fun AerialSetupScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val tick = Aerial.changes
    val plan = remember(tick) { AerialLists.current }
    val own = remember(tick) { AerialLists.own }
    // Each channel of the list once: its number in the list, and every name it goes by.
    val channels =
        remember(plan) {
            plan
                ?.channels
                .orEmpty()
                .groupBy { it.number }
                .toSortedMap()
                .map { (n, cs) -> n to cs.map { it.name }.distinct() }
        }
    var open by remember { mutableStateOf<Int?>(null) }
    var typed by remember { mutableStateOf("") }
    var said by remember { mutableStateOf<String?>(null) }
    var offer by remember { mutableStateOf<AerialLists.Plan?>(null) }
    BackHandler { onDone() }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        if (!phone) runCatching { first.requestFocus() }
    }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (phone) 12.dp else 220.dp, vertical = if (phone) 12.dp else 36.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Aerial set-up",
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp),
        )
        Note("OK on a channel, then Watch it. Wrong one? Type the right number.")
        if (plan == null) {
            Note("No aerial list for this country. Add your own in Settings › This TV.")
        }
        FocusRow(
            "Done",
            onDone,
            Modifier.focusRequester(first),
            look = Look.MAIN,
            below = "Using the " + (plan?.label ?: "no") + " numbers, with yours first",
        )
        said?.let { StatusBox(Status(it, if (it.startsWith("Saved")) Status.OK else Status.INFO)) }
        offer?.let { other ->
            FocusRow(
                "Use the " + other.label + " numbers for every channel",
                {
                    AerialLists.choose(context, other.id)
                    said = "Now using the " + other.label + " numbers. Check a few more to be sure."
                    offer = null
                    open = null
                },
                look = Look.MAIN,
                below = "This TV looks like it numbers its channels that way",
            )
        }
        channels.forEach { (listNumber, names) ->
            val name = names.first()
            val number = own?.numbers?.get(Aerial.key(name)) ?: listNumber
            val mine = remember(tick, name) { AerialLists.setUp(context, name) }
            FocusRow(
                (if (mine) "✓ " else "") + number.toString() + "  " + name,
                {
                    open = if (open == listNumber) null else listNumber
                    typed = number.toString()
                    said = null
                },
                look = Look.OTHER,
                arrow = open == listNumber,
                below = if (mine) "Set on this TV" else null,
            )
            if (open == listNumber) {
                FocusRow(
                    "Watch it on $number",
                    {
                        if (!Aerial.openChannel(context, number))
                            kueToast(context, "Aerial channel $number wouldn't open.")
                    },
                    look = Look.OTHER,
                    below = "Back comes here again",
                )
                FocusRow(
                    "It's right",
                    {
                        AerialLists.setNumber(context, names, number)
                        said = "Saved: $name is $number on this TV."
                        open = null
                    },
                    look = Look.OTHER,
                )
                Field("The right number for $name", typed, onDone = null) {
                    typed = it.filter { c -> c.isDigit() }.take(4)
                }
                FocusRow(
                    "Save this number",
                    {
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
                    },
                    look = Look.OTHER,
                )
            }
        }
        if (remember(tick) { AerialLists.setUpCount(context) } > 0) {
            FocusRow(
                "Clear this TV's set-up",
                {
                    AerialLists.clearSetup(context)
                    said = "Cleared. The list's numbers are used again."
                },
                look = Look.OTHER,
            )
        }
    }
}

// Stremio

/**
 * An add-ons account (Stremio or Nuvio), on its own page. Signed out: sign in, typing here or on the phone. Signed in:
 * who, bring the add-ons in now, sign out, and how it works. Which add-ons work is on the My add-ons page.
 */
@Composable
internal fun AccountScreen(account: AddOnAccount, onDone: () -> Unit) {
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
                status =
                    try {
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
    val bring: () -> Unit = {
        run("Asking the account…") {
            withContext(Dispatchers.IO) { Stremio.say(account.bringIn(context), account.label) }
        }
    }
    val signIn: (String, String) -> Unit = { e, p ->
        run("Signing in…") {
            withContext(Dispatchers.IO) {
                    account.signIn(context, e, p)
                    "Signed in. " + Stremio.say(account.bringIn(context), account.label)
                }
                .also { password = "" }
        }
    }
    // While signed out, a TV also answers the phone, so the email and password can be typed there.
    DisposableEffect(key.isEmpty()) {
        val main = Handler(Looper.getMainLooper())
        val server =
            if (phone || key.isNotEmpty()) null
            else
                PhoneSetup(onStremio = { e, p -> main.post { signIn(e, p) } }, accountName = account.label) { _, _, _, _
                    ->
                }
        phoneAddress = server?.start()
        onDispose { server?.stop() }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(key) {
        withFrameNanos {}
        withFrameNanos {}
        if (!phone) runCatching { first.requestFocus() }
    }
    if (key.isNotEmpty()) {
        Page(
            "✓ " + account.email(context),
            "Your add-ons account. Add-ons added or removed here change there too.",
            status,
        ) {
            FocusRow(
                if (busy) "Asking the account…" else "Bring in my add-ons now",
                bring,
                Modifier.focusRequester(first),
                look = Look.MAIN,
            )
            FocusRow(
                "Sign out of this account",
                {
                    account.signOut(context)
                    status = Status("Signed out. The add-ons already here stay.", Status.OK)
                },
                look = Look.OTHER,
            )
            Fold(account.label + "|How it works", "How it works") {
                InfoPanel(
                    "This account holds the list of add-ons.\n" +
                        "Adding or removing one in KueTV does the same on the account.\n" +
                        "Changes made elsewhere come into KueTV each time KueTV opens.\n" +
                        if (account === Nuvio) "TV and phone share the list when synced."
                        else "TV and phone share this when synced."
                )
                Note("Which work: Settings › Movies and series.")
            }
            FocusRow("‹ Back", onDone, look = Look.OTHER)
        }
    } else {
        Page(
            "Add your " + account.label + " account",
            "Sign in once with your " +
                account.label +
                " email and password, and every add-on on that account comes in. The password isn't kept.",
            status,
        ) {
            phoneAddress?.let { address ->
                InfoPanel("Easiest: on your phone, on the same Wi-Fi, open " + address + " and type them there.")
            }
            Field("Email", email, modifier = Modifier.focusRequester(first)) { email = it }
            Field("Password", password, secret = true) { password = it }
            FocusRow(if (busy) "Signing in…" else "Sign in", { signIn(email, password) }, look = Look.MAIN)
            FocusRow("‹ Back", onDone, look = Look.OTHER)
        }
    }
}

/**
 * Live TV › Aerial TV: the channels from the aerial plugged into the TV, in the TV's own numbers (Freely, Freeview,
 * Saorview), from the list in Settings › This TV › Aerial TV. OK opens the channel on the aerial: free, no internet
 * needed. The channel's logo and what is on come from the provider's channel of the same name, when there is one.
 */
@Composable
internal fun AerialChannels(
    m: Modifier,
    library: Library,
    resume: FocusRequester,
    resumeKey: String?,
    onFocus: (ChannelGroup?) -> Unit,
    onPlayed: (String) -> Unit,
) {
    val context = LocalContext.current
    val tick = Aerial.changes
    val plan = remember(tick) { AerialLists.current }
    // One row for each number: the user's own numbers first, then the list's. Its first name is the one shown.
    val rows =
        remember(tick) {
            (AerialLists.own?.channels.orEmpty() + plan?.channels.orEmpty())
                .distinctBy { it.number }
                .sortedBy { it.number }
        }
    val names =
        remember(tick) {
            (AerialLists.own?.channels.orEmpty() + plan?.channels.orEmpty()).groupBy(
                { it.number },
                { Aerial.key(it.name) },
            )
        }
    // Each aerial number's provider channel (for its logo and what is on), worked out away from the screen: there are
    // thousands.
    val matched by
        produceState(emptyMap<Int, ChannelGroup>(), library, names) {
            value =
                withContext(Dispatchers.Default) {
                    val byKey = HashMap<String, ChannelGroup>()
                    library.groups.forEach { g -> byKey.putIfAbsent(Aerial.key(g.name), g) }
                    names.mapNotNull { (n, keys) -> keys.firstNotNullOfOrNull { byKey[it] }?.let { n to it } }.toMap()
                }
        }
    Column(m) {
        Heading(
            (if (rows.size == 1) "1 aerial channel" else "${rows.size} aerial channels") +
                " · free, no internet needed" +
                (plan?.let { " · " + it.label } ?: "")
        )
        if (rows.isEmpty()) {
            Note("No aerial list yet. Settings › This TV › Aerial TV.")
        }
        LazyColumn(Modifier.fillMaxSize().focusRestorer()) {
            item(key = "guide") {
                FocusRow(
                    "The TV's own aerial channels and guide",
                    { if (!Aerial.open(context)) kueToast(context, "The TV's aerial channels wouldn't open.") },
                    look = Look.OTHER,
                    icon = Glyph.AERIAL,
                    below =
                        (if (Aerial.onLabel() == "On Freely") "Freely's own list" else "The TV's own list") +
                            ", every channel the aerial picks up",
                    onFocus = { onFocus(null) },
                )
            }
            items(rows, key = { it.number }) { c ->
                val key = "aerial:" + c.number
                val group = matched[c.number]
                FocusRow(
                    c.number.toString() + "   " + c.name,
                    {
                        onPlayed(key)
                        if (!Aerial.openChannel(context, c.number))
                            kueToast(context, "Aerial channel " + c.number + " wouldn't open.")
                    },
                    if (key == resumeKey) Modifier.focusRequester(resume) else Modifier,
                    onFocus = { onFocus(group) },
                    leading = { Logo(group?.logo.orEmpty()) },
                    below =
                        group?.let { g -> nowLine(library.account, g.versions[g.start].channel.id, g.guideName) }
                            ?: "On the aerial",
                )
            }
        }
    }
}
