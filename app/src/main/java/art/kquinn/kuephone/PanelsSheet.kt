// v2026.12.24
package art.kquinn.kuephone

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The Kue card's panels, chosen and arranged: each one's switch, its place (up and down), and, opened, its width,
 * height, size, whether it shares the box above, and its own settings. Changes show on the card straight away. Opened
 * from Settings › Kue card or the card's hold menu.
 */
object PanelsSheet {
    /**
     * Panel [key] on page [page], made to fit with what is there; only a full page sends it elsewhere, and then that
     * page shows. Its number.
     */
    fun put(key: String, page: Int): Int {
        Store.update { it.addPanelFitting(key, page, Store.grid) }
        val id = Store.layout.panelWidgets.keys.min()
        // Quick dial grows when its people are chosen; the rest fit themselves to what they show.
        if (key != Panels.DIAL && key !in Panels.BUTTONS) Widgets.fitPending += id
        landed(id, page, Panels.name(key))
        return id
    }

    /** Says where widget [id] went, and goes there. */
    fun landed(id: Int, asked: Int, name: String) {
        val at = Store.layout.widgets.firstOrNull { it.widgetId == id }?.page ?: asked
        if (at < 0) return
        Nav.goToPage = at
        Ui.say(
            if (at == asked) "$name added. Hold it to size, move or restyle it."
            else "That page is full, so $name is on page " + (at + 1) + "."
        )
    }

    /** Adding to the page showing: any Kue panel on its own, as often as wanted, then an app's widget or a website. */
    @Composable
    fun Add() {
        val context = LocalContext.current
        val offers by
            produceState<List<AppPanels.Offer>?>(null) {
                value = withContext(Dispatchers.IO) { AppPanels.offers(context) }
            }
        val look = K.look
        val page = if (Nav.onFeed) Layout.FEED_PAGE else Nav.page
        Sheets.Frame(
            "Add to this page",
            { Sheets.Emblem(KueSettings.Icons.PLUS) },
            "As many as you like. Hold one to size or move it.",
        ) {
            KueSettings.Quick(
                listOf(
                    KueSettings.Act(PhoneIcons.CALL, "Buttons") { Nav.sheet = Sheet.Buttons(false) },
                    KueSettings.Act(PhoneIcons.CONTACT, "People") { Nav.sheet = Sheet.People(false) },
                    KueSettings.Act(PhoneIcons.WIDGET, "Widgets") { Nav.sheet = Sheet.WidgetPicker },
                    KueSettings.Act(KueSettings.Icons.WEB, "Website") { Nav.sheet = Sheet.AddWeb() },
                ),
                look,
            )
            // The dashboard holds several of these in one, with rows of apps; there is one of it.
            if (page >= 0 && !Store.layout.hasCard())
                KueSettings.Do(
                    if (Dashboard.gone) "The dashboard, as it was" else "The dashboard",
                    look,
                    KueSettings.Icons.KUE,
                ) {
                    if (Dashboard.gone) Dashboard.putBack()
                    else {
                        Nav.sheet = null
                        Store.update { it.withCard(page) }
                        landed(KueCard.ID, page, "The dashboard")
                    }
                }
            for (k in Panels.ALL.filter { it !in Panels.BUTTONS }) KueSettings.Do(
                Panels.name(k),
                look,
                Panels.sign(k),
            ) {
                val made = put(k, page)
                // A new quick dial starts with its own tick list, so a page can be filled with its own people.
                Nav.sheet =
                    when (k) {
                        Panels.DIAL -> Sheet.DialEdit(made)
                        Panels.APPS -> Sheet.BoxEdit(made)
                        else -> null
                    }
                if (k == Panels.HEALTH) Host.askSteps()
            }
            // The other Kue apps' panels.
            val got = offers
            if (got == null) Working("Asking your Kue apps")
            else if (got.isNotEmpty()) {
                KueSettings.GroupLabel("From your Kue apps", look, Modifier.padding(top = 8.dp))
                for (o in got) Sheets.LinkRow(o.app + ": " + o.name, picture = { AppLogo(o.pkg) }) {
                    put(o.key, page)
                    Nav.sheet = null
                }
            }
        }
    }

    @Composable
    fun Show(start: String? = null) {
        val look = K.look
        var open by remember(start) { mutableStateOf(start) }
        Sheets.Frame("Dashboard panels", { Sheets.Emblem(PhoneIcons.WIDGET) }) {
            val l = Store.layout
            // Everything below is about a dashboard that isn't there.
            if (!l.hasCard()) {
                KueSettings.Note("The dashboard isn't on your home screen.", look)
                if (Dashboard.gone)
                    KueSettings.Do("Put it back as it was", look, PhoneIcons.UNDO) { Dashboard.putBack() }
                else
                    KueSettings.Do("Add it", look, KueSettings.Icons.PLUS) {
                        Store.update { it.withCard(Nav.page) }
                        Nav.sheet = null
                        Nav.settings = false
                    }
            } else
                KueSettings.Note(
                    "Switch panels on and off, move them up and down, and tap one for more. On the dashboard, hold a panel to size it by hand: drag its handles, pinch it, or drag it up or down.",
                    look,
                )
            val context = LocalContext.current
            val offers by
                produceState(emptyList<AppPanels.Offer>()) {
                    value = withContext(Dispatchers.IO) { AppPanels.offers(context) }
                }
            // The ones showing, in their order, then the rest: KuePhone's own, then the other Kue apps'.
            for (k in
                l.panels + Panels.ALL.filter { it !in l.panels } + offers.map { it.key }.filter { it !in l.panels }) {
                val on = k in l.panels
                val i = l.panels.indexOf(k)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                role = Role.Button,
                                onClickLabel = if (open == k) "Close" else "Size and settings",
                            ) {
                                open = if (open == k) null else k
                            }
                            .padding(vertical = 6.dp)
                    ) {
                        Words(Panels.name(k), 15, if (on) K.Ink else K.Soft, bold = on)
                        Words(if (on) describe(l.look(k)) else "Off", 12, K.Soft)
                    }
                    if (on) {
                        IconButton(PhoneIcons.UP, "Move " + Panels.name(k) + " up", modifier = Modifier.width(40.dp)) {
                            if (i > 0) Store.update { it.movePanel(k, -1) }
                        }
                        IconButton(
                            PhoneIcons.DOWN,
                            "Move " + Panels.name(k) + " down",
                            modifier = Modifier.width(40.dp),
                        ) {
                            if (i < l.panels.lastIndex) Store.update { it.movePanel(k, 1) }
                        }
                    }
                    Box(
                        Modifier.heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Switch, onClickLabel = Panels.name(k)) {
                                Store.update { l ->
                                    val next = l.withPanel(k, !on)
                                    // The first one on again brings the dashboard back with it.
                                    if (!on && l.panels.isEmpty() && l.widgets.none { it.widgetId == KueCard.ID })
                                        next.withCard(Nav.page)
                                    else next
                                }
                                if (!on && k == Panels.HEALTH) Host.askSteps()
                            }
                            .padding(start = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        KueSettings.Switch(on, look)
                    }
                }
                KueMotion.Fold(open == k) { Options(k, look) }
            }
            Button("Back to the standard dashboard") {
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
        if (app != null)
            Image(
                painterResource(app.logo),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
        else KueSettings.Icon(KueSettings.Icons.KUE, 22.dp, K.Accent)
    }

    /** A panel's look in a few words: "Half width · 120 high · fills spare room · size 115% · same box as above". */
    private fun describe(p: PanelLook): String =
        listOfNotNull(
                if (p.part > 0) (p.part / 10).toString() + "% of its line"
                else Panels.WIDTH_NAMES[p.width - 1] + " width",
                if (p.height > 0) p.height.toString() + " high" else null,
                if (p.grow) "fills spare room" else null,
                if (p.size != 1f) "size " + Math.round(p.size * 100) + "%" else null,
                if (p.joined) "same box as above" else null,
            )
            .joinToString(" · ")

    /** One panel opened: its width, height, size and box, then its own settings. */
    @Composable
    private fun Options(k: String, look: KueSettings.Look) {
        val p = Store.layout.look(k)
        Column(
            Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Words(Panels.about(k), 13, K.Soft)
            if (k != Panels.TOOLS) {
                KueSettings.Choices("Width", Panels.WIDTH_NAMES, p.width - 1, look) { c ->
                    Store.update { l ->
                        l.lineOf(k)
                            .fold(l) { m, o -> m.withLook(o) { x -> x.copy(part = 0) } }
                            .withLook(k) { x -> x.copy(width = c + 1) }
                    }
                }
                if (p.height > 0)
                    Button("Height back to as tall as it needs") {
                        Store.update { l -> l.lineOf(k).fold(l) { m, o -> m.withLook(o) { x -> x.copy(height = 0) } } }
                    }
                KueSettings.Toggle(
                    "Fill spare room",
                    "Takes the height left over when the dashboard runs its page with apps in it.",
                    p.grow,
                    look,
                ) { v ->
                    Store.update { it.withLook(k) { x -> x.copy(grow = v) } }
                }
                KueSettings.Toggle(
                    "Same box as the one above",
                    "Drawn in one box with the panel above it, a line between.",
                    p.joined,
                    look,
                ) { v ->
                    Store.update { it.withLook(k) { x -> x.copy(joined = v) } }
                }
            }
            KueSettings.Choices("Size", Panels.SIZE_NAMES, Panels.nearest(p.size), look) { c ->
                Store.update { it.withLook(k) { x -> x.copy(size = Panels.SIZES[c]) } }
            }
            when (k) {
                Panels.WEATHER ->
                    Button("Weather places", icon = KueSettings.Icons.WEB) { Nav.sheet = Sheet.WeatherPlace }
                Panels.TOOLS ->
                    KueSettings.Choices(
                        "Show as",
                        listOf("Three buttons", "Search bar"),
                        if (Phone.searchBar) 1 else 0,
                        look,
                    ) {
                        Phone.chooseSearchBar(it == 1)
                    }
                Panels.DIARY -> {
                    KueSettings.Choices("Show as", listOf("Week", "List"), if (Phone.diaryList) 1 else 0, look) {
                        Phone.chooseDiaryList(it == 1)
                    }
                    Button("Calendars on the dashboard", icon = KueSettings.Icons.CALENDAR) {
                        Nav.sheet = Sheet.CardCalendars
                    }
                }
                Panels.HEALTH -> {
                    Words("Readings shown (four fit)", 13, K.Soft)
                    for (h in Health.ALL) KueSettings.Toggle(h.name, "", h.key in Phone.cardHealth, look) { on ->
                        Phone.chooseHealth(h.key, on)
                        if (on) Host.askSteps()
                    }
                }
                Panels.DIAL ->
                    Button("Choose who is on quick dial", icon = KueSettings.Icons.EDIT) {
                        Nav.sheet = Sheet.DialEdit(0)
                    }
            }
        }
    }
}
