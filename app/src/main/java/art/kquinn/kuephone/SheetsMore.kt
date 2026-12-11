package art.kquinn.kuephone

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The newer sheets (v8, 11 December 2026: the folder an app fits, shared with its hold menu; v7: where an app should go): customising a folder and choosing its apps, an app's pop-up widget, the
 * gestures, sorting every app into folders, and icon packs and shapes.
 */
object More {
    /** The folder [key] fits (the one chosen for it before wins), or null when the app isn't known. */
    fun suggestedFolder(key: String): String? {
        val entry = Apps.byKey[key] ?: return null
        val facts = Apps.facts().firstOrNull { it.key == key } ?: Categories.Facts(key, entry.label, entry.pkg)
        return Categories.folderOf(facts)
    }

    /** Puts [key] in the folder [kind] (made when there is none) and keeps that choice for every later sort. */
    fun fileInto(key: String, kind: String, suggest: String) {
        val entry = Apps.byKey[key] ?: return
        Phone.fileAs(entry.pkg, kind)
        val card = Phone.cardApps && Store.layout.widgets.any { it.widgetId == KueCard.ID && it.page >= 0 }
        Store.update { Categories.file(it, key, kind, Store.newId(), card) }
        Report.note("filed " + entry.pkg + " in " + kind + if (kind == suggest) " (suggested)" else " (chosen; suggested $suggest)")
        Ui.say(entry.label + " is in " + kind)
    }

    /** A choice in a list, with a tick when it is the one chosen. */
    @Composable
    fun ChoiceRow(text: String, chosen: Boolean, detail: String = "", picture: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).then(with(KueSettings) { Modifier.kueBox(K.look) })
                .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (picture != null) { picture(); Spacer(Modifier.width(12.dp)) }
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
        if (folder == null) { LaunchedEffect(Unit) { Nav.sheet = null }; return }
        var name by remember(id) { mutableStateOf(folder.name) }
        val saveName = { if (name.isNotBlank() && name.trim() != folder.name) Store.update { it.renameFolder(id, name) } }
        Sheets.Frame("Customise folder") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FolderIcon(folder, 64.dp)
                Spacer(Modifier.width(14.dp))
                BasicTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 17.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { saveName() }),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(K.Raised)
                        .border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 14.dp),
                )
            }
            if (name.trim() != folder.name && name.isNotBlank()) Button("Save the name", main = true, modifier = Modifier.fillMaxWidth()) { saveName() }

            KueSettings.GroupLabel("Colour", K.look)
            // Swatches, wrapping onto rows of six; the last takes the wallpaper's own colour.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (row in FOLDER_COLOURS.chunked(6)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (c in row) {
                            val chosen = folder.colour == c
                            val fill = when (c) {
                                0L -> Brush.linearGradient(listOf(K.Panel, K.Panel))
                                -1L -> Brush.linearGradient(listOf(Color(0xFFEF9F27), Color(0xFF2F6FED), Color(0xFF9B4DDB)))
                                else -> Brush.linearGradient(listOf(Color(c.toInt()), Color(c.toInt())))
                            }
                            Box(
                                Modifier.size(42.dp).clip(CircleShape).background(fill)
                                    .border(if (chosen) 3.dp else 1.dp, if (chosen) K.Accent else K.Edge, CircleShape)
                                    .clickable(role = Role.RadioButton, onClickLabel = if (c == -1L) "Wallpaper colour" else "Colour") {
                                        Store.update { it.setFolder(id) { f -> f.copy(colour = c) } }
                                    },
                            )
                        }
                    }
                }
            }
            Words("The last swatch takes the colour of your wallpaper.", 12, K.Soft)

            KueSettings.Choices("Icon", listOf("Four apps", "Nine apps", "First big", "Group picture"), folder.look, K.look) { n ->
                Store.update { it.setFolder(id) { f -> f.copy(look = n) } }
            }
            KueSettings.Toggle(
                "Tap opens the first app",
                "A swipe up on the folder opens it. Handy for a favourite app with its friends tucked behind.",
                folder.cover, K.look,
            ) { on -> Store.update { it.setFolder(id) { f -> f.copy(cover = on) } } }
            // Smart Folder (Kevin's launcher blueprint): new apps of its kind go in by themselves.
            val guess = Categories.ORDER.firstOrNull { it.equals(folder.name.trim(), true) }
            KueSettings.Toggle(
                "Smart Folder",
                if (folder.smart.isEmpty()) "New apps of one kind go in by themselves. Apps you take out stay out."
                else "New " + folder.smart + " apps go in by themselves." + if (folder.out.isNotEmpty()) " " + folder.out.size + " taken out stay out." else "",
                folder.smart.isNotEmpty(), K.look,
            ) { on ->
                val kind = if (on) guess ?: Categories.ORDER.first() else ""
                Store.update { l -> l.smartFolder(id, kind).let { if (on) it.fillSmart(Apps.facts().map { f -> f.key to Categories.folderOf(f) }) else it } }
            }
            if (folder.smart.isNotEmpty()) {
                KueSettings.GroupLabel("Fills with", K.look)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (kind in Categories.ORDER) ChoiceRow(kind, folder.smart == kind) {
                        Store.update { l -> l.smartFolder(id, kind).fillSmart(Apps.facts().map { f -> f.key to Categories.folderOf(f) }) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button("Choose apps", modifier = Modifier.weight(1f), icon = KueSettings.Icons.PLUS) { saveName(); Nav.sheet = Sheet.FolderPick(id) }
                Button("A to Z", modifier = Modifier.weight(1f), icon = KueSettings.Icons.SORT) {
                    Store.update { it.sortFolder(id) { k -> Apps.labelOf(k) } }
                    Ui.say(folder.name + " sorted A to Z")
                }
            }
            // Moved here from the folder's hold menu, which keeps only the main few.
            if (!Phone.layoutLocked) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button("Take apart", modifier = Modifier.weight(1f), icon = PhoneIcons.APART) { saveName(); Store.update { it.takeApart(id) }; Nav.sheet = null }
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
        if (folder == null) { LaunchedEffect(Unit) { Nav.sheet = null }; return }
        // Every tick is kept as it is made, no Save (Kevin, 10 December 2026: "auto save ticks"). The list keeps the order
        // it opened with, so an app unticked stays where it was.
        val first = remember(id) { folder.apps }
        var picked by remember(id) { mutableStateOf(folder.apps) }
        var typed by remember { mutableStateOf("") }
        val others = remember(Apps.all) { Apps.all.filter { it.key !in Phone.hidden && it.key !in first } }
        Sheets.Frame("Apps in " + folder.name) {
            Words(picked.size.toString() + " ticked · each tick is kept straight away", 14, K.Soft)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(23.dp)).background(K.Raised).border(1.dp, K.Edge, RoundedCornerShape(23.dp)).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(KueSettings.Icons.SEARCH, 18.dp, K.Soft)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (typed.isEmpty()) Words("Find an app", 14, K.Soft)
                    BasicTextField(
                        value = typed, onValueChange = { typed = it }, singleLine = true,
                        textStyle = TextStyle(color = K.Ink, fontSize = 14.sp, fontFamily = K.Poppins), cursorBrush = SolidColor(K.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            val shown = (first.map { it to Apps.labelOf(it) } + others.map { it.key to it.label })
                .filter { (_, label) -> Alphabet.matches(label, typed) }
            for ((key, label) in shown) androidx.compose.runtime.key(key) {
                val on = key in picked
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Checkbox) {
                            val next = if (on) picked - key else picked + key
                            if (next.isEmpty()) Ui.say("A folder keeps at least one app. To take the folder off, hold it and tap Remove.")
                            else { picked = next; Store.update { it.folderApps(id, next) } }
                        }.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(key, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Words(label, 15, modifier = Modifier.weight(1f))
                    KueSettings.Icon(if (on) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX, 24.dp, if (on) K.Accent else K.Soft)
                }
            }
        }
    }

    /** An app's pop-up widget, risen from its icon (Action Launcher's "Shutters"). */
    @Composable
    fun Shutter(key: String, widgetId: Int) {
        val context = LocalContext.current
        val info = remember(widgetId) { Widgets.info(widgetId) }
        Sheets.Frame(Apps.labelOf(key)) {
            if (info == null) {
                Words("This pop-up widget is no longer available.", 14, K.Soft)
            } else {
                val h = Widgets.startHeight(context, info).coerceIn(140, 420)
                BoxWithConstraints(Modifier.fillMaxWidth().height(h.dp).clip(RoundedCornerShape(18.dp))) {
                    Home.WidgetView(widgetId, info, maxWidth.value.toInt(), h, onHold = null)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button("Open " + Apps.labelOf(key), main = true, modifier = Modifier.weight(1f)) { Nav.sheet = null; Apps.open(context, key) }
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
        Sheets.Frame(title) {
            Actions.NAMES.forEachIndexed { a, words ->
                val detail = when {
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
        Sheets.Frame("Which app?") {
            for (e in Apps.all.filter { it.key !in Phone.hidden }) androidx.compose.runtime.key(e.key) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button) { Phone.chooseGesture(name, Actions.OPEN_APP, e.key); Nav.sheet = null; Ui.say(Actions.describe(name)) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(e.key, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Words(e.label, 15, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    /**
     * Where an app should go (Kevin, 10 December 2026: "Upon installation of new app give the category and have the user
     * accept it change. Where it should be filed"): the folder it sorts into, one tap to put it there; Somewhere else
     * lists every folder; Leave it keeps it where it is. A folder chosen is kept for every later sort.
     */
    @Composable
    fun FileApp(key: String, queue: List<String>) {
        val entry = Apps.byKey[key]
        val next = { Nav.sheet = queue.firstOrNull()?.let { Sheet.FileApp(it, queue.drop(1)) } }
        if (entry == null) { LaunchedEffect(key) { next() }; return }
        val facts = remember(key, Apps.all) { Apps.facts().firstOrNull { it.key == key } ?: Categories.Facts(key, entry.label, entry.pkg) }
        val suggest = remember(facts, Phone.filedAs) { Categories.folderOf(facts) }
        var more by remember(key) { mutableStateOf(false) }
        val layout = Store.layout
        val inFolder = (layout.home + layout.dock).filterIsInstance<FolderItem>().firstOrNull { key in it.apps }
        val put = { kind: String ->
            fileInto(key, kind, suggest)
            next()
        }
        Sheets.Frame("Where should " + entry.label + " go?") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(key, 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Words(entry.label, 16, bold = true)
                    Words("Now " + (inFolder?.let { "in " + it.name } ?: KueCard.whereIs(key)), 13, K.Soft)
                }
            }
            Button("Put it in $suggest", main = true, modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.SORT_FOLDERS) { put(suggest) }
            if (!more) {
                Button("Somewhere else", modifier = Modifier.fillMaxWidth()) { more = true }
            } else {
                val onScreen = (layout.dock + layout.home).filterIsInstance<FolderItem>().distinctBy { it.name.trim().lowercase() }
                for (f in onScreen) {
                    ChoiceRow(f.name, f.name.trim().equals(suggest, true), detail = f.apps.size.toString() + " apps", picture = { FolderIcon(f, 34.dp) }) { put(f.name.trim()) }
                }
                val names = onScreen.map { it.name.trim().lowercase() }.toSet()
                for (kind in Categories.ORDER.filter { it.lowercase() !in names }) {
                    ChoiceRow(kind, kind == suggest, detail = "New folder", picture = { KueSettings.Icon(GroupIcons.forName(kind), 30.dp, K.Soft, 2f) }) { put(kind) }
                }
            }
            Button(if (queue.isEmpty()) "Leave it where it is" else "Leave this one", modifier = Modifier.fillMaxWidth()) { next() }
            if (queue.isNotEmpty()) {
                Words(queue.size.toString() + " more after this one", 12, K.Soft)
                Button("Stop here", modifier = Modifier.fillMaxWidth()) { Nav.sheet = null }
            }
        }
    }

    /** Sorting every app into folders: what will happen, the folders it will make, and one button. */
    @Composable
    fun SortAsk() {
        val plan by produceState<List<Pair<String, Int>>?>(null, Apps.all) {
            value = withContext(Dispatchers.Default) { Categories.sort(Apps.facts()).map { it.first to it.second.size } }
        }
        Sheets.Frame("Sort apps into folders") {
            Words("Every app goes into a folder by kind, like your Microsoft Launcher folders. Your widgets and dock stay as they are. Undo sort in this menu puts the home screen back.", 14)
            val p = plan
            if (p == null) Working("Sorting") else {
                Words(p.size.toString() + " folders:", 14, K.Soft)
                Words(p.joinToString(" · ") { (n, c) -> "$n $c" }, 13, K.Ink)
            }
            Button("Sort my apps now", main = true, modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.SORT_FOLDERS) {
                Nav.sheet = null
                Host.sortApps()
            }
        }
    }

    /** Icon shape and icon pack. */
    @Composable
    fun IconPacks() {
        val context = LocalContext.current
        val packs by produceState<List<IconLook.Pack>?>(null) { value = withContext(Dispatchers.IO) { IconLook.packs(context) } }
        Sheets.Frame("Icons") {
            KueSettings.GroupLabel("Shape", K.look)
            IconLook.SHAPES.forEachIndexed { i, words -> ChoiceRow(words, Phone.iconShape == i) { Phone.chooseIconShape(i) } }
            KueSettings.GroupLabel("Icon pack", K.look)
            ChoiceRow("The apps' own icons", Phone.iconPack == null) { Phone.chooseIconPack(null) }
            val list = packs
            when {
                list == null -> Working("Finding icon packs")
                list.isEmpty() -> Words("No icon packs on this phone yet. Get one from the Play Store (search \"icon pack\") and it shows here.", 13, K.Soft)
                else -> list.forEach { pack ->
                    ChoiceRow(pack.label, Phone.iconPack == pack.pkg, picture = {
                        val e = Apps.all.firstOrNull { it.pkg == pack.pkg }
                        if (e != null) AppIcon(e.key, 32.dp)
                    }) { Phone.chooseIconPack(pack.pkg); Ui.say(pack.label + " icons on") }
                }
            }
            Words("Apps the pack doesn't cover keep their own icon, in the shape above.", 12, K.Soft)
        }
    }

    /** Hiding apps from All apps (search still finds them), as a tick list. */
    @Composable
    fun HiddenApps() {
        var typed by remember { mutableStateOf("") }
        Sheets.Frame("Hidden apps") {
            Words(Phone.hidden.size.toString() + " hidden. Ticked apps stay off All apps; search still finds them.", 13, K.Soft)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 46.dp).clip(RoundedCornerShape(23.dp)).background(K.Raised).border(1.dp, K.Edge, RoundedCornerShape(23.dp)).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KueSettings.Icon(KueSettings.Icons.SEARCH, 18.dp, K.Soft)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (typed.isEmpty()) Words("Find an app", 14, K.Soft)
                    BasicTextField(
                        value = typed, onValueChange = { typed = it }, singleLine = true,
                        textStyle = TextStyle(color = K.Ink, fontSize = 14.sp, fontFamily = K.Poppins), cursorBrush = SolidColor(K.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            val list = Apps.all.filter { Alphabet.matches(it.label, typed) }.sortedBy { if (it.key in Phone.hidden) 0 else 1 }
            for (e in list) androidx.compose.runtime.key(e.key) {
                val on = e.key in Phone.hidden
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Checkbox) { Phone.hide(e.key, !on) }.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(e.key, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Words(e.label, 15, modifier = Modifier.weight(1f))
                    KueSettings.Icon(if (on) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX, 24.dp, if (on) K.Accent else K.Soft)
                }
            }
        }
    }

    /** The feed's cards: tick to show, arrows to change the order. */
    @Composable
    fun FeedEdit() {
        Sheets.Frame("Edit feed") {
            KueSettings.Toggle("Show the feed", "A page to the left of your home screen, like Microsoft Launcher's.", Phone.feedOn, K.look) { Phone.chooseFeedOn(it) }
            val order = Phone.feedCards
            for ((i, card) in order.withIndex()) androidx.compose.runtime.key(card) {
                val on = card !in Phone.feedHidden
                Row(
                    Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueBox(K.look) }).padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Checkbox) {
                            Phone.chooseFeedCards(order, if (on) Phone.feedHidden + card else Phone.feedHidden - card)
                        },
                        contentAlignment = Alignment.Center,
                    ) { KueSettings.Icon(if (on) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX, 24.dp, if (on) K.Accent else K.Soft) }
                    Words(Feed.NAMES[card] ?: card, 15, modifier = Modifier.weight(1f))
                    if (i > 0) IconButton(PhoneIcons.UP, "Move up") {
                        Phone.chooseFeedCards(order.toMutableList().also { it.add(i - 1, it.removeAt(i)) }, Phone.feedHidden)
                    }
                    if (i < order.size - 1) IconButton(PhoneIcons.DOWN, "Move down") {
                        Phone.chooseFeedCards(order.toMutableList().also { it.add(i + 1, it.removeAt(i)) }, Phone.feedHidden)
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
        Sheets.Frame(if (index < 0) "New note" else "Note") {
            BasicTextField(
                value = text, onValueChange = { text = it },
                textStyle = TextStyle(color = K.Dark, fontSize = 16.sp, fontFamily = K.Poppins), cursorBrush = SolidColor(K.Dark),
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp).clip(RoundedCornerShape(14.dp)).background(K.Accent).padding(14.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (index >= 0) Button("Delete", modifier = Modifier.weight(1f), icon = KueSettings.Icons.BIN) {
                    Phone.chooseNotes(Phone.notes.filterIndexed { j, _ -> j != index }); Nav.sheet = null
                }
                Button("Save", main = true, modifier = Modifier.weight(1f)) {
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
            }
        }
    }

    /** The browser web searches open in. */
    @Composable
    fun SearchBrowser() {
        Sheets.Frame("Search browser") {
            ChoiceRow("The phone's own choice", Phone.searchBrowser == null) { Phone.chooseSearchBrowser(null); Nav.sheet = null }
            for (b in Search.browsers()) ChoiceRow(b.label, Phone.searchBrowser == b.pkg, picture = { AppIcon(b.key, 32.dp) }) {
                Phone.chooseSearchBrowser(b.pkg); Nav.sheet = null
            }
        }
    }

    /** Starting again: what goes, and one button. */
    @Composable
    fun ResetAsk() {
        Sheets.Frame("Reset KuePhone") {
            Words("This puts KuePhone back to how it was the first time: your folders, pages, widgets, gestures and settings go, and your apps are sorted into folders again. Your apps themselves stay on the phone.", 14)
            Words("Tip: save a backup file first (Settings › Backup and sync).", 13, K.Soft)
            Button("Reset KuePhone now", main = true, modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.UNDO) { Nav.sheet = null; Host.reset() }
        }
    }

    /** Profiles: tap one to switch to it; each can have its own time. */
    @Composable
    fun ProfilePick() {
        LaunchedEffect(Unit) { Profiles.start() }
        Sheets.Frame("Profiles") {
            Words("Each profile is its own home screen: apps, folders, pages, widgets and dock. Tap one to switch.", 13, K.Soft)
            for (p in Phone.profiles) androidx.compose.runtime.key(p.name) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).then(with(KueSettings) { Modifier.kueBox(K.look) })
                        .clickable(role = Role.RadioButton) { Profiles.switchTo(p.name, "") }.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Words(p.name, 16, if (p.name == Phone.activeProfile) K.Accent else K.Ink, bold = p.name == Phone.activeProfile)
                        Words(if (p.name == Phone.activeProfile) "Showing now · " + Profiles.describe(p) else Profiles.describe(p), 12, K.Soft)
                    }
                    IconButton(KueSettings.Icons.EDIT, "Time and settings for " + p.name) { Nav.sheet = Sheet.ProfileEdit(p.name) }
                }
            }
            if (Phone.profileWhy.isNotEmpty()) Words("Switched to " + Phone.activeProfile + ": " + Phone.profileWhy, 12, K.Soft)
            Button("Add a profile", modifier = Modifier.fillMaxWidth(), icon = KueSettings.Icons.PLUS) { Nav.sheet = Sheet.ProfileAdd }
        }
    }

    /** A new profile: one of the usual names, or any name. It starts with this home screen's apps and folders. */
    @Composable
    fun ProfileAdd() {
        var typed by remember { mutableStateOf("") }
        val add: (String) -> Unit = { name ->
            if (Profiles.add(name)) { Ui.say(name.trim() + " profile added. Tap it to switch and make it your own."); Nav.sheet = Sheet.ProfilePick }
            else Ui.say("There is already a profile called " + name.trim())
        }
        Sheets.Frame("Add a profile") {
            Words("It starts with the apps, folders and dock you have now (not the widgets). Change it once you switch to it.", 13, K.Soft)
            for (name in Profiles.SUGGESTED.filter { n -> Phone.profiles.none { it.name.equals(n, true) } }) ChoiceRow(name, false) { add(name) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(K.Raised).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                    if (typed.isEmpty()) Words("Or type a name", 14, K.Soft)
                    BasicTextField(
                        value = typed, onValueChange = { typed = it }, singleLine = true,
                        textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins), cursorBrush = SolidColor(K.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button("Add", main = true) { if (typed.isNotBlank()) add(typed) }
            }
        }
    }

    /** A profile's time: from, to and which days; or by hand only. And taking it away. */
    @Composable
    fun ProfileEdit(name: String) {
        val context = LocalContext.current
        val p = Phone.profiles.firstOrNull { it.name == name }
        if (p == null) { LaunchedEffect(Unit) { Nav.sheet = Sheet.ProfilePick }; return }
        val first = Phone.profiles.firstOrNull()?.name == name
        fun pickTime(start: Int, then: (Int) -> Unit) {
            runCatching {
                android.app.TimePickerDialog(context, { _, h, m -> then(h * 60 + m) }, (if (start < 0) 540 else start) / 60, (if (start < 0) 540 else start) % 60, true).show()
            }
        }
        Sheets.Frame(name) {
            if (first) Words("This is where KuePhone goes back to when a timed profile ends.", 13, K.Soft)
            KueSettings.Toggle("Switch by itself at set times", "Checked each time you come back to the home screen.", p.timed, K.look) { on ->
                if (on) Profiles.setTime(name, if (p.from < 0) 540 else p.from, if (p.to < 0) 1050 else p.to, if (p.days == 0) Profiles.WEEKDAYS else p.days)
                else Profiles.setTime(name, -1, -1, p.days)
            }
            if (p.timed) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button("From " + Profiles.clock(p.from), modifier = Modifier.weight(1f)) { pickTime(p.from) { m -> Profiles.setTime(name, m, p.to, p.days) } }
                    Button("To " + Profiles.clock(p.to), modifier = Modifier.weight(1f)) { pickTime(p.to) { m -> Profiles.setTime(name, p.from, m, p.days) } }
                }
                KueSettings.GroupLabel("Days", K.look)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((i, d) in Profiles.DAY_NAMES.withIndex()) {
                        val on = p.days and (1 shl i) != 0
                        Box(
                            Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) K.Accent else K.Raised)
                                .clickable(role = Role.Checkbox) { Profiles.setTime(name, p.from, p.to, p.days xor (1 shl i)) },
                            contentAlignment = Alignment.Center,
                        ) { Words(d, 13, if (on) K.Dark else K.Ink) }
                    }
                }
                Words(Profiles.describe(p), 13, K.Soft)
            }
            if (name != Phone.activeProfile) Button("Switch to $name now", main = true, modifier = Modifier.fillMaxWidth()) { Profiles.switchTo(name, "") }
            if (name != Phone.activeProfile && !first) Button("Remove this profile", modifier = Modifier.fillMaxWidth(), icon = KueSettings.Icons.BIN) {
                if (Profiles.remove(name)) { Ui.say("$name profile removed"); Nav.sheet = Sheet.ProfilePick }
            }
            if (name == Phone.activeProfile) Words("To remove it, switch to another profile first.", 12, K.Soft)
        }
    }

    /** Notification dots off for chosen apps, as a tick list. */
    @Composable
    fun NoDots() {
        Sheets.Frame("Notification dots") {
            Words("Ticked apps show no dot. Their notifications still come as usual.", 13, K.Soft)
            val list = Apps.all.filter { !it.otherProfile }.distinctBy { it.pkg }.sortedBy { if (it.pkg in Phone.noDots) 0 else 1 }
            for (e in list) androidx.compose.runtime.key(e.key) {
                val off = e.pkg in Phone.noDots
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(role = Role.Checkbox) { Phone.chooseNoDots(e.pkg, !off) }.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(e.key, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Words(e.label, 15, modifier = Modifier.weight(1f))
                    KueSettings.Icon(if (off) KueSettings.Icons.BOX_TICK else KueSettings.Icons.BOX, 24.dp, if (off) K.Accent else K.Soft)
                }
            }
        }
    }

    /**
     * A website on the home screen: its address and (if wanted) its name. Shortcuts another home screen app made (such as
     * Microsoft Launcher's) can't be read by KuePhone: Android keeps each home screen's to itself.
     */
    @Composable
    fun AddWeb(start: String) {
        val context = LocalContext.current
        var address by remember(start) { mutableStateOf(start) }
        var name by remember { mutableStateOf("") }
        @Composable
        fun field(value: String, hint: String, onChange: (String) -> Unit) {
            Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(14.dp)).background(K.Raised).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Words(hint, 15, K.Soft)
                BasicTextField(
                    value = value, onValueChange = onChange, singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins), cursorBrush = SolidColor(K.Accent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Sheets.Frame("Website on the home screen") {
            field(address, "Address, such as bbc.co.uk/sport") { address = it }
            field(name, "Name (optional)") { name = it }
            Button("Put it on the home screen", main = true, modifier = Modifier.fillMaxWidth(), icon = KueSettings.Icons.PLUS) {
                val key = Pins.addWeb(context, address, name)
                if (key == null) Ui.say("That doesn't look like a web address")
                else {
                    Store.update { it.addApp(key) }
                    Ui.say(Pins.label(key) + " is on your home screen")
                    Nav.home()
                }
            }
            Words("It opens in your search browser (Settings › KuePhone › Search). Its picture comes from the site.", 12, K.Soft)
            Words("Websites saved on Microsoft Launcher can't be brought over: Android keeps each home screen's shortcuts to itself. Add them here, or in Chrome with ⋮ › Add to home screen. Web apps installed from Chrome are already in All apps.", 12, K.Soft)
        }
    }
}

