// v2026.12.31.3
package art.kquinn.kuebooks

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the ebook reader and the PDF reader share: the bars over the page, and the panels they open. */
internal object ReaderParts {
    /** A thing to press in a bar: its sign, cyan when it is on. */
    @Composable
    fun Sign(
        icon: String,
        label: String,
        on: Boolean = false,
        size: Dp = 44.dp,
        filled: Boolean = false,
        onClick: () -> Unit,
    ) {
        Box(
            Modifier.size(size)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(icon, 22.dp, if (on) K.KueBlue else K.Ink, 2f, filled)
        }
    }

    /** A bar over the top or foot of the page, there while [shown]. */
    @Composable
    fun BoxScope.Over(shown: Boolean, top: Boolean, content: @Composable ColumnScope.() -> Unit) {
        AnimatedVisibility(
            shown,
            Modifier.align(if (top) Alignment.TopCenter else Alignment.BottomCenter),
            enter = fadeIn(tween(KueMotion.FOLD)) + slideInVertically(tween(KueMotion.FOLD)) { if (top) -it else it },
            exit = fadeOut(tween(KueMotion.FOLD)) + slideOutVertically(tween(KueMotion.FOLD)) { if (top) -it else it },
        ) {
            Column(
                Modifier.fillMaxWidth().background(K.Page).pointerInput(Unit) { detectTapGestures {} },
                content = content,
            )
        }
    }

    /** A panel at the foot of the page with the page still in sight above it. Touches on it aren't for the page. */
    @Composable
    fun BoxScope.Panel(
        title: String,
        onClose: () -> Unit,
        tall: Float = 0.58f,
        scrolls: Boolean = true,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        // A touch beside it closes it.
        Box(Modifier.fillMaxSize().pointerInput(onClose) { detectTapGestures { onClose() } })
        Column(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(tall)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(K.Panel)
                .pointerInput(Unit) { detectTapGestures {} }
        ) {
            Row(
                Modifier.padding(start = 16.dp, end = 6.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Words(title, 17, bold = true, modifier = Modifier.weight(1f))
                Sign(KueSettings.Icons.CROSS, "Close", size = 44.dp, onClick = onClose)
            }
            Column(
                Modifier.fillMaxWidth()
                    .weight(1f)
                    .then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }

    /** A value along a line, moved by a finger: [said] is how it is told. */
    @Composable
    fun Slide(
        label: String,
        value: Float,
        range: ClosedFloatingPointRange<Float>,
        said: String,
        modifier: Modifier = Modifier,
        onLet: () -> Unit = {},
        onMove: (Float) -> Unit,
    ) {
        val part = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        val line = K.Soft.copy(alpha = 0.35f)
        val (done, knob) = K.KueBlue to K.Accent
        Canvas(
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics {
                    contentDescription = "$label, $said"
                    progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                    setProgress { to ->
                        onMove(to.coerceIn(range))
                        onLet()
                        true
                    }
                }
                .pointerInput(range) {
                    val edge = 10.dp.toPx()
                    fun at(x: Float) =
                        range.start +
                            ((x - edge) / (size.width - 2 * edge)).coerceIn(0f, 1f) * (range.endInclusive - range.start)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        onMove(at(down.position.x))
                        horizontalDrag(down.id) {
                            it.consume()
                            onMove(at(it.position.x))
                        }
                        onLet()
                    }
                }
        ) {
            val edge = 10.dp.toPx()
            val y = size.height / 2
            val thick = 4.dp.toPx()
            val x = edge + (size.width - 2 * edge) * part
            val round = CornerRadius(thick / 2)
            drawRoundRect(line, Offset(edge, y - thick / 2), Size(size.width - 2 * edge, thick), round)
            drawRoundRect(done, Offset(edge, y - thick / 2), Size(x - edge, thick), round)
            drawCircle(knob, 9.dp.toPx(), Offset(x, y))
        }
    }

    /** A named line of choices in a panel. */
    @Composable
    fun Line(name: String, content: @Composable RowScope.() -> Unit) =
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Words(name, 13, K.Soft, modifier = Modifier.width(76.dp))
            content()
        }

    // How the page looks

    /**
     * The look of the page, shown on the page above as it is changed. [words]: the words are the reader's to lay out.
     */
    @Composable
    fun BoxScope.LookPanel(words: Boolean, onClose: () -> Unit, more: @Composable ColumnScope.() -> Unit = {}) {
        val ctx = LocalContext.current
        val look = K.look
        val l = ReadLook.now
        fun to(new: Looks) = ReadLook.choose(ctx, new)
        Panel("Page", onClose) {
            Row(Modifier.fillMaxWidth()) {
                for (p in ReadLook.papers) {
                    val on = p.id == if (words) ReadLook.paper.id else l.pictures
                    Column(
                        Modifier.weight(1f).clickable(role = Role.RadioButton, onClickLabel = p.name) {
                            to(if (words) l.copy(page = p.id) else l.copy(pictures = p.id))
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(42.dp)
                                .clip(CircleShape)
                                .background(Color(p.page))
                                .border(
                                    if (on) 3.dp else 1.dp,
                                    if (on) K.Accent else K.Soft.copy(alpha = 0.5f),
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Words("Aa", 15, Color(p.ink), bold = true)
                        }
                        Words(p.name, 12, if (on) K.Accent else K.Soft)
                    }
                }
            }
            Line("Brightness") {
                Slide(
                    "Brightness",
                    if (l.light < 0) 0.5f else l.light,
                    0.02f..1f,
                    if (l.light < 0) "as the phone" else (l.light * 100).toInt().toString() + "%",
                    Modifier.weight(1f),
                ) {
                    to(ReadLook.now.copy(light = it))
                }
                KueSettings.SubChip("Phone's", l.light < 0, look) { to(l.copy(light = -1f)) }
            }
            if (words) {
                Line("Size") {
                    Slide(
                        "Size",
                        l.size.toFloat(),
                        ReadLook.SIZES.first.toFloat()..ReadLook.SIZES.last.toFloat(),
                        "${l.size}%",
                        Modifier.weight(1f),
                    ) {
                        val size = Math.round(it / 5) * 5
                        if (size != ReadLook.now.size) to(ReadLook.now.copy(size = size))
                    }
                    Words("${l.size}%", 13, bold = true, modifier = Modifier.width(44.dp))
                }
                Words("Letters", 13, K.Soft)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (f in ReadLook.letters) KueSettings.SubChip(f.name, l.letters == f.id, look) {
                        to(l.copy(letters = f.id))
                    }
                }
                Line("Lines") {
                    for ((i, n) in listOf("Close", "Usual", "Open", "Wide").withIndex()) KueSettings.SubChip(
                        n,
                        l.spacing == i,
                        look,
                    ) {
                        to(l.copy(spacing = i))
                    }
                }
                Line("Sides") {
                    for ((i, n) in listOf("Slim", "Usual", "Wide", "Widest").withIndex()) KueSettings.SubChip(
                        n,
                        l.margin == i,
                        look,
                    ) {
                        to(l.copy(margin = i))
                    }
                }
                KueSettings.Toggle(
                    "Straight edges",
                    "Both sides of the words line up, as in a printed book.",
                    l.straight,
                    look,
                ) {
                    to(l.copy(straight = it))
                }
                KueSettings.Toggle(
                    "Bold starts",
                    "The start of each word is heavier, to lead the eye along.",
                    l.leads,
                    look,
                ) {
                    to(l.copy(leads = it))
                }
            }
            more()
            KueSettings.Toggle("Reading ruler", "Dims all but a few lines. Drag its tab up and down.", l.ruler, look) {
                to(l.copy(ruler = it))
            }
            Ways()
        }
    }

    /** How pages are turned and what the screen does meanwhile: one switch each for every book. */
    @Composable
    fun Ways() {
        val ctx = LocalContext.current
        val look = K.look
        val l = ReadLook.now
        fun to(new: Looks) = ReadLook.choose(ctx, new)
        KueSettings.Toggle(
            "Tap the edges to turn",
            "Left goes back, right goes on, the middle shows the bars.",
            l.edges,
            look,
        ) {
            to(l.copy(edges = it))
        }
        KueSettings.Toggle("Volume buttons turn the page", "", l.volume, look) { to(l.copy(volume = it)) }
        KueSettings.Toggle("Full screen", "The time and the phone's signs leave with the bars.", l.whole, look) {
            to(l.copy(whole = it))
        }
        KueSettings.Toggle(
            "Keep the screen on",
            "While you read. It goes off after 10 minutes on one page.",
            l.awake,
            look,
        ) {
            to(l.copy(awake = it))
        }
    }

    /** All but a few lines of the page dimmed; its tab at the side moves it. */
    @Composable
    fun BoxScope.Ruler(paper: Color) {
        var at by remember { mutableFloatStateOf(0.3f) }
        val l = ReadLook.now
        val high = with(LocalDensity.current) { (LINE * l.size / 100f * (1.4f + 0.25f * l.spacing) * 3.4f).sp.toPx() }
        var room by remember { mutableFloatStateOf(1f) }
        Canvas(Modifier.fillMaxSize().onSizeChanged { room = it.height.toFloat() }) {
            val top = at * (size.height - high)
            val dim = paper.copy(alpha = 0.8f)
            drawRect(dim, Offset.Zero, Size(size.width, top))
            drawRect(dim, Offset(0f, top + high), Size(size.width, size.height - top - high))
        }
        val y = with(LocalDensity.current) { (at * (room - high) + high / 2).toDp() - 28.dp }
        Box(
            Modifier.align(Alignment.TopEnd)
                .offset(y = y)
                .size(28.dp, 56.dp)
                .clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
                .background(K.KueBlue.copy(alpha = 0.55f))
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, by ->
                        change.consume()
                        at = (at + by / (room - high).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    }
                }
                .semantics { contentDescription = "Reading ruler, drag to move" }
        )
    }

    /** The size of an ebook's letters at 100%. */
    private const val LINE = 16f

    // Reading aloud

    /** Under the page while a book is read aloud: back, pause and on; its speed, its voice, the sleep timer. */
    @Composable
    fun VoiceBar(onVoice: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().background(K.Panel).padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Sign(BookIcons.SENTENCE_BACK, "Back a sentence") { Voice.step(-1) }
            Sign(
                if (Voice.paused) KueSettings.Icons.PLAY else BookIcons.PAUSE,
                if (Voice.paused) "Read on" else "Pause",
                on = true,
                size = 52.dp,
                filled = true,
            ) {
                Voice.toggle()
            }
            Sign(BookIcons.SENTENCE_ON, "On a sentence") { Voice.step(1) }
            Box(
                Modifier.heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "Speed, voice and sleep timer", onClick = onVoice)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Words(speedWords(Voice.rate), 15, K.Accent, bold = true)
            }
            Sign(KueSettings.Icons.SLEEP, "Sleep timer", Voice.sleep != 0, onClick = onVoice)
            Sign(BookIcons.VOICES, "Choose a voice", onClick = onVoice)
            Sign(KueSettings.Icons.CROSS, "Stop reading aloud") { Voice.stop() }
        }
    }

    fun speedWords(s: Float): String = "%.2f".format(Locale.ROOT, s).trimEnd('0').trimEnd('.') + "×"

    @Composable
    fun BoxScope.VoicePanel(onClose: () -> Unit) =
        Panel("Reading voice", onClose, tall = 0.66f) {
            Sounds(timer = true)
        }

    /** The speed, pitch and voice of reading aloud, and the sleep [timer] while a book is read. */
    @Composable
    fun Sounds(timer: Boolean = false) {
        val ctx = LocalContext.current
        val look = K.look
        LaunchedEffect(Unit) { Voice.wake() }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Line("Speed") {
                Slide("Speed", Voice.rate, Voice.RATES, speedWords(Voice.rate), Modifier.weight(1f)) {
                    Voice.changeRate(it)
                }
                Words(speedWords(Voice.rate), 15, K.Accent, bold = true, modifier = Modifier.width(48.dp))
            }
            Line("Pitch") {
                Slide("Pitch", Voice.pitch, Voice.PITCHES, speedWords(Voice.pitch), Modifier.weight(1f)) {
                    Voice.changePitch(it)
                }
                Words(
                    if (Voice.pitch == 1f) "Usual" else if (Voice.pitch < 1f) "Lower" else "Higher",
                    13,
                    K.Soft,
                    modifier = Modifier.width(48.dp),
                )
            }
            if (timer) {
                Words("Stop reading after", 13, K.Soft)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (m in listOf(0, 10, 20, 30, 45, 60, Voice.CHAPTER)) KueSettings.SubChip(
                        when (m) {
                            0 -> "Never"
                            Voice.CHAPTER -> "This chapter"
                            else -> "$m min"
                        },
                        Voice.sleep == m,
                        look,
                    ) {
                        Voice.sleepIn(m)
                    }
                }
            }
            Words("Voice. Tap one to hear it.", 13, K.Soft)
            Column {
                for (v in listOf(Speech.Kind("", "The phone's own", Locale.UK, false)) + Voice.kinds) {
                    val on = v.id == Voice.chosen
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(12.dp)).clickable(
                            role = Role.RadioButton,
                            onClickLabel = v.name,
                        ) {
                            Voice.choose(v.id)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Words(v.name, 15, if (on) K.Accent else K.Ink, bold = on)
                        Spacer(Modifier.width(8.dp))
                        Words(if (v.online) "needs the internet" else "", 12, K.Soft, modifier = Modifier.weight(1f))
                        if (on) KueSettings.Icon(KueSettings.Icons.TICK, 18.dp, K.Accent, 2.4f)
                    }
                }
            }
            Button("Get more voices", icon = KueSettings.Icons.PLUS) {
                val pages = listOf("com.android.settings.TTS_SETTINGS", Settings.ACTION_SETTINGS)
                pages.any { runCatching { ctx.startActivity(Intent(it)) }.isSuccess }
            }
        }
    }

    // Words picked out

    /** What can be done with words picked out, or with a highlight touched ([light]). */
    @Composable
    fun BoxScope.PickBar(
        words: String,
        light: Light?,
        high: Boolean,
        onColour: (String) -> Unit,
        onNote: () -> Unit,
        onMeaning: () -> Unit,
        onRead: () -> Unit,
        onFind: () -> Unit,
        onRemove: () -> Unit,
        book: Book,
        onDone: () -> Unit,
        onWho: (() -> Unit)? = null,
    ) {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        Column(
            Modifier.align(if (high) Alignment.TopCenter else Alignment.BottomCenter)
                .fillMaxWidth()
                .background(K.Panel)
                .pointerInput(Unit) { detectTapGestures {} }
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (light != null && light.note.isNotEmpty())
                Words(light.note, 15, modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                for (ink in Lights.inks) Box(
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = ink.name) { onColour(ink.id) }
                        .semantics { contentDescription = "Highlight, " + ink.name },
                    contentAlignment = Alignment.Center,
                ) {
                    val on = light?.colour == ink.id
                    if (ink.line)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Words("A", 17, bold = true)
                            Box(Modifier.size(20.dp, 3.dp).background(ink.colour))
                        }
                    else Box(Modifier.size(28.dp).clip(CircleShape).background(ink.colour))
                    if (on) Box(Modifier.size(38.dp).border(2.dp, K.Ink, CircleShape))
                }
                Spacer(Modifier.weight(1f))
                Sign(KueSettings.Icons.CROSS, "Close", size = 44.dp, onClick = onDone)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(
                    if (light?.note.isNullOrEmpty()) "Note" else "Change note",
                    main = true,
                    icon = KueSettings.Icons.EDIT,
                    onClick = onNote,
                )
                if (onWho != null && Names.likely(words))
                    Button("Who is this?", main = true, icon = KueSettings.Icons.PERSON, onClick = onWho)
                Button("Read from here", icon = BookIcons.ALOUD, onClick = onRead)
                Button("Hear it", icon = KueSettings.Icons.PLAY) { Voice.say(words) }
                Button("Meaning", icon = BookIcons.BOOK, onClick = onMeaning)
                Button("Translate", icon = KueSettings.Icons.WEB) { translate(ctx, words) }
                Button("Copy", icon = BookIcons.COPY) {
                    copy(ctx, words)
                    onDone()
                }
                Button("Find", icon = KueSettings.Icons.SEARCH, onClick = onFind)
                Button("Share", icon = BookIcons.SHARE) {
                    share(
                        ctx,
                        "\u201C" +
                            words.trim() +
                            "\u201D\n" +
                            listOf(book.title, book.author).filter { it.isNotBlank() }.joinToString(", "),
                    )
                }
                Button("As a picture", icon = KueSettings.Icons.PHOTO) {
                    scope.launch { KnowPages.picture(ctx, words, book) }
                }
                if (light != null) Button("Remove", icon = KueSettings.Icons.BIN, onClick = onRemove)
            }
        }
    }

    fun copy(ctx: Context, words: String) {
        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("", words))
        // Later Androids say so themselves.
        if (Build.VERSION.SDK_INT < 33) Shelf.told = "Copied."
    }

    fun share(ctx: Context, words: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words)
        runCatching { ctx.startActivity(Intent.createChooser(send, null)) }
    }

    /** In Google Translate when it is on the phone, else on its web page. */
    private fun translate(ctx: Context, words: String) {
        val here =
            Intent(Intent.ACTION_PROCESS_TEXT)
                .setType("text/plain")
                .setPackage("com.google.android.apps.translate")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, words)
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        if (runCatching { ctx.startActivity(here) }.isSuccess) return
        val page =
            Uri.parse("https://translate.google.com/")
                .buildUpon()
                .appendQueryParameter("sl", "auto")
                .appendQueryParameter("text", words.take(1_000))
                .appendQueryParameter("op", "translate")
                .build()
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, page)) }
    }

    /** Writing a note on words that are highlighted. */
    @Composable
    fun BoxScope.NotePanel(words: String, before: String, onSave: (String) -> Unit, onClose: () -> Unit) {
        var note by remember { mutableStateOf(before) }
        val typing = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { typing.requestFocus() } }
        Panel("Note", onClose, tall = 0.5f) {
            Words("\u201C" + words.trim().take(160) + (if (words.length > 160) "\u2026" else "") + "\u201D", 13, K.Soft)
            KueUpdate.Typing(note)
            Box(with(KueSettings) { Modifier.fillMaxWidth().heightIn(min = 90.dp).field(K.look) }) {
                BasicTextField(
                    value = note,
                    onValueChange = { note = it },
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    modifier = Modifier.fillMaxWidth().focusRequester(typing),
                )
            }
            Button("Save note", main = true, icon = KueSettings.Icons.TICK) { onSave(note.trim()) }
        }
    }

    /** What a word means, from Wiktionary. */
    @Composable
    fun BoxScope.MeaningPanel(words: String, onClose: () -> Unit, book: Book? = null, sentence: String = "") {
        val ctx = LocalContext.current
        val found by
            produceState<Meanings.Found?>(null, words) {
                val f = Meanings.of(words)
                value = f
                // Kept with its sentence, to go over again later.
                val means = f.kinds.firstOrNull()?.second?.firstOrNull()
                if (book != null && means != null)
                    WordBook.keep(
                        ctx,
                        Learnt(
                            words.trim().trim { !it.isLetterOrDigit() },
                            sentence,
                            book.title,
                            means,
                            System.currentTimeMillis(),
                        ),
                    )
            }
        Panel(words.trim().take(40), onClose, tall = 0.5f) {
            val f = found
            when {
                f == null ->
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = K.KueBlue)
                    }
                f.said.isNotEmpty() -> Words(f.said, 15, K.Soft)
                else ->
                    for ((kind, meanings) in f.kinds) {
                        Words(kind, 13, K.KueBlue, bold = true)
                        for ((i, m) in meanings.withIndex()) Words("${i + 1}. $m", 15)
                    }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Hear it", icon = KueSettings.Icons.PLAY) { Voice.say(words) }
                Button("Search the web", icon = KueSettings.Icons.WEB) {
                    val go = Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", words)
                    val page =
                        Uri.parse("https://www.google.com/search").buildUpon().appendQueryParameter("q", words).build()
                    if (runCatching { ctx.startActivity(go) }.isFailure)
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, page)) }
                }
            }
            if (f != null && f.said.isEmpty())
                Words(
                    "From Wiktionary, CC BY-SA." +
                        (if (book != null) " Kept in Words looked up, on the front page." else ""),
                    12,
                    K.Soft,
                )
        }
    }

    // Contents, highlights and bookmarks

    /** A line of the contents: its [name] and where it leads. */
    class Entry(val name: String, val part: Int)

    @Composable
    fun BoxScope.NotesPanel(
        book: Book,
        contents: List<Entry>,
        part: Int,
        marks: List<Mark>,
        lights: List<Light>,
        onEntry: (Entry) -> Unit,
        onMark: (Mark) -> Unit,
        onLight: (Light) -> Unit,
        onUnmark: (Mark) -> Unit,
        onUnlight: (Light) -> Unit,
        onClose: () -> Unit,
        more: List<Pair<String, @Composable () -> Unit>> = emptyList(),
        first: String = "",
    ) {
        val ctx = LocalContext.current
        val look = K.look
        val tabs = listOf("Contents", "Highlights", "Bookmarks") + more.map { it.first }
        var tab by remember { mutableStateOf(if (first in tabs) first else if (contents.isEmpty()) tabs[1] else tabs[0]) }
        Panel(book.title, onClose, tall = 0.9f, scrolls = false) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (t in tabs) if (t != tabs[0] || contents.isNotEmpty()) {
                    val n = if (t == tabs[1]) lights.size else if (t == tabs[2]) marks.size else 0
                    KueSettings.SubChip(if (n > 0) "$t $n" else t, tab == t, look) { tab = t }
                }
            }
            val own = more.firstOrNull { it.first == tab }
            if (own != null) {
                Box(Modifier.weight(1f)) { own.second() }
                return@Panel
            }
            val here = contents.indexOfLast { it.part <= part }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                state = rememberLazyListState((here - 3).coerceAtLeast(0)),
            ) {
                when (tab) {
                    tabs[0] ->
                        items(contents.size) { i ->
                            val e = contents[i]
                            Row(
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .then(with(KueSettings) { Modifier.nowMark(i == here, look) })
                                    .clickable(onClickLabel = e.name) { onEntry(e) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Words(e.name, 15, if (i == here) K.KueBlue else K.Ink, bold = i == here)
                            }
                        }
                    tabs[1] -> {
                        if (lights.isEmpty())
                            item { Words("Hold a word in the book to pick it out, then choose a colour.", 15, K.Soft) }
                        items(lights, key = { it.id }) { l ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClickLabel = "Go to it") { onLight(l) }
                                    .padding(vertical = 8.dp)
                            ) {
                                Box(
                                    Modifier.padding(top = 4.dp)
                                        .size(4.dp, 34.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Lights.ink(l.colour).colour)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Words(l.text.trim().take(300), 15)
                                    if (l.note.isNotEmpty()) Words(l.note, 13, K.Accent)
                                    Words(l.name, 12, K.Soft)
                                }
                                Sign(KueSettings.Icons.CROSS, "Remove highlight", size = 40.dp) { onUnlight(l) }
                            }
                        }
                    }
                    else -> {
                        if (marks.isEmpty())
                            item { Words("Tap the bookmark at the top of a page to keep it here.", 15, K.Soft) }
                        items(marks, key = { it.at }) { m ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClickLabel = "Go to bookmark") { onMark(m) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                KueSettings.Icon(BookIcons.BOOKMARK, 18.dp, K.KueBlue, 2f, filled = true)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Words(m.name, 15)
                                    if (m.words.isNotEmpty()) Words(m.words, 13, K.Soft)
                                }
                                Sign(KueSettings.Icons.CROSS, "Remove bookmark", size = 40.dp) { onUnmark(m) }
                            }
                        }
                    }
                }
            }
            if (lights.isNotEmpty() || marks.isNotEmpty())
                Button("Share highlights and notes", main = true, icon = BookIcons.SHARE) {
                    share(ctx, Lights.asText(book, lights, marks))
                }
        }
    }

    // Finding words

    /** Finds words in the book. [search] gives what it finds bit by bit; [name] says where a part is. */
    @Composable
    fun BoxScope.FindPanel(
        first: String,
        search: suspend (String, (List<BookText.Hit>, Boolean) -> Unit) -> Unit,
        name: (Int) -> String,
        onHit: (String, BookText.Hit) -> Unit,
        onClose: () -> Unit,
    ) {
        var typed by remember { mutableStateOf(first) }
        var hits by remember { mutableStateOf<List<BookText.Hit>>(emptyList()) }
        var busy by remember { mutableStateOf(false) }
        val typing = remember { FocusRequester() }
        LaunchedEffect(Unit) { if (first.isEmpty()) runCatching { typing.requestFocus() } }
        LaunchedEffect(typed) {
            hits = emptyList()
            busy = typed.trim().length > 1
            if (!busy) return@LaunchedEffect
            delay(300)
            search(typed.trim()) { found, done ->
                hits = found
                busy = !done
            }
        }
        Panel("Find in this book", onClose, tall = 0.9f, scrolls = false) {
            KueUpdate.Typing(typed)
            Row(with(KueSettings) { Modifier.field(K.look) }, verticalAlignment = Alignment.CenterVertically) {
                KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    modifier = Modifier.weight(1f).focusRequester(typing),
                )
                if (typed.isNotEmpty()) KueSettings.Clear(K.look) { typed = "" }
            }
            val n = hits.size
            Words(
                when {
                    typed.trim().length < 2 -> "Type a word or a few."
                    busy -> if (n == 0) "Looking" else "$n so far"
                    n == 0 -> "Not in this book."
                    n >= MOST_FOUND -> "The first $n places"
                    n == 1 -> "1 place"
                    else -> "$n places"
                },
                13,
                K.Soft,
            )
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(hits.size) { i ->
                    val h = hits[i]
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClickLabel = "Go to it") { onHit(typed.trim(), h) }
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            buildAnnotatedString {
                                append(h.before)
                                withStyle(SpanStyle(color = K.Accent, fontWeight = FontWeight.Bold)) { append(h.words) }
                                append(h.after)
                            },
                            color = K.Ink,
                            fontSize = 15.sp,
                            fontFamily = K.Poppins,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Words(name(h.part), 12, K.Soft)
                    }
                }
            }
        }
    }

    /** The most places shown for words looked for. */
    const val MOST_FOUND = 500

    /** What a note in the book says, without leaving the page it is on. */
    @Composable
    fun BoxScope.FootnotePanel(words: String, onGo: () -> Unit, onClose: () -> Unit) =
        Panel("Note in the book", onClose, tall = 0.42f) {
            Words(words, 15)
            Button("Go to it", icon = BookIcons.NEXT, onClick = onGo)
        }

    // The foot of the page

    /** Where in the book this is, under the words. */
    @Composable
    fun Foot(left: String, right: String, ink: Color, modifier: Modifier = Modifier) =
        Row(
            modifier.fillMaxWidth().height(24.dp).padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Words(left, 12, ink.copy(alpha = 0.62f), modifier = Modifier.weight(1f))
            Words(right, 12, ink.copy(alpha = 0.62f))
        }

    /**
     * The bar at the foot: along the whole book by a finger, a chapter on or back, and back to where the reader was.
     */
    @Composable
    fun GoBar(
        far: Float,
        says: (Float) -> String,
        back: String?,
        onBack: () -> Unit,
        onBefore: () -> Unit,
        onNext: () -> Unit,
        onGo: (Float) -> Unit,
    ) {
        var held by remember { mutableStateOf<Float?>(null) }
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(Modifier.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Words(says(held ?: far), 13, if (held != null) K.Accent else K.Soft, modifier = Modifier.weight(1f))
                if (back != null) Button(back, main = true, icon = BookIcons.RETURN, onClick = onBack)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Sign(BookIcons.PREVIOUS, "Back a chapter", onClick = onBefore)
                Slide(
                    "Place in the book",
                    held ?: far,
                    0f..1f,
                    says(held ?: far),
                    Modifier.weight(1f),
                    onLet = {
                        held?.let { if (abs(it - far) > 0.002f) onGo(it) }
                        held = null
                    },
                ) {
                    held = it
                }
                Sign(BookIcons.NEXT, "On a chapter", onClick = onNext)
            }
        }
    }
}
