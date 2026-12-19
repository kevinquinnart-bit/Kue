package art.kquinn.kuephone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * The Kue card's panels, chosen and arranged (v2, 19 December 2026: a held panel's own menu; v1, 19 December 2026, Kevin: "all be added in settings or not and configured
 * and sized"): each one's switch, its place (up and down), and, opened, its width, height, size, whether it shares the box
 * above, and its own settings. Changes show on the card straight away. Opened from Settings › Kue card or the card's
 * hold menu.
 */
object PanelsSheet {
    /**
     * One panel held on the card (Kevin, 19 December 2026: "easier for the individual panels have their own hold
     * controls"): move it, size it, its width, its box, its settings, take it off, or the whole card's menu. Changes show
     * straight away and the menu stays open for more; the last three close it.
     */
    @Composable
    fun Menu(key: String) {
        val l = Store.layout
        val p = l.look(key)
        val i = l.panels.indexOf(key)
        val at = Panels.SIZES.indexOf(p.size).let { if (it < 0) 1 else it }
        val tiles = buildList {
            if (i > 0) add(Sheets.Tile(PhoneIcons.UP, "Move up") { Store.update { it.movePanel(key, -1) } })
            if (i in 0 until l.panels.lastIndex) add(Sheets.Tile(PhoneIcons.DOWN, "Move down") { Store.update { it.movePanel(key, 1) } })
            if (at > 0) add(Sheets.Tile("M5 12h14", "Smaller") { Store.update { it.withLook(key) { x -> x.copy(size = Panels.SIZES[at - 1]) } } })
            if (at < Panels.SIZES.lastIndex) add(Sheets.Tile(KueSettings.Icons.PLUS, "Bigger") { Store.update { it.withLook(key) { x -> x.copy(size = Panels.SIZES[at + 1]) } } })
            if (key != Panels.TOOLS) {
                add(Sheets.Tile(PhoneIcons.HALF, if (p.half) "Full width" else "Half width") { Store.update { it.withLook(key) { x -> x.copy(half = !x.half) } } })
                add(Sheets.Tile(PhoneIcons.TALLER, if (p.grow) "Fit to content" else "Fill spare room") { Store.update { it.withLook(key) { x -> x.copy(grow = !x.grow) } } })
                if (i > 0) add(Sheets.Tile(PhoneIcons.APART, if (p.joined) "Own box" else "Join box above") { Store.update { it.withLook(key) { x -> x.copy(joined = !x.joined) } } })
            }
            add(Sheets.Tile(KueSettings.Icons.GEAR, "Settings") { Nav.sheet = Sheet.CardPanels(key) })
            add(Sheets.Tile(KueSettings.Icons.BIN, "Take off") {
                Store.update { it.withPanel(key, false) }
                Nav.sheet = null
                Ui.say(Panels.name(key) + " is off. Settings › Kue card › Panels puts it back")
            })
            add(Sheets.Tile(PhoneIcons.WIDGET, "Whole card") { Nav.sheet = Sheet.WidgetMenu(KueCard.ID) })
        }
        Sheets.Frame(Panels.name(key)) {
            Words(describe(p), 13, K.Soft)
            Sheets.Tiles(tiles)
        }
    }

    @Composable
    fun Show(start: String? = null) {
        val look = K.look
        var open by remember(start) { mutableStateOf(start) }
        Sheets.Frame("Card panels") {
            KueSettings.Note("Switch panels on and off, move them up and down, and tap one to size it. Changes show on the card straight away.", look)
            val l = Store.layout
            // The ones showing, in their order, then the rest.
            for (k in l.panels + Panels.ALL.filter { it !in l.panels }) {
                val on = k in l.panels
                val i = l.panels.indexOf(k)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClickLabel = if (open == k) "Close" else "Size and settings") { open = if (open == k) null else k }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        Words(Panels.name(k), 16, if (on) K.Ink else K.Soft, bold = on)
                        Words(if (on) describe(l.look(k)) else "Off", 12, K.Soft)
                    }
                    if (on) {
                        IconButton(PhoneIcons.UP, "Move " + Panels.name(k) + " up", modifier = Modifier.width(40.dp)) { if (i > 0) Store.update { it.movePanel(k, -1) } }
                        IconButton(PhoneIcons.DOWN, "Move " + Panels.name(k) + " down", modifier = Modifier.width(40.dp)) { if (i < l.panels.lastIndex) Store.update { it.movePanel(k, 1) } }
                    }
                    Switch(on, Panels.name(k), look) { v -> Store.update { it.withPanel(k, v) }; if (v && k == Panels.HEALTH) Host.askSteps() }
                }
                if (open == k) Options(k, look)
            }
            Spacer(Modifier.padding(top = 4.dp))
            Button("Back to the standard card") {
                Store.update { it.standardPanels() }
                open = null
                Ui.say("Panels back as they started")
            }
        }
    }

    /** The Kue switch, as in Settings, on its own. */
    @Composable
    private fun Switch(on: Boolean, label: String, look: KueSettings.Look, onChange: (Boolean) -> Unit) {
        val x by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.tween(180), label = "switch")
        androidx.compose.foundation.layout.Box(
            Modifier.padding(start = 6.dp).width(50.dp).height(30.dp).clip(RoundedCornerShape(15.dp))
                .background(if (on) look.accent else look.soft().copy(alpha = 0.35f))
                .clickable(role = Role.Switch, onClickLabel = label) { onChange(!on) },
        ) {
            androidx.compose.foundation.layout.Box(
                Modifier.offset(x = 3.dp + 20.dp * x, y = 3.dp).size(24.dp).clip(androidx.compose.foundation.shape.CircleShape).background(androidx.compose.ui.graphics.Color.White),
            )
        }
    }

    /** A panel's look in a few words: "Half width · fills spare room · bigger · same box as above". */
    private fun describe(p: PanelLook): String = listOfNotNull(
        if (p.half) "Half width" else "Full width",
        if (p.grow) "fills spare room" else null,
        Panels.SIZE_NAMES.getOrNull(Panels.SIZES.indexOf(p.size))?.takeIf { p.size != 1f }?.lowercase(),
        if (p.joined) "same box as above" else null,
    ).joinToString(" · ")

    /** One panel opened: its width, height, size and box, then its own settings. */
    @Composable
    private fun Options(k: String, look: KueSettings.Look) {
        val p = Store.layout.look(k)
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Words(Panels.about(k), 13, K.Soft)
            if (k != Panels.TOOLS) {
                KueSettings.Choices("Width", listOf("Full", "Half"), if (p.half) 1 else 0, look) { c -> Store.update { it.withLook(k) { x -> x.copy(half = c == 1) } } }
                KueSettings.Toggle("Fill spare room", "Takes the height left over when the card runs its page with apps in it.", p.grow, look) { v -> Store.update { it.withLook(k) { x -> x.copy(grow = v) } } }
                KueSettings.Toggle("Same box as the one above", "Drawn in one box with the panel above it, a line between.", p.joined, look) { v -> Store.update { it.withLook(k) { x -> x.copy(joined = v) } } }
            }
            KueSettings.Choices("Size", Panels.SIZE_NAMES, Panels.SIZES.indexOf(p.size).coerceAtLeast(0), look) { c -> Store.update { it.withLook(k) { x -> x.copy(size = Panels.SIZES[c]) } } }
            when (k) {
                Panels.WEATHER -> Button("Weather places", icon = KueSettings.Icons.WEB) { Nav.sheet = Sheet.WeatherPlace }
                Panels.DIARY -> Button("Calendars on the card", icon = KueSettings.Icons.CALENDAR) { Nav.sheet = Sheet.CardCalendars }
                Panels.HEALTH -> {
                    Words("Readings shown (four fit)", 14, K.Ink)
                    for (h in Health.ALL) KueSettings.Toggle("  " + h.name, "", h.key in Phone.cardHealth, look) { on -> Phone.chooseHealth(h.key, on); if (on) Host.askSteps() }
                }
                Panels.DIAL -> Words("Tap Add on the panel to pick people; hold one to take them off.", 13, K.Soft)
            }
        }
    }
}
