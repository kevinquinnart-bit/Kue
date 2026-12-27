// v2026.12.27.5
package art.kquinn.kuephone

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.json.JSONObject

/** The colours something can have, by the number each is kept as: one of these, or the colour itself (0xAARRGGBB). */
object Paint {
    /** As it comes: what that is goes by what it is on ([settled]). */
    const val OWN = 0L
    const val NONE = 1L

    /** The dark box of the home screen, and the shade a small one has in a box. For a border, its fine line. */
    const val BOX = 2L
    const val LIGHTER = 3L

    /** Kue yellow and Kue blue, deeper on a light page. */
    const val YELLOW = 4L
    const val BLUE = 5L

    /** The wallpaper's own. */
    const val WALL = -1L

    const val RED = 0xFFFF7B72

    /** The ones to choose from, in the order they are offered. */
    val ALL: List<Pair<Long, String>> =
        listOf(
            0xFFFFD23F to "Yellow",
            0xFF5CCEFF to "Blue",
            0xFFFFFFFF to "White",
            0xFF111111 to "Black",
            0xFF7CE38B to "Green",
            RED to "Red",
            0xFFB79CFF to "Purple",
            0xFFFFA24C to "Orange",
            0xFFFF9BD2 to "Pink",
            0xFF3FD0C0 to "Teal",
            0xFF2F6BFF to "Deep blue",
            0xFF8A94A6 to "Grey",
        )

    /** How many hues across and shades down there are in the whole range of them. */
    const val HUES = 12
    const val SHADES = 6

    /** The one in column [hue] and row [shade] of the whole range: the first row greys, then pale down to dark. */
    fun ranged(hue: Int, shade: Int): Long {
        val c =
            if (shade == 0) Color.hsv(0f, 0f, 1f - hue / (HUES - 1f))
            else {
                val pale = floatArrayOf(0.3f, 0.6f, 0.9f, 0.9f, 0.85f)[shade - 1]
                val light = floatArrayOf(1f, 1f, 0.95f, 0.65f, 0.35f)[shade - 1]
                Color.hsv(hue * 360f / HUES, pale, light)
            }
        val (r, g, b) = listOf(c.red, c.green, c.blue).map { Math.round(it * 255f).toLong() }
        return 0xFF000000 or (r shl 16) or (g shl 8) or b
    }

    /** [code] as a colour to draw in; null for as it comes and for none at all. */
    fun of(code: Long): Color? =
        when (code) {
            OWN,
            NONE -> null
            BOX -> K.Panel
            LIGHTER -> K.Raised
            YELLOW -> K.Accent
            BLUE -> K.KueBlue
            WALL -> if (Phone.wallColour != 0L) Color(Phone.wallColour.toInt()) else K.Page
            else -> Color(code.toInt())
        }

    /** Whether [code] is a colour, not none nor one of the dark ones everything comes in. */
    fun bright(code: Long): Boolean = code !in OWN..LIGHTER

    /** What can be read on [fill]: dark, or white. */
    fun against(fill: Color): Color = if (fill.luminance() > 0.22f) K.Dark else Color.White
}

/** [code] as a colour ([Paint]), white where it is none. */
internal fun colourOf(code: Long): Color = Paint.of(code) ?: Color.White

/** What is being dressed: something small, a box or what fills one, or a bar of buttons. */
enum class Wear {
    SMALL,
    BOX,
    BAR,
}

/**
 * How one thing on the home screen is dressed. [fill], [edge] (its border), [ink] (its signs) and [text] (its words)
 * are colours by number ([Paint]), 0 as it comes; [solid] is how strong the fill is, in hundredths, and [wide] the
 * border, in dp (0 as it comes). [shape]: 0 rounded, 1 round, 2 slightly rounded, 3 rounder, 4 sharp; [word] whether it
 * says its name, and [put] where: 0 wherever there is room for it, if there is; 1 beside its sign and 2 under it,
 * however little room there is. [face]: how the battery is drawn, 0 a ring, 1 a battery, 2 just the number, 3 an
 * upright battery with bars in it; [sign] another drawing in place of its own. [size] is that of its signs or icons and
 * [letters] that of its words, in hundredths of as they come.
 *
 * For apps in rows: [shrinks], their names get smaller with their icons; [across] how many to a row (0 as it comes);
 * [least] how low their box has been pulled, in dp, their icons made smaller to fit it (0: never lower than they need).
 */
data class PanelStyle(
    val fill: Long = Paint.OWN,
    val solid: Int = 100,
    val edge: Long = Paint.OWN,
    val wide: Int = 0,
    val ink: Long = Paint.OWN,
    val text: Long = Paint.OWN,
    val shape: Int = 0,
    val word: Boolean = true,
    val put: Int = 0,
    val face: Int = 0,
    val sign: String = "",
    val size: Int = 100,
    val letters: Int = 100,
    val shrinks: Boolean = false,
    val across: Int = 0,
    val least: Int = 0,
) {
    fun toJson(): JSONObject =
        JSONObject()
            .put("fill", fill)
            .put("solid", solid)
            .put("edge", edge)
            .put("wide", wide)
            .put("ink", ink)
            .put("text", text)
            .put("s", shape)
            .put("w", word)
            .put("put", put)
            .put("f", face)
            .put("sign", sign)
            .put("size", size)
            .put("letters", letters)
            .put("shrinks", shrinks)
            .put("across", across)
            .put("least", least)

    /**
     * The same with nothing left to go by where it is: its fill and its border as they really are on [wear], [inBox]
     * with others or by itself. A thing by itself has the dark box; a small one in a box a light shade; anything bigger
     * in one nothing, the box round them all being enough; a bar is a bar wherever it is.
     */
    fun settled(wear: Wear, inBox: Boolean): PanelStyle {
        val own = if (!inBox || wear == Wear.BAR) Paint.BOX else if (wear == Wear.SMALL) Paint.LIGHTER else Paint.NONE
        val f = if (fill == Paint.OWN) own else fill
        return copy(
            fill = f,
            solid = if (fill == Paint.OWN && f == Paint.LIGHTER) solid / 2 else solid,
            edge = if (edge != Paint.OWN) edge else if (f == Paint.BOX) Paint.BOX else Paint.NONE,
        )
    }

    /** Whether its name was asked for beside its sign or under it, and so is there however small it is. */
    val asked: Boolean
        get() = word && put > 0

    /** Whether there is a box to see round it. */
    fun boxed(wear: Wear, inBox: Boolean): Boolean =
        settled(wear, inBox).let { it.fill != Paint.NONE || it.edge != Paint.NONE }

    companion object {
        /** The colours an earlier version kept by their place among these. */
        internal val OLD = listOf(0xFFFFD23F, 0xFF5CCEFF, 0xFFFFFFFF, 0xFF7CE38B, Paint.RED, 0xFFB79CFF, 0xFFFFA24C)

        /**
         * As kept by [toJson]. One from an earlier version, a look and a colour, is turned into what it looked like, by
         * whether it is on something [small] and whether that is [inBox] with others.
         */
        fun fromJson(o: JSONObject, small: Boolean = true, inBox: Boolean = false): PanelStyle {
            val s =
                PanelStyle(
                    shape = o.optInt("s").coerceIn(0, 4),
                    word = o.optBoolean("w", true),
                    put = o.optInt("put").coerceIn(0, 2),
                    face = o.optInt("f").coerceIn(0, 3),
                )
            if (o.has("l")) return s.asLooked(o.optInt("l"), OLD.getOrNull(o.optInt("c", -1)), small, inBox)
            return s.copy(
                fill = o.optLong("fill"),
                solid = o.optInt("solid", 100).coerceIn(10, 100),
                edge = o.optLong("edge"),
                wide = o.optInt("wide").coerceIn(0, 8),
                ink = o.optLong("ink"),
                text = o.optLong("text"),
                sign = o.optString("sign"),
                size = o.optInt("size", 100).coerceIn(40, 200),
                letters = o.optInt("letters", 100).coerceIn(50, 200),
                shrinks = o.optBoolean("shrinks"),
                across = o.optInt("across").coerceIn(0, 10),
                least = o.optInt("least").coerceAtLeast(0),
            )
        }

        /** [look]: 0 a box, 1 none, 2 filled, 3 an outline, in [colour] (null: as it came). */
        private fun PanelStyle.asLooked(look: Int, colour: Long?, small: Boolean, inBox: Boolean): PanelStyle {
            val c = colour ?: Paint.OWN
            val signs = if (small) c else Paint.OWN
            return when (look) {
                1 -> copy(fill = Paint.NONE, ink = signs)
                2 -> copy(fill = if (small) colour ?: Paint.YELLOW else Paint.LIGHTER)
                3 -> copy(fill = Paint.NONE, edge = colour ?: Paint.BLUE, wide = 2, ink = signs)
                else -> if (inBox || colour == null) copy(ink = signs) else copy(edge = c, wide = 1, ink = signs)
            }
        }
    }
}

/** What [id] is, to dress it. */
fun Layout.wearOf(id: Int): Wear =
    when (panelWidgets[id]) {
        in Panels.BUTTONS -> Wear.SMALL
        Panels.TOOLS -> Wear.BAR
        else -> if (id == Styles.SEARCH) Wear.BAR else Wear.BOX
    }

/** How [id] is dressed. Another app's widget comes with nothing round it. */
fun Layout.styleFor(id: Int): PanelStyle =
    panelStyles[id]
        ?: when {
            People.idOf(panelWidgets[id]) != null -> PanelStyle(fill = Paint.NONE, shape = 1)
            panelWidgets[id] == Sos.KEY -> PanelStyle(fill = Paint.RED)
            id >= 0 && id !in panelWidgets -> PanelStyle(fill = Paint.NONE)
            else -> PanelStyle()
        }

fun Layout.withStyle(id: Int, change: (PanelStyle) -> PanelStyle): Layout =
    copy(panelStyles = panelStyles + (id to change(styleFor(id))))

/**
 * Everything that is the same kind of thing as [id]: all the small ones but SOS, which keeps its red so it is never
 * hard to find; or every box on the pages and the feed.
 */
fun Layout.alike(id: Int): List<Int> =
    if (small(id)) panelWidgets.keys.filter { it == id || small(it) && panelWidgets[it] != Sos.KEY }
    else widgets.filter { it.page != Layout.DOCK_PAGE && !small(it.widgetId) }.map { it.widgetId }

/** All of those in the colours, border and corners of [id]; what each says and shows stays its own. */
fun Layout.alikeAs(id: Int): Layout {
    val s = styleFor(id).settled(wearOf(id), boxOf(id) != null)
    val by = small(id)
    return alike(id).fold(this) { l, other ->
        l.withStyle(other) { o ->
            val same =
                o.copy(
                    fill = s.fill,
                    solid = s.solid,
                    edge = s.edge,
                    wide = s.wide,
                    ink = s.ink,
                    text = s.text,
                    shape = s.shape,
                )
            if (by) same.copy(size = s.size, letters = s.letters) else same
        }
    }
}

/**
 * How far the corners of box [w], [tall] dp high, really bend, as [Styles.dressed] draws it: never more than half its
 * height.
 */
fun Layout.bendOf(w: WidgetSlot, tall: Float): Float {
    val shape = if (People.idOf(panelWidgets[w.widgetId]) == null) styleFor(w.widgetId).shape else 0
    val bend =
        when (shape) {
            1 -> tall / 2
            2 -> 6f
            3 -> 26f
            4 -> 0f
            else -> 18f
        }
    return minOf(bend, tall / 2)
}

/**
 * The bend of the box at each corner of the dock: top left, top right, bottom right, bottom left. Under 0 where an
 * app's row is at that corner, not a box ([only]: there are none).
 */
fun Layout.dockBends(only: Boolean, tall: (WidgetSlot) -> Float = { it.heightDp.toFloat() }): List<Float> {
    val lines =
        widgets
            .filter { it.page == Layout.DOCK_PAGE }
            .let { d -> if (dockAllButtons()) d.chunked(DOCK_LINE) else listOf(d) }
    if (lines.isEmpty() || lines[0].isEmpty()) return List(4) { -1f }
    fun at(w: WidgetSlot) = bendOf(w, tall(w))
    return listOf(at(lines[0].first()), at(lines[0].last())) +
        if (only) listOf(at(lines.last().last()), at(lines.last().first())) else listOf(-1f, -1f)
}

/**
 * What the things in a box are drawn in: [words], [soft] the quieter ones, [sign] and [cue] their signs and what stands
 * out in blue, and [shade] a small box among them (null: the usual). [one]: every sign is in that one colour, whatever
 * its own; [filled]: the box is a colour, where a red or a green to say something might not be seen.
 */
data class Inks(
    val words: Color,
    val soft: Color,
    val sign: Color,
    val cue: Color,
    val shade: Color? = null,
    val one: Boolean = false,
    val filled: Boolean = false,
) {
    companion object {
        /** The usual ones. */
        fun own(): Inks = Inks(K.Ink, K.Soft, K.Accent, K.KueBlue)

        /** The ones on a box in [fill]: those of a light page on white, of a dark one on black, or one that shows. */
        fun on(fill: Color): Inks =
            when {
                fill.luminance() > 0.8f ->
                    Inks(
                        Color(0xFF101828),
                        Color(0xFF4B5563),
                        Color(0xFF946300),
                        Color(0xFF0A6FB0),
                        Color(0xFF101828).copy(alpha = 0.07f),
                    )
                fill.luminance() < 0.08f ->
                    Inks(
                        Color.White,
                        Color(0xFFB9C2D3),
                        Color(0xFFFFD23F),
                        Color(0xFF5CCEFF),
                        Color.White.copy(alpha = 0.1f),
                    )
                else -> plain(fill)
            }

        /** All of it in the one that can be read on [fill]. */
        fun plain(fill: Color): Inks =
            Paint.against(fill).let {
                Inks(it, it.copy(alpha = 0.72f), it, it, it.copy(alpha = 0.12f), one = true, filled = true)
            }
    }
}

/** Those of the box something is in; null where they are the usual ones. */
val LocalInks = compositionLocalOf<Inks?> { null }

/** The colours to draw with in a box: its own, where it has been given some. */
object Pen {
    val words: Color
        @Composable @ReadOnlyComposable get() = LocalInks.current?.words ?: K.Ink

    val soft: Color
        @Composable @ReadOnlyComposable get() = LocalInks.current?.soft ?: K.Soft

    val sign: Color
        @Composable @ReadOnlyComposable get() = LocalInks.current?.sign ?: K.Accent

    val cue: Color
        @Composable @ReadOnlyComposable get() = LocalInks.current?.cue ?: K.KueBlue

    /** The thin line between two things in a box. */
    val line: Color
        @Composable @ReadOnlyComposable get() = words.copy(alpha = 0.14f)

    /** Whether the box is a colour. */
    val filled: Boolean
        @Composable @ReadOnlyComposable get() = LocalInks.current?.filled == true
}
