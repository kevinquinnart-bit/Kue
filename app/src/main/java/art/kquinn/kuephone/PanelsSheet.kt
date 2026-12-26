// v2026.12.26
package art.kquinn.kuephone

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Adding to the home screen, looking at it: the page is seen small above, everything there is to add is under it in its
 * tab, as it really looks, and a tap puts it on the page there and then. What was put on last has its frame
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

    /** What there is to add, a tab for each sort. */
    enum class Tab(internal val word: String) {
        PANELS("Panels"),
        APPS("Apps"),
        BUTTONS("Buttons"),
        PEOPLE("People"),
        READINGS("Health"),
        WIDGETS("Widgets"),
    }

    /** Into the box of [with] when set, else on the page showing; at [first] to start with. */
    @Composable
    fun Add(with: Int?, first: Tab = Tab.PANELS) {
        val context = LocalContext.current
        val l = Store.layout
        val page = with?.let { l.slotOf(it)?.page } ?: if (Nav.onFeed) Layout.FEED_PAGE else Nav.page
        // On this page already, and where.
        val here = l.panelWidgets.filterKeys { l.slotOf(it)?.page == page }.entries.associate { it.value to it.key }
        // An app by itself has its place on a page; in a box or on the feed they are in a row.
        val tabs = Tab.entries.filter { with == null && (it != Tab.APPS || page >= 0) || it !in listOf(Tab.APPS, Tab.WIDGETS) }
        var tab by remember { mutableStateOf(first.takeIf { it in tabs } ?: Tab.PANELS) }
        DisposableEffect(Unit) { onDispose { Arrange.under(0f) } }
        fun tap(key: String) {
            val on = here[key]
            if (on != null && key in Panels.BUTTONS) {
                if (Nav.resizing == on) Nav.resizing = null
                Store.update { it.removePanelWidget(on) }
                return
            }
            // One of these is enough on a page: it is shown where it is.
            if (on != null && key !in MANY) {
                Nav.resizing = on
                Ui.say(Panels.name(key) + " is on this page already")
                return
            }
            val made = put(key, page, with)
            if (key == Panels.DIAL) Nav.sheet = Sheet.DialEdit(made)
            if (key == Panels.APPS) {
                AppsBox.start(made)
                Nav.sheet = Sheet.BoxEdit(made)
            }
        }
        Sheets.Frame(
            if (with == null) "Add to this page" else "Add to this box",
            { Sheets.Emblem(KueSettings.Icons.PLUS) },
            onBounds = { Arrange.under(it.top) },
            tall = 0.56f,
        ) {
            Styles.Chips(tabs.map { it.word }, tabs.indexOf(tab)) { tab = tabs[it] }
            Spacer(Modifier.height(2.dp))
            when (tab) {
                Tab.PANELS -> Whole(page, with, here) { tap(it) }
                Tab.APPS -> AddApps(page)
                Tab.BUTTONS -> {
                    Small(buttons(), here) { tap(it) }
                    // The circles on Phone and Messages need Android's yes, once.
                    val allowed = remember(Nav.resumes) { Dots.allowed(context) }
                    if (!allowed || !Phone.dots)
                        Sheets.LinkRow("Show missed calls and new messages on them", picture = { Home.Badge(1) }) {
                            Phone.chooseDots(true)
                            if (!allowed) Dots.ask(context)
                        }
                }
                Tab.PEOPLE -> People.Finder(on = { People.key(it) in here }) { who -> { tap(People.key(who)) } }
                Tab.READINGS -> Small(Panels.READINGS, here) { tap(it) }
                Tab.WIDGETS -> Sheets.WidgetList(null)
            }
        }
    }

    /** What there can be more than one of on a page. */
    private val MANY = setOf(Panels.APPS, Panels.DIAL, Panels.TOOLS)

    /** The panels, two to a line, each as it looks: a row of apps and quick dial first. */
    @Composable
    private fun Whole(page: Int, with: Int?, here: Map<String, Int>, onTap: (String) -> Unit) {
        val context = LocalContext.current
        val offers by
            produceState(emptyList<AppPanels.Offer>()) {
                value = withContext(Dispatchers.IO) { AppPanels.offers(context) }
            }
        val rows = page >= 0 && with == null && !Store.layout.hasCard()
        val all =
            listOfNotNull(
                Panels.ROWS.takeIf { rows },
                Panels.APPS,
                Panels.DIAL,
                Panels.TIME,
                Panels.WEATHER,
                Panels.DIARY,
                Panels.TOOLS,
                Panels.PLAYING,
                Panels.STATUS.takeIf { !Phone.statusBar },
                Panels.COUNTDOWN.takeIf { Phone.countdowns.isNotEmpty() },
            )
        for (line in all.chunked(2)) Row(
            Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (k in line) Tile(k, k in here, Modifier.weight(1f)) {
                if (k != Panels.ROWS) onTap(k)
                else if (Dashboard.gone) Dashboard.putBack()
                else {
                    Store.update { it.withRows(page, Store.grid) }
                    landed(KueCard.ID, page, Panels.name(Panels.ROWS))
                }
            }
            if (line.size == 1) Spacer(Modifier.weight(1f))
        }
        for (o in offers) Sheets.LinkRow(o.app + ": " + o.name, picture = { AppLogo(o.pkg) }) { onTap(o.key) }
    }

    /** Panel [key] drawn small, with its name. */
    @Composable
    private fun Tile(key: String, on: Boolean, modifier: Modifier, onTap: () -> Unit) {
        val name = Panels.name(key)
        Column(
            modifier.clip(RoundedCornerShape(16.dp)).clickable(
                role = Role.Button,
                onClickLabel = "Add $name",
                onClick = onTap,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BoxWithConstraints(
                Modifier.fillMaxWidth()
                    .height(72.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(K.Inset)
                    .then(if (on) Modifier.border(2.dp, K.Accent, RoundedCornerShape(16.dp)) else Modifier)
                    // Only a picture: what is in it isn't there to be pressed.
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.Center,
            ) {
                val tall =
                    when (key) {
                        Panels.APPS -> 62f
                        Panels.ROWS -> 124f
                        Panels.DIAL -> 78f
                        else -> Panels.usualIn(key).h + if (key == Panels.TOOLS) 0f else 8f
                    }
                val by = minOf((maxWidth.value - 16f) / WIDE, 60f / tall)
                Box(
                    Modifier.requiredSize(WIDE.dp, tall.dp).graphicsLayer {
                        scaleX = by
                        scaleY = by
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    when (key) {
                        Panels.APPS -> SomeApps(1)
                        Panels.ROWS -> SomeApps(2)
                        Panels.DIAL -> SomePeople()
                        else ->
                            KueCard.Standalone(
                                key,
                                WIDE.toInt(),
                                Modifier,
                                inBox = key != Panels.TOOLS,
                                still = true,
                                style = PanelStyle(),
                            )
                    }
                }
                // Over it, so a tap adds it and doesn't press what is in the picture.
                Box(Modifier.matchParentSize().clickable(onClick = onTap))
            }
            Words(name, 13, if (on) K.Accent else K.Ink, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
        }
    }

    /** How wide a panel is drawn before it is made small. */
    private const val WIDE = 280f

    /** The apps used most, in [rows], as a row of them looks. */
    @Composable
    private fun SomeApps(rows: Int) {
        val apps =
            remember(Apps.all) { (Phone.mostUsed(5 * rows) + Apps.all.map { it.key }).distinct().take(5 * rows) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (line in apps.chunked(5)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (k in line) AppIcon(k, 46.dp)
            }
        }
    }

    /** Four round places for photos, as quick dial has them. */
    @Composable
    private fun SomePeople() {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(4) {
                Box(
                    Modifier.size(58.dp).clip(CircleShape).background(K.Raised).border(2.dp, K.Edge, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    KueSettings.Icon(PhoneIcons.CONTACT, 32.dp, K.Accent)
                }
            }
        }
    }

    /** Apps to put on page [page] by themselves, or together in a new folder there; and a website. */
    @Composable
    private fun AddApps(page: Int) {
        // What goes in the folder being made; null while none is.
        var folder by remember { mutableStateOf<List<String>?>(null) }
        var typed by remember { mutableStateOf("") }
        val into = folder
        BackHandler(enabled = into != null) { folder = null }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (into == null) {
                Box(Modifier.weight(1f)) {
                    Button("New folder", icon = PhoneIcons.FOLDER) { folder = emptyList() }
                }
                Button("A website", icon = KueSettings.Icons.WEB) { Nav.sheet = Sheet.AddWeb() }
            } else {
                Box(Modifier.weight(1f)) { Button("Back", icon = KueSettings.Icons.BACK) { folder = null } }
                Button("Make the folder", main = into.isNotEmpty(), icon = PhoneIcons.FOLDER) {
                    if (into.isEmpty()) Ui.say("Tap the apps to go in it first")
                    else {
                        val made = FolderItem(Store.newId(), "Folder", into)
                        Where.put(made)
                        Nav.sheet = Sheet.Rename(folderId = made.id)
                    }
                }
            }
        }
        if (into != null) Words("Tap the apps to go in it.", 13, K.Soft)
        Find(typed) { typed = it }
        val look = typed.trim()
        val apps = Apps.all.filter { it.key !in Phone.hidden && Alphabet.has(it.label, look) }
        val l = Store.layout
        fun on(k: String) = if (into != null) k in into else l.spots[AppItem(k).id]?.page == page
        IconGrid.Choose(apps.take(MOST).map { it.key to it.label }, { on(it) }, { AppIcon(it, 44.dp) }) { k ->
            val id = AppItem(k).id
            when {
                into != null -> folder = if (k in into) into - k else into + k
                on(k) -> Store.update { it.remove(id) }
                // Not out of where it was put, only told of.
                id in l.cardItems || l.dock.any { it.id == id } -> Ui.say(Apps.labelOf(k) + " is " + Where.words(id))
                else -> {
                    val was = Where.words(id)
                    Where.put(AppItem(k))
                    if (was != null) Ui.say(Apps.labelOf(k) + " moved here. It was $was.")
                }
            }
        }
        if (apps.size > MOST) Words((apps.size - MOST).toString() + " more. Type a name to find them.", 13, K.Soft)
    }

    private const val MOST = 150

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
                                        .background(K.Inset),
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
            Order()
            KueSettings.Toggle("Folder of my most used apps", "", Phone.mostUsedFolder, look) {
                Phone.chooseMostUsedFolder(it)
            }
            if (Phone.cardAppRows > 1 && Phone.cardOrder !in listOf(CardRows.OWN, CardRows.FOLDERS))
                KueSettings.Toggle("Folders above, apps below", "", Phone.cardFoldersAbove, look) {
                    Phone.chooseCardFoldersAbove(it)
                }
            if (!Phone.layoutLocked) TakeOff()
        }
    }

    /** The order the rows of apps are in. */
    @Composable
    fun Order(icon: String? = null) {
        val all = CardRows.CHOICES
        KueSettings.Choices("Row order", all.map { CardRows.NAMES[it] }, all.indexOf(Phone.cardOrder), K.look, icon) {
            Phone.chooseCardOrder(all[it])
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
