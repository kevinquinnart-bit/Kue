// v2026.12.31.2
package art.kquinn.kuesounds

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import art.kquinn.kuesounds.KueSettings.surface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.round
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A small square icon at the top of a panel; its name said when held. Yellow when it is on. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Ui.HeadIcon(icon: String, label: String, on: Boolean, ctx: Context, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClickLabel = label,
                onLongClick = {
                    Toast.makeText(ctx, label, Toast.LENGTH_SHORT).show()
                },
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        KueSettings.Icon(icon, 22.dp, if (on) K.Accent else K.Ink, SongIcons.lineFor(icon, 2f))
    }
}

/**
 * Settings › Backup: when KueSounds was last backed up to the Drive, Back up now, and Bring back a backup (asked twice,
 * as it replaces what is on this phone).
 */
@Composable
private fun Ui.SyncPanel() {
    val ctx = LocalContext.current
    var every by remember { mutableStateOf(KeepUp.every(ctx)) }
    var mirror by remember { mutableStateOf(KeepUp.mirror(ctx)) }
    var wifi by remember { mutableStateOf(KeepUp.wifiOnly(ctx)) }
    val at = Sync.syncedAt
    Words(
        if (at == 0L) "Not synced yet"
        else "Last synced " + SimpleDateFormat("HH:mm, d MMM", Locale.UK).format(Date(at)),
        15,
        bold = true,
    )
    Words(
        "Favourites, playlists, stations, podcasts, books, bookmarks and downloads, the same on every device with KueSounds. Also when KueSounds is closed.",
        13,
        K.Soft,
    )
    val options = listOf(15, 60, 360, 0)
    KueSettings.Choices(
        "Sync every",
        listOf("15 min", "Hour", "6 hours", "Only when open"),
        options.indexOf(every).coerceAtLeast(0),
        look,
    ) {
        every = options[it]
        KeepUp.set(ctx, every = every)
    }
    KueSettings.Toggle(
        "Download what my other devices download",
        "A song, album, episode or audiobook downloaded on one device comes to this one too, and goes when taken off.",
        mirror,
        look,
    ) {
        mirror = it
        KeepUp.set(ctx, mirror = it)
    }
    KueSettings.Toggle(
        "Download only on Wi-Fi",
        "Away from Wi-Fi, downloads wait and happen by themselves once you're on Wi-Fi.",
        wifi,
        look,
    ) {
        wifi = it
        KeepUp.set(ctx, wifiOnly = it)
    }
    if (Offline.status.isNotEmpty()) Words(Offline.status, 13, K.KueBlue)
}

@Composable
private fun Ui.BackupPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val at = Backup.lastAt
        Words(
            if (at == 0L) "Not backed up yet"
            else "Backed up " + SimpleDateFormat("HH:mm, d MMM", Locale.UK).format(Date(at)),
            17,
        )
        Words(
            "Every setting, playlists, favourites, podcasts and where you got to, books and bookmarks, your mixes and alarm, plays counted, songs' words, and your music's details as looked up, kept in your Drive as \"" +
                Backup.FILE_NAME +
                "\". Done by itself once a day, even with KueSounds closed. Not your sign-in, songs, books or covers.",
            13,
            K.Soft,
        )
        if (Backup.busy.isNotEmpty()) Words(Backup.busy, 15, K.Accent)
        if (Backup.problem.isNotEmpty()) Words(Backup.problem, 15, K.Accent)
        Spacer(Modifier.height(10.dp))
        if (Backup.busy.isEmpty()) {
            Button("Back up now", modifier = Modifier.fillMaxWidth()) {
                scope.launch { withContext(Dispatchers.IO) { runCatching { Backup.now() } } }
            }
            Spacer(Modifier.height(8.dp))
            // Bring back a backup: every copy the Drive still holds, by date and size (Google keeps the earlier
            // ones about 30 days), so a good one can be picked when a later one was made from a half-done library.
            var saved by remember { mutableStateOf<List<Backup.Saved>?>(null) }
            var listing by remember { mutableStateOf("") }
            var pick by remember { mutableStateOf<Backup.Saved?>(null) }
            Button(
                if (saved == null) "Bring back a backup" else "Hide the backups",
                main = false,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (saved != null) {
                    saved = null
                    pick = null
                } else
                    scope.launch {
                        listing = "Finding your backups…"
                        val got = withContext(Dispatchers.IO) { runCatching { Backup.versions() } }
                        listing =
                            got.exceptionOrNull()?.let {
                                "Couldn't list the backups: " + (it.message ?: it.javaClass.simpleName)
                            } ?: if (got.getOrNull().isNullOrEmpty()) "There is no backup in your Drive yet." else ""
                        saved = got.getOrNull()?.takeIf { it.isNotEmpty() }
                    }
            }
            if (listing.isNotEmpty()) Words(listing, 15, K.Accent)
            saved?.let { list ->
                Words("Pick one. The biggest is usually the most complete.", 13, K.Soft)
                val day = SimpleDateFormat("EEE d MMM, HH:mm", Locale.UK)
                for (b in list) {
                    val on = pick == b
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .nowMark(on)
                            .clickable { pick = b }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Words(
                            day.format(Date(b.at)),
                            15,
                            if (on) K.Accent else K.Ink,
                            bold = on,
                            modifier = Modifier.weight(1f),
                        )
                        Words(String.format(Locale.UK, "%.1f MB", b.size / 1_048_576.0), 13, K.Soft)
                    }
                }
                pick?.let { b ->
                    Words(
                        "This puts that backup in place of this phone's settings, shows and music details, then KueSounds starts again.",
                        13,
                        K.Soft,
                    )
                    Button(
                        "Yes, bring back " + day.format(Date(b.at)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { Backup.restore(b.revision) }
                            if (ok) Backup.restart(context)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Ui.Control(glyph: Glyph, label: String, size: Dp, colour: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape).clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Sign(glyph, size * 0.55f, colour)
    }
}

@Composable
internal fun Ui.Settings(back: () -> Unit, go: (Screen) -> Unit) {
    val data = Scanner.data
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val askedFor = remember { settingsAt.also { settingsAt = null } }
    // Every group closed when Settings opens, unless a screen sent them to one part of it.
    var open by rememberSaveable { mutableStateOf(askedFor?.substringBefore('|') ?: "") }
    val toggle = { id: String -> open = if (open == id) "" else id }
    val stamp = { at: Long ->
        SimpleDateFormat("HH:mm, d MMM", Locale.UK).format(Date(at))
    }
    // Sections inside a group fold away too; Search all settings opens the right one.
    var sections by rememberSaveable { mutableStateOf(askedFor?.let { "\n" + it } ?: "") }
    // One open section a line. Not "|" between them: a section's own id has a "|" in it ("app|Library tools"), so
    // split on "|" no section ever counted as open and none could be opened.
    val sectionOpen = { id: String -> id in sections.split("\n") }
    // One section open at a time: opening one closes the other.
    val flip = { id: String -> sections = if (sectionOpen(id)) "" else "\n" + id }
    var query by rememberSaveable { mutableStateOf("") }
    // The search box shows only once the search icon is tapped.
    var searching by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    // The phone's Back goes back one step: the search, then the last section opened, then the open group, then out
    // of Settings.
    BackHandler(enabled = searching || query.isNotBlank() || sections.isNotBlank() || open.isNotEmpty()) {
        when {
            searching || query.isNotBlank() -> {
                query = ""
                searching = false
            }
            sections.isNotBlank() ->
                sections =
                    sections
                        .split("\n")
                        .filter { it.isNotBlank() }
                        .dropLast(1)
                        .joinToString("\n") { it }
                        .let { if (it.isEmpty()) "" else "\n" + it }
            else -> open = ""
        }
    }
    Column(Modifier.fillMaxSize()) {
        // The standard header for every page in every Kue app: the handle strip and one title line,
        // KueSettings.HEADER tall.
        PageTop("Settings", "", back) {
            KueSettings.SearchButton(searching, look) {
                searching = !searching
                if (!searching) query = ""
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (searching)
                KueSettings.Search(query, settingsPlaces, look, { query = it }, focus = true) { p ->
                    query = ""
                    searching = false
                    open = p.group
                    if (p.section != null && !sectionOpen(p.group + "|" + p.section)) flip(p.group + "|" + p.section)
                }

            // 1. Account
            KueSettings.Headed("Account & Connections", KueSettings.Icons.ACCOUNT, look) {
                // Sign-ins and keys for outside services live here, apart from the everyday settings.
                KueSettings.Group(
                    KueSettings.Icons.ACCOUNT,
                    "Accounts and sources",
                    Google.email.ifBlank { "Signed in" },
                    open == "account",
                    look,
                    { toggle("account") },
                ) {
                    // In a box like the rest of the page.
                    KueSettings.Section(
                        "Google account",
                        false,
                        look,
                        filled = Google.email.ifBlank { "Signed in" },
                    ) {
                        KueSettings.Fact("Google account", Google.email.ifBlank { "Signed in" }, look)
                        KueSettings.Note("Your password and sign-in are kept by Google, not KueSounds.", look)
                    }
                    // Where everything comes from: each account and part, how many were found the last time, when,
                    // and any problem.
                    KueSettings.Section(
                        "Where things come from",
                        sectionOpen("account|Where things come from"),
                        look,
                    ) {
                        val list = Sources.results
                        if (list.isEmpty())
                            Words(
                                "Nothing looked through yet. It fills in after the next look for music, books or podcasts.",
                                13,
                                K.Soft,
                            )
                        val partWords = mapOf("music" to "songs", "books" to "books", "podcasts" to "shows")
                        for ((where, rows) in list.groupBy { it.where }) {
                            Column(
                                Modifier.fillMaxWidth().surface(Ui.look, RoundedCornerShape(12.dp)).padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Words(where, 15, bold = true)
                                // An account Google wants signed in to again: one tap to do it.
                                val who = where.removePrefix("Google: ")
                                if (
                                    where.startsWith("Google: ") &&
                                        who in Google.otherAccounts() &&
                                        rows.any { it.problem.isNotEmpty() }
                                ) {
                                    Button(
                                        "Sign in to this account again",
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    ) {
                                        Google.askAgain?.invoke(who)
                                    }
                                }
                                for (r in rows) {
                                    val whenWords = SimpleDateFormat("d MMM HH:mm", Locale.UK).format(Date(r.at))
                                    if (r.problem.isNotEmpty())
                                        Words(
                                            r.part.replaceFirstChar { it.uppercase() } +
                                                ": couldn't be read (" +
                                                r.problem.take(120) +
                                                ") · " +
                                                whenWords,
                                            12,
                                            K.Accent,
                                        )
                                    else
                                        Words(
                                            r.part.replaceFirstChar { it.uppercase() } +
                                                ": " +
                                                String.format("%,d", r.found) +
                                                " " +
                                                (partWords[r.part] ?: "") +
                                                " found · " +
                                                whenWords,
                                            12,
                                            K.Soft,
                                        )
                                }
                            }
                        }
                        val lookScope = rememberCoroutineScope()
                        Button(
                            "Look through every account again",
                            main = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Scanner.scan()
                            lookScope.launch(Dispatchers.IO) {
                                runCatching { Books.findInDrive() }
                                runCatching { Podcasts.refresh() }
                            }
                        }
                    }
                    // Other Google accounts, each for the parts ticked for it (Books for now), read only.
                    KueSettings.Section(
                        "Other Google accounts",
                        sectionOpen("account|Other Google accounts"),
                        look,
                        filled =
                            Google.changes
                                .let { Google.otherAccounts() }
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString(", "),
                    ) {
                        @Suppress("UNUSED_VARIABLE") val seenAccounts = Google.changes
                        Words(
                            "Other Google accounts' Drives, each for the parts you tick: Music, Books, Podcasts. KueSounds only reads them.",
                            13,
                            K.Soft,
                        )
                        for (who in Google.otherAccounts()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Words(who, 15, bold = true)
                                    val parts =
                                        Google.PARTS.filter { it.first in Google.partsOf(who) }
                                            .joinToString(", ") { it.second }
                                    Words(
                                        if (parts.isEmpty()) "Not used for anything" else "Used for " + parts,
                                        12,
                                        K.Soft,
                                    )
                                }
                                IconCircle("Take this account off", 40.dp, icon = KueSettings.Icons.BIN) {
                                    Google.removeOther(who)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((key, label) in Google.PARTS) {
                                    val on = key in Google.partsOf(who)
                                    KueSettings.SubChip(label, on, look) {
                                        Google.setParts(
                                            who,
                                            if (on) Google.partsOf(who) - key else Google.partsOf(who) + key,
                                        )
                                        if (on) Google.forgetFiles(who, key)
                                        // That part is looked through again straight away, with the account or
                                        // without it.
                                        CoroutineScope(Dispatchers.IO).launch {
                                            runCatching {
                                                when (key) {
                                                    "music" -> Scanner.scan()
                                                    "books" -> Books.findInDrive()
                                                    else -> {
                                                        Podcasts.fromDrive()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Button("Add another Google account", modifier = Modifier.fillMaxWidth()) {
                            Google.askAdd?.invoke("")
                        }
                        if (Google.otherAccounts().isNotEmpty())
                            Words(
                                "Tick what each account is for. Its music, books or podcasts are then found and listed with the rest.",
                                12,
                                K.Soft,
                            )
                        if (Google.otherProblem.isNotEmpty()) Words(Google.otherProblem, 13, K.Accent)
                    }
                    // OneDrive accounts, home and work or school, for whoever uses KueSounds.
                    KueSettings.Section(
                        "OneDrive",
                        sectionOpen("account|OneDrive"),
                        look,
                        filled =
                            Odr.changes
                                .let { Odr.accounts() }
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString(", ") { it.label },
                    ) {
                        @Suppress("UNUSED_VARIABLE") val seenOneDrive = Odr.changes
                        Words(
                            "OneDrive accounts, home or work, each for the parts you tick. KueSounds only reads them.",
                            13,
                            K.Soft,
                        )
                        for (a in Odr.accounts()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Words(a.label, 15, bold = true, modifier = Modifier.weight(1f))
                                IconCircle("Take this account off", 40.dp, icon = KueSettings.Icons.BIN) {
                                    Odr.remove(a.id)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((key, label) in Google.PARTS) {
                                    val on = key in a.parts
                                    KueSettings.SubChip(label, on, look) {
                                        Odr.setParts(a.id, if (on) a.parts - key else a.parts + key)
                                        if (on) Odr.forgetPart(a.id, key)
                                        CoroutineScope(Dispatchers.IO).launch {
                                            runCatching {
                                                when (key) {
                                                    "music" -> Scanner.scan()
                                                    "books" -> Books.findInDrive()
                                                    else -> {
                                                        Podcasts.fromDrive()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val ctxO = LocalContext.current
                        Button("Add a OneDrive account", modifier = Modifier.fillMaxWidth()) { Odr.start(ctxO) }
                        if (Odr.accounts().isNotEmpty()) Words("Tick what each account is for.", 12, K.Soft)
                        if (Odr.problem.isNotEmpty()) Words(Odr.problem, 13, K.Accent)
                    }
                    // Dropbox accounts, for whoever uses KueSounds.
                    KueSettings.Section(
                        "Dropbox",
                        sectionOpen("account|Dropbox"),
                        look,
                        filled =
                            Dbx.changes
                                .let { Dbx.accounts() }
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString(", ") { it.label },
                    ) {
                        @Suppress("UNUSED_VARIABLE") val seenDropbox = Dbx.changes
                        Words(
                            "Dropbox accounts, each for the parts you tick. KueSounds only reads them.",
                            13,
                            K.Soft,
                        )
                        for (a in Dbx.accounts()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Words(a.label, 15, bold = true, modifier = Modifier.weight(1f))
                                IconCircle("Take this account off", 40.dp, icon = KueSettings.Icons.BIN) {
                                    Dbx.remove(a.id)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((key, label) in Google.PARTS) {
                                    val on = key in a.parts
                                    KueSettings.SubChip(label, on, look) {
                                        Dbx.setParts(a.id, if (on) a.parts - key else a.parts + key)
                                        if (on) Dbx.forgetPart(a.id, key)
                                        CoroutineScope(Dispatchers.IO).launch {
                                            runCatching {
                                                when (key) {
                                                    "music" -> Scanner.scan()
                                                    "books" -> Books.findInDrive()
                                                    else -> {
                                                        Podcasts.fromDrive()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        val ctxD = LocalContext.current
                        Button("Add a Dropbox account", modifier = Modifier.fillMaxWidth()) { Dbx.start(ctxD) }
                        if (Dbx.accounts().isNotEmpty()) Words("Tick what each account is for.", 12, K.Soft)
                        if (Dbx.problem.isNotEmpty()) Words(Dbx.problem, 13, K.Accent)
                    }
                    // Other cloud accounts reached by WebDAV, for whoever uses KueSounds.
                    KueSettings.Section(
                        "Other cloud accounts",
                        sectionOpen("account|Other cloud accounts"),
                        look,
                        filled =
                            Dav.changes
                                .let { Dav.accounts() }
                                .takeIf { it.isNotEmpty() }
                                ?.joinToString(", ") { it.label },
                    ) {
                        @Suppress("UNUSED_VARIABLE") val seenClouds = Dav.changes
                        Words(
                            "Nextcloud, ownCloud, pCloud, Koofr, Yandex Disk, a Synology, QNAP or WD storage box, or any other WebDAV address. KueSounds only reads them; the password stays on this phone.",
                            13,
                            K.Soft,
                        )
                        for (a in Dav.accounts()) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Words(a.label, 15, bold = true)
                                    Words(a.user + " · " + a.base, 12, K.Soft)
                                }
                                IconCircle("Take this account off", 40.dp, icon = KueSettings.Icons.BIN) {
                                    Dav.remove(a.id)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((key, label) in Google.PARTS) {
                                    val on = key in a.parts
                                    KueSettings.SubChip(label, on, look) {
                                        Dav.setParts(a.id, if (on) a.parts - key else a.parts + key)
                                        if (on) Dav.forgetPart(a.id, key)
                                        CoroutineScope(Dispatchers.IO).launch {
                                            runCatching {
                                                when (key) {
                                                    "music" -> Scanner.scan()
                                                    "books" -> Books.findInDrive()
                                                    else -> {
                                                        Podcasts.fromDrive()
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        var davName by remember { mutableStateOf("") }
                        var davAddress by remember { mutableStateOf("") }
                        var davUser by remember { mutableStateOf("") }
                        var davPass by remember { mutableStateOf("") }
                        var davSaid by remember { mutableStateOf("") }
                        var davBusy by remember { mutableStateOf(false) }
                        val davScope = rememberCoroutineScope()
                        // Its four boxes only once asked for.
                        var davAdding by remember { mutableStateOf(false) }
                        if (!davAdding)
                            Button("Add a cloud account", modifier = Modifier.fillMaxWidth()) { davAdding = true }
                        else {
                            Words("Add one: its WebDAV address, from the service's own settings", 13, K.Soft)
                            EditField(davAddress) { davAddress = it }
                            Words("Name", 13, K.Soft)
                            EditField(davUser) { davUser = it }
                            Words("Password (an app password where the service offers one)", 13, K.Soft)
                            EditField(davPass, secret = true) { davPass = it }
                            Words("What to call it (optional)", 13, K.Soft)
                            EditField(davName) { davName = it }
                            Button(
                                if (davBusy) "Checking…" else "Add this account",
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (davBusy) return@Button
                                davBusy = true
                                davScope.launch {
                                    davSaid =
                                        withContext(Dispatchers.IO) {
                                            Dav.add(davName, davAddress, davUser, davPass)
                                        }
                                    davBusy = false
                                    if (davSaid.isEmpty()) {
                                        davSaid = "Added. Now tick what it's for."
                                        davAddress = ""
                                        davUser = ""
                                        davPass = ""
                                        davName = ""
                                        davAdding = false
                                    }
                                }
                            }
                        }
                        if (davSaid.isNotEmpty()) Words(davSaid, 13, K.Accent)
                    }
                    var spotifyId by remember { mutableStateOf(SpotifyLink.clientId()) }
                    KueSettings.Section(
                        "Spotify",
                        sectionOpen("account|Spotify"),
                        look,
                        filled = if (Regex("[0-9a-f]{32}").matches(spotifyId)) "Client ID saved" else null,
                        typed = spotifyId,
                    ) {
                        Words("Spotify Client ID", 13, K.Soft)
                        EditField(spotifyId) {
                            spotifyId = it.trim()
                            SpotifyLink.clientId(spotifyId)
                        }
                        KueSettings.Note(
                            "Made once on developer.spotify.com/dashboard: Create app, tick Android, Redirect URI " +
                                SpotifyLink.REDIRECT +
                                ", Android package art.kquinn.kuesounds, SHA1 17:05:AF:FC:99:35:B9:25:31:9E:4C:10:54:85:A8:99:C9:69:29:2B. " +
                                "Spotify allows 5 people per key, added under User Management. Anyone can use Find in Spotify with no key.",
                            look,
                        )
                    }
                    var aiKey by remember { mutableStateOf(AiSort.key) }
                    KueSettings.Section(
                        "AI key" + AiSort.whose(aiKey).let { if (it.isEmpty()) "" else " · " + it },
                        sectionOpen("account|AI key"),
                        look,
                        filled =
                            if (aiKey.isNotBlank() && AiSort.whose(aiKey).isNotEmpty()) "Saved, on this phone only"
                            else null,
                        typed = aiKey,
                    ) {
                        Words(
                            "A Google or OpenRouter key, for Fix with AI in Fix your music files. Free. Optional.",
                            13,
                            K.Soft,
                        )
                        EditField(aiKey) {
                            aiKey = it.trim()
                            AiSort.key = aiKey
                        }
                        Words(
                            when {
                                aiKey.isBlank() -> "No key."
                                AiSort.whose(aiKey).isEmpty() -> "That isn't a Google or OpenRouter key."
                                else -> AiSort.whose(aiKey) + " key saved, on this phone only."
                            },
                            13,
                            K.Soft,
                        )
                    }
                    // Discogs answers 401 without a key: each person's own free key.
                    var discogsKey by remember { mutableStateOf(PlayPrefs.discogsToken) }
                    KueSettings.Section(
                        "Discogs",
                        sectionOpen("account|Discogs"),
                        look,
                        filled = if (discogsKey.length >= 20) "Key saved, on this phone only" else null,
                        typed = discogsKey,
                    ) {
                        val ctxDiscogs = LocalContext.current
                        Words(
                            "Discogs key: finds covers and first releases that Apple and Deezer don't have. Free.",
                            13,
                            K.Soft,
                        )
                        EditField(discogsKey) {
                            discogsKey = it.trim()
                            PlayPrefs.discogsToken = discogsKey
                        }
                        Words(
                            when {
                                discogsKey.isNotBlank() -> "Key saved, on this phone only."
                                Covers.discogsNeedsKey -> "Discogs is turning KueSounds away without a key."
                                else -> "No key."
                            },
                            13,
                            if (discogsKey.isBlank() && Covers.discogsNeedsKey) K.Accent else K.Soft,
                        )
                        KueSettings.Note(
                            "Get one: sign in at discogs.com, then Settings › Developers › Generate new token. Copy it and paste it here.",
                            look,
                        )
                        if (discogsKey.isBlank())
                            Button(
                                "Open Discogs to get a key",
                                main = false,
                                icon = KueSettings.Icons.WEB,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                runCatching {
                                    ctxDiscogs.startActivity(
                                        Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://www.discogs.com/settings/developers"),
                                            )
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                    }
                    var soundKey by remember { mutableStateOf(SoundMatch.key) }
                    KueSettings.Section(
                        "AcoustID",
                        sectionOpen("account|AcoustID"),
                        look,
                        filled = if (soundKey.length >= 8) "Key saved" else null,
                        typed = soundKey,
                    ) {
                        Words(
                            "AcoustID key: a second song database for matching by sound, after Shazam. Optional.",
                            13,
                            K.Soft,
                        )
                        EditField(soundKey) {
                            soundKey = it.trim()
                            SoundMatch.key = soundKey
                        }
                        Words(if (soundKey.isBlank()) "No key: Shazam only." else "Key saved.", 13, K.Soft)
                    }
                    var listensKey by remember { mutableStateOf(Listens.key) }
                    KueSettings.Section(
                        "ListenBrainz",
                        sectionOpen("account|ListenBrainz"),
                        look,
                        filled = Listens.name.ifEmpty { null },
                        typed = listensKey,
                    ) {
                        Words(
                            "Keep a list of what you play at ListenBrainz, free and open: each song goes there once you've heard half of it. The key is on its settings page. Optional.",
                            13,
                            K.Soft,
                        )
                        EditField(listensKey) {
                            listensKey = it.trim()
                            Listens.key = listensKey
                        }
                        Words(
                            Listens.said.ifEmpty {
                                if (listensKey.isBlank()) "No key: nothing is sent."
                                else if (Listens.name.isEmpty()) "Trying the key" else "Songs go to " + Listens.name + "'s page."
                            },
                            13,
                            K.Soft,
                        )
                    }
                }
            }

            // 2. KueSounds itself
            KueSettings.Headed("Playback & Listening", KueSettings.Icons.MUSIC, look) {
                val view = Scanner.view
                // Albums still with no cover count as not fixed, the same albums the "Albums with no cover" button
                // lists. Counted as the Albums with no cover list counts: albums left as they are by hand are not.
                val noCoverCount = remember(data, view) { coverless(view).size }
                KueSettings.Group(
                    // Named for what is in it: fixing the files, library tools, playback, sound profiles, sync.
                    KueSettings.Icons.MUSIC,
                    "Library and playback",
                    count(data.tracks.size, "song") +
                        " · " +
                        when {
                            view.leftToFix > 0 || noCoverCount == 0 -> String.format("%,d", view.leftToFix) + " to fix"
                            else -> String.format("%,d", noCoverCount) + " with no cover"
                        },
                    open == "app",
                    look,
                    { toggle("app") },
                ) {
                    // What is happening shows on the closed section.
                    val notFixedCount = remember(data, view, Scanner.running) { Scanner.left(view, data).total }
                    val fixNote =
                        when {
                            Scanner.running ->
                                when (Scanner.stage) {
                                    1,
                                    2 -> "Reading your Drive"
                                    3 -> "Step 1 of 4"
                                    4 -> "Step 2 of 4"
                                    5 -> "Step 3 of 4"
                                    7 -> "Step 4 of 4"
                                    else -> "Extra details"
                                }
                            Fixer.running -> "Step 4 of 4"
                            view.leftToFix > 0 -> count(view.leftToFix, "album") + " to write"
                            notFixedCount > 0 -> String.format("%,d", notFixedCount) + " not fixed"
                            noCoverCount > 0 -> count(noCoverCount, "album") + " with no cover"
                            view.matched.isNotEmpty() -> "All fixed"
                            else -> ""
                        }
                    // Its counts roll to their new figures. Every library tool in one place, fixing the files first.
                    KueSettings.Section(
                        "Library tools",
                        sectionOpen("app|Library tools"),
                        look,
                        note = Motion.rolling(fixNote),
                    ) {
                        // The two switches on the page again.
                        Words("Fix your music files", 15, bold = true, modifier = Modifier.fillMaxWidth())
                        var auto by remember { mutableStateOf(PlayPrefs.autoFix) }
                        // Named by the person.
                        KueSettings.Toggle(
                            "Auto fix files",
                            if (auto) "What KueSounds finds is written into your files as it goes."
                            else "Nothing is written until you choose it: Check by hand, or tick the AI's answers.",
                            auto,
                            look,
                        ) {
                            auto = it
                            PlayPrefs.autoFix = it
                        }
                        var mobile by remember { mutableStateOf(PlayPrefs.fixOnMobile) }
                        KueSettings.Toggle(
                            "Use mobile data",
                            if (mobile)
                                "Fixing files, matching by sound and finding singles go ahead away from Wi-Fi. Fixing a song moves the whole song down and back up."
                            else "Fixing files, matching by sound and finding singles wait for Wi-Fi.",
                            mobile,
                            look,
                        ) {
                            mobile = it
                            PlayPrefs.fixOnMobile = it
                        }
                        MusicSteps(view)
                        Words("More tools", 15, bold = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        var dupes by remember { mutableStateOf(false) }
                        if (dupes) DuplicatesBox(go) { dupes = false }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!Scanner.running)
                                FixRow(KueSettings.Icons.SEARCH, "Look for new music", "") { Scanner.scan() }
                            GenreTool()
                            FixRow(KueSettings.Icons.VIEW_LIST, "Find duplicate songs", "") { dupes = true }
                        }
                        // Starts the whole library again from the Drive, keeping favourites, playlists and saved
                        // songs. Can't be taken back, so it is held, not tapped.
                        if (!Scanner.running && !Fixer.running)
                            Column {
                                Motion.HoldButton("Hold to start the library again") { Scanner.startAgain() }
                                Words(
                                    "Reads everything again from your Drive (hours). Favourites, playlists and downloads stay.",
                                    12,
                                    K.Soft,
                                )
                            }
                    }
                    // How songs play.
                    @Suppress("UNUSED_VARIABLE") val seenPrefs = PlayPrefs.changes
                    KueSettings.Section("Playback", sectionOpen("app|Playback"), look) {
                        // Cast to a TV or speaker.
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Words("Cast to a TV or speaker", 15)
                                Words(
                                    "On the same Wi-Fi. Tap the sign, then pick one. It's on the player too.",
                                    12,
                                    K.Soft,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            CastButton(44.dp, plain = true)
                        }
                        KueSettings.Toggle(
                            "Play over mobile data",
                            "Off: away from Wi-Fi only songs kept on this device play, so no data is used.",
                            PlayPrefs.mobileData,
                            look,
                        ) {
                            PlayPrefs.mobileData = it
                        }
                        KueSettings.Toggle(
                            "Carry on long songs where you left off",
                            "Songs of " +
                                PlayPrefs.keepPlaceMinutes +
                                " minutes or more (mixes, live sets) start where they were left.",
                            PlayPrefs.keepPlace,
                            look,
                        ) {
                            PlayPrefs.keepPlace = it
                        }
                        if (PlayPrefs.keepPlace)
                            KueSettings.Choices(
                                "Long means",
                                listOf("5 min", "10 min", "20 min", "30 min"),
                                listOf(5, 10, 20, 30).indexOf(PlayPrefs.keepPlaceMinutes).coerceAtLeast(0),
                                look,
                            ) {
                                PlayPrefs.keepPlaceMinutes = listOf(5, 10, 20, 30)[it]
                            }
                        KueSettings.Toggle(
                            "Karaoke",
                            "The song's words move up over its cover as it plays.",
                            PlayPrefs.lyricsOnCover,
                            look,
                        ) {
                            PlayPrefs.lyricsOnCover = it
                        }
                        KueSettings.Toggle(
                            "Remember shuffle",
                            "Shuffle stays on or off from one time to the next.",
                            PlayPrefs.rememberShuffle,
                            look,
                        ) {
                            PlayPrefs.rememberShuffle = it
                        }
                        KueSettings.Toggle(
                            "Pause for other apps and calls",
                            "Off: KueSounds keeps playing when another app makes a sound.",
                            PlayPrefs.audioFocus,
                            look,
                        ) {
                            PlayPrefs.audioFocus = it
                        }
                        KueSettings.Toggle(
                            "Play when headphones are plugged in",
                            "Carries on with what was playing.",
                            PlayPrefs.headsetPlay,
                            look,
                        ) {
                            PlayPrefs.headsetPlay = it
                        }
                        KueSettings.Toggle(
                            "Play when Bluetooth connects",
                            "Headphones, a speaker or the car. Carries on with what was playing.",
                            PlayPrefs.bluetoothPlay,
                            look,
                        ) {
                            PlayPrefs.bluetoothPlay = it
                        }
                        FineVolumeSlider()
                        KueSettings.Toggle(
                            "Even loudness",
                            "Quiet songs brought up and loud ones down to the same level.",
                            PlayPrefs.evenLoudness,
                            look,
                        ) {
                            PlayPrefs.evenLoudness = it
                        }
                        // Crossfade, going back a little on playing again, and the sleep timer.
                        KueSettings.Choices(
                            "Crossfade between songs",
                            listOf("Off", "3 s", "6 s", "9 s", "12 s"),
                            listOf(0, 3, 6, 9, 12).indexOf(PlayPrefs.crossfadeSec).coerceAtLeast(0),
                            look,
                        ) {
                            PlayPrefs.crossfadeSec = listOf(0, 3, 6, 9, 12)[it]
                        }
                        if (PlayPrefs.crossfadeSec > 0)
                            KueSettings.Toggle(
                                "Crossfade within an album too",
                                "Off: an album's songs play straight into each other, as made.",
                                PlayPrefs.crossfadeAlbum,
                                look,
                            ) {
                                PlayPrefs.crossfadeAlbum = it
                            }
                        KueSettings.Choices(
                            "Go back on playing again",
                            listOf("Off", "5 s", "10 s", "30 s"),
                            listOf(0, 5, 10, 30).indexOf(PlayPrefs.rewindSec).coerceAtLeast(0),
                            look,
                        ) {
                            PlayPrefs.rewindSec = listOf(0, 5, 10, 30)[it]
                        }
                        KueSettings.Note(
                            "Podcasts and books go back this much when played again after a pause of half a minute or more.",
                            look,
                        )
                        KueSettings.Choices(
                            "Sleep timer fades over",
                            listOf("30 s", "2 min", "5 min", "10 min"),
                            listOf(30, 120, 300, 600).indexOf(PlayPrefs.sleepFadeSec).coerceAtLeast(0),
                            look,
                        ) {
                            PlayPrefs.sleepFadeSec = listOf(30, 120, 300, 600)[it]
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Words("Your own sleep time", 15)
                                Words(
                                    if (PlayPrefs.ownSleepMin == 0) "Off. Added to the timer's steps when set."
                                    else PlayPrefs.ownSleepMin.toString() + " minutes, added to the timer's steps",
                                    12,
                                    K.Soft,
                                )
                            }
                            IconCircle("Shorter", 40.dp, icon = KueSettings.Icons.MINUS) {
                                PlayPrefs.ownSleepMin = (PlayPrefs.ownSleepMin - 5).coerceAtLeast(0)
                            }
                            Spacer(Modifier.width(8.dp))
                            IconCircle("Longer", 40.dp, icon = KueSettings.Icons.PLUS) {
                                PlayPrefs.ownSleepMin = (PlayPrefs.ownSleepMin + 5).coerceAtMost(480)
                            }
                        }
                        KueSettings.Choices(
                            "Songs kept to play again",
                            listOf("200 MB", "500 MB", "1 GB", "2 GB"),
                            listOf(200, 500, 1000, 2000).indexOf(PlayPrefs.cacheMb).coerceAtLeast(1),
                            look,
                        ) {
                            PlayPrefs.cacheMb = listOf(200, 500, 1000, 2000)[it]
                        }
                        KueSettings.Note(
                            "Songs play one into the next with no gap when the files allow it. The space kept changes the next time KueSounds starts.",
                            look,
                        )
                    }
                    // Sync and downloads.
                    KueSettings.Section("Sync and downloads", sectionOpen("app|Sync and downloads"), look) {
                        SyncPanel()
                    }
                    // One place for both sound profiles.
                    KueSettings.Section("Sound profiles", sectionOpen("app|Sound profiles"), look) {
                        Words("Music", 15, bold = true)
                        SoundPanel(Sound.Kind.MUSIC)
                        Spacer(Modifier.height(6.dp))
                        Words("Podcasts and radio", 15, bold = true)
                        SoundPanel(Sound.Kind.PODCASTS)
                    }
                }
            }

            // 3. Look and feel
            KueSettings.Headed("Appearance & Alerts", KueSettings.Icons.LOOK, look) {
                KueSettings.Group(
                    KueSettings.Icons.LOOK,
                    "Look and feel",
                    "Text " +
                        (KueSettings.textStep + 1) +
                        " of 5" +
                        (if (KueSettings.contrast) " · contrast" else "") +
                        (if (PlayPrefs.glass > 0) " · glass" else ""),
                    open == "look",
                    look,
                    { toggle("look") },
                ) {
                    // In boxes like the rest of Settings.
                    KueSettings.Section("Display", true, look) {
                        // Marked at the top of Look and feel. KueTV's three steps.
                        @Suppress("UNUSED_VARIABLE") val seenGlass = PlayPrefs.changes
                        KueSettings.Choices("Theme", KueSettings.THEMES, KueSettings.theme, look) {
                            KueSettings.chooseTheme(it)
                        }
                        KueSettings.Choices("Glass look", listOf("Off", "Soft", "Strong"), PlayPrefs.glass, look) {
                            PlayPrefs.glass = it
                        }
                        KueSettings.Note("See-through boxes on a soft glow of yellow.", look)
                        KueSettings.Scale("Text size", 5, KueSettings.textStep, look) {
                            KueSettings.chooseTextStep(it)
                        }
                        KueSettings.Toggle(
                            "Stronger contrast",
                            "Fainter words made stronger.",
                            KueSettings.contrast,
                            look,
                        ) {
                            KueSettings.chooseContrast(it)
                        }
                        @Suppress("UNUSED_VARIABLE") val seenLook = PlayPrefs.changes
                        // The light theme has no use for it.
                        if (!KueSettings.light)
                            KueSettings.Toggle(
                                "Black background",
                                "Black in place of the dark blue. Saves battery on most phones.",
                                PlayPrefs.black,
                                look,
                            ) {
                                PlayPrefs.black = it
                            }
                        var grab by remember { mutableStateOf(PlayPrefs.textGrab) }
                        KueSettings.Toggle(
                            "Copy text on screen",
                            "Hold any words to select and copy them. On while KueSounds is being built.",
                            grab,
                            look,
                        ) {
                            grab = it
                            PlayPrefs.textGrab = it
                            textGrabOn = it
                        }
                        KueSettings.Toggle(
                            "Lock to portrait",
                            "KueSounds stays upright when the phone is turned.",
                            PlayPrefs.portraitLock,
                            look,
                        ) { on ->
                            PlayPrefs.portraitLock = on
                            (context as? Activity)?.requestedOrientation =
                                if (on) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                        }
                    }
                    KueSettings.Section("Layout", true, look) {
                        KueSettings.Choices(
                            "Large covers across",
                            listOf("By screen", "2", "3", "4"),
                            listOf(0, 2, 3, 4).indexOf(PlayPrefs.coverColumns).coerceAtLeast(0),
                            look,
                        ) {
                            PlayPrefs.coverColumns = listOf(0, 2, 3, 4)[it]
                        }
                        var startOpen by remember { mutableStateOf(false) }
                        KueSettings.FanOut(
                            "Opens on",
                            musicViews.map { it.label },
                            musicViews.indexOfFirst { it.name == PlayPrefs.startPart }.coerceAtLeast(0),
                            startOpen,
                            look,
                            { startOpen = it },
                        ) { i ->
                            startOpen = false
                            PlayPrefs.startPart = musicViews[i].name
                        }
                        KueSettings.Heading("Parts shown under More", look)
                        for (t in moreParts) {
                            val shown = t.name !in PlayPrefs.hiddenParts
                            KueSettings.Toggle(t.label, "", shown, look) { on ->
                                PlayPrefs.hiddenParts =
                                    if (on) PlayPrefs.hiddenParts - t.name else PlayPrefs.hiddenParts + t.name
                            }
                        }
                    }
                }

                // 4. Notifications
                val on = Fixer.noticesOn
                KueSettings.Group(
                    KueSettings.Icons.NOTICES,
                    "Notifications",
                    "Progress: " + if (on) "on" else "off",
                    open == "notices",
                    look,
                    { toggle("notices") },
                ) {
                    KueSettings.Section("Notifications", true, look) {
                        KueSettings.Toggle(
                            "Progress in the pull-down",
                            "Shows how looking through your music, saving to the phone and fixing the files are going, while KueSounds is closed.",
                            on,
                            look,
                        ) {
                            if (on)
                                runCatching {
                                    context.startActivity(
                                        Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(
                                                android.provider.Settings.EXTRA_APP_PACKAGE,
                                                context.packageName,
                                            )
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            else Fixer.askNotices()
                        }
                        if (on)
                            KueSettings.Note(
                                "Turning it off is done in the phone's own settings, which open when you tap it.",
                                look,
                            )
                        // Long jobs carry on with the phone locked only once the phone stops putting KueSounds to
                        // sleep.
                        val free = KueApp.mayRunLocked(context)
                        KueSettings.Toggle(
                            "Keep working with the phone locked",
                            "Finding, fixing and saving music carry on in the background.",
                            free,
                            look,
                        ) {
                            KueApp.askToRunLocked(context)
                        }
                    }
                }
            }

            // 5. Backup and sync
            KueSettings.Headed("Data & Privacy", KueSettings.Icons.PRIVACY, look) {
                KueSettings.Group(
                    KueSettings.Icons.BACKUP,
                    "Backup and sync",
                    if (Backup.lastAt == 0L) "Not backed up yet" else "Backed up " + stamp(Backup.lastAt),
                    open == "backup",
                    look,
                    { toggle("backup") },
                ) {
                    KueSettings.Section("Backup", sectionOpen("backup|Backup"), look) { BackupPanel() }
                    KueSettings.Section("Favourites", sectionOpen("backup|Favourites"), look) {
                        val when_ = Sync.syncedAt
                        KueSettings.Note(
                            if (when_ == 0L) "Not synced with the Drive yet."
                            else "Synced with the Drive at " + stamp(when_),
                            look,
                        )
                    }
                    // What is kept on this phone to play with no internet.
                    KueSettings.Section("Keep on this device", sectionOpen("backup|Keep on this device"), look) {
                        val ctx = LocalContext.current
                        KueSettings.Toggle(
                            "All my music",
                            count(Scanner.data.tracks.size, "song") +
                                ". Needs room on the phone; songs can be kept smaller in Privacy and storage.",
                            Offline.keepAll,
                            look,
                        ) {
                            Offline.setKeepAll(ctx, it)
                        }
                        // With all the music kept, these are too: on, and not to be tapped. Each goes back to its own
                        // choice when All my music is turned off.
                        val all = Offline.keepAll
                        if (all) Words("Included in All my music", 13, K.Soft)
                        KueSettings.Toggle(
                            "Favourites",
                            "Every song you mark as a favourite, as you mark it.",
                            all || Offline.keepFavourites,
                            look,
                            locked = all,
                        ) {
                            Offline.setKeepFavourites(ctx, it)
                        }
                        val lists = Playlists.all()
                        if (lists.isNotEmpty()) Words("Playlists", 13, K.Soft)
                        for (pl in lists) {
                            KueSettings.Toggle(
                                pl.name,
                                count(pl.ids.size, "song"),
                                all || pl.id in Offline.keepLists,
                                look,
                                locked = all,
                            ) {
                                Offline.setKeepList(ctx, pl.id, it)
                            }
                        }
                        KueSettings.Note(
                            "Saved songs play with no internet. New songs that fall under a choice are saved the next time KueSounds looks for music.",
                            look,
                        )
                    }
                }

                // 6. Privacy and storage
                val saved = Offline.saved
                val bytes = remember(saved) { Offline.bytesUsed() }
                KueSettings.Group(
                    KueSettings.Icons.PRIVACY,
                    "Privacy and storage",
                    count(saved.size, "song") + " saved · " + String.format("%.1f", bytes / 1_000_000_000.0) + " GB",
                    open == "privacy",
                    look,
                    { toggle("privacy") },
                ) {
                    KueSettings.Section("Space on this phone", sectionOpen("privacy|Space on this phone"), look) {
                        // How full the room for saved songs is, as a glass filling: of the limit when one is set,
                        // else of the phone's free space plus what is saved.
                        @Suppress("UNUSED_VARIABLE") val seenRoom = PlayPrefs.changes
                        val room =
                            remember(bytes, PlayPrefs.saveLimitMb) {
                                    if (PlayPrefs.saveLimitMb > 0) PlayPrefs.saveLimitMb * 1_000_000L
                                    else
                                        bytes +
                                            runCatching {
                                                    StatFs(Environment.getDataDirectory().path).availableBytes
                                                }
                                                .getOrDefault(0L)
                                }
                                .coerceAtLeast(1L)
                        val share = (bytes.toFloat() / room).coerceIn(0f, 1f)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Motion.LiquidCircle(
                                share,
                                (if (share > 0f && share < 0.01f) "<1" else round(share * 100).toInt().toString()) +
                                    "%",
                            )
                            Column(Modifier.weight(1f)) {
                                Words(
                                    count(saved.size, "song") +
                                        " saved · " +
                                        String.format("%.1f", bytes / 1_000_000_000.0) +
                                        " GB",
                                    17,
                                )
                                Words(
                                    if (PlayPrefs.saveLimitMb > 0)
                                        "of the " +
                                            String.format("%.0f", PlayPrefs.saveLimitMb / 1000.0) +
                                            " GB room you set"
                                    else "of the room left on this phone",
                                    13,
                                    K.Soft,
                                )
                            }
                        }
                        // Saved songs kept small.
                        @Suppress("UNUSED_VARIABLE") val seenSave = PlayPrefs.changes
                        KueSettings.Choices(
                            "Saved songs kept",
                            listOf("As they are", "Small", "Smallest"),
                            PlayPrefs.saveSize,
                            look,
                        ) {
                            PlayPrefs.saveSize = it
                        }
                        KueSettings.Note(
                            when (PlayPrefs.saveSize) {
                                1 -> "Small: about a third of the room. Sounds the same to most ears."
                                2 -> "Smallest: about a sixth of the room. Fine on headphones on the move."
                                else -> "Each song's own file, at its full quality."
                            } + " Changes songs saved from now on.",
                            look,
                        )
                        var light by remember { mutableStateOf(PlayPrefs.lightSaves) }
                        KueSettings.Toggle(
                            "Light downloads",
                            "Leaves out the album pictures stored inside each file. A little less room, the same sound; covers still show. Songs, episodes and audiobooks downloaded from now on.",
                            light,
                            look,
                        ) {
                            light = it
                            PlayPrefs.lightSaves = it
                        }
                        KueSettings.Choices(
                            "Room for saved songs",
                            listOf("No limit", "1 GB", "2 GB", "5 GB"),
                            listOf(0, 1000, 2000, 5000).indexOf(PlayPrefs.saveLimitMb).coerceAtLeast(0),
                            look,
                        ) {
                            PlayPrefs.saveLimitMb = listOf(0, 1000, 2000, 5000)[it]
                        }
                        if (Offline.status.isNotEmpty()) Words(Offline.status, 15, K.Accent)
                    }
                    KueSettings.Section(
                        "What leaves this phone",
                        sectionOpen("privacy|What leaves this phone"),
                        look,
                    ) {
                        KueSettings.Note(
                            "Your songs stay in your Google Drive. Album and song names go to the MusicBrainz music catalogue and its cover " +
                                "library to look them up. The podcasts, radio stations and videos you choose are fetched from where they are " +
                                "published. Tapping i on a cover asks Wikipedia about that song or album, and an artist's page asks about the artist. " +
                                "Book names go to Google Books and Open Library for their covers. KueSounds checks GitHub for new versions, and fetches the list of headphones from there when you open it. What you play goes to ListenBrainz only if you put in your own key. Your steps are felt on this phone and go nowhere. Nothing else.",
                            look,
                        )
                    }
                    CompositionLocalProvider(KueSettings.LocalLeft provides true) {
                        Button("Device permissions", main = false, modifier = Modifier.fillMaxWidth()) {
                            KueSettings.openPermissions(context)
                        }
                    }
                }
            }

            // 7. Your Kue apps
            KueSettings.Headed("Kue & Help", KueSettings.Icons.KUE, look) {
                KueSettings.Group(
                    KueSettings.Icons.KUE,
                    "Your Kue apps",
                    KueSettings.appsLine(LocalContext.current),
                    open == "kue",
                    look,
                    { toggle("kue") },
                ) {
                    KueSettings.Section("Kue apps on this phone", true, look) {
                        KueSettings.KueApps(context.packageName, look)
                    }
                }

                // 8. Help and about
                KueSettings.Group(
                    KueSettings.Icons.HELP,
                    "Help and about",
                    "Version " + BuildConfig.VERSION_NAME,
                    open == "help",
                    look,
                    { toggle("help") },
                ) {
                    var copied by remember { mutableStateOf(false) }
                    // Checking by hand, as well as the pop-up: finds a newer version and puts it on now.
                    var updateSays by remember { mutableStateOf("") }
                    var checking by remember { mutableStateOf(false) }
                    KueSettings.Section("Version and updates", sectionOpen("help|Version and updates"), look) {
                        KueSettings.Fact("Version", BuildConfig.VERSION_NAME, look)
                        Button(
                            if (checking) "Checking…" else "Check for updates",
                            main = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (checking) return@Button
                            checking = true
                            scope.launch {
                                updateSays = Updates.updateByHand(context) { updateSays = it }
                                checking = false
                            }
                        }
                        if (updateSays.isNotEmpty()) Words(updateSays, 15, K.Accent)
                        UpdateSwitch(look)
                        // Android's switch that lets KueSounds open itself again after an update it was asked to
                        // put on.
                        if (!Updates.mayReopen(context))
                            Button(
                                "Open again by itself after updating",
                                main = false,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Updates.openReopenPermission(context)
                            }
                        // The first screen again, to look at, signed in or not; Start listening leaves it.
                        Button("Show the welcome screen", main = false, modifier = Modifier.fillMaxWidth()) {
                            showWelcome = true
                        }
                    }
                    KueSettings.Section("Problem report", sectionOpen("help|Problem report"), look) {
                        Button(
                            if (copied) "Copied." else "Copy problem report",
                            main = false,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            scope.launch {
                                val text = withContext(Dispatchers.Default) { Scanner.report() }
                                val clip = context.getSystemService(ClipboardManager::class.java)
                                clip?.setPrimaryClip(ClipData.newPlainText("KueSounds report", text))
                                copied = true
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Settings › Version and updates: whether updates go on by themselves. Before Android 12 they can't. */
@Composable
internal fun UpdateSwitch(look: KueSettings.Look) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(KueUpdate.byItself(context)) }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S)
        KueSettings.Note("New versions download by themselves. Android asks before one goes on.", look)
    else
        KueSettings.Toggle(
            "Auto update",
            "New versions download when KueSounds opens and go on a few minutes after you leave it. A notice says when it's on.",
            on,
            look,
        ) {
            on = it
            KueUpdate.byItself(context, it)
        }
}
