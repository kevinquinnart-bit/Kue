// v2026.12.28
package art.kquinn.kuephotos

import android.app.Activity
import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephotos.KueSettings.field
import art.kquinn.kuephotos.KueSettings.surface
import coil3.compose.AsyncImage
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The archive pages: the archive itself, and choosing where it goes. */
object ArchivePage {
    /**
     * The archive: where it is and how full, Archive now (each photo checked once it is there), Free up space, and
     * every archived photo, those only in the archive marked, each one able to come back to the phone.
     */
    @Composable
    fun Show(onBack: () -> Unit, onChoose: () -> Unit, onOpen: (List<Shot>, Int) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val place = Archive.place
        var problem by remember { mutableStateOf("") }
        LaunchedEffect(place) {
            if (place != null) runCatching { Archive.sync(context) }.onFailure { problem = it.message ?: "" }
        }
        // The screen stays on while archiving, so the phone doesn't stop it by sleeping.
        val window = (context as? Activity)?.window
        DisposableEffect(Archive.running) {
            if (Archive.running) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        var after by remember { mutableStateOf("") }
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                if (r.resultCode == Activity.RESULT_OK) Media.told = after
                scope.launch { Media.load(context) }
            }
        var bringing by remember { mutableStateOf<Kept?>(null) }
        var bringPercent by remember { mutableIntStateOf(-1) }
        val waiting = remember(Media.all, Archive.kept) { Archive.waiting() }
        val freeable = remember(Media.all, Archive.kept) { Archive.freeable() }
        val kept = Archive.kept
        val today = remember { LocalDate.now() }
        val cells = remember(kept) { Dates.cells(kept.map { it.taken }, true, today) }
        val onPhone =
            remember(Media.all, kept) {
                val keys = Media.all.map { Archive.key(it) }.toHashSet()
                kept.map { it.key in keys }
            }

        Column(Modifier.fillMaxSize()) {
            Title("Archive", onBack)
            LazyVerticalGrid(
                GridCells.Fixed(Prefs.columns),
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "card", span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        Modifier.padding(horizontal = 16.dp)
                            .padding(bottom = 10.dp)
                            .fillMaxWidth()
                            .surface(K.look)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (place == null) {
                            Words("Choose where your archive goes", 17, bold = true)
                            Words(
                                "A Google account, your home computer, or another cloud storage. Photos are copied there and checked, then they can come off this phone.",
                                13,
                                K.Soft,
                            )
                            Button(
                                "Choose where it goes",
                                main = true,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = onChoose,
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                KueSettings.Icon(
                                    when (place.kind) {
                                        PlaceKind.GOOGLE -> KueSettings.Icons.ACCOUNT
                                        PlaceKind.HOME -> KueSettings.Icons.PLACES
                                        PlaceKind.DAV -> KueSettings.Icons.BACKUP
                                    },
                                    22.dp,
                                    K.KueBlue,
                                )
                                Spacer(Modifier.width(10.dp))
                                Words(place.label, 15, bold = true, modifier = Modifier.weight(1f))
                                Words(
                                    "Change",
                                    15,
                                    K.Accent,
                                    bold = true,
                                    modifier =
                                        Modifier.clip(RoundedCornerShape(12.dp))
                                            .clickable(onClick = onChoose)
                                            .padding(8.dp),
                                )
                            }
                            Archive.space?.let { (used, limit) ->
                                if (limit != null && limit > 0) {
                                    Meter(used.toFloat() / limit, K.KueBlue)
                                    Words(
                                        Dates.size(used) +
                                            " of " +
                                            Dates.size(limit) +
                                            " used · " +
                                            Dates.size((limit - used).coerceAtLeast(0)) +
                                            " free",
                                        13,
                                        K.Soft,
                                    )
                                }
                            }
                            if (problem.isNotEmpty() && !Archive.running) Words(problem, 15, K.Accent)
                            if (Archive.running) {
                                Working(
                                    "Archiving " +
                                        (Archive.done + 1).coerceAtMost(Archive.total) +
                                        " of " +
                                        Archive.total +
                                        " · " +
                                        Archive.percent +
                                        "%"
                                )
                                Meter(
                                    if (Archive.total > 0) (Archive.done + Archive.percent / 100f) / Archive.total
                                    else 0f,
                                    K.KueBlue,
                                )
                                if (Archive.current.isNotEmpty()) Words(Archive.current, 13, K.Soft)
                                Button("Stop", modifier = Modifier.fillMaxWidth()) { Archive.stop() }
                            } else {
                                val size = waiting.sumOf { it.size }
                                if (waiting.isEmpty()) Words("Everything on this phone is in the archive.", 13, K.Soft)
                                else
                                    Button(
                                        "Archive " + waiting.size + " now (" + Dates.size(size) + ")",
                                        main = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        problem = ""
                                        Archive.start(context)
                                    }
                                if (place.kind == PlaceKind.GOOGLE && Archive.wifiOnly)
                                    Words("Only on Wi-Fi (Settings › Account).", 12, K.Soft)
                            }
                            for (line in Archive.result) {
                                val (icon, words) =
                                    if (line.startsWith("Done")) KueSettings.Icons.TICK to line
                                    else KueSettings.Icons.CROSS to line.removePrefix("Not done: ")
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    KueSettings.Icon(
                                        icon,
                                        16.dp,
                                        if (line.startsWith("Done")) K.KueBlue else K.Accent,
                                        2.4f,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Words(words, 13)
                                }
                            }
                            if (freeable.isNotEmpty() && !Archive.running) {
                                Button(
                                    "Free up " +
                                        Dates.size(freeable.sumOf { it.size }) +
                                        ": take " +
                                        freeable.size +
                                        " off this phone",
                                    icon = KueSettings.Icons.PHONE,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (Build.VERSION.SDK_INT >= 30) {
                                        after =
                                            freeable.size.toString() +
                                                " taken off this phone. They're safe in the archive."
                                        Media.binRequest(context, freeable, true)?.let {
                                            ask.launch(IntentSenderRequest.Builder(it).build())
                                        }
                                    } else Media.told = "Freeing up space needs Android 11 or later."
                                }
                                Words("They go to the phone's bin for 30 days first.", 12, K.Soft)
                            }
                        }
                    }
                }
                if (kept.isNotEmpty())
                    item(key = "label", span = { GridItemSpan(maxLineSpan) }) {
                        Words(
                            kept.size.toString() + " in the archive · " + onPhone.count { !it } + " only there",
                            13,
                            K.Soft,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                items(
                    count = cells.size,
                    key = { i ->
                        when (val c = cells[i]) {
                            is Cell.Head -> "h" + c.key
                            is Cell.Pic -> "k" + kept[c.index].key
                        }
                    },
                    span = { i -> if (cells[i] is Cell.Head) GridItemSpan(maxLineSpan) else GridItemSpan(1) },
                ) { i ->
                    when (val c = cells[i]) {
                        is Cell.Head ->
                            Words(
                                c.label,
                                15,
                                bold = true,
                                modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp),
                            )
                        is Cell.Pic -> {
                            val k = kept[c.index]
                            val here = onPhone.getOrElse(c.index) { false }
                            Box(
                                Modifier.aspectRatio(1f).background(K.Panel).clickable(
                                    role = Role.Button,
                                    onClickLabel = k.name,
                                ) {
                                    if (here) {
                                        val shot = Media.all.firstOrNull { Archive.key(it) == k.key }
                                        if (shot != null) onOpen(listOf(shot), 0)
                                    } else bringing = k
                                }
                            ) {
                                val thumb = Archive.thumbOf(k)
                                if (thumb != null)
                                    AsyncImage(
                                        model = thumb,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                else
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        KueSettings.Icon(
                                            if (k.video) KueSettings.Icons.VIDEO else PhotoIcons.PICTURES,
                                            28.dp,
                                            K.Soft,
                                        )
                                    }
                                if (!here)
                                    Box(
                                        Modifier.align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0x99000000))
                                            .padding(4.dp)
                                    ) {
                                        KueSettings.Icon(KueSettings.Icons.BACKUP, 14.dp, KueSettings.Dark.cue)
                                    }
                                if (k.video)
                                    Box(Modifier.align(Alignment.BottomEnd).padding(4.dp)) {
                                        KueSettings.Icon(KueSettings.Icons.PLAY, 12.dp, Color.White, filled = true)
                                    }
                            }
                        }
                    }
                }
            }
        }

        // Bringing one back: one question, then the download with its progress.
        bringing?.let { k ->
            Box(
                Modifier.fillMaxSize().background(Color(0x99000000)).clickable(enabled = bringPercent < 0) {
                    bringing = null
                }
            ) {
                Column(
                    Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .surface(K.look, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .clickable(enabled = false) {}
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Words(k.name, 17, bold = true)
                    Words(Dates.full(k.taken) + " · " + Dates.size(k.size), 13, K.Soft)
                    Words("Only in the archive. Bring it back to this phone?", 15)
                    if (bringPercent >= 0) {
                        Working("Bringing it back · $bringPercent%")
                        Meter(bringPercent / 100f, K.KueBlue)
                    } else
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                "Bring it back",
                                main = true,
                                icon = PhotoIcons.RESTORE,
                                modifier = Modifier.weight(1f),
                            ) {
                                bringPercent = 0
                                scope.launch {
                                    runCatching { Archive.bringBack(context, k) { bringPercent = it } }
                                        .onSuccess {
                                            Media.load(context)
                                            Archive.matchBack(k)
                                            Media.told = "Back on this phone, in Pictures › KuePhotos"
                                        }
                                        .onFailure {
                                            Media.told = "Couldn't bring it back: " + (it.message ?: "try again")
                                        }
                                    bringPercent = -1
                                    bringing = null
                                }
                            }
                            Button("Not now", modifier = Modifier.weight(1f)) { bringing = null }
                        }
                }
            }
        }
    }

    /** Choosing where the archive goes: a Google account, or the home computer. One choice per screen. */
    @Composable
    fun Choose(onBack: () -> Unit, onDone: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var home by remember { mutableStateOf(false) }
        var cloud by remember { mutableStateOf(false) }
        var working by remember { mutableStateOf("") }
        var problem by remember { mutableStateOf("") }
        var email by remember { mutableStateOf<String?>(null) }

        fun accepted(address: String, token: String) {
            scope.launch {
                working = "Checking " + address
                val ok = withContext(Dispatchers.IO) { runCatching { DriveRemote(token).space() } }
                working = ""
                ok.onSuccess {
                        Archive.use(context, Place(PlaceKind.GOOGLE, email = address))
                        Media.told = "The archive goes to $address"
                        onDone()
                    }
                    .onFailure { problem = it.message ?: "Google Drive couldn't be reached." }
            }
        }
        val googlePage =
            rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                val address = email ?: return@rememberLauncherForActivityResult
                when (val s = Google.finish(context, address, r.data)) {
                    is Google.Start.Ready -> accepted(address, s.token)
                    is Google.Start.Failed -> problem = s.message
                    is Google.Start.ShowGoogle -> problem = "Sign-in didn't finish. Try again."
                }
            }
        val chooser =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
                val address = Google.picked(r.data) ?: return@rememberLauncherForActivityResult
                email = address
                scope.launch {
                    when (val s = Google.start(context, address)) {
                        is Google.Start.Ready -> accepted(address, s.token)
                        is Google.Start.ShowGoogle ->
                            googlePage.launch(IntentSenderRequest.Builder(s.intent.intentSender).build())
                        is Google.Start.Failed -> {
                            problem = s.message
                            Report.note("google sign-in failed: " + s.message)
                        }
                    }
                }
            }

        Column(Modifier.fillMaxSize()) {
            Title(
                when {
                    home -> "Your home computer"
                    cloud -> "Another cloud storage"
                    else -> "Where the archive goes"
                },
                onBack = {
                    when {
                        home -> home = false
                        cloud -> cloud = false
                        else -> onBack()
                    }
                },
            )
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (working.isNotEmpty()) Working(working)
                if (problem.isNotEmpty()) Words(problem, 15, K.Accent)
                if (cloud) {
                    DavForm(
                        onDone = {
                            Media.told = "The archive goes to " + (Archive.place?.label ?: "your cloud storage")
                            onDone()
                        }
                    )
                } else if (!home) {
                    Choice(
                        KueSettings.Icons.ACCOUNT,
                        "A Google account",
                        "Free accounts have 15 GB, shared with that account's Gmail and Photos.",
                    ) {
                        problem = ""
                        runCatching { chooser.launch(Google.chooser()) }
                            .onFailure { problem = "This phone has no list of Google accounts to choose from." }
                    }
                    Choice(
                        KueSettings.Icons.PLACES,
                        "Your home computer",
                        "No size limit. Works on your home Wi-Fi with the computer on.",
                    ) {
                        problem = ""
                        home = true
                    }
                    Choice(
                        KueSettings.Icons.BACKUP,
                        "Another cloud storage",
                        "Koofr, pCloud, Nextcloud, or any other that offers WebDAV.",
                    ) {
                        problem = ""
                        cloud = true
                    }
                } else {
                    HomeForm(
                        onDone = {
                            Media.told = "The archive goes to your home computer"
                            onDone()
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun Choice(icon: String, title: String, line: String, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 76.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClickLabel = title, onClick = onClick)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { KueSettings.Icon(icon, 26.dp, K.KueBlue) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Words(title, 15, bold = true)
                Words(line, 13, K.Soft)
            }
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 20.dp, K.Soft)
        }
    }

    /** The home computer's details: its name or address, the shared folder, and the sign-in for it. */
    @Composable
    private fun HomeForm(onDone: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val was = Archive.place?.takeIf { it.kind == PlaceKind.HOME }
        var host by remember { mutableStateOf(was?.host ?: "") }
        var share by remember { mutableStateOf(was?.share ?: "") }
        var user by remember { mutableStateOf(was?.user ?: "") }
        var password by remember { mutableStateOf("") }
        var checking by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf("") }
        Field("Computer name or address", host, "MILLIEBEN or 192.168.1.20") { host = it.trim() }
        Field("Shared folder", share, "Photos") { share = it.trim().trim('\\', '/') }
        Field("User name", user, "anna") { user = it.trim() }
        Field("Password", password, "", secret = true) { password = it }
        if (problem.isNotEmpty()) Words(problem, 15, K.Accent)
        if (checking) Working("Checking the computer")
        else
            Button("Check and use it", main = true, modifier = Modifier.fillMaxWidth()) {
                if (host.isBlank() || share.isBlank() || user.isBlank()) {
                    problem = "Fill in the computer, folder and user name."
                    return@Button
                }
                checking = true
                problem = ""
                val p = Place(PlaceKind.HOME, host = host, share = share, user = user)
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { HomeRemote(p, password).check() } }
                    checking = false
                    ok.onSuccess {
                            Secrets.keep(context, p.id, password)
                            Archive.use(context, p)
                            onDone()
                        }
                        .onFailure { problem = it.message ?: "The computer couldn't be reached." }
                }
            }
        Words(
            "On a Windows PC: right-click a folder › Properties › Sharing › Share. The password is the PC's sign-in.",
            13,
            K.Soft,
        )
    }

    /** A cloud storage's WebDAV sign-in. The common ones fill in their own address. */
    private class Service(val name: String, val address: String, val note: String)

    private val services =
        listOf(
            Service(
                "Koofr",
                "https://app.koofr.net/dav/Koofr",
                "Use your Koofr email and an app password: Koofr › Preferences › Password › App passwords.",
            ),
            Service(
                "pCloud (Europe)",
                "https://ewebdav.pcloud.com",
                "pCloud lets in WebDAV on its paid plans. Your pCloud email and password.",
            ),
            Service(
                "pCloud (USA)",
                "https://webdav.pcloud.com",
                "pCloud lets in WebDAV on its paid plans. Your pCloud email and password.",
            ),
            Service("Other", "", "Its WebDAV address, as the storage's own help gives it, with its name and password."),
        )

    @Composable
    private fun DavForm(onDone: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val was = Archive.place?.takeIf { it.kind == PlaceKind.DAV }
        var chosen by remember {
            mutableIntStateOf(
                services
                    .indexOfFirst { it.address.isNotEmpty() && it.address == was?.host }
                    .let { if (it < 0) if (was != null) services.size - 1 else 0 else it }
            )
        }
        var address by remember { mutableStateOf(was?.host ?: services[0].address) }
        var user by remember { mutableStateOf(was?.user ?: "") }
        var password by remember { mutableStateOf("") }
        var checking by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf("") }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            services.forEachIndexed { i, sv ->
                KueSettings.SubChip(sv.name, i == chosen, K.look) {
                    chosen = i
                    address = sv.address
                    problem = ""
                }
            }
        }
        Words(services[chosen].note, 13, K.Soft)
        if (services[chosen].address.isEmpty())
            Field("WebDAV address", address, "https://cloud.example.com/remote.php/dav/files/you") {
                address = it.trim()
            }
        Field("Email or user name", user, "you@example.com") { user = it.trim() }
        Field("Password", password, "", secret = true) { password = it }
        if (problem.isNotEmpty()) Words(problem, 15, K.Accent)
        if (checking) Working("Checking " + services[chosen].name)
        else
            Button("Check and use it", main = true, modifier = Modifier.fillMaxWidth()) {
                if (!address.startsWith("https://") && !address.startsWith("http://")) {
                    problem = "The address starts with https://"
                    return@Button
                }
                if (user.isBlank() || password.isEmpty()) {
                    problem = "Fill in the name and password."
                    return@Button
                }
                checking = true
                problem = ""
                val name =
                    services[chosen].name.takeIf { it != "Other" }
                        ?: (runCatching { Uri.parse(address).host }.getOrNull() ?: "Cloud storage")
                val p = Place(PlaceKind.DAV, host = address, user = user, service = name)
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { DavRemote(p, password).check() } }
                    checking = false
                    ok.onSuccess {
                            Secrets.keep(context, p.id, password)
                            Archive.use(context, p)
                            onDone()
                        }
                        .onFailure { problem = it.message ?: "It couldn't be reached." }
                }
            }
    }

    @Composable
    private fun Field(
        label: String,
        value: String,
        example: String,
        secret: Boolean = false,
        onChange: (String) -> Unit,
    ) {
        var shown by remember { mutableStateOf(false) }
        Column {
            Words(label, 13, K.Soft)
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.field(K.look, if (secret) KueSettings.FIELD_EYE else KueSettings.FIELD),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty() && example.isNotEmpty()) Words(example, 15, K.Soft.copy(alpha = 0.6f))
                    KueUpdate.Typing(value)
                    BasicTextField(
                        value,
                        onChange,
                        singleLine = true,
                        textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                        cursorBrush = SolidColor(K.Accent),
                        // A password shows as dots, with an eye to show what was typed.
                        visualTransformation =
                            if (secret && !shown) PasswordVisualTransformation() else VisualTransformation.None,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (secret) KueSettings.Eye(shown, K.look) { shown = !shown }
            }
        }
    }
}

/** A thin bar showing how far, in the Kue cyan. */
@Composable
internal fun Meter(fraction: Float, colour: Color, height: Int = 6) {
    Box(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(height.dp)).background(K.Raised)) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(height.dp)
                .clip(RoundedCornerShape(height.dp))
                .background(colour)
        )
    }
}
