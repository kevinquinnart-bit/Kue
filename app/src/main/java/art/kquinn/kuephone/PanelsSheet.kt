// v2026.12.26
package art.kquinn.kuephone

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Adding to the home screen, looking at it: the page is seen small above, everything there is to add is under it as it
 * really looks, and a tap puts it on the page there and then, or takes it off again. What was put on last has its frame
 * when the sheet is put away, to be moved or sized straight off.
 */
object PanelsSheet {
    /**
     * [key] on page [page]: something small in with the others in the box there, anything else in a box of its own; or
     * in the box of [with]. Only a full page sends it elsewhere, and then that page shows. Its number.
     */
    fun put(key: String, page: Int, with: Int? = null): Int {
        var id = 0
        Store.update { l ->
            l.adding(key, page, Store.grid, Store.wide, with).let {
                id = it.second
                it.first
            }
        }
        // Quick dial grows when its people are chosen; the rest fit themselves to what they show.
        if (Store.layout.boxOf(id) == null && key != Panels.DIAL && key !in Panels.BUTTONS) Widgets.fitPending += id
        if (Panels.reading(key) != null) Host.askSteps()
        Report.note("added " + key + if (Store.layout.boxOf(id) != null) " in a box" else "")
        landed(id, page, Panels.name(key))
        return id
    }

    /** Goes where [id] went, and says so when that isn't the page [asked] for. */
    fun landed(id: Int, asked: Int, name: String) {
        val at = Store.layout.slotOf(id)?.page ?: asked
        if (at < 0) return
        Nav.goToPage = at
        Nav.resizing = id
        if (at != asked) Ui.say("That page is full, so $name is on page " + (at + 1) + ".")
    }

    private fun first(): List<String> =
        listOf("fn_phone", "fn_messages", "fn_contacts", Panels.CAMERA) +
            listOf(Panels.BATTERY, Panels.SEARCH, Panels.SETTINGS, Voice.KEY, Voice.READ, Sos.KEY)

    /** Into the box of [with] when set, else on the page showing. */
    @Composable
    fun Add(with: Int?) {
        val context = LocalContext.current
        val offers by
            produceState(emptyList<AppPanels.Offer>()) {
                value = withContext(Dispatchers.IO) { AppPanels.offers(context) }
            }
        val look = K.look
        val l = Store.layout
        val page = with?.let { l.slotOf(it)?.page } ?: if (Nav.onFeed) Layout.FEED_PAGE else Nav.page
        // On this page already, and where.
        val here = l.panelWidgets.filterKeys { l.slotOf(it)?.page == page }.entries.associate { it.value to it.key }
        DisposableEffect(Unit) { onDispose { Arrange.under(0f) } }
        fun tap(key: String) {
            val on = here[key]
            if (on != null && key in Panels.BUTTONS) {
                if (Nav.resizing == on) Nav.resizing = null
                Store.update { it.removePanelWidget(on) }
                return
            }
            val made = put(key, page, with)
            if (key == Panels.DIAL) Nav.sheet = Sheet.DialEdit(made)
            if (key == Panels.APPS) Nav.sheet = Sheet.BoxEdit(made)
        }
        Sheets.Frame(
            if (with == null) "Add to this page" else "Add to this box",
            { Sheets.Emblem(KueSettings.Icons.PLUS) },
            onBounds = { Arrange.under(it.top) },
            tall = 0.5f,
        ) {
            Small(Panels.READINGS, here) { tap(it) }
            Small(
                buttons(),
                here,
                more = listOf(Triple(PhoneIcons.CONTACT, "A person") { Nav.sheet = Sheet.People(false) }),
            ) {
                tap(it)
            }
            for (k in listOf(Panels.TIME, Panels.WEATHER, Panels.DIARY, Panels.TOOLS, Panels.PLAYING)) Big(k) { tap(k) }
            KueSettings.Do("Quick dial", look, PhoneIcons.CALL) { tap(Panels.DIAL) }
            KueSettings.Do("Apps and folders", look, PhoneIcons.APPS) { tap(Panels.APPS) }
            if (page >= 0 && !l.hasCard())
                KueSettings.Do("Rows of apps that sort themselves", look, KueSettings.Icons.SORT) {
                    if (Dashboard.gone) Dashboard.putBack()
                    else {
                        Store.update { it.withRows(page, Store.grid) }
                        landed(KueCard.ID, page, Panels.name(Panels.ROWS))
                    }
                }
            if (!Phone.statusBar) KueSettings.Do("Phone signs", look, KueSettings.Icons.WEB) { tap(Panels.STATUS) }
            if (Phone.countdowns.isNotEmpty())
                KueSettings.Do("Countdown", look, KueSettings.Icons.CALENDAR) { tap(Panels.COUNTDOWN) }
            for (o in offers) Sheets.LinkRow(o.app + ": " + o.name, picture = { AppLogo(o.pkg) }) { tap(o.key) }
            KueSettings.Go("Another app's widget", "", look, PhoneIcons.WIDGET) { Nav.sheet = Sheet.WidgetPicker }
            KueSettings.Go("A website", "", look, KueSettings.Icons.WEB) { Nav.sheet = Sheet.AddWeb() }
            // The circles on Phone and Messages need Android's yes, once.
            val allowed = remember(Nav.resumes) { Dots.allowed(context) }
            if (!allowed || !Phone.dots)
                Sheets.LinkRow("Show missed calls and new messages on them", picture = { Home.Badge(1) }) {
                    Phone.chooseDots(true)
                    if (!allowed) Dots.ask(context)
                }
        }
    }

    /** The buttons to choose from, the likeliest first; the torch only on a phone that has one. */
    @Composable
    internal fun buttons(): List<String> {
        val context = LocalContext.current
        val torch = remember { Functions.hasTorch(context) }
        return first() + (Functions.KEYS - first().toSet()).filter { torch || !Functions.isTorch(it) }
    }

    /** The small ones, four to a line, each as it looks in a box, ticked when it is on the page. */
    @Composable
    internal fun Small(
        keys: List<String>,
        here: Map<String, Int>,
        more: List<Triple<String, String, () -> Unit>> = emptyList(),
        onTap: (String) -> Unit,
    ) {
        Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in (keys.map { it to null } + more.map { it.second to it }).chunked(4)) Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for ((k, other) in row) {
                    val on = other == null && k in here
                    val name = other?.second ?: Panels.name(k)
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(
                            role = if (other == null) Role.Checkbox else Role.Button,
                            onClickLabel = (if (on) "Take off " else "Add ") + name,
                        ) {
                            if (other != null) other.third() else onTap(k)
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.fillMaxWidth().height(44.dp)) {
                            if (other == null) Picture(k)
                            else
                                Box(
                                    Modifier.matchParentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(K.Raised.copy(alpha = 0.5f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    KueSettings.Icon(other.first, 26.dp, K.Accent)
                                }
                            if (on) Box(Modifier.matchParentSize().border(2.dp, K.Accent, RoundedCornerShape(12.dp)))
                        }
                        // Smaller where a word of it is wider than its place, never split.
                        val long = name.split(' ').maxOf { Styles.wide(it) }
                        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 2.dp)) {
                            val by = (maxWidth.value / (12f * LocalDensity.current.fontScale * long)).coerceAtMost(1f)
                            Text(
                                name,
                                Modifier.fillMaxWidth(),
                                color = if (on) K.Accent else K.Soft,
                                fontSize = (12f * by).sp,
                                fontFamily = K.Poppins,
                                lineHeight = (12 * 1.3f).sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }

    /** Small one [key] as it looks in a box: just its picture where its name is under it anyway. */
    @Composable
    private fun Picture(key: String) {
        val style = PanelStyle(face = if (key == Panels.BATTERY) 3 else 0, word = Panels.reading(key) != null)
        KueCard.Standalone(key, 76, Modifier, inBox = true, still = true, style = style)
    }

    /** One of the big ones, as it looks across a page. */
    @Composable
    private fun Big(key: String, onTap: () -> Unit) {
        val bar = key == Panels.TOOLS
        val tall = Panels.usualIn(key).h + if (bar) 0f else BOX_Y * 2
        Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Box(Modifier.fillMaxWidth().height(tall.dp)) {
                val style = if (bar) PanelStyle() else PanelStyle(fill = Paint.LIGHTER)
                KueCard.Standalone(key, 300, Modifier, still = true, style = style)
                // Over it, so a tap adds it and doesn't press what is in the picture.
                Box(
                    Modifier.matchParentSize()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Add " + Panels.name(key),
                            onClick = onTap,
                        )
                )
            }
            Words(Panels.name(key), 12, K.Soft, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
        }
    }

    /** The rows of apps: how many, what is in them first, and their order. */
    @Composable
    fun Rows() {
        val look = K.look
        if (!Store.layout.hasCard()) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        DisposableEffect(Unit) { onDispose { Arrange.under(0f) } }
        Sheets.Frame(
            "Rows of apps",
            { Sheets.Emblem(PhoneIcons.APPS) },
            onBounds = { Arrange.under(it.top) },
            tall = 0.6f,
        ) {
            KueSettings.Stepper("Rows", Phone.cardAppRows, 1, 2, look) { n ->
                Phone.chooseCardAppRows(n)
                Store.update { it.unpulled().withHeight(KueCard.ID, Panels.startHeight(Panels.ROWS), Store.grid) }
            }
            val style = Store.layout.styleFor(KueCard.ID)
            StyleCard.Icons(KueCard.ID, style)
            Words("Names, as the icons get smaller", 13, K.Soft)
            StyleCard.Names(KueCard.ID, style)
            KueSettings.Choices("Their order", CardRows.NAMES, Phone.cardOrder, look) { Phone.chooseCardOrder(it) }
            KueSettings.Toggle("Most used folder first", "", Phone.mostUsedFolder, look) {
                Phone.chooseMostUsedFolder(it)
            }
            if (Phone.cardAppRows > 1 && Phone.cardOrder != CardRows.OWN)
                KueSettings.Toggle("Folders above, apps below", "", Phone.cardFoldersAbove, look) {
                    Phone.chooseCardFoldersAbove(it)
                }
            if (!Phone.layoutLocked) TakeOff()
        }
    }

    /** The rows taken off the home screen: said first what becomes of what is in them, and then asked for again. */
    @Composable
    private fun TakeOff() {
        val context = LocalContext.current
        var sure by remember { mutableStateOf(false) }
        val n = Store.layout.cardItems.size
        if (!sure) {
            KueSettings.Do("Take the rows off", K.look, KueSettings.Icons.BIN, bad = true) { sure = true }
            return
        }
        KueSettings.Note("The $n apps and folders in them go loose on your pages.", K.look)
        KueSettings.Do("Keep the rows", K.look, KueSettings.Icons.TICK) { sure = false }
        KueSettings.Do("Take them off", K.look, KueSettings.Icons.BIN, bad = true) {
            Dashboard.meant(context)
            Sheets.takeOff(KueCard.ID, Panels.name(Panels.ROWS))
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
}
