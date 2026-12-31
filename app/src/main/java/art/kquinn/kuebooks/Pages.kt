// v2026.12.31.6
package art.kquinn.kuebooks

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import art.kquinn.kuebooks.KueMotion.glides
import art.kquinn.kuebooks.KueSettings.field
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The covers shown last, so that one coming back into view is there at once. */
private val covers = LruCache<String, Bitmap>(48)

/** Books known to have no picture, whose cover is drawn from the first. */
private val drawn = HashSet<String>()

/** A book's cover: its picture, else one drawn with its name. [large] for one that fills the screen. */
@Composable
internal fun Cover(b: Book, width: Dp, large: Boolean = false) {
    val key = b.id + " " + Shelf.coverOf(b.id)
    var none by remember(key) { mutableStateOf(key in drawn) }
    val pic by
        produceState(covers.get(key), key) {
            if (covers.get(key) == null || large) {
                val read =
                    withContext(Dispatchers.IO) {
                        Shelf.coverFile(b.id).takeIf { it.exists() }?.let { picture(it, if (large) 1 else 2) }
                    }
                if (read != null && !large) covers.put(key, read)
                if (read == null) {
                    drawn += key
                    none = true
                    Covers.want(b.id)
                }
                value = read
            } else value = covers.get(key)
        }
    // Drawn several times its size when it fills the screen, corners and all.
    val shape = RoundedCornerShape(if (large) 2.dp else 6.dp)
    val p = pic
    if (p != null)
        Image(
            p.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width, width * Shelf.COVER_TALL).clip(shape),
        )
    else if (none) DrawnCover(b, width, Modifier.clip(shape))
    else Box(Modifier.size(width, width * Shelf.COVER_TALL).clip(shape).background(K.Raised))
}

/** The cover in [file], at one [part]th of the size it is kept in, or whole when it is small already. */
private fun picture(file: File, part: Int): Bitmap? {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, size)
    return BitmapFactory.decodeFile(
        file.path,
        BitmapFactory.Options().apply { inSampleSize = if (size.outWidth >= Shelf.COVER_WIDE) part else 1 },
    )
}

/** Cloth for the covers that are drawn, dark enough for pale letters. */
private val cloths =
    listOf(0xFF7A2E2E, 0xFF1F4E5F, 0xFF3B5D3A, 0xFF5B3A6B, 0xFF8A5A22, 0xFF2F3F73, 0xFF6B4238, 0xFF245C54).map {
        Color(it)
    }

/** A plain cloth cover with the book's name and author on it, everything in proportion to its [width]. */
@Composable
private fun DrawnCover(b: Book, width: Dp, modifier: Modifier) {
    val cloth = cloths[b.id.hashCode().mod(cloths.size)]
    val letters = Color(0xFFF4E9D2)
    val room = width * 0.72f
    // The longest word fits on a line, and the whole name in the middle of the cover.
    val longest = b.title.split(' ', '-').maxOf { it.length }.coerceAtLeast(1)
    var size = minOf(width * 0.13f, room / (longest * WIDEST_LETTER))
    while (
        size > width * 0.055f && b.title.length * LETTER_WIDE * (size / room) * (size * 1.25f / width) > 0.62f
    ) size *= 0.92f
    val sp = with(LocalDensity.current) { { d: Dp -> d.toSp() } }
    Box(
        modifier
            .size(width, width * Shelf.COVER_TALL)
            .background(cloth)
            .drawBehind {
                // The spine's groove, and a line round the name.
                drawRect(Color.Black.copy(alpha = 0.22f), size = Size(this.size.width * 0.045f, this.size.height))
                drawRect(
                    Color.White.copy(alpha = 0.12f),
                    Offset(this.size.width * 0.045f, 0f),
                    Size(this.size.width * 0.012f, this.size.height),
                )
                val by = this.size.width * 0.09f
                drawRect(
                    letters.copy(alpha = 0.55f),
                    Offset(by * 1.3f, by),
                    Size(this.size.width - by * 2.3f, this.size.height - by * 2),
                    style = Stroke(this.size.width * 0.009f),
                )
            }
            .padding(start = width * 0.16f, end = width * 0.12f, top = width * 0.2f, bottom = width * 0.14f)
            .clearAndSetSemantics {}
    ) {
        Text(
            b.title,
            Modifier.fillMaxWidth(),
            color = letters,
            fontSize = sp(size),
            lineHeight = sp(size * 1.25f),
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Clip,
        )
        Text(
            b.author.ifBlank { Rules.kindWords(b.kind) },
            Modifier.fillMaxWidth().align(Alignment.BottomCenter),
            color = letters.copy(alpha = 0.85f),
            fontSize = sp(width * 0.07f),
            lineHeight = sp(width * 0.085f),
            fontFamily = FontFamily.Serif,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How wide a letter is, on average, for its height. */
private const val LETTER_WIDE = 0.56f

/** The same in a single word, which may be made of wide ones. */
private const val WIDEST_LETTER = 0.64f

/** The front page: carry on reading, then every book. */
object ShelfPage {
    private val shows = listOf("All", "Reading", "Ebooks", "Kindle", "Audiobooks", "PDFs", "Comics", "Finished")

    @Composable
    fun Show(
        onSettings: () -> Unit,
        onAdd: () -> Unit,
        onFree: () -> Unit,
        onOpen: (String) -> Unit,
        onWords: () -> Unit = {},
    ) {
        val look = K.look
        val context = LocalContext.current
        var show by rememberSaveable { mutableStateOf(shows.first()) }
        var search by rememberSaveable { mutableStateOf("") }
        var more by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) { Shelf.tidyUp() }
            Shelf.lookInDrive()
        }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(Shelf.books.size, Shelf.lookUp) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { Covers.fill() }
        }
        // Each time the shelf is come back to, as from having listened to one.
        LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { Audiobooks.follow() } }
        val listened = Audiobooks.books
        val books = Shelf.books + listened
        val places = Shelf.places + Audiobooks.places
        Column(Modifier.fillMaxSize()) {
            TopBar(onHome = {}, onSettings = onSettings)
            // A newer KueBooks: under the title, as KueSounds shows it.
            UpdateOffer(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
            if (books.isEmpty()) {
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
                    Button("Free books", icon = BookIcons.BOOK, onClick = onFree)
                }
                return@Column
            }
            val reading =
                Rules.order(books, places).firstOrNull {
                    val p = places[it.id]
                    p != null && p.at > 0 && !p.done
                }
            val all = ShelfWays.sorted(books, places, ShelfWays.sort)
            val kept = ShelfWays.collections
            // A collection that has since gone shows them all.
            if (show.startsWith(COLLECTION) && show.removePrefix(COLLECTION) !in kept) show = shows.first()
            val list =
                Rules.find(all, search).filter { b ->
                    val p = places[b.id]
                    when (show) {
                        "Reading" -> p != null && p.at > 0 && !p.done
                        "Ebooks" -> b.kind in OtherBooks.kinds || b.kind == "epub" || b.kind == Amazon.Shop.KINDLE.kind
                        "Kindle" -> b.kind == Amazon.Shop.KINDLE.kind
                        "Audiobooks" -> b.kind == Audiobooks.KIND || b.kind == Amazon.Shop.AUDIBLE.kind
                        "PDFs" -> b.kind == "pdf"
                        "Comics" -> b.kind == "cbz" || b.kind == "cbr"
                        "Finished" -> p?.done == true
                        in shows -> true
                        else -> b.id in kept[show.removePrefix(COLLECTION)].orEmpty()
                    }
                }
            // A book opens here, with its cover coming near; an audiobook in KueSounds; one from Amazon in its own app.
            val open = { b: Book, tapped: String ->
                when {
                    b.kind == Audiobooks.KIND -> Audiobooks.listen(context, b.id)
                    Amazon.shopOf(b.kind) != null -> Amazon.open(context, b)
                    else -> {
                        Motion.tap(tapped)
                        onOpen(b.id)
                    }
                }
            }
            val kindle = books.any { it.kind == Amazon.Shop.KINDLE.kind }
            val audible = books.any { it.kind == Amazon.Shop.AUDIBLE.kind }
            // Three covers across on a phone, more where there is more room.
            val across = (LocalConfiguration.current.screenWidthDp / 124).coerceIn(2, 8)
            LazyColumn(Modifier.fillMaxSize()) {
                if (reading != null && search.isEmpty())
                    item("carry") {
                        val p = places[reading.id] ?: Place()
                        val shop = Amazon.shopOf(reading.kind)
                        val carryOn =
                            if (reading.kind == Audiobooks.KIND || shop?.listened == true) "Carry on listening"
                            else "Carry on reading"
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    onClickLabel = carryOn + " " + reading.title,
                                    onClick = { open(reading, Motion.carry(reading.id)) },
                                )
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(with(Motion) { Modifier.standing(carry(reading.id)) }) { Cover(reading, 66.dp) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Words(carryOn, 13, K.Accent, bold = true)
                                Words(reading.title, 17, bold = true)
                                if (reading.author.isNotBlank()) Words(reading.author, 13, K.Soft)
                                if (shop != null) Words("In " + shop.title, 12, K.Soft)
                                else {
                                    ReaderUi.Progress(Rules.progress(reading.kind, p), Modifier.padding(top = 4.dp))
                                    Words(Rules.progressWords(reading.kind, p), 12, K.Soft)
                                    val plan = FinishBy.changes.let {
                                        FinishBy.words(context, reading, p, java.time.LocalDate.now().toEpochDay())
                                    }
                                    if (plan.isNotEmpty()) Words(plan, 12, K.Accent)
                                }
                            }
                        }
                    }
                item("time") { ReadingTime.Line(Shelf.places) }
                item("words") { KnowPages.WordsLine(onWords) }
                item("tools") {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button("Add books", icon = KueSettings.Icons.PLUS, onClick = onAdd)
                            Spacer(Modifier.weight(1f))
                            Words(
                                if (Shelf.doing.isNotEmpty()) Shelf.doing else counted(Shelf.books.size, listened.size),
                                13,
                                K.Soft,
                            )
                        }
                        if (books.size > 8) SearchField(search) { search = it }
                        FlowRow(
                            Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (s in shows) if (
                                (s != "Audiobooks" || listened.isNotEmpty() || audible) && (s != "Kindle" || kindle)
                            )
                                KueSettings.SubChip(s, show == s, look) { show = s }
                            for (name in kept.keys) KueSettings.SubChip(name, show == COLLECTION + name, look) {
                                show = COLLECTION + name
                            }
                        }
                        if (books.size > 1) ShelfWays.Line()
                        if (show.startsWith(COLLECTION)) {
                            val name = show.removePrefix(COLLECTION)
                            Button("Remove the collection " + name, icon = KueSettings.Icons.BIN) {
                                ShelfWays.drop(context, name)
                                Shelf.told = "Its books are still on the shelf."
                            }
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
                val onMore = { b: Book -> more = if (more == b.id) "" else b.id }
                if (ShelfWays.grid)
                    items(list.chunked(across), key = { "covers " + it.first().id }) { row ->
                        Column(glides()) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                                for (b in row) BookCover(
                                    b,
                                    places[b.id] ?: Place(),
                                    Modifier.weight(1f),
                                    onOpen = { open(b, Motion.row(b.id)) },
                                    onMore = { onMore(b) },
                                )
                                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                            row.firstOrNull { it.id == more }
                                ?.let {
                                    More(it, places[it.id] ?: Place(), Modifier.padding(horizontal = 16.dp)) {
                                        more = ""
                                    }
                                }
                        }
                    }
                else
                    items(list, key = { it.id }) { b ->
                        Column(glides()) {
                            BookRow(
                                b,
                                places[b.id] ?: Place(),
                                onOpen = { open(b, Motion.row(b.id)) },
                                onMore = { onMore(b) },
                            )
                            if (more == b.id)
                                More(b, places[b.id] ?: Place(), Modifier.padding(start = 72.dp, end = 12.dp)) {
                                    more = ""
                                }
                        }
                    }
                item("end") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    /** "12 books · 3 audiobooks". */
    private fun counted(books: Int, audiobooks: Int): String =
        listOfNotNull(
                if (books == 1) "1 book" else "$books books",
                if (audiobooks == 0) null else if (audiobooks == 1) "1 audiobook" else "$audiobooks audiobooks",
            )
            .drop(if (books == 0 && audiobooks > 0) 1 else 0)
            .joinToString(" · ")

    /** A box to look for a book in, with [hint] in it until something is typed. */
    @Composable
    internal fun SearchField(value: String, hint: String = "Find a book", onChange: (String) -> Unit) {
        KueUpdate.Typing(value)
        Row(
            Modifier.padding(top = 6.dp).field(K.look, KueSettings.FIELD_ROW),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Words(hint, 15, K.Soft.copy(alpha = 0.6f))
                BasicTextField(
                    value,
                    onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = hint },
                )
            }
            if (value.isNotEmpty()) KueSettings.Clear(K.look) { onChange("") }
        }
    }

    @Composable
    private fun BookRow(b: Book, p: Place, onOpen: () -> Unit, onMore: () -> Unit) {
        val listened = b.kind == Audiobooks.KIND
        val shop = Amazon.shopOf(b.kind)
        // Heard, not read: here or in Audible.
        val heard = listened || shop?.listened == true
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 76.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        onClickLabel =
                            (if (heard) "Listen to " else "Read ") +
                                b.title +
                                shop?.let { " in " + it.title }.orEmpty(),
                        onClick = onOpen,
                    )
                    .padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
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
                            when {
                                listened -> "KueSounds"
                                shop != null -> shop.title
                                b.account.isNotEmpty() -> b.account.substringBefore('@')
                                else -> "on this phone"
                            },
                        12,
                        if (p.at > 0 && !p.done) K.KueBlue else K.Soft,
                    )
                }
                if (heard) {
                    Spacer(Modifier.width(10.dp))
                    KueSettings.Icon(BookIcons.HEADPHONES, 18.dp, K.Accent)
                    Spacer(Modifier.width(6.dp))
                    Words("Listen", 15, K.Accent, bold = true)
                }
                if (shop != null && !heard) {
                    Spacer(Modifier.width(10.dp))
                    KueSettings.Icon(KueSettings.Icons.OPEN, 18.dp, K.Accent)
                }
                IconButton(KueSettings.Icons.MORE, "More for " + b.title, onClick = onMore)
            }
        }
    }

    /** A book as its cover, its name under it. Held, what else can be done with it is shown. */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun BookCover(b: Book, p: Place, modifier: Modifier, onOpen: () -> Unit, onMore: () -> Unit) {
        val heard = b.kind == Audiobooks.KIND || Amazon.shopOf(b.kind)?.listened == true
        BoxWithConstraints(
            modifier
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(
                    onClickLabel = if (heard) "Listen" else "Read",
                    onLongClickLabel = "More",
                    onLongClick = onMore,
                    onClick = onOpen,
                )
                .padding(6.dp)
        ) {
            val wide = maxWidth
            Column {
                Box {
                    Box(with(Motion) { Modifier.standing(row(b.id)) }) { Cover(b, wide) }
                    if (heard)
                        Box(
                            Modifier.align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .clip(CircleShape)
                                .background(K.Page)
                                .padding(6.dp)
                        ) {
                            KueSettings.Icon(BookIcons.HEADPHONES, 14.dp, K.Accent)
                        }
                }
                // As tall under every cover, so that those in a row stay in line.
                Column(Modifier.height(NAMED).padding(top = 4.dp)) {
                    if (p.at > 0 && !p.done && Amazon.shopOf(b.kind) == null)
                        ReaderUi.Progress(Rules.progress(b.kind, p), Modifier.padding(vertical = 2.dp))
                    Text(
                        b.title,
                        color = K.Ink,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontFamily = K.Poppins,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (p.done) "Finished" else b.author,
                        color = K.Soft,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontFamily = K.Poppins,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    /** What else can be done with a book, in its place (no pop-up). */
    @Composable
    private fun More(b: Book, p: Place, modifier: Modifier, onDone: () -> Unit) {
        val listened = b.kind == Audiobooks.KIND
        val shop = Amazon.shopOf(b.kind)
        var gather by remember(b.id) { mutableStateOf(false) }
        var by by remember(b.id) { mutableStateOf(false) }
        Column(modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            // Under its cover it isn't plain which of them is meant.
            if (ShelfWays.grid) Words(b.title, 13, K.Soft)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                if (!listened && (p.done || p.at > 0))
                    Button(if (shop != null) "Mark as new" else "Start again") {
                        Shelf.keep(b.id, Place(parts = p.parts))
                        onDone()
                    }
                if (!listened && !p.done)
                    Button("Mark finished") {
                        Shelf.keep(b.id, p.copy(done = true, at = System.currentTimeMillis()))
                        onDone()
                    }
                Button("Collections", icon = BookIcons.FOLDER) { gather = !gather }
                if (!listened && shop == null && !p.done)
                    Button("Finish by a day", icon = KueSettings.Icons.CALENDAR) { by = !by }
                Button("Remove", icon = KueSettings.Icons.BIN) {
                    if (listened) Audiobooks.remove(b.id) else Shelf.remove(b.id)
                    val still =
                        if (listened) "It's still in KueSounds."
                        else if (shop != null) "It's still in " + shop.title + "."
                        else if (b.account.isNotEmpty()) "It's still in your Drive." else ""
                    Shelf.told = b.title + " taken off. " + still
                }
            }
            if (gather) ShelfWays.Collections(b.id)
            if (by) KnowPages.FinishChoices(b) { by = false }
        }
    }

    /** Goes before a collection's name where the shelf's own parts are told apart by theirs. */
    private const val COLLECTION = "collection:"

    /** The room for a book's name under its cover. */
    private val NAMED = 58.dp
}

/** Where books come from: this phone (files or whole folders) and Google accounts. */
object AddPage {
    @Composable
    fun Show(onBack: () -> Unit, onFree: () -> Unit, onOpened: (String) -> Unit, onLibraries: () -> Unit = {}) {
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
                    val (found, left) = withContext(Dispatchers.IO) { Shelf.scanFolder(tree.toString()) }
                    val new = Shelf.add(found)
                    Shelf.lookInDrive(force = true)
                    said = ""
                    Shelf.told =
                        if (found.isEmpty() && left.isNotEmpty())
                            "Nothing there was taken for a book. See the files left off."
                        else if (found.isEmpty()) "No books in that folder."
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

        val shared = Amazon.shared
        val scroll = rememberScrollState()
        LaunchedEffect(shared) { if (shared != null) scroll.scrollTo(0) }
        Column(Modifier.fillMaxSize()) {
            Title("Add books", onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(bottom = 24.dp),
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

                // One just shared from Kindle or Audible comes first.
                if (shared != null) FromAmazon(shared, onBack)

                KueSettings.GroupLabel("This phone", look, Modifier.padding(top = if (shared == null) 6.dp else 14.dp))
                Button("Pick books", main = true, icon = KueSettings.Icons.PHONE) {
                    pickFiles.launch(
                        arrayOf(
                            "application/epub+zip",
                            "application/pdf",
                            "application/vnd.comicbook+zip",
                            "application/x-cbz",
                            "application/vnd.comicbook-rar",
                            "application/x-cbr",
                            "application/x-cb7",
                            "application/rar",
                            "application/vnd.rar",
                            "application/x-rar-compressed",
                            "application/x-mobipocket-ebook",
                            "application/vnd.amazon.ebook",
                            "application/vnd.amazon.mobi8-ebook",
                            "application/x-fictionbook+xml",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "text/html",
                            "text/markdown",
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

                Words(
                    "From a whole folder: ebooks and comics, and PDFs and text files that look like books. Pick books takes any.",
                    13,
                    K.Soft,
                )

                KueSettings.GroupLabel("Free books", look, Modifier.padding(top = 14.dp))
                Button("Find free books", icon = BookIcons.BOOK, onClick = onFree)
                Words("Classics out of copyright, from Project Gutenberg.", 13, K.Soft)

                KueSettings.GroupLabel("Libraries", look, Modifier.padding(top = 14.dp))
                Button("Your own library, or another", icon = BookIcons.CLOUD, onClick = onLibraries)
                Words("Calibre at home, Kavita, Komga, or any with an OPDS address.", 13, K.Soft)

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
                    "Ebooks and comics anywhere in the Drive. PDFs and text files when they are in a folder named for books, or in one of their own. Nothing in the Drive is changed.",
                    13,
                    K.Soft,
                )

                LeftOff()

                if (shared == null) FromAmazon(null, onBack)

                KueSettings.GroupLabel("Audiobooks", look, Modifier.padding(top = 14.dp))
                Words(Audiobooks.words(), 13, K.Soft)
            }
        }
        DisposableEffect(Unit) { onDispose { Amazon.shared = null } }
    }

    /** The PDFs and texts that weren't taken for books, each to be put on the shelf by hand. */
    @Composable
    private fun LeftOff() {
        val files = Shelf.leftOff.values.flatten()
        if (files.isEmpty()) return
        var open by rememberSaveable { mutableStateOf(false) }
        val look = K.look
        KueSettings.Section(
            if (files.size == 1) "1 file left off" else "${files.size} files left off",
            open,
            look,
            { open = !open },
        ) {
            Words("Not taken for books. Any of them can be put on the shelf.", 13, K.Soft)
            for (b in files) Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Words(b.title, 15)
                    Words(
                        Rules.kindWords(b.kind) + " · " + b.account.substringBefore('@').ifEmpty { "on this phone" },
                        12,
                        K.Soft,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Button("Put on shelf", main = true) {
                    Shelf.putOn(b)
                    Shelf.told = b.title + " is on the shelf."
                }
            }
        }
    }

    /**
     * A Kindle or Audible book put on the shelf by its name: typed in, or as its app [shared] it, to look over first.
     */
    @Composable
    private fun FromAmazon(shared: Amazon.Told?, onBack: () -> Unit) {
        val look = K.look
        val context = LocalContext.current
        val here = Amazon.Shop.entries.filter { Amazon.here(context, it) }
        // Whose book is being added; null until one is asked for.
        var typing by rememberSaveable(shared) { mutableStateOf(shared?.shop) }
        var title by rememberSaveable(shared) { mutableStateOf(shared?.title.orEmpty()) }
        var author by rememberSaveable(shared) { mutableStateOf(shared?.author.orEmpty()) }
        val first = remember { FocusRequester() }
        val add = {
            val shop = typing
            if (shop != null && title.isNotBlank()) {
                Shelf.told = Amazon.add(title, author, shared?.link.orEmpty(), shop)
                // One that was shared is shown on the shelf; after one typed in, the next can be typed straight away.
                if (shared != null) onBack()
                else {
                    title = ""
                    author = ""
                    first.requestFocus()
                }
            }
        }
        KueSettings.GroupLabel(
            "Kindle and Audible",
            look,
            Modifier.padding(top = if (shared == null) 14.dp else 6.dp),
        )
        if (here.isEmpty() && shared == null) {
            Words("With the Kindle or Audible app on this phone, its books can be on this shelf too.", 13, K.Soft)
            return
        }
        if (typing != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in Amazon.Shop.entries) KueSettings.SubChip(s.title, typing == s, look) { typing = s }
            }
            Typed(title, "Title", ImeAction.Next, Modifier.focusRequester(first)) { title = it }
            Typed(author, "Author", ImeAction.Done, onDone = add) { author = it }
            Button("Add to the shelf", main = true, icon = KueSettings.Icons.PLUS, onClick = add)
            LaunchedEffect(Unit) { if (title.isEmpty()) first.requestFocus() }
        } else
            for (s in here) Button(
                if (s.listened) "Add an Audible book" else "Add a Kindle book",
                icon = if (s.listened) BookIcons.HEADPHONES else BookIcons.BOOK,
            ) {
                typing = s
            }
        Words(
            typing?.let { "It opens in the " + it.title + " app." }
                ?: "They open in their own apps. Quickest: share a book from there to KueBooks.",
            13,
            K.Soft,
        )
    }

    /** A box to type one line in, with [hint] in it until then. */
    @Composable
    private fun Typed(
        value: String,
        hint: String,
        action: ImeAction,
        modifier: Modifier = Modifier,
        onDone: () -> Unit = {},
        onChange: (String) -> Unit,
    ) {
        Box(Modifier.field(K.look)) {
            if (value.isEmpty()) Words(hint, 15, K.Soft.copy(alpha = 0.6f))
            BasicTextField(
                value,
                onChange,
                singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = action),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = modifier.fillMaxWidth().semantics { contentDescription = hint },
            )
        }
    }
}
