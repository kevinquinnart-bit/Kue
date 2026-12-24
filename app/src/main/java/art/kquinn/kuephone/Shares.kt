// v2026.12.24
package art.kquinn.kuephone

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * How the boxes on the dashboard, and the lines in each, share its height. A box is always as wide as the dashboard.
 * One pulled taller takes its room from the others, which are drawn down to [LEAST] of their size and no further; one
 * pulled shorter gives it back. What a line shows is drawn bigger or smaller to go with its height, and laid out to the
 * whole width each time.
 */
object Shares {
    /** The least of its own size a line is drawn at while there is room for all of them at that. */
    const val LEAST = 0.8f

    /**
     * How tall each line was last drawn, the tallest it can be pulled to (none: no limit), and how much bigger or
     * smaller what it shows is, by its first panel; in pixels.
     */
    val drawn = HashMap<String, Int>()
    val most = HashMap<String, Int>()
    val scale = HashMap<String, Float>()

    /** The most height the lines of a box could have between them, by its first panel. */
    private val room = HashMap<String, Int>()

    /** What a line that can't say beforehand came to when it was drawn. */
    private val cameTo = mutableStateMapOf<String, Int>()

    private fun least(need: Int): Int = (need * LEAST).toInt()

    /** A box's own room over and under its lines, and the level line between two of them with the room round it. */
    private fun Density.pad(): Int = 8.dp.roundToPx() * 2

    private fun Density.rule(): Int = 7.dp.roundToPx() * 2 + 1.dp.roundToPx()

    /**
     * One line of a box: its first panel ([key]); the height set for it by hand, in dp (0: none); whether it is one to
     * have the spare height [first]; how many times bigger what it shows can be drawn ([up]); and whether it [knows]
     * what it needs before it is drawn (quick dial and the apps don't).
     */
    data class Line(val key: String, val hand: Int, val first: Boolean, val up: Float, val knows: Boolean)

    /**
     * The lines of a box one under another, a level line between each two (line, rule, line ...). [held]: the one being
     * pulled, or -1.
     */
    data class Lines(val lines: List<Line>, val held: Int) : MeasurePolicy {
        private fun IntrinsicMeasureScope.needs(parts: List<IntrinsicMeasurable>, wide: Int): List<Int> =
            lines.mapIndexed { j, l ->
                (if (l.knows) parts[j * 2].minIntrinsicHeight(wide) else cameTo[l.key] ?: 60.dp.roundToPx())
                    .coerceAtLeast(1)
            }

        private fun rules(parts: List<IntrinsicMeasurable>, wide: Int): Int =
            parts.indices.filter { it % 2 == 1 }.sumOf { parts[it].minIntrinsicHeight(wide) }

        private fun Density.wants(needs: List<Int>): List<Int> = needs.mapIndexed { j, n ->
            if (lines[j].hand > 0) maxOf(lines[j].hand.dp.roundToPx(), least(n)) else n
        }

        /** What they need at their own size. */
        override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
            needs(measurables, width).sum() + rules(measurables, width)

        /** What they come to with the heights set by hand. */
        override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
            wants(needs(measurables, width)).sum() + rules(measurables, width)

        override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
            val wide = constraints.maxWidth
            val need = needs(measurables, wide)
            val want = wants(need)
            val least = need.map { least(it) }
            val between = rules(measurables, wide)
            val hand = lines.map { it.hand > 0 }
            val tall =
                if (!constraints.hasBoundedHeight) want
                else {
                    val all = (constraints.maxHeight - between).coerceAtLeast(0)
                    if (want.sum() <= all) shareSpare(all, want, hand, lines.map { it.first }, held)
                    else giveWay(all, want, least, hand, held)
                }
            val top = room[lines.first().key].takeIf { constraints.hasBoundedHeight }
            for ((j, l) in lines.withIndex()) {
                drawn[l.key] = tall[j]
                if (top == null) most.remove(l.key) else most[l.key] = top - between - (least.sum() - least[j])
            }
            val done = measurables.mapIndexed { i, m ->
                if (i % 2 == 1) m.measure(Constraints(maxWidth = wide)) to 1f
                else
                    fitted(m, lines[i / 2], need[i / 2], tall[i / 2], wide).also { scale[lines[i / 2].key] = it.second }
            }
            return layout(wide, if (constraints.hasBoundedHeight) constraints.maxHeight else tall.sum() + between) {
                var y = 0
                for ((i, put) in done.withIndex()) {
                    val (p, by) = put
                    val h = if (i % 2 == 1) p.height else tall[i / 2]
                    if (by == 1f) p.place((wide - p.width) / 2, y + (h - p.height) / 2)
                    else
                        p.placeWithLayer(
                            ((wide - p.width * by) / 2).roundToInt(),
                            y + ((h - p.height * by) / 2).roundToInt(),
                        ) {
                            scaleX = by
                            scaleY = by
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                    y += h
                }
            }
        }

        /** [m] drawn to fill [wide] by [tall], and how many times bigger or smaller than its own size that is. */
        private fun MeasureScope.fitted(
            m: Measurable,
            l: Line,
            need: Int,
            tall: Int,
            wide: Int,
        ): Pair<Placeable, Float> {
            if (!l.knows) {
                val p = m.measure(Constraints(maxWidth = wide))
                if (cameTo[l.key] != p.height) cameTo[l.key] = p.height
                return p to minOf(1f, tall / p.height.coerceAtLeast(1).toFloat())
            }
            var by = (tall / need.toFloat()).coerceIn(0.2f, l.up)
            if (abs(by - 1f) < 0.01f) by = 1f
            // Laid out to the width it then has, which can need another go: narrower, its words may take more lines.
            for (t in 0 until 3) {
                val asks = m.minIntrinsicHeight((wide / by).toInt()).coerceAtLeast(1)
                if (asks * by <= tall + 2f) break
                by = tall / asks.toFloat()
            }
            return m.measure(Constraints.fixed((wide / by).toInt(), (tall / by).toInt())) to by
        }
    }

    /**
     * One box as the dashboard sees it: its first panel, how many [lines] it has, whether any was [set] by hand,
     * whether it takes the spare height, and whether it is being pulled.
     */
    data class Box(val key: String, val lines: Int, val set: Boolean, val grow: Boolean, val held: Boolean)

    /**
     * The dashboard's boxes (each marked with its [Box]) and anything else on it one under another, [gap] dp apart, in
     * the height there is.
     */
    data class Boxes(val gap: Int) : MeasurePolicy {
        override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
            val wide = constraints.maxWidth
            val between = gap.dp.roundToPx()
            val asks = measurables.map { it.layoutId as? Box }
            val at = asks.indices.filter { asks[it] != null }
            fun ask(i: Int): Box = asks[i]!!
            val done = arrayOfNulls<Placeable>(measurables.size)
            for (i in measurables.indices) if (asks[i] == null)
                done[i] = measurables[i].measure(Constraints(maxWidth = wide))
            val want = at.map { measurables[it].maxIntrinsicHeight(wide) }
            val least = at.mapIndexed { n, i ->
                val own = pad() + rule() * (ask(i).lines - 1)
                minOf(want[n], own + least((measurables[i].minIntrinsicHeight(wide) - own).coerceAtLeast(0)))
            }
            val tall =
                if (!constraints.hasBoundedHeight) {
                    for (i in at) room.remove(ask(i).key)
                    want
                } else {
                    val all =
                        constraints.maxHeight -
                            done.sumOf { it?.height ?: 0 } -
                            between * (measurables.size - 1).coerceAtLeast(0)
                    for ((n, i) in at.withIndex()) room[ask(i).key] = all - (least.sum() - least[n]) - pad()
                    val spare = all - want.sum()
                    if (spare < 0) giveWay(all, want, least, at.map { ask(it).set }, at.indexOfFirst { ask(it).held })
                    else
                        want.toMutableList().also { l ->
                            val g = at.indexOfFirst { ask(it).grow }
                            if (g >= 0) l[g] += spare
                        }
                }
            for ((n, i) in at.withIndex()) done[i] =
                measurables[i].measure(
                    if (constraints.hasBoundedHeight) Constraints.fixed(wide, tall[n].coerceAtLeast(0))
                    else Constraints(minWidth = wide, maxWidth = wide)
                )
            val sum = done.sumOf { it?.height ?: 0 } + between * (measurables.size - 1).coerceAtLeast(0)
            return layout(wide, if (constraints.hasBoundedHeight) constraints.maxHeight else sum) {
                var y = 0
                for (p in done) if (p != null) {
                    p.place(0, y)
                    y += p.height + between
                }
            }
        }
    }

    /**
     * [content], one thing, drawn to the whole width of the room it has; when it needs more height than that, laid out
     * wider and drawn smaller, so all of it shows.
     */
    data object Whole : MeasurePolicy {
        override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
            val m = measurables.first()
            val wide = constraints.maxWidth
            var by = 1f
            if (constraints.hasBoundedHeight)
                for (t in 0 until 4) {
                    val asks = m.minIntrinsicHeight((wide / by).toInt()).coerceAtLeast(1)
                    if (asks * by <= constraints.maxHeight + 1f) break
                    by = (constraints.maxHeight / asks.toFloat()).coerceAtLeast(0.2f)
                }
            val p = m.measure(Constraints(maxWidth = (wide / by).toInt()))
            val h = if (constraints.hasBoundedHeight) constraints.maxHeight else p.height
            if (p.height * by > h + 1f) by = h / p.height.toFloat()
            return layout(wide, h) {
                p.placeWithLayer((wide - p.width) / 2, (h - p.height) / 2) {
                    scaleX = by
                    scaleY = by
                }
            }
        }
    }
}

/**
 * How tall each of several things one under another is when together they [want] more than [room], in pixels. Those
 * left as they come give way first, then those [set] by hand, and the one being pulled ([held]) last, each in
 * proportion to what it can spare down to its [least]; with even that too much, all of them alike.
 */
fun giveWay(room: Int, want: List<Int>, least: List<Int>, set: List<Boolean>, held: Int = -1): List<Int> {
    val out = want.toMutableList()
    var short = want.sum() - room
    fun take(who: List<Int>) {
        val can = who.sumOf { (out[it] - least[it]).coerceAtLeast(0) }
        if (short <= 0 || can <= 0) return
        val much = minOf(short, can)
        var left = much
        for ((n, i) in who.withIndex()) {
            val own = (out[i] - least[i]).coerceAtLeast(0)
            val g = if (n == who.lastIndex) minOf(left, own) else (much.toLong() * own / can).toInt()
            out[i] -= g
            left -= g
        }
        short -= much - left
    }
    take(out.indices.filter { !set[it] && it != held })
    take(out.indices.filter { set[it] && it != held })
    if (held in out.indices) take(listOf(held))
    if (short > out.size) {
        val sum = out.sum().coerceAtLeast(1)
        for (i in out.indices) out[i] = (out[i].toLong() * room.coerceAtLeast(0) / sum).toInt()
    }
    // What the rounding left over.
    if (out.isNotEmpty() && room > 0) out[out.lastIndex] += room - out.sum()
    return out
}
