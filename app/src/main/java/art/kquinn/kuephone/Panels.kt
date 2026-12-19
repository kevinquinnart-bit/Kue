package art.kquinn.kuephone

import org.json.JSONObject

/**
 * The Kue card's panels, each its own piece (v5, 19 December 2026: Now playing, and panels from the other Kue apps
 * ([AppPanels]); v4, 19 December 2026: Search, Camera and Settings each a panel of their own too,
 * beside the bar with all three; v3, 19 December 2026: any panel can also go on any page on its own, as often as
 * wanted, like a widget ([addPanelWidget]); v2, 19 December 2026: widths in quarters of a line, a height of their own, and
 * any size between [MIN_SIZE] and [MAX_SIZE], for sizing by hand on the card; v1, 19 December 2026, Kevin: "make all these panels splittable so that they
 * can all be added in settings or not and configured and sized ... the current panels and size of panels to be the
 * default"). Kept apart from Android so it can be tested on a computer.
 *
 * Which panels show and in what order is [Layout.panels]; how each is drawn is its [PanelLook]. Panels next to each other
 * can share one box ([PanelLook.joined]); two half-width panels side by side share a line. Out of the box this is the card
 * as it was: the weather on its own, then the time and health side by side over the diary in one box, then Search, Camera
 * and Settings.
 */
object Panels {
    const val WEATHER = "weather"
    const val TIME = "time"
    const val HEALTH = "health"
    const val DIARY = "diary"
    const val TOOLS = "tools"
    const val DIAL = "dial"
    const val SEARCH = "search"
    const val CAMERA = "camera"
    const val SETTINGS = "settings"
    const val PLAYING = "playing"

    /** Every panel KuePhone draws itself, in the order they start in. The other Kue apps' panels come after ([AppPanels]). */
    val ALL = listOf(WEATHER, TIME, HEALTH, DIARY, TOOLS, DIAL, SEARCH, CAMERA, SETTINGS, PLAYING)

    /** A panel KuePhone knows how to draw: its own, or one from another Kue app. */
    fun known(key: String): Boolean = key in ALL || AppPanels.isApp(key)

    /** The ones on to start. */
    val START = listOf(WEATHER, TIME, HEALTH, DIARY, TOOLS)

    /** Each panel's name in Settings. */
    fun name(key: String): String = when (key) {
        WEATHER -> "Weather"
        TIME -> "Time and date"
        HEALTH -> "Health"
        DIARY -> "Diary"
        TOOLS -> "Search, Camera and Settings"
        DIAL -> "Quick dial"
        SEARCH -> "Search"
        CAMERA -> "Camera"
        SETTINGS -> "Settings"
        PLAYING -> "Now playing"
        else -> if (AppPanels.isApp(key)) AppPanels.name(key) else key
    }

    /** What each one shows, for Settings. */
    fun about(key: String): String = when (key) {
        WEATHER -> "The five days ahead. Tap for the week."
        TIME -> "The time, date and next alarm."
        HEALTH -> "Your chosen readings from Health Connect. Tap one for the data behind it."
        DIARY -> "Today's and the next appointments."
        TOOLS -> "One bar with Search, Camera and Settings. Shown when the card runs its page with apps in it."
        DIAL -> "Up to six people to ring with one tap."
        SEARCH -> "Search apps, contacts and the web."
        CAMERA -> "Opens the camera."
        SETTINGS -> "The phone's settings or KuePhone's."
        PLAYING -> "What's playing in KueSounds or any other player, with play, pause and skip."
        else -> if (AppPanels.isApp(key)) "From the app itself; a tap opens it there." else ""
    }

    /** The sizes offered in Settings, and their names; a pinch on the card gives anything from [MIN_SIZE] to [MAX_SIZE]. */
    val SIZES = listOf(0.85f, 1f, 1.15f, 1.3f)
    val SIZE_NAMES = listOf("Smaller", "Normal", "Bigger", "Biggest")
    const val MIN_SIZE = 0.7f
    const val MAX_SIZE = 1.6f

    /** A size kept within bounds, to the nearest 5%. */
    fun sized(s: Float): Float = Math.round(s.coerceIn(MIN_SIZE, MAX_SIZE) * 20f) / 20f

    /** The nearest of [SIZES], for Settings. */
    fun nearest(s: Float): Int = SIZES.indices.minByOrNull { kotlin.math.abs(SIZES[it] - s) } ?: 1

    /** A width's name in Settings and on the card. */
    val WIDTH_NAMES = listOf("Quarter", "Half", "Three quarters", "Full")

    /** The lowest a panel's own height can be set, in dp. */
    const val MIN_HEIGHT = 48

    /** How a panel starts out, so the card looks as it always has. */
    fun standard(key: String): PanelLook = when (key) {
        TIME -> PanelLook(width = 2, grow = true)
        HEALTH -> PanelLook(width = 2, joined = true)
        DIARY -> PanelLook(joined = true)
        else -> PanelLook()
    }

    /**
     * Panels saved before they were split (before 19 December 2026): "diary" then meant the weather, the diary and the
     * Search bar together. Turned into today's panels, in the order the card drew them.
     */
    fun upgrade(old: List<String>): List<String> {
        val was = old.map { if (it == "weather" || it == "agenda") DIARY else it }.toSet()
        return buildList {
            if (DIARY in was) add(WEATHER)
            if (TIME in was) add(TIME)
            if (HEALTH in was) add(HEALTH)
            if (DIARY in was) { add(DIARY); add(TOOLS) }
            if (DIAL in was) add(DIAL)
        }
    }

    /** One line inside a box: panels side by side whose widths come to a whole line or less. */
    data class Line(val keys: List<String>)

    /** One rounded box on the card and the lines in it. [grow]: it takes the spare height when the card runs its page. */
    data class Box(val lines: List<Line>, val grow: Boolean) {
        val keys: List<String> get() = lines.flatMap { it.keys }
    }

    /**
     * The panels [on], in order, put into boxes and lines. A panel joins the box before it when it says so (Search,
     * Camera and Settings is always a bar of its own); panels next to each other in a box share a line while their widths
     * (quarters) come to four or less.
     */
    fun boxes(on: List<String>, look: (String) -> PanelLook): List<Box> {
        val groups = ArrayList<MutableList<String>>()
        for (k in on) {
            val join = look(k).joined && k != TOOLS && groups.isNotEmpty() && groups.last().last() != TOOLS
            if (join) groups.last() += k else groups += mutableListOf(k)
        }
        return groups.map { g ->
            val lines = ArrayList<Line>()
            var line = ArrayList<String>()
            var used = 0
            for (k in g) {
                val w = look(k).width
                if (line.isNotEmpty() && used + w > 4) { lines += Line(line); line = ArrayList(); used = 0 }
                line += k
                used += w
            }
            if (line.isNotEmpty()) lines += Line(line)
            Box(lines, g.any { look(it).grow })
        }
    }
}

/**
 * How one panel is drawn: its [width] in quarters of a line (the panels in a line share it in that proportion, so one on
 * its own fills it); taking the spare height when the card runs its page; its [size] (1 = normal; everything in it
 * scales); whether it shares a box with the panel before it; and its own [height] in dp (0: as tall as it needs; never
 * less than it needs, so nothing is cut).
 */
data class PanelLook(val width: Int = 4, val grow: Boolean = false, val size: Float = 1f, val joined: Boolean = false, val height: Int = 0) {
    fun toJson(): JSONObject = JSONObject().put("w", width).put("g", grow).put("s", size.toDouble()).put("j", joined).put("ht", height)

    companion object {
        fun fromJson(o: JSONObject?, key: String): PanelLook {
            val d = Panels.standard(key)
            if (o == null) return d
            return PanelLook(
                // Saved before quarters: "h" was half width.
                if (o.has("w")) o.optInt("w", d.width).coerceIn(1, 4) else if (o.has("h")) (if (o.optBoolean("h")) 2 else 4) else d.width,
                o.optBoolean("g", d.grow),
                Panels.sized(o.optDouble("s", d.size.toDouble()).toFloat()),
                o.optBoolean("j", d.joined),
                o.optInt("ht", 0).let { if (it <= 0) 0 else it.coerceAtLeast(Panels.MIN_HEIGHT) },
            )
        }
    }
}

/** How panel [key] is drawn on this home screen. */
fun Layout.look(key: String): PanelLook = panelLooks[key] ?: Panels.standard(key)

/** Changes how panel [key] is drawn. */
fun Layout.withLook(key: String, change: (PanelLook) -> PanelLook): Layout = copy(panelLooks = panelLooks + (key to change(look(key))))

/** Moves panel [key] one place earlier ([by] -1) or later (+1) among those showing. */
fun Layout.movePanel(key: String, by: Int): Layout {
    val i = panels.indexOf(key)
    val j = i + by
    if (i < 0 || j !in panels.indices) return this
    val l = panels.toMutableList()
    l[i] = l[j].also { l[j] = l[i] }
    return copy(panels = l)
}

/** The panels and their looks as they start out. */
fun Layout.standardPanels(): Layout = copy(panels = Panels.START, panelLooks = emptyMap())

/** The first number given to a Kue panel on a page; each new one is one lower, so they never meet Android's own. */
const val PANEL_WIDGET_START = -1001

/** Whether widget [id] is a Kue panel on its own. */
fun isPanelWidget(id: Int): Boolean = id <= PANEL_WIDGET_START

/** How tall a panel on its own starts, before it fits itself to what it shows. */
fun Panels.startHeight(key: String): Int = when (key) {
    Panels.WEATHER -> 150
    Panels.TIME -> 110
    Panels.HEALTH -> 130
    Panels.DIARY -> 100
    Panels.DIAL -> 230
    else -> 60
}

/** Puts panel [key] on page [page] on its own, full width, where there is room. */
fun Layout.addPanelWidget(key: String, page: Int): Layout {
    val used = (panelWidgets.keys + widgets.map { it.widgetId }).filter { isPanelWidget(it) }
    val id = (used.minOrNull() ?: (PANEL_WIDGET_START + 1)) - 1
    return addWidget(WidgetSlot(id, Panels.startHeight(key), 100, page)).copy(panelWidgets = panelWidgets + (id to key))
}

/** Takes a widget off, and the panel it was when it is one. */
fun Layout.removePanelWidget(id: Int): Layout = removeWidget(id).copy(panelWidgets = panelWidgets - id)
