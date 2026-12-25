// v2026.12.25
package art.kquinn.kuephone

import kotlin.math.ceil
import kotlin.math.roundToInt

/*
 * How big the icons and the names are in a box of apps: as they are asked to be, and smaller where the box has been
 * pulled in. Pure Kotlin, tested on a computer.
 */

/** The smallest their icons get, in hundredths of as they come. */
const val LEAST_SIZE = 45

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

/**
 * How tall the rows of apps are with nothing to spare, their icons at [size]: each those, the names under them, and
 * room for a count.
 */
internal fun rowsDp(s: PanelStyle = PanelStyle(), size: Int = s.size): Float =
    (0 until Phone.cardAppRows)
        .map { r ->
            val lines = if (!Phone.labels || !s.word) 0 else if ("c$r" in Phone.twoLined) 2 else 1
            val name = nameDp(lines, s.nameBy(size), Store.letters)
            iconAt(size) + 8f + overIcons(size) + name + if (lines == 2) Home.tails(Store.letters) else 0f
        }
        .sum()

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
    while (n > LEAST_SIZE && rowsDp(s, n) > tall + 0.5f) n--
    return n
}

/**
 * How many apps a row has with [wide] dp to itself and icons [icon] dp wide, and how wide those then are: as many as
 * were asked for, the icons getting smaller to let them in, or else as many as fit, up to the [usual].
 */
internal fun PanelStyle.acrossIn(wide: Float, icon: Int, usual: Int): Pair<Int, Int> {
    if (across <= 0) return (wide / (icon + 8f)).toInt().coerceIn(2, usual) to icon
    val n = across.coerceAtMost((wide / 28f).toInt().coerceAtLeast(2))
    return n to minOf(icon, (wide / n - 6f).toInt())
}

/** The rows of apps with their box pulled to [tall] dp. Lower than they need, their icons get smaller to fit it. */
fun Layout.rowsPulled(tall: Float): Layout {
    val s = styleFor(KueCard.ID)
    val least = if (tall < rowsNeed(s) - 0.5f) tall.toInt() else 0
    return if (least == s.least) this else withStyle(KueCard.ID) { it.copy(least = least) }
}

/** The rows of apps as tall as they need again. */
fun Layout.unpulled(): Layout =
    if (styleFor(KueCard.ID).least == 0) this else withStyle(KueCard.ID) { it.copy(least = 0) }

/** Box [id] of apps with its icons at [size]. */
fun Layout.withIcons(id: Int, size: Int, g: GridSize?): Layout =
    withStyle(id) { it.copy(size = size, least = 0) }.snug(id, this, g)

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
