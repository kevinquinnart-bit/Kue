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
 * The Kue card's panels, chosen and arranged (v5, 19 December 2026: panels from the other Kue apps, on the card or on
 * their own; v4, 19 December 2026: Add puts any panel on the page showing, on its own;
 * v3, 19 December 2026: no menu on the card, a held panel is sized there by
 * hand ([KueCard.editing]); widths in quarters, its own height; v1, 19 December 2026, Kevin: "all be added in settings or not and configured
 * and sized"): each one's switch, its place (up and down), and, opened, its width, height, size, whether it shares the box
 * above, and its own settings. Changes show on the card straight away. Opened from Settings › Kue card or the card's
 * hold menu.
 */
object PanelsSheet {
    /**
     * Adding to the page showing (Kevin, 19 December 2026: "a push on empty space to give the option to install a panel
     * from the list so may have time on page 1 3 and 4"): any Kue panel on its own, as often as wanted, then an app's
     * widget or a website.
     */
    @Composable
    fun Add() {
        Sheets.Frame("Add to this page") {
            Words("A Kue panel on its own, as many as you like on any page. Hold one to size or move it.", 13, K.Soft)
            for (k in Panels.ALL) Sheets.LinkRow(Panels.name(k), picture = { KueSettings.Icon(KueSettings.Icons.KUE, 22.dp, K.Accent) }) {
                val page = if (Nav.onFeed) Layout.FEED_PAGE else Nav.page
                Store.update { it.addPanelWidget(k, page) }
                Store.layout.panelWidgets.keys.minOrNull()?.let { Widgets.fitPending += it }
                Nav.sheet = null
                if (k == Panels.HEALTH) Host.askSteps()
                Ui.say(Panels.name(k) + " added. Hold it to size or move it.")
            }
            // The other Kue apps' panels (19 December 2026: "Also for the other apps").
            val context = androidx.compose.ui.platform.LocalContext.current
            val offers by androidx.compose.runtime.produceState<List<AppPanels.Offer>?>(null) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppPanels.offers(context) }
            }
            val got = offers
            if (got == null) Working("Asking your Kue apps")
            else if (got.isNotEmpty()) {
                Words("From your Kue apps", 13, K.Soft)
                for (o in got) Sheets.LinkRow(o.app + ": " + o.name, picture = { AppLogo(o.pkg) }) {
                    val page = if (Nav.onFeed) Layout.FEED_PAGE else Nav.page
                    Store.update { it.addPanelWidget(o.key, page) }
                    Store.layout.panelWidgets.keys.minOrNull()?.let { Widgets.fitPending += it }
                    Nav.sheet = null
                    Ui.say(o.app + ": " + o.name + " added. Hold it to size or move it.")
                }
            }
            Sheets.LinkRow("A widget from an app", picture = { KueSettings.Icon(PhoneIcons.WIDGET, 22.dp, K.KueBlue) }) { Nav.sheet = Sheet.WidgetPicker }
            Sheets.LinkRow("A website", picture = { KueSettings.Icon(KueSettings.Icons.WEB, 22.dp, K.KueBlue) }) { Nav.sheet = Sheet.AddWeb() }
        }
    }

    @Composable
    fun Show(start: String? = null) {
        val look = K.look
        var open by remember(start) { mutableStateOf(start) }
        Sheets.Frame("Card panels") {
            KueSettings.Note("Switch panels on and off, move them up and down, and tap one for more. On the card, hold a panel to size it by hand: drag its handles, pinch it, or drag it up or down.", look)
            val l = Store.layout
            val context = androidx.compose.ui.platform.LocalContext.current
            val offers by androidx.compose.runtime.produceState(emptyList<AppPanels.Offer>()) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppPanels.offers(context) }
            }
            // The ones showing, in their order, then the rest: KuePhone's own, then the other Kue apps'.
            for (k in l.panels + Panels.ALL.filter { it !in l.panels } + offers.map { it.key }.filter { it !in l.panels }) {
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

    /** A Kue app's own logo, small. */
    @Composable
    private fun AppLogo(pkg: String) {
        val app = KueSettings.apps.firstOrNull { it.pkg == pkg }
        if (app != null) androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.logo), contentDescription = null, modifier = Modifier.size(24.dp))
        else KueSettings.Icon(KueSettings.Icons.KUE, 22.dp, K.Accent)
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

    /** A panel's look in a few words: "Half width · 120 high · fills spare room · size 115% · same box as above". */
    private fun describe(p: PanelLook): String = listOfNotNull(
        Panels.WIDTH_NAMES[p.width - 1] + " width",
        if (p.height > 0) p.height.toString() + " high" else null,
        if (p.grow) "fills spare room" else null,
        if (p.size != 1f) "size " + Math.round(p.size * 100) + "%" else null,
        if (p.joined) "same box as above" else null,
    ).joinToString(" · ")

    /** One panel opened: its width, height, size and box, then its own settings. */
    @Composable
    private fun Options(k: String, look: KueSettings.Look) {
        val p = Store.layout.look(k)
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Words(Panels.about(k), 13, K.Soft)
            if (k != Panels.TOOLS) {
                KueSettings.Choices("Width", Panels.WIDTH_NAMES, p.width - 1, look) { c -> Store.update { it.withLook(k) { x -> x.copy(width = c + 1) } } }
                if (p.height > 0) Button("Height back to as tall as it needs") { Store.update { it.withLook(k) { x -> x.copy(height = 0) } } }
                KueSettings.Toggle("Fill spare room", "Takes the height left over when the card runs its page with apps in it.", p.grow, look) { v -> Store.update { it.withLook(k) { x -> x.copy(grow = v) } } }
                KueSettings.Toggle("Same box as the one above", "Drawn in one box with the panel above it, a line between.", p.joined, look) { v -> Store.update { it.withLook(k) { x -> x.copy(joined = v) } } }
            }
            KueSettings.Choices("Size", Panels.SIZE_NAMES, Panels.nearest(p.size), look) { c -> Store.update { it.withLook(k) { x -> x.copy(size = Panels.SIZES[c]) } } }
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
