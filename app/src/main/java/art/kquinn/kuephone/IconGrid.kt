// v2026.12.26
package art.kquinn.kuephone

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Icons with their names, five to a line: to choose from, or to put in order. */
object IconGrid {
    const val ACROSS = 5
    private const val ICON = 44
    private const val TALL = 74

    /** How much smaller a long name is written, before its end is left off. */
    private const val LEAST = 0.8f

    /**
     * [names]: each one's own number and its name. A tap on one is told by its number; those [on] have a line round.
     */
    @Composable
    fun Choose(
        names: List<Pair<String, String>>,
        on: (String) -> Boolean,
        picture: @Composable (String) -> Unit,
        onTap: (String) -> Unit,
    ) {
        for (line in names.chunked(ACROSS)) key(line[0].first) {
            Row(Modifier.fillMaxWidth()) {
                for ((id, name) in line) key(id) {
                    val ticked = on(id)
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                role = Role.Checkbox,
                                onClickLabel = (if (ticked) "Take off " else "Add ") + name,
                            ) {
                                onTap(id)
                            }
                            .semantics { selected = ticked }
                    ) {
                        One(name, ticked) { picture(id) }
                    }
                }
                repeat(ACROSS - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    @Composable
    private fun One(name: String, on: Boolean, picture: @Composable () -> Unit) {
        Column(
            Modifier.fillMaxWidth().height(TALL.dp).padding(top = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size((ICON + 6).dp)
                    .then(if (on) Modifier.border(2.dp, K.Accent, RoundedCornerShape(16.dp)) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                picture()
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
                // A little smaller where that lets all of it be read.
                val asks = 12f * LocalDensity.current.fontScale * Styles.wide(name)
                Text(
                    name,
                    Modifier.fillMaxWidth(),
                    color = if (on) K.Accent else K.Soft,
                    fontSize = (12f * (maxWidth.value / asks).coerceIn(LEAST, 1f)).sp,
                    fontFamily = K.Poppins,
                    lineHeight = (12 * 1.3f).sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    /**
     * [ids] in their order. One held and dragged moves the others aside and is kept where it is let go; a tap on one
     * takes it off.
     */
    @Composable
    fun Order(
        ids: List<String>,
        name: (String) -> String,
        picture: @Composable (String) -> Unit,
        onOrder: (List<String>) -> Unit,
        onOff: (String) -> Unit,
    ) {
        var order by remember(ids) { mutableStateOf(ids) }
        var held by remember { mutableStateOf<String?>(null) }
        val keep by rememberUpdatedState(onOrder)
        val off by rememberUpdatedState(onOff)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth / ACROSS
            Column(
                Modifier.fillMaxWidth()
                    .pointerInput(ids, wide) {
                        fun at(p: Offset): Int {
                            val x = (p.x / wide.toPx()).toInt().coerceIn(0, ACROSS - 1)
                            return ((p.y / TALL.dp.toPx()).toInt().coerceAtLeast(0) * ACROSS + x).coerceAtMost(
                                order.size - 1
                            )
                        }
                        detectDragGesturesAfterLongPress(
                            onDragStart = { held = order.getOrNull(at(it)) },
                            onDragEnd = {
                                held = null
                                if (order != ids) keep(order)
                            },
                            onDragCancel = {
                                held = null
                                order = ids
                            },
                        ) { change, _ ->
                            change.consume()
                            val one = held ?: return@detectDragGesturesAfterLongPress
                            val to = at(change.position)
                            if (order.indexOf(one) != to)
                                order =
                                    order.toMutableList().also {
                                        it.remove(one)
                                        it.add(to, one)
                                    }
                        }
                    }
                    .pointerInput(ids, wide) {
                        detectTapGestures { p ->
                            val n = (p.y / TALL.dp.toPx()).toInt() * ACROSS + (p.x / wide.toPx()).toInt()
                            order.getOrNull(n)?.let { off(it) }
                        }
                    }
            ) {
                for (line in order.chunked(ACROSS)) Row {
                    for (id in line) key(id) {
                        Box(
                            Modifier.width(wide).semantics(mergeDescendants = true) {
                                contentDescription = name(id)
                                role = Role.Button
                                onClick("Take off") {
                                    off(id)
                                    true
                                }
                            },
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            One(name(id), id == held) { picture(id) }
                            if (held == null)
                                Box(
                                    Modifier.padding(start = (ICON + 2).dp)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(K.Raised),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    KueSettings.Icon(KueSettings.Icons.CROSS, 12.dp, K.Ink, 2.4f)
                                }
                        }
                    }
                }
            }
        }
    }
}
