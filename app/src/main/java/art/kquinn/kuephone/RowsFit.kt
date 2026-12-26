// v2026.12.26
package art.kquinn.kuephone

import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * How big the icons and the names are in a box of apps: as they are asked to be, and smaller where the box has been
 * pulled in. Pure Kotlin, tested on a computer.
 */

/** The smallest their icons get, in hundredths of as they come. */
const val LEAST_SIZE = 45

/** And the biggest, where that many have the room side by side. */
const val MOST_SIZE = 160

/** The gap there always is between two icons, and from the first and last to the edge of their box, in dp. */
private const val APART = 4f

/** An icon at [size] hundredths, in dp. */
internal fun iconAt(size: Int): Int = (KueCard.iconDp * size / 100f).roundToInt()

/** How big the names are, in times as they come, with the icons at [icons]: smaller with those when they are to be. */
internal fun PanelStyle.nameBy(icons: Int = size): Float =
    letters / 100f * if (shrinks) (icons / 100f).coerceIn(0.7f, 1f) else 1f

/** How tall a name is on [lines] lines (0: none), [by] times its usual size, letters being [scale] times as big. */
internal fun nameDp(lines: Int, by: Float, scale: Float): Float =
    when (lines) {
        0 -> 0f
        1 -> Phone.labelSp * by * 1.45f * scale
        else -> Home.twoSp(by) * scale
    }

/** The room over the icons of a row, for the counts out on their corners. */
internal fun overIcons(size: Int): Float = (size / 10f).coerceIn(4f, 10f)

/** What is left of that over a row close up under another, whose names a count on it can lie over. */
private const val CLOSE = 2f

/**
 * How tall the rows of apps are, their icons at [size]: each those, the names under them, and room for a count.
 * [close]: with nothing at all to spare, one row right under the other.
 */
internal fun rowsDp(s: PanelStyle = PanelStyle(), size: Int = s.size, close: Boolean = false): Float =
    (0 until Phone.cardAppRows)
        .map { r ->
            val lines = if (!Phone.labels || !s.word) 0 else if ("c$r" in Phone.twoLined) 2 else 1
            val name = nameDp(lines, s.nameBy(size), Store.letters)
            val round = if (!close) 8f else if (lines == 2) 4f else 6f
            val over = if (close && r > 0) CLOSE else overIcons(size)
            iconAt(size) + round + over + name + if (lines == 2) Home.tails(Store.letters) else 0f
        }
        .sum()

/** How far a row is drawn up into the one over it, with [tall] dp for them all. */
internal fun rowsOverlap(s: PanelStyle, size: Int, tall: Float): Float {
    val most = overIcons(size) - CLOSE
    return if (Phone.cardAppRows < 2) 0f else (rowsDp(s, size, close = true) + most - tall).coerceIn(0f, most)
}

/** How tall they are by themselves. */
internal fun shelfDp(): Float = rowsDp() + 16f

/** The least their box is given, with its own 2 dp over and under them and the gap below it: what they need. */
private fun rowsNeed(s: PanelStyle, size: Int = s.size): Int = ceil(rowsDp(s, size) + 4f + Phone.gapUnderDp).toInt()

/** The same, or as low as it has been pulled. */
internal fun rowsLeast(s: PanelStyle): Int = rowsNeed(s).let { if (s.least in 1 until it) s.least else it }

/** The lowest it can be pulled: its icons as small as they get. */
internal fun rowsFloor(s: PanelStyle): Int = rowsNeed(s, minOf(LEAST_SIZE, s.size))

/** How big their icons are with [tall] dp inside their box: as asked for, or as big as fits. */
internal fun sizeIn(s: PanelStyle, tall: Float): Int {
    var n = s.size
    while (n > LEAST_SIZE && rowsDp(s, n, close = true) > tall + 0.5f) n--
    return n
}

/**
 * How many apps a row has with [wide] dp to itself and icons [icon] dp wide, and how wide those then are: as many as
 * were asked for, the icons getting smaller to let them in, or else as many as fit, up to the [usual]. Bigger than they
 * come ([own] dp), they close up on each other and there are as many as before.
 */
internal fun PanelStyle.acrossIn(wide: Float, icon: Int, usual: Int, own: Int = icon): Pair<Int, Int> {
    val n =
        if (across <= 0) (wide / (minOf(icon, own) + 8f)).toInt().coerceIn(2, usual)
        else across.coerceAtMost((wide / 28f).toInt().coerceAtLeast(2))
    return n to minOf(icon, ((wide - APART * 2) / n - APART).toInt())
}

/** The least there is at each side of a row of icons as big as they get: [APART], where there is no more by itself. */
internal fun sideOf(inset: Float, size: Int): Float = if (size > 100) maxOf(inset, APART) else inset

/** How big icons can be, in hundredths, with [across] of them in [wide] dp. */
internal fun widest(wide: Float, across: Int): Int =
    (((wide - APART * 2) / across - APART) / KueCard.iconDp * 100f).toInt().coerceIn(LEAST_SIZE, MOST_SIZE)

/** The rows of apps with their box pulled to [tall] dp. Lower than they need, their icons get smaller to fit it. */
fun Layout.rowsPulled(tall: Float): Layout {
    val s = styleFor(KueCard.ID)
    val least = if (tall < rowsNeed(s) - 0.5f) tall.toInt() else 0
    return if (least == s.least) this else withStyle(KueCard.ID) { it.copy(least = least) }
}

/**
 * After their box has been pulled out, as far as its page let it be: their icons as big as it now has the height for,
 * until there is no more room side by side.
 */
fun Layout.rowsFilled(): Layout {
    val tall = widgets.firstOrNull { it.widgetId == KueCard.ID }?.heightDp ?: return this
    val s = styleFor(KueCard.ID)
    if (s.least > 0) return this
    val size = (RowsView.sizeMost downTo s.size + 1).firstOrNull { rowsNeed(s, it) <= tall } ?: return this
    return withStyle(KueCard.ID) { it.copy(size = size) }
}

/** The rows of apps as tall as they need again. */
fun Layout.unpulled(): Layout =
    if (styleFor(KueCard.ID).least == 0) this else withStyle(KueCard.ID) { it.copy(least = 0) }

/**
 * Box [id] of apps with its icons at [size], or as near to that as its page has the height for; the same when it has
 * none to give.
 */
fun Layout.withIcons(id: Int, size: Int, g: GridSize?): Layout {
    fun at(n: Int) = withStyle(id) { it.copy(size = n, least = 0) }.snug(id, this, g)
    val w = widgets.firstOrNull { it.widgetId == id }
    if (panelWidgets[id] != Panels.ROWS || w == null) return at(size)
    val now = sizeIn(styleFor(id), w.heightDp - 4f - Phone.gapUnderDp)
    fun Layout.has(tall: Int) = widgets.first { it.widgetId == id }.heightDp >= tall
    for (n in size downTo now + 1) {
        val l = at(n)
        if (l.has(rowsLeast(l.styleFor(id)))) return l
        // Or closer up, where that is all the height there is.
        val need = ceil(rowsDp(styleFor(id), n, close = true) + 4f + Phone.gapUnderDp).toInt()
        val tall = maxOf(need, w.heightDp)
        val m = withStyle(id) { it.copy(size = n, least = tall) }.withHeight(id, tall, g)
        if (m.has(need)) return m
    }
    return if (size > now) this else at(size)
}

/** The same with its names changed. */
fun Layout.withNames(id: Int, g: GridSize?, change: (PanelStyle) -> PanelStyle): Layout =
    withStyle(id, change).snug(id, this, g)

/**
 * The rows' box [id] as tall as they need now, when it had no room to spare as it [was]; any other is left as it is.
 */
private fun Layout.snug(id: Int, was: Layout, g: GridSize?): Layout {
    if (panelWidgets[id] != Panels.ROWS) return this
    val w = widgets.firstOrNull { it.widgetId == id } ?: return this
    val now = rowsLeast(styleFor(id))
    val spare = w.heightDp - rowsLeast(was.styleFor(id))
    return if (spare > 16 && now <= w.heightDp) this else withHeight(id, now, g)
}
