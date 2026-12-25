// v2026.12.25
package art.kquinn.kuephone

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * A box with several things in it ([Tiles]). Each is held, moved, sized and dressed by itself; held between them, or by
 * its rim, the box is. While something is dragged over it, what is in it moves aside to show where that would go.
 */
object BoxView {
    @Composable
    fun Show(id: Int, slot: WidgetSlot, layout: Layout, hold: Modifier) {
        val sized = Sizing.tilesOf(id)
        val tiles = sized ?: layout.inside[id] ?: return
        val style = layout.styleFor(id)
        val lifted = Drags.widget?.widgetId
        fun shaded(t: Int): Boolean =
            layout.panelWidgets[t].let { k ->
                k == Panels.TOOLS || layout.styleFor(t).boxed(layout.wearOf(t), true)
            }
        Box(with(Styles) { Modifier.fillMaxSize().dressed(style, Wear.BOX) }) {
            Box(hold.fillMaxSize())
            Styles.Inked(style, Wear.BOX) { Within(id, slot, layout, tiles, sized != null, lifted) { shaded(it) } }
        }
    }

    /** What is in box [id], with a light line between two that have no box of their own ([shaded]). */
    @Composable
    private fun Within(
        id: Int,
        slot: WidgetSlot,
        layout: Layout,
        tiles: Tiles,
        sized: Boolean,
        lifted: Int?,
        shaded: (Int) -> Boolean,
    ) {
        val line = Pen.line
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = BOX_X.dp, vertical = BOX_Y.dp)) {
            val w = maxWidth.value
            val h = maxHeight.value
            val places = tiles.places(w, h)
            val lines =
                remember(tiles, w, h, layout.panelStyles) {
                    tiles.lines(w, h).filter { l -> l.by.any { !shaded(it) } }
                }
            Box(
                Modifier.fillMaxSize().drawBehind {
                    val u = 1.dp.toPx()
                    val fade = listOf(Color.Transparent, line, line, Color.Transparent)
                    for (l in lines) {
                        val at = Offset(l.x * density, l.y * density)
                        val long = l.long * density
                        if (l.upright)
                            drawRect(
                                Brush.verticalGradient(fade, at.y, at.y + long),
                                at.copy(x = at.x - u / 2),
                                Size(u, long),
                            )
                        else
                            drawRect(
                                Brush.horizontalGradient(fade, at.x, at.x + long),
                                at.copy(y = at.y - u / 2),
                                Size(long, u),
                            )
                    }
                }
            )
            // The one being dragged stays where it was, unseen, as the finger is still on it.
            val was = lifted?.takeIf { it in Store.layout.inside[id]?.ids.orEmpty() }
            val from = was?.let { Store.layout.inside.getValue(id).places(w, h)[it] }
            for (t in places.keys.filter { it != lifted } + listOfNotNull(was)) key(t) {
                val p = if (t == was) from else places[t]
                if (p != null) Tile(t, p, slot, layout, moves = !sized && lifted != null, gone = t == was)
            }
            if (lifted != null) places[lifted]?.let { Gap(it) }
        }
    }

    /** Only a picture of box [id], in the look [style], or with none of its own round it ([bare]). */
    @Composable
    fun Still(id: Int, style: PanelStyle, bare: Boolean) {
        val layout = Store.layout
        val tiles = layout.inside[id] ?: return
        Box(with(Styles) { if (bare) Modifier.fillMaxSize() else Modifier.fillMaxSize().dressed(style, Wear.BOX) }) {
            Styles.Inked(style, Wear.BOX) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = BOX_X.dp, vertical = BOX_Y.dp)) {
                    for ((t, p) in tiles.places(maxWidth.value, maxHeight.value)) {
                        val kind = layout.panelWidgets[t] ?: continue
                        Box(Modifier.offset(p.x.dp, p.y.dp).size(p.w.dp, p.h.dp)) {
                            KueCard.Standalone(kind, p.w.toInt(), Modifier, id = t, inBox = true, still = true)
                        }
                    }
                }
            }
        }
    }

    /** Where what is dragged would go in. */
    @Composable
    private fun Gap(p: Place) {
        Box(
            Modifier.offset(p.x.dp, p.y.dp)
                .size(p.w.dp, p.h.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(K.Accent.copy(alpha = 0.16f))
                .border(2.dp, K.Accent.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
        )
    }

    /** One of them at [p], gliding there when it [moves] aside; [gone]: it is under the finger, not here. */
    @Composable
    private fun Tile(id: Int, p: Place, slot: WidgetSlot, layout: Layout, moves: Boolean, gone: Boolean) {
        val kind = layout.panelWidgets[id] ?: return
        val spec = if (moves && !Phone.reduceMotion) tween<Dp>(KueMotion.SWITCH, easing = KueMotion.settle) else snap()
        val x by animateDpAsState(p.x.dp, spec, label = "x")
        val y by animateDpAsState(p.y.dp, spec, label = "y")
        val w by animateDpAsState(p.w.dp, spec, label = "w")
        val h by animateDpAsState(p.h.dp, spec, label = "h")
        DisposableEffect(id) { onDispose { Drags.widgetCells.remove(id) } }
        val held = Nav.resizing == id
        Box(
            Modifier.zIndex(if (held) 1f else 0f)
                .offset(x, y)
                .size(w, h)
                .graphicsLayer { alpha = if (gone) 0f else 1f }
                .onGloballyPositioned { Drags.widgetCells[id] = slot.page to it.boundsInRoot() }
        ) {
            KueCard.Standalone(kind, p.w.toInt(), held(id), id = id, inBox = true)
            if (held) with(Sizing) { Frame() }
        }
    }

    /** Held and let go, [id] has its frame, or, with the layout locked, its menu; held and moved, it is dragged. */
    @Composable
    fun held(id: Int): Modifier =
        Modifier.holdAndDrag(
            key = "panel$id",
            onTap = {},
            onHold = {
                Report.note("held: " + (Store.layout.panelWidgets[id] ?: "a widget"))
                if (Phone.layoutLocked) Nav.sheet = Sheet.WidgetMenu(id) else Nav.resizing = id
            },
            onDragStart = if (Phone.layoutLocked) null else { at -> Drags.startWidget(id, at) },
            onDrag = { Drags.moveWidget(it) },
            onDrop = { Drags.dropWidget() },
        )
}
