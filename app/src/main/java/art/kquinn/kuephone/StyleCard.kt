// v2026.12.26
package art.kquinn.kuephone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * How something on the home screen looks, chosen on the page itself: its fill, its border, its signs, its words and its
 * corners, a part at a time, and each choice seen on it at once. The dock and the page have theirs too.
 */
object StyleCard {
    private enum class Part(val word: String) {
        KIND("Kind"),
        FILL("Fill"),
        EDGE("Border"),
        SIGN("Icon"),
        TEXT("Words"),
        SHAPE("Shape"),
    }

    /** The part showing. It stays from one thing to the next, so the same part of each can be set in turn. */
    private var part by mutableStateOf(Part.FILL)

    /** Which row of colours has the whole range of them in its place, by its name; null: none. */
    private var ranging by mutableStateOf<String?>(null)

    /** The home screen before all of a kind were made the same, and after, for putting it back. */
    private var before by mutableStateOf<Pair<Layout, Layout>?>(null)

    /** Where a button's name goes. */
    private val PUTS = listOf("No name", "If it fits", "Beside", "Under")

    private val BATTERIES = listOf("Circle" to 0, "Bars" to 3, "Battery" to 1, "Number" to 2)

    /** The corners there are, from none to all round. */
    private val SHAPES = listOf("Sharp" to 4, "Slight" to 2, "Rounded" to 0, "Rounder" to 3, "Round" to 1)

    internal val NO_FILL = listOf(Paint.NONE to "None", Paint.BOX to "Kue", Paint.LIGHTER to "Lighter")
    private val NO_EDGE = listOf(Paint.NONE to "None", Paint.BOX to "Kue")
    internal val OWN_INK = listOf(Paint.OWN to "Its own")

    @Composable
    fun Show(id: Int) {
        when (id) {
            Styles.DOCK -> Dock()
            Styles.PAGE -> Page()
            else -> Thing(id)
        }
    }

    /** The parts to choose from, and the one showing. */
    @Composable
    private fun parts(all: List<Part>, name: (Part) -> String = { it.word }): Part {
        val at = part.takeIf { it in all } ?: all.first()
        Styles.Chips(all.map(name), all.indexOf(at)) {
            part = all[it]
            ranging = null
        }
        return at
    }

    /** Anything on a page or in the dock that is held to size it. */
    @Composable
    private fun Thing(id: Int) {
        val layout = Store.layout
        val row = id == Styles.SEARCH
        if (!row && layout.slotOf(id) == null) {
            LaunchedEffect(id) { Styles.open = null }
            return
        }
        val key = layout.panelWidgets[id]
        val wear = layout.wearOf(id)
        val inBox = layout.boxOf(id) != null
        val s = layout.styleFor(id)
        val now = s.settled(wear, inBox)
        val apps = key == Panels.ROWS || key == Panels.APPS
        fun set(change: (PanelStyle) -> PanelStyle) = Store.update { it.withStyle(id, change).levelDock(id) }
        val kinds = key == Panels.BATTERY || key == Panels.DIARY || key == Panels.TIME
        val all =
            Part.entries.filter { p ->
                when (p) {
                    Part.KIND -> kinds
                    Part.SIGN,
                    Part.TEXT -> key != null || row
                    else -> true
                }
            }
        val context = LocalContext.current
        val name = if (row) "Search bar" else remember(id, key) { KueCard.titleOf(id, context) }
        Styles.Offered(name) {
            Functions.behind(key)?.let { b ->
                KueSettings.Go(b.name, b.now, K.look) {
                    Styles.open = null
                    Nav.resizing = null
                    Nav.sheet = b.sheet
                }
            }
            when (parts(all) { if (it == Part.SIGN && (wear != Wear.SMALL)) "Icons" else it.word }) {
                Part.KIND -> if (key != null) Kinds(key, id, s, inBox) { set(it) }
                Part.FILL -> Fill(now) { set(it) }
                Part.EDGE -> Edge(now) { set(it) }
                Part.SIGN ->
                    if (apps) Icons(id, s)
                    else {
                        Colours(s.ink, OWN_INK) { c -> set { it.copy(ink = c) } }
                        if (wear != Wear.BOX && !row && ranging == null) {
                            Steps("Size", s.size, 50, 160) { n -> set { it.copy(size = n) } }
                            if (wear == Wear.SMALL && key != null && Functions.drawn(key))
                                Drawings(Functions.iconOf(key), s.sign) { d -> set { it.copy(sign = d) } }
                        }
                    }
                Part.TEXT -> {
                    Colours(s.text, OWN_INK) { c -> set { it.copy(text = c) } }
                    when {
                        ranging != null -> {}
                        apps -> Names(id, s)
                        key == Panels.TOOLS -> {
                            val bar = layout.barFor(id)
                            Styles.Chips(Bar.NAMES, bar.names) { Bar.named(id, it) }
                            if (bar.names > 0) Steps("Size", s.letters, 70, 160) { n -> set { it.copy(letters = n) } }
                        }
                        wear == Wear.SMALL -> {
                            Styles.Chips(PUTS, if (s.word) 1 + s.put else 0) { n ->
                                set { it.copy(word = n > 0, put = (n - 1).coerceAtLeast(0)) }
                            }
                            Steps("Size", s.letters, 60, 160) { n -> set { it.copy(letters = n) } }
                        }
                    }
                }
                Part.SHAPE -> Shapes(s.shape, round = wear != Wear.BOX) { n -> set { it.copy(shape = n) } }
            }
            Foot(id, key, inBox)
        }
    }

    /** Two things to press at its foot, one under the other where big letters leave no room for both. */
    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Ends(content: @Composable () -> Unit) =
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { content() }

    /** Back to how it came; and every other of its kind like this one. */
    @Composable
    private fun Foot(id: Int, key: String?, inBox: Boolean) {
        val layout = Store.layout
        val small = layout.small(id)
        // A bar's names are its own, with what is on it, and go back too.
        val bar = if (key == Panels.TOOLS) layout.barFor(id) else null
        val names = bar?.let { Bar.usual(it.box).names }
        Ends {
            if (id in layout.panelStyles || bar?.names != names)
                Button("As it came", icon = PhoneIcons.UNDO) {
                    if (names != null) Bar.named(id, names)
                    Store.update { it.copy(panelStyles = it.panelStyles - id) }
                }
            else Spacer(Modifier.width(1.dp))
            val undo = before?.takeIf { it.second === layout }?.first
            if (undo != null) Button("Put them back", main = true) { Store.update { undo } }
            else if (small || key == null || !inBox)
                Button(if (small) "Same on all buttons" else "Same on all boxes") {
                    val was = Store.layout
                    Store.update { it.alikeAs(id) }
                    before = was to Store.layout
                }
        }
    }

    @Composable
    private fun Fill(now: PanelStyle, set: ((PanelStyle) -> PanelStyle) -> Unit) {
        Colours(now.fill, NO_FILL) { c -> set { it.copy(fill = c) } }
        if (now.fill != Paint.NONE && ranging == null)
            Steps("Strength", now.solid, 10, 100) { n -> set { it.copy(fill = now.fill, solid = n) } }
    }

    @Composable
    private fun Edge(now: PanelStyle, set: ((PanelStyle) -> PanelStyle) -> Unit) {
        Colours(now.edge, NO_EDGE) { c -> set { it.copy(edge = c) } }
        if (now.edge == Paint.NONE || ranging != null) return
        val wide = if (now.wide > 0) now.wide else if (now.edge == Paint.BOX) 1 else 2
        Steps("Thickness", wide, 1, 8, by = 1, unit = "") { n -> set { it.copy(edge = now.edge, wide = n) } }
    }

    /** How the battery is drawn, or which of its two ways the diary and the time are. */
    @Composable
    private fun Kinds(
        key: String,
        id: Int,
        s: PanelStyle,
        inBox: Boolean,
        set: ((PanelStyle) -> PanelStyle) -> Unit,
    ) {
        val has = Store.layout.roomOf(id, Store.wide)
        when (key) {
            Panels.BATTERY ->
                Styles.Pictures(
                    BATTERIES.map { it.first },
                    BATTERIES.indexOfFirst { it.second == s.face },
                    { n -> set { it.copy(face = BATTERIES[n].second) } },
                ) { n ->
                    Mini(key, id, s.copy(face = BATTERIES[n].second), inBox, has)
                }
            Panels.DIARY ->
                Styles.Pictures(
                    listOf("The week", "What is on"),
                    Styles.way(key),
                    { Phone.chooseDiaryList(it == 1) },
                ) { n ->
                    Mini(key, id, s, inBox, has, way = n)
                }
            Panels.TIME ->
                Styles.Pictures(listOf("Alarm clock", "None"), Styles.way(key), { Phone.chooseClockAlarm(it == 0) }) { n
                    ->
                    Mini(key, id, s, inBox, has, way = n)
                }
        }
    }

    /**
     * [key] as it would look in style [s]: something small in the size of the picture, anything else at the size it
     * [has] now, drawn down to fit.
     */
    @Composable
    private fun Mini(key: String, id: Int, s: PanelStyle, inBox: Boolean, has: Room, way: Int = Styles.way(key)) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (key in Panels.BUTTONS) {
                val wide = maxWidth.value.toInt()
                KueCard.Standalone(key, wide, Modifier, id = id, inBox = inBox, still = true, style = s)
                return@BoxWithConstraints
            }
            val by = minOf(maxWidth.value / has.w, maxHeight.value / has.h, 1f)
            Box(
                Modifier.requiredSize(has.w.dp, has.h.dp).graphicsLayer {
                    scaleX = by
                    scaleY = by
                }
            ) {
                KueCard.Standalone(
                    key,
                    has.w.toInt(),
                    Modifier,
                    id = id,
                    inBox = inBox,
                    still = true,
                    style = s,
                    way = way,
                )
            }
        }
    }

    // The apps in a box

    /** How big the icons in a box of apps are, and how many to a row. */
    @Composable
    internal fun Icons(id: Int, s: PanelStyle) {
        val rows = Store.layout.panelWidgets[id] == Panels.ROWS
        // As they show: pulled in, they are smaller than was asked for.
        val now = if (rows) RowsView.sizeNow else s.size
        val wide = Store.layout.roomOf(id, Store.wide).w
        val across =
            if (s.across > 0) s.across
            else if (rows) RowsView.across else AppsBox.usual(wide, iconAt(minOf(now, 100)))
        Steps("Icon size", now, LEAST_SIZE, if (rows) RowsView.sizeMost else widest(wide, across), by = 5) { n ->
            val was = Store.layout
            Store.update { it.withIcons(id, n, Store.grid) }
            if (n > now && Store.layout == was) Ui.say("This page is full. Pull another box in to make room.")
        }
        Steps("Across", across, 2, 9, by = 1, unit = "") { n ->
            Store.update { l -> l.withStyle(id) { it.copy(across = n) } }
        }
    }

    /** What the names under them do as the icons get smaller. */
    @Composable
    internal fun Names(id: Int, s: PanelStyle) {
        if (!Phone.labels) {
            KueSettings.Toggle("Names on the home screen", "", false, K.look) { Phone.chooseLabels(it) }
            return
        }
        fun set(change: (PanelStyle) -> PanelStyle) = Store.update { it.withNames(id, Store.grid, change) }
        Styles.Chips(listOf("Same size", "Shrink too", "None"), if (!s.word) 2 else if (s.shrinks) 1 else 0) { n ->
            set { it.copy(word = n < 2, shrinks = n == 1) }
        }
        if (s.word) Steps("Name size", s.letters, 70, 130) { n -> set { it.copy(letters = n) } }
    }

    // The dock, and the page

    /** The dock's icons ready to be pulled bigger or smaller, or stepped. */
    fun sizeDock() {
        part = Part.SIGN
        ranging = null
        Styles.dress(Styles.DOCK)
    }

    /** Whether the dock has its frame, to pull its icons bigger or smaller by. */
    val dockSizes: Boolean
        get() = Styles.open == Styles.DOCK && part == Part.SIGN && Store.layout.dock.any { it !is Gap }

    @Composable
    private fun Dock() {
        val s = Store.layout.styleFor(Styles.DOCK)
        val now = Styles.dockStyle()
        fun set(change: (PanelStyle) -> PanelStyle) = Store.update { it.withStyle(Styles.DOCK, change) }
        Styles.Offered("Dock") {
            val all = listOf(Part.KIND, Part.SIGN, Part.FILL, Part.EDGE, Part.TEXT, Part.SHAPE)
            when (parts(all) { if (it == Part.TEXT) "Names" else if (it == Part.SIGN) "Icons" else it.word }) {
                Part.SIGN -> {
                    Steps("Icon size", Phone.dockIconPct, Phone.DOCK_ICONS.first, Phone.DOCK_ICONS.last, by = 5) {
                        Phone.sizeDockIcons(it)
                    }
                    Words("Or pull the dock's top edge up or down.", 13, K.Soft)
                }
                Part.FILL -> Fill(now) { set(it) }
                Part.EDGE -> Edge(now) { set(it) }
                Part.TEXT -> {
                    KueSettings.Toggle("Names under its apps", "", Phone.dockNames, K.look) {
                        Phone.chooseDockNames(it)
                    }
                    if (Phone.dockNames) Colours(s.text, OWN_INK) { c -> set { it.copy(text = c) } }
                }
                Part.SHAPE -> Shapes(s.shape, round = false) { n -> set { it.copy(shape = n) } }
                else ->
                    Styles.Chips(listOf("To the edges", "A box"), if (Phone.dockStyle == 3) 0 else 1) {
                        if (it == 0) Phone.chooseDockStyle(3) else if (Phone.dockStyle == 3) Phone.chooseDockStyle(0)
                    }
            }
            if (Styles.DOCK in Store.layout.panelStyles || Phone.dockIconPct != 100)
                Row {
                    Button("As it came", icon = PhoneIcons.UNDO) {
                        Phone.sizeDockIcons(100)
                        Store.update { it.copy(panelStyles = it.panelStyles - Styles.DOCK) }
                    }
                }
        }
    }

    /** The names under the apps on the pages, how big the icons are, and the gap between the boxes. */
    @Composable
    private fun Page() {
        val s = Store.layout.styleFor(Styles.PAGE)
        Styles.Offered("Pages") {
            val all = listOf(Part.TEXT, Part.SIGN, Part.FILL, Part.SHAPE)
            when (
                parts(all) {
                    when (it) {
                        Part.TEXT -> "Names"
                        Part.SIGN -> "Icons"
                        Part.FILL -> "Dots"
                        else -> "Gaps"
                    }
                }
            ) {
                Part.TEXT -> {
                    Colours(s.text, OWN_INK) { c ->
                        Store.update { l -> l.withStyle(Styles.PAGE) { it.copy(text = c) } }
                    }
                    if (ranging == null)
                        Styles.Chips(
                            listOf("None", "Small", "Medium", "Large"),
                            if (Phone.labels) Phone.labelSize + 1 else 0,
                        ) {
                            Phone.chooseLabels(it > 0)
                            if (it > 0) Phone.chooseLabelSize(it - 1)
                        }
                }
                Part.SIGN -> KueSettings.Scale("Icon size", 7, Phone.iconStep, K.look) { Phone.chooseIconStep(it) }
                Part.FILL -> NoticeDots()
                else ->
                    Steps("Gap between boxes", Phone.gapUnderDp, 0, 24, by = 2, unit = "") { Phone.chooseBoxGap(it) }
            }
            Ends {
                fun go(to: () -> Unit) {
                    Styles.open = null
                    Nav.resizing = null
                    to()
                }
                Button("Rows and sizes", icon = PhoneIcons.RESIZE) { go { Nav.sheet = Sheet.Arrange() } }
                Button("Themes", icon = KueSettings.Icons.GEAR) {
                    go {
                        Nav.settingsAt = "look"
                        Nav.settings = true
                    }
                }
            }
        }
    }

    /** The circles on apps with something new: a number or just a dot, and their colour. */
    @Composable
    private fun NoticeDots() {
        val context = LocalContext.current
        if (ranging == null)
            Styles.Chips(listOf("No dots", "Number", "Dot"), if (Phone.dots) 1 + Phone.dotStyle else 0) { n ->
                Phone.chooseDots(n > 0)
                if (n > 0) Phone.chooseDotStyle(n - 1)
            }
        if (!Phone.dots) return
        Colours(Phone.dotColour, emptyList()) { Phone.chooseDotColour(it) }
        if (!Dots.allowed(context)) Button("Allow notification access for them", main = true) { Dots.ask(context) }
    }

    // What a part is chosen from

    /**
     * A row of colours that slides along, each over its name: [first] what isn't one, then a way to the whole range of
     * them, then the likeliest. One picked out of the range has a place of its own in the row. [of]: what they are the
     * colours of, where there is more than one row of them.
     */
    @Composable
    internal fun Colours(now: Long, first: List<Pair<Long, String>>, of: String = "", onPick: (Long) -> Unit) {
        if (ranging == of) {
            Range(now, onPick)
            return
        }
        // The two that go with the page's own colours are among them by name.
        val at = if (now == Paint.YELLOW) Paint.ALL[0].first else if (now == Paint.BLUE) Paint.ALL[1].first else now
        val rest = Paint.ALL + (Paint.WALL to "Wallpaper")
        val own = if ((first + rest).none { it.first == at }) listOf(at to "Yours") else emptyList()
        val slide = rememberScrollState()
        val step = with(LocalDensity.current) { SWATCH.dp.toPx() }
        // The one it has is in view to start with.
        LaunchedEffect(Unit) {
            val n = first.size + 1 + (own + rest).indexOfFirst { it.first == at }
            slide.scrollTo(((n - 4) * step).toInt().coerceAtLeast(0))
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(slide)) {
            for ((c, name) in first) Swatch(name, c == at, { onPick(c) }) { Dab(c) }
            Swatch("Any", false, { ranging = of }) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(Brush.sweepGradient(WHEEL)))
            }
            for ((c, name) in own + rest) Swatch(name, c == at, { onPick(c) }) { Dab(c) }
        }
    }

    private const val SWATCH = 50
    private val WHEEL = (0..6).map { Color.hsv(it * 60f % 360f, 0.75f, 1f) }

    @Composable
    private fun Swatch(name: String, on: Boolean, onTap: () -> Unit, dab: @Composable () -> Unit) {
        Column(
            Modifier.widthIn(min = SWATCH.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.RadioButton, onClickLabel = name, onClick = onTap)
                .semantics { selected = on }
                .padding(horizontal = 3.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(38.dp).then(if (on) Modifier.border(2.dp, K.Accent, CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                dab()
            }
            Styles.Label(name, 12f, if (on) K.Accent else K.Soft, line = 1.4f)
        }
    }

    /** One colour, round: none is a ring struck through, and its own half and half. */
    @Composable
    private fun Dab(c: Long) {
        val ring = K.Ink.copy(alpha = 0.35f)
        val soft = K.Soft
        val halves = K.Accent to K.Ink
        val fill = Paint.of(c)
        Canvas(Modifier.size(28.dp)) {
            val u = 1.dp.toPx()
            val r = size.minDimension / 2 - u
            when (c) {
                Paint.NONE -> {
                    drawCircle(soft, r - u, style = Stroke(2 * u))
                    drawLine(
                        soft,
                        Offset(size.width * 0.22f, size.height * 0.78f),
                        Offset(size.width * 0.78f, size.height * 0.22f),
                        2 * u,
                        StrokeCap.Round,
                    )
                }
                Paint.OWN -> {
                    val box = Size(r * 2, r * 2)
                    drawArc(halves.first, 90f, 180f, true, Offset(u, u), box)
                    drawArc(halves.second, -90f, 180f, true, Offset(u, u), box)
                }
                else -> {
                    if (fill != null) drawCircle(fill, r)
                    drawCircle(ring, r, style = Stroke(u))
                }
            }
        }
    }

    /** Every colour there is to choose, greys along the top and pale to dark down it. */
    @Composable
    private fun Range(now: Long, onPick: (Long) -> Unit) {
        DisposableEffect(Unit) { onDispose { ranging = null } }
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))) {
                for (shade in 0 until Paint.SHADES) Row(Modifier.fillMaxWidth()) {
                    for (hue in 0 until Paint.HUES) {
                        val c = remember(hue, shade) { Paint.ranged(hue, shade) }
                        val colour = Color(c.toInt())
                        Box(
                            Modifier.weight(1f)
                                .height(28.dp)
                                .background(colour)
                                .then(if (c == now) Modifier.border(3.dp, Paint.against(colour)) else Modifier)
                                .clickable(role = Role.RadioButton, onClickLabel = "Colour") { onPick(c) }
                                .semantics { contentDescription = "Colour" }
                        )
                    }
                }
            }
            Button("Fewer colours", icon = KueSettings.Icons.BACK) { ranging = null }
        }
    }

    /** A size with − and + either side of it, [by] at a time. */
    @Composable
    internal fun Steps(
        label: String,
        now: Int,
        from: Int,
        to: Int,
        by: Int = 10,
        unit: String = "%",
        onPick: (Int) -> Unit,
    ) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            Words(label, 15, modifier = Modifier.weight(1f))
            Step(KueSettings.Icons.MINUS, "$label, less", now > from) { onPick((now - by).coerceAtLeast(from)) }
            Box(Modifier.width(54.dp), contentAlignment = Alignment.Center) {
                Words(now.toString() + unit, 15, bold = true)
            }
            Step(KueSettings.Icons.PLUS, "$label, more", now < to) { onPick((now + by).coerceAtMost(to)) }
        }
    }

    @Composable
    private fun Step(sign: String, label: String, can: Boolean, onTap: () -> Unit) {
        Box(
            Modifier.size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = label) { if (can) onTap() }
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(sign, 20.dp, if (can) K.Ink else K.Soft.copy(alpha = 0.4f), 2.2f)
        }
    }

    /** The corners, each on a small box; all [round] only for what can be a pill or a circle. */
    @Composable
    private fun Shapes(now: Int, round: Boolean, onPick: (Int) -> Unit) {
        val all = if (round) SHAPES else SHAPES.dropLast(1)
        Styles.Pictures(all.map { it.first }, all.indexOfFirst { it.second == now }, { onPick(all[it].second) }) { n ->
            val shape = Styles.shapeOf(PanelStyle(shape = all[n].second))
            Box(Modifier.size(48.dp, 38.dp).background(K.Raised, shape).border(1.5.dp, K.Soft, shape))
        }
    }

    /** Other drawings it can have in place of its [own], in a row that slides along. */
    @Composable
    internal fun Drawings(own: String, now: String, onPick: (String) -> Unit) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            for (d in listOf(own) + Covers.signs.filter { it != own }) {
                val on = d == now.ifEmpty { own }
                Box(
                    Modifier.size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.RadioButton, onClickLabel = "Drawing") {
                            onPick(if (d == own) "" else d)
                        }
                        .semantics { selected = on },
                    contentAlignment = Alignment.Center,
                ) {
                    KueSettings.Icon(d, 24.dp, if (on) K.Accent else K.Ink)
                }
            }
        }
    }
}
