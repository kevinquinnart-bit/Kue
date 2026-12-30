// v2026.12.30
package art.kquinn.kuego

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.UIKitInteropInteractionMode
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kue.base.Swift
import kue.base.format
import platform.UIKit.UIView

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

    @OptIn(ExperimentalComposeUiApi::class)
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
        LaunchedEffect(Unit) { withContext(Dispatchers.IO) { MapStyle.loadOnce(context.applicationContext) } }
        val name = remember { UUID.randomUUID().toString() }
        val start = centre ?: me ?: Find.London
        val view = remember { Swift.ask("map.make", name, start.lat, start.lon) as? UIView }
        if (view == null) {
            Box(modifier.then(Modifier.background(K.Raised)))
            return
        }
        Swift.hear("map.hold.$name") { at ->
            val (lat, lon) = at.map { it.toString().toDouble() }
            onHold?.invoke(Pt(lat, lon))
        }
        DisposableEffect(Unit) { onDispose { Swift.hear("map.hold.$name") {} } }
        // Dark is KueGo's own: wait for it to be made, else (if it can't be fetched) the plain dark map.
        val want = Go.mapShown
        val solid = Go.solid
        val dark = MapStyle.dark
        val look =
            when {
                want != 0 -> styleUrls[want]
                dark != null -> remember(dark) { "file://" + kept(context.filesDir, dark) }
                MapStyle.failed -> styleUrls[0]
                else -> ""
            }
        val all = lines.flatMap { it.path } + marks.map { it.pt } + listOfNotNull(me)
        UIKitView(
            factory = { view },
            modifier = modifier,
            update = {
                Swift.ask(
                    "map.draw",
                    name,
                    look,
                    collection(lines.filter { it.path.size >= 2 }.map(::line)),
                    collection(marks.map(::mark)),
                    collection(listOfNotNull(me).map { feature(point(it), "") }),
                    all.flatMap { listOf(it.lat, it.lon) },
                    (centre ?: all.firstOrNull())?.let { listOf(it.lat, it.lon) } ?: emptyList<Double>(),
                    solid,
                    want == 0,
                )
            },
            onRelease = { Swift.ask("map.drop", name) },
            // A drag that starts on the map moves the map, never the page it is on.
            properties =
                UIKitInteropProperties(
                    interactionMode = UIKitInteropInteractionMode.NonCooperative,
                    isNativeAccessibilityEnabled = true,
                ),
        )
    }

    /** The map's look as a file, named by what is in it so a new look is read afresh. */
    private fun kept(folder: File, look: String): String {
        val f = File(folder, "map-look-" + look.hashCode() + ".json")
        if (!f.exists()) {
            folder.listFiles().orEmpty().filter { it.name.startsWith("map-look-") }.forEach { it.delete() }
            f.writeText(look)
        }
        return f.absolutePath
    }

    /** The Northern line's colour, black or nearly white, whichever shows on the map there is. */
    private fun shown(c: Color): Color =
        when {
            Go.mapShown == 0 && c.luminance() < 0.02f -> Color(0xFFE6E6E6)
            Go.mapShown != 0 && c.luminance() > 0.75f -> Color(0xFF111111)
            else -> c
        }

    private fun hex(c: Color) = "#%06X".format(0xFFFFFF and c.toArgb())

    private fun spot(p: Pt) = "[" + p.lon + "," + p.lat + "]"

    private fun point(p: Pt) = "{\"type\":\"Point\",\"coordinates\":" + spot(p) + "}"

    private fun feature(shape: String, more: String) =
        "{\"type\":\"Feature\",\"geometry\":$shape,\"properties\":{$more}}"

    private fun line(l: MapLine) =
        feature(
            "{\"type\":\"LineString\",\"coordinates\":[" + l.path.joinToString(",") { spot(it) } + "]}",
            "\"c\":\"" + hex(shown(l.colour)) + "\",\"d\":" + (if (l.dashed) 1 else 0),
        )

    private fun mark(m: MapMark) =
        feature(point(m.pt), "\"c\":\"" + hex(shown(m.colour)) + "\",\"r\":" + (if (m.big) 8 else 5))

    private fun collection(of: List<String>) =
        "{\"type\":\"FeatureCollection\",\"features\":[" + of.joinToString(",") + "]}"
}
