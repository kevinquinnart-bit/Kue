// v2026.12.24
package art.kquinn.kuehealth

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** One column: its value, its colour, the word under it (empty for none) and what a screen reader says. */
data class Column1(val value: Float, val colour: Color, val label: String, val says: String, val lit: Boolean = false)

object Charts {
    /** Library no. 9, rising columns: they rise in a ripple, and a tap picks one out. [goal]: a dashed line across. */
    @Composable
    fun Columns(
        columns: List<Column1>,
        goal: Float?,
        height: Dp,
        picked: Int?,
        track: Boolean = true,
        onPick: (Int) -> Unit,
    ) {
        val top = maxOf((goal ?: 0f) * 1.15f, columns.maxOfOrNull { it.value } ?: 0f, 1f)
        val soft = K.Soft
        val raised = K.Raised
        val step = minOf(55, 660 / columns.size.coerceAtLeast(1))
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp).height(height).drawWithContent {
                drawContent()
                if (goal != null) {
                    val y = size.height * (1 - goal / top)
                    drawLine(
                        soft,
                        Offset(0f, y),
                        Offset(size.width, y),
                        strokeWidth = 2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                    )
                }
            }
        ) {
            columns.forEachIndexed { i, c ->
                val at = Motion.grown(Unit, 900, step * i, Motion.rise)
                val dim by animateFloatAsState(if (picked == null || picked == i) 1f else 0.45f, label = "dim")
                val share by animateFloatAsState(c.value / top, label = "share")
                Box(
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .semantics { contentDescription = c.says }
                        .clickable { onPick(i) }
                        .drawBehind {
                            val w = size.width * (if (columns.size > 10) 0.72f else 0.55f)
                            val x = (size.width - w) / 2
                            val r = CornerRadius(minOf(w / 3, 6.dp.toPx()))
                            if (track) drawRoundRect(raised, Offset(x, 0f), Size(w, size.height), r)
                            val h = (size.height * share * at()).coerceIn(0f, size.height)
                            if (h > 0) drawRoundRect(c.colour, Offset(x, size.height - h), Size(w, h), r, alpha = dim)
                            else if (!track)
                                drawRoundRect(raised, Offset(x, size.height - 2.dp.toPx()), Size(w, 2.dp.toPx()), r)
                        }
                )
            }
        }
        if (columns.any { it.label.isNotEmpty() })
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                for (c in columns) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (c.label.isNotEmpty())
                        Words(
                            c.label,
                            12,
                            if (c.lit) K.KueBlue else K.Soft,
                            modifier = Modifier.wrapContentWidth(unbounded = true),
                        )
                }
            }
    }

    /** Library no. 10, spring bars: a name, a bar that springs out, and the amount. */
    @Composable
    fun SpringBars(rows: List<Triple<String, Float, String>>, colours: List<Color>) {
        val top = rows.maxOfOrNull { it.second }?.coerceAtLeast(1f) ?: 1f
        rows.forEachIndexed { i, (name, value, words) ->
            val at = Motion.grown(Unit, 900, 80 * i, Motion.spring)
            val share by animateFloatAsState(value / top, label = "bar")
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Words(name, 15, modifier = Modifier.width(96.dp))
                Box(
                    Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(K.Raised).drawBehind {
                        val w = (size.width * share * at()).coerceIn(0f, size.width)
                        if (w > 0)
                            drawRoundRect(colours[i], Offset.Zero, Size(w, size.height), CornerRadius(size.height / 2))
                    }
                )
                // One width, so every bar is measured on the same track.
                Box(Modifier.width(84.dp), contentAlignment = Alignment.CenterEnd) { Words(words, 15, bold = true) }
            }
        }
    }

    /**
     * Library no. 8, a line that draws itself; tap or drag along it to read any point. [points]: place (0 to 1) and
     * value.
     */
    @Composable
    fun ScrubLine(points: List<Pair<Float, Float>>, colour: Color, height: Dp, picked: Int, onPick: (Int) -> Unit) {
        if (points.isEmpty()) return
        val at = Motion.grown(points, 1200, 0, Motion.draw)
        val fill = Motion.grown(points, 900, 900, Motion.easeOutCubic)
        val low = points.minOf { it.second }
        val high = points.maxOf { it.second }
        val soft = K.Soft
        val page = K.Page
        Canvas(
            Modifier.fillMaxWidth().height(height).graphicsLayer().pointerInput(points) {
                fun near(x: Float) = points.indices.minBy { abs(points[it].first * size.width - x) }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    onPick(near(down.position.x))
                    // Sideways only: up and down still scrolls the page.
                    val drag =
                        awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                            change.consume()
                            onPick(near(change.position.x))
                        } ?: return@awaitEachGesture
                    horizontalDrag(drag.id) {
                        it.consume()
                        onPick(near(it.position.x))
                    }
                }
            }
        ) {
            val pad = 12.dp.toPx()
            fun spot(i: Int) =
                Offset(
                    (points[i].first * size.width).coerceIn(pad / 2, size.width - pad / 2),
                    if (high == low) size.height / 2
                    else size.height - pad - (points[i].second - low) / (high - low) * (size.height - 2 * pad),
                )
            val line =
                Path().apply {
                    points.indices.forEach { i ->
                        spot(i).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
                    }
                }
            val under =
                Path().apply {
                    addPath(line)
                    lineTo(spot(points.lastIndex).x, size.height)
                    lineTo(spot(0).x, size.height)
                    close()
                }
            drawPath(
                under,
                Brush.verticalGradient(listOf(colour.copy(alpha = 0.35f * fill()), colour.copy(alpha = 0f))),
            )
            val m = PathMeasure().apply { setPath(line, false) }
            val part = Path().also { m.getSegment(0f, m.length * at().coerceIn(0f, 1f), it, true) }
            drawPath(part, colour, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val p = spot(picked.coerceIn(points.indices))
            drawLine(
                soft.copy(alpha = 0.6f),
                Offset(p.x, 0f),
                Offset(p.x, size.height),
                1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
            )
            drawCircle(page, 7.dp.toPx(), p)
            drawCircle(colour, 5.dp.toPx(), p)
        }
    }

    /** "9 am to 10 am". */
    fun hourSpan(h: Int): String = clock(h) + " to " + clock(h + 1)

    /** "9 am", "12 noon", "midnight". */
    fun clock(h: Int): String =
        when (h % 24) {
            0 -> "midnight"
            12 -> "noon"
            in 1..11 -> "${h % 24} am"
            else -> "${h % 24 - 12} pm"
        }
}
