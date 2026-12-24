// v2026.12.24
package art.kquinn.kuephone

import kotlin.math.ceil
import org.json.JSONObject

/**
 * What KuePhone draws on a home screen, each its own piece: alone in a box or in one with others (Boxes.kt). Kept apart
 * from Android so it can be tested on a computer. A new home screen starts from [Layout.panels] and how each is drawn
 * ([PanelLook]): the weather on its own, then the time and health side by side over the diary in one box, then Search,
 * Camera and Settings.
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
    const val APPS = "apps"
    const val BATTERY = "battery"
    /** A box with several of these in it. */
    const val BOX = "box"
    /** The rows of apps and folders that sort themselves; there is one of it ([KueCard]). */
    const val ROWS = "rows"
    /** The phone's own signs (Wi-Fi, signal, battery), for when its own bar along the top is off. */
    const val STATUS = "status"
    /** The days to the first countdown. */
    const val COUNTDOWN = "countdown"
    /** One health reading: this and which ([Health.Kind]). */
    const val READING = "h:"

    /** Which reading [key] is; null when it isn't one. */
    fun reading(key: String?): String? = key?.takeIf { it.startsWith(READING) }?.drop(READING.length)

    private val READING_NAMES =
        mapOf(
            "steps" to "Steps",
            "distance" to "Distance",
            "sleep" to "Sleep",
            "heart" to "Heart rate",
            "oxygen" to "Blood oxygen",
            "calories" to "Calories",
        )

    /** Every reading there is, as a panel. */
    val READINGS: List<String> = READING_NAMES.keys.map { READING + it }

    /** Small buttons: put on one place wide, side by side, and dressed as wanted ([PanelStyle]). */
    val BUTTONS: Set<String> =
        (setOf(SEARCH, CAMERA, SETTINGS, BATTERY) + Functions.KEYS).let { all ->
            // One person's photo ([People]) is one too, whoever they are, and one health reading.
            object : Set<String> by all {
                override fun contains(element: String): Boolean =
                    element in all || People.idOf(element) != null || reading(element) != null
            }
        }

    /** A button's share of a page [cols] places across: one place, or two when the places are tiny. */
    fun buttonPct(cols: Int): Int = Math.round(100f * (if (cols > 6) 2 else 1) / cols.coerceAtLeast(1))

    /**
     * Every panel KuePhone draws itself, in the order they start in. The other Kue apps' panels come after
     * ([AppPanels]).
     */
    val ALL = listOf(WEATHER, TIME, HEALTH, DIARY, TOOLS, DIAL, APPS, SEARCH, CAMERA, SETTINGS, PLAYING, BATTERY)

    /** A panel KuePhone knows how to draw: its own, or one from another Kue app. */
    fun known(key: String): Boolean =
        key in ALL ||
            key == BOX ||
            key == ROWS ||
            key == STATUS ||
            key == COUNTDOWN ||
            reading(key) in READING_NAMES ||
            key in Functions.KEYS ||
            People.idOf(key) != null ||
            AppPanels.isApp(key)

    /** The ones on to start. */
    val START = listOf(WEATHER, TIME, HEALTH, DIARY, TOOLS)

    /** Each panel's name in Settings. */
    fun name(key: String): String =
        when (key) {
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
            BATTERY -> "Battery"
            APPS -> "Apps and folders"
            ROWS -> "Rows of apps"
            BOX -> "Dashboard"
            STATUS -> "Phone signs"
            COUNTDOWN -> "Countdown"
            else ->
                READING_NAMES[reading(key)]
                    ?: Functions.name(key)
                    ?: People.name(key)
                    ?: if (AppPanels.isApp(key)) AppPanels.name(key) else key
        }

    /** Each panel's sign, for the menus. */
    fun sign(key: String): String =
        when (key) {
            WEATHER -> "M8 3.5v1.5M3.2 8.3h1.5M4.6 4.9l1.06 1.06M11.4 4.9l-1.06 1.06M5.4 10.9a3 3 0 0 1 5.2-3.2" + CLOUD
            TIME -> "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3.5 2"
            HEALTH -> "M12 20C5.5 15.3 3.5 12.2 3.5 9a4.4 4.4 0 0 1 8.5-1.6A4.4 4.4 0 0 1 20.5 9c0 3.2-2 6.3-8.5 11z"
            DIARY -> KueSettings.Icons.CALENDAR
            TOOLS -> KueSettings.Icons.SEARCH
            DIAL -> PhoneIcons.CALL
            APPS,
            ROWS -> PhoneIcons.APPS
            BOX -> PhoneIcons.WIDGET
            STATUS -> KueSettings.Icons.WEB
            COUNTDOWN -> KueSettings.Icons.CALENDAR
            PLAYING -> KueSettings.Icons.MUSIC
            else ->
                if (reading(key) != null) Health.kind(reading(key))?.icon.orEmpty().ifEmpty { FEET }
                else if (People.idOf(key) != null) PhoneIcons.CONTACT
                else if (AppPanels.isApp(key)) KueSettings.Icons.KUE else Functions.iconOf(key)
        }

    private const val FEET =
        "M8 3c1.8 0 2.8 2 2.8 4.3S9.8 11.6 8 11.6 5.2 9.6 5.2 7.3 6.2 3 8 3zM6 13.6h4v1.7a2 2 0 0 1-4 0z" +
            "M16 7c1.8 0 2.8 2 2.8 4.3s-1 4.3-2.8 4.3-2.8-2-2.8-4.3S14.2 7 16 7zM14 17.6h4v1.7a2 2 0 0 1-4 0z"

    private const val CLOUD = "M8 20h9.5a3.5 3.5 0 0 0 .3-6.99A5 5 0 0 0 8.4 13.6 3.2 3.2 0 0 0 8 20z"

    const val MIN_SIZE = 0.7f
    const val MAX_SIZE = 1.6f

    /** A size kept within bounds, to the nearest 5%. */
    fun sized(s: Float): Float = Math.round(s.coerceIn(MIN_SIZE, MAX_SIZE) * 20f) / 20f

    /** The lowest a panel's own height can be set, in dp. */
    const val MIN_HEIGHT = 48

    /** How a panel starts out, so the card looks as it always has. */
    fun standard(key: String): PanelLook =
        when (key) {
            TIME -> PanelLook(width = 2, grow = true)
            HEALTH -> PanelLook(width = 2, joined = true)
            DIARY -> PanelLook(joined = true)
            else -> PanelLook()
        }

    /**
     * Panels saved by an earlier version, where "diary" meant the weather, the diary and the Search bar together.
     * Turned into today's panels, in the order that version drew them.
     */
    fun upgrade(old: List<String>): List<String> {
        val was = old.map { if (it == "weather" || it == "agenda") DIARY else it }.toSet()
        return buildList {
            if (DIARY in was) add(WEATHER)
            if (TIME in was) add(TIME)
            if (HEALTH in was) add(HEALTH)
            if (DIARY in was) {
                add(DIARY)
                add(TOOLS)
            }
            if (DIAL in was) add(DIAL)
        }
    }

    /** One line inside a box: panels side by side whose widths come to a whole line or less. */
    data class Line(val keys: List<String>)

    /**
     * One rounded box on the card and the lines in it. [grow]: it takes the spare height when the card runs its page.
     */
    data class Box(val lines: List<Line>, val grow: Boolean) {
        val keys: List<String>
            get() = lines.flatMap { it.keys }
    }

    /**
     * The panels [on], in order, put into boxes and lines. A panel joins the box before it when it says so (Search,
     * Camera and Settings is always a bar of its own); panels next to each other in a box share a line while their
     * widths (quarters) come to four or less.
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
                if (line.isNotEmpty() && used + w > 4) {
                    lines += Line(line)
                    line = ArrayList()
                    used = 0
                }
                line += k
                used += w
            }
            if (line.isNotEmpty()) lines += Line(line)
            Box(lines, g.any { look(it).grow })
        }
    }
}

/**
 * How one panel is drawn: its [width] in quarters of a line (the panels in a line share it in that proportion, so one
 * on its own fills it); taking the spare height when the card runs its page; its [size] (1 = normal; everything in it
 * scales); whether it shares a box with the panel before it; and its own [height] in dp (0: as tall as it needs; never
 * less than it needs, so nothing is cut). [part]: its share of a line it has with others, in thousandths, once the
 * divider between them has been dragged (0: by [width]).
 */
data class PanelLook(
    val width: Int = 4,
    val grow: Boolean = false,
    val size: Float = 1f,
    val joined: Boolean = false,
    val height: Int = 0,
    val part: Int = 0,
) {
    /** What it asks of its line, against what the others there ask. */
    val asks: Int
        get() = if (part > 0) part else width * 250

    fun toJson(): JSONObject =
        JSONObject()
            .put("w", width)
            .put("g", grow)
            .put("s", size.toDouble())
            .put("j", joined)
            .put("ht", height)
            .put("p", part)

    companion object {
        fun fromJson(o: JSONObject?, key: String): PanelLook {
            val d = Panels.standard(key)
            if (o == null) return d
            return PanelLook(
                // Saved before quarters: "h" was half width.
                if (o.has("w")) o.optInt("w", d.width).coerceIn(1, 4)
                else if (o.has("h")) (if (o.optBoolean("h")) 2 else 4) else d.width,
                o.optBoolean("g", d.grow),
                Panels.sized(o.optDouble("s", d.size.toDouble()).toFloat()),
                o.optBoolean("j", d.joined),
                o.optInt("ht", 0).let { if (it <= 0) 0 else it.coerceAtLeast(Panels.MIN_HEIGHT) },
                o.optInt("p", 0).coerceIn(0, 1000),
            )
        }
    }
}

/** How panel [key] is drawn on this home screen. */
fun Layout.look(key: String): PanelLook = panelLooks[key] ?: Panels.standard(key)

/** Changes how panel [key] is drawn. */
fun Layout.withLook(key: String, change: (PanelLook) -> PanelLook): Layout =
    copy(panelLooks = panelLooks + (key to change(look(key))))

/** The first number given to a Kue panel on a page; each new one is one lower, so they never meet Android's own. */
const val PANEL_WIDGET_START = -1001

/** Whether widget [id] is KuePhone's own, not another app's. */
fun isPanelWidget(id: Int): Boolean = id <= PANEL_WIDGET_START || id == KueCard.ID

/** How tall a panel on its own starts, before it fits itself to what it shows. */
fun Panels.startHeight(key: String): Int =
    when (key) {
        Panels.WEATHER -> 150
        Panels.TIME -> 110
        Panels.HEALTH -> 130
        Panels.DIARY -> 100
        Panels.DIAL -> 230
        Panels.APPS -> 190
        Panels.ROWS -> shelfDp().toInt() + 6
        Panels.BOX -> 190
        Panels.TOOLS -> KueCard.BAR_DP + 6
        in Panels.BUTTONS -> 84
        else -> 60
    }

/** The least height panel [key] is made smaller to, so it can still be read, when a page is short of room. */
fun Panels.leastHeight(key: String): Int =
    when (key) {
        Panels.WEATHER -> 110
        Panels.TIME -> 72
        Panels.HEALTH -> 100
        Panels.DIARY -> 64
        Panels.DIAL -> 150
        Panels.APPS -> 110
        // Their icons keep their size, so just the room between them can go; the box has 2 dp over and under them.
        Panels.ROWS -> ceil(rowsDp() + 4f + Phone.gapUnderDp).toInt()
        Panels.BOX -> 110
        Panels.TOOLS -> Layout.WIDGET_MIN_DP
        in Panels.BUTTONS -> 48
        else -> 56
    }

/** Puts panel [key] on page [page] on its own, full width, making room there first when the grid is known. */
fun Layout.addPanelFitting(key: String, page: Int, g: GridSize?): Layout {
    if (g == null) return addPanelWidget(key, page)
    // A button takes the next free place, beside the others; only its own small room is made.
    if (key in Panels.BUTTONS) {
        val pct = Panels.buttonPct(g.cols)
        val across = WidgetSlot(0, 48, pct, page).span(g).second
        fun Layout.has(dp: Int) =
            page < 0 || occupancy(g).firstArea(page, WidgetSlot(0, dp, pct, page).spanOn(g, page).first, across) != null
        val usual = makeRoom(page, Panels.startHeight(key), g, across)
        val l =
            (if (usual.has(Panels.startHeight(key))) usual else makeRoom(page, Panels.leastHeight(key), g, across))
                .addPanelWidget(key, page)
        val id = l.panelWidgets.keys.min()
        return l.copy(widgets = l.widgets.map { if (it.widgetId == id) it.copy(widthPct = pct) else it })
    }
    // At its usual height if other panels can spare that, else at its least.
    val usual = makeRoom(page, Panels.startHeight(key), g)
    val l =
        if (
            page < 0 ||
                usual
                    .occupancy(g)
                    .firstArea(page, WidgetSlot(0, Panels.startHeight(key), 100, page).spanOn(g, page).first, g.cols) !=
                    null
        )
            usual
        else makeRoom(page, Panels.leastHeight(key), g)
    return l.addPanelWidget(key, page)
}

/** Puts panel [key] on page [page] on its own, full width, where there is room. */
fun Layout.addPanelWidget(key: String, page: Int): Layout {
    val id = freshId()
    return addWidget(WidgetSlot(id, Panels.startHeight(key), if (key in Panels.BUTTONS) 25 else 100, page))
        .copy(panelWidgets = panelWidgets + (id to key))
}

/** Takes [id] off, wherever it is, and with a box everything in it; on a page [wide] dp wide. */
fun Layout.removePanelWidget(id: Int, wide: Float = Store.wide, g: GridSize? = Store.grid): Layout =
    if (boxOf(id) != null) withoutTile(id, wide, g)
    else leftBy(id, g) { removeWidget(id).forgetting(inside[id]?.ids.orEmpty().toSet() + id) }

/** A new last page holding a Quick dial panel of its own. */
fun Layout.addDialPage(): Pair<Layout, Int> {
    val page = pageCount
    val next = newPage().addPanelWidget(Panels.DIAL, page)
    return next to (next.panelWidgets.keys.minOrNull() ?: 0)
}
