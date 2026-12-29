// v2026.12.29
package art.kquinn.kuego

import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory

/** The buildings standing up on the map, as tall as OpenStreetMap has them, and how the map leans back to show them. */
object GoSolid {
    /** How far back the map leans, in degrees from looking straight down. */
    const val LEAN = 50.0

    /** How much further out what was fitted to a flat map is seen from once it leans, in the map's own steps. */
    private const val STEP_BACK = 0.35

    /** Close enough in for the buildings to be worth standing up. */
    private const val CLOSE = 14.3

    /** Far enough out to lie flat again; the map has no single buildings further out than this. */
    private const val FAR = 14.0

    private const val LAYER = "kue-buildings"

    /** Whether the map leans at [zoom]; [now], whether it is leaning already. */
    fun close(on: Boolean, zoom: Double, now: Boolean): Boolean = on && zoom >= if (now) FAR else CLOSE

    /** How near a map fitted at [zoom] is seen once it leans: a little further back, but never so far it lies flat. */
    fun back(zoom: Double): Double = maxOf(zoom - STEP_BACK, FAR + 0.05)

    /**
     * Puts the buildings on a map whose look has just loaded, under the names and the page's own lines, not yet to be
     * seen. The light map brings its own.
     */
    fun add(style: Style) {
        if (style.layers.any { it is FillExtrusionLayer }) return
        val flat = style.layers.filterIsInstance<FillLayer>().firstOrNull { it.sourceLayer == "building" } ?: return
        val dark = Go.mapShown == 0
        val height = Expression.coalesce(Expression.get("render_height"), Expression.literal(5))
        val solid =
            FillExtrusionLayer(LAYER, flat.sourceId).apply {
                sourceLayer = "building"
                minZoom = FAR.toFloat()
                setProperties(
                    PropertyFactory.fillExtrusionColor(
                        Expression.interpolate(
                            Expression.linear(),
                            height,
                            // A tall one is lighter, so that a tower stands out from the houses round it.
                            Expression.stop(0, Expression.color(if (dark) LOW else PLAIN_LOW)),
                            Expression.stop(60, Expression.color(if (dark) TALL else PLAIN_TALL)),
                        )
                    ),
                    PropertyFactory.fillExtrusionHeight(height),
                    PropertyFactory.fillExtrusionBase(
                        Expression.coalesce(Expression.get("render_min_height"), Expression.literal(0))
                    ),
                    PropertyFactory.fillExtrusionOpacity(0f),
                )
            }
        // Over every road and piece of ground, or those would be painted across the walls.
        val ground = style.layers.lastOrNull { (it is FillLayer || it is LineLayer) && !it.id.startsWith("kue-") }
        style.addLayerAbove(solid, (ground ?: flat).id)
    }

    /**
     * Stands the buildings up, or takes them away: from straight above they would only hide the streets. Only how clear
     * they are is changed, as anything more has the map laid out again, and it can stay empty until it is moved.
     */
    fun show(style: Style, up: Boolean) {
        style
            .getLayerAs<FillExtrusionLayer>(LAYER)
            ?.setProperties(PropertyFactory.fillExtrusionOpacity(if (up) 0.85f else 0f))
    }

    private const val LOW = 0xFF263A64.toInt()
    private const val TALL = 0xFF4E68A2.toInt()
    private const val PLAIN_LOW = 0xFFDDE1E8.toInt()
    private const val PLAIN_TALL = 0xFFB4BECF.toInt()
}
