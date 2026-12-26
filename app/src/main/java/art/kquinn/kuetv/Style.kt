// v2026.12.26.3
package art.kquinn.kuetv

// A colour of its own for each part of KueTV, and how a page of settings is laid out.

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private fun flat(c: Color): Brush = Brush.linearGradient(listOf(c, c))

/**
 * Two colours that run into each other: [deep] at one corner, [bright] at the other. In the Minimal style none of that
 * shows: every part is the Kue box, with the highlight colour for signs and marks and white (or dark) words.
 */
class Tone(private val deep: Color, private val bright: Color) {
    private val on: Boolean
        get() = Looks.colourful

    /** A tile or a heading's box. */
    val fill: Brush
        get() =
            if (on) Brush.linearGradient(listOf(deep, bright), start = Offset.Zero, end = Offset.Infinite)
            else Brush.verticalGradient(listOf(Looks.nowCell, Looks.panel))

    /** Words, and drawn signs, on [fill]. */
    val words: Color
        get() = if (on) Color.White else Looks.ink

    val sign: Color
        get() = if (on) Color.White else Looks.accentInk

    val edge: Color
        get() = if (on) Color.White.copy(alpha = 0.18f) else Looks.soft.copy(alpha = 0.45f)

    /** A short bar by a heading, and how far through something is. */
    val mark: Brush
        get() = if (on) fill else flat(Looks.accentColour)

    /** The chosen one of a few, and the words on it. */
    val pick: Brush
        get() = if (on) fill else flat(Looks.accentColour)

    val pickInk: Color
        get() = if (on) Color.White else Color.Black

    /** The part shown, in the bar along the top. */
    val here: Brush
        get() = if (on) fill else flat(Looks.panel)

    val hereInk: Color
        get() = if (on) Color.White else Looks.accentInk

    /** The category shown, in its column. */
    val chosen: Color
        get() = if (on) deep.copy(alpha = 0.8f) else Looks.faint2

    /** A setting that is on, and its edge. */
    val lit: Brush
        get() =
            if (on) Brush.linearGradient(listOf(deep.copy(alpha = 0.75f), bright.copy(alpha = 0.35f)))
            else flat(Looks.nowCell)

    val litEdge: Color
        get() = if (on) bright.copy(alpha = 0.8f) else Looks.accentColour.copy(alpha = 0.7f)

    /** The small box behind a setting's sign. */
    val box: Brush
        get() = if (on) fill else flat(Looks.faint)

    /** The programme on now, in the guide. */
    val now: Brush
        get() =
            if (on) Brush.linearGradient(listOf(deep.copy(alpha = 0.85f), bright.copy(alpha = 0.45f)))
            else flat(Looks.nowCell)

    /** For signs and words on the page. */
    val ink: Color
        get() =
            if (!on) Looks.accentInk
            else if (Looks.light) lerp(deep, Color.Black, 0.2f) else lerp(bright, Color.White, 0.25f)

    internal fun glow(alpha: Float): Pair<Color, Color> = deep.copy(alpha = alpha) to bright.copy(alpha = alpha * 0.4f)
}

object Tones {
    val sky = Tone(Color(0xFF1D5FD0), Color(0xFF48B4FF))
    val teal = Tone(Color(0xFF08707F), Color(0xFF25C7B7))
    val amber = Tone(Color(0xFFB8520E), Color(0xFFFF9E3D))
    val rose = Tone(Color(0xFFA31F5E), Color(0xFFFF6A8E))
    val violet = Tone(Color(0xFF5430C4), Color(0xFFA078FF))
    val red = Tone(Color(0xFFA81F2B), Color(0xFFFF6358))
    val green = Tone(Color(0xFF0B7A4B), Color(0xFF38C98A))
    val gold = Tone(Color(0xFF946300), Color(0xFFE8AC1E))
    val indigo = Tone(Color(0xFF2B3A9E), Color(0xFF6D86FF))
    val slate = Tone(Color(0xFF39496B), Color(0xFF7488B3))

    /** A part of KueTV by its name. */
    fun section(label: String): Tone =
        when (label) {
            "Live TV" -> sky
            "TV Guide" -> teal
            "Catch-up" -> amber
            "Movies" -> rose
            "Series" -> violet
            "Recordings" -> red
            "TV apps" -> green
            "Search" -> indigo
            "Settings" -> slate
            else -> sky
        }

    fun settings(page: String): Tone =
        when (page) {
            SettingsPlan.WATCHING -> sky
            SettingsPlan.CHANNELS -> teal
            SettingsPlan.PROVIDER -> indigo
            SettingsPlan.RECORDING -> red
            SettingsPlan.MOVIES -> rose
            SettingsPlan.PHONE_TV -> green
            SettingsPlan.THIS_TV -> amber
            SettingsPlan.LOOK -> violet
            SettingsPlan.YOURS -> gold
            SettingsPlan.BACKUP -> teal
            SettingsPlan.VPN -> green
            else -> slate
        }
}

/** The colour of the part on screen. */
val LocalTone = staticCompositionLocalOf { Tones.sky }

/** The picture of the page of Settings on screen, for a section that has none of its own. */
val LocalToneIcon = staticCompositionLocalOf { KueSettings.Icons.GEAR }

/** Whether a row draws itself as a line of a section's box: inside a section of Settings, and nowhere else. */
val LocalSettingLines = staticCompositionLocalOf { false }

/** How far a line's words are set in from the edge of its box. */
internal val LINE_IN = 12.dp

/** Whether a plain row in a list has a card of its own behind it; not in a column that is a card already. */
val LocalRowCards = staticCompositionLocalOf { true }

/** The page behind everything, lit from two corners by the colour of the part on screen. */
fun Modifier.lit(tone: Tone): Modifier = drawBehind {
    if (!Looks.colourful) return@drawBehind
    val (near, far) = tone.glow(if (Looks.light) 0.16f else 0.42f)
    drawRect(
        Brush.radialGradient(
            listOf(near, Color.Transparent),
            center = Offset(0f, 0f),
            radius = size.maxDimension * 0.62f,
        )
    )
    drawRect(
        Brush.radialGradient(
            listOf(far, Color.Transparent),
            center = Offset(size.width, size.height),
            radius = size.maxDimension * 0.5f,
        )
    )
}

private const val TILE = "tile"

internal fun Modifier.asTile(): Modifier = layoutId(TILE)

private const val LINE = "line"

/** A line of a section's box, edge to edge; anything else in the box is set in to match its words. */
internal fun Modifier.asLine(): Modifier = layoutId(LINE)

/** What is in a section of Settings, one under the other, with a fine line above each. */
@Composable
internal fun LineFlow(content: @Composable () -> Unit) {
    val ink = Looks.soft.copy(alpha = 0.2f)
    // Where the fine lines go, set as the box is laid out.
    val at = remember { mutableStateOf(emptyList<Int>()) }
    Layout(
        content,
        Modifier.fillMaxWidth().drawBehind {
            val side = LINE_IN.toPx()
            at.value.forEach { y ->
                drawLine(ink, Offset(side, y.toFloat()), Offset(size.width - side, y.toFloat()), 1.dp.toPx())
            }
        },
    ) { parts, limits ->
        val wide = limits.maxWidth
        val side = LINE_IN.roundToPx()
        val room = 8.dp.roundToPx()
        val marks = ArrayList<Int>()
        var y = 0
        val put = parts.map { part ->
            val line = part.layoutId == LINE
            val each = if (line) wide else wide - 2 * side
            val p = part.measure(Constraints(minWidth = each, maxWidth = each))
            val top = y + if (line || p.height == 0) 0 else room
            if (p.height > 0) {
                marks.add(y)
                y = top + p.height + if (line) 0 else room
            }
            Triple(p, if (line) 0 else side, top)
        }
        Snapshot.withoutReadObservation { if (at.value != marks) at.value = marks }
        layout(wide, y) { put.forEach { (p, x, top) -> p.place(x, top) } }
    }
}

/**
 * The sections of a page of Settings, in their order: one under the other, or down two columns where there is room for
 * two (a TV, a phone on its side), so more of the page shows at once and a name is never far from its switch.
 */
@Composable
internal fun SectionFlow(gap: Dp, modifier: Modifier, end: FlowEnd? = null, content: @Composable () -> Unit) {
    // Where the second column begins, kept while the sections stay the same: none jumps across as its words arrive,
    // unless a long list has arrived since and left one side far longer than it need be.
    val kept = remember { IntArray(2) }
    Layout(content, modifier.fillMaxWidth()) { parts, limits ->
        val space = gap.roundToPx()
        val wide = limits.maxWidth
        val two = wide >= 700.dp.roundToPx()
        val each = if (!two) wide else if (parts.size > 1) (wide - space) / 2 else minOf(wide, 640.dp.roundToPx())
        val put = parts.map { it.measure(Constraints(minWidth = each, maxWidth = each)) }
        val heights = put.map { it.height }
        val best = columnBreak(heights, space)
        if (
            kept[0] != put.size ||
                tallerColumn(heights, space, kept[1]) - tallerColumn(heights, space, best) > 240.dp.roundToPx()
        ) {
            kept[0] = put.size
            kept[1] = best
        }
        joinUp(
            parts.indices.mapNotNull { i ->
                (parts[i].layoutId as? FlowSpot)
                    ?.takeIf { put[i].height > 0 }
                    ?.let { it to if (two && i >= kept[1]) 1 else 0 }
            },
            end,
        )
        val tall = intArrayOf(0, 0)
        val places = put.mapIndexed { i, p ->
            val column = if (two && i >= kept[1]) 1 else 0
            val y = tall[column]
            if (p.height > 0) tall[column] += p.height + space
            column * (each + space) to y
        }
        layout(wide, (tall.max() - space).coerceAtLeast(0)) {
            put.forEachIndexed { i, p -> p.place(places[i].first, places[i].second) }
        }
    }
}

/** How many sections, of these heights, go down the first of two columns for the two to come out closest in length. */
internal fun columnBreak(tall: List<Int>, gap: Int): Int =
    (1 until tall.size).minByOrNull { tallerColumn(tall, gap, it) } ?: tall.size

/** How long the longer column is with the second one beginning at section [at]. */
internal fun tallerColumn(tall: List<Int>, gap: Int, at: Int): Int {
    fun run(from: Int, to: Int) = (from until to).sumOf { tall[it] + gap }
    return maxOf(run(0, at), run(at, tall.size))
}

/**
 * Lays out tiles side by side, as many as [columns] to a row and stretched to fill it; anything else the full width.
 */
@Composable
internal fun TileFlow(columns: Int, tall: Dp, gap: Dp, content: @Composable () -> Unit) {
    Layout(content) { parts, limits ->
        val wide = limits.maxWidth
        val space = gap.roundToPx()
        val height = tall.roundToPx()
        class Put(val part: Placeable, val x: Int, val y: Int)
        val put = ArrayList<Put>()
        var y = 0
        for (row in tileRows(parts.map { it.layoutId == TILE }, columns)) {
            var rowTall = 0
            if (parts[row[0]].layoutId == TILE) {
                val each = (wide - space * (row.size - 1)) / row.size
                // As tall as the wordiest one in the row needs, so nothing is cut off at the bottom.
                rowTall = maxOf(height, row.maxOf { parts[it].maxIntrinsicHeight(each) })
                row.forEachIndexed { i, at ->
                    put.add(Put(parts[at].measure(Constraints.fixed(each, rowTall)), i * (each + space), y))
                }
            } else {
                val p = parts[row[0]].measure(Constraints(maxWidth = wide))
                put.add(Put(p, 0, y))
                rowTall = p.height
            }
            if (rowTall > 0) y += rowTall + space
        }
        layout(wide, (y - space).coerceAtLeast(0)) { put.forEach { it.part.place(it.x, it.y) } }
    }
}

/**
 * Which parts share a row: tiles next to each other up to [columns], evened out so none is left alone; the rest one to
 * a row.
 */
internal fun tileRows(tiles: List<Boolean>, columns: Int): List<List<Int>> {
    val rows = ArrayList<List<Int>>()
    var i = 0
    while (i < tiles.size) {
        if (!tiles[i]) {
            rows.add(listOf(i))
            i++
            continue
        }
        var end = i
        while (end < tiles.size && tiles[end]) end++
        val run = (i until end).toList()
        val lines = (run.size + columns - 1) / columns
        var at = 0
        for (l in 0 until lines) {
            val n = (run.size - at + (lines - l) - 1) / (lines - l)
            rows.add(run.subList(at, at + n))
            at += n
        }
        i = end
    }
    return rows
}
