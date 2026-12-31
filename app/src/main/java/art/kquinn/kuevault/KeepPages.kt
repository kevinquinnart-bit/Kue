// v2026.12.31
package art.kquinn.kuevault

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import art.kquinn.kuevault.KueMotion.glides
import art.kquinn.kuevault.KueSettings.surface
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Sealed files, boxes, what runs out, and the lists on paper. */
object KeepPages {
    @Composable
    fun Show(screen: Screen, asks: Asks, go: (Screen) -> Unit) {
        when (screen) {
            Screen.Sealed -> Sealed(asks, go)
            Screen.Boxes -> Boxes(null, go)
            is Screen.BoxView -> Boxes(screen.id, go)
            Screen.RunsOut -> RunsOut(go)
            Screen.Trusted -> Trusted(go)
            is Screen.CloudForm -> CloudForm(screen, go)
            else -> {}
        }
    }

    /** The ways to these from My things. */
    @Composable
    fun Ways(go: (Screen) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Button("Boxes", icon = KueSettings.Icons.HUB) { go(Screen.Boxes) }
            Button("What runs out", icon = KueSettings.Icons.CALENDAR) { go(Screen.RunsOut) }
            if (Things.all.isNotEmpty())
                Button("List for an insurer", icon = KueSettings.Icons.DOCUMENT) {
                    scope.launch { paper(context, "Things owned.pdf") { f -> Keeps.pdf("Things owned", Keeps.date(Things.today().toEpochDay()) + ". " + Things.all.size + " things, which cost " + Keeps.total(Things.all) + ".", Keeps.owned(Things.all.toList()), f) } }
                }
            Button("For someone you trust", icon = KueSettings.Icons.PERSON) { go(Screen.Trusted) }
        }
    }

    /** Makes a paper and hands it to the phone's share page: print, send, or keep. */
    private suspend fun paper(context: Context, name: String, mime: String = "application/pdf", make: (File) -> Unit) {
        val f = File(File(context.cacheDir, "open").apply { mkdirs() }, name)
        val ok = withContext(Dispatchers.IO) { runCatching { make(f) }.onFailure { Report.note("paper: " + it.message) }.isSuccess }
        if (!ok) {
            Work.problem = "That couldn't be made. Try again."
            return
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(name, uri)
        runCatching { context.startActivity(Intent.createChooser(send, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Work.problem = "Nothing on this phone can take it." }
    }

    @Composable
    private fun Page(title: String, back: () -> Unit, form: Boolean = false, body: @Composable () -> Unit) {
        Column(Modifier.fillMaxSize()) {
            Title(title, back, form = form)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                body()
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    /** Several lines of the person's own words. */
    @Composable
    private fun Lines(label: String, value: String, example: String, onChange: (String) -> Unit) {
        Words(label, 13, K.Soft)
        Column(Modifier.fillMaxWidth().surface(K.look, RoundedCornerShape(12.dp)).padding(14.dp)) {
            if (value.isEmpty()) Words(example, 15, K.Soft.copy(alpha = 0.5f))
            BasicTextField(value, onChange, Modifier.fillMaxWidth(), minLines = if (value.isEmpty()) 1 else 3, textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins), cursorBrush = SolidColor(K.Accent))
        }
    }

    // Sealed

    @Composable
    private fun Sealed(asks: Asks, go: (Screen) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val home = Vault.homeOf(Section.SEALED)
        var open by remember { mutableStateOf(System.currentTimeMillis() < Sealer.openTill) }
        LaunchedEffect(Unit) { Sealer.init(context) }
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
                if (r.resultCode == Activity.RESULT_OK) {
                    open = true
                    Sealer.openTill = System.currentTimeMillis() + 2 * 60_000
                }
            }
        fun unlock() {
            val km = context.getSystemService(KeyguardManager::class.java)
            @Suppress("DEPRECATION") val i = km?.createConfirmDeviceCredentialIntent("Sealed files", "Open them the way you open your phone")
            // A phone with no lock of its own can't guard them, but it shouldn't keep the person from them either.
            if (i == null) open = true else ask.launch(i)
        }
        LaunchedEffect(home != null) { if (!open && home != null) unlock() }
        DisposableEffect(open) {
            val w = (context as? Activity)?.window
            if (open) w?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        }
        val files = Library.of(Section.SEALED)
        Column(Modifier.fillMaxSize()) {
            Title("Sealed", { go(Screen.Hub) })
            when {
                home == null ->
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Words("Passports, wills, bank papers: locked on this phone before they go anywhere. Google, or whoever keeps them, sees only a jumble, names and all.", 15)
                        Button("Choose where they live", main = true, icon = KueSettings.Icons.PLUS) { go(Screen.ChooseHome(Section.SEALED)) }
                    }
                !open ->
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Words("Locked. It opens the way your phone does.", 15)
                        Button("Open", main = true, icon = KueSettings.Icons.LOCK) { unlock() }
                    }
                Sealer.known.isEmpty() && files.isEmpty() -> NewSeal(home)
                Sealer.known.isEmpty() -> OldSeal(files)
                else -> SealedList(files, home, asks, go) { scope.launch(Dispatchers.IO) { it() } }
            }
        }
    }

    /** The first password. There is no way back in without it, and it is said plainly. */
    @Composable
    private fun NewSeal(home: Place) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var a by remember { mutableStateOf("") }
        var b by remember { mutableStateOf("") }
        var saying by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Words("Make a password for your sealed files. They go to " + home.label + " as a jumble that only this password opens.", 15)
            Ui.Field("Password", a, "Four or five words are good", secret = true) { a = it }
            Ui.Field("The same again", b, "", secret = true) { b = it }
            Words("Write it down somewhere safe. Nobody can open them without it: not Google, and not us. You can also print the key in two halves afterwards, for two people you trust.", 13, K.Warn)
            if (saying.isNotEmpty()) Words(saying, 15, K.Warn)
            Button(if (busy) "Making it…" else "Make the seal", main = true) {
                if (busy) return@Button
                saying =
                    when {
                        a.length < 10 -> "Make it at least 10 letters long. A few words is easiest."
                        a != b -> "The two aren't the same."
                        else -> ""
                    }
                if (saying.isNotEmpty()) return@Button
                busy = true
                scope.launch {
                    val s = withContext(Dispatchers.Default) { runCatching { Seal.make(a) }.getOrNull() }
                    busy = false
                    if (s == null) saying = "That didn't work. Try again." else Sealer.keep(context, s, true)
                }
            }
        }
    }

    /** Sealed files already there, and a phone that doesn't know the seal: a new phone, or someone else's hands. */
    @Composable
    private fun OldSeal(files: List<Store.Item>) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var pass by remember { mutableStateOf("") }
        var one by remember { mutableStateOf("") }
        var two by remember { mutableStateOf("") }
        var halves by remember { mutableStateOf(false) }
        var saying by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val scan = rememberGetter { got ->
            Work.scope.launch {
                val said = got.pictures.firstOrNull()?.let { Scan.code(context, it) }.orEmpty()
                if (Seal.read(said) == null) Work.problem = "No half was found in that. Try again, closer and flat." else if (one.isBlank()) one = said else two = said
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Words((if (files.size == 1) "1 sealed file is" else files.size.toString() + " sealed files are") + " here, but this phone doesn't know the seal.", 15)
            if (!halves) Ui.Field("The seal's password", pass, "", secret = true) { pass = it }
            else {
                Ui.Field("One half", one, "Letters and numbers in fours") { one = it }
                Ui.Field("The other half", two, "") { two = it }
                Button("Scan a half", icon = KueSettings.Icons.PHOTO) { scan.photo() }
            }
            if (saying.isNotEmpty()) Words(saying, 15, K.Warn)
            Button(if (busy) "Trying…" else "Open", main = true, icon = KueSettings.Icons.LOCK) {
                if (busy) return@Button
                if (halves && (Seal.read(one) == null || Seal.read(two) == null)) {
                    saying = "One of the halves has a letter wrong or missing."
                    return@Button
                }
                busy = true
                saying = ""
                scope.launch {
                    // Any of them will do to try it on: the smallest comes quickest.
                    val f = Work.fetch(context, files.minBy { it.size })
                    val s = f?.let { file -> withContext(Dispatchers.Default) { runCatching { file.inputStream().use { Seal.head(it) }.let { h -> if (halves) Seal.from(one, two, h) else Seal.from(pass, h) } }.getOrNull() } }
                    busy = false
                    if (s != null) Sealer.keep(context, s, true) else saying = if (f == null) "The file to try it on couldn't be fetched." else if (halves) "Those two don't go together." else "That isn't the password."
                }
            }
            Button(if (halves) "Open with the password" else "Open with two halves") {
                halves = !halves
                saying = ""
            }
        }
    }

    @Composable
    private fun SealedList(files: List<Store.Item>, home: Place, asks: Asks, go: (Screen) -> Unit, io: (() -> Unit) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var query by remember { mutableStateOf("") }
        var holding by remember { mutableStateOf<Store.Item?>(null) }
        var halves by remember { mutableStateOf(false) }
        val getter = rememberGetter { got -> Work.scope.launch { Work.upload(context, Section.SEALED, listOf(Uri.fromFile(got.brought.file)), "Scan " + SimpleDateFormat("d MMM yyyy HH.mm", Locale.UK).format(Date()) + "." + Work.extensionOf(got.brought.mime, got.brought.name)); got.brought.file.delete() } }
        val named = files.map { it to Sealer.name(it) }
        val found = named.filter { (_, n) -> query.isBlank() || n != null && Library.plain(query).split(' ').all { it in Library.plain(n) } }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth().clickable { go(Screen.ChooseHome(Section.SEALED)) }) {
                        Words("Lives in " + home.label + ", as a jumble only you can open", 13, K.Soft, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(12.dp))
                        Words("Change", 12, K.Accent, bold = true)
                    }
                    Row(Modifier.fillMaxWidth().clickable { go(Screen.ChooseKeep(Section.SEALED, false)) }) {
                        Words("Backup copy", 13, K.Soft, modifier = Modifier.weight(1f))
                        Words(Vault.copyOf(Section.SEALED)?.label ?: "None · set one", 13, K.Accent, bold = true)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button("Seal a file", main = true, icon = KueSettings.Icons.PLUS) { asks.pickFiles(Section.SEALED) }
                        Button("Scan and seal", main = true, icon = KueSettings.Icons.PHOTO) { getter.scan() }
                    }
                    if (files.size > 5) Ui.Field("", query, "Search their names") { query = it }
                    if (files.isEmpty()) Words("Nothing sealed yet.", 15, K.Soft)
                }
            }
            items(found, key = { it.first.placeId + "|" + it.first.id }) { (f, n) ->
                Column(glides().fillMaxWidth().clip(RoundedCornerShape(12.dp)).nowMark(holding == f).clickable { if (holding == f) holding = null else scope.launch { Work.open(context, f) } }.padding(start = if (holding == f) 12.dp else 0.dp, top = 12.dp, bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Words(n ?: "Sealed with another password", 15, if (n == null) K.Soft else K.Ink, bold = true, modifier = Modifier.weight(1f))
                        Row(Modifier.clickable(onClickLabel = "More") { holding = if (holding == f) null else f }.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)) { KueSettings.Icon(KueSettings.Icons.MORE, 22.dp, K.Soft, filled = true) }
                    }
                    Words(Vault.size(f.size) + " · " + SimpleDateFormat("d MMM yyyy", Locale.UK).format(Date(f.modifiedMs)), 12, K.Soft)
                    if (holding == f)
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button("Open", main = true, icon = KueSettings.Icons.OPEN) {
                                holding = null
                                scope.launch { Work.open(context, f) }
                            }
                            Button("Move to the bin", icon = KueSettings.Icons.BIN) {
                                holding = null
                                scope.launch { Work.bin(context, f) }
                            }
                        }
                }
            }
            item {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Words("Sealing leaves the first one where it was on the phone. Take it off there yourself if you don't want it lying about.", 12, K.Soft)
                    Button("Two halves for two people", icon = KueSettings.Icons.PERSON) { halves = !halves }
                    KueMotion.Fold(halves) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Words("If something happens to you, someone has to be able to open these. Print the key as two halves and give one each to two people. Either half alone opens nothing. Print both now: a half goes only with the one made with it, and the next time KueVault starts it makes a new pair.", 13, K.Soft)
                            val pair = remember(halves) { Sealer.pair() }
                            if (pair != null)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Button("Half 1", main = true, icon = KueSettings.Icons.DOCUMENT) { scope.launch { paper(context, "Half 1 of 2.pdf") { Keeps.half(1, pair.first, it) } } }
                                    Button("Half 2", main = true, icon = KueSettings.Icons.DOCUMENT) { scope.launch { paper(context, "Half 2 of 2.pdf") { Keeps.half(2, pair.second, it) } } }
                                }
                        }
                    }
                }
            }
        }
    }

    // Boxes

    @Composable
    private fun Boxes(id: String?, go: (Screen) -> Unit) {
        val context = LocalContext.current
        var editing by remember { mutableStateOf<Box?>(null) }
        var query by remember { mutableStateOf("") }
        val scan = rememberGetter { got ->
            Work.scope.launch {
                val said = got.pictures.firstOrNull()?.let { Scan.code(context, it) }.orEmpty()
                val b = Keeps.boxes.firstOrNull { said.endsWith("/" + it.id) }
                if (b == null) Work.problem = "No box's label was found in that. Try again, closer." else go(Screen.BoxView(b.id))
            }
        }
        val e = editing
        val shown = id?.let { i -> Keeps.boxes.firstOrNull { it.id == i } }
        if (e != null) {
            BoxForm(e) { editing = null }
            return
        }
        if (id != null) {
            Page(shown?.name ?: "Box", { go(Screen.Boxes) }) {
                if (shown == null) {
                    Words("That box isn't on this phone.", 15, K.Soft)
                    return@Page
                }
                if (shown.where.isNotBlank()) Words("In " + shown.where, 15, K.Soft)
                for (l in shown.what.lines().filter { it.isNotBlank() }) Words(l, 17)
                if (shown.what.isBlank()) Words("Nothing written down yet.", 15, K.Soft)
                val label = remember(shown) { Keeps.label(shown) }
                Image(label.asImageBitmap(), "The label", Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button("Print or send the label", main = true, icon = KueSettings.Icons.DOCUMENT) { Work.scope.launch { paper(context, "Label.png", "image/png") { f -> f.outputStream().use { label.compress(Bitmap.CompressFormat.PNG, 100, it) } } } }
                    Button("Change", icon = KueSettings.Icons.EDIT) { editing = shown }
                    Button("Take it out", icon = KueSettings.Icons.BIN) {
                        Keeps.drop(shown)
                        go(Screen.Boxes)
                    }
                }
            }
            return
        }
        Page("Boxes", { go(Screen.Things) }) {
            Words("What's in the loft, without going up. Stick a label on each box: photograph it here and see inside.", 13, K.Soft)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("New box", main = true, icon = KueSettings.Icons.PLUS) { editing = Box() }
                if (Keeps.boxes.isNotEmpty()) Button("Read a label", icon = KueSettings.Icons.PHOTO) { scan.photo() }
            }
            if (Keeps.boxes.size > 1) Ui.Field("", query, "Which box: \"tent\", \"lights\"") { query = it }
            val found = Keeps.find(Keeps.boxes, query)
            for (b in found.sortedBy { it.name }) Column(Modifier.fillMaxWidth().clickable { go(Screen.BoxView(b.id)) }.padding(vertical = 10.dp)) {
                Words(b.name, 15, bold = true)
                Words(listOf(b.where, b.listed).filter { it.isNotBlank() }.joinToString(" · "), 12, K.Soft)
            }
            if (found.isEmpty() && query.isNotBlank()) Words("In none of them.", 15, K.Soft)
        }
    }

    @Composable
    private fun BoxForm(b: Box, done: () -> Unit) {
        var name by remember { mutableStateOf(b.name) }
        var where by remember { mutableStateOf(b.where) }
        var what by remember { mutableStateOf(b.what) }
        var saying by remember { mutableStateOf("") }
        Page(if (b.name.isEmpty()) "New box" else "Change the box", done, form = true) {
            Ui.Field("What to call it", name, "Christmas 1") { name = it }
            Ui.Field("Where it is", where, "Loft, left of the hatch") { where = it }
            Lines("What's in it, a line each", what, "Tree lights") { what = it }
            if (saying.isNotEmpty()) Words(saying, 15, K.Warn)
            Button("Keep", main = true) {
                if (name.isBlank()) saying = "Give it a name."
                else {
                    Keeps.put(b.copy(name = name.trim(), where = where.trim(), what = what.trim()))
                    done()
                }
            }
        }
    }

    // What runs out

    @Composable
    private fun RunsOut(go: (Screen) -> Unit) {
        val context = LocalContext.current
        var editing by remember { mutableStateOf<Renewal?>(null) }
        var holding by remember { mutableStateOf<String?>(null) }
        val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        val e = editing
        if (e != null) {
            RenewalForm(e) {
                editing = null
                if (it && !Reminders.allowed(context) && android.os.Build.VERSION.SDK_INT >= 33) notify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            return
        }
        Page("What runs out", { go(Screen.Things) }) {
            Words("Passports, licences, insurance, memberships. You are told about three months, a month and a week before.", 13, K.Soft)
            Button("Add one", main = true, icon = KueSettings.Icons.PLUS) { editing = Renewal() }
            val today = Things.today().toEpochDay()
            for (r in Keeps.renewals) {
                val left = (r.day - today).toInt()
                Column(Modifier.fillMaxWidth().clickable { holding = if (holding == r.id) null else r.id }.padding(vertical = 10.dp)) {
                    Words(r.name, 15, bold = true)
                    Words(Keeps.date(r.day) + " · " + Keeps.inWords(left), 13, if (left <= 90) K.Warn else K.Soft)
                    if (r.notes.isNotBlank()) Words(r.notes, 12, K.Soft)
                    if (holding == r.id)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Button("Change", main = true, icon = KueSettings.Icons.EDIT) { editing = r }
                            Button("Take it out", icon = KueSettings.Icons.BIN) { Keeps.drop(r) }
                        }
                }
            }
        }
    }

    @Composable
    private fun RenewalForm(r: Renewal, done: (Boolean) -> Unit) {
        val context = LocalContext.current
        var name by remember { mutableStateOf(r.name) }
        var day by remember { mutableStateOf(if (r.day == 0L) "" else LocalDate.ofEpochDay(r.day).let { "%02d/%02d/%d".format(it.dayOfMonth, it.monthValue, it.year) }) }
        var notes by remember { mutableStateOf(r.notes) }
        var saying by remember { mutableStateOf("") }
        val getter = rememberGetter { got ->
            Work.scope.launch {
                val words = got.pictures.map { Scan.words(context, it) }.joinToString("\n")
                val d = Keeps.runsOut(words, Things.today())
                got.brought.file.delete()
                if (d == null) Work.problem = "No date still to come was found on that. Type it in."
                else {
                    day = "%02d/%02d/%d".format(d.dayOfMonth, d.monthValue, d.year)
                    Work.told = "Read off it: " + Keeps.date(d.toEpochDay()) + ". Check it's right."
                }
            }
        }
        Page(if (r.name.isEmpty()) "What runs out" else "Change it", { done(false) }, form = true) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (n in listOf("Passport", "Driving licence", "Home insurance", "Membership")) Ui.Chip(n, name == n) { name = n } }
            Ui.Field("What it is", name, "Mum's passport") { name = it }
            Ui.Field("Runs out on", day, "24/11/2031") { day = it }
            Button("Read the date off it", icon = KueSettings.Icons.PHOTO) { getter.photo() }
            Words("A photo of a passport's bottom rows, or anything with the date on. It is read on this phone and not kept.", 12, K.Soft)
            Ui.Field("Notes", notes, "How to renew it") { notes = it }
            if (saying.isNotEmpty()) Words(saying, 15, K.Warn)
            Button("Keep", main = true) {
                val d = Reader.datesIn(day).firstOrNull()
                saying = if (name.isBlank()) "Say what it is." else if (d == null) "Type the day like 24/11/2031." else ""
                if (d != null && saying.isEmpty()) {
                    Keeps.put(r.copy(name = name.trim(), day = d.toEpochDay(), notes = notes.trim()))
                    Reminders.start(context)
                    done(true)
                }
            }
        }
    }

    // For someone you trust

    @Composable
    private fun Trusted(go: (Screen) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var word by remember { mutableStateOf(Keeps.word) }
        val lines = Keeps.trusted(word, Vault.places.map { p -> p.kind.title + ", " + p.label to Vault.sectionsIn(p.id).map { it.title } }, Library.of(Section.SEALED).size, Things.all.toList(), Keeps.boxes, Keeps.renewals)
        Page("For someone you trust", { go(Screen.Things) }) {
            Words("If something happened to you, could they find everything? This makes one paper that says where it all is. No password is on it. Make a new one now and then.", 13, K.Soft)
            Lines("In your own words", word, "The solicitor is Kelly's. Water stopcock is under the sink.") {
                word = it
                Keeps.say(it)
            }
            Button("Make the paper", main = true, icon = KueSettings.Icons.DOCUMENT) { scope.launch { paper(context, "Where everything is.pdf") { Keeps.pdf("Where everything is", Keeps.date(Things.today().toEpochDay()), lines, it) } } }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(K.Panel).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { for (l in lines) if (l.isBlank()) Spacer(Modifier.height(6.dp)) else Words(l.removePrefix("*"), 13, if (l.startsWith("*")) K.Ink else K.Soft, bold = l.startsWith("*")) }
        }
    }

    /** Who has it, under a thing's details. */
    @Composable
    fun Lent(t: Thing) {
        var asking by remember(t.id) { mutableStateOf(false) }
        var who by remember(t.id) { mutableStateOf("") }
        if (t.lent.isNotBlank())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words("Lent to " + t.lent + (t.lentDay?.let { ", " + Keeps.date(it) } ?: ""), 15, K.Warn, bold = true, modifier = Modifier.weight(1f))
                Button("It's back", main = true, icon = KueSettings.Icons.TICK) { Things.keep(t.copy(lent = "", lentDay = null)) }
            }
        else if (!asking) Button("Lend it to someone", icon = KueSettings.Icons.PERSON) { asking = true }
        else {
            Ui.Field("Who has it?", who, "Next door") { who = it }
            Button("Keep", main = true) {
                if (who.isNotBlank()) Things.keep(t.copy(lent = who.trim(), lentDay = Things.today().toEpochDay()))
                asking = false
            }
        }
    }

    // Another cloud

    @Composable
    private fun CloudForm(s: Screen.CloudForm, go: (Screen) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var at by remember { mutableStateOf(s.again?.host.orEmpty()) }
        var user by remember { mutableStateOf(s.again?.user.orEmpty()) }
        var password by remember { mutableStateOf("") }
        var saying by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        Page("Another cloud", { go(if (s.again != null) Screen.Places else Screen.AddPlace(s.forSection)) }, form = true) {
            Words("Nextcloud, ownCloud, Koofr, pCloud, a network drive's own cloud, or any that gives a WebDAV address. It works away from home too.", 13, K.Soft)
            Ui.Field("Its address", at, "cloud.example.org") { at = it }
            Ui.Field("Your name there", user, "anna") { user = it }
            Ui.Field("App password", password, "", secret = true) { password = it }
            Words("Many clouds have you make an app password in their own settings, under security, so your main one is never used here. It stays on this phone, locked by the phone itself.", 12, K.Soft)
            if (saying.isNotEmpty()) Words(saying, 15, K.Warn)
            Button(if (busy) "Trying…" else "Connect", main = true) {
                if (busy) return@Button
                busy = true
                saying = ""
                scope.launch {
                    val (place, said) = Work.connectCloud(context, at, user, password)
                    busy = false
                    if (place == null) saying = said
                    else {
                        s.forSection?.let { Vault.setHome(it, place.id) }
                        Work.told = place.label + " connected." + (s.forSection?.let { " " + it.title + " lives there now." } ?: "")
                        go(if (s.forSection != null) Screen.Hub else Screen.Places)
                    }
                }
            }
        }
    }
}
