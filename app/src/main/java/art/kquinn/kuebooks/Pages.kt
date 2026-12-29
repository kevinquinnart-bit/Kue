// v2026.12.29
package art.kquinn.kuebooks

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuebooks.KueMotion.glides
import art.kquinn.kuebooks.KueSettings.field
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The covers shown last, so that one coming back into view is there at once. */
private val covers = LruCache<String, Bitmap>(48)

/** A book's cover: the one kept from inside it, else a drawn book with its kind. */
@Composable
internal fun Cover(b: Book, width: Dp) {
    val key = b.id + " " + Shelf.covers
    val pic by
        produceState(covers.get(key), key) {
            if (covers.get(key) == null)
                withContext(Dispatchers.IO) {
                        Shelf.coverFile(b.id).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
                    }
                    ?.let { covers.put(key, it) }
            value = covers.get(key)
        }
    val shape = RoundedCornerShape(6.dp)
    val p = pic
    if (p != null)
        Image(
            p.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width, width * 1.45f).clip(shape),
        )
    else
        Box(Modifier.size(width, width * 1.45f).clip(shape).background(K.Raised), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                KueSettings.Icon(BookIcons.BOOK, width * 0.42f, K.Soft, 1.8f)
                if (width >= 50.dp) Words(Rules.kindWords(b.kind), 12, K.Soft, centre = true)
            }
        }
}

/** The front page: carry on reading, then every book. */
object ShelfPage {
    private val shows = listOf("All", "Reading", "Ebooks", "PDFs", "Comics", "Finished")

    @Composable
    fun Show(onSettings: () -> Unit, onAdd: () -> Unit, onOpen: (String) -> Unit) {
        val look = K.look
        var show by rememberSaveable { mutableStateOf(0) }
        var search by rememberSaveable { mutableStateOf("") }
        var held by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) { Shelf.tidyUp() }
            Shelf.lookInDrive()
        }
        val places = Shelf.places
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            // A newer KueBooks: under the title, as KueSounds shows it.
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            if (Shelf.books.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    KueSettings.Icon(BookIcons.BOOK, 72.dp, K.KueBlue, 1.6f)
                    Spacer(Modifier.height(16.dp))
                    Words(if (Shelf.doing.isNotEmpty()) Shelf.doing else "No books yet", 20, bold = true, centre = true)
                    Spacer(Modifier.height(8.dp))
                    Words("Ebooks, PDFs and comics from this phone or your Google Drive.", 15, K.Soft, centre = true)
                    Spacer(Modifier.height(20.dp))
                    Button("Add books", main = true, icon = KueSettings.Icons.PLUS, onClick = onAdd)
                }
                return@Column
            }
            val reading =
                Rules.order(Shelf.books, places).firstOrNull {
                    val p = places[it.id]
                    p != null && p.at > 0 && !p.done
                }
            val all = Rules.order(Shelf.books, places)
            val list =
                Rules.find(all, search).filter { b ->
                    val p = places[b.id]
                    when (show) {
                        1 -> p != null && p.at > 0 && !p.done
                        2 -> b.kind == "epub" || b.kind == "txt"
                        3 -> b.kind == "pdf"
                        4 -> b.kind == "cbz"
                        5 -> p?.done == true
                        else -> true
                    }
                }
            LazyColumn(Modifier.fillMaxSize()) {
                if (reading != null && search.isEmpty())
                    item("carry") {
                        val p = Shelf.place(reading.id)
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClickLabel = "Carry on reading " + reading.title,
                                    onClick = {
                                        Motion.tap(Motion.carry(reading.id))
                                        onOpen(reading.id)
                                    },
                                )
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(with(Motion) { Modifier.standing(carry(reading.id)) }) { Cover(reading, 66.dp) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Words("Carry on reading", 13, K.Accent, bold = true)
                                Words(reading.title, 17, bold = true)
                                if (reading.author.isNotBlank()) Words(reading.author, 13, K.Soft)
                                ReaderUi.Progress(Rules.progress(reading.kind, p), Modifier.padding(top = 4.dp))
                                Words(Rules.progressWords(reading.kind, p), 12, K.Soft)
                            }
                        }
                    }
                item("tools") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button("Add books", icon = KueSettings.Icons.PLUS, onClick = onAdd)
                            Spacer(Modifier.weight(1f))
                            Words(
                                if (Shelf.doing.isNotEmpty()) Shelf.doing
                                else Shelf.books.size.let { if (it == 1) "1 book" else "$it books" },
                                13,
                                K.Soft,
                            )
                        }
                        if (Shelf.books.size > 8) SearchField(search) { search = it }
                        FlowRow(
                            Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for ((i, s) in shows.withIndex()) KueSettings.SubChip(s, show == i, look) { show = i }
                        }
                    }
                }
                if (list.isEmpty())
                    item("none") {
                        Words(
                            if (search.isNotEmpty()) "No book matches." else "None here.",
                            15,
                            K.Soft,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                items(list, key = { it.id }) { b ->
                    Box(glides()) {
                        BookRow(
                            b,
                            places[b.id] ?: Place(),
                            held == b.id,
                            onOpen = {
                                Motion.tap(Motion.row(b.id))
                                onOpen(b.id)
                            },
                            onHold = { held = if (held == b.id) "" else b.id },
                        )
                    }
                }
                item("end") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    @Composable
    private fun SearchField(value: String, onChange: (String) -> Unit) {
        Row(
            Modifier.padding(top = 6.dp).field(K.look, KueSettings.FIELD_ROW),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Words("Find a book", 15, K.Soft.copy(alpha = 0.6f))
                BasicTextField(
                    value,
                    onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (value.isNotEmpty()) KueSettings.Clear(K.look) { onChange("") }
        }
    }

    @Composable
    private fun BookRow(b: Book, p: Place, open: Boolean, onOpen: () -> Unit, onHold: () -> Unit) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 76.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                        onClickLabel = "Read " + b.title,
                        onLongClickLabel = "More for " + b.title,
                        onClick = onOpen,
                        onLongClick = onHold,
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(with(Motion) { Modifier.standing(row(b.id)) }) { Cover(b, 42.dp) }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Words(b.title, 15, bold = true)
                    if (b.author.isNotBlank()) Words(b.author, 13, K.Soft)
                    Words(
                        Rules.kindWords(b.kind) +
                            " · " +
                            Rules.progressWords(b.kind, p) +
                            " · " +
                            (if (b.account.isNotEmpty()) b.account.substringBefore('@') else "on this phone"),
                        12,
                        if (p.at > 0 && !p.done) K.KueBlue else K.Soft,
                    )
                }
                KueSettings.Icon(KueSettings.Icons.MORE, 20.dp, K.Soft)
            }
            // Held: what can be done with it, in place (no pop-up).
            if (open)
                Row(
                    Modifier.fillMaxWidth()
                        .padding(start = 70.dp, end = 12.dp, bottom = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (p.done || p.at > 0)
                        Button("Start again") {
                            Shelf.keep(b.id, Place(parts = p.parts))
                            onHold()
                        }
                    if (!p.done)
                        Button("Mark finished") {
                            Shelf.keep(b.id, p.copy(done = true, at = System.currentTimeMillis()))
                            onHold()
                        }
                    Button("Remove", icon = KueSettings.Icons.BIN) {
                        Shelf.remove(b.id)
                        Shelf.told =
                            b.title + " taken off. " + (if (b.account.isNotEmpty()) "It's still in your Drive." else "")
                    }
                }
        }
    }
}

/** Where books come from: this phone (files or whole folders) and Google accounts. */
object AddPage {
    @Composable
    fun Show(onBack: () -> Unit, onOpened: (String) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        var said by remember { mutableStateOf("") }
        @Suppress("UNUSED_VARIABLE") val tick = Google.changes
        var folders by remember { mutableStateOf(Shelf.folders()) }

        val pickFiles =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                if (uris.isEmpty()) return@rememberLauncherForActivityResult
                scope.launch {
                    said = "Adding"
                    val ids = Shelf.addFiles(uris)
                    said = ""
                    Shelf.told =
                        when (ids.size) {
                            0 -> "Nothing KueBooks reads was picked."
                            1 -> "1 book added."
                            else -> "${ids.size} books added."
                        }
                    if (ids.size == 1) onOpened(ids.first()) else onBack()
                }
            }
        val pickFolder =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
                if (tree == null) return@rememberLauncherForActivityResult
                Shelf.addFolder(tree)
                folders = Shelf.folders()
                scope.launch {
                    said = "Looking in the folder"
                    val found = withContext(Dispatchers.IO) { Shelf.scanFolder(tree.toString()) }
                    val new = Shelf.add(found)
                    said = ""
                    Shelf.told =
                        if (found.isEmpty()) "No ebooks, PDFs or comics in that folder."
                        else
                            (if (new == 1) "1 book" else "$new books") +
                                " added. New ones there are found each time KueBooks opens."
                }
            }
        val afterGoogle: suspend (String) -> Unit = { token ->
            val who = runCatching {
                Google.added(token)
            }
                .getOrElse {
                    said = "Couldn't read which account that is."
                    ""
                }
            if (who.isNotEmpty()) {
                said = "Looking in $who"
                Shelf.lookInDrive(force = true)
                said = ""
            }
        }
        val google =
            rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                when (val s = Google.finish(context, r.data)) {
                    is Google.Start.Ready -> scope.launch { afterGoogle(s.token) }
                    is Google.Start.Failed -> said = s.message
                    else -> {}
                }
            }
        fun signIn(account: String) {
            scope.launch {
                said = ""
                when (val s = Google.start(context, account)) {
                    is Google.Start.Ready -> afterGoogle(s.token)
                    is Google.Start.ShowGoogle ->
                        google.launch(IntentSenderRequest.Builder(s.intent.intentSender).build())
                    is Google.Start.Failed -> said = s.message
                }
            }
        }

        Column(Modifier.fillMaxSize()) {
            Title("Add books", onBack)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (said.isNotEmpty())
                    Words(
                        said,
                        15,
                        if (said.startsWith("Google") || said.startsWith("Couldn't") || said.startsWith("Sign"))
                            K.Accent
                        else K.Soft,
                    )

                KueSettings.GroupLabel("This phone", look, Modifier.padding(top = 6.dp))
                Button("Pick books", main = true, icon = KueSettings.Icons.PHONE) {
                    pickFiles.launch(
                        arrayOf(
                            "application/epub+zip",
                            "application/pdf",
                            "application/vnd.comicbook+zip",
                            "application/x-cbz",
                            "application/zip",
                            "text/plain",
                            "application/octet-stream",
                        )
                    )
                }
                Button("A whole folder", icon = BookIcons.FOLDER) { pickFolder.launch(null) }
                for (f in folders) Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(BookIcons.FOLDER, 18.dp, K.KueBlue)
                    Spacer(Modifier.width(10.dp))
                    Words(Shelf.folderName(f), 15, modifier = Modifier.weight(1f))
                    KueSettings.CloseButton(look, "Stop using this folder", 40.dp) {
                        Shelf.removeFolder(f)
                        folders = Shelf.folders()
                    }
                }

                KueSettings.GroupLabel("Google Drive", look, Modifier.padding(top = 14.dp))
                for (a in Google.accounts()) Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(BookIcons.CLOUD, 18.dp, K.KueBlue)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Words(a, 15)
                        val n = Shelf.books.count { it.account == a }
                        Words(if (n == 1) "1 book" else "$n books", 12, K.Soft)
                    }
                    IconButton(BookIcons.REFRESH, "Sign in again and look again") { signIn(a) }
                    KueSettings.CloseButton(look, "Stop using $a", 40.dp) { Google.remove(a) }
                }
                Button("Add a Google account", main = Google.accounts().isEmpty(), icon = KueSettings.Icons.PLUS) {
                    signIn("")
                }
                Words(
                    "Ebooks and comics anywhere in the Drive. PDFs and text in folders named for books, or anywhere in an account named for books. Nothing in the Drive is changed.",
                    13,
                    K.Soft,
                )

                KueSettings.GroupLabel("Audiobooks", look, Modifier.padding(top = 14.dp))
                Words("Audiobooks play in KueSounds.", 13, K.Soft)
            }
        }
    }
}
