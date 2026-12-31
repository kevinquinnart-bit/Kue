// v2026.12.31
package art.kquinn.kuebooks

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout as TextLayout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import art.kquinn.kuebooks.ReaderParts.Panel
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the reader is told about the book in hand, and the words learnt from every book. */
object KnowPages {
    /** The chapters of [e] up to where the reader is, letter for letter: nothing after it is ever looked at. */
    private fun read(e: Epub, chapter: Int, frac: Float): List<List<String>> =
        (0..chapter.coerceAtMost(e.chapters.size - 1)).map { i ->
            val l = BookText.lines(e.chapters[i])
            if (i < chapter) l else upTo(l, frac)
        }

    /** The start of [lines], as far as [frac] of their letters. */
    fun upTo(lines: List<String>, frac: Float): List<String> {
        var left = (lines.sumOf { it.length } * frac.coerceIn(0f, 1f)).toInt()
        return lines.takeWhile { l -> (left > 0).also { left -= l.length } }
    }

    @Composable
    private fun names(e: Epub, chapter: Int, frac: Float): List<Named>? = produceState<List<Named>?>(null, e, chapter, frac) { value = withContext(Dispatchers.Default) { Names.find(read(e, chapter, frac)) } }.value

    /** Everyone and everywhere with a name so far, for the contents panel. */
    @Composable
    internal fun NamesTab(e: Epub, chapter: Int, frac: Float, onGo: (Int, Spot) -> Unit) {
        val all = names(e, chapter, frac)
        var open by remember { mutableStateOf("") }
        LazyColumn(Modifier.fillMaxSize()) {
            item { Words(if (all == null) "Looking" else if (all.isEmpty()) "No names yet. They come as you read." else "Everyone and everywhere you have met so far. Nothing after your page is looked at.", 13, K.Soft, modifier = Modifier.padding(vertical = 6.dp)) }
            items(all.orEmpty(), key = { it.name }) { n ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { open = if (open == n.name) "" else n.name }.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Words(n.name, 15, bold = true, modifier = Modifier.weight(1f))
                        Words(n.times.toString() + " times", 12, K.Soft)
                    }
                    if (open == n.name) Who(n, e, onGo) else if (n.with.isNotEmpty()) Words("Often with " + n.with.joinToString(", "), 12, K.Soft)
                }
            }
        }
    }

    @Composable
    private fun Who(n: Named, e: Epub, onGo: (Int, Spot) -> Unit) {
        if (n.others.isNotEmpty()) Words("Also " + n.others.joinToString(", "), 13, K.Soft)
        if (n.with.isNotEmpty()) Words("Often with " + n.with.joinToString(", "), 13, K.Soft)
        Words("First met, " + e.nameOf(n.part), 12, K.KueBlue, bold = true)
        Words(n.first, 15)
        if (n.last != n.first) {
            Words("Last seen, " + e.nameOf(n.lastPart), 12, K.KueBlue, bold = true)
            Words(n.last, 15)
        }
        Button("Go to where they came in", icon = BookIcons.NEXT) { onGo(n.part, n.spot) }
    }

    /** Who a name picked out on the page is. */
    @Composable
    internal fun BoxScope.WhoPanel(words: String, e: Epub, chapter: Int, frac: Float, onGo: (Int, Spot) -> Unit, onClose: () -> Unit) {
        val all = names(e, chapter, frac)
        val n = all?.let { Names.of(words, it) }
        Panel(n?.name ?: words.trim().take(40), onClose, tall = 0.5f) {
            if (all == null) Words("Looking back", 15, K.Soft)
            else if (n == null) Words("Hardly met yet: the book hasn't said this name three times before here.", 15, K.Soft)
            else Who(n, e, onGo)
        }
    }

    /** The story so far, out of the pages read last. */
    @Composable
    internal fun SoFarTab(e: Epub, chapter: Int, frac: Float) {
        val told by
            produceState<List<Pair<String, List<String>>>?>(null, e, chapter, frac) {
                value =
                    withContext(Dispatchers.Default) {
                        val all = read(e, chapter, frac)
                        val from = (all.size - 3).coerceAtLeast(0)
                        (from until all.size).map { i -> e.nameOf(i) to SoFar.of(all[i], if (i == all.size - 1) 5 else 3) }.filter { it.second.isNotEmpty() }
                    }
            }
        LazyColumn(Modifier.fillMaxSize()) {
            val t = told
            item { Words(if (t == null) "Looking back" else if (t.isEmpty()) "Not enough read yet." else "Picked out of the book's own words, from the chapters just before your page. Nothing after it.", 13, K.Soft, modifier = Modifier.padding(vertical = 6.dp)) }
            for ((name, lines) in t.orEmpty()) item {
                Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Words(name, 13, K.KueBlue, bold = true)
                    for (l in lines) Words(l, 15)
                }
            }
        }
    }

    // One word at a time

    /** The book a word at a time in one place, so the eyes never have to move. Closed, the page is where it got to. */
    @Composable
    internal fun BoxScope.FlashPanel(load: suspend () -> Pair<List<String>, Spot>, onClose: (Spot?) -> Unit) {
        val c = LocalContext.current
        val view = LocalView.current
        val prefs = remember { c.getSharedPreferences("reader", Context.MODE_PRIVATE) }
        var fast by remember { mutableIntStateOf(prefs.getInt("flash", 280)) }
        var words by remember { mutableStateOf<List<Flash.Word>>(emptyList()) }
        var at by remember { mutableIntStateOf(0) }
        var going by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            val (l, s) = load()
            words = Flash.words(l, s)
            delay(700)
            going = true
        }
        LaunchedEffect(going, words) {
            while (going && at < words.size) {
                delay(Flash.ms(words[at], fast))
                if (at < words.size - 1) at++ else going = false
            }
        }
        DisposableEffect(Unit) {
            val before = view.keepScreenOn
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = before }
        }
        val close = { onClose(words.getOrNull(at)?.let { Spot(it.line, it.at) }) }
        Panel("One word at a time", close, tall = 0.7f, scrolls = false) {
            val w = words.getOrNull(at)?.text.orEmpty()
            val rest = Flash.rest(w)
            Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(12.dp)).background(K.Page).pointerInput(Unit) { detectTapGestures { going = !going } }, contentAlignment = Alignment.Center) {
                val size = if (w.length > 17) 20 else if (w.length > 12) 24 else 32
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(0.4f), contentAlignment = Alignment.CenterEnd) { Words(w.take(rest), size) }
                    Words(w.drop(rest).take(1), size, K.Accent, bold = true)
                    Box(Modifier.weight(0.6f), contentAlignment = Alignment.CenterStart) { Words(w.drop(rest + 1), size) }
                }
                if (!going) Words(if (at >= words.size - 1 && words.isNotEmpty()) "The end of the chapter" else "Tap to go on", 13, K.Soft, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp))
            }
            ReaderUi.Progress(if (words.isEmpty()) 0f else at.toFloat() / words.size)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReaderParts.Sign(BookIcons.SENTENCE_BACK, "Back a sentence") { at = (words.take((at - 2).coerceAtLeast(0)).indexOfLast { it.part >= 2f } + 1).coerceAtLeast(0) }
                ReaderParts.Slide("Words a minute", fast.toFloat(), 120f..800f, "$fast words a minute", Modifier.weight(1f), onLet = { prefs.edit().putInt("flash", fast).apply() }) { fast = (it / 10).toInt() * 10 }
                Words("$fast a minute", 13, bold = true, modifier = Modifier.width(96.dp))
            }
        }
    }

    // Words looked up

    @Composable
    fun WordsPage(onBack: () -> Unit) {
        val c = LocalContext.current
        val today = LocalDate.now().toEpochDay()
        val due = WordBook.due(WordBook.all, today)
        var shown by remember(due.firstOrNull()) { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            Title("Words looked up", onBack)
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                due.firstOrNull()?.let { l ->
                    item("card") {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(K.Panel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Words(if (due.size == 1) "1 to go over" else due.size.toString() + " to go over", 12, K.Soft)
                            Words(l.word, 24, bold = true)
                            if (l.sentence.isNotBlank()) Words(l.sentence, 15, K.Soft)
                            if (!shown) Button("What does it mean?", main = true) { shown = true }
                            else {
                                Words(l.meaning, 15)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                    Button("I knew it", main = true, icon = KueSettings.Icons.TICK) { WordBook.answer(c, l, true, today) }
                                    Button("I didn't", icon = KueSettings.Icons.CROSS) { WordBook.answer(c, l, false, today) }
                                }
                            }
                        }
                    }
                }
                item("say") { Words(if (WordBook.all.isEmpty()) "Hold a word in a book and tap Meaning: it is kept here, with its sentence, to go over later." else "Each comes back just before you'd forget it: after a day, three, a week, and longer each time you know it.", 13, K.Soft) }
                items(WordBook.all, key = { it.word.lowercase() + it.at }) { l ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Words(l.word, 15, bold = true)
                            Words(l.meaning, 13)
                            if (l.book.isNotBlank()) Words(l.book, 12, K.Soft)
                        }
                        KueSettings.CloseButton(K.look, "Take out " + l.word, 40.dp) { WordBook.drop(c, l) }
                    }
                }
                if (WordBook.all.isNotEmpty()) item("share") { Button("Share them", icon = BookIcons.SHARE) { ReaderParts.share(c, WordBook.asText(WordBook.all)) } }
                item("end") { Spacer(Modifier.height(20.dp)) }
            }
        }
    }

    /** On the front page, only when there is something to go over. */
    @Composable
    fun WordsLine(onOpen: () -> Unit) {
        if (WordBook.all.isEmpty()) return
        val n = WordBook.due(WordBook.all, LocalDate.now().toEpochDay()).size
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Words looked up", onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Words(if (n == 0) "Words looked up: " + WordBook.all.size else if (n == 1) "1 word to go over" else "$n words to go over", 13, if (n == 0) K.Soft else K.Accent, bold = n > 0, modifier = Modifier.weight(1f))
            KueSettings.Icon(BookIcons.NEXT, 16.dp, K.Soft)
        }
    }

    // Finishing by a day

    @Composable
    fun FinishChoices(b: Book, onDone: () -> Unit) {
        val c = LocalContext.current
        var typed by remember { mutableStateOf("") }
        val today = LocalDate.now()
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((n, d) in listOf("In a week" to 7L, "In two weeks" to 14L, "In a month" to 30L)) KueSettings.SubChip(n, false, K.look) {
                    FinishBy.set(c, b.id, today.plusDays(d).toEpochDay())
                    onDone()
                }
                if (FinishBy.day(c, b.id) > 0)
                    KueSettings.SubChip("No day", false, K.look) {
                        FinishBy.set(c, b.id, 0)
                        onDone()
                    }
            }
            Libraries.Field("Or a day: 14 January", typed) { typed = it }
            val d = FinishBy.read(typed, today)
            if (d != null)
                Button("Keep", main = true) {
                    FinishBy.set(c, b.id, d.toEpochDay())
                    onDone()
                }
        }
    }

    // Words as a picture

    /** Shares [words] as a picture in the colours of the book's own cover. */
    suspend fun picture(c: Context, words: String, b: Book) {
        val f =
            withContext(Dispatchers.IO) {
                runCatching {
                    val cover = Shelf.coverFile(b.id).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
                    File(File(c.cacheDir, "pictures").apply { mkdirs() }, "Words.png").also { f -> f.outputStream().use { card(words.trim(), b, cover).compress(Bitmap.CompressFormat.PNG, 100, it) } }
                }.onFailure { Report.note("words as a picture: $it") }.getOrNull()
            } ?: return
        val uri = FileProvider.getUriForFile(c, c.packageName + ".files", f)
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri("", uri)
        runCatching { c.startActivity(Intent.createChooser(send, null)) }
    }

    fun card(words: String, b: Book, cover: Bitmap?): Bitmap {
        val (w, h) = 1080 to 1350
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        // The cover's own colour, dark enough for white words.
        val one = cover?.let { Bitmap.createScaledBitmap(it, 1, 1, true).getPixel(0, 0) } ?: 0xFF16233F.toInt()
        val hsl = FloatArray(3).also { ColorUtils.colorToHSL(one, it) }
        hsl[1] = hsl[1].coerceIn(0.15f, 0.6f)
        hsl[2] = 0.16f
        c.drawColor(ColorUtils.HSLToColor(hsl))
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); typeface = Typeface.SERIF }
        val quote = "\u201C" + words.take(600) + "\u201D"
        fun laid() = StaticLayout.Builder.obtain(quote, 0, quote.length, p, w - 180).setLineSpacing(0f, 1.25f).setAlignment(TextLayout.Alignment.ALIGN_NORMAL).build()
        p.textSize = 72f
        while (laid().height > h - 480 && p.textSize > 26f) p.textSize -= 2f
        val l = laid()
        c.save()
        c.translate(90f, 100f + (h - 480 - l.height) / 2f)
        l.draw(c)
        c.restore()
        val foot = h - 270f
        var x = 90f
        if (cover != null) {
            val wide = 180f * cover.width / cover.height
            c.drawBitmap(cover, null, RectF(x, foot, x + wide, foot + 180), Paint(Paint.FILTER_BITMAP_FLAG))
            x += wide + 36
        }
        val t = TextPaint(p).apply { textSize = 38f; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD) }
        val name = StaticLayout.Builder.obtain(b.title, 0, b.title.length, t, (w - x - 90).toInt()).setMaxLines(2).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        c.save()
        c.translate(x, foot + 20)
        name.draw(c)
        c.restore()
        if (b.author.isNotBlank()) c.drawText(b.author, x, foot + 20 + name.height + 44, TextPaint(p).apply { textSize = 32f; color = 0xCCFFFFFF.toInt() })
        return out
    }
}
