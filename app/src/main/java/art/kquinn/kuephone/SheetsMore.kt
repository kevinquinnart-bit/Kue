// v2026.12.25
package art.kquinn.kuephone

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephone.KueSettings.field
import art.kquinn.kuephone.KueSettings.row
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The newer sheets: customising a folder and choosing its apps, an app's pop-up widget, the gestures, sorting every app
 * into folders, and icon packs and shapes.
 */
object More {
    /** Puts [key] in the folder [kind] (made when there is none) and keeps that choice for every later sort. */
    fun fileInto(key: String, kind: String, suggest: String) {
        val entry = Apps.byKey[key] ?: return
        Phone.fileAs(entry.pkg, kind)
        Store.update { Categories.refile(it, listOf(key to kind), KueCard.holdsApps(it)) { Store.newId() } }
        Report.note(
            "filed " +
                entry.pkg +
                " in " +
                kind +
                if (kind == suggest) " (suggested)" else " (chosen; suggested $suggest)"
        )
        Ui.say(entry.label + " is in " + kind)
    }

    /** A choice in a list, with a tick when it is the one chosen. */
    @Composable
    fun ChoiceRow(
        text: String,
        chosen: Boolean,
        detail: String = "",
        picture: (@Composable () -> Unit)? = null,
        onClick: () -> Unit,
    ) {
        Row(
            Modifier.row(if (picture == null) 0.dp else KueSettings.SIGN)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.RadioButton, onClick = onClick)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (picture != null) Sheets.Slot(picture)
            Column(Modifier.weight(1f)) {
                Words(text, 15, if (chosen) K.Accent else K.Ink, bold = chosen)
                if (detail.isNotEmpty()) Words(detail, 12, K.Soft)
            }
            if (chosen) KueSettings.Icon(KueSettings.Icons.TICK, 20.dp, K.Accent, 2.2f)
        }
    }

    /** A folder's name, colour, icon look and cover, with its icon shown as it changes. */
    @Composable
    fun FolderStyle(id: String) {
        val folder = Store.layout.folder(id)
        if (folder == null) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        var before by remember(id) { mutableStateOf<Pair<Layout, Layout>?>(null) }
        var name by remember(id) { mutableStateOf(folder.name) }
        val saveName = {
            if (name.isNotBlank() && name.trim() != folder.name) Store.update { it.renameFolder(id, name) }
        }
        DisposableEffect(Unit) { onDispose { Arrange.under(0f) } }
        Sheets.Frame(
            folder.name,
            { Sheets.Emblem(PhoneIcons.PALETTE) },
            "Look and feel",
            onBounds = { Arrange.under(it.top) },
            tall = 0.6f,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FolderIcon(folder, 64.dp)
                Spacer(Modifier.width(14.dp))
                Box(Modifier.weight(1f).field(K.look), contentAlignment = Alignment.CenterStart) {
                    Typed(name, "Name", 17, onDone = { saveName() }) { name = it }
                }
            }
            if (name.trim() != folder.name && name.isNotBlank()) Button("Save the name", main = true) { saveName() }

            fun set(change: (FolderItem) -> FolderItem) = Store.update { it.setFolder(id, change) }
            KueSettings.GroupLabel("Fill", K.look)
            val fill = if (folder.colour == Paint.OWN) Paint.LIGHTER else folder.colour
            StyleCard.Colours(fill, listOf(Paint.NONE to "None", Paint.LIGHTER to "Kue"), "Fill") { c ->
                set { it.copy(colour = if (c == Paint.LIGHTER) Paint.OWN else c) }
            }
            KueSettings.GroupLabel("Border", K.look)
            val edge = if (folder.edge == Paint.OWN) Paint.NONE else folder.edge
            StyleCard.Colours(edge, listOf(Paint.NONE to "None"), "Border") { c -> set { it.copy(edge = c) } }
            KueSettings.Choices(
                "Shape",
                listOf("Like the others") + IconLook.SHAPES.drop(1),
                folder.shape.coerceIn(0, IconLook.SHAPES.size - 1),
                K.look,
            ) { n ->
                set { it.copy(shape = n) }
            }
            KueSettings.Choices(
                "Icon",
                listOf("Four apps", "Nine apps", "First big", "Group picture"),
                folder.look,
                K.look,
            ) { n ->
                Store.update { it.setFolder(id) { f -> f.copy(look = n) } }
            }
            KueSettings.Toggle(
                "Tap opens the first app",
                "A swipe up on the folder opens it. Handy for a favourite app with its friends tucked behind.",
                folder.cover,
                K.look,
            ) { on ->
                Store.update { it.setFolder(id) { f -> f.copy(cover = on) } }
            }
            // Until something else is changed, they can go back.
            val undo = before?.takeIf { it.second === Store.layout }?.first
            if (undo != null)
                KueSettings.Do("Put the other folders back", K.look, PhoneIcons.UNDO) { Store.update { undo } }
            else
                KueSettings.Do("Every folder like this one", K.look, PhoneIcons.FOLDER) {
                    val was = Store.layout
                    Store.update { it.foldersLike(folder) }
                    before = was to Store.layout
                }
            // New apps going into their folder is one switch for the whole app, in Settings.
            Button("Apps and buttons", icon = KueSettings.Icons.PLUS) {
                saveName()
                Nav.sheet = Sheet.FolderPick(id)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button("A to Z", modifier = Modifier.weight(1f), icon = KueSettings.Icons.SORT) {
                    Store.update { it.sortFolder(id) { k -> Apps.labelOf(k) } }
                    Ui.say(folder.name + " sorted A to Z")
                }
                // The apps opened most first; never opened ones A to Z after.
                Button("Most used", modifier = Modifier.weight(1f), icon = KueSettings.Icons.SORT) {
                    Store.update { l ->
                        l.setFolder(id) { f ->
                            f.copy(
                                apps =
                                    f.apps.sortedWith(
                                        compareByDescending<String> { Phone.usesOf(it) }
                                            .thenBy(String.CASE_INSENSITIVE_ORDER) { Apps.labelOf(it) }
                                    )
                            )
                        }
                    }
                    Ui.say(folder.name + " sorted by most used")
                }
            }
            // The rest of what can be done with a folder; its hold menu keeps only the main few.
            if (!Phone.layoutLocked)
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Button("Take apart", modifier = Modifier.weight(1f), icon = PhoneIcons.APART) {
                        saveName()
                        val buttons = folder.apps.filter { isButton(it) }
                        Store.update { it.takeApart(id) }
                        Nav.sheet = null
                        for (k in buttons) PanelsSheet.put(k, if (Nav.onFeed) Layout.FEED_PAGE else Nav.page)
                    }
                    Button("Select", modifier = Modifier.weight(1f), icon = KueSettings.Icons.TICK) {
                        saveName()
                        Pick.start(id)
                        Nav.sheet = null
                        Ui.say("Tap other folders and apps to tick them too")
                    }
                }
        }
    }

    /** Ticking the apps a folder holds: its own first, then every other app A to Z, with a search box. */
    @Composable
    fun FolderPick(id: String) {
        val folder = Store.layout.folder(id)
        if (folder == null) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        // Every tick is kept as it is made, no Save. The list keeps the order it opened with, so an app unticked stays
        // where it was.
        val first = remember(id) { folder.apps.filter { !isButton(it) } }
        var picked by remember(id) { mutableStateOf(folder.apps) }
        var typed by remember { mutableStateOf("") }
        var kind by remember { mutableIntStateOf(0) }
        fun flip(key: String) {
            val next = if (key in picked) picked - key else picked + key
            if (next.isEmpty())
                Ui.say("A folder keeps at least one thing. To take the folder off, hold it and tap Remove.")
            else {
                picked = next
                Store.update { it.folderApps(id, next) }
            }
        }
        Sheets.Frame("In " + folder.name, { FolderIcon(folder, 40.dp) }, folder.holding(), tall = 0.85f) {
            Styles.Chips(listOf("Apps", "Buttons", "People", "Health"), kind) { kind = it }
            val here = picked.associateWith { 0 }
            when (kind) {
                1 -> PanelsSheet.Small(PanelsSheet.buttons(), here) { flip(it) }
                2 -> People.Finder(on = { People.key(it) in picked }) { who -> { flip(People.key(who)) } }
                3 -> PanelsSheet.Small(Panels.READINGS, here) { flip(it) }
                else -> {
                    Find(typed) { typed = it }
                    val others = remember(Apps.all) { Apps.all.filter { it.key !in Phone.hidden && it.key !in first } }
                    val all = first.map { it to Apps.labelOf(it) } + others.map { it.key to it.label }
                    val shown = all.filter { Alphabet.matches(it.second, typed) }
                    for ((key, label) in shown) androidx.compose.runtime.key(key) {
                        Tick(label, key in picked, picture = { AppIcon(key, 32.dp) }) { flip(key) }
                    }
                }
            }
        }
    }

    /** An app's pop-up widget, risen from its icon. */
    @Composable
    fun Shutter(key: String, widgetId: Int) {
        val context = LocalContext.current
        val info = remember(widgetId) { Widgets.info(widgetId) }
        Sheets.Frame(Apps.labelOf(key), { AppIcon(key, 40.dp) }) {
            if (info == null) {
                Words("This pop-up widget is no longer available.", 13, K.Soft)
            } else {
                val h = Widgets.startHeight(context, info).coerceIn(140, 420)
                BoxWithConstraints(Modifier.fillMaxWidth().height(h.dp).clip(RoundedCornerShape(16.dp))) {
                    Home.WidgetView(widgetId, info, maxWidth.value.toInt(), h, onHold = null)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button("Open " + Apps.labelOf(key), main = true, modifier = Modifier.weight(1f)) {
                    Nav.sheet = null
                    Apps.open(context, key)
                }
                IconButton(KueSettings.Icons.EDIT, "Change the pop-up widget") { Nav.sheet = Sheet.ShutterPicker(key) }
            }
        }
    }

    /** What one gesture does. */
    @Composable
    fun Gesture(name: String) {
        val context = LocalContext.current
        val title = Actions.GESTURES.firstOrNull { it.first == name }?.second ?: "Gesture"
        val now = Phone.gestures[name] ?: Actions.NOTHING
        Sheets.Frame(title, { Sheets.Emblem(PhoneIcons.GESTURE) }) {
            Actions.NAMES.forEachIndexed { a, words ->
                val detail =
                    when {
                        a == Actions.OPEN_APP && now == a -> Actions.describe(name)
                        Actions.needsAccess(a) && !KueAccess.enabled(context) -> "Needs KuePhone on in Accessibility"
                        else -> ""
                    }
                ChoiceRow(words, now == a, detail) {
                    if (a == Actions.OPEN_APP) Nav.sheet = Sheet.GestureApp(name)
                    else {
                        Phone.chooseGesture(name, a)
                        Nav.sheet = null
                        if (Actions.needsAccess(a) && !KueAccess.enabled(context)) {
                            Ui.say("Switch KuePhone on in Accessibility for this. Opening it now.")
                            Actions.openAccessibility(context)
                        }
                    }
                }
            }
        }
    }

    /** The app a gesture opens. */
    @Composable
    fun GestureApp(name: String) {
        Sheets.Frame("Which app?", { Sheets.Emblem(PhoneIcons.APPS) }) {
            for (e in Apps.all.filter { it.key !in Phone.hidden }) androidx.compose.runtime.key(e.key) {
                Sheets.LinkRow(e.label, picture = { AppIcon(e.key, 32.dp) }) {
                    Phone.chooseGesture(name, Actions.OPEN_APP, e.key)
                    Nav.sheet = null
                    Ui.say(Actions.describe(name))
                }
            }
        }
    }

    /**
     * Where an app should go: the folder it sorts into, one tap to put it there; Somewhere else lists every folder;
     * Leave it keeps it where it is. A folder chosen is kept for every later sort.
     */
    @Composable
    fun FileApp(key: String, queue: List<String>) {
        val entry = Apps.byKey[key]
        val next = { Nav.sheet = queue.firstOrNull()?.let { Sheet.FileApp(it, queue.drop(1)) } }
        if (entry == null) {
            LaunchedEffect(key) { next() }
            return
        }
        val facts =
            remember(key, Apps.all) {
                Apps.facts().firstOrNull { it.key == key } ?: Categories.Facts(key, entry.label, entry.pkg)
            }
        val suggest = remember(facts, Phone.filedAs) { Categories.folderOf(facts) }
        var more by remember(key) { mutableStateOf(false) }
        val layout = Store.layout
        val inFolder = (layout.home + layout.dock).filterIsInstance<FolderItem>().firstOrNull { key in it.apps }
        val put = { kind: String ->
            fileInto(key, kind, suggest)
            next()
        }
        Sheets.Frame("Where should " + entry.label + " go?", { AppIcon(entry.key, 40.dp) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(key, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Words(entry.label, 15, bold = true)
                    Words("Now " + (inFolder?.let { "in " + it.name } ?: KueCard.whereIs(key)), 13, K.Soft)
                }
            }
            Button("Put it in $suggest", main = true, icon = PhoneIcons.SORT_FOLDERS) { put(suggest) }
            if (!more) {
                Button("Somewhere else") { more = true }
            } else {
                val onScreen =
                    FolderSort.now(
                        (layout.home + layout.dock).filterIsInstance<FolderItem>().distinctBy {
                            it.name.trim().lowercase()
                        }
                    )
                if (onScreen.size > 1) FolderSort.Chips()
                for (f in onScreen) {
                    ChoiceRow(
                        f.name,
                        f.name.trim().equals(suggest, true),
                        detail = f.holding(),
                        picture = { FolderIcon(f, 32.dp) },
                    ) {
                        put(f.name.trim())
                    }
                }
                val names = onScreen.map { it.name.trim().lowercase() }.toSet()
                for (kind in Categories.ORDER.filter { it.lowercase() !in names }) {
                    ChoiceRow(
                        kind,
                        kind == suggest,
                        detail = "New folder",
                        picture = { KueSettings.Icon(GroupIcons.forName(kind), 30.dp, K.Soft, 2f) },
                    ) {
                        put(kind)
                    }
                }
            }
            Button(if (queue.isEmpty()) "Leave it where it is" else "Leave this one") { next() }
            if (queue.isNotEmpty()) {
                Words(queue.size.toString() + " more after this one", 12, K.Soft)
                Button("Stop here") { Nav.sheet = null }
            }
        }
    }

    /** Sorting every app into folders: what will happen, the folders it will make, and one button. */
    @Composable
    fun SortAsk() {
        val plan by
            produceState<List<Pair<String, Int>>?>(null, Apps.all) {
                value =
                    withContext(Dispatchers.Default) {
                        Categories.sort(Apps.facts()).map { it.first to it.second.size }
                    }
            }
        Sheets.Frame("Sort apps into folders", { Sheets.Emblem(PhoneIcons.SORT_FOLDERS) }) {
            Words(
                "Every app goes into a folder by kind. Your widgets and dock stay as they are. Undo sort in this menu puts the home screen back.",
                15,
            )
            val p = plan
            if (p == null) Working("Sorting")
            else {
                Words(p.size.toString() + " folders:", 13, K.Soft)
                Words(p.joinToString(" · ") { (n, c) -> "$n $c" }, 13, K.Ink)
            }
            Button("Sort my apps now", main = true, icon = PhoneIcons.SORT_FOLDERS) {
                Nav.sheet = null
                Host.sortApps()
            }
        }
    }

    /** Icon shape and icon pack. */
    @Composable
    fun IconPacks() {
        val context = LocalContext.current
        val packs by
            produceState<List<IconLook.Pack>?>(null) { value = withContext(Dispatchers.IO) { IconLook.packs(context) } }
        Sheets.Frame("Icons", { Sheets.Emblem(PhoneIcons.PALETTE) }) {
            KueSettings.GroupLabel("Shape", K.look)
            IconLook.SHAPES.forEachIndexed { i, words ->
                ChoiceRow(words, Phone.iconShape == i) { Phone.chooseIconShape(i) }
            }
            KueSettings.GroupLabel("Icon pack", K.look)
            ChoiceRow("The apps' own icons", Phone.iconPack == null) { Phone.chooseIconPack(null) }
            val list = packs
            when {
                list == null -> Working("Finding icon packs")
                list.isEmpty() ->
                    Words(
                        "No icon packs on this phone yet. Get one from the Play Store (search \"icon pack\") and it shows here.",
                        13,
                        K.Soft,
                    )
                else ->
                    list.forEach { pack ->
                        ChoiceRow(
                            pack.label,
                            Phone.iconPack == pack.pkg,
                            picture = {
                                val e = Apps.all.firstOrNull { it.pkg == pack.pkg }
                                if (e != null) AppIcon(e.key, 32.dp)
                            },
                        ) {
                            Phone.chooseIconPack(pack.pkg)
                            Ui.say(pack.label + " icons on")
                        }
                    }
            }
            Words("Apps the pack doesn't cover keep their own icon, in the shape above.", 12, K.Soft)
        }
    }

    /** Hiding apps from All apps (search still finds them), as a tick list. */
    @Composable
    fun HiddenApps() {
        var typed by remember { mutableStateOf("") }
        Sheets.Frame("Hidden apps", { Sheets.Emblem(PhoneIcons.HIDE) }) {
            Words(
                Phone.hidden.size.toString() + " hidden. Ticked apps stay off All apps; search still finds them.",
                13,
                K.Soft,
            )
            Find(typed) { typed = it }
            for (e in
                Apps.all
                    .filter { Alphabet.matches(it.label, typed) }
                    .sortedBy { if (it.key in Phone.hidden) 0 else 1 }) androidx.compose.runtime.key(e.key) {
                val on = e.key in Phone.hidden
                Tick(e.label, on, picture = { AppIcon(e.key, 32.dp) }) { Phone.hide(e.key, !on) }
            }
        }
    }

    /** The feed's cards: tick to show, arrows to change the order. */
    @Composable
    fun FeedEdit() {
        Sheets.Frame("Edit feed", { Sheets.Emblem(KueSettings.Icons.VIEW_PICTURES) }) {
            KueSettings.Toggle("Show the feed", "Left of your home screen", Phone.feedOn, K.look) {
                Phone.chooseFeedOn(it)
            }
            val order = Phone.feedCards
            for ((i, card) in order.withIndex()) androidx.compose.runtime.key(card) {
                val on = card !in Phone.feedHidden
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Tick(Feed.NAMES[card] ?: card, on, Modifier.weight(1f)) {
                        Phone.chooseFeedCards(order, if (on) Phone.feedHidden + card else Phone.feedHidden - card)
                    }
                    if (i > 0)
                        IconButton(PhoneIcons.UP, "Move up", modifier = Modifier.atEnd()) {
                            Phone.chooseFeedCards(
                                order.toMutableList().also { it.add(i - 1, it.removeAt(i)) },
                                Phone.feedHidden,
                            )
                        }
                    if (i < order.size - 1)
                        IconButton(PhoneIcons.DOWN, "Move down", modifier = Modifier.atEnd()) {
                            Phone.chooseFeedCards(
                                order.toMutableList().also { it.add(i + 1, it.removeAt(i)) },
                                Phone.feedHidden,
                            )
                        }
                }
            }
        }
    }

    /** A sticky note: write or change it; empty and saved, it goes. */
    @Composable
    fun NoteEdit(index: Int) {
        val start = Phone.notes.getOrNull(index) ?: ""
        var text by remember(index) { mutableStateOf(start) }
        Sheets.Frame(
            if (index < 0) "New note" else "Note",
            { Sheets.Emblem(KueSettings.Icons.DOCUMENT) },
            form = true,
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = TextStyle(color = K.Dark, fontSize = 15.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Dark),
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 160.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(K.Accent)
                        .padding(14.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button("Save", main = true) {
                    val t = text.trim()
                    val list = Phone.notes.toMutableList()
                    when {
                        index < 0 && t.isNotEmpty() -> list.add(0, t)
                        index >= 0 && t.isEmpty() -> list.removeAt(index)
                        index >= 0 -> list[index] = t
                    }
                    Phone.chooseNotes(list)
                    Nav.sheet = null
                }
                if (index >= 0)
                    Button("Delete", icon = KueSettings.Icons.BIN) {
                        Phone.chooseNotes(Phone.notes.filterIndexed { j, _ -> j != index })
                        Nav.sheet = null
                    }
            }
        }
    }

    /** The browser web searches open in. */
    @Composable
    fun SearchBrowser() {
        Sheets.Frame("Search browser", { Sheets.Emblem(KueSettings.Icons.WEB) }) {
            ChoiceRow("The phone's own choice", Phone.searchBrowser == null) {
                Phone.chooseSearchBrowser(null)
                Nav.sheet = null
            }
            for (b in Search.browsers()) ChoiceRow(
                b.label,
                Phone.searchBrowser == b.pkg,
                picture = { AppIcon(b.key, 32.dp) },
            ) {
                Phone.chooseSearchBrowser(b.pkg)
                Nav.sheet = null
            }
        }
    }

    /** Starting again: what goes, and one button. */
    @Composable
    fun ResetAsk() {
        Sheets.Frame("Reset KuePhone", { Sheets.Emblem(PhoneIcons.UNDO) }) {
            Words(
                "This puts KuePhone back to how it was the first time: your folders, pages, widgets, gestures and settings go, and your apps are sorted into folders again. Your apps themselves stay on the phone.",
                15,
            )
            Words("Tip: save a backup file first (Settings › Backup and sync).", 13, K.Soft)
            Button("Reset KuePhone now", main = true, icon = PhoneIcons.UNDO) {
                Nav.sheet = null
                Host.reset()
            }
        }
    }

    /** Profiles: tap one to switch to it; each can have its own time. */
    @Composable
    fun ProfilePick() {
        LaunchedEffect(Unit) { Profiles.start() }
        Sheets.Frame("Profiles", { Sheets.Emblem(KueSettings.Icons.PERSON) }) {
            Words(
                "Each profile is its own home screen: apps, folders, pages, widgets and dock. Tap one to switch.",
                13,
                K.Soft,
            )
            for (p in Phone.profiles) androidx.compose.runtime.key(p.name) {
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.RadioButton) { Profiles.switchTo(p.name, "") }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Words(
                            p.name,
                            15,
                            if (p.name == Phone.activeProfile) K.Accent else K.Ink,
                            bold = p.name == Phone.activeProfile,
                        )
                        Words(
                            if (p.name == Phone.activeProfile) "Showing now · " + Profiles.describe(p)
                            else Profiles.describe(p),
                            12,
                            K.Soft,
                        )
                    }
                    IconButton(KueSettings.Icons.EDIT, "Time and settings for " + p.name, modifier = Modifier.atEnd()) {
                        Nav.sheet = Sheet.ProfileEdit(p.name)
                    }
                }
            }
            if (Phone.profileWhy.isNotEmpty())
                Words("Switched to " + Phone.activeProfile + ": " + Phone.profileWhy, 12, K.Soft)
            Button("Add a profile", icon = KueSettings.Icons.PLUS) { Nav.sheet = Sheet.ProfileAdd }
            if (Phone.profiles.none { it.name == "Simple" }) {
                val context = LocalContext.current
                Words(
                    "Simple: just a big clock, quick dial for chosen contacts, and the phone, WhatsApp and messages. For someone who only wants the basics.",
                    12,
                    K.Soft,
                )
                Button("Set up Simple", icon = KueSettings.Icons.PLUS) {
                    Nav.sheet = null
                    Profiles.addSimple(context)
                }
            }
        }
    }

    /** A new profile: one of the usual names, or any name. It starts with this home screen's apps and folders. */
    @Composable
    fun ProfileAdd() {
        var typed by remember { mutableStateOf("") }
        val add: (String) -> Unit = { name ->
            if (Profiles.add(name)) {
                Ui.say(name.trim() + " profile added. Tap it to switch and make it your own.")
                Nav.sheet = Sheet.ProfilePick
            } else Ui.say("There is already a profile called " + name.trim())
        }
        Sheets.Frame("Add a profile", { Sheets.Emblem(KueSettings.Icons.PERSON) }, form = true) {
            Words(
                "It starts with the apps, folders and dock you have now (not the widgets). Change it once you switch to it.",
                13,
                K.Soft,
            )
            for (name in Profiles.SUGGESTED.filter { n -> Phone.profiles.none { it.name.equals(n, true) } }) ChoiceRow(
                name,
                false,
            ) {
                add(name)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).field(K.look), contentAlignment = Alignment.CenterStart) {
                    Typed(typed, "Or type a name") { typed = it }
                }
                Spacer(Modifier.width(16.dp))
                Button("Add", main = true) { if (typed.isNotBlank()) add(typed) }
            }
        }
    }

    /** A profile's time: from, to and which days; or by hand only. And taking it away. */
    @Composable
    fun ProfileEdit(name: String) {
        val context = LocalContext.current
        val p = Phone.profiles.firstOrNull { it.name == name }
        if (p == null) {
            LaunchedEffect(Unit) { Nav.sheet = Sheet.ProfilePick }
            return
        }
        val first = Phone.profiles.firstOrNull()?.name == name
        fun pickTime(start: Int, then: (Int) -> Unit) {
            runCatching {
                TimePickerDialog(
                        context,
                        { _, h, m -> then(h * 60 + m) },
                        (if (start < 0) 540 else start) / 60,
                        (if (start < 0) 540 else start) % 60,
                        true,
                    )
                    .show()
            }
        }
        Sheets.Frame(name, { Sheets.Emblem(KueSettings.Icons.PERSON) }) {
            if (first) Words("This is where KuePhone goes back to when a timed profile ends.", 13, K.Soft)
            KueSettings.Toggle(
                "Switch by itself at set times",
                "Checked each time you come back to the home screen.",
                p.timed,
                K.look,
            ) { on ->
                if (on)
                    Profiles.setTime(
                        name,
                        if (p.from < 0) 540 else p.from,
                        if (p.to < 0) 1050 else p.to,
                        if (p.days == 0) Profiles.WEEKDAYS else p.days,
                    )
                else Profiles.setTime(name, -1, -1, p.days)
            }
            if (p.timed) {
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Button("From " + Profiles.clock(p.from), modifier = Modifier.weight(1f)) {
                        pickTime(p.from) { m -> Profiles.setTime(name, m, p.to, p.days) }
                    }
                    Button("To " + Profiles.clock(p.to), modifier = Modifier.weight(1f)) {
                        pickTime(p.to) { m -> Profiles.setTime(name, p.from, m, p.days) }
                    }
                }
                KueSettings.GroupLabel("Days", K.look)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((i, d) in Profiles.DAY_NAMES.withIndex()) {
                        val on = p.days and (1 shl i) != 0
                        Box(
                            // The day's letters, yellow when on, no box.
                            Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(
                                role = Role.Checkbox
                            ) {
                                Profiles.setTime(name, p.from, p.to, p.days xor (1 shl i))
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Words(d, 15, if (on) K.Accent else K.Soft, bold = on)
                        }
                    }
                }
                Words(Profiles.describe(p), 13, K.Soft)
            }
            if (name != Phone.activeProfile) Button("Switch to $name now", main = true) { Profiles.switchTo(name, "") }
            if (name != Phone.activeProfile && !first)
                Button("Remove this profile", icon = KueSettings.Icons.BIN) {
                    if (Profiles.remove(name)) {
                        Ui.say("$name profile removed")
                        Nav.sheet = Sheet.ProfilePick
                    }
                }
            if (name == Phone.activeProfile) Words("To remove it, switch to another profile first.", 12, K.Soft)
        }
    }

    /** Notification dots off for chosen apps, as a tick list. */
    @Composable
    fun NoDots() {
        Sheets.Frame("Notification dots", { Sheets.Emblem(KueSettings.Icons.NOTICES) }) {
            Words("Ticked apps show no dot. Their notifications still come as usual.", 13, K.Soft)
            var typed by remember { mutableStateOf("") }
            Find(typed) { typed = it }
            val list =
                Apps.all
                    .filter { !it.otherProfile && Alphabet.matches(it.label, typed) }
                    .distinctBy { it.pkg }
                    .sortedBy { if (it.pkg in Phone.noDots) 0 else 1 }
            for (e in list) androidx.compose.runtime.key(e.key) {
                val off = e.pkg in Phone.noDots
                Tick(e.label, off, picture = { AppIcon(e.key, 32.dp) }) { Phone.chooseNoDots(e.pkg, !off) }
            }
        }
    }

    /** A website on the home screen: its address and (if wanted) its name. */
    @Composable
    fun AddWeb(start: String) {
        val context = LocalContext.current
        var address by remember(start) { mutableStateOf(start) }
        var name by remember { mutableStateOf("") }
        Sheets.Frame("Website on the home screen", { Sheets.Emblem(KueSettings.Icons.WEB) }, form = true) {
            Box(Modifier.field(K.look), contentAlignment = Alignment.CenterStart) {
                Typed(address, "Address, such as bbc.co.uk/sport") { address = it }
            }
            Box(Modifier.field(K.look), contentAlignment = Alignment.CenterStart) {
                Typed(name, "Name, if you like") { name = it }
            }
            Button("Put it on the home screen", main = true, icon = KueSettings.Icons.PLUS) {
                val key = Pins.addWeb(context, address, name)
                if (key == null) Ui.say("That doesn't look like a web address")
                else {
                    Store.update { it.addApp(key) }
                    Ui.say(Pins.label(key) + " is on your home screen")
                    Nav.home()
                }
            }
            Words(
                "It opens in your search browser (Settings › KuePhone › Search). Its picture comes from the site.",
                12,
                K.Soft,
            )
            Words(
                "Websites saved on another home screen can't be brought over: Android keeps each one's shortcuts to itself. Add them here, or in Chrome from its menu, Add to home screen. Web apps installed from Chrome are in All apps already.",
                12,
                K.Soft,
            )
        }
    }
}
