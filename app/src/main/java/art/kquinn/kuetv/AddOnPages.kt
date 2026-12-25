// v2026.12.25
package art.kquinn.kuetv

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Add-ons: the ones added, each with a row that removes it, and a box to add another by its link. On a TV the link can
 * be pasted on a phone instead: the TV shows an address to open on the same Wi-Fi.
 */
@Composable
internal fun AddOnsScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    val scope = rememberCoroutineScope()
    val addOns = remember(AddOnStore.changes) { AddOnStore.all(context) }
    var status by remember { mutableStateOf<Status?>(null) }
    // The add-on opened, by its link; null for the list.
    var opened by remember { mutableStateOf<String?>(null) }
    val backTo = remember { arrayOfNulls<String>(1) }
    BackHandler { onDone() }
    val checkAll: () -> Unit = {
        if (!Health.running) scope.launch(Dispatchers.IO) { runCatching { Health.runAddOns(context) } }
    }
    // Checked once when the screen opens.
    LaunchedEffect(Unit) { checkAll() }

    val one = addOns.firstOrNull { it.base == opened }
    if (one != null) {
        AddOnPage(
            one,
            onBack = {
                backTo[0] = one.base
                opened = null
            },
            onRemoved = { said ->
                status = said
                opened = null
            },
        )
        return
    }
    val first = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        if (!phone) runCatching { if (backTo[0] != null) back.requestFocus() else first.requestFocus() }
    }
    Page("My add-ons", "Each add-on and how it did when last checked. OK on one opens it.", status) {
        FocusRow(
            if (Health.running) "Checking each add-on…" else "Check them all again",
            checkAll,
            Modifier.focusRequester(first),
            look = Look.OTHER,
            below = "Tick: working · !: answers, with a gap · Cross: not working",
        )
        if (addOns.isEmpty()) Note("No add-ons yet.")
        addOns.forEach { addOn ->
            val check = Health.results.firstOrNull { it.name == Health.addOnName(addOn) }
            FocusRow(
                markOf(check) + addOn.name,
                { opened = addOn.base },
                if (addOn.base == backTo[0]) Modifier.focusRequester(back) else Modifier,
                look = Look.OTHER,
                below = gives(addOn) + "  ·  " + verdict(check),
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
        withFrameNanos {}
        if (!phone) runCatching { first.requestFocus() }
    }
    Page(addOn.name, "Gives: " + gives(addOn) + ".", status) {
        if (confirming) {
            Note(
                "Remove " +
                    addOn.name +
                    "?" +
                    if (inStremio) " It also comes off your add-ons account, so it won't come back." else ""
            )
            FocusRow(
                "Yes, remove it",
                {
                    confirming = false
                    status = Status("Removing…", Status.BUSY)
                    removeAddOn(context, scope, addOn) { said ->
                        onRemoved(
                            Status(
                                said,
                                if (said.startsWith("Couldn't") || said.contains("Couldn't")) Status.FAIL
                                else Status.OK,
                            )
                        )
                    }
                },
                Modifier.focusRequester(first),
                look = Look.MAIN,
            )
            FocusRow("No, keep it", { confirming = false }, look = Look.OTHER)
            return@Page
        }
        Heading("How each part did when last checked")
        when {
            check == null && Health.running -> PartLine(Status.BUSY, "Being checked now…")
            check == null -> PartLine(Status.BUSY, "Not checked yet. Press Check again.")
            else ->
                check.detail
                    .lines()
                    .filter { it.isNotBlank() }
                    .forEach { line ->
                        val kind =
                            when {
                                line.startsWith("✗") -> Status.FAIL
                                line.startsWith("!") -> Status.WARN
                                else -> Status.OK
                            }
                        PartLine(kind, line.drop(2))
                    }
        }
        Spacer(Modifier.height(8.dp))
        FocusRow(
            if (Health.running) "Checking…" else "Check again",
            { if (!Health.running) scope.launch(Dispatchers.IO) { runCatching { Health.runAddOns(context) } } },
            Modifier.focusRequester(first),
            look = Look.OTHER,
        )
        // Its TV channels, tested one by one, then kept all, in part, or not at all.
        AddOnChannelTest(addOn) { status = it }
        FocusRow(
            "Remove " + addOn.name,
            { confirming = true },
            look = Look.OTHER,
            below = if (inStremio) "From KueTV and from your add-ons account" else "From KueTV",
        )
        FocusRow("‹ Back to my add-ons", onBack, look = Look.OTHER)
    }
}

/**
 * An add-on's TV channels on its page: test them all, then keep them all, keep only the ones that play, or pick one by
 * one (OK on a channel leaves it out or lets it back in). Shown only for an add-on that lists TV channels.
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
                testing = true
                done = 0
                say(Status("Testing each channel. This can take a minute or two.", Status.BUSY))
                scope.launch {
                    val list =
                        withContext(Dispatchers.IO) {
                            runCatching { AddOnChannels.channelsOf(addOn) }.getOrDefault(emptyList())
                        }
                    channels = list
                    val got = AddOnChannels.test(addOn, list) { n -> scope.launch { done = n } }
                    results = got
                    testing = false
                    say(
                        if (got.isEmpty()) Status("No TV channels came back from this add-on.", Status.WARN)
                        else
                            Status(
                                got.count { it.works == true }.toString() +
                                    " play · " +
                                    got.count { it.works == false } +
                                    " don't" +
                                    (got.count { it.works == null }
                                        .takeIf { it > 0 }
                                        ?.let { " · $it not testable here" } ?: ""),
                                if (got.any { it.works == true }) Status.OK else Status.FAIL,
                            )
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
    FocusRow(
        "Keep them all",
        {
            AddOnChannels.setOut(context, got.map { it.key }, false)
            say(Status("All " + got.size + " channels are in Live TV.", Status.OK))
        },
        look = Look.OTHER,
        below = got.size.toString() + " channels in Live TV",
    )
    if (bad.isNotEmpty())
        FocusRow(
            "Keep only the ones that play",
            {
                AddOnChannels.setOut(context, got.map { it.key }, false)
                AddOnChannels.setOut(context, bad, true)
                say(
                    Status((got.size - bad.size).toString() + " kept, " + bad.size + " left out of Live TV.", Status.OK)
                )
            },
            look = Look.OTHER,
            below = "Leaves out the " + bad.size + " that don't play",
        )
    Note("OK on a channel hides or shows it.")
    got.sortedWith(
            compareBy<AddOnChannels.Result> {
                    when (it.works) {
                        true -> 0
                        null -> 1
                        false -> 2
                    }
                }
                .thenBy { it.name.lowercase() }
        )
        .forEach { r ->
            val isOut = r.key in out
            FocusRow(
                (when (r.works) {
                    true -> "✓ "
                    false -> "✗ "
                    null -> "? "
                }) + r.name,
                { AddOnChannels.setOut(context, listOf(r.key), !isOut) },
                look = Look.OTHER,
                below = r.why + "  ·  " + if (isOut) "left out" else "in Live TV",
            )
        }
}

/** Adding an add-on (its manifest.json link) or a free channel list (.m3u) by its link. */
@Composable
internal fun AddLinkScreen(onDone: () -> Unit) {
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
        withFrameNanos {}
        if (!phone) runCatching { first.requestFocus() }
    }
    Page("Add by link", "An add-on's link (it ends in manifest.json) or a channel list's (it ends in .m3u).", status) {
        phoneAddress?.let { address ->
            InfoPanel("Easiest: on your phone, on the same Wi-Fi, open " + address + " and paste the link there.")
        }
        Field("Link", link, onDone = { add(link) }, modifier = Modifier.focusRequester(first)) { link = it }
        FocusRow(if (busy) "Adding…" else "Add", { add(link) }, look = Look.MAIN)
        FocusRow("‹ Back", onDone, look = Look.OTHER)
    }
}

// Page parts

/** A message about what has just happened, shown in one place near the top of a page. */
internal class Status(val text: String, val kind: Int) {
    companion object {
        const val OK = 0
        const val WARN = 1
        const val FAIL = 2
        const val BUSY = 3
        const val INFO = 4
    }
}

private fun statusColour(kind: Int) =
    when (kind) {
        Status.OK -> Good
        Status.WARN -> Warn
        Status.FAIL -> Bad
        Status.INFO -> Soft
        else -> KUE_LIGHT_BLUE
    }

/** A page: its title, one line saying what it is for, the message box when there is something to say, then its rows. */
@Composable
internal fun Page(title: String, intro: String, status: Status?, rows: @Composable ColumnScope.() -> Unit) {
    val phone = LocalPhone.current
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = if (phone) 12.dp else 200.dp, vertical = if (phone) 12.dp else 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            color = Ink,
            fontSize = Sizes.TITLE,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp),
        )
        if (intro.isNotEmpty())
            Text(
                intro,
                color = Soft,
                fontSize = Sizes.BODY,
                modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
            )
        if (status != null) StatusBox(status)
        rows()
    }
}

/** The message box: white words on the dark panel, with a coloured dot for how it went. */
@Composable
internal fun StatusBox(status: Status) {
    Row(
        Modifier.fillMaxWidth()
            .background(Panel, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = 6.dp).size(12.dp).background(statusColour(status.kind), CircleShape))
        Spacer(Modifier.width(12.dp))
        Text(status.text, color = Ink, fontSize = Sizes.BODY)
    }
}

/** A plain panel of information (not a message about something that happened). */
@Composable
internal fun InfoPanel(text: String) {
    Text(
        text,
        color = Ink,
        fontSize = Sizes.BODY,
        modifier =
            Modifier.fillMaxWidth()
                .background(Panel, RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** One part of an add-on, with a coloured dot for how it did. */
@Composable
private fun PartLine(kind: Int, text: String) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 8.dp).size(10.dp).background(statusColour(kind), CircleShape))
        Spacer(Modifier.width(12.dp))
        Text(text, color = Ink, fontSize = 18.sp)
    }
}

/** "✓ ", "! " or "✗ " for an add-on's last check; nothing when it hasn't been checked. */
private fun markOf(check: Check?) =
    when (check?.state) {
        Check.WORKING -> "✓  "
        Check.DOUBT -> "!  "
        Check.DEAD -> "✗  "
        else -> ""
    }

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
internal fun addOnsSummary(addOns: List<AddOn>): String {
    if (addOns.isEmpty()) return "None yet"
    val checks = addOns.mapNotNull { a -> Health.results.firstOrNull { it.name == Health.addOnName(a) } }
    if (checks.isEmpty()) return addOns.size.toString() + " added, not checked yet"
    return listOfNotNull(
            checks.count { it.state == Check.WORKING }.takeIf { it > 0 }?.let { "$it working" },
            checks.count { it.state == Check.DOUBT }.takeIf { it > 0 }?.let { "$it with a gap" },
            checks.count { it.state == Check.DEAD }.takeIf { it > 0 }?.let { "$it not working" },
        )
        .joinToString(", ")
}

/** What an add-on gives, in a few words. */
private fun gives(addOn: AddOn): String {
    val films = addOn.catalogues.any { !it.startsWith("tv|") }
    val tv = addOn.catalogues.any { it.startsWith("tv|") }
    return listOfNotNull(
            "streams".takeIf { addOn.streams },
            "subtitles".takeIf { addOn.subtitles },
            "movies and series to browse".takeIf { films },
            "TV channels".takeIf { tv },
        )
        .joinToString(", ")
        .ifEmpty { "nothing KueTV uses" }
}

/**
 * Removes an add-on from KueTV and, when signed in to Stremio, from the Stremio account too, so it doesn't come back
 * next time. [say] is told what happened, then told again once Stremio has answered.
 */
private fun removeAddOn(
    context: Context,
    scope: CoroutineScope,
    addOn: AddOn,
    say: (String) -> Unit,
) {
    AddOnStore.remove(context, addOn)
    val accounts = AddOnAccounts.signedIn(context)
    if (accounts.isEmpty()) {
        say("Removed " + addOn.name + ".")
        return
    }
    say("Removed " + addOn.name + " from KueTV. Removing it from your add-ons account…")
    scope.launch {
        val more =
            withContext(Dispatchers.IO) {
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

/**
 * Puts an add-on added in KueTV into every add-ons account signed in to, and says what happened. Call off the main
 * thread.
 */
internal fun addToAccounts(context: Context, added: AddOn): String =
    AddOnAccounts.signedIn(context).joinToString(" ") { a ->
        try {
            a.addToAccount(context, added)
        } catch (e: AddOnProblem) {
            "Couldn't add it to your " + a.label + " account. " + e.message
        }
    }
