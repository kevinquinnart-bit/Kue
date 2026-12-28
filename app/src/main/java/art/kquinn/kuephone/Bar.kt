// v2026.12.26
package art.kquinn.kuephone

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import art.kquinn.kuephone.KueCard.cardTap
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/** One thing on a bar: what it is, and a colour and a drawing of its own where it has been given them. */
data class BarItem(val key: String, val ink: Long = Paint.OWN, val sign: String = "")

/**
 * What a bar has on it: the search box at its start when [box], and then [items]. [names]: 0 none, 1 beside their
 * signs, 2 under them. [lines]: a thin upright line where the search box ends (0), between them all (1), or nowhere
 * (2).
 */
data class BarSet(val box: Boolean, val items: List<BarItem>, val names: Int = 0, val lines: Int = 0) {
    fun toJson(): JSONObject =
        JSONObject()
            .put("box", box)
            .put("names", names)
            .put("lines", lines)
            .put(
                "items",
                JSONArray(items.map { JSONObject().put("k", it.key).put("c", it.ink).put("s", it.sign) }),
            )

    operator fun contains(key: String): Boolean = items.any { it.key == key }

    /** [key] put on at its end, or taken off when it is on it. */
    fun flipped(key: String): BarSet =
        copy(items = if (key in this) items.filter { it.key != key } else items + BarItem(key))

    /**
     * The lines its buttons are in, [wide] by [tall] dp: one, the buttons closer together the more there are and the
     * search box down to its sign; or two in a bar tall enough. Signs alone are in whichever has them bigger; with
     * their names, two once one is too full to have them a finger apart. The search box counts for as many of them as
     * it is wide, so the two are as full as each other.
     */
    fun inLines(wide: Float, tall: Float): List<List<BarItem>> {
        val each = if (names == 1) 84f else if (names == 2) 50f else 40f
        val n = items.size
        if (tall < Bar.TWO_LINES || n < 4) return listOf(items)
        if (names > 0 && (if (box) Bar.SIGN else 0f) + n * each <= wide) return listOf(items)
        val head = if (box) Bar.HEAD else 0f
        val first = ((n * each - head) / 2 / each + 0.5f).toInt().coerceIn(0, ((wide - head) / each).toInt())
        val two = listOf(items.take(first), items.drop(first))
        return if (names == 0 && signIn(listOf(items), wide, tall) >= signIn(two, wide, tall)) listOf(items) else two
    }

    /**
     * How big its signs are in [lines] of them, [wide] by [tall] dp in all: they grow with it, every one the same, as
     * far as they have the room side by side.
     */
    fun signIn(lines: List<List<BarItem>>, wide: Float, tall: Float, by: Float = 1f): Float {
        val each = tall / lines.size
        val across =
            lines
                .mapIndexed { i, l ->
                    val n = maxOf(1, l.size)
                    if (!box || i > 0) wide / n - 4f
                    // The search box's own sign has to have the room for being as big as they are.
                    else minOf((wide - Bar.SIGN) / n - 4f, (wide - Bar.BESIDE - 4f * n) / (n + 1))
                }
                .min()
        val under = if (names == 2) Bar.UNDER * 1.3f * Bar.grown(each) else 0f
        return minOf(Bar.OWN[names] * by * Bar.grown(each), each - 8f - under, across)
    }

    /**
     * The height nearest to [tall] dp at which its signs, by themselves, are as big as a bar that tall has them: pulled
     * taller than the room side by side lets them grow, it goes on to where a second line lets them, or no further.
     */
    fun filled(wide: Float, tall: Float): Float {
        if (names > 0 || items.isEmpty() || tall <= Bar.DP) return tall
        fun full(t: Float): Boolean {
            val lines = inLines(wide, t)
            return signIn(lines, wide, t) >= Bar.OWN[0] * Bar.grown(t / lines.size) - 1f
        }
        val most = minOf(tall, Bar.most(this).toFloat())
        if (full(most)) return most
        return (Bar.DP..Bar.most(this))
            .map { it.toFloat() }
            .filter { it <= Bar.DP || full(it) }
            .minBy { abs(it - tall) }
    }

    companion object {
        fun fromJson(o: JSONObject): BarSet {
            val a = o.optJSONArray("items") ?: JSONArray()
            val all = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            return BarSet(
                o.optBoolean("box", true),
                all.map { BarItem(it.optString("k"), it.optLong("c"), it.optString("s")) }
                    .filter { Bar.known(it.key) }
                    .distinctBy { it.key }
                    .take(Bar.FULL),
                o.optInt("names").coerceIn(0, 2),
                o.optInt("lines").coerceIn(0, 2),
            )
        }
    }
}

/** What bar [id] has on it. */
fun Layout.barFor(id: Int): BarSet = bars[id] ?: Bar.usual(Phone.searchBar)

fun Layout.withBar(id: Int, change: (BarSet) -> BarSet): Layout = copy(bars = bars + (id to change(barFor(id))))

/**
 * A bar of buttons across a page: the search box, and then whatever is wanted at hand, a button for any job the phone
 * does, a reading, a person, an app or a folder.
 */
object Bar {
    /** The search engine's own page. */
    const val ENGINE = "engine"
    private const val APP = "a:"
    private const val FOLDER = "f:"

    /** How tall it starts, in dp; the most it can be pulled to, with one line of buttons and with two. */
    const val DP = 44
    private const val MOST = 96
    private const val MOST_OF_TWO = 160

    /** How tall it has to be, inside, for two lines. */
    const val TWO_LINES = 72f

    /** From this tall, inside, names go under their signs. */
    private const val TALL = 66f

    /** How wide the search box is at the least: with its word, and down to just its sign. */
    const val HEAD = 104f
    const val SIGN = 52f

    /** What there is round the search box's sign, where that is all there is of it. */
    internal const val BESIDE = 18f

    /** How big a sign is on a bar as it starts, by how the names are shown ([BarSet.names]), and a name under one. */
    internal val OWN = listOf(24f, 22f, 20f)
    internal const val UNDER = 11.5f

    /** How many times as big what is on a line [tall] dp is as on a bar as it starts. */
    internal fun grown(tall: Float): Float = (tall / 40f).coerceIn(1f, 4f)

    /** The most it holds. */
    const val FULL = 16

    /** How big a name beside its sign is as it starts. */
    private const val NAME = 14.5f

    /** How much of a line each of its buttons takes beside the search box while there is room, in dp. */
    private const val EACH = 48f

    val NAMES = listOf("No names", "Beside", "Under")
    private val LINES = listOf("After the search box", "Between them all", "None")

    /** What it comes with: the search box with three signs after it, or [search] off three buttons by name. */
    fun usual(search: Boolean): BarSet =
        if (search) BarSet(true, listOf(ENGINE, Panels.CAMERA, Panels.SETTINGS).map { BarItem(it) })
        else
            BarSet(
                false,
                listOf(Panels.SEARCH, Panels.CAMERA, Panels.SETTINGS).map { BarItem(it) },
                names = 1,
                lines = 1,
            )

    fun known(key: String): Boolean =
        key == ENGINE || key in Panels.BUTTONS || key.startsWith(APP) || key.startsWith(FOLDER)

    /** The most a bar with [bar] on it can be pulled to, in dp. */
    fun most(bar: BarSet): Int = if (bar.items.size < 4) MOST else MOST_OF_TWO

    fun set(id: Int, change: (BarSet) -> BarSet) = Store.update { it.withBar(id, change) }

    /** Its names shown another way; there may be room for fewer to a line then. */
    fun named(id: Int, n: Int) = Store.update { l ->
        l.withBar(id) { it.copy(names = n) }.roomForBar(id, Store.grid, Store.wide)
    }

    private fun engine(): String = Search.ENGINES[Phone.searchEngine].first

    fun name(key: String): String =
        when {
            key == ENGINE -> engine()
            key.startsWith(APP) -> Apps.labelOf(key.removePrefix(APP))
            key.startsWith(FOLDER) -> Store.layout.folder(key.removePrefix(FOLDER))?.name ?: "Folder"
            else -> Panels.name(key)
        }

    /** Whether what it opens is still on the phone. */
    private fun here(key: String): Boolean =
        when {
            key.startsWith(APP) ->
                key.removePrefix(APP).let { !Apps.loaded || Apps.byKey[it] != null || Pins.isPin(it) }
            key.startsWith(FOLDER) -> Store.layout.folder(key.removePrefix(FOLDER)) != null
            else -> true
        }

    private fun search() {
        Drawer.searchFirst = true
        Drawer.webFirst = true
        Nav.drawer = true
    }

    /** Bar [id] in style [s], filling the place it has. [still]: only a picture of it. */
    @Composable
    fun Show(id: Int, s: PanelStyle, inBox: Boolean, still: Boolean, bar: BarSet = Store.layout.barFor(id)) {
        val here = bar.copy(items = bar.items.filter { here(it.key) })
        // Its last is a little in from its end, and its first too when that isn't the search box; more where it is
        // round.
        val end = if (s.shape == 1) 10.dp else 6.dp
        BoxWithConstraints(
            with(Styles) { Modifier.fillMaxSize().dressed(s, Wear.BAR, inBox) }
                .padding(start = if (here.box) 0.dp else end, end = end)
        ) {
            val wide = maxWidth.value
            // Beside their signs names take all the width there is; in a bar with the height for it they go under them,
            // so the signs can grow.
            val shown = if (here.names == 1 && maxHeight.value >= TALL) here.copy(names = 2) else here
            val lines = shown.inLines(wide, maxHeight.value)
            val tall = maxHeight.value / lines.size
            val sign = shown.signIn(lines, wide, maxHeight.value, s.size / 100f)
            Styles.Inked(s, Wear.BAR, inBox) {
                if (!shown.box && shown.items.isEmpty())
                    Box(
                        Modifier.fillMaxSize()
                            .then(
                                if (still) Modifier
                                else Modifier.cardTap("Choose its buttons") { Nav.sheet = Sheet.BarEdit(id) }
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Words("Tap to choose its buttons", 15, Pen.cue)
                    }
                else
                    Column(Modifier.fillMaxSize()) {
                        lines.forEachIndexed { n, line ->
                            Row(
                                Modifier.fillMaxWidth().weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Line(shown, line, shown.box && n == 0, s, wide, tall, sign, still)
                            }
                        }
                    }
            }
        }
    }

    /** One line of it: the search box at its start when [box], and [items]. */
    @Composable
    private fun RowScope.Line(
        bar: BarSet,
        items: List<BarItem>,
        box: Boolean,
        s: PanelStyle,
        wide: Float,
        tall: Float,
        sign: Float,
        still: Boolean,
    ) {
        val names = bar.names
        val head = if (box) maxOf(SIGN, sign + BESIDE) else 0f
        val room = wide - head
        val large = s.size / 100f
        val said = s.letters / 100f
        // By their names, each as wide as its own asks for; when those don't fit, only the signs.
        val widths = items.map { Styles.wide(name(it.key)) }
        fun asked(by: Float) = widths.map {
            (OWN[1] * large * by).coerceAtMost(tall - 8f) + 18f + it * NAME * said * by
        }
        // What is on it grows with it, its names too, as far as those fit.
        val grows =
            grown(tall).let { g ->
                if (names != 1) g
                else
                    generateSequence(g) { it - 0.05f }.takeWhile { it > 1f }.firstOrNull { asked(it).sum() <= room }
                        ?: 1f
            }
        val asks = asked(grows)
        val beside = names == 1 && asks.sum() <= room
        // Under them, all the size the longest has room for.
        val under = (room / items.size.coerceAtLeast(1) - 6f) / (widths.maxOrNull() ?: 1f).coerceAtLeast(0.1f)
        val word = if (names == 1) NAME * said * grows else minOf(UNDER * said * grows, maxOf(under, 10f))
        val big = if (beside) (OWN[1] * large * grows).coerceAtMost(tall - 8f) else sign
        val each =
            if (box) minOf(maxOf(if (names == 2) 60f else EACH, big + 10f), room / items.size.coerceAtLeast(1)) else 0f
        if (box) {
            val left = wide - (if (beside) asks.sum() else each * items.size)
            val glass = minOf(22f * large * grown(tall), tall - 8f, maxOf(head - BESIDE, (left - 28f) * 0.4f))
            // Its word is as big as what is left for it lets it be.
            val text = minOf(15f * said * grown(tall), (left - 28f - glass) / Styles.wide("Search"))
            Row(
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .then(if (still) Modifier else Modifier.cardTap("Search") { search() })
                    .padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(KueSettings.Icons.SEARCH, glass.dp, Pen.sign, 2.2f)
                Spacer(Modifier.width(10.dp))
                if (left >= HEAD - 8f && text >= 12f) Styles.Label("Search", text, Pen.soft, line = 1.4f)
            }
        }
        // The engine's page belongs with the search box, so the line comes after it.
        val after = if (!box) -1 else if (items.firstOrNull()?.key == ENGINE) 1 else 0
        items.forEachIndexed { i, b ->
            if (bar.lines == 1 && (i > 0 || box) || bar.lines == 0 && i == after)
                KueCard.Upright(Modifier.padding(vertical = 6.dp))
            val place =
                when {
                    beside -> if (box) Modifier.width(asks[i].dp) else Modifier.weight(asks[i])
                    box -> Modifier.width(each.dp)
                    else -> Modifier.weight(1f)
                }
            val has = if (beside) asks[i] else if (box) each else wide / items.size
            Box(place.fillMaxHeight(), contentAlignment = Alignment.Center) {
                Slot(b, s, if (names == 1 && !beside) 0 else names, minOf(big, has - 4f), word, has, tall, still)
            }
        }
    }

    /**
     * One of them in a place [wide] dp wide: its sign, [size] dp big, with its name beside or under it, or what a
     * reading or the battery says, with the line [tall].
     */
    @Composable
    private fun BoxScope.Slot(
        b: BarItem,
        s: PanelStyle,
        names: Int,
        size: Float,
        word: Float,
        wide: Float,
        tall: Float,
        still: Boolean,
    ) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val who = if (People.idOf(b.key) != null) People.who(b.key) else null
        val hears = b.key == Voice.KEY && Voice.waitingFor
        val count = waiting(b.key)
        val label = if (hears) "Stop listening" else name(b.key) + if (count > 0) ", $count new" else ""
        // One that is the bar's own colour couldn't be seen.
        val ink = if (b.ink == s.fill) Paint.OWN else b.ink
        Styles.Inked(PanelStyle(fill = Paint.NONE, ink = ink), Wear.SMALL, true) {
            Box(
                Modifier.fillMaxSize()
                    .semantics { contentDescription = label }
                    .then(
                        if (still) Modifier
                        else
                            Modifier.cardTap(label) {
                                if (hears) Voice.stop()
                                else if (who != null) People.tapped(context, who, scope) else press(context, b.key)
                            }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                val reading = Health.kind(Panels.reading(b.key))
                val face = PanelStyle(fill = Paint.NONE, word = names > 0, face = 3, size = s.size, letters = s.letters)
                // No taller than the signs beside it are, with their names.
                val high = if (names > 0) tall else minOf(tall, maxOf(DP.toFloat(), size * 1.75f))
                val fits = Modifier.heightIn(max = high.dp).padding(horizontal = 4.dp, vertical = 2.dp)
                when {
                    // Too narrow for what it says: the sign, as big as the others.
                    (reading != null || b.key == Panels.BATTERY) && wide < 26f -> Sign(b, size.dp)
                    reading != null -> Box(fits) { KueCard.Reading(reading, face, tap = !still) }
                    b.key == Panels.BATTERY -> Box(fits) { Styles.BatteryFace(face) }
                    names == 1 ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Sign(b, size.dp, who, hears)
                            Spacer(Modifier.width(8.dp))
                            Styles.Label(name(b.key), word, Pen.words, line = 1.4f)
                        }
                    else ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Sign(b, size.dp, who, hears)
                            if (names == 2) Styles.Fitted(name(b.key), word, wide - 4f, Pen.words)
                        }
                }
            }
            if (count > 0 && size >= 14f)
                Home.Badge(
                    count,
                    Modifier.align(Alignment.Center)
                        .offset(
                            x = if (names == 1) (14 - wide / 2).dp + size.dp else (size * 0.5f).dp,
                            y = (size * -0.42f).dp,
                        )
                        .graphicsLayer {
                            scaleX = 0.72f
                            scaleY = 0.72f
                        },
                )
        }
    }

    /** How many are waiting behind [key]: calls, messages, or what an app has to say. */
    @Composable
    private fun waiting(key: String): Int =
        if (key.startsWith(APP)) (if (Phone.dots) Home.countFor(key.removePrefix(APP)) else 0)
        else Functions.waiting(key)

    /** Its sign alone. */
    @Composable
    private fun Sign(b: BarItem, size: Dp, who: People.Who? = null, hears: Boolean = false) {
        when {
            b.key == ENGINE -> Styles.Label(engine().take(1), size.value * 0.84f, Pen.sign, bold = true, line = 1.2f)
            b.key.startsWith(APP) -> AppIcon(b.key.removePrefix(APP), size * 1.15f)
            b.key.startsWith(FOLDER) ->
                Store.layout.folder(b.key.removePrefix(FOLDER))?.let { FolderIcon(it, size * 1.15f) }
            People.idOf(b.key) != null ->
                Box(Modifier.size(size * 1.25f)) { People.Face(who, PanelStyle(shape = 1, word = false, ink = b.ink)) }
            Panels.reading(b.key) != null || b.key == Panels.BATTERY ->
                KueCard.Sign(b.key, PanelStyle(ink = b.ink, face = 3), size)
            else -> {
                // The torch is filled in while it is lit.
                val lit = Functions.lit(b.key)
                val colour = if (hears) K.Accent.copy(alpha = 0.3f + 0.7f * Styles.blink()) else Pen.sign
                KueSettings.Icon(b.sign.ifEmpty { Functions.iconOf(b.key) }, size, colour, 2.2f, filled = lit)
            }
        }
    }

    private fun press(context: Context, key: String) {
        when {
            key == ENGINE -> Search.openEngine(context)
            key.startsWith(APP) -> Apps.open(context, key.removePrefix(APP))
            key.startsWith(FOLDER) -> {
                val f = Store.layout.folder(key.removePrefix(FOLDER)) ?: return
                if (f.cover && f.apps.isNotEmpty()) Apps.open(context, f.apps[0])
                else Nav.sheet = Sheet.FolderView(f.id)
            }
            else -> KueCard.press(context, key)
        }
    }

    // Choosing them

    private enum class Kind(val word: String) {
        BUTTONS("Buttons"),
        READINGS("Health"),
        PEOPLE("People"),
        APPS("Apps"),
        BAR("Layout"),
    }

    /**
     * What is on bar [id], with the page seen small above, so each change shows on it at once: those on it in their
     * order, dragged to change that and tapped for a colour or a drawing of their own; and everything there is to tick.
     */
    @Composable
    fun Edit(id: Int) {
        if (Store.layout.panelWidgets[id] != Panels.TOOLS) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        val bar = Store.layout.barFor(id)
        val was = remember(id) { Store.layout }
        var picked by remember { mutableStateOf<String?>(null) }
        var kind by remember { mutableStateOf(Kind.BUTTONS) }
        DisposableEffect(Unit) { onDispose { Arrange.under(0f) } }
        LaunchedEffect(id) { Store.layout.slotOf(id)?.page?.let { if (it >= 0) Nav.goToPage = it } }
        fun flip(key: String) {
            if (key !in bar && bar.items.size >= FULL) {
                Ui.say("That is as many as it holds")
                return
            }
            if (picked == key) picked = null
            if (key !in bar && Panels.reading(key) != null) Host.askSteps()
            Store.update { it.withBar(id) { b -> b.flipped(key) }.roomForBar(id, Store.grid, Store.wide) }
        }
        Sheets.Frame(
            "Buttons on the bar",
            { Sheets.Emblem(Panels.sign(Panels.TOOLS)) },
            end = {
                if (bar != was.barFor(id)) IconButton(PhoneIcons.UNDO, "Put back as it was") { Store.update { was } }
            },
            onBounds = { Arrange.under(it.top) },
            tall = 0.56f,
        ) {
            if (bar.items.isEmpty()) Words("Tick what you want on it.", 13, K.Soft)
            else Order(bar, picked, { picked = if (picked == it) null else it }) { l -> set(id) { it.copy(items = l) } }
            val one = bar.items.firstOrNull { it.key == picked }
            BackHandler(enabled = one != null) { picked = null }
            if (one != null) {
                One(
                    one,
                    onBack = { picked = null },
                    onChange = { b ->
                        set(id) { it.copy(items = it.items.map { o -> if (o.key == b.key) b else o }) }
                    },
                    onOff = { flip(one.key) },
                )
                return@Frame
            }
            Styles.Chips(Kind.entries.map { it.word }, kind.ordinal) { kind = Kind.entries[it] }
            val here = bar.items.associate { it.key to 0 }
            when (kind) {
                Kind.BUTTONS -> PanelsSheet.Small(PanelsSheet.buttons(), here) { flip(it) }
                Kind.READINGS -> PanelsSheet.Small(Panels.READINGS, here) { flip(it) }
                Kind.PEOPLE -> People.Finder(on = { People.key(it) in bar }) { who -> { flip(People.key(who)) } }
                Kind.APPS -> AppList(bar) { flip(it) }
                Kind.BAR -> {
                    KueSettings.Toggle("Search box at its start", "", bar.box, K.look) { on ->
                        set(id) { it.copy(box = on) }
                    }
                    KueSettings.Toggle(engine() + "'s own page", "", ENGINE in bar, K.look) { on ->
                        set(id) { b ->
                            b.copy(
                                items =
                                    if (on) listOf(BarItem(ENGINE)) + b.items else b.items.filter { it.key != ENGINE }
                            )
                        }
                    }
                    KueSettings.Choices("Names", NAMES, bar.names, K.look) { named(id, it) }
                    KueSettings.Choices("Lines", LINES, bar.lines, K.look) { n -> set(id) { it.copy(lines = n) } }
                    Words("Or start again from", 13, K.Soft)
                    Styles.Pictures(
                        listOf("Search bar", "Three buttons"),
                        listOf(usual(true), usual(false)).indexOf(bar),
                        { n -> set(id) { usual(n == 0) } },
                    ) { n ->
                        Picture(usual(n == 0))
                    }
                }
            }
        }
    }

    /** A small picture of a bar with [bar] on it. */
    @Composable
    private fun Picture(bar: BarSet) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val by = maxWidth.value / WIDE
            Box(
                Modifier.requiredSize(WIDE.dp, DP.dp).graphicsLayer {
                    scaleX = by
                    scaleY = by
                }
            ) {
                Show(0, PanelStyle(), inBox = false, still = true, bar = bar)
            }
        }
    }

    /** About how wide a bar is on a phone, for a picture of one. */
    private const val WIDE = 330f

    /** One of them on its own: its colour, its drawing, and off the bar. Its name goes back to all there is to tick. */
    @Composable
    private fun One(b: BarItem, onBack: () -> Unit, onChange: (BarItem) -> Unit, onOff: () -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Button(name(b.key), icon = KueSettings.Icons.BACK, onClick = onBack) }
            Button("Take off", icon = KueSettings.Icons.BIN, onClick = onOff)
        }
        if (b.key.startsWith(APP) || b.key.startsWith(FOLDER)) return
        StyleCard.Colours(b.ink, listOf(Paint.OWN to "Its own")) { onChange(b.copy(ink = it)) }
        if (Functions.drawn(b.key)) StyleCard.Drawings(Functions.iconOf(b.key), b.sign) { onChange(b.copy(sign = it)) }
    }

    /** Those on it in their order. One dragged along moves the others aside, and is kept where it is let go. */
    @Composable
    private fun Order(bar: BarSet, picked: String?, onPick: (String) -> Unit, onOrder: (List<BarItem>) -> Unit) {
        var order by remember(bar.items) { mutableStateOf(bar.items) }
        var held by remember { mutableStateOf<BarItem?>(null) }
        // Where the finger came down: by the time it counts as a drag it can be over the next one.
        var down by remember { mutableFloatStateOf(0f) }
        val pick by rememberUpdatedState(onPick)
        val keep by rememberUpdatedState(onOrder)
        BoxWithConstraints(Modifier.fillMaxWidth().height(52.dp)) {
            val each = minOf(maxWidth / order.size, 96.dp)
            Row(
                Modifier.fillMaxSize()
                    .pointerInput(bar.items, each) {
                        fun at(x: Float) = (x / each.toPx()).toInt().coerceIn(0, order.size - 1)
                        detectHorizontalDragGestures(
                            onDragStart = { held = order[at(down)] },
                            onDragEnd = {
                                held = null
                                keep(order)
                            },
                            onDragCancel = {
                                held = null
                                order = bar.items
                            },
                        ) { change, _ ->
                            change.consume()
                            val b = held ?: return@detectHorizontalDragGestures
                            val to = at(change.position.x)
                            if (order.indexOf(b) != to)
                                order =
                                    order.toMutableList().also {
                                        it.remove(b)
                                        it.add(to, b)
                                    }
                        }
                    }
                    .pointerInput(bar.items, each) {
                        detectTapGestures(onPress = { down = it.x }) { p ->
                            order.getOrNull((p.x / each.toPx()).toInt())?.let { pick(it.key) }
                        }
                    },
                horizontalArrangement = Arrangement.Start,
            ) {
                for (b in order) androidx.compose.runtime.key(b.key) {
                    val on = b.key == picked || b == held
                    Box(
                        Modifier.width(each)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .then(if (on) Modifier.border(2.dp, K.Accent, RoundedCornerShape(12.dp)) else Modifier)
                            .semantics(mergeDescendants = true) {
                                contentDescription = name(b.key)
                                role = Role.Button
                                selected = on
                                onClick("Change") {
                                    pick(b.key)
                                    true
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        val who = if (People.idOf(b.key) != null) People.who(b.key) else null
                        Styles.Inked(PanelStyle(fill = Paint.NONE, ink = b.ink), Wear.SMALL, true) {
                            Sign(b, minOf(26.dp, each - 6.dp), who)
                        }
                    }
                }
            }
        }
        Words("Drag to change their order. Tap one for its colour, or to take it off.", 13, K.Soft)
    }

    /** Every folder and app to tick. */
    @Composable
    private fun AppList(bar: BarSet, onTap: (String) -> Unit) {
        var typed by remember { mutableStateOf("") }
        Find(typed) { typed = it }
        val look = typed.trim()
        val folders =
            (Store.layout.home + Store.layout.dock).filterIsInstance<FolderItem>().filter { it.apps.isNotEmpty() }
        for (f in folders.filter { Alphabet.has(it.name, look) }) androidx.compose.runtime.key(f.id) {
            Tick(f.name, FOLDER + f.id in bar, picture = { FolderIcon(f, 32.dp) }) { onTap(FOLDER + f.id) }
        }
        val apps = Apps.all.filter { it.key !in Phone.hidden && Alphabet.has(it.label, look) }
        for (e in apps.take(LIST)) androidx.compose.runtime.key(e.key) {
            Tick(e.label, APP + e.key in bar, picture = { AppIcon(e.key, 32.dp) }) { onTap(APP + e.key) }
        }
        if (apps.size > LIST) Words((apps.size - LIST).toString() + " more. Type a name to find them.", 13, K.Soft)
    }

    private const val LIST = 150
}

/**
 * The box of bar [id] made taller for a second line of buttons once it has too many for one, where the page has room.
 */
fun Layout.roomForBar(id: Int, g: GridSize?, wide: Float): Layout {
    val bar = barFor(id)
    val has = roomOf(id, wide)
    val need = Bar.TWO_LINES + 12f
    if (has.h >= need || bar.inLines(has.w, need).size < 2) return this
    val w = slotOf(id) ?: return this
    return withHeight(w.widgetId, w.heightDp + (need - has.h).toInt() + 1, g)
}
