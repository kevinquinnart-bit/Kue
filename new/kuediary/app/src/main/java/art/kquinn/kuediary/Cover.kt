// v2026.12.30
package art.kquinn.kuediary

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuediary.KueSettings.field
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * The front of the diary: grained leather, sewn round its edge, stamped in gold with whose it is, and tied with a lace.
 * A tap, or a swipe any way, unties it, and the cover turns over to the left with the pages under it.
 */
object Cover {
    private val GOLD = listOf(Color(0xFFF7E3A1), Color(0xFFD9A93F), Color(0xFFFBEFC0), Color(0xFFB9862B))

    /** [pages], with the cover on top of them while the book is shut. */
    @Composable
    fun Over(pages: @Composable () -> Unit) {
        val shut = Book.shut
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().then(if (shut) Modifier.clearAndSetSemantics {} else Modifier)) { pages() }
            if (shut) Shut()
        }
    }

    @Composable
    private fun Shut() {
        val scope = rememberCoroutineScope()
        val feel = LocalHapticFeedback.current
        val activity = LocalContext.current as? Activity
        // How far open: the lace first, then the cover.
        val at = remember { Animatable(if (Book.closing) 1f else 0f) }
        val open: () -> Unit = {
            scope.launch {
                at.animateTo(1f, Motion.opening(at.value))
                Book.open()
            }
        }
        val tie: () -> Unit = { scope.launch { at.animateTo(0f, Motion.opening(at.value)) } }
        val band = with(LocalDensity.current) { BAND.toPx() }
        LaunchedEffect(Unit) { if (at.value > 0f) at.animateTo(0f, Motion.opening(0f)) }
        // The knot is felt as it gives.
        LaunchedEffect(Unit) {
            snapshotFlow { at.value > Motion.LACE * 0.6f }
                .drop(1)
                .collect { if (it) feel.performHapticFeedback(HapticFeedbackType.LongPress) }
        }
        BackHandler { activity?.moveTaskToBack(true) }
        Box(
            Modifier.fillMaxSize()
                .semantics {
                    role = Role.Button
                    contentDescription = "Your diary, closed"
                    onClick("Open") {
                        open()
                        true
                    }
                }
                .pointerInput(Unit) { detectTapGestures { open() } }
                .pointerInput(Unit) {
                    var from = 0f
                    var moved = Offset.Zero
                    var most = 0f
                    detectDragGestures(
                        onDragStart = {
                            from = at.value
                            moved = Offset.Zero
                            most = 0f
                        },
                        // Any way will do, however short; one brought back again wasn't meant.
                        onDragEnd = { if (moved.getDistance() * 2f >= most) open() else tie() },
                        onDragCancel = tie,
                    ) { change, by ->
                        change.consume()
                        moved += by
                        val far = moved.getDistance()
                        most = maxOf(most, far)
                        scope.launch { at.snapTo((from + far / (size.width * 1.4f)).coerceIn(0f, 0.98f)) }
                    }
                }
                // From the very edge a swipe is Android's Back. About the lace, where a thumb is, it opens the diary.
                .systemGestureExclusion {
                    Rect(Offset(0f, it.size.height * KNOT - band / 2f), Size(it.size.width.toFloat(), band))
                }
        ) {
            // The page lies in the cover's shadow until it is out of the way.
            Canvas(Modifier.fillMaxSize()) {
                val t = turned(at.value)
                drawRect(
                    Brush.horizontalGradient(
                        listOf(Color.Black.copy(alpha = 0.55f * (1f - t)), Color.Black.copy(alpha = 0.3f * (1f - t)))
                    )
                )
                edges(1f - t)
            }
            with(Motion) {
                Box(
                    Modifier.fillMaxSize()
                        .leaf { turned(at.value) * Motion.OVER }
                        .drawWithContent {
                            drawContent()
                            // It turns away from the light.
                            val t = turned(at.value)
                            drawRect(
                                Brush.horizontalGradient(
                                    listOf(Color.Black.copy(alpha = 0.55f * t), Color.Black.copy(alpha = 0.18f * t))
                                ),
                                size = Size(size.width - EDGE.toPx(), size.height - EDGE.toPx()),
                            )
                        }
                ) {
                    Board { untied(at.value) }
                }
            }
        }
    }

    /** How far the cover has turned, and how far the lace is undone, at [at]. */
    internal fun turned(at: Float): Float = ((at - Motion.LACE) / (1f - Motion.LACE)).coerceIn(0f, 1f)

    internal fun untied(at: Float): Float = (at / Motion.LACE).coerceIn(0f, 1f)

    /** The edges of the pages, showing past the cover at the right and the foot. */
    private fun DrawScope.edges(seen: Float) {
        val w = EDGE.toPx()
        drawRect(Color(0xFFECEBE4).copy(alpha = seen), Offset(size.width - w, 0f), Size(w, size.height))
        drawRect(Color(0xFFE2E1D9).copy(alpha = seen), Offset(0f, size.height - w), Size(size.width, w))
        val line = 1.dp.toPx()
        var x = size.width - w
        while (x < size.width) {
            drawLine(Color(0xFF9A978B).copy(alpha = 0.6f * seen), Offset(x, 0f), Offset(x, size.height), line * 0.6f)
            x += line * 2f
        }
        var y = size.height - w
        while (y < size.height) {
            drawLine(Color(0xFF9A978B).copy(alpha = 0.6f * seen), Offset(0f, y), Offset(size.width, y), line * 0.6f)
            y += line * 2f
        }
    }

    private val EDGE = 6.dp

    /** How much of the screen's edge Android lets an app have for its own swipes. */
    private val BAND = 200.dp

    @Composable
    private fun Board(untied: () -> Float) {
        val leather = Book.LEATHERS[Book.leather]
        val grain = ImageBitmap.imageResource(R.drawable.leather)
        val word = painterResource(R.drawable.kue_word)
        val measure = rememberTextMeasurer()
        val year = remember(measure) { measure.measure(LocalDate.now().year.toString(), gilt(24)) }
        val name = Book.name.trim()
        // On one line, and on two for when one is too long.
        val whose =
            remember(measure, name) {
                val size = gilt(if (initials(name)) 72 else 40)
                listOfNotNull(name.ifEmpty { null }, halves(name)).map { measure.measure(it, size) }
            }
        // The leather stays still while the lace moves, so it is drawn once.
        Canvas(Modifier.fillMaxSize().graphicsLayer {}) {
            val board = Size(size.width - EDGE.toPx(), size.height - EDGE.toPx())
            hide(board, grain, leather)
            title(board, whose, word, year)
        }
        Canvas(Modifier.fillMaxSize().clipToBounds()) { lace(untied(), leather.lace) }
        if (Book.opened < Book.HINTS && LocalConfiguration.current.screenHeightDp > 480)
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = 34.dp), Alignment.BottomCenter) {
                Words("Tap or swipe to open", 17, leather.thread)
            }
    }

    /** The leather itself: its grain in its dye, worn dark at the edges, creased at the spine and sewn. */
    private fun DrawScope.hide(board: Size, grain: ImageBitmap, leather: Book.Leather) {
        val round = CornerRadius(14.dp.toPx())
        val shape =
            Path().apply {
                addRoundRect(RoundRect(Rect(Offset.Zero, board), CornerRadius.Zero, round, round, CornerRadius.Zero))
            }
        clipPath(shape) {
            val scale = maxOf(board.width / grain.width, board.height / grain.height)
            val across = (board.width / scale).roundToInt().coerceAtMost(grain.width)
            val down = (board.height / scale).roundToInt().coerceAtMost(grain.height)
            drawImage(
                grain,
                srcOffset = IntOffset((grain.width - across) / 2, 0),
                srcSize = IntSize(across, down),
                dstSize = IntSize(board.width.roundToInt() + 1, board.height.roundToInt() + 1),
                colorFilter = dyed(leather),
            )
            // Light falling from the top left.
            drawRect(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.20f), Color.Transparent),
                    Offset(board.width * 0.35f, board.height * 0.2f),
                    board.height * 0.6f,
                ),
                size = board,
            )
            val worn = 40.dp.toPx()
            val dark = Color.Black.copy(alpha = 0.42f * (1f - leather.pale * 0.6f))
            drawRect(Brush.verticalGradient(listOf(dark, Color.Transparent), 0f, worn), size = board)
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, dark), board.height - worn * 1.4f, board.height),
                size = board,
            )
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, dark), board.width - worn, board.width),
                size = board,
            )
            // The spine rounds away at the left; a groove lets the cover bend.
            val spine = SPINE.toPx()
            drawRect(
                Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.62f),
                    0.45f to Color.White.copy(alpha = 0.06f),
                    0.78f to Color.Black.copy(alpha = 0.10f),
                    0.92f to Color.Black.copy(alpha = 0.55f),
                    1f to Color.White.copy(alpha = 0.16f),
                    endX = spine,
                ),
                size = Size(spine, board.height),
            )
            drawRect(
                Brush.horizontalGradient(
                    listOf(Color.White.copy(alpha = 0.16f), Color.Transparent),
                    spine,
                    spine + 10.dp.toPx(),
                ),
                Offset(spine, 0f),
                Size(10.dp.toPx(), board.height),
            )
        }
        // The rolled edge catches the light.
        drawPath(shape, Color.White.copy(alpha = 0.16f), style = Stroke(1.2.dp.toPx()))
        val inset = 15.dp.toPx()
        val seam =
            Path().apply {
                addRoundRect(
                    RoundRect(
                        SPINE.toPx() + inset * 0.8f,
                        inset,
                        board.width - inset,
                        board.height - inset,
                        CornerRadius(9.dp.toPx()),
                    )
                )
            }
        val stitch = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 5.5.dp.toPx()))
        // Pressed into the leather, then the thread, then the light on it.
        drawPath(seam, Color.Black.copy(alpha = 0.30f), style = Stroke(4.5.dp.toPx()))
        translate(0.8.dp.toPx(), 1.2.dp.toPx()) {
            drawPath(
                seam,
                Color.Black.copy(alpha = 0.55f),
                style = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round, pathEffect = stitch),
            )
        }
        drawPath(
            seam,
            lerp(leather.thread, Color.Black, 0.12f),
            style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, pathEffect = stitch),
        )
        translate(-0.4.dp.toPx(), -0.5.dp.toPx()) {
            drawPath(
                seam,
                Color.White.copy(alpha = 0.35f),
                style = Stroke(0.8.dp.toPx(), cap = StrokeCap.Round, pathEffect = stitch),
            )
        }
    }

    private val SPINE = 34.dp

    /** How far down the cover the lace is tied. */
    private const val KNOT = 0.66f

    /** Lettering stamped in gold. */
    private fun gilt(size: Int) =
        TextStyle(
            fontFamily = K.Poppins,
            fontWeight = FontWeight.Bold,
            fontSize = size.sp,
            lineHeight = (size * 1.15f).sp,
            textAlign = TextAlign.Center,
        )

    /** Whether [name] is only initials, which are stamped larger: "KQ", "K.Q." or "K & Q". */
    internal fun initials(name: String): Boolean = name.count { it.isLetterOrDigit() } <= 3

    /** [name] on two lines, as near the same length as its words allow; null when it is one word. */
    internal fun halves(name: String): String? =
        name.indices
            .filter { name[it] == ' ' }
            .minByOrNull { abs(it * 2 - name.length) }
            ?.let { name.take(it).trim() + "\n" + name.drop(it).trim() }

    /** Whose it is, the word and the year, stamped in gold one under another. */
    private fun DrawScope.title(board: Size, whose: List<TextLayoutResult>, word: Painter, year: TextLayoutResult) {
        val middle = SPINE.toPx() + (board.width - SPINE.toPx()) / 2f
        // The name goes between the stitches: on one line if it is nearly small enough, or on two, and then to fit.
        val across = board.width - SPINE.toPx() - 72.dp.toPx()
        val name = whose.firstOrNull { it.size.width * 0.8f <= across } ?: whose.lastOrNull()
        val small = if (name == null) 1f else (across / name.size.width).coerceAtMost(1f)
        // From the tops of its capitals to the foot of its last line.
        val head = if (name == null) 0f else name.firstBaseline - CAPITAL * name.layoutInput.style.fontSize.toPx()
        val above = if (name == null) 0f else (name.lastBaseline - head) * small + 16.dp.toPx()
        val w = Size(56.dp.toPx() * 1.95f, 56.dp.toPx())
        val whole = above + w.height + 2.dp.toPx() + year.size.height
        // Above the bow, and smaller where there is little room, as on a phone on its side.
        val least = 32.dp.toPx()
        val room = size.height * KNOT - 98.dp.toPx() - least
        val fit = (room / whole).coerceIn(0.4f, 1f)
        val top = (board.height * 0.3f - whole * fit / 2f).coerceIn(least, maxOf(least, least + room - whole * fit))
        translate(middle, top) {
            scale(fit, Offset.Zero) {
                if (name != null)
                    scale(small, Offset.Zero) {
                        val n = Size(name.size.width.toFloat(), name.size.height.toFloat())
                        stamp(Rect(Offset(-n.width / 2f, -head), n)) { drawText(name, it) }
                    }
                stamp(Rect(Offset(-w.width / 2f, above), w)) {
                    with(word) { draw(w, colorFilter = ColorFilter.tint(it)) }
                }
                val y = Size(year.size.width.toFloat(), year.size.height.toFloat())
                stamp(Rect(Offset(-y.width / 2f, above + w.height + 2.dp.toPx()), y)) { drawText(year, it) }
            }
        }
    }

    /** How tall a capital is in the lettering, of its size. */
    private const val CAPITAL = 0.705f

    /** Pressed in and gilded: the far side of the dent dark, the near side light, gold in between. */
    private fun DrawScope.stamp(at: Rect, draw: DrawScope.(Color) -> Unit) {
        val deep = 1.dp.toPx()
        translate(at.left + deep, at.top + deep) { draw(Color.White.copy(alpha = 0.30f)) }
        translate(at.left - deep, at.top - deep) { draw(Color.Black.copy(alpha = 0.60f)) }
        val canvas = drawContext.canvas
        val room = at.inflate(4.dp.toPx())
        canvas.saveLayer(room, Paint())
        translate(at.left, at.top) { draw(Color.White) }
        drawRect(
            Brush.linearGradient(GOLD, at.topLeft, at.bottomRight),
            room.topLeft,
            room.size,
            blendMode = BlendMode.SrcIn,
        )
        canvas.restore()
    }

    /** The grain, which is drawn in greys, in [leather]'s dye. */
    private fun dyed(leather: Book.Leather): ColorFilter {
        val deep = 1f - leather.pale
        fun row(c: Float) = floatArrayOf(c * deep, 0f, 0f, 0f, c * leather.pale * 255f)
        val (r, g, b) = Triple(row(leather.dye.red), row(leather.dye.green), row(leather.dye.blue))
        return ColorFilter.colorMatrix(ColorMatrix(r + g + b + floatArrayOf(0f, 0f, 0f, 1f, 0f)))
    }

    /** The cover's colour, chosen from a piece of each leather. */
    @Composable
    fun Colours() {
        val grain = ImageBitmap.imageResource(R.drawable.leather)
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Words("Cover colour", 15)
                Words(Book.LEATHERS[Book.leather].name, 13, K.Soft)
            }
            Row(Modifier.fillMaxWidth().selectableGroup()) {
                Book.LEATHERS.forEachIndexed { i, leather ->
                    val on = i == Book.leather
                    val ring = K.Accent
                    val rim = K.Soft.copy(alpha = 0.55f)
                    Canvas(
                        Modifier.weight(1f)
                            .height(48.dp)
                            .clip(CircleShape)
                            .selectable(on, role = Role.RadioButton) { Book.chooseLeather(i) }
                            .semantics { contentDescription = leather.name }
                    ) {
                        val r = 16.dp.toPx()
                        clipPath(Path().apply { addOval(Rect(center, r)) }) {
                            drawImage(
                                grain,
                                srcOffset = IntOffset(300, 500),
                                srcSize = IntSize(170, 170),
                                dstOffset = IntOffset((center.x - r).roundToInt(), (center.y - r).roundToInt()),
                                dstSize = IntSize((r * 2).roundToInt() + 1, (r * 2).roundToInt() + 1),
                                colorFilter = dyed(leather),
                            )
                        }
                        // An edge, so a dark leather shows on a dark page.
                        drawCircle(rim, r, style = Stroke(1.dp.toPx()))
                        if (on) drawCircle(ring, r + 4.dp.toPx(), style = Stroke(2.5.dp.toPx()))
                    }
                }
            }
        }
    }

    /** Where the name for the cover is typed. */
    @Composable
    fun Name(value: String, onDone: () -> Unit = {}, onChange: (String) -> Unit) {
        val focus = LocalFocusManager.current
        Row(Modifier.field(K.look, KueSettings.FIELD_ROW), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = value,
                onValueChange = { onChange(it.take(Book.LONGEST)) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                keyboardOptions =
                    KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions =
                    KeyboardActions {
                        focus.clearFocus()
                        onDone()
                    },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Words("Name or initials", 15, K.Soft)
                        inner()
                    }
                },
            )
            if (value.isNotEmpty()) KueSettings.Clear(K.look) { onChange("") }
        }
    }

    /** Asked once, on the front page: whose diary it is. Given, the book shuts to show it. */
    @Composable
    fun Whose() {
        var typed by rememberSaveable { mutableStateOf("") }
        KueUpdate.Typing(typed)
        val done = {
            Book.chooseName(typed.trim())
            if (Book.name.isNotEmpty()) Book.close()
        }
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Words("Put your name on the cover.", 13, K.Soft)
            Name(typed, { if (typed.isNotBlank()) done() }) { typed = it }
            if (typed.isBlank()) Button("Not now", onClick = done) else Button("Done", main = true, onClick = done)
        }
    }

    private fun soft(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

    /**
     * The lace, tied in a bow across the cover, [u] of the way undone: the ends are pulled, the loops run out through
     * the knot, and the two halves slip away round the back of the book.
     */
    private fun DrawScope.lace(u: Float, colour: Color) {
        val d = density
        val pull = soft(u / 0.62f)
        val slip = soft((u - 0.55f) / 0.45f)
        val knot = Offset(size.width * 0.53f, size.height * KNOT)
        val loop = 84f * d * (1f - pull)
        val gone = size.width * 1.15f * slip
        // Drawn tight, each half bends sharply where it goes into the knot; let go, it eases out into a curve.
        val ease = (slip * 4f).coerceAtMost(1f)
        val bend = (22f - 15f * ease) * d
        val reach = (26f + 22f * ease) * d
        // Each half runs from the edge of the book, through the knot, to the end on the other side.
        val left =
            Path().apply {
                moveTo(-30f * d, knot.y - 8f * d)
                cubicTo(
                    knot.x * 0.35f - gone,
                    knot.y - 14f * d,
                    knot.x * 0.7f - gone,
                    knot.y - 2f * d,
                    knot.x - gone,
                    knot.y + 10f * d * slip,
                )
                cubicTo(
                    knot.x + reach - gone,
                    knot.y + bend,
                    knot.x + (26f + 30f * pull) * d - gone * 1.1f,
                    knot.y + (56f + 30f * pull) * d,
                    knot.x + (54f + 66f * pull) * d - gone * 1.25f,
                    knot.y + (112f + 72f * pull) * d,
                )
            }
        val right =
            Path().apply {
                moveTo(size.width + 30f * d, knot.y - 6f * d)
                cubicTo(
                    size.width * 0.86f + gone,
                    knot.y + 8f * d,
                    size.width * 0.7f + gone,
                    knot.y - 8f * d,
                    knot.x + gone,
                    knot.y + 10f * d * slip,
                )
                cubicTo(
                    knot.x - reach + gone,
                    knot.y + bend,
                    knot.x - (18f + 8f * pull) * d + gone * 1.1f,
                    knot.y + (66f + 22f * pull) * d,
                    knot.x - (46f - 6f * pull) * d + gone * 1.25f,
                    knot.y + (124f + 44f * pull) * d,
                )
            }
        cord(right, colour)
        tip(knot, Offset(-46f + 6f * pull, 124f + 44f * pull), Offset(-28f, 58f), gone * 1.25f)
        cord(left, colour)
        tip(knot, Offset(54f + 66f * pull, 112f + 72f * pull), Offset(28f + 36f * pull, 56f), -gone * 1.25f)
        if (loop > 3f * d) {
            cord(
                Path().apply {
                    moveTo(knot.x, knot.y)
                    cubicTo(
                        knot.x + 0.55f * loop,
                        knot.y - 1.15f * loop,
                        knot.x + 2.1f * loop,
                        knot.y - 0.5f * loop,
                        knot.x + 1.1f * loop,
                        knot.y + 0.08f * loop,
                    )
                    cubicTo(
                        knot.x + 0.75f * loop,
                        knot.y + 0.28f * loop,
                        knot.x + 0.3f * loop,
                        knot.y + 0.16f * loop,
                        knot.x,
                        knot.y,
                    )
                },
                colour,
            )
            cord(
                Path().apply {
                    moveTo(knot.x, knot.y)
                    cubicTo(
                        knot.x - 0.5f * loop,
                        knot.y - 1.2f * loop,
                        knot.x - 2.05f * loop,
                        knot.y - 0.62f * loop,
                        knot.x - 1.15f * loop,
                        knot.y + 0.06f * loop,
                    )
                    cubicTo(
                        knot.x - 0.8f * loop,
                        knot.y + 0.3f * loop,
                        knot.x - 0.3f * loop,
                        knot.y + 0.18f * loop,
                        knot.x,
                        knot.y,
                    )
                },
                colour,
            )
        }
        val tied = 1f - soft(slip * 9f)
        if (tied > 0.02f) {
            val r = 9f * d * tied
            cord(
                Path().apply {
                    moveTo(knot.x - r * 0.7f, knot.y - r * 1.05f)
                    cubicTo(
                        knot.x + r * 1.1f,
                        knot.y - r * 0.9f,
                        knot.x + r * 1.1f,
                        knot.y + r * 0.9f,
                        knot.x - r * 0.2f,
                        knot.y + r * 1.25f,
                    )
                },
                colour,
                14f * tied,
            )
        }
    }

    /** One length of the lace: a round cord, its shadow on the leather and the light along its top. */
    private fun DrawScope.cord(path: Path, colour: Color, wide: Float = 9f) {
        val d = density
        fun line(c: Color, width: Float, dx: Float = 0f, dy: Float = 0f) =
            translate(dx * d, dy * d) {
                drawPath(path, c, style = Stroke(width * d, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        line(Color.Black.copy(alpha = 0.10f), wide + 9f, 3f, 7f)
        line(Color.Black.copy(alpha = 0.16f), wide + 4f, 2.5f, 5.5f)
        line(Color.Black.copy(alpha = 0.30f), wide, 2f, 4f)
        line(lerp(colour, Color.Black, 0.55f), wide)
        line(colour, wide - 2.6f, -0.3f, -0.5f)
        line(lerp(colour, Color.White, 0.28f), wide * 0.34f, -0.8f, -1.4f)
        line(lerp(colour, Color.White, 0.55f).copy(alpha = 0.7f), 0.9f, -1f, -2f)
    }

    /** The metal tip at a lace's end, [end] dp from the knot and pointing away from [before]. */
    private fun DrawScope.tip(knot: Offset, end: Offset, before: Offset, move: Float) {
        val d = density
        val at = Offset(knot.x + end.x * d + move, knot.y + end.y * d)
        val turn = Math.toDegrees(atan2(end.y - before.y, end.x - before.x).toDouble()).toFloat()
        rotate(turn, at) {
            val long = Size(17f * d, 7.4f * d)
            val from = Offset(at.x - 5f * d, at.y - long.height / 2f)
            drawRoundRect(Color.Black.copy(alpha = 0.35f), from + Offset(3f * d, 3f * d), long, CornerRadius(3f * d))
            drawRoundRect(
                Brush.verticalGradient(listOf(GOLD[0], GOLD[1], Color(0xFF7A5417)), from.y, from.y + long.height),
                from,
                long,
                CornerRadius(3f * d),
            )
        }
    }
}
