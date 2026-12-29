// v2026.12.29
package art.kquinn.kuego

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.os.Build
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** A line on the map in a colour; [dashed] for walking. */
data class MapLine(val path: List<Pt>, val colour: Color, val dashed: Boolean = false)

/** A mark on the map in a colour. */
data class MapMark(val pt: Pt, val colour: Color, val big: Boolean = false)

object GoMap {
    val styles = listOf("Dark", "Light", "Plain")
    private val styleUrls =
        listOf(
            MapStyle.DARK_URL,
            "https://tiles.openfreemap.org/styles/liberty",
            "https://tiles.openfreemap.org/styles/positron",
        )

    /** What the map holds now, so a change of lines or marks can be drawn without building the map again. */
    private class Holder {
        var map: MapLibreMap? = null
        var style: Style? = null
        var latest: Want? = null
        var drawn: Want? = null
        var styleKey = ""
        var hold: ((Pt) -> Unit)? = null
        /** It is leaning, as it is close in. */
        var close = false
        /** The page's lines and marks have just been fitted to the map. */
        var fitted = false
    }

    @SuppressLint("ClickableViewAccessibility")
    @Composable
    fun Show(
        modifier: Modifier,
        lines: List<MapLine> = emptyList(),
        marks: List<MapMark> = emptyList(),
        me: Pt? = null,
        centre: Pt? = null,
        onHold: ((Pt) -> Unit)? = null,
    ) {
        val context = LocalContext.current
        // Screens drawn off the phone (checks on a computer) have no map engine: a plain panel stands in.
        if (Build.FINGERPRINT == "robolectric") {
            Box(modifier.then(Modifier.background(K.Raised)))
            return
        }
        remember { MapLibre.getInstance(context.applicationContext) }
        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) {
                MapStyle.loadOnce(context.applicationContext)
            }
        }
        val holder = remember { Holder() }
        val view = remember {
            MapView(context).apply {
                onCreate(null)
                // A drag that starts on the map moves the map, never the page it is on.
                setOnTouchListener { v, e ->
                    if (e.actionMasked == MotionEvent.ACTION_DOWN) v.parent?.requestDisallowInterceptTouchEvent(true)
                    false
                }
                getMapAsync { map ->
                    holder.map = map
                    map.uiSettings.isRotateGesturesEnabled = false
                    map.uiSettings.isTiltGesturesEnabled = Go.solid
                    map.uiSettings.isLogoEnabled = false
                    map.addOnMapLongClickListener { at ->
                        holder.hold?.invoke(Pt(at.latitude, at.longitude))
                        holder.hold != null
                    }
                    map.moveCamera(
                        CameraUpdateFactory.newLatLngZoom(
                            LatLng((centre ?: me ?: Find.London).lat, (centre ?: me ?: Find.London).lon),
                            13.0,
                        )
                    )
                    map.addOnCameraIdleListener { lean(map, holder) }
                }
            }
        }
        holder.hold = onHold
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        DisposableEffect(lifecycle) {
            val watch = LifecycleEventObserver { _, e ->
                when (e) {
                    Lifecycle.Event.ON_START -> view.onStart()
                    Lifecycle.Event.ON_RESUME -> view.onResume()
                    Lifecycle.Event.ON_PAUSE -> view.onPause()
                    Lifecycle.Event.ON_STOP -> view.onStop()
                    else -> {}
                }
            }
            lifecycle.addObserver(watch)
            view.onStart()
            view.onResume()
            onDispose {
                lifecycle.removeObserver(watch)
                view.onPause()
                view.onStop()
                view.onDestroy()
            }
        }
        AndroidView(
            factory = { view },
            modifier = modifier,
            update = {
                holder.latest = Want(lines, marks, me, centre)
                // Read here, not inside the map's own callback, so a change (the dark map arriving, a new look chosen)
                // redraws.
                val want = Go.mapShown
                val solid = Go.solid
                val darkJson = MapStyle.dark
                val darkFailed = MapStyle.failed
                view.getMapAsync { map ->
                    // Dark is KueGo's own: wait for it to be made, else (if it can't be fetched) the plain dark map.
                    val key =
                        when {
                            want != 0 -> "url$want"
                            darkJson != null -> "kue-dark:" + darkJson.hashCode()
                            darkFailed -> "url0"
                            else -> ""
                        }
                    if (key.isEmpty()) return@getMapAsync
                    map.uiSettings.isTiltGesturesEnabled = solid
                    if (holder.styleKey != key) {
                        holder.styleKey = key
                        holder.style = null
                        holder.drawn = null
                        val builder =
                            if (key.startsWith("kue-dark")) Style.Builder().fromJson(darkJson!!)
                            else Style.Builder().fromUri(styleUrls[want])
                        map.setStyle(builder) { style ->
                            holder.style = style
                            // Whatever is wanted by the time the map's look has loaded.
                            if (Go.solid) GoSolid.add(style)
                            holder.latest?.let { put(map, style, holder, it) }
                        }
                    } else {
                        val style = holder.style ?: return@getMapAsync
                        val w = holder.latest ?: return@getMapAsync
                        if (holder.drawn != w) put(map, style, holder, w)
                        lean(map, holder)
                    }
                }
            },
        )
    }

    /** What a page wants on the map. */
    private data class Want(val lines: List<MapLine>, val marks: List<MapMark>, val me: Pt?, val centre: Pt?)

    private fun hex(c: Color) = String.format("#%06X", 0xFFFFFF and c.toArgb())

    /** The Northern line's colour, black or nearly white, whichever shows on the map there is. */
    private fun shown(c: Color): Color =
        when {
            Go.mapShown == 0 && c.luminance() < 0.02f -> Color(0xFFE6E6E6)
            Go.mapShown != 0 && c.luminance() > 0.75f -> Color(0xFF111111)
            else -> c
        }

    private fun put(map: MapLibreMap, style: Style, holder: Holder, w: Want) {
        val leaning = holder.close
        // Fitted from straight above, whether it leans or was on its way there: what is in view depends on it.
        if (map.cameraPosition.tilt > 0) map.moveCamera(CameraUpdateFactory.tiltTo(0.0))
        holder.fitted = draw(map, style, w)
        holder.drawn = w
        holder.close = false
        lean(map, holder, atOnce = leaning)
        GoSolid.show(style, holder.close)
    }

    /**
     * As the map comes to rest close in, it leans back so the buildings stand up; as it goes far out again it lies
     * flat. In between it stays as it was, and so does a map tilted by hand.
     */
    private fun lean(map: MapLibreMap, holder: Holder, atOnce: Boolean = false) {
        // Not until the page's own places are on it: before that it is only on its way there.
        if (holder.drawn == null) return
        val at = map.cameraPosition
        val close = GoSolid.close(Go.solid, at.zoom, holder.close)
        if (close == holder.close) return
        holder.close = close
        holder.style?.let { GoSolid.show(it, close) }
        // Leaning brings the near corners in, so what was fitted to the map is seen from a little further back.
        val zoom = if (close && holder.fitted) GoSolid.back(at.zoom) else at.zoom
        holder.fitted = false
        val to = CameraPosition.Builder(at).tilt(if (close) GoSolid.LEAN else 0.0).zoom(zoom).build()
        val move = CameraUpdateFactory.newCameraPosition(to)
        if (atOnce || !ValueAnimator.areAnimatorsEnabled()) map.moveCamera(move)
        else map.easeCamera(move, KueMotion.OPEN)
    }

    /** Puts [w] on the map and in view; true when there was more than one place to fit in. */
    private fun draw(map: MapLibreMap, style: Style, w: Want): Boolean {
        val lines = w.lines
        val marks = w.marks
        val me = w.me
        val centre = w.centre
        val lineFeatures =
            lines
                .filter { it.path.size >= 2 }
                .map { l ->
                    Feature.fromGeometry(LineString.fromLngLats(l.path.map { Point.fromLngLat(it.lon, it.lat) }))
                        .apply {
                            addStringProperty("c", hex(shown(l.colour)))
                            addBooleanProperty("d", l.dashed)
                        }
                }
        val markFeatures = marks.map { m ->
            Feature.fromGeometry(Point.fromLngLat(m.pt.lon, m.pt.lat)).apply {
                addStringProperty("c", hex(shown(m.colour)))
                addNumberProperty("r", if (m.big) 8 else 5)
            }
        }
        val meFeatures = listOfNotNull(me?.let { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) })

        fun source(id: String, f: List<Feature>) {
            val s = style.getSourceAs<GeoJsonSource>(id)
            if (s == null) style.addSource(GeoJsonSource(id, FeatureCollection.fromFeatures(f)))
            else s.setGeoJson(FeatureCollection.fromFeatures(f))
        }
        source("kue-lines", lineFeatures)
        source("kue-marks", markFeatures)
        source("kue-me", meFeatures)
        if (style.getLayer("kue-lines-solid") == null) {
            style.addLayer(
                LineLayer("kue-lines-solid", "kue-lines")
                    .withFilter(Expression.eq(Expression.get("d"), false))
                    .withProperties(
                        PropertyFactory.lineColor(Expression.get("c")),
                        PropertyFactory.lineWidth(5f),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                    )
            )
            style.addLayer(
                LineLayer("kue-lines-dashed", "kue-lines")
                    .withFilter(Expression.eq(Expression.get("d"), true))
                    .withProperties(
                        PropertyFactory.lineColor(Expression.get("c")),
                        PropertyFactory.lineWidth(4f),
                        PropertyFactory.lineDasharray(arrayOf(0.1f, 1.8f)),
                        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    )
            )
            style.addLayer(
                CircleLayer("kue-marks", "kue-marks")
                    .withProperties(
                        PropertyFactory.circleColor(Expression.get("c")),
                        PropertyFactory.circleRadius(Expression.get("r")),
                        PropertyFactory.circleStrokeColor("#0E1626"),
                        PropertyFactory.circleStrokeWidth(2f),
                    )
            )
            style.addLayer(
                CircleLayer("kue-me", "kue-me")
                    .withProperties(
                        PropertyFactory.circleColor("#5CCEFF"),
                        PropertyFactory.circleRadius(8f),
                        PropertyFactory.circleStrokeColor("#FFFFFF"),
                        PropertyFactory.circleStrokeWidth(3f),
                    )
            )
        }
        // Everything drawn in view; else the centre asked for; else where you are.
        val all = lines.flatMap { it.path } + marks.map { it.pt } + listOfNotNull(me)
        if (all.size >= 2) {
            val b = LatLngBounds.Builder()
            all.forEach { b.include(LatLng(it.lat, it.lon)) }
            runCatching { map.moveCamera(CameraUpdateFactory.newLatLngBounds(b.build(), 90)) }
            if (map.cameraPosition.zoom > 17) map.moveCamera(CameraUpdateFactory.zoomTo(16.0))
            return true
        }
        (centre ?: all.firstOrNull())?.let {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(it.lat, it.lon), 15.0))
        }
        return false
    }
}
